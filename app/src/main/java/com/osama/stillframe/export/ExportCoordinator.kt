package com.osama.stillframe.export

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import androidx.core.net.toUri
import android.net.Uri
import android.os.Build
import com.osama.stillframe.data.*
import com.osama.stillframe.editor.*
import com.osama.stillframe.render.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.FileOutputStream

class ExportCoordinator(
    context: Context,
    private val projects: ProjectRepository,
    private val decoder: DecodeAdapter,
    private val heavy: Mutex,
    private val storage: FreeSpace = FreeSpace.local
) {
    private val journal=Journal(File(context.noBackupFilesDir,"exports"))
    private val resolver=context.contentResolver
    private val publisher=Publisher(context)
    private fun release(job: ExportRecord?) {
        if (job?.uri!=null && job.settings.destination==Destination.DOCUMENT) runCatching {
            resolver.releasePersistableUriPermission(job.uri.toUri(),Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    /** The process may have stopped between closing the destination and writing SUCCEEDED. */
    fun resume(id: String): ExportRecord? {
        val job=journal.load(id) ?: return null
        val next=when(job.phase) {
            Phase.SUCCEEDED,Phase.FAILED,Phase.CANCELED,Phase.INTERRUPTED -> job
            Phase.PUBLISHING,Phase.UNKNOWN -> publisher.reconcile(job)
            else -> job.copy(phase=Phase.INTERRUPTED,problem=Issue.INTERRUPTED)
        }
        if (next!=job) runCatching { journal.save(next) }
        journal.stage(job).delete()
        return next
    }
    fun dismiss(id: String) {
        release(runCatching { journal.load(id) }.getOrNull())
        journal.forget(id)
    }

    suspend fun run(
        project: Project, request: Output, previewBytes: Long, token: CancelToken,
        progress: (Phase)->Unit, pick: suspend (Output)->Uri?
    ): ExportRecord {
        val settings=request.forApi(Build.VERSION.SDK_INT)
        var job=ExportRecord(projectId=project.id,revision=project.revision,settings=settings)
        val scratch=journal.stage(job)
        var uri: Uri?=null
        var published=false
        fun phase(p: Phase) {
            job=job.copy(phase=p)
            journal.save(job)
            progress(p)
        }
        try {
            require(settings.validFor(project.native))
            val previous=runCatching { journal.load(project.id) }.getOrNull()
            phase(Phase.PREPARING)
            release(previous)
            token.check()
            val planner=decoder.planner
            val plan=planner.estimate(project.source,project.native,settings.size,previewBytes)
            if (plan.peak>planner.budget) throw Problem(Issue.MEMORY)
            if (storage.available(checkNotNull(scratch.parentFile)) < (2L shl 20)) throw Problem(Issue.SPACE)
            heavy.withLock {
                token.check()
                phase(Phase.RENDERING)
                val src=decoder.read(projects.source(project.id),project.source,plan.input,plan.sample,
                    planner.budget-previewBytes-planner.exportScratch)
                val out=try {
                    token.check()
                    if (src.allocationByteCount+previewBytes+plan.output.area*4+planner.exportScratch>planner.budget ||
                        src.width<plan.input.w || src.height<plan.input.h) throw Problem(Issue.MEMORY)
                    ImageRenderer.flatten(src,project.size,project.recipe,plan.output,
                        settings.background.takeIf { settings.format==Format.JPEG })
                } finally { src.recycle() }
                try {
                    token.check()
                    phase(Phase.ENCODING)
                    FileOutputStream(scratch).use { stream ->
                        val q=if (settings.lossless || settings.format==Format.PNG) 100 else settings.quality
                        if (!out.compress(settings.encoder(),q,stream)) throw Problem(Issue.EXPORT)
                        stream.fd.sync()
                    }
                } finally { out.recycle() }
                token.check()
                verify(scratch,settings)
                job=job.copy(bytes=scratch.length(),fingerprint=scratch.inputStream().use { it.fingerprint() })
            }
            token.check()
            if (settings.destination==Destination.DOCUMENT) {
                phase(Phase.CHOOSING)
                uri=pick(settings) ?: throw Problem(Issue.CANCELED)
                if (uri.scheme!="content") { uri=null; throw Problem(Issue.PROVIDER) }
                val documentUri=uri
                runCatching { resolver.takePersistableUriPermission(documentUri,Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            } else {
                if (Build.VERSION.SDK_INT<29) throw Problem(Issue.EXPORT)
                uri=publisher.gallery(settings)
            }
            job=job.copy(uri=uri.toString())
            phase(Phase.PUBLISHING)
            publisher.copy(scratch,uri,settings.destination,token)
            published=true
            job=job.copy(phase=Phase.SUCCEEDED)
            job=job.copy(name=publisher.name(uri,job.name))
        } catch (error: Throwable) {
            if (!published) {
                val failure=if (error is CancellationException) Issue.CANCELED else error.issue(Issue.EXPORT)
                val cleaned=uri==null || publisher.removeUncommitted(uri,settings.destination)
                job=job.copy(
                    phase=if (!cleaned) Phase.UNKNOWN else if (failure==Issue.CANCELED) Phase.CANCELED else Phase.FAILED,
                    problem=if (cleaned) failure else Issue.PARTIAL
                )
            } else job=job.copy(phase=Phase.SUCCEEDED)
        } finally {
            // If this write fails the previous PUBLISHING record is still recoverable.
            runCatching { journal.save(job) }
            if (job.phase==Phase.CANCELED || job.phase==Phase.FAILED) release(job)
            scratch.delete()
        }
        return job
    }
    private fun verify(file: File, settings: Output) {
        if (!file.isFile || file.length()<=0) throw Problem(Issue.EXPORT)
        val o=BitmapFactory.Options().apply { inJustDecodeBounds=true }
        BitmapFactory.decodeFile(file.path,o)
        if (o.outWidth!=settings.size.w || o.outHeight!=settings.size.h || o.outMimeType!=settings.format.mime)
            throw Problem(Issue.EXPORT)
        o.inJustDecodeBounds=false
        while (settings.size.longEdge/o.inSampleSize.coerceAtLeast(1)>192)
            o.inSampleSize=o.inSampleSize.coerceAtLeast(1)*2
        (BitmapFactory.decodeFile(file.path,o) ?: throw Problem(Issue.EXPORT)).recycle()
    }
}
