package com.osama.stillframe.render

import com.osama.stillframe.editor.*
import kotlin.math.*

data class RenderPlan(val input: Pixels, val output: Pixels, val sample: Int, val peak: Long)

/** Preview remains live while exporting. Headroom below the bitmap ceiling is reserved for scratch. */
class MemoryPlanner(maxHeap: Long, val modern: Boolean) {
    val budget = minOf(160L shl 20,maxHeap/2)
    private val previewScratch = minOf(6L shl 20, budget/8)
    // Export recycles the full buffers before verification. Codec and app overhead have
    // the other half of the heap, in addition to this reserve for small bitmap work.
    val exportScratch = minOf(2L shl 20, budget/8)
    fun previewEdge(src: Source): Int {
        // Allow two overlapping previews, an interactive copy and a conversion buffer.
        val cap = sqrt((budget-previewScratch)/28.0).toInt().coerceAtLeast(1)
        return minOf(2048,src.upright.longEdge,cap)
    }
    /** An optional motion layer must fit beside both editable previews. */
    fun motionSize(src: Pixels, crop: Pixels, retained: Long, sourceEdge: Int): Pixels? {
        val scale=min(1.0,sourceEdge.toDouble()/src.longEdge)
        val edge=snap(crop.longEdge*scale).coerceIn(1,1024)
        val target=crop.fit(edge)
        return target.takeIf { retained+it.area*4+previewScratch<=budget }
    }
    fun decodeSize(src: Pixels, requested: Pixels): Pair<Pixels,Int> {
        if (modern) return requested to 1
        var factor=1
        while (src.w/(factor*2)>=requested.w && src.h/(factor*2)>=requested.h) factor*=2
        return Pixels((src.w+factor-1)/factor,(src.h+factor-1)/factor) to factor
    }
    fun estimate(src: Source, native: Pixels, out: Pixels, preview: Long): RenderPlan {
        require(native.contains(out))
        val upright = src.upright
        // A one-pixel short edge may have been rounded up. Infer scale from the defining edge.
        val scale = when {
            out==native -> 1.0
            native.w>=native.h && native.width(out.w)==out -> out.w.toDouble()/native.w
            native.height(out.h)==out -> out.h.toDouble()/native.h
            else -> out.w.toDouble()/native.w
        }
        fun edge(n: Int) = ceil(n*scale-1e-8).toInt().coerceIn(1,n)
        val (input,sample) = decodeSize(upright, Pixels(edge(upright.w),edge(upright.h)))
        val intermediate = if (src.wide) 12L else if (!modern && src.orientation!=1) 8L else 4L
        val peak = maxOf(input.area * intermediate, (input.area+out.area)*4) + preview + exportScratch
        return RenderPlan(input,out,sample,peak)
    }
    fun suggest(src: Source, native: Pixels, preview: Long, upper: Pixels = native): Pixels? {
        var low = 1
        var high = upper.longEdge
        var best: Pixels? = null
        while (low <= high) {
            val mid = (low+high)/2
            val size = native.fit(mid)
            if (estimate(src,native,size,preview).peak<=budget) {
                best=size
                low=mid+1
            } else high=mid-1
        }
        return best
    }
}
