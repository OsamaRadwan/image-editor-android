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
import androidx.compose.ui.draw.drawWithContent
import android.graphics.Paint as LabelPaint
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

import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalDensity

@Composable
fun Editor(vm:EditorViewModel,e:EditorState) {
    val keyboard=WindowInsets.ime.getBottom(LocalDensity.current)>0
    val typing=keyboard && e.tool==Tool.TEXT
    val motion=remember(e.project.id,e.tool) { ViewportMotion() }
    Column(Modifier.fillMaxSize()) {
        if (!typing) EditorBar(vm,e)
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val availableWidth=maxWidth
            val availableHeight=maxHeight
            val landscape=availableWidth>=640.dp && availableWidth>availableHeight*1.15f
            val panel=if (wideText) 400.dp else 335.dp
            if (landscape) Row(Modifier.fillMaxSize()) {
                Column(Modifier.weight(1f)) {
                    WorkCanvas(vm,e,motion,Modifier.fillMaxWidth().weight(1f))
                    if (!typing) ViewStrip(vm,e,motion)
                }
                Surface(Modifier.width(panel.coerceAtMost(availableWidth*.52f)).fillMaxHeight(),color=cs.surfaceContainerLow) {
                    if (e.tool==null) Tools(vm,e,true)
                    else ActiveTool(vm,e,Modifier.fillMaxSize(),compactInput=typing && availableHeight<170.dp)
                }
            } else Column(Modifier.fillMaxSize()) {
                val editing=e.tool!=null
                val compact=editing && (availableHeight<360.dp || keyboard)
                val panelHeight=when {
                    compact -> (availableHeight*.67f).coerceAtMost(330.dp)
                    else -> (availableHeight*.48f).coerceAtMost(if (wideText) 362.dp else 308.dp)
                }
                WorkCanvas(vm,e,motion,Modifier.weight(1f).fillMaxWidth())
                if(!compact) ViewStrip(vm,e,motion)
                Surface(color=cs.surfaceContainerLow) {
                    if (!editing) Tools(vm,e,false) else ActiveTool(vm,e,Modifier.fillMaxWidth().height(panelHeight))
                }
            }
        }
    }
}

@Composable
private fun EditorBar(vm:EditorViewModel,e:EditorState) {
    var menu by remember {mutableStateOf(false)}
    val active=!e.compare && e.session==null && e.liveMark==null
    Row(Modifier.fillMaxWidth().padding(horizontal=4.dp,vertical=6.dp),
        verticalAlignment=Alignment.CenterVertically) {
        IconAction(G.BACK,S.back) {vm.back()}
        Spacer(Modifier.weight(1f))
        IconAction(G.UNDO,S.undo,enabled=active && e.canUndo) { vm.undo() }
        IconAction(G.REDO,S.redo,enabled=active && e.canRedo) { vm.undo(true) }
        Spacer(Modifier.weight(1f))
        if (wideText) IconAction(G.EXPORT,S.export,enabled=active,action=vm::showExport)
        else Button(onClick=vm::showExport,enabled=active,modifier=Modifier.heightIn(min=48.dp),
            contentPadding=PaddingValues(horizontal=17.dp,vertical=8.dp)) {
            Text(tr(S.export),fontWeight=FontWeight.SemiBold)
            Spacer(Modifier.width(7.dp)); Glyph(G.EXPORT,17.dp)
        }
        Box {
            IconAction(G.MORE,S.more,enabled=active) { menu=true }
            DropdownMenu(menu,onDismissRequest={menu=false}) {
                DropdownMenuItem(text={Text(tr(S.reset_all))},leadingIcon={Glyph(G.RESET,19.dp)},
                    enabled=e.project.recipe!=Recipe(),onClick={menu=false;vm.prompt(Prompt.RESET)})
                DropdownMenuItem(text={Text(tr(S.objects))},leadingIcon={Glyph(G.OBJECTS,19.dp)},
                    onClick={menu=false;vm.choose(Tool.OBJECTS)})
            }
        }
    }
    val msg=tr(when {e.saveError->S.failed;e.dirty->S.saving;else->S.saved})
    val dimensions=if (e.compare) e.size else e.recipe.native(e.size)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal=16.dp)
        .padding(bottom=9.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(7.dp).background(when {e.saveError->cs.error;e.dirty->cs.primary;else->cs.secondary},CircleShape))
        Text(msg,Modifier.semantics {liveRegion=LiveRegionMode.Polite},style=type.labelMedium,
            color=if(e.saveError) cs.error else cs.onSurfaceVariant)
        if (e.saveError) TextButton(onClick=vm::retrySave) {Text(tr(S.retry))}
        Text("·",color=cs.outline)
        Text(tr(S.px,dimensions),style=type.labelMedium.copy(textDirection=TextDirection.Ltr),color=cs.onSurfaceVariant)
    }
}

@Composable
private fun ZoomAmount(current:Float, motion:ViewportMotion) {
    val percent=(current*100).roundToInt()
    val density=LocalDensity.current
    val resources=LocalContext.current.resources
    val style=type.labelMedium
    val tint=cs.onSurfaceVariant
    val paint=remember(density,style,tint) {
        LabelPaint(LabelPaint.ANTI_ALIAS_FLAG or LabelPaint.SUBPIXEL_TEXT_FLAG).apply {
            color=tint.toArgb()
            textSize=with(density) { style.fontSize.toPx() }
            typeface=android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL)
            letterSpacing=with(density) { style.letterSpacing.toPx() }/textSize
            textAlign=LabelPaint.Align.CENTER
        }
    }
    // Keep the stable Text node for accessibility. During a pinch only repaint
    // the moving value. Relayout and publish its final value once at lift.
    Text(tr(S.zoom_percent,percent),style=style,textAlign=TextAlign.Center,color=tint,
        modifier=Modifier.widthIn(min=42.dp*density.fontScale.coerceAtLeast(1f))
            .graphicsLayer().followMotion(motion,label=true).drawWithContent {
                val live=motion.value?.let { (it.zoom*100).roundToInt() }
                if (live==null || live==percent) drawContent()
                else {
                    val y=center.y-(paint.ascent()+paint.descent())*.5f
                    drawContext.canvas.nativeCanvas.drawText(resources.getString(S.zoom_percent,live),center.x,y,paint)
                }
            })
}

@Composable
private fun ViewStrip(vm:EditorViewModel,e:EditorState,motion:ViewportMotion) {
    val zoom=if (e.compare) 1f else e.view.zoom
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal=8.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(3.dp)) {
        if (wideText) IconAction(G.FIT,S.fit,enabled=!e.compare) { vm.view(Viewport()) }
        else TextButton(onClick={vm.view(Viewport())},enabled=!e.compare,contentPadding=PaddingValues(horizontal=9.dp)) {
            Glyph(G.FIT,18.dp); Spacer(Modifier.width(6.dp)); Text(tr(S.fit))
        }
        IconAction(G.MINUS,S.zoom_out,!e.compare && zoom>1f) {
            vm.zoomBy(1f/1.4f)
        }
        ZoomAmount(zoom,motion)
        IconAction(G.PLUS,S.zoom_in,!e.compare && zoom<16f) {
            vm.zoomBy(1.4f)
        }
        if (wideText) IconAction(G.COMPARE,if (e.compare) S.show_edit else S.compare,active=e.compare,action=vm::compare)
        else TextButton(onClick=vm::compare,modifier=Modifier.semantics {selected=e.compare},
            contentPadding=PaddingValues(horizontal=10.dp)) {
            Glyph(G.COMPARE,19.dp); Spacer(Modifier.width(6.dp))
            Text(tr(if (e.compare) S.show_edit else S.compare))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Tools(vm:EditorViewModel,e:EditorState,wide:Boolean) {
    @Composable fun button(tool:Tool, cell:Modifier=Modifier.widthIn(min=90.dp)) {
        Surface(onClick={vm.choose(tool)},enabled=!e.compare,color=Color.Transparent,
            shape=RoundedCornerShape(16.dp),modifier=cell) {
            Column(Modifier.padding(horizontal=if(wide) 7.dp else 2.dp,vertical=13.dp),horizontalAlignment=Alignment.CenterHorizontally,
                verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Glyph(tool.glyph(),24.dp,if(e.compare)cs.outline else cs.onSurface)
                Text(tr(tool.label()),style=type.labelMedium,color=if(e.compare)cs.outline else cs.onSurface)
            }
        }
    }
    if (wide) Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Heading(tr(S.tools))
        FlowRow(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(3.dp)) {
            for (tool in Tool.entries) button(tool)
        }
    } else BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal=4.dp,vertical=4.dp)) {
        // A uniform cell fits seven labeled controls on a normal phone. Keep full touch
        // targets and fit whole cells when large text or a narrow window needs it.
        val fontScale=LocalDensity.current.fontScale.coerceAtLeast(1f)
        val minWidth=54.dp*fontScale
        val visibleCount=(maxWidth/minWidth).toInt().coerceIn(1,Tool.entries.size)
        val cell=(maxWidth/visibleCount).coerceAtLeast(minWidth)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            for (tool in Tool.entries) button(tool,Modifier.width(cell))
        }
    }
}

@Composable
private fun ActiveTool(vm:EditorViewModel,e:EditorState,modifier:Modifier,compactInput:Boolean=false) {
    val tool=e.tool ?: return
    val focus=LocalFocusManager.current
    val ready=tool!=Tool.TEXT || !e.selected?.text.isNullOrBlank()
    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(horizontal=6.dp),verticalAlignment=Alignment.CenterVertically) {
            if (tool.session) IconAction(G.CLOSE,S.cancel) {focus.clearFocus();vm.resolve(false)}
            Spacer(Modifier.width(9.dp))
            Text(tr(tool.label()),Modifier.weight(1f).semantics { heading() },
                fontWeight=FontWeight.SemiBold,style=type.titleMedium,maxLines=1,overflow=TextOverflow.Ellipsis)
            if (e.compare) IconAction(G.COMPARE,S.show_edit,active=true) {vm.compare()}
            else if (tool==Tool.DRAW && e.project.recipe.objects.any { it.kind==Kind.STROKE })
                IconAction(G.UNDO,S.undo_stroke) {vm.removeLastStroke()}
            if (compactInput) IconAction(G.CHECK,S.apply,enabled=ready && !e.compare) { focus.clearFocus();vm.resolve(true) }
            else TextButton(onClick={ focus.clearFocus();vm.resolve(true) },enabled=ready && !e.compare) {
                Text(tr(if (tool.session) S.apply else S.done))
                Spacer(Modifier.width(6.dp));Glyph(G.CHECK,19.dp)
            }
        }
        HorizontalDivider(color=cs.outlineVariant)
        if (e.compare) {
            Box(Modifier.fillMaxWidth().heightIn(min=60.dp).padding(16.dp),contentAlignment=Alignment.Center){ Detail(tr(S.original)) }
        } else key(tool) {
            Column(Modifier.fillMaxWidth().weight(1f,fill=false).verticalScroll(rememberScrollState())
                .padding(horizontal=16.dp,vertical=if(compactInput) 0.dp else 10.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                when(tool) {
                    Tool.CROP -> CropControls(vm,e)
                    Tool.ADJUST -> AdjustControls(vm,e)
                    Tool.FILTERS -> FilterControls(vm,e)
                    Tool.TEXT -> TextControls(vm,e)
                    Tool.DRAW -> BrushControls(vm,e)
                    Tool.SHAPES,Tool.OBJECTS -> ObjectControls(vm,e)
                }
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}
