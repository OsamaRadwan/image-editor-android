package com.osama.stillframe

import android.content.*
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.osama.stillframe.data.*
import com.osama.stillframe.editor.*
import com.osama.stillframe.render.*
import com.osama.stillframe.export.*
import java.io.File
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

import androidx.test.filters.SdkSuppress
import android.provider.MediaStore

@RunWith(AndroidJUnit4::class)
class ProjectTest {
    private val t=TestAssets()
    private val cr=t.context.contentResolver
    private val clean=mutableSetOf<String>()
    private val targets=mutableSetOf<Uri>()
    private suspend fun imported(name:String="alpha.png"):Loaded {
        val next=t.imports.import(t.uri(t.file(name)))
        clean+=next.project.id
        return next
    }
    @After fun cleanup()=runBlocking {
        targets.forEach { runCatching { t.discard(it) } }
        clean.forEach { id ->
            runCatching {t.exports.dismiss(id)}
            runCatching {if(t.projects.dir(id).exists()) t.projects.delete(id)}
        }
    }

    @Test fun durableSourceHistoryAndRecovery()=runBlocking {
        val original=imported()
        val p=original.project
        val src=t.projects.source(p.id)
        val signature=src.inputStream().use { it.fingerprint() }
        val external=t.file("alpha.png")
        assertEquals(signature,external.inputStream().use {it.fingerprint()})
        assertTrue(external.delete())
        val r=annotated(p.size)
        val first=p.edited(r)
        val next=first.edited(r.transform(Axes.FlipX))
        t.projects.save(first)
        t.projects.save(next)
        t.projects.save(first)
        val id=p.id
        val restored=t.projects.open(id)
        assertEquals(next.recipe,restored.project.recipe)
        assertEquals(2L,restored.project.savedRevision)
        assertTrue(File(t.context.cacheDir,"thumbnails/$id.png").delete())
        assertNotNull(t.projects.readThumb(id))
        val current=File(t.projects.dir(id),"project.json")
        current.writeText("{bad")
        val recovery=t.projects.open(id)
        assertEquals(Issue.RECOVERED,recovery.warning)
        assertEquals(first.recipe,recovery.project.recipe)
        t.projects.rename(id,"Recovered")
        assertEquals("Recovered",t.projects.open(id).project.name)
        val prev=File(t.projects.dir(id),"previous.json")
        assertEquals(first.recipe,RecipeCodec.decode(prev.readText()).recipe)
        val valid=current.readText()
        val future=valid.replace("\"schema\":2","\"schema\":99")
        current.writeText(future)
        val fail=runCatching {t.projects.open(id)}.exceptionOrNull()
        assertEquals(Issue.FUTURE,(fail as? Problem)?.issue)
        assertEquals(future,current.readText())
        current.writeText(valid.replace("\"schema\":2","\"schema\":1"))
        val migrated=t.projects.open(id)
        assertEquals(listOf(1),migrated.project.migrations)
        t.projects.save(migrated.project.edited(Recipe()))
        assertTrue(prev.readText().contains("\"schema\":1"))
        assertEquals(signature,src.inputStream().use {it.fingerprint()})
        assertEquals(SCHEMA,RecipeCodec.decode(current.readText()).schema)
    }
    @Test fun noSpaceAndProviderCleanupFailurePreserveTheDraft()=runBlocking {
        val loaded=imported()
        val p=loaded.project
        val out=Output("test-storage",p.native,Format.PNG,destination=Destination.DOCUMENT)
        val before=t.projects.list().map { it.id }
        val full=FreeSpace { 0L }
        val importer=ImportRepository(cr,t.projects,t.decoder,t.lock,full)
        val fail=runCatching { importer.import(t.uri(t.file("alpha.png"))) }.exceptionOrNull()
        assertEquals(Issue.SPACE,(fail as? Problem)?.issue)
        assertEquals(before,t.projects.list().map { it.id })
        val export=ExportCoordinator(t.context,t.projects,t.decoder,t.lock,full)
        val blocked=export.run(p,out,loaded.preview.bytes,CancelToken(),{}) { error("Unexpected picker") }
        assertEquals(Phase.FAILED,blocked.phase)
        assertEquals(Issue.SPACE,blocked.problem)
        val journal=Journal(File(t.context.noBackupFilesDir,"exports"))
        assertFalse(journal.stage(blocked).exists())

        // A FileProvider URI does not support DocumentsContract deletion.
        val token=CancelToken()
        val doc=t.document().also(targets::add)
        val canceled=t.exports.run(p,out,loaded.preview.bytes,token,{
            if(it==Phase.PUBLISHING) token.cancel()
        }) {doc}
        assertEquals(Phase.UNKNOWN,canceled.phase)
        assertEquals(Issue.PARTIAL,canceled.problem)
        assertFalse(journal.stage(canceled).exists())
        assertEquals(doc.toString(),t.exports.resume(p.id)?.uri)
        assertEquals(Phase.UNKNOWN,t.exports.resume(p.id)?.phase)
        assertEquals(p,t.projects.open(p.id).project)
    }
    @Test fun validationFailureDoesNotAddDraft()=runBlocking {
        val previous=t.projects.list().map {it.id}
        for(name in listOf("truncated.jpg","motion.gif","animation-marker.png","animated-flag.webp")) {
            assertTrue(runCatching {t.imports.import(t.uri(t.file(name)))}.isFailure)
        }
        assertTrue(runCatching {t.imports.import(Uri.parse("file:///etc/hosts"))}.isFailure)
        assertEquals(previous,t.projects.list().map {it.id})
    }
    @Test fun unchangedRoundtripAndFormatSpecificAlpha()=runBlocking {
        val loaded=imported()
        val p=loaded.project
        val signature=t.projects.source(p.id).inputStream().use {it.fingerprint()}
        val formats=Format.entries.map {it to false}.toMutableList()
        if(Build.VERSION.SDK_INT>=30) formats+=(Format.WEBP to true)
        for ((format,lossless) in formats) {
            val size=if(format==Format.PNG) p.native else p.native.width(200)
            val settings=Output("Stillframe QA",size,format,95,lossless,Color.GREEN,Destination.DOCUMENT)
            val doc=t.document().also(targets::add)
            val result=t.exports.run(p,settings,loaded.preview.bytes,CancelToken(),{}) {doc}
            assertEquals(result.problem?.name,Phase.SUCCEEDED,result.phase)
            assertEquals(doc.toString(),result.uri)
            val bmp=t.read(doc)
            assertEquals(size,Pixels(bmp.width,bmp.height))
            val meta=BitmapFactory.Options().apply {inJustDecodeBounds=true}
            cr.openInputStream(doc)!!.use {BitmapFactory.decodeStream(it,null,meta)}
            assertEquals(format.mime,meta.outMimeType)
            if(format==Format.JPEG) {
                assertTrue(Color.green(bmp.getPixel(0,0))>250)
                assertEquals(255,Color.alpha(bmp.getPixel(0,0)))
            } else {
                assertEquals(0,Color.alpha(bmp.getPixel(0,0)))
                assertTrue(abs(Color.alpha(bmp.getPixel(size.w/4,size.h/3))-128)<=1)
            }
            if (format==Format.WEBP) {
                val fromWebp=t.imports.import(doc)
                clean.add(fromWebp.project.id)
                assertEquals(Format.WEBP.mime,fromWebp.project.source.mime)
                assertEquals(size,fromWebp.project.size)
                assertTrue(fromWebp.project.source.alpha)
                assertEquals(0,Color.alpha(fromWebp.preview.settled.getPixel(0,0)))
            }
            bmp.recycle()
            assertEquals(signature,t.projects.source(p.id).inputStream().use {it.fingerprint()})
        }
        t.projects.delete(p.id)
        assertFalse(t.projects.dir(p.id).exists())
        assertTrue(targets.all { uri -> cr.openInputStream(uri)?.use { it.read()>=0 }==true })
    }
    @Test fun cancellationAndUnverifiableDestination()=runBlocking {
        val l=imported()
        val p=l.project
        val out=Output("draft",p.native,Format.PNG,destination=Destination.DOCUMENT)
        val cancel=CancelToken()
        val canceled=t.exports.run(p,out,l.preview.bytes,cancel,{if(it==Phase.ENCODING) cancel.cancel()}) {
            error("Canceled request cannot reach the picker")
        }
        assertEquals(Phase.CANCELED,canceled.phase)
        val uri=t.document().also(targets::add)
        val saved=t.exports.run(p,out,l.preview.bytes,CancelToken(),{}) {uri}
        assertEquals(Phase.SUCCEEDED,saved.phase)
        val ledger=Journal(File(t.context.noBackupFilesDir,"exports"))
        val publishing=saved.copy(phase=Phase.PUBLISHING)
        ledger.save(publishing)
        val resumed=t.exports.resume(p.id)!!
        assertEquals(Phase.SUCCEEDED,resumed.phase)
        assertEquals(saved.uri,resumed.uri)
        cr.openOutputStream(uri,"wt")!!.use {it.write(byteArrayOf(1,2,3))}
        ledger.save(publishing)
        assertEquals(Phase.UNKNOWN,t.exports.resume(p.id)?.phase)
        assertEquals(1,cr.openInputStream(uri)!!.use {it.read()})
        ledger.save(saved.copy(phase=Phase.ENCODING,uri=null))
        assertEquals(Phase.INTERRUPTED,t.exports.resume(p.id)?.phase)
        assertEquals(p.recipe,t.projects.open(p.id).project.recipe)
    }
    @SdkSuppress(minSdkVersion=29)
    @Test fun pendingGalleryPublicationAndRestart() = runBlocking {
        val file=t.file("exif-6.jpg")
        androidx.exifinterface.media.ExifInterface(file).apply {
            setLatLong(10.0,20.0)
            setAttribute("Make","Test Camera")
            setAttribute("Model","Synthetic")
            saveAttributes()
        }
        val l=t.imports.import(t.uri(file))
        val p=l.project
        clean.add(p.id)
        assertEquals("Test Camera",androidx.exifinterface.media.ExifInterface(t.projects.source(p.id)).getAttribute("Make"))
        val settings=Output("Stillframe-${UUID.randomUUID()}",p.native)
        val token=CancelToken()
        val failed=t.exports.run(p,settings,l.preview.bytes,token,{if(it==Phase.PUBLISHING) token.cancel()}) {null}
        assertEquals(Phase.CANCELED,failed.phase)
        val dead=Uri.parse(failed.uri)
        assertFalse(cr.query(dead,null,null,null,null)?.use { it.moveToFirst() }==true)
        val saved=t.exports.run(p,settings,l.preview.bytes,CancelToken(),{}) {null}
        assertEquals(Phase.SUCCEEDED,saved.phase)
        val uri=Uri.parse(saved.uri).also(targets::add)
        assertEquals(0,cr.query(uri,arrayOf(MediaStore.MediaColumns.IS_PENDING),null,null,null)!!.use {
            it.moveToFirst();it.getInt(0) })
        val image=t.read(uri)
        assertEquals(160,image.width);assertEquals(240,image.height)
        assertTrue(Color.blue(image.getPixel(30,30))>245)
        cr.openInputStream(uri)!!.use {
            val exif=androidx.exifinterface.media.ExifInterface(it)
            assertNull(exif.latLong)
            assertNull(exif.getAttribute("Make"))
            assertTrue(exif.getAttributeInt("Orientation",1) in 0..1)
        }
        val second=t.exports.run(p,settings,l.preview.bytes,CancelToken(),{}) {null}
        targets.add(Uri.parse(second.uri))
        assertEquals(Phase.SUCCEEDED,second.phase)
        assertNotEquals(saved.name,second.name)
        val ledger=Journal(File(t.context.noBackupFilesDir,"exports"))
        ledger.save(saved.copy(phase=Phase.PUBLISHING))
        token.cancel()
        assertEquals(saved.uri,t.exports.resume(p.id)?.uri)
        val pub=Publisher(t.context)
        val pending=pub.gallery(settings)
        targets.add(pending)
        ledger.save(saved.copy(phase=Phase.PUBLISHING,uri=pending.toString()))
        assertEquals(Phase.INTERRUPTED,t.exports.resume(p.id)?.phase)
        assertFalse(cr.query(pending,null,null,null,null)?.use { it.moveToFirst() }==true)
        assertNotNull(t.read(uri))
    }
}
