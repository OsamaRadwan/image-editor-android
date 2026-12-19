package com.osama.stillframe.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource as tr
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.osama.stillframe.EditorViewModel
import com.osama.stillframe.R.string as S
import com.osama.stillframe.data.*
import com.osama.stillframe.editor.*
import com.osama.stillframe.export.*
import kotlin.math.*

import com.osama.stillframe.editor.Channel
@Composable
fun CropControls(vm:EditorViewModel,e:EditorState) {
    val r=e.recipe
    val bounds=r.axes.size(e.size)
    val box=r.visible(e.size)
    val ratio=e.session?.ratio
    var edge by rememberSaveable {mutableIntStateOf(-1)}
    val ratios=listOf(tr(S.free) to null,tr(S.original) to bounds.ratio.toFloat(),"1:1" to 1f,
        "4:3" to 4f/3,"3:4" to 3f/4,"16:9" to 16f/9,"9:16" to 9f/16)
    Rail {
        ratios.forEachIndexed { i,(label,value) ->
            val match=if (ratio==null || value==null) ratio==value else abs(ratio-value)<.00001f
            val active=if (e.session?.originalRatio==true) i==1 else i!=1 && match
            Choice(label,active) {vm.cropPreset(value,original=i==1)}
        }
    }
    Rail {
        Choice(tr(S.rotate_left),false,G.ROTATE_L) {vm.transform(Axes.CCW)}
        Choice(tr(S.rotate_right),false,G.ROTATE_R) {vm.transform(Axes.CW)}
        Choice(tr(S.flip_x),false,G.FLIP_X) {vm.transform(Axes.FlipX)}
        Choice(tr(S.flip_y),false,G.FLIP_Y) {vm.transform(Axes.FlipY)}
    }
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
        Detail(tr(S.crop_size,box.pixels),Modifier.weight(1f))
        TextButton(onClick={vm.cropPreset(null,true)}) {Text(tr(S.full))}
    }
    val names=listOf(S.left,S.top,S.right,S.bottom)
    val values=listOf(box.l.toInt(),box.t.toInt(),box.r.toInt(),box.b.toInt())
    val limits=listOf(0 until values[2],0 until values[3],(values[0]+1)..bounds.w,(values[1]+1)..bounds.h)
    Rail {
        names.forEachIndexed { index,name -> Choice(tr(S.adjust_value,tr(name),values[index]),false) {edge=index} }
    }
    if(edge in 0..3) NumberField(tr(names[edge]),values[edge],limits[edge],{edge=-1}) { n ->
        val v=values.toMutableList().apply {set(edge,n)}.map { it.toFloat() }
        vm.cropPreset(null)
        vm.preview(r.setCrop(Box(v[0],v[1],v[2],v[3]),e.size))
    }
}

fun Channel.label()=when(this) {
    Channel.BRIGHTNESS->S.brightness
    Channel.CONTRAST->S.contrast
    Channel.SATURATION->S.saturation
    Channel.WARMTH->S.warmth
    Channel.TINT->S.tint
}

@Composable
fun AdjustControls(vm:EditorViewModel,e:EditorState) {
    val r=e.recipe
    val a=r.adjustments
    Rail { for (c in Channel.entries) Choice(tr(c.label()),e.channel==c) {vm.setChannel(c)} }
    ValueSlider(tr(e.channel.label()),a[e.channel],-100..100,0) {
        vm.preview(r.copy(adjustments=a.change(e.channel,it)))
    }
    TextButton(onClick={vm.preview(r.copy(adjustments=Adjustments()))},enabled=a!=Adjustments()) {
        Glyph(G.RESET,17.dp);Spacer(Modifier.width(7.dp));Text(tr(S.reset_adjust))
    }
}
private fun Preset.label()=when(this) {
    Preset.NONE->S.filter_none
    Preset.MONOCHROME->S.mono
    Preset.SEPIA->S.sepia
    Preset.WARM->S.warm
    Preset.COOL->S.cool
    Preset.SOFT->S.soft
}
@Composable
fun FilterControls(vm:EditorViewModel,e:EditorState) {
    val r=e.recipe
    Rail {
        for (filter in Preset.entries) {
            val choice=filter==r.filter
            Column(Modifier.clip(RoundedCornerShape(13.dp)).clickable {vm.preview(r.copy(filter=filter))}
                .semantics {selected=choice}.padding(4.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                Thumbnail(e,Modifier.size(80.dp,62.dp)
                    .border(if (choice) 2.dp else 0.dp,if(choice)cs.primary else Color.Transparent,RoundedCornerShape(13.dp))
                    .padding(3.dp).clip(RoundedCornerShape(11.dp)),filter)
                Text(tr(filter.label()),Modifier.padding(top=3.dp),style=type.labelMedium,
                    color=if(choice)cs.primary else cs.onSurfaceVariant)
            }
        }
    }
    if (r.filter!=Preset.NONE) ValueSlider(tr(S.strength),r.strength,0..100,100) { vm.preview(r.copy(strength=it)) }
}

@Composable
fun BrushControls(vm:EditorViewModel,e:EditorState) {
    val pen=e.pen
    ColorRail(pen.color) {vm.pen(pen.copy(color=it))}
    ValueSlider(tr(S.weight),pen.dp.toInt(),1..60,5) {vm.pen(pen.copy(dp=it.toFloat()))}
    ValueSlider(tr(S.opacity),pen.opacity,1..100,100) {vm.pen(pen.copy(opacity=it))}
    Detail(tr(S.ink_help))
}
