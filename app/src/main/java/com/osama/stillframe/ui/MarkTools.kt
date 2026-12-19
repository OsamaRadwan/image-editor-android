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

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.window.Dialog

@Composable
fun TextControls(vm:EditorViewModel,e:EditorState) {
    val m=e.selected ?: return
    val label=tr(S.add_text)
    OutlinedTextField(value=m.text,onValueChange={vm.put(m.copy(text=it.take(2000)))},
        modifier=Modifier.fillMaxWidth().semantics { contentDescription=label },
        placeholder={Text(label)},minLines=1,maxLines=4,shape=RoundedCornerShape(14.dp))
    Rail {
        Choice(tr(S.regular),!m.bold) {vm.put(m.copy(bold=false))}
        Choice(tr(S.bold),m.bold) {vm.put(m.copy(bold=true))}
        val labels=listOf(S.left,S.center,S.right)
        Align.entries.forEach { a -> Choice(tr(labels[a.ordinal]),a==m.align) { vm.put(m.copy(align=a)) } }
    }
    if (m.text.isBlank()) Detail(tr(S.type_first))
    Properties(vm,e,m)
}

@Composable
fun ObjectControls(vm:EditorViewModel,e:EditorState) {
    val objects=e.recipe.objects
    var chooser by rememberSaveable {mutableStateOf(false)}
    val mark=e.selected
    if(e.tool==Tool.SHAPES) Rail {
        for (kind in listOf(Kind.ARROW,Kind.RECTANGLE,Kind.ELLIPSE))
            Choice(tr(kind.label()),false,kind.glyph()) { vm.add(kind) }
    }
    if (objects.isEmpty() && e.tool==Tool.OBJECTS) Detail(tr(S.object_empty))
    if (objects.isNotEmpty()) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            if (mark!=null) {
                Text(tr(mark.kind.label()),Modifier.weight(1f),style=type.titleSmall)
                IconAction(G.DELETE,S.delete_object){vm.prompt(Prompt.DELETE_MARK)}
            } else Spacer(Modifier.weight(1f))
            TextButton(onClick={chooser=true}) {
                Glyph(G.OBJECTS,18.dp)
                Spacer(Modifier.width(6.dp))
                Text(tr(S.objects)+" (${objects.size})")
            }
        }
        if (mark==null) Detail(tr(S.select_help)) else {
            if (mark.kind==Kind.TEXT) Choice(tr(S.edit_text),false,G.TEXT) { vm.choose(Tool.TEXT,mark) }
            Properties(vm,e,mark)
        }
    }
    if(chooser) Dialog(onDismissRequest={chooser=false}) {
        Surface(shape=RoundedCornerShape(24.dp),color=cs.surfaceContainer) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Heading(tr(S.select_object),Modifier.weight(1f))
                    IconAction(G.CLOSE,S.close){chooser=false}
                }
                LazyColumn(Modifier.heightIn(max=480.dp)) {
                    itemsIndexed(objects.asReversed(),key={_,m->m.id}) { index,m ->
                        val selected=m.id==mark?.id
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                            .background(if(selected)cs.primaryContainer else Color.Transparent)
                            .clickable {vm.select(m.id);chooser=false}.semantics {this.selected=selected}
                            .heightIn(min=56.dp).padding(10.dp),verticalAlignment=Alignment.CenterVertically,
                            horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                            Glyph(m.kind.glyph(),21.dp)
                            Column(Modifier.weight(1f)) {
                                Text(tr(S.object_title,tr(m.kind.label()),objects.size-index))
                                if(m.kind==Kind.TEXT) Text(m.text,maxLines=1,overflow=TextOverflow.Ellipsis,
                                    style=type.bodySmall)
                            }
                            Box(Modifier.size(20.dp).background(Color(m.color),CircleShape).border(1.dp,cs.outline,CircleShape))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Properties(vm: EditorViewModel,e:EditorState,m:Mark) {
    var tab by rememberSaveable(m.id) { mutableIntStateOf(0) }
    DisposableEffect(m.id) {onDispose { vm.live(null) }}
    val options=listOf(S.style,S.move,S.resize,S.rotate,S.order)
    Rail {
        for(i in options.indices) if (i!=4 || e.session==null)
            Choice(tr(options[i]),tab==i) { tab=i }
    }
    val dims=e.size
    val axes=e.recipe.axes
    val visual=axes.size(dims)
    val pos=axes.map(m.at,dims)
    // Hold drag previews outside history until the control is released.
    @Composable fun slider(label:Int,n:Int,range:IntRange,reset:Int?=null,change:(Int)->Mark) {
        ValueSlider(tr(label),n,range,reset,finished=vm::finishLive) { vm.live(change(it)) }
    }
    when(tab) {
        0 -> {
            ColorRail(m.color) { vm.put(m.copy(color=it)) }
            if(m.kind==Kind.ELLIPSE || m.kind==Kind.RECTANGLE) Rail {
                Choice(tr(S.outline),!m.filled) {vm.put(m.copy(filled=false))}
                Choice(tr(S.fill),m.filled) {vm.put(m.copy(filled=true))}
            }
            if (!m.filled) {
                val cap=if(m.kind==Kind.TEXT) min(32768,max(64,visual.longEdge/2)) else max(50,visual.longEdge/8)
                slider(if (m.kind==Kind.TEXT) S.size else S.weight,m.weight.roundToInt().coerceAtLeast(1),
                    1..max(cap,m.weight.roundToInt())) { m.copy(weight=it.toFloat()) }
            }
            slider(S.opacity,m.opacity,1..100,100) {m.copy(opacity=it)}
        }
        1 -> {
            fun move(v:Point) { vm.put(EditReducer.move(m,axes.inverse().vector(v),dims)) }
            Rail {
                IconAction(G.LEFT,S.move_left) { move(Point(-1f,0f)) }
                IconAction(G.UP,S.move_up) { move(Point(0f,-1f)) }
                IconAction(G.DOWN,S.move_down) { move(Point(0f,1f)) }
                IconAction(G.RIGHT,S.move_right) { move(Point(1f,0f)) }
                Choice(tr(S.center),false) { vm.put(m.copy(at=axes.unmap(e.recipe.visible(dims).center,dims))) }
            }
            slider(S.position_x,pos.x.roundToInt(),0..visual.w) {m.copy(at=axes.unmap(pos.copy(x=it.toFloat()),dims))}
            slider(S.position_y,pos.y.roundToInt(),0..visual.h) {m.copy(at=axes.unmap(pos.copy(y=it.toFloat()),dims))}
        }
        2 -> {
            val pct=(m.scale*100).roundToInt()
            slider(S.scale,pct,1..max(500,pct),100) {m.copy(scale=it/100f)}
            if (m.kind!=Kind.STROKE) {
                slider(S.width,max(1,m.width.roundToInt()),1..max(visual.longEdge,m.width.roundToInt())) {
                    m.copy(width=it.toFloat())
                }
                if (m.kind!=Kind.TEXT) slider(S.height,max(1,m.height.roundToInt()),
                    1..max(visual.longEdge,m.height.roundToInt())) {m.copy(height=it.toFloat())}
            }
        }
        3 -> {
            val n=m.angle*axes.winding
            Rail {
                Choice(tr(S.rotate_by,-90),false,G.ROTATE_L) {vm.put(m.copy(angle=(m.angle-90*axes.winding)%360))}
                Choice(tr(S.rotate_by,90),false,G.ROTATE_R) {vm.put(m.copy(angle=(m.angle+90*axes.winding)%360))}
            }
            slider(S.rotate,n.roundToInt().coerceIn(-360,360),-360..360,0) {m.copy(angle=it*axes.winding.toFloat())}
        }
        4 -> {
            val items=e.recipe.objects
            val index=items.indexOfFirst {it.id==m.id}
            Detail(tr(S.order_label,index+1,items.size))
            Rail {
                Choice(tr(S.bring),false,G.UP,enabled=index<items.lastIndex) {vm.order(1)}
                Choice(tr(S.send),false,G.DOWN,enabled=index>0) {vm.order(-1)}
            }
        }
    }
    if (e.session?.opening?.find(m.id)!=null)
        TextButton(onClick={vm.prompt(Prompt.DELETE_MARK)}) {Text(tr(S.delete_object),color=cs.error)}
}
