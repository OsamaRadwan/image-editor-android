package com.osama.stillframe.export

import android.content.*
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.annotation.RequiresApi
import com.osama.stillframe.data.*
import com.osama.stillframe.editor.*
import java.io.File

private const val ALBUM = "Pictures/ImageEditor/"
private typealias Images = MediaStore.Images.Media

internal class Publisher(private val context: Context) {
    private val resolver=context.contentResolver
    @RequiresApi(29)
    fun gallery(settings: Output): Uri {
        val collection=Images.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val stem=Output.cleanStem(settings.stem)
        var filename=settings.filename
        var suffix=1
        while (resolver.query(collection,arrayOf(Images._ID),
            "${Images.RELATIVE_PATH}=? AND ${Images.DISPLAY_NAME}=?",
            arrayOf(ALBUM,filename),null)?.use { it.moveToFirst() } == true) {
            filename="$stem (${suffix++}).${settings.format.ext}"
        }
        val values=ContentValues().apply {
            put(Images.DISPLAY_NAME,filename)
            put(Images.MIME_TYPE,settings.format.mime)
            put(Images.RELATIVE_PATH,ALBUM)
            put(Images.IS_PENDING,1)
        }
        return resolver.insert(collection,values) ?: throw Problem(Issue.EXPORT)
    }
    fun name(uri: Uri, default: String) = runCatching {
        resolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    }.getOrNull()?.take(255) ?: default

    private fun isPending(uri: Uri): Boolean? {
        if (Build.VERSION.SDK_INT<29 || uri.authority!=MediaStore.AUTHORITY) return null
        return resolver.query(uri,arrayOf(Images.IS_PENDING),null,null,null)?.use {
            if (it.moveToFirst()) it.getInt(0)==1 else null
        }
    }

    /** Only called for a URI returned for this particular create or insert request. */
    fun removeUncommitted(uri: Uri, dest: Destination): Boolean = try {
        if (dest==Destination.DOCUMENT) {
            // A plain ContentProvider can return normally from an unsupported call.
            // Only rely on deleteDocument for a document that advertises deletion.
            val supported=DocumentsContract.isDocumentUri(context,uri) &&
                resolver.query(uri,arrayOf(DocumentsContract.Document.COLUMN_FLAGS),null,null,null)?.use {
                    it.moveToFirst() && (it.getInt(0) and DocumentsContract.Document.FLAG_SUPPORTS_DELETE)!=0
                }==true
            supported && DocumentsContract.deleteDocument(resolver,uri)
        } else if (isPending(uri)==true) resolver.delete(uri,null,null)>0 else false
    } catch (_: Exception) { false }

    fun copy(staged: File, uri: Uri, dest: Destination, cancel: CancelToken) {
        cancel.check()
        val count = staged.length()
        val sink=resolver.openOutputStream(uri,"w") ?: throw Problem(Issue.PROVIDER)
        sink.use { output ->
            staged.inputStream().use { input ->
                val buf=ByteArray(64*1024)
                var written=0L
                while (true) {
                    val n=input.read(buf)
                    if (n<0) break
                    cancel.check()
                    output.write(buf,0,n)
                    written+=n
                }
                if (written!=count || written==0L) throw Problem(Issue.EXPORT)
            }
            output.flush()
            cancel.check()
        }
        // Successful close commits a document. Do not inspect cancellation beyond that point.
        if (dest==Destination.GALLERY && Build.VERSION.SDK_INT>=29) {
            cancel.check()
            val values=ContentValues().apply { put(Images.IS_PENDING,0) }
            if (resolver.update(uri,values,null,null)!=1) throw Problem(Issue.EXPORT)
        }
    }

    fun reconcile(job: ExportRecord): ExportRecord {
        val uri=job.uri?.let(Uri::parse)
            ?: return job.copy(phase=Phase.INTERRUPTED,problem=Issue.INTERRUPTED)
        val unknown=job.copy(phase=Phase.UNKNOWN,problem=Issue.UNKNOWN)
        try {
            if (job.settings.destination==Destination.GALLERY) {
                when (isPending(uri)) {
                    true -> return if (removeUncommitted(uri,Destination.GALLERY))
                        job.copy(phase=Phase.INTERRUPTED,problem=Issue.INTERRUPTED) else unknown
                    null -> return unknown
                    false -> Unit
                }
            }
            if (job.bytes<=0 || job.fingerprint.length!=64) return unknown
            val digest=java.security.MessageDigest.getInstance("SHA-256")
            val buffer=ByteArray(65536)
            var count=0L
            (resolver.openInputStream(uri) ?: return unknown).use { stream ->
                while (true) {
                    val n=stream.read(buffer)
                    if (n<0) break
                    count+=n
                    if (count>job.bytes) return unknown
                    digest.update(buffer,0,n)
                }
            }
            if (job.bytes==count && job.fingerprint==digest.digest().hex())
                return job.copy(phase=Phase.SUCCEEDED,name=name(uri,job.name),problem=null)
        } catch (_: Exception) { return unknown }
        return unknown
    }
}
