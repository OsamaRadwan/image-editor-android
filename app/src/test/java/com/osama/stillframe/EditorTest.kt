package com.osama.stillframe

import com.osama.stillframe.editor.*
import com.osama.stillframe.data.*
import com.osama.stillframe.export.forApi
import com.osama.stillframe.render.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlinx.serialization.json.*

class EditorTest {
    private fun source(size: Pixels, orientation: Int=1) =
        Source("sample.jpg","image/jpeg",100,"9".repeat(64),size,Axes.exif(orientation).size(size),orientation,false)
    private fun draft()=Project(name="Fixture",source=source(Pixels(4000,3000)))
    private fun mark(i: Int)=Mark(id="shape$i",kind=Kind.ARROW,at=Point(1f,5f),width=100f,height=30f,color=-1)
    @Test fun allOrientationsAndReflections() {
        val src=Pixels(31,19)
        val p=Point(2f,3f)
        val expected=listOf(2 to 3,29 to 3,29 to 16,2 to 16,3 to 2,16 to 2,16 to 29,3 to 29)
        for (i in 1..8) {
            val axes=Axes.exif(i)
            val q=axes.map(p,src)
            assertEquals(expected[i-1],q.x.toInt() to q.y.toInt())
            assertEquals(p,axes.unmap(q,src))
            assertEquals(Axes.Id,axes.then(axes.inverse()))
            assertEquals(if (i<5) src else Pixels(19,31),axes.size(src))
        }
    }
    @Test fun operationsUseVisibleAxes() {
        val s=Pixels(21,13)
        val p=Point(5f,3f)
        val a=Axes.CW.then(Axes.FlipX)
        assertEquals(Point(3f,5f),a.map(p,s))
        assertNotEquals(a,Axes.FlipX.then(Axes.CW))
        assertEquals(Axes.Id,Axes.CW.then(Axes.CW).then(Axes.CW).then(Axes.CW))
    }
    @Test fun cropPresetsRoundAndReopenInAnyOrientation() {
        val src=Pixels(4001,3003)
        for (i in 1..8) for (ratio in listOf(1f,4/3f,3/4f,16/9f,9/16f)) {
            val a=Axes.exif(i)
            val visual=Box.full(a.size(src)).fitRatio(ratio)
            val c=Crop.fromVisible(visual,src,a)
            val b=c.visible(src,a)
            assertTrue(abs(visual.l-b.l)<=.501f && abs(visual.r-b.r)<=.501f)
            assertTrue(abs(visual.t-b.t)<=.501f && abs(visual.b-b.b)<=.501f)
            assertEquals(c,Crop.fromVisible(b,src,a))
        }
        val c=Crop(.125,.125,.625,.625)
        assertEquals(Box(1f,1f,3f,3f),c.box(Pixels(4,4)))
        assertEquals(Pixels(1,1),Crop(.01,.01,.02,.02).box(Pixels(1,1)).pixels)
    }
    @Test fun dimensionsAreRoundedAndNeverUpscaled() {
        val s=Pixels(4000,3000)
        assertEquals(Pixels(10,8),s.width(10))
        assertEquals(Pixels(1333,1000),s.height(1000))
        assertEquals(s,s.height(7000))
        assertEquals(Pixels(1,1),s.width(-2))
        assertEquals(Pixels(1,1),Pixels(1,30000).height(1))
        assertFalse(Output("ok",Pixels(2000,1200)).validFor(s))
    }
    @Test fun panZoomAndObjectInversion() {
        val src=Pixels(4032,3024)
        for (i in 1..8) {
            val axis=Axes.exif(i)
            val v=Viewport(3.2f,Point(-29f,387f)).matrix(Pixels(822,904),Box.full(axis.size(src)),20f)
            val p=Point(213.4f,2514.82f)
            val q=v.document(v.screen(axis.map(p,src)),axis,src)
            assertEquals(p.x,q.x,.001f); assertEquals(p.y,q.y,.001f)
            val m=mark(7).copy(basis=axis.inverse(),angle=-38f,scale=1.74f)
            val local=m.local(m.document(p))
            assertEquals(p.x,local.x,.001f); assertEquals(p.y,local.y,.001f)
        }
    }
    @Test fun newObjectsUseTheVisibleAreaOfAPannedCrop() {
        val crop=Box(200f,100f,1800f,900f)
        val screen=Pixels(800,600)
        assertEquals(crop,Viewport().insertionArea(screen,crop,8f))
        val zoomed=Viewport(5f,Point(-5000f,5000f))
        val map=zoomed.matrix(screen,crop,8f)
        val region=zoomed.insertionArea(screen,crop,8f)
        assertTrue(crop.contains(region.start) && crop.contains(region.end))
        assertTrue(region.center.x>crop.center.x && region.center.y<crop.center.y)
        assertTrue(Box.full(screen).contains(map.screen(region.center)))
    }
    @Test fun centeredZoomKeepsFocusAndForgetsHiddenOffsets() {
        val image=Box.full(Pixels(4000,3000))
        val area=Pixels(1080,1620)
        val start=Viewport(2.7f,Point(-235f,0f))
        fun centerPoint(v:Viewport): Point {
            val map=v.matrix(area,image,30f)
            return map.image(map.center)
        }
        val farther=start.zoomAtCenter(area,image,30f,1.4f)
        assertEquals(centerPoint(start).x,centerPoint(farther).x,.001f)
        assertEquals(centerPoint(start).y,centerPoint(farther).y,.001f)
        val atEdge=Viewport(2.744f,Point(-1000f,275f))
        val less=atEdge.zoomAtCenter(area,image,30f,1f/1.4f)
        assertEquals(less.matrix(area,image,30f).pan,less.pan)
        var v=atEdge
        repeat(3) {v=v.zoomAtCenter(area,image,30f,1f/1.4f)}
        assertEquals(Viewport(),v)
        assertEquals(Point.Zero,v.zoomAtCenter(area,image,30f,1.4f).pan)
        val during=v.gesture(v.matrix(area,image,30f),Point(30f,70f),Point(-900f,300f),.9f)
        assertEquals(Viewport(),during)
    }
    @Test fun colorDefinitionAndAlpha() {
        fun rgb(p: Preset, a: Adjustments=Adjustments(), n: Int=100): FloatArray {
            val m=ColorTransform.matrix(p,n,a)
            return FloatArray(4) { i -> val j=i*5; 100*m[j]+40*m[j+1]+20*m[j+2]+70*m[j+3]+m[j+4] }
        }
        val id=floatArrayOf(100f,40f,20f,70f)
        for (p in Preset.entries) assertArrayEquals(id,rgb(p,n=0),.0001f)
        assertArrayEquals(floatArrayOf(110f,40f,14.8f,70f),rgb(Preset.WARM),.0001f)
        assertArrayEquals(floatArrayOf(90f,40f,25.2f,70f),rgb(Preset.COOL),.0001f)
        assertArrayEquals(floatArrayOf(102.75f,48.75f,30.75f,70f),rgb(Preset.SOFT),.0001f)
        val l=100*.2126f+40*.7152f+20*.0722f
        assertArrayEquals(floatArrayOf(l,l,l,70f),rgb(Preset.MONOCHROME),.0001f)
        assertArrayEquals(floatArrayOf(73.84f,65.7f,51.18f,70f),rgb(Preset.SEPIA),.0001f)
        assertArrayEquals(floatArrayOf(127.5f,127.5f,127.5f,70f),
            rgb(Preset.WARM,Adjustments(contrast=-100,warmth=73)),.0001f)
        val a=Adjustments(brightness=10,contrast=50,saturation=-100,warmth=50,tint=-50)
        val x=(l-127.5f)*1.5f+127.5f+12.75f
        assertArrayEquals(floatArrayOf(x+7.5f,x+15f,x-22.5f,70f),rgb(Preset.NONE,a),.001f)
    }
    @Test fun explicitSessionsAndHistory() {
        val start=Recipe(filter=Preset.SOFT)
        var tool=ToolSession(Tool.ADJUST,start)
        repeat(80) { tool=tool.copy(working=tool.working.copy(adjustments=Adjustments(it))) }
        val h=HistoryController()
        h.record(start,tool.resolved(false))
        assertFalse(h.canUndo)
        val final=tool.resolved(true)
        h.record(start,final)
        assertEquals(1,h.count)
        assertEquals(start,h.undo(final))
        assertEquals(final,h.redo(start))
        assertEquals(start,final.copy(adjustments=Adjustments()))
    }
    @Test fun boundedHistoryReordersAndPreservesClippedContent() {
        val h=HistoryController()
        var r=Recipe()
        repeat(61) {
            val n=r.put(mark(it))
            h.record(r,n); r=n
        }
        assertEquals(50,h.count)
        val top=r.reorder("shape2",1)
        h.record(r,top)
        assertEquals(r,h.undo(top))
        assertEquals(top,h.redo(r))
        val crop=top.copy(crop=Crop(.7,.7,1.0,1.0))
        h.record(top,crop)
        assertEquals(61,crop.objects.size)
        h.record(crop,Recipe())
        assertEquals(crop,h.undo(Recipe()))
        h.record(crop,crop.delete("shape3"))
        assertFalse(h.canRedo)
        val tiny=HistoryController(budget=500)
        tiny.record(r,Recipe())
        assertFalse(tiny.canUndo)
        assertEquals(61,r.objects.size)
    }
    @Test fun plannerAccountsForCropLegacyDecodeAndOversize() {
        val planner=MemoryPlanner(256L shl 20,true)
        val m12=source(Pixels(4000,3000))
        val m48=source(Pixels(8000,6000))
        assertEquals(128L shl 20,planner.budget)
        assertEquals(160L shl 20,MemoryPlanner(Long.MAX_VALUE,true).budget)
        assertEquals(m12.raw,planner.suggest(m12,m12.raw,20L shl 20))
        val safe=planner.suggest(m48,m48.raw,20L shl 20)!!
        assertTrue(safe.w<m48.raw.w && planner.estimate(m48,m48.raw,safe,20L shl 20).peak<=planner.budget)
        val tiny=Pixels(200,100)
        assertEquals(m48.raw,planner.estimate(m48,tiny,tiny,0).input)
        val legacy=MemoryPlanner(256L shl 20,false)
        assertEquals(Pixels(2000,1500) to 4,legacy.decodeSize(m48.raw,Pixels(1100,825)))
        assertEquals(99,Output("safe",tiny,Format.WEBP,100,true).forApi(29).quality)
        assertFalse(Output("safe",tiny,Format.WEBP,100,true).forApi(29).lossless)
        assertEquals(Destination.DOCUMENT,Output("test",tiny).forApi(28).destination)
    }
    @Test fun compactPreviewAdmitsTwelveMegapixelsOn192MiBHeap() {
        val plan=MemoryPlanner(192L shl 20,true)
        for (size in listOf(Pixels(4000,3000),Pixels(4032,3024))) {
            val photo=source(size)
            val full=(size.fit(1024).area+size.fit(plan.previewEdge(photo)).area)*4
            val compact=size.fit(512).area*4
            assertTrue(plan.estimate(photo,size,size,full).peak>plan.budget)
            assertEquals(size,plan.suggest(photo,size,compact))
            assertTrue(plan.estimate(photo,size,size,compact).peak<=plan.budget)
        }
        val large=source(Pixels(8000,6000))
        assertNotEquals(large.raw,plan.suggest(large,large.raw,large.raw.fit(512).area*4))
    }
    @Test fun optionalMotionBitmapStaysWithinThePreviewBudget() {
        val size=Pixels(4000,3000)
        val plan=MemoryPlanner(388L shl 20,true)
        val held=(size.fit(2048).area+size.fit(1024).area)*4
        assertEquals(Pixels(1024,768),plan.motionSize(size,size,held,2048))
        assertEquals(Pixels(512,256),plan.motionSize(size,Pixels(1000,500),held,2048))
        assertEquals(Pixels(768,1024),plan.motionSize(size,Pixels(3000,4000),held,2048))
        assertNull(plan.motionSize(size,size,plan.budget-1024,2048))
        val tiny=MemoryPlanner(16L shl 20,true)
        assertNull(tiny.motionSize(size,size,7L shl 20,512))
    }
    @Test fun schemaValidationAndMigration() {
        val p=draft().copy(recipe=Recipe(objects=listOf(mark(1).copy(kind=Kind.TEXT,text="نص عربي\nLatin 42"))))
        val encoded=RecipeCodec.encode(p)
        assertEquals(p,RecipeCodec.decode(encoded))
        val json=Json.parseToJsonElement(encoded).jsonObject
        fun schema(i: Int)=JsonObject(json.toMutableMap().apply { put("schema",JsonPrimitive(i));remove("savedRevision") }).toString()
        assertEquals(listOf(1),RecipeCodec.decode(schema(1)).migrations)
        assertThrows(FutureSchema::class.java) { RecipeCodec.decode(schema(99)) }
        assertThrows(Exception::class.java) { RecipeCodec.decode(encoded.take(55)) }
        assertThrows(IllegalArgumentException::class.java) { p.source.copy(file="../test").validate() }
        assertThrows(IllegalArgumentException::class.java) { Axes(0,0,0,0) }
        assertThrows(IllegalArgumentException::class.java) { Adjustments(101) }
    }
    @Test fun boundsAndCorruption() {
        assertEquals(Issue.TOO_LARGE,assertThrows(Problem::class.java) {
            MediaGuard.dimensions(65000,65000)
        }.issue)
        val f=File.createTempFile("unsupported",".png")
        try {
            f.writeText("GIF89a000000")
            assertEquals(Issue.ANIMATION,assertThrows(Problem::class.java){MediaGuard.check(f)}.issue)
            f.writeText("<svg>a</svg>")
            assertEquals(Issue.TYPE,assertThrows(Problem::class.java){MediaGuard.check(f)}.issue)
        } finally { f.delete() }
    }
}
