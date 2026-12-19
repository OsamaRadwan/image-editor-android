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

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.window.DialogProperties

private val nights=darkColorScheme(
    primary=Color(0xFFFFB995),onPrimary=Color(0xFF41200E),
    primaryContainer=Color(0xFF563929),onPrimaryContainer=Color(0xFFFFD7C2),
    secondary=Color(0xFFB9DCD6),secondaryContainer=Color(0xFF2B4646),onSecondaryContainer=Color(0xFFC0E8E3),
    background=Color(0xFF131419),surface=Color(0xFF131419),onSurface=Color(0xFFF7F5F7),
    onBackground=Color(0xFFF7F5F7),surfaceContainer=Color(0xFF222329),
    surfaceContainerHigh=Color(0xFF2D2E36),surfaceContainerHighest=Color(0xFF36373D),
    surfaceContainerLow=Color(0xFF1C1D23),surfaceVariant=Color(0xFF2C2D35),
    onSurfaceVariant=Color(0xFFBBBAC4),outline=Color(0xFF858590),outlineVariant=Color(0xFF3D3E46),
    error=Color(0xFFFFADA8)
)
private val days=lightColorScheme(
    primary=Color(0xFF923E1F),onPrimary=Color.White,
    primaryContainer=Color(0xFFFFDBC8),onPrimaryContainer=Color(0xFF55250B),
    secondary=Color(0xFF23685F),secondaryContainer=Color(0xFFD0EDE8),onSecondaryContainer=Color(0xFF113E3A),
    background=Color(0xFFF8F7F6),surface=Color(0xFFF8F7F6),onSurface=Color(0xFF1C1D22),
    onBackground=Color(0xFF1C1D22),surfaceContainer=Color(0xFFEFEEEF),
    surfaceContainerLow=Color(0xFFF3F2F4),surfaceContainerHigh=Color(0xFFE4E3E6),
    surfaceContainerHighest=Color(0xFFDDDDE1),surfaceVariant=Color(0xFFE4E3E6),
    onSurfaceVariant=Color(0xFF5B5B65),outline=Color(0xFF777680),outlineVariant=Color(0xFFD3D2D5)
)
val cs: ColorScheme @Composable get() = MaterialTheme.colorScheme
val type: Typography @Composable get() = MaterialTheme.typography
val wideText: Boolean @Composable get() = LocalDensity.current.fontScale>1.3f

@Composable
fun StillTheme(theme: Scheme, content:@Composable ()->Unit) {
    val dark=theme==Scheme.DARK || theme==Scheme.SYSTEM && isSystemInDarkTheme()
    MaterialTheme(colorScheme=if (dark) nights else days,content=content)
}

@Composable
fun Heading(label: String, modifier:Modifier=Modifier) {
    Text(label,modifier.semantics { heading() },style=type.titleMedium,fontSize=18.sp,
        fontWeight=FontWeight.SemiBold,letterSpacing=(-.4).sp)
}
@Composable
fun Detail(text:String,modifier:Modifier=Modifier,color:Color=cs.onSurfaceVariant) {
    Text(text,modifier,style=type.bodyMedium,color=color,lineHeight=20.sp)
}
@Composable
fun SubPage(title:Int,onBack:()->Unit, extra:(@Composable RowScope.()->Unit)?=null) {
    Row(Modifier.fillMaxWidth().padding(horizontal=6.dp,vertical=5.dp),verticalAlignment=Alignment.CenterVertically) {
        IconAction(G.BACK,S.back,action=onBack)
        Heading(tr(title),Modifier.weight(1f).padding(horizontal=6.dp))
        extra?.invoke(this)
    }
}

@Composable
fun WideButton(title:Int, icon:G?=null, enabled:Boolean=true, action:()->Unit) {
    Button(onClick=action,modifier=Modifier.fillMaxWidth().heightIn(min=54.dp),enabled=enabled) {
        if (icon!=null) { Glyph(icon,20.dp); Spacer(Modifier.width(10.dp)) }
        Text(tr(title),fontSize=16.sp,fontWeight=FontWeight.SemiBold,textAlign=TextAlign.Center)
    }
}

@Composable
fun Choice(label:String, selected:Boolean, glyph:G?=null, enabled:Boolean=true, action:()->Unit) {
    val bg=if (selected) cs.primaryContainer else cs.surfaceContainerHigh
    val fg=if (selected) cs.onPrimaryContainer else cs.onSurface
    Surface(modifier=Modifier.heightIn(min=48.dp).semantics { this.selected=selected },
        onClick=action,enabled=enabled,color=bg,contentColor=fg.copy(alpha=if(enabled) 1f else .4f),
        shape=RoundedCornerShape(15.dp),border=if (selected) BorderStroke(1.dp,cs.primary) else null) {
        Row(Modifier.padding(horizontal=15.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            if(glyph!=null) Glyph(glyph,19.dp)
            Text(label,style=type.labelLarge,fontWeight=FontWeight.Medium)
        }
    }
}

@Composable
fun Rail(content:@Composable RowScope.()->Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical=2.dp),
        horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically,content=content)
}

@Composable
fun Question(title:Int,body:Int,confirm:Int,onAccept:()->Unit,onDismiss:()->Unit,
             negative:Int=S.cancel,destructive:Boolean=false) {
    AlertDialog(onDismissRequest=onDismiss,title={ Text(tr(title)) },text={ Text(tr(body)) },
        confirmButton={ TextButton(onClick=onAccept){ Text(tr(confirm),color=if(destructive) cs.error else cs.primary) } },
        dismissButton={ TextButton(onClick=onDismiss) { Text(tr(negative)) } })
}

@Composable
fun NumberField(label:String, value:Int, range:IntRange, onDismiss:()->Unit, change:(Int)->Unit) {
    var input by rememberSaveable { mutableStateOf(value.toString()) }
    val n=input.toIntOrNull()
    AlertDialog(onDismissRequest=onDismiss,title={ Text(label) },text={
        Column {
            OutlinedTextField(value=input,onValueChange={ if(it.length<=7) input=it },singleLine=true,
                label={ Text(tr(S.number)) },keyboardOptions=KeyboardOptions(
                    keyboardType=if (range.first<0) KeyboardType.Text else KeyboardType.Number))
            Detail(tr(S.range,range.first,range.last),Modifier.padding(top=10.dp))
        }
    }, confirmButton={ TextButton(onClick={ n?.let(change);onDismiss() },enabled=n!=null && n in range) { Text(tr(S.apply)) } },
        dismissButton={ TextButton(onClick=onDismiss){ Text(tr(S.cancel)) } })
}

@Composable
fun ValueSlider(label:String, value:Int, range:IntRange, reset:Int?=null,
                finished: (() -> Unit)?=null,change:(Int)->Unit) {
    var entry by rememberSaveable(label) { mutableStateOf(false) }
    val desc=tr(S.edit_value,label,value)
    val resetLabel=tr(S.reset_value,label)
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
        Text(label,Modifier.weight(1f),style=type.titleSmall)
        if (reset!=null) IconButton(onClick={ change(reset);finished?.invoke() },
            enabled=value!=reset,modifier=Modifier.size(48.dp).semantics { contentDescription=resetLabel }) { Glyph(G.RESET,18.dp) }
        TextButton(onClick={entry=true},modifier=Modifier.semantics { contentDescription=desc }) {
            Text(value.toString(),fontWeight=FontWeight.Bold)
            Spacer(Modifier.width(6.dp)); Glyph(G.DRAW,14.dp)
        }
    }
    Slider(value=value.coerceIn(range).toFloat(),onValueChange={change(it.roundToInt())},
        valueRange=range.first.toFloat()..range.last.toFloat(),onValueChangeFinished=finished,
        modifier=Modifier.fillMaxWidth().semantics { contentDescription=label;stateDescription=value.toString() })
    if (entry) NumberField(label,value,range,{entry=false}) { change(it);finished?.invoke() }
}

@Composable
fun ColorRail(value:Int, change:(Int)->Unit) {
    var custom by rememberSaveable { mutableStateOf(false) }
    val colors=remember { listOf(
        0xFFFFFFFF to S.white,0xFF101216 to S.black,0xFFFF6842 to S.red,0xFFFFB995 to S.peach,0xFFFFDF54 to S.yellow,
        0xFF6ADD82 to S.green,0xFF50EAE5 to S.aqua,0xFF467BFA to S.blue,0xFFB69AFF to S.purple,0xFFFF79B8 to S.pink
    ) }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),verticalAlignment=Alignment.CenterVertically) {
        IconAction(G.PLUS,S.custom_color,active=colors.none { it.first.toInt()==value }) { custom=true }
        for ((argb,res) in colors) {
            val c=argb.toInt()
            val name=tr(res)
            Box(Modifier.size(48.dp).clip(CircleShape).clickable { change(c) }
                .semantics { contentDescription=name;selected=c==value },contentAlignment=Alignment.Center) {
                Box(Modifier.size(34.dp).border(1.dp,cs.outlineVariant,CircleShape)
                    .background(Color(c),CircleShape),contentAlignment=Alignment.Center) {
                    if (value==c) Glyph(G.CHECK,20.dp,if (Color(c).luminance()>.4) Color.Black else Color.White)
                }
            }
        }
    }
    if (custom) {
        var hex by rememberSaveable { mutableStateOf("%06X".format(value and 0xffffff)) }
        val n=hex.toIntOrNull(16)
        AlertDialog(onDismissRequest={custom=false},title={Text(tr(S.custom_color))},text={
            OutlinedTextField(hex,{hex=it.filter { ch -> ch.digitToIntOrNull(16)!=null }.take(6)},
                singleLine=true,label={Text(tr(S.hex))},prefix={Text("#")},supportingText={Text(tr(S.hex_hint))},
                trailingIcon={Box(Modifier.size(30.dp).background(Color((n ?: 0) or 0xff000000.toInt()),CircleShape))})
        },confirmButton={TextButton(onClick={change(n!! or 0xff000000.toInt());custom=false},
            enabled=hex.length==6 && n!=null) {Text(tr(S.apply))}},
            dismissButton={TextButton(onClick={custom=false}) { Text(tr(S.cancel)) }})
    }
}

fun Kind.label()=when(this) {
    Kind.TEXT -> S.text
    Kind.STROKE -> S.stroke
    Kind.ARROW -> S.arrow
    Kind.RECTANGLE -> S.rectangle
    Kind.ELLIPSE -> S.ellipse
}
fun Kind.glyph()=when(this) {
    Kind.TEXT -> G.TEXT
    Kind.STROKE -> G.DRAW
    Kind.ARROW -> G.ARROW
    Kind.RECTANGLE -> G.RECT
    Kind.ELLIPSE -> G.ELLIPSE
}
fun Tool.label()=when(this){
    Tool.CROP->S.crop
    Tool.ADJUST->S.adjust
    Tool.FILTERS->S.filters
    Tool.TEXT->S.text
    Tool.DRAW->S.draw
    Tool.SHAPES->S.shapes
    Tool.OBJECTS->S.objects
}
fun Tool.glyph()=when(this){
    Tool.CROP->G.CROP
    Tool.ADJUST->G.ADJUST
    Tool.FILTERS->G.FILTERS
    Tool.TEXT->G.TEXT
    Tool.DRAW->G.DRAW
    Tool.SHAPES->G.SHAPES
    Tool.OBJECTS->G.OBJECTS
}
