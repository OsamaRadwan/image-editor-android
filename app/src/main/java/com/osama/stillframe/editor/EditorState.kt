package com.osama.stillframe.editor

import android.net.Uri
import com.osama.stillframe.data.*
import com.osama.stillframe.export.*
import com.osama.stillframe.render.Preview

enum class Page { HOME, EDIT, EXPORT, SAVED, SETTINGS }
enum class Prompt { LEAVE_TOOL, LEAVE_UNSAVED, RESET, DELETE, RENAME, INCOMING, RETRY_UNKNOWN, DELETE_MARK }
enum class Busy { STARTING, IMPORTING, OPENING, FINISHING }

data class Pen(val color: Int=0xffff6842.toInt(), val dp: Float=5f, val opacity: Int=100)

data class EditorState(
    val project: Project, val preview: Preview, val tool: Tool?=null,
    val session: ToolSession?=null, val selection: String?=null,
    val view: Viewport=Viewport(), val compare: Boolean=false,
    val pen: Pen=Pen(), val channel: Channel=Channel.BRIGHTNESS,
    val canUndo: Boolean=false, val canRedo: Boolean=false, val saveError: Boolean=false,
    val liveMark: Mark?=null
) {
    val recipe get() = session?.working ?: project.recipe
    val displayed get() = when {
        compare -> Recipe()
        liveMark!=null -> recipe.put(liveMark)
        else -> recipe
    }
    val selected get() = displayed.find(selection)
    val dirty get() = project.revision!=project.savedRevision
    val size get() = project.size
    val visible get() = if (compare || tool==Tool.CROP) Box.full(displayed.axes.size(size)) else displayed.visible(size)
}

data class UiState(
    val page: Page=Page.HOME, val busy: Busy?=Busy.STARTING, val drafts: List<Draft> = emptyList(),
    val editor: EditorState?=null, val settings: Settings=Settings(),
    val prompt: Prompt?=null, val draft: Draft?=null,
    val issue: Issue?=null, val retryUri: Uri?=null, val pending: Uri?=null,
    val output: Output?=null, val phase: Phase?=null, val canceling: Boolean=false,
    val result: ExportRecord?=null, val smaller: Pixels?=null, val document: Output?=null
)

object EditReducer {
    fun start(e: EditorState, tool: Tool, text: Mark?=null): EditorState {
        require(e.session==null)
        val r=e.project.recipe
        val session=if (tool.session) ToolSession(tool,r,text?.let { r.put(it) } ?: r,text?.id,openingView=e.view) else null
        return e.copy(tool=tool,session=session,selection=text?.id,compare=false,liveMark=null,
            view=if (tool==Tool.CROP) Viewport() else e.view)
    }
    fun insert(e: EditorState, kind: Kind, bounds: Box=e.recipe.visible(e.size)): Mark {
        val width=when(kind) {
            Kind.TEXT -> bounds.w*.82f
            Kind.ARROW -> bounds.w*.52f
            else -> bounds.w*.45f
        }
        val height=when(kind) {
            Kind.ARROW -> width*.2f
            else -> minOf(bounds.h*.4f,width*.75f)
        }
        val weight=if (kind==Kind.TEXT) minOf(bounds.w*.095f,bounds.h*.16f) else minOf(bounds.w,bounds.h)*.012f
        val focus = bounds.center
        return Mark(kind=kind,at=e.recipe.axes.unmap(focus,e.size),basis=e.recipe.axes.inverse(),
            width=width,height=height,weight=weight.coerceAtLeast(.01f),
            color=if (kind==Kind.TEXT) -1 else e.pen.color,
            bold=kind==Kind.TEXT,opacity=if (kind==Kind.TEXT) 100 else e.pen.opacity)
    }
    fun move(m: Mark, delta: Point, src: Pixels): Mark {
        val p=m.at+delta
        return m.copy(at=Point(p.x.coerceIn(0f,src.w.toFloat()),p.y.coerceIn(0f,src.h.toFloat())))
    }
}
