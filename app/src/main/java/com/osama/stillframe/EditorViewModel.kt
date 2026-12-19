package com.osama.stillframe

import android.app.Application
import android.net.Uri
import android.os.Build
import androidx.lifecycle.*
import com.osama.stillframe.data.*
import com.osama.stillframe.editor.*
import com.osama.stillframe.export.*
import com.osama.stillframe.render.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel as Queue
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class EditorViewModel(app: Application, private val saved: SavedStateHandle) : AndroidViewModel(app) {
    private val heavy=Mutex()
    private val planner=MemoryPlanner(Runtime.getRuntime().maxMemory(),Build.VERSION.SDK_INT>=28)
    private val decoder=DecodeAdapter(planner)
    private val projects=ProjectRepository(app,decoder,heavy)
    private val importer=ImportRepository(app.contentResolver,projects,decoder,heavy)
    private val exports=ExportCoordinator(app,projects,decoder,heavy)
    private val prefs=SettingsRepository(app)
    private val history=HistoryController()
    private val saves=Queue<Project>(Queue.CONFLATED)
    private val changes=MutableStateFlow(UiState())
    val state=changes.asStateFlow()
    private var ui: UiState
        get()=changes.value
        set(value) { changes.value=value }
    private var opening: Job?=null
    private var leaving=false
    private var token: CancelToken?=null
    private var chooser: CompletableDeferred<Uri?>?=null
    private var ahead: Uri?=null
    private var savePending: Long?=null
    private var dismissal: Job?=null
    private var restoreTask: Job?=null
    private val io=Dispatchers.IO

    init {
        viewModelScope.launch { prefs.settings.collect { ui=ui.copy(settings=it) } }
        viewModelScope.launch {
            for (p in saves) {
                if (p.id!=ui.editor?.project?.id || p.revision<= (ui.editor?.project?.savedRevision ?: -1L)) continue
                val result=runCatching { withContext(io) { projects.save(p) } }
                val e=ui.editor ?: continue
                if (e.project.id!=p.id) continue
                if (result.isFailure) {
                    if (e.project.revision==p.revision) {
                        ui=ui.copy(editor=e.copy(saveError=true),busy=null,
                            prompt=if (leaving) Prompt.LEAVE_UNSAVED else null,
                            issue=if (!leaving && savePending!=null) Issue.SAVE else null)
                        savePending=null
                        leaving=false
                    }
                    continue
                }
                val revision=result.getOrThrow()
                val fresh=e.copy(project=e.project.copy(savedRevision=revision),saveError=false)
                ui=ui.copy(editor=fresh)
                if (!fresh.dirty) {
                    if (leaving) finishHome(fresh) else if (savePending!=null) {
                        savePending=null
                        exportNow()
                    }
                    withContext(io) { runCatching { projects.updateThumb(fresh.project,fresh.preview) } }
                }
            }
        }
        viewModelScope.launch {
            val drafts=withContext(io) { projects.cleanOrphans(); projects.list() }
            val resume=saved.get<String>("project")
            ui=ui.copy(drafts=drafts,busy=null)
            val pending=ahead
            ahead=null
            if (resume!=null && drafts.any { it.id==resume }) {
                open(resume)
                if (pending!=null) incoming(pending)
            } else if (pending!=null) import(pending)
        }
    }

    fun trimPreviews() {
        restoreTask?.cancel()
        val e=ui.editor ?: return
        val small=e.preview.interactive
        if (small!==e.preview.settled) ui=ui.copy(editor=e.copy(preview=Preview(small,small)))
    }
    fun restorePreview() {
        val e=ui.editor ?: return
        val existing=e.preview
        val src=e.project.source
        if (ui.page!=Page.EDIT || ui.phase!=null || existing.interactive!==existing.settled ||
            planner.previewEdge(src)<=existing.edge) return
        restoreTask?.cancel()
        restoreTask=viewModelScope.launch {
            val loaded=runCatching { withContext(io) {
                heavy.withLock { decoder.preview(projects.source(e.project.id),src) }
            } }.getOrNull() ?: return@launch
            val now=ui.editor ?: return@launch
            if (ui.page==Page.EDIT && now.project.id==e.project.id && now.preview===existing && ui.phase==null)
                ui=ui.copy(editor=now.copy(preview=loaded))
        }
    }
    /** Flatten once on a worker for two-finger navigation of a committed composition.
     * Never use this disposable preview to calculate edits or render the saved image. */
    suspend fun motionImage(p: Project, preview: Preview): android.graphics.Bitmap? {
        if (preview.interactive===preview.settled || p.recipe.objects.isEmpty()) return null
        val size=planner.motionSize(p.size,p.native,preview.bytes,preview.edge) ?: return null
        return withContext(Dispatchers.Default) {
            heavy.withLock {
                ensureActive()
                try {
                    ImageRenderer.flatten(preview.settled,p.size,p.recipe,size).also { layer ->
                        // All edits preserve opacity on an opaque source. Skip
                        // blending this temporary layer over the full viewport.
                        if (!preview.settled.hasAlpha()) layer.setHasAlpha(false)
                        layer.prepareToDraw()
                    }
                } catch (_: OutOfMemoryError) { null }
            }
        }
    }

    suspend fun thumbnail(id: String) = withContext(io) { runCatching { projects.readThumb(id) }.getOrNull() }
    fun settings() { if (ui.busy==null) ui=ui.copy(page=Page.SETTINGS) }
    fun preferences(next: Settings) {
        viewModelScope.launch { runCatching { prefs.set(next) }.onFailure { error(Issue.SAVE) } }
    }
    fun error(issue: Issue?) { ui=ui.copy(issue=issue,retryUri=null) }
    fun prompt(value: Prompt?, draft: Draft?=null) {
        ui=ui.copy(prompt=value,draft=draft,pending=if(value==Prompt.INCOMING) ui.pending else null)
    }
    fun incoming(uri: Uri) {
        if (ui.busy==Busy.STARTING) { ahead=uri; return }
        if (ui.page==Page.HOME && ui.busy==null) import(uri)
        else if (ui.page==Page.EDIT && ui.phase==null && ui.busy==null && ui.editor?.session==null)
            ui=ui.copy(prompt=Prompt.INCOMING,pending=uri)
        else error(Issue.BUSY)
    }
    fun acceptIncoming() {
        ahead=ui.pending
        prompt(null)
        leave()
    }
    fun import(uri: Uri) {
        if (ui.busy!=null || ui.page!=Page.HOME) return
        load(null,uri)
    }
    fun open(id: String) {
        if (ui.busy==null && ui.page==Page.HOME) load(id,null)
    }
    fun cancelImport() { if (ui.busy==Busy.IMPORTING) opening?.cancel() }
    private fun load(id: String?, uri: Uri?) {
        ui=ui.copy(busy=if (uri!=null) Busy.IMPORTING else Busy.OPENING,issue=null,retryUri=null)
        opening=viewModelScope.launch {
            try {
                val loaded=withContext(io) { if (uri!=null) importer.import(uri) else projects.open(checkNotNull(id)) }
                val p=loaded.project
                dismissal?.join()
                val outcome=if (id!=null) withContext(io) { runCatching { exports.resume(id) } } else null
                val result=outcome?.getOrElse {
                    // An unreadable journal cannot prove that the previous copy failed.
                    ExportRecord(projectId=p.id,revision=p.revision,settings=defaults(p),
                        phase=Phase.UNKNOWN,problem=Issue.UNKNOWN)
                }
                val warning=loaded.warning
                history.clear()
                saved["project"]=p.id
                val page=when(result?.phase) {
                    Phase.SUCCEEDED -> Page.SAVED
                    Phase.INTERRUPTED, Phase.UNKNOWN, Phase.FAILED -> Page.EXPORT
                    else -> Page.EDIT
                }
                val preview=if (page==Page.EDIT) loaded.preview else withContext(io) {
                    heavy.withLock { loaded.preview.compact() }
                }
                ui=ui.copy(page=page,editor=EditorState(p,preview),busy=null,issue=warning,
                    output=if(page==Page.EXPORT) (result?.settings?.takeIf { it.validFor(p.native) } ?: defaults(p)) else null,
                    result=result)
                if (uri!=null) withContext(io) { runCatching { projects.updateThumb(p,loaded.preview) } }
            } catch (ce: CancellationException) {
                if (ui.busy==Busy.IMPORTING) {
                    ui=ui.copy(busy=null)
                    refresh()
                }
            } catch (t: Throwable) {
                saved.remove<String>("project")
                ui=ui.copy(busy=null,issue=t.issue(if (uri!=null) Issue.PROVIDER else Issue.CORRUPT),retryUri=uri)
            }
        }
    }
    private fun refresh() {
        viewModelScope.launch { ui=withContext(io) { projects.list() }.let { ui.copy(drafts=it) } }
    }
    fun manage(d: Draft, name: String?=null) {
        if (ui.busy!=null || ui.editor!=null) return
        prompt(null)
        ui=ui.copy(busy=Busy.FINISHING)
        viewModelScope.launch {
            val result=runCatching { withContext(io) {
                if (name==null) { projects.delete(d.id); exports.dismiss(d.id) }
                else projects.rename(d.id,name)
                projects.list()
            } }
            ui=ui.copy(busy=null,drafts=result.getOrDefault(ui.drafts),issue=result.exceptionOrNull()?.issue(Issue.SAVE))
        }
    }
    fun back() {
        if (ui.phase!=null) { cancelExport(); return }
        if (ui.busy!=null) { cancelImport(); return }
        when(ui.page) {
            Page.SETTINGS -> ui=ui.copy(page=Page.HOME)
            Page.SAVED,Page.EXPORT -> backToEditor()
            Page.EDIT -> when {
                ui.editor?.compare==true -> compare()
                ui.editor?.session!=null -> prompt(Prompt.LEAVE_TOOL)
                ui.editor?.tool!=null -> resolve(false)
                else -> leave()
            }
            else -> Unit
        }
    }
    fun leave() {
        val e=ui.editor ?: return
        if (e.session!=null || ui.phase!=null) return
        ui=ui.copy(prompt=null,busy=Busy.FINISHING)
        if (e.dirty) { leaving=true; retrySave() } else finishHome(e)
    }
    fun exitUnsaved() { leaving=false; finishHome(null) }
    private fun finishHome(e: EditorState?) {
        leaving=false
        ui=ui.copy(busy=Busy.FINISHING,prompt=null)
        viewModelScope.launch {
            val list=withContext(io) {
                if (e!=null) runCatching { projects.updateThumb(e.project,e.preview) }
                projects.list()
            }
            history.clear()
            saved.remove<String>("project")
            ui=UiState(settings=ui.settings,busy=null,drafts=list)
            ahead?.let { ahead=null; import(it) }
        }
    }
    fun stay() { ahead=null; prompt(null) }
    fun retrySave() {
        val e=ui.editor ?: return
        ui=ui.copy(editor=e.copy(saveError=false))
        saves.trySend(e.project)
    }
    private fun editor(update: (EditorState)->EditorState) {
        val e=ui.editor ?: return
        if (ui.page==Page.EDIT && ui.phase==null && ui.busy==null) ui=ui.copy(editor=update(e))
    }
    private fun commit(next: Recipe, record: Boolean=true) {
        val e=ui.editor ?: return
        if (e.session!=null || e.compare || ui.page!=Page.EDIT || ui.busy!=null) return
        if (e.project.recipe==next) { editor { it.copy(liveMark=null) }; return }
        if (runCatching { next.validate() }.isFailure) { error(Issue.OBJECT_LIMIT); return }
        if (record) history.record(e.project.recipe,next)
        val p=e.project.edited(next)
        val clearView=p.recipe.axes!=e.project.recipe.axes || p.recipe.crop!=e.project.recipe.crop
        ui=ui.copy(editor=e.copy(project=p,canUndo=history.canUndo,canRedo=history.canRedo,
            selection=next.find(e.selection)?.id,liveMark=null,saveError=false,view=if (clearView) Viewport() else e.view))
        saves.trySend(p)
    }
    fun undo(redo: Boolean=false) {
        val e=ui.editor ?: return
        if (e.session!=null || e.compare || ui.busy!=null || ui.page!=Page.EDIT) return
        commit(if (redo) history.redo(e.recipe) else history.undo(e.recipe),false)
    }
    fun reset() { prompt(null); resolve(false); commit(Recipe()) }

    private var canvas: Pair<Pixels,Float>?=null
    fun measuredCanvas(size: Pixels, inset: Float) { canvas=size to inset }
    private fun insert(e: EditorState, kind: Kind): Mark {
        val crop=e.recipe.visible(e.size)
        val visible=canvas?.let { (area,inset)-> e.view.insertionArea(area,crop,inset) } ?: crop
        return EditReducer.insert(e,kind,visible)
    }
    fun choose(tool: Tool, edit: Mark?=null) = editor { e ->
        if (e.session!=null || e.compare) e else {
            val text=if(tool==Tool.TEXT) edit ?: insert(e,Kind.TEXT) else null
            EditReducer.start(e,tool,text)
        }
    }
    fun resolve(apply: Boolean) {
        val e=ui.editor ?: return
        val next=e.session?.resolved(apply)
        if (apply && next!=null && runCatching { next.validate() }.isFailure) { error(Issue.OBJECT_LIMIT); return }
        ui=ui.copy(prompt=null)
        editor { it.copy(session=null,tool=null,selection=null,liveMark=null,compare=false,
            view=when {
                !apply && it.session!=null -> it.session.openingView
                it.tool==Tool.CROP -> Viewport()
                else -> it.view
            }) }
        if (next!=null && apply) commit(next)
    }
    fun preview(recipe: Recipe) = editor { it.copy(session=it.session?.copy(working=recipe),liveMark=null) }
    fun cropPreset(ratio: Float?, full: Boolean=false, original: Boolean=false) = editor { e ->
        val bounds=Box.full(e.recipe.axes.size(e.size))
        val rect=if (ratio!=null) bounds.fitRatio(ratio) else bounds
        val r=if (ratio==null && !full) e.recipe else e.recipe.setCrop(rect,e.size)
        e.copy(session=e.session?.copy(working=r,ratio=ratio,originalRatio=original),view=Viewport())
    }
    fun transform(axes: Axes) = editor { e ->
        e.copy(session=e.session?.copy(working=e.recipe.transform(axes),
            ratio=if (axes.a==0) e.session.ratio?.let { 1f/it } else e.session.ratio),view=Viewport())
    }
    fun setChannel(c: com.osama.stillframe.editor.Channel) = editor { it.copy(channel=c) }
    fun pen(value: Pen) = editor { it.copy(pen=value) }
    fun view(value: Viewport) = editor { if (it.compare) it else it.copy(view=value) }
    fun zoomBy(factor: Float) = editor { e ->
        val (size,inset)=canvas ?: return@editor e
        if (e.compare) e else e.copy(view=e.view.zoomAtCenter(size,e.visible,inset,factor))
    }
    fun compare() = editor { it.copy(compare=!it.compare,liveMark=null) }
    fun select(id: String?) = editor { it.copy(selection=id,liveMark=null) }
    fun live(mark: Mark?) = editor { it.copy(liveMark=mark) }
    fun finishLive() { ui.editor?.liveMark?.let { put(it) } }
    fun put(m: Mark) {
        val e=ui.editor ?: return
        val r=e.recipe.put(m)
        if (e.session!=null) preview(r) else commit(r)
    }
    fun add(kind: Kind) {
        val e=ui.editor ?: return
        val mark=insert(e,kind)
        put(mark)
        select(mark.id)
    }
    fun removeLastStroke() {
        val r=ui.editor?.recipe ?: return
        r.objects.lastOrNull { it.kind==Kind.STROKE }?.let { commit(r.delete(it.id)) }
    }
    fun deleteMark() {
        val e=ui.editor ?: return
        prompt(null)
        val id=e.selection ?: return
        if (e.session!=null) {
            val opening=e.session.opening
            resolve(false)
            commit(opening.delete(id))
        } else commit(e.recipe.delete(id))
    }
    fun order(direction: Int) {
        val e=ui.editor ?: return
        val id=e.selection ?: return
        commit(e.recipe.reorder(id,direction))
    }

    private fun defaults(p: Project) = (p.output ?: Output(
        Output.original(p.source.name),p.native,ui.settings.format,ui.settings.quality
    )).forApi(Build.VERSION.SDK_INT)
    fun showExport() {
        val e=ui.editor ?: return
        if (ui.page!=Page.EDIT || ui.phase!=null || ui.busy!=null || e.session!=null || e.compare) return
        trimPreviews()
        val preview=ui.editor?.preview ?: return
        ui=ui.copy(page=Page.EXPORT,output=defaults(e.project),smaller=null,issue=null)
        if (preview.edge<=512) return
        viewModelScope.launch {
            val compact=withContext(io) { heavy.withLock { preview.compact() } }
            val now=ui.editor ?: return@launch
            if (ui.page==Page.EXPORT && ui.phase==null && ui.busy==null && now.preview===preview)
                ui=ui.copy(editor=now.copy(preview=compact),smaller=null)
        }
    }
    fun output(settings: Output) {
        if (ui.phase==null) ui=ui.copy(output=settings.forApi(Build.VERSION.SDK_INT),smaller=null)
    }
    fun safeSize(e: EditorState, settings: Output): Pixels? {
        val p=e.project
        if (planner.estimate(p.source,p.native,settings.size,e.preview.bytes).peak<=planner.budget)
            return settings.size
        return planner.suggest(p.source,p.native,e.preview.bytes,settings.size)
    }
    fun startExport(confirmed: Boolean=false) {
        val e=ui.editor ?: return
        val out=ui.output ?: return
        if (ui.page!=Page.EXPORT || ui.phase!=null || ui.busy!=null || token!=null) return
        if (ui.result?.phase==Phase.UNKNOWN && !confirmed) { prompt(Prompt.RETRY_UNKNOWN); return }
        if (!out.validFor(e.project.native)) { error(Issue.INVALID_NAME); return }
        val safe=safeSize(e,out)
        if (safe!=out.size) { ui=ui.copy(smaller=safe,issue=if (safe==null) Issue.MEMORY else null); return }
        val p=if (out!=e.project.output) e.project.copy(output=out,revision=e.project.revision+1) else e.project
        ui=ui.copy(editor=e.copy(project=p,saveError=false),prompt=null,issue=null,result=null,smaller=null)
        if (p.savedRevision<p.revision) {
            savePending=p.revision
            ui=ui.copy(busy=Busy.FINISHING)
            saves.trySend(p)
        } else exportNow()
    }
    private fun exportNow() {
        val e=ui.editor ?: return
        val out=ui.output ?: return
        val cancel=CancelToken()
        token=cancel
        ui=ui.copy(phase=Phase.PREPARING,canceling=false,busy=null)
        viewModelScope.launch {
            dismissal?.join()
            val result=withContext(io) {
                exports.run(e.project,out,e.preview.bytes,cancel, { phase ->
                    changes.update { it.copy(phase=phase) }
                }) { spec ->
                    val wait=CompletableDeferred<Uri?>()
                    withContext(Dispatchers.Main.immediate) {
                        chooser=wait
                        if (ui.canceling) wait.complete(null) else ui=ui.copy(document=spec)
                    }
                    wait.await()
                }
            }
            token=null
            chooser=null
            val small=if(result.problem==Issue.MEMORY && out.size.longEdge>1)
                e.project.native.fit((out.size.longEdge*3/4).coerceAtLeast(1)) else null
            ui=ui.copy(page=if (result.phase==Phase.SUCCEEDED) Page.SAVED else Page.EXPORT,
                result=result,phase=null,canceling=false,document=null,smaller=small)
        }
    }
    fun sentPicker() { ui=ui.copy(document=null) }
    fun picked(uri: Uri?) { chooser?.complete(uri) }
    fun cancelExport() {
        token?.cancel()
        chooser?.complete(null)
        ui=ui.copy(canceling=true)
    }
    fun backToEditor() {
        if (ui.phase!=null || ui.busy!=null) return
        val r=ui.result
        if (r!=null && r.phase!=Phase.UNKNOWN) {
            dismissal=viewModelScope.launch(io) { exports.dismiss(r.projectId) }
        }
        ui=ui.copy(page=Page.EDIT,output=null,result=r?.takeIf { it.phase==Phase.UNKNOWN },
            smaller=null,issue=null)
        restorePreview()
    }
}
