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

import androidx.exifinterface.media.ExifInterface
import androidx.test.filters.SdkSuppress

@RunWith(AndroidJUnit4::class)
class PixelTest {
    private val t=TestAssets()
    private fun near(expected: Int,actual: Int,tolerance:Int=2) {
        for (shift in listOf(0,8,16,24)) assertTrue("channel $shift expected ${expected.toUInt().toString(16)} actual ${actual.toUInt().toString(16)}",
            abs(((expected ushr shift) and 255)-((actual ushr shift) and 255))<=tolerance)
    }
    @Test fun eightExifTransformsWithAsymmetricCorners() {
        val colors=listOf(Color.RED,Color.GREEN,Color.BLUE,Color.YELLOW)
        val order=listOf("0123","1032","3210","2301","0213","2031","3120","1302")
        for (i in 1..8) {
            val f=t.file("exif-$i.jpg")
            val src=t.inspect(f)
            assertEquals(i,src.orientation)
            val bmp=t.decode(f)
            val expected=if(i<=4) Pixels(240,160) else Pixels(160,240)
            assertEquals(expected,Pixels(bmp.width,bmp.height))
            val out=ImageRenderer.flatten(bmp,expected,Recipe(),expected)
            val compat=DecodeAdapter(MemoryPlanner(t.heap,false))
            val legacy=compat.read(f,src,expected,1,compat.planner.budget)
            for (j in 0..3) {
                val x=if(j%2==0) 30 else out.width-30
                val y=if(j<2) 30 else out.height-30
                near(colors[order[i-1][j].digitToInt()],out.getPixel(x,y),6)
                near(colors[order[i-1][j].digitToInt()],legacy.getPixel(x,y),6)
            }
            legacy.recycle();bmp.recycle();out.recycle()
        }
    }
    @Test fun viewportAndReducedExportAgreeForRotatedAnnotations() {
        val s=Pixels(800,600)
        val photo=Bitmap.createBitmap(s.w,s.h,Bitmap.Config.ARGB_8888)
        photo.eraseColor(Color.rgb(48,105,211))
        val overlay=annotated(s)
        for (a in listOf(Axes.Id,Axes.CW,Axes.FlipX,Axes.CCW.then(Axes.FlipY))) {
            val r=overlay.copy(crop=Crop(.125,.125,.875,.875),axes=a)
            val output=r.native(s).fit(300)
            val bounds=r.visible(s)
            val map=Viewport().matrix(output,bounds,0f)
            val screen=Bitmap.createBitmap(output.w,output.h,Bitmap.Config.ARGB_8888)
            val canvas=android.graphics.Canvas(screen)
            canvas.translate(map.origin.x,map.origin.y)
            canvas.scale(map.scale,map.scale)
            ImageRenderer.scene(canvas,photo,s,r)
            val sample=Bitmap.createScaledBitmap(photo,400,300,true)
            val export=ImageRenderer.flatten(sample,s,r,output)
            assertTrue("Viewport differed from reduced export for $a",screen.sameAs(export))
            sample.recycle();screen.recycle();export.recycle()
        }
        photo.recycle()
    }
    @Test fun progressiveAndAlpha() {
        val p=t.file("progressive.jpg")
        assertEquals(Pixels(1200,900),t.inspect(p).raw)
        t.decode(p).recycle()
        val f=t.file("alpha.png")
        val photo=t.decode(f)
        val s=Pixels(400,300)
        val png=ImageRenderer.flatten(photo,s,Recipe(),s)
        val jpg=ImageRenderer.flatten(photo,s,Recipe(),s,Color.WHITE)
        near(Color.TRANSPARENT,png.getPixel(0,0))
        near(Color.WHITE,jpg.getPixel(0,0))
        near(Color.argb(128,255,0,0),png.getPixel(110,80))
        near(Color.rgb(255,127,127),jpg.getPixel(110,80))
        val gray=ImageRenderer.flatten(photo,s,Recipe(filter=Preset.MONOCHROME),s)
        near(Color.argb(128,54,54,54),gray.getPixel(110,80),3)
        val edge=row@{ x:Int -> jpg.getPixel(x,120) }
        for (x in 44..60) assertTrue(Color.red(edge(x))>=253)
    }
    @Test fun rejectBadFilesBeforeImport() {
        val cases=mapOf("truncated.jpg" to Issue.CORRUPT,"animation-marker.png" to Issue.ANIMATION,
            "animated-flag.webp" to Issue.ANIMATION,"motion.gif" to Issue.ANIMATION,
            "gainmap-marker.jpg" to Issue.HDR,"hdr-pq-marker.png" to Issue.HDR)
        for ((name,issue) in cases) {
            val f=t.file(name)
            val error=runCatching { t.inspect(f) }.exceptionOrNull()
            assertEquals(name,issue,(error as? Problem)?.issue)
        }
    }
    @Test fun shapesAboveEditsAndCorrectOrder() {
        val photo=Bitmap.createBitmap(120,100,Bitmap.Config.ARGB_8888)
        photo.eraseColor(Color.rgb(100,40,20))
        val a=Mark(kind=Kind.RECTANGLE,at=Point(20f,20f),width=32f,height=30f,color=Color.YELLOW,filled=true)
        val b=a.copy(id="blue",kind=Kind.ELLIPSE,color=Color.BLUE)
        val r=Recipe(filter=Preset.SEPIA,objects=listOf(a,b))
        val src=Pixels(120,100)
        val normal=ImageRenderer.flatten(photo,src,r,src)
        near(Color.BLUE,normal.getPixel(20,20))
        near(Color.rgb(74,66,51),normal.getPixel(70,70),1)
        val top=r.reorder(a.id,1).transform(Axes.CW)
        val out=ImageRenderer.flatten(photo,src,top,Pixels(50,60))
        near(Color.YELLOW,out.getPixel(40,10))
        val stroke=Mark.stroke(listOf(Point(5f,80f),Point(110f,80f)),Color.RED,8f,50)
        val layer=ImageRenderer.flatten(photo,src,Recipe(objects=listOf(stroke)),src)
        near(Color.rgb(178,20,10),layer.getPixel(55,80))
        near(Color.rgb(100,40,20),layer.getPixel(55,74))
    }
    @Test fun shapedTextAndCropReExpansion() {
        val s=Pixels(880,520)
        val photo=Bitmap.createBitmap(s.w,s.h,Bitmap.Config.ARGB_8888)
        photo.eraseColor(Color.BLACK)
        for (align in Align.entries) {
            val m=Mark(kind=Kind.TEXT,at=Point(440f,260f),width=780f,height=160f,weight=50f,align=align,
                color=Color.WHITE,text="English 42\nصورة عربية ١٢٣\nHello مرحبا • 2026 ✦")
            val r=Recipe(objects=listOf(m))
            val full=ImageRenderer.flatten(photo,s,r,s)
            val cropped=r.copy(crop=Crop(0.0,0.0,0.5,1.0))
            assertEquals(m,cropped.objects.single())
            val open=ImageRenderer.flatten(photo,s,cropped.copy(crop=Crop()),s)
            assertTrue(full.sameAs(open))
            val scaled=ImageRenderer.flatten(photo,s,r,Pixels(440,260))
            for (row in listOf(200,260,320)) {
                val count=(row-27..row+27 step 2).sumOf { y ->
                    (0 until 880 step 2).count {x -> Color.red(full.getPixel(x,y))>30}
                }
                assertTrue("blank line $row",count>50)
            }
            assertTrue((0 until 440).any {x-> (0 until 260).any {y->Color.red(scaled.getPixel(x,y))>100} })
            full.recycle();open.recycle();scaled.recycle()
        }
    }

    @SdkSuppress(minSdkVersion=28)
    @Test fun p3SourceIsConvertedToSrgb() {
        val path=File(t.context.cacheDir,"p3-preview.png")
        val b=Bitmap.createBitmap(64,64,Bitmap.Config.ARGB_8888,true,
            android.graphics.ColorSpace.get(android.graphics.ColorSpace.Named.DISPLAY_P3))
        b.eraseColor(Color.MAGENTA)
        path.outputStream().use { assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,it)) }
        val src=t.inspect(path)
        assertTrue(src.wide)
        val result=t.decode(path)
        assertTrue(result.colorSpace!!.isSrgb)
        assertEquals(Bitmap.Config.ARGB_8888,result.config)
        path.delete()
    }
    @Test fun largePreviewAndPlan() {
        for (name in listOf("lake-12mp.jpg","lake-48mp.jpg","panorama.jpg","screen.png")) {
            val file=t.file(name)
            val src=t.inspect(file)
            val start=System.nanoTime()
            val pic=t.decoder.preview(file,src)
            val ms=(System.nanoTime()-start)/1_000_000
            val suggested=t.planner.suggest(src,src.upright,pic.bytes)
            assertTrue(pic.settled.width<=2048 && pic.settled.height<=2048)
            assertNotNull(suggested)
            if (name=="lake-48mp.jpg") assertTrue(suggested!=src.upright)
            android.util.Log.i("StillframeQA","api=${Build.VERSION.SDK_INT} heap=${t.heap} input=${src.upright} preview=${pic.settled.width}x${pic.settled.height} safe=$suggested ms=$ms")
            pic.settled.recycle()
            if (pic.interactive!==pic.settled) pic.interactive.recycle()
        }
    }
}
