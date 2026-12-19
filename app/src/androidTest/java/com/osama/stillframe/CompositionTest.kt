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

import android.os.SystemClock
import android.os.Debug
import androidx.exifinterface.media.ExifInterface

/** Runs the complete annotated export path within the device's real bitmap budget. */
@RunWith(AndroidJUnit4::class)
class CompositionTest {
    @Test fun annotatedPhotoAndLargeDraft() = runBlocking {
        val t=TestAssets()
        for (fixture in listOf("lake-12mp.jpg","lake-48mp.jpg")) {
            val original=t.file(fixture)
            val preload=SystemClock.elapsedRealtime()
            val l=t.imports.import(t.uri(original))
            val ms=SystemClock.elapsedRealtime()-preload
            val p=l.project.edited(annotated(l.project.size))
            val dims=p.native
            val settledBytes=l.preview.bytes
            val compact=l.preview.compact()
            val view=compact.bytes
            if (l.preview.settled!==compact.settled) l.preview.settled.recycle()
            if (l.preview.interactive!==l.preview.settled && l.preview.interactive!==compact.interactive)
                l.preview.interactive.recycle()
            val suggestion=checkNotNull(t.planner.suggest(p.source,dims,view))
            try {
                t.projects.save(p)
                assertEquals(13,p.recipe.objects.size)
                if (dims.w==8000) assertTrue(suggestion.w<dims.w)
                if (dims.w==4000 && t.planner.budget>=(96L shl 20)) assertEquals(dims,suggestion)
                val renderPlan=t.planner.estimate(p.source,dims,suggestion,view)
                assertTrue(renderPlan.peak<=t.planner.budget)
                val reduced=if (dims.w==8000) dims.fit(minOf(2000,suggestion.longEdge)) else suggestion
                val options=Output("StillframeQA-${UUID.randomUUID()}",reduced,Format.JPEG,90,
                    destination=if (Build.VERSION.SDK_INT>=29) Destination.GALLERY else Destination.DOCUMENT)
                var high=0
                val start=SystemClock.elapsedRealtime()
                val result=t.exports.run(p,options,view,CancelToken(),{
                    high=maxOf(high,Debug.getPss().toInt())
                }) {t.document()}
                val time=SystemClock.elapsedRealtime()-start
                assertEquals(result.problem?.name,Phase.SUCCEEDED,result.phase)
                val uri=Uri.parse(result.uri)
                try {
                    val o=BitmapFactory.Options().apply { inJustDecodeBounds=true }
                    t.context.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it,null,o) }
                    assertEquals(reduced,Pixels(o.outWidth,o.outHeight))
                    assertEquals("image/jpeg",o.outMimeType)
                    assertEquals(p.source.fingerprint,original.inputStream().use { it.fingerprint() })
                    android.util.Log.i("StillframeQA","composition api=${Build.VERSION.SDK_INT} input=$dims importMs=$ms heap=${Runtime.getRuntime().maxMemory()} editorBytes=$settledBytes previewBytes=$view safe=$suggestion output=$reduced jpegMs=$time encodedBytes=${result.bytes} sampledPssKiB=$high")
                } finally {t.discard(uri)}
            } finally {
                t.exports.dismiss(p.id)
                t.projects.delete(p.id)
            }
            compact.settled.recycle()
        }
    }
}
