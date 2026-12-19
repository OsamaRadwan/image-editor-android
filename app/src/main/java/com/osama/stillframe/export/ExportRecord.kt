package com.osama.stillframe.export

import android.graphics.Bitmap
import android.os.Build
import com.osama.stillframe.data.*
import com.osama.stillframe.editor.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

@Serializable
enum class Phase { PREPARING, RENDERING, ENCODING, CHOOSING, PUBLISHING, SUCCEEDED, FAILED, CANCELED, INTERRUPTED, UNKNOWN }

@Serializable
data class ExportRecord(
    val id: String = UUID.randomUUID().toString(), val projectId: String,
    val revision: Long, val settings: Output, val phase: Phase = Phase.PREPARING,
    val bytes: Long = 0, val fingerprint: String = "", val uri: String? = null,
    val name: String = settings.filename, val problem: Issue? = null
) {
    fun valid() = UUID.fromString(id).toString()==id && UUID.fromString(projectId).toString()==projectId &&
        (uri==null || uri.startsWith("content://")) && revision>=0 && bytes>=0
}

class CancelToken {
    private val requested = AtomicBoolean(false)
    fun cancel() = requested.set(true)
    fun check() { if (requested.get()) throw Problem(Issue.CANCELED) }
}

internal class Journal(private val root: File) {
    init { root.mkdirs() }
    fun stage(job: ExportRecord): File {
        require(job.valid())
        return File(root,job.id+".stage")
    }
    private fun entry(id: String): File {
        require(UUID.fromString(id).toString()==id)
        return File(root,"$id.json")
    }
    fun save(record: ExportRecord) {
        require(record.valid())
        writeAtomic(entry(record.projectId)) { it.write(json.encodeToString(record).toByteArray()) }
    }
    fun load(id: String): ExportRecord? {
        val f=entry(id)
        if (!f.isFile) return null
        return try {
            require(f.length() <= 256*1024)
            json.decodeFromString<ExportRecord>(f.readText()).also { require(it.projectId==id && it.valid()) }
        } catch (_: Exception) { throw Problem(Issue.UNKNOWN) }
    }
    fun forget(id: String) {
        runCatching { load(id)?.let { stage(it).delete() } }
        entry(id).delete()
    }
}

fun Output.forApi(api: Int): Output = copy(
    quality=quality.coerceIn(1,if (api<30 && format==Format.WEBP) 99 else 100),
    lossless=api>=30 && format==Format.WEBP && lossless,
    destination=if (api<29) Destination.DOCUMENT else destination
)

@Suppress("DEPRECATION")
internal fun Output.encoder() = when (format) {
    Format.JPEG -> Bitmap.CompressFormat.JPEG
    Format.PNG -> Bitmap.CompressFormat.PNG
    Format.WEBP -> if (Build.VERSION.SDK_INT<30) Bitmap.CompressFormat.WEBP
        else if (lossless) Bitmap.CompressFormat.WEBP_LOSSLESS else Bitmap.CompressFormat.WEBP_LOSSY
}
