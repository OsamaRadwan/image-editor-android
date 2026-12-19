package com.osama.stillframe.render

import android.graphics.*
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import androidx.exifinterface.media.ExifInterface
import com.osama.stillframe.data.*
import com.osama.stillframe.editor.Axes
import com.osama.stillframe.editor.Pixels
import com.osama.stillframe.editor.Source
import java.io.File

data class Preview(val settled: Bitmap, val interactive: Bitmap) {
    val bytes get() = settled.allocationByteCount.toLong() +
        (if (settled===interactive) 0 else interactive.allocationByteCount)
    val edge get() = maxOf(settled.width,settled.height)

    /** The export screen only uses a small thumbnail. Never recycle a bitmap on screen. */
    fun compact(): Preview {
        val size=Pixels(interactive.width,interactive.height).fit(512)
        val bitmap=try {
            if (size.w==interactive.width && size.h==interactive.height) interactive
            else interactive.scale(size.w,size.h,true)
        } catch (_: OutOfMemoryError) { interactive }
        return Preview(bitmap,bitmap)
    }
}

class DecodeAdapter(val planner: MemoryPlanner) {
    private val srgb = ColorSpace.get(ColorSpace.Named.SRGB)
    fun inspect(file: File, filename: String, hash: String): Source {
        val actual = MediaGuard.check(file)
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, options)
        val raw = MediaGuard.dimensions(options.outWidth,options.outHeight)
        if (options.outMimeType!=actual) throw Problem(Issue.CORRUPT)
        val orientation = ExifInterface(file).getAttributeInt(ExifInterface.TAG_ORIENTATION,1)
            .takeIf { it in 1..8 } ?: 1
        val wide = options.outColorSpace?.isWideGamut == true
        return Source(filename,actual,file.length(),hash,raw,Axes.exif(orientation).size(raw),
            orientation,actual!="image/jpeg",wide)
    }

    fun preview(file: File, src: Source): Preview {
        val requested = src.upright.fit(planner.previewEdge(src))
        val (size, sample) = planner.decodeSize(src.upright,requested)
        val sampleSafe = if (!planner.modern && size.longEdge>planner.previewEdge(src)) sample*2 else sample
        val decoded = read(file,src,size,sampleSafe,planner.budget)
        val small = Pixels(decoded.width,decoded.height).fit(1024)
        val interactive = if (decoded.width>small.w || decoded.height>small.h)
            decoded.scale(small.w,small.h,true) else decoded
        return Preview(decoded,interactive)
    }

    fun read(file: File, src: Source, size: Pixels, sample: Int, available: Long): Bitmap {
        val raw = if (Build.VERSION.SDK_INT>=28 && planner.modern) modern(file,size) else {
            BitmapFactory.decodeFile(file.path,BitmapFactory.Options().apply {
                inScaled=false
                inSampleSize=sample
                inPreferredConfig=Bitmap.Config.ARGB_8888
                inPreferredColorSpace=srgb
            }) ?: throw Problem(Issue.CORRUPT)
        }
        try {
            if (Build.VERSION.SDK_INT>=34 && raw.hasGainmap()) throw Problem(Issue.HDR)
            if (raw.config == Bitmap.Config.HARDWARE || raw.allocationByteCount>available) throw Problem(Issue.MEMORY)
            val axes = if (Build.VERSION.SDK_INT>=28 && planner.modern) Axes.Id else Axes.exif(src.orientation)
            val out = axes.size(Pixels(raw.width,raw.height))
            if (planner.modern && Build.VERSION.SDK_INT>=28 && out != size) throw Problem(Issue.CORRUPT)
            if (axes == Axes.Id && raw.config==Bitmap.Config.ARGB_8888 && raw.colorSpace?.isSrgb==true) return raw
            if (raw.allocationByteCount+out.area*4>available) throw Problem(Issue.MEMORY)
            val converted = createBitmap(out.w,out.h,Bitmap.Config.ARGB_8888)
            val canvas = Canvas(converted)
            canvas.concat(axes.matrix(Pixels(raw.width,raw.height)))
            canvas.drawBitmap(raw,0f,0f,null)
            raw.recycle()
            return converted
        } catch (t: Throwable) { raw.recycle(); throw t }
    }
    @RequiresApi(28)
    private fun modern(file: File, size: Pixels) = ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { d, info, _ ->
        if (info.isAnimated) throw Problem(Issue.ANIMATION)
        d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        d.setTargetColorSpace(srgb)
        d.setTargetSize(size.w,size.h)
        d.setOnPartialImageListener { false }
    }
}

fun Axes.matrix(size: Pixels?=null): Matrix {
    val offset = size?.let { origin(it) } ?: com.osama.stillframe.editor.Point.Zero
    return Matrix().apply {
        setValues(floatArrayOf(a.toFloat(),b.toFloat(),offset.x,c.toFloat(),d.toFloat(),offset.y,0f,0f,1f))
    }
}
