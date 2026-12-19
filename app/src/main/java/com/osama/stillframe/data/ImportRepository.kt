package com.osama.stillframe.data

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import android.os.StatFs
import com.osama.stillframe.editor.*
import com.osama.stillframe.render.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.*
import java.security.MessageDigest
import java.util.UUID

/** Report immediately writable space without asking Android to evict other apps' caches. */
fun interface FreeSpace {
    fun available(directory: File): Long

    companion object {
        val local = FreeSpace { StatFs(it.absolutePath).availableBytes }
    }
}

class ImportRepository(
    private val resolver: ContentResolver, private val projects: ProjectRepository,
    private val decoder: DecodeAdapter, private val heavy: Mutex,
    private val storage: FreeSpace = FreeSpace.local
) {
    private fun displayName(uri: Uri): String = runCatching {
        resolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    }.getOrNull()?.filter { it.code>=32 }?.take(240)?.trim()?.takeIf { it.isNotBlank() } ?: "Image"

    suspend fun import(uri: Uri): Loaded {
        if (uri.scheme!=ContentResolver.SCHEME_CONTENT || uri.authority.isNullOrBlank()) throw Problem(Issue.ACCESS)
        val id=UUID.randomUUID().toString()
        val temp=File(projects.root,".import-$id")
        if (!temp.mkdir()) throw Problem(Issue.SPACE)
        val dest=File(temp,"source.bin")
        try {
            val name=displayName(uri)
            val md=MessageDigest.getInstance("SHA-256")
            val reserve=8L shl 20
            var total=0L
            val room=storage.available(temp) - reserve
            if (room<=0) throw Problem(Issue.SPACE)
            (resolver.openInputStream(uri) ?: throw Problem(Issue.PROVIDER)).use { input ->
                FileOutputStream(dest).use { stream ->
                    val buf=ByteArray(64*1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n=input.read(buf)
                        if (n<0) break
                        total+=n
                        if (total>MAX_FILE) throw Problem(Issue.TOO_LARGE)
                        if (total>room) throw Problem(Issue.SPACE)
                        stream.write(buf,0,n)
                        md.update(buf,0,n)
                    }
                    stream.fd.sync()
                }
            }
            currentCoroutineContext().ensureActive()
            val src=try { decoder.inspect(dest,name,md.digest().hex()) }
                catch (e: Exception) { throw Problem(e.issue(Issue.CORRUPT)) }
            val preview=try { heavy.withLock { decoder.preview(dest,src) } }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { throw Problem(e.issue(Issue.CORRUPT)) }
            val project=Project(id=id,name=name.substringBeforeLast('.').trim().take(120).ifBlank {"Image"},
                source=src.copy(alpha=preview.settled.hasAlpha()))
            currentCoroutineContext().ensureActive()
            projects.publish(temp,project)
            return Loaded(project,preview,if (src.wide) Issue.CONVERTED else null)
        } finally {
            if (temp.isDirectory) temp.deleteRecursively()
        }
    }
}
