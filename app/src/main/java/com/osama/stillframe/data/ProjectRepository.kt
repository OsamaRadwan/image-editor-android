package com.osama.stillframe.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.osama.stillframe.editor.*
import com.osama.stillframe.render.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption.*
import java.util.UUID

internal val json = Json { encodeDefaults=true; ignoreUnknownKeys=false; isLenient=false }
internal fun writeAtomic(file: File, write: (FileOutputStream)->Unit) {
    val temp=File(file.parentFile,".${file.name}.writing")
    try {
        FileOutputStream(temp).use { write(it); it.fd.sync() }
        Files.move(temp.toPath(),file.toPath(),ATOMIC_MOVE,REPLACE_EXISTING)
    } finally { temp.delete() }
}

class FutureSchema : Exception()

object RecipeCodec {
    fun encode(project: Project): String {
        project.validate()
        require(project.savedRevision==project.revision)
        return json.encodeToString(project)
    }
    fun decode(encoded: String): Project {
        val root=json.parseToJsonElement(encoded).jsonObject
        val version=root.getValue("schema").jsonPrimitive.int
        if (version>SCHEMA) throw FutureSchema()
        val current=when (version) {
            1 -> JsonObject(root.toMutableMap().apply {
                put("schema",JsonPrimitive(SCHEMA))
                put("savedRevision",root.getValue("revision"))
                put("migrations",JsonArray(listOf(JsonPrimitive(1))))
            })
            SCHEMA -> root
            else -> throw Problem(Issue.CORRUPT)
        }
        val project=json.decodeFromJsonElement<Project>(current)
        project.validate()
        require(project.revision==project.savedRevision)
        return project
    }
}

data class Draft(val id: String, val name: String, val modified: Long, val size: Pixels?,
                 val warning: Issue?=null)
data class Loaded(val project: Project, val preview: Preview, val warning: Issue?=null)
data class Manifest(val data: Project, val recovered: Boolean)

class ProjectRepository(context: Context, private val decoder: DecodeAdapter, private val heavy: Mutex) {
    internal val root=File(context.noBackupFilesDir,"projects").apply { mkdirs() }
    private val thumbs=File(context.cacheDir,"thumbnails").apply { mkdirs() }
    private val writer=Mutex()
    private fun isId(id: String) = runCatching { UUID.fromString(id).toString()==id }.getOrDefault(false)
    fun dir(id: String): File {
        require(isId(id))
        return File(root,id)
    }
    fun source(id: String) = File(dir(id),"source.bin")
    private fun thumb(id: String) = File(thumbs,"$id.png")
    private fun manifest(id: String) = File(dir(id),"project.json")
    private fun backup(id: String) = File(dir(id),"previous.json")

    private fun parse(file: File, id: String): Project? {
        if (!file.isFile || file.length() !in 2L..(32L shl 20)) return null
        return try { RecipeCodec.decode(file.readText()).also { require(it.id==id) } }
        catch (_: FutureSchema) { throw Problem(Issue.FUTURE) }
        catch (_: Exception) { null }
    }
    private fun load(id: String): Manifest {
        val project=parse(manifest(id),id)
        val p=project ?: parse(backup(id),id) ?: throw Problem(Issue.CORRUPT)
        if (source(id).length()!=p.source.bytes) throw Problem(Issue.MISSING)
        return Manifest(p,project==null)
    }
    suspend fun list(): List<Draft> = writer.withLock {
        root.listFiles().orEmpty().filter { it.isDirectory && isId(it.name) }.map { folder ->
            try {
                val current=load(folder.name)
                val p=current.data
                Draft(p.id,p.name,p.modified,p.native,if(current.recovered) Issue.RECOVERED else null)
            } catch (e: Exception) {
                Draft(folder.name,"",folder.lastModified(),null,e.issue(Issue.CORRUPT))
            }
        }.sortedByDescending { it.modified }
    }
    suspend fun open(id: String): Loaded {
        val record=writer.withLock { load(id) }
        val file=source(id)
        if (file.inputStream().buffered().use { it.fingerprint() }!=record.data.source.fingerprint)
            throw Problem(Issue.MISSING)
        val preview=heavy.withLock { decoder.preview(file,record.data.source) }
        if (record.recovered || !thumb(id).exists()) updateThumb(record.data,preview)
        return Loaded(record.data,preview,if (record.recovered) Issue.RECOVERED else null)
    }
    internal suspend fun publish(temp: File, project: Project) = writer.withLock {
        val target=dir(project.id)
        check(!target.exists())
        writeAtomic(File(temp,"project.json")) { it.write(RecipeCodec.encode(project).toByteArray()) }
        Files.move(temp.toPath(),target.toPath(),ATOMIC_MOVE)
    }
    private fun writeLocked(data: Project): Long {
        val id=data.id
        val old=load(id)
        if (old.data.revision>=data.revision) return old.data.revision
        require(data.source==old.data.source)
        val newBytes=RecipeCodec.encode(data.copy(savedRevision=data.revision)).toByteArray()
        check(newBytes.size<=32*1024*1024)
        if (!old.recovered) writeAtomic(backup(id)) { stream ->
            manifest(id).inputStream().use { it.copyTo(stream) }
        }
        writeAtomic(manifest(id)) { it.write(newBytes) }
        return data.revision
    }
    suspend fun save(data: Project) = writer.withLock { writeLocked(data) }
    suspend fun rename(id: String, name: String) = writer.withLock {
        val p=load(id).data
        val updated=p.copy(name=name.trim().take(120),modified=System.currentTimeMillis(),revision=p.revision+1)
        writeLocked(updated)
    }

    suspend fun delete(id: String) = writer.withLock {
        val folder=dir(id)
        check(folder.canonicalFile.parentFile==root.canonicalFile && folder.isDirectory)
        // Only an explicitly confirmed project in this app's private root can reach this branch.
        check(folder.deleteRecursively())
        thumb(id).delete()
        Unit
    }
    suspend fun readThumb(id: String): Bitmap? {
        require(isId(id))
        if (!thumb(id).isFile) {
            val p=runCatching { writer.withLock { load(id).data } }.getOrNull() ?: return null
            heavy.withLock {
                if (!thumb(id).isFile) {
                    val input=p.size.fit(288)
                    val (target,sample)=decoder.planner.decodeSize(p.size,input)
                    val bmp=decoder.read(source(id),p.source,target,sample,decoder.planner.budget)
                    try { encodeThumb(p,bmp) } finally { bmp.recycle() }
                }
            }
        }
        return BitmapFactory.decodeFile(thumb(id).path)
    }
    suspend fun updateThumb(p: Project, preview: Preview) {
        try {
            heavy.withLock {
                if (source(p.id).isFile) encodeThumb(p,preview.interactive)
            }
        } catch (_: java.io.IOException) { thumb(p.id).delete() }
        catch (_: OutOfMemoryError) { thumb(p.id).delete() }
    }
    private fun encodeThumb(p: Project, image: Bitmap) {
        val small=ImageRenderer.flatten(image,p.size,p.recipe,p.native.fit(288))
        try {
            thumbs.mkdirs()
            writeAtomic(thumb(p.id)) { if (!small.compress(Bitmap.CompressFormat.PNG,100,it)) throw java.io.IOException() }
        } finally { small.recycle() }
    }
    fun cleanOrphans() {
        root.listFiles().orEmpty().filter {
            it.isDirectory && it.name.startsWith(".import-") && isId(it.name.removePrefix(".import-")) &&
                it.canonicalFile.parentFile==root.canonicalFile
        }.forEach { it.deleteRecursively() }
    }
}
