package com.osama.stillframe.editor

import kotlinx.serialization.Serializable

@Serializable
enum class Preset { NONE, MONOCHROME, SEPIA, WARM, COOL, SOFT }
enum class Channel { BRIGHTNESS, CONTRAST, SATURATION, WARMTH, TINT }

@Serializable
data class Adjustments(
    val brightness: Int = 0, val contrast: Int = 0, val saturation: Int = 0,
    val warmth: Int = 0, val tint: Int = 0
) {
    init { require(listOf(brightness,contrast,saturation,warmth,tint).all { it in -100..100 }) }
    operator fun get(which: Channel): Int = when(which) {
        Channel.BRIGHTNESS -> brightness
        Channel.CONTRAST -> contrast
        Channel.SATURATION -> saturation
        Channel.WARMTH -> warmth
        Channel.TINT -> tint
    }
    fun change(which: Channel, n: Int) = when(which) {
        Channel.BRIGHTNESS -> copy(brightness=n)
        Channel.CONTRAST -> copy(contrast=n)
        Channel.SATURATION -> copy(saturation=n)
        Channel.WARMTH -> copy(warmth=n)
        Channel.TINT -> copy(tint=n)
    }
}

/** Affine 4x5 matrix, in 8-bit component units. No intermediate clipping. */
object ColorTransform {
    private val luma = floatArrayOf(.2126f,.7152f,.0722f)
    private fun identity() = FloatArray(20) { if (it % 6 == 0) 1f else 0f }
    private fun preset(p: Preset): FloatArray {
        val m = identity()
        when (p) {
            Preset.NONE -> Unit
            Preset.MONOCHROME -> repeat(3) { luma.copyInto(m,it*5) }
            Preset.SEPIA -> {
                floatArrayOf(.393f,.769f,.189f).copyInto(m,0)
                floatArrayOf(.349f,.686f,.168f).copyInto(m,5)
                floatArrayOf(.272f,.534f,.131f).copyInto(m,10)
            }
            Preset.WARM, Preset.COOL -> {
                val dir = if (p==Preset.WARM) 1f else -1f
                m[0] += .06f*dir; m[12] -= .06f*dir
                m[4] = 4f*dir; m[14] = -4f*dir
            }
            Preset.SOFT -> repeat(3) { m[it*6]=.9f; m[it*5+4]=12.75f }
        }
        return m
    }

    fun matrix(preset: Preset, strength: Int, a: Adjustments): FloatArray {
        val base = preset(preset)
        val id = identity()
        val f = strength.coerceIn(0,100)/100f
        val input = FloatArray(20) { id[it] + (base[it]-id[it])*f }
        val q = 1f+a.saturation/100f
        val k = 1f+a.contrast/100f
        val w = a.warmth/100f
        val t = a.tint/100f
        val shift = floatArrayOf(20*w+10*t,-20*t,-20*w+10*t)
        val out = identity()
        for (j in 0..4) {
            val lum = luma[0]*input[j]+luma[1]*input[5+j]+luma[2]*input[10+j]
            for (i in 0..2) {
                val at = 5*i+j
                out[at] = k*(q*input[at]+(1-q)*lum)
                if (j == 4) out[at] += k*shift[i]+127.5f*(1-k+a.brightness/100f)
            }
        }
        return out
    }
}
