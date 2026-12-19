package com.osama.stillframe.editor

import java.util.UUID
import kotlinx.serialization.Serializable
import kotlin.math.*

const val MAX_FILE = 100L * 1024 * 1024
const val MAX_PIXELS = 100_000_000L
const val MAX_EDGE = 32_768
const val SCHEMA = 2
const val MAX_OBJECTS = 4000
const val MAX_POINTS = 300_000

@Serializable
data class Source(
    val name: String, val mime: String, val bytes: Long, val fingerprint: String,
    val raw: Pixels, val upright: Pixels, val orientation: Int,
    val alpha: Boolean, val wide: Boolean = false,
    val file: String = "source.bin", val colorSpace: String = "SDR-sRGB-8",
    val orientationPolicy: String = "platform28-matrix26"
) {
    fun validate() {
        require(file == "source.bin" && bytes in 1..MAX_FILE && name.length <= 255)
        require(fingerprint.matches(Regex("[a-f0-9]{64}")))
        require(raw.area <= MAX_PIXELS && raw.longEdge <= MAX_EDGE && orientation in 1..8)
        require(upright == Axes.exif(orientation).size(raw))
        require(mime in listOf("image/jpeg","image/png","image/webp"))
        require(colorSpace == "SDR-sRGB-8" && orientationPolicy == "platform28-matrix26")
    }
}

@Serializable enum class Kind { TEXT, STROKE, ARROW, RECTANGLE, ELLIPSE }
@Serializable enum class Align { LEFT, CENTER, RIGHT }

/** Geometry in local document units, anchored to an upright source pixel. */
@Serializable
data class Mark(
    val id: String = UUID.randomUUID().toString(),
    val kind: Kind, val at: Point, val width: Float, val height: Float,
    val color: Int, val opacity: Int = 100, val weight: Float = 4f,
    val angle: Float = 0f, val scale: Float = 1f, val basis: Axes = Axes.Id,
    val filled: Boolean = false, val text: String = "", val bold: Boolean = false,
    val align: Align = Align.CENTER, val points: List<Point> = emptyList()
) {
    fun local(p: Point) = basis.inverse().vector((p-at).rotate(-angle)) * (1f/scale)
    fun document(p: Point) = at + basis.vector(p*scale).rotate(angle)
    fun valid(): Boolean = id.length in 1..80 && at.valid() && angle.isFinite() && abs(angle) <= 1e6f &&
        width in .001f..100000f && height in .001f..100000f && weight in .001f..32768f &&
        opacity in 0..100 && scale in .01f..100f && text.length <= 2000 &&
        (kind != Kind.TEXT || text.isNotBlank()) && points.size <= MAX_POINTS &&
        (kind == Kind.STROKE) == points.isNotEmpty() && points.all { it.valid() }
    companion object {
        fun stroke(points: List<Point>, ink: Int, width: Float, opacity: Int): Mark {
            require(points.isNotEmpty())
            val l = points.minOf { it.x }; val t = points.minOf { it.y }
            val r = points.maxOf { it.x }; val b = points.maxOf { it.y }
            val ctr = Point((l+r)/2,(t+b)/2)
            return Mark(kind=Kind.STROKE,at=ctr,width=max(.01f,r-l),height=max(.01f,b-t),
                color=ink,weight=width,opacity=opacity,points=points.map { it-ctr })
        }
    }
}

@Serializable
data class Recipe(
    val axes: Axes = Axes.Id, val crop: Crop = Crop(),
    val adjustments: Adjustments = Adjustments(), val filter: Preset = Preset.NONE,
    val strength: Int = 100, val objects: List<Mark> = emptyList(),
    val filterVersion: Int = 1, val rendererVersion: Int = 1
) {
    fun visible(src: Pixels) = crop.visible(src,axes)
    fun native(src: Pixels) = visible(src).pixels
    fun transform(op: Axes) = copy(axes=axes.then(op))
    fun setCrop(rect: Box, src: Pixels) = copy(crop=Crop.fromVisible(rect,src,axes))
    fun find(id: String?) = objects.firstOrNull { it.id == id }
    fun put(item: Mark): Recipe {
        val i = objects.indexOfFirst { it.id == item.id }
        return copy(objects=if (i < 0) objects+item else objects.toMutableList().apply { set(i,item) })
    }
    fun delete(id: String) = copy(objects=objects.filterNot { it.id==id })
    fun reorder(id: String, direction: Int): Recipe {
        val i = objects.indexOfFirst { it.id==id }
        if (i < 0 || i+direction !in objects.indices) return this
        return copy(objects=objects.toMutableList().apply { add(i+direction, removeAt(i)) })
    }
    fun validate() {
        require(filterVersion == 1 && rendererVersion == 1 && strength in 0..100)
        require(objects.size <= MAX_OBJECTS && objects.map { it.id }.toSet().size == objects.size)
        require(objects.sumOf { it.points.size.toLong() } <= MAX_POINTS)
        require(objects.all { it.valid() })
    }
}

@Serializable enum class Format(val ext: String, val mime: String) {
    JPEG("jpg","image/jpeg"), PNG("png","image/png"), WEBP("webp","image/webp")
}
@Serializable enum class Destination { GALLERY, DOCUMENT }

@Serializable
data class Output(
    val stem: String, val size: Pixels, val format: Format = Format.JPEG,
    val quality: Int = 90, val lossless: Boolean = false,
    val background: Int = -1, val destination: Destination = Destination.GALLERY
) {
    val filename get() = cleanStem(stem) + "." + format.ext
    fun validFor(bounds: Pixels) = quality in 1..100 && bounds.contains(size) &&
        (bounds.width(size.w) == size || bounds.height(size.h) == size) &&
        cleanStem(stem).isNotBlank() && stem.length <= 128
    companion object {
        fun cleanStem(value: String) = value.filter { it.code >= 32 && it !in "/\\:*?\"<>|" }
            .trim(' ','.').take(72)
        fun original(name: String) = cleanStem(name.substringBeforeLast('.')).take(60).ifBlank {"Image"} + "_edited"
    }
}

@Serializable
data class Project(
    val id: String = UUID.randomUUID().toString(), val name: String, val source: Source,
    val created: Long = System.currentTimeMillis(), val modified: Long = created,
    val revision: Long = 0, val savedRevision: Long = 0, val recipe: Recipe = Recipe(),
    val output: Output? = null, val schema: Int = SCHEMA, val migrations: List<Int> = emptyList()
) {
    val size get() = source.upright
    val native get() = recipe.native(size)
    fun validate() {
        require(schema==SCHEMA && UUID.fromString(id).toString()==id)
        require(revision >= 0 && revision < Long.MAX_VALUE && savedRevision in 0..revision)
        require(name.isNotBlank() && name.length <= 120 && created >= 0 && modified >= 0)
        source.validate()
        recipe.validate()
        require(output == null || output.validFor(native))
    }
    fun edited(next: Recipe): Project {
        val nextSize = next.native(size)
        val resized = if (native==nextSize) output else output?.copy(size=nextSize)
        return copy(recipe=next, revision=revision+1, modified=System.currentTimeMillis(),output=resized)
    }
}

enum class Tool(val session: Boolean) {
    CROP(true), ADJUST(true), FILTERS(true), TEXT(true), DRAW(false), SHAPES(false), OBJECTS(false)
}

/** Opening and working copies share unchanged immutable lists. */
data class ToolSession(val tool: Tool, val opening: Recipe, val working: Recipe = opening,
                       val textId: String? = null, val ratio: Float? = null, val originalRatio: Boolean=false,
                       val openingView: Viewport=Viewport()) {
    fun resolved(apply: Boolean): Recipe {
        if (!apply) return opening
        if (tool == Tool.TEXT && textId != null && working.find(textId)?.text?.isBlank()==true)
            return opening
        return working
    }
}
