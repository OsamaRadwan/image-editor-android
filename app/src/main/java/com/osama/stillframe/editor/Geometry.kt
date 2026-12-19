package com.osama.stillframe.editor

import kotlinx.serialization.Serializable
import kotlin.math.*

fun snap(value: Double): Int = floor(value + 0.5).toInt()

@Serializable
data class Pixels(val w: Int, val h: Int) {
    init { require(w > 0 && h > 0) }
    val area get() = w.toLong() * h
    val longEdge get() = max(w, h)
    val ratio get() = w.toDouble() / h
    fun width(value: Int): Pixels {
        val x = value.coerceIn(1, w)
        return Pixels(x, snap(x / ratio).coerceIn(1, h))
    }
    fun height(value: Int): Pixels {
        val y = value.coerceIn(1, h)
        return Pixels(snap(y * ratio).coerceIn(1, w), y)
    }
    fun fit(edge: Int) = if (w >= h) width(edge) else height(edge)
    fun contains(size: Pixels) = w >= size.w && h >= size.h
    override fun toString() = "$w × $h"
}

@Serializable
data class Point(val x: Float, val y: Float) {
    operator fun plus(p: Point) = Point(x + p.x, y + p.y)
    operator fun minus(p: Point) = Point(x - p.x, y - p.y)
    operator fun times(f: Float) = Point(x * f, y * f)
    fun rotate(deg: Float): Point {
        val r = Math.toRadians(deg.toDouble())
        return Point((x * cos(r) - y * sin(r)).toFloat(), (x * sin(r) + y * cos(r)).toFloat())
    }
    fun valid() = x.isFinite() && y.isFinite() && abs(x) <= 1e6f && abs(y) <= 1e6f
    companion object { val Zero = Point(0f, 0f) }
}

/** Signed permutation of the axes. Translation is derived from the source size. */
@Serializable
data class Axes(val a: Int = 1, val b: Int = 0, val c: Int = 0, val d: Int = 1) {
    init {
        require(listOf(a,b,c,d).all { it in -1..1 })
        require(a*a+b*b == 1 && c*c+d*d == 1 && a*c+b*d == 0)
    }
    val winding get() = a*d - b*c
    fun size(src: Pixels) = if (a == 0) Pixels(src.h, src.w) else src
    fun inverse() = Axes(a,c,b,d)
    fun then(next: Axes) = Axes(
        next.a*a + next.b*c, next.a*b + next.b*d,
        next.c*a + next.d*c, next.c*b + next.d*d
    )
    fun vector(p: Point) = Point(a*p.x + b*p.y, c*p.x + d*p.y)
    fun origin(src: Pixels) = Point(
        if (a+b < 0) size(src).w.toFloat() else 0f,
        if (c+d < 0) size(src).h.toFloat() else 0f
    )
    fun map(p: Point, src: Pixels) = vector(p) + origin(src)
    fun unmap(p: Point, src: Pixels) = inverse().vector(p - origin(src))
    fun mapBox(rect: Box, src: Pixels): Box =
        Box.corners(map(rect.start,src), map(rect.end,src))
    companion object {
        val Id = Axes()
        val CW = Axes(0,-1,1,0)
        val CCW = CW.inverse()
        val FlipX = Axes(-1,0,0,1)
        val FlipY = Axes(1,0,0,-1)
        fun exif(orientation: Int) = when (orientation) {
            2 -> FlipX
            3 -> Axes(-1,0,0,-1)
            4 -> FlipY
            5 -> Axes(0,1,1,0)
            6 -> CW
            7 -> Axes(0,-1,-1,0)
            8 -> CCW
            else -> Id
        }
    }
}

data class Box(val l: Float, val t: Float, val r: Float, val b: Float) {
    val w get() = r - l
    val h get() = b - t
    val start get() = Point(l,t)
    val end get() = Point(r,b)
    val center get() = (start + end) * .5f
    val pixels get() = Pixels(w.roundToInt().coerceAtLeast(1), h.roundToInt().coerceAtLeast(1))
    fun contains(p: Point) = p.x in l..r && p.y in t..b
    fun shifted(p: Point, bounds: Pixels): Box {
        val x = (l+p.x).coerceIn(0f, max(0f,bounds.w-w))
        val y = (t+p.y).coerceIn(0f, max(0f,bounds.h-h))
        return Box(x,y,x+w,y+h)
    }
    fun fitRatio(ratio: Float): Box {
        if (ratio <= 0f) return this
        val halfW = min(w, h*ratio) * .5f
        val halfH = halfW / ratio
        val p = center
        return Box(p.x-halfW,p.y-halfH,p.x+halfW,p.y+halfH)
    }
    /** Corners in clockwise order. Corner 4 moves the whole crop. */
    fun drag(corner: Int, delta: Point, bounds: Pixels, ratio: Float?): Box {
        if (corner == 4) return shifted(delta,bounds)
        val sx = if (corner == 0 || corner == 3) -1 else 1
        val sy = if (corner < 2) -1 else 1
        val anchor = Point(if (sx < 0) r else l, if (sy < 0) b else t)
        val maxW = if (sx < 0) anchor.x else bounds.w - anchor.x
        val maxH = if (sy < 0) anchor.y else bounds.h - anchor.y
        var width = (w + sx*delta.x).coerceIn(1f, max(1f,maxW))
        var height = (h + sy*delta.y).coerceIn(1f, max(1f,maxH))
        if (ratio != null && ratio > 0f) {
            width = (if (abs(delta.x) > abs(delta.y)) width else height*ratio)
                .coerceAtMost(min(maxW,maxH*ratio)).coerceAtLeast(1f)
            height = (width/ratio).coerceAtLeast(1f)
        }
        return corners(anchor, Point(anchor.x+sx*width,anchor.y+sy*height))
    }
    companion object {
        fun full(s: Pixels) = Box(0f,0f,s.w.toFloat(),s.h.toFloat())
        fun corners(p: Point,q: Point) = Box(min(p.x,q.x),min(p.y,q.y),max(p.x,q.x),max(p.y,q.y))
    }
}

@Serializable
data class Crop(val left: Double = 0.0, val top: Double = 0.0, val right: Double = 1.0, val bottom: Double = 1.0) {
    init {
        require(left in 0.0..1.0 && right in 0.0..1.0 && left < right)
        require(top in 0.0..1.0 && bottom in 0.0..1.0 && top < bottom)
    }
    fun box(source: Pixels): Box {
        val l = snap(left*source.w).coerceIn(0,source.w-1)
        val t = snap(top*source.h).coerceIn(0,source.h-1)
        return Box(l.toFloat(), t.toFloat(), snap(right*source.w).coerceIn(l+1,source.w).toFloat(),
            snap(bottom*source.h).coerceIn(t+1,source.h).toFloat())
    }
    fun visible(src: Pixels, axes: Axes) = axes.mapBox(box(src),src)
    companion object {
        fun fromVisible(visible: Box, src: Pixels, axes: Axes): Crop {
            val p = axes.inverse().mapBox(visible,axes.size(src))
            val l = snap(p.l.toDouble()).coerceIn(0,src.w-1)
            val t = snap(p.t.toDouble()).coerceIn(0,src.h-1)
            return Crop(l.toDouble()/src.w, t.toDouble()/src.h,
                snap(p.r.toDouble()).coerceIn(l+1,src.w).toDouble()/src.w,
                snap(p.b.toDouble()).coerceIn(t+1,src.h).toDouble()/src.h)
        }
    }
}

/** A viewport is never persisted in the edit recipe. */
data class Viewport(val zoom: Float = 1f, val pan: Point = Point.Zero) {
    fun matrix(area: Pixels, visible: Box, inset: Float): ViewMap {
        val fit = min(max(1f,area.w-2*inset)/visible.w, max(1f,area.h-2*inset)/visible.h)
        val scale = fit * zoom
        val cx = max(0f,(visible.w*scale-area.w+2*inset)/2)
        val cy = max(0f,(visible.h*scale-area.h+2*inset)/2)
        val offset = Point(pan.x.coerceIn(-cx,cx), pan.y.coerceIn(-cy,cy))
        val center = Point(area.w/2f,area.h/2f)
        return ViewMap(scale,center + offset - visible.center*scale,center,offset)
    }
    /** Intersect the crop with the actual viewport before placing a new annotation. */
    fun insertionArea(area: Pixels, visible: Box, inset: Float): Box {
        val map=matrix(area,visible,inset)
        val min=map.image(Point.Zero)
        val max=map.image(Point(area.w.toFloat(),area.h.toFloat()))
        val clipped=Box(maxOf(min.x,visible.l),maxOf(min.y,visible.t),
            minOf(max.x,visible.r),minOf(max.y,visible.b))
        return if (clipped.w>0f && clipped.h>0f) clipped else visible
    }
    /** Scale the visible offset with the image, using only the part of the pan that was on screen. */
    fun zoomAtCenter(area: Pixels, visible: Box, inset: Float, factor: Float): Viewport {
        val map = matrix(area,visible,inset)
        val next = gesture(map,map.center,Point.Zero,factor)
        if (next.zoom == 1f) return Viewport()
        return next.copy(pan=next.matrix(area,visible,inset).pan)
    }
    fun gesture(map: ViewMap, focus: Point, move: Point, factor: Float): Viewport {
        val next = (zoom * factor).coerceIn(1f,16f)
        if (next <= 1.00001f) return Viewport()
        val anchor = focus - map.center
        return Viewport(next, anchor + move - (anchor-map.pan)*(next/zoom))
    }
}
data class ViewMap(val scale: Float, val origin: Point, val center: Point, val pan: Point) {
    fun screen(p: Point) = p*scale + origin
    fun image(p: Point) = (p - origin)*(1f/scale)
    fun document(p: Point, axes: Axes, size: Pixels) = axes.unmap(image(p),size)
}
