package com.osama.stillframe.render

import androidx.core.graphics.createBitmap
import androidx.core.graphics.withSave
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import com.osama.stillframe.editor.*
import kotlin.math.*

/** All preview, thumbnail and export drawing enters through scene(). */
object ImageRenderer {
    fun flatten(photo: Bitmap, src: Pixels, recipe: Recipe, output: Pixels, matte: Int? = null): Bitmap {
        val bitmap=createBitmap(output.w,output.h,Bitmap.Config.ARGB_8888)
        try {
            val canvas=Canvas(bitmap)
            if (matte!=null) canvas.drawColor(matte or 0xff000000.toInt())
            val box=recipe.visible(src)
            canvas.scale(output.w/box.w,output.h/box.h)
            canvas.translate(-box.l,-box.t)
            scene(canvas,photo,src,recipe)
            return bitmap
        } catch (t: Throwable) { bitmap.recycle(); throw t }
    }

    /** The caller places the visible region into either the viewport or the export rectangle. */
    fun scene(canvas: Canvas, photo: Bitmap, src: Pixels, r: Recipe, full: Boolean=false) {
        canvas.withSave {
            val region=if (full) Box.full(r.axes.size(src)) else r.visible(src)
            canvas.clipRect(region.l,region.t,region.r,region.b)
            canvas.concat(r.axes.matrix(src))
            val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            if (r.adjustments!=Adjustments() || r.filter!=Preset.NONE && r.strength!=0)
                paint.colorFilter=ColorMatrixColorFilter(ColorTransform.matrix(r.filter,r.strength,r.adjustments))
            canvas.drawBitmap(photo,null,RectF(0f,0f,src.w.toFloat(),src.h.toFloat()),paint)
            r.objects.forEach { drawMark(canvas,it) }
        }
    }

    fun place(canvas: Canvas, m: Mark) {
        canvas.translate(m.at.x,m.at.y)
        canvas.rotate(m.angle)
        canvas.concat(m.basis.matrix())
        canvas.scale(m.scale,m.scale)
    }

    private fun brush(m: Mark) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color=m.color
        alpha=(m.opacity*2.55f).roundToInt()
        style=if (m.filled && m.kind in listOf(Kind.RECTANGLE,Kind.ELLIPSE)) Paint.Style.FILL else Paint.Style.STROKE
        strokeWidth=m.weight
        strokeCap=Paint.Cap.ROUND
        strokeJoin=Paint.Join.ROUND
    }

    fun drawMark(canvas: Canvas, m: Mark) {
        canvas.withSave {
            place(canvas,m)
            val w=m.width/2
            val h=m.height/2
            val p=brush(m)
            when(m.kind) {
                Kind.TEXT -> textLayout(m).draw(canvas)
                Kind.RECTANGLE -> canvas.drawRect(-w,-h,w,h,p)
                Kind.ELLIPSE -> canvas.drawOval(-w,-h,w,h,p)
                Kind.ARROW -> {
                    val head=min(w*.85f,max(m.weight*3,w*.36f))
                    val path=Path().apply {
                        moveTo(-w,0f); lineTo(w,0f)
                        moveTo(w-head,-h); lineTo(w,0f); lineTo(w-head,h)
                    }
                    canvas.drawPath(path,p)
                }
                Kind.STROKE -> stroke(canvas,m.points,p)
            }
        }
    }

    fun ink(canvas: Canvas, pts: List<Point>, color: Int, width: Float, opacity: Int) {
        stroke(canvas,pts,Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color=color
            alpha=(opacity*2.55f).roundToInt()
            style=Paint.Style.STROKE
            strokeWidth=width
            strokeCap=Paint.Cap.ROUND
            strokeJoin=Paint.Join.ROUND
        })
    }
    private fun stroke(canvas: Canvas, pts: List<Point>, p: Paint) {
        if (pts.isEmpty()) return
        if (pts.size==1) {
            p.style=Paint.Style.FILL
            canvas.drawCircle(pts[0].x,pts[0].y,p.strokeWidth/2,p)
            return
        }
        val path=Path()
        path.moveTo(pts[0].x,pts[0].y)
        for (i in 1 until pts.lastIndex) {
            val a=pts[i]; val b=pts[i+1]
            path.quadTo(a.x,a.y,(a.x+b.x)/2,(a.y+b.y)/2)
        }
        path.lineTo(pts.last().x,pts.last().y)
        canvas.drawPath(path,p)
    }

    /** Fixed layout size keeps line breaks and shaping independent of zoom and export size. */
    private class Paragraphs(val blocks: List<StaticLayout>, val unit: Float, val width: Float) {
        val height=blocks.sumOf { it.height }*unit
        fun draw(canvas: Canvas) {
            canvas.translate(-width/2,-height/2)
            canvas.scale(unit,unit)
            blocks.forEach {
                it.draw(canvas)
                canvas.translate(0f,it.height.toFloat())
            }
        }
    }
    private fun textLayout(m: Mark): Paragraphs {
        val unit=m.weight/96f
        val paint=TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color=m.color
            alpha=(m.opacity*2.55f).roundToInt()
            typeface=if (m.bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            textSize=96f
        }
        val width=(m.width/unit).roundToInt().coerceIn(1,1_000_000)
        val direction=TextDirectionHeuristics.FIRSTSTRONG_LTR
        val parts=m.text.split('\n').map { line ->
            val rtl=direction.isRtl(line,0,line.length)
            val alignment=when {
                m.align==Align.CENTER -> Layout.Alignment.ALIGN_CENTER
                (m.align==Align.RIGHT)==rtl -> Layout.Alignment.ALIGN_NORMAL
                else -> Layout.Alignment.ALIGN_OPPOSITE
            }
            StaticLayout.Builder.obtain(line,0,line.length,paint,width)
                .setAlignment(alignment).setTextDirection(direction)
                .setIncludePad(false)
                .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE).build()
        }
        return Paragraphs(parts,unit,m.width)
    }
    fun objectHeight(m: Mark) = if (m.kind==Kind.TEXT) textLayout(m).height else m.height

    fun hit(m: Mark, pos: Point, tolerance: Float): Boolean {
        val p=m.local(pos)
        val margin=tolerance/m.scale + (if (m.kind==Kind.TEXT) 0f else m.weight/2)
        if (abs(p.x)>m.width/2+margin || abs(p.y)>objectHeight(m)/2+margin) return false
        if (m.kind!=Kind.STROKE) return true
        if (m.points.size==1) return hypot(p.x,p.y)<=margin
        for (i in 1 until m.points.size) {
            val a=m.points[i-1]
            val v=m.points[i]-a
            val u=p-a
            val f=((v.x*u.x+v.y*u.y)/max(.000001f,v.x*v.x+v.y*v.y)).coerceIn(0f,1f)
            if (hypot(u.x-f*v.x,u.y-f*v.y)<=margin) return true
        }
        return false
    }
}
