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

import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.res.painterResource
import com.osama.stillframe.R
import kotlin.random.Random

/** Scalable dusk landscape; no bundled stock photo or runtime network fetch. */
@Composable
private fun Horizon(modifier: Modifier) {
    Canvas(modifier) {
        val sw=size.width; val sh=size.height
        val w=440f; val h=260f
        drawRect(Brush.verticalGradient(listOf(Color(0xff8879aa),Color(0xffe99f99),
            Color(0xffffcf91),Color(0xff746a92),Color(0xff2c3149))))
        scale(sw/w,sh/h,Offset.Zero) {
            fun land(color: Long, block: Path.()->Unit) {
                drawPath(Path().apply { moveTo(-1f,h); block(); lineTo(w+1,h);close() },Color(color))
            }
            val stars=Random(24)
            repeat(38) {
                drawCircle(Color.White.copy(alpha=stars.nextFloat()*.55f+.2f),
                    stars.nextFloat()*.7f+.3f,Offset(stars.nextFloat()*w,stars.nextFloat()*88f))
            }
            fun cloud(x: Float, y: Float, len: Float) {
                drawLine(Color(0x50fff3d6),Offset(x,y),Offset(x+len,y),2.2f,StrokeCap.Round)
                drawLine(Color(0x55fff3d6),Offset(x+len*.4f,y-4),Offset(x+len*.82f,y-4),2f,StrokeCap.Round)
            }
            cloud(95f,71f,55f);cloud(358f,58f,36f);cloud(164f,37f,21f)
            val sun=Offset(283f,88f)
            scale(sh/h/(sw/w),1f,sun) {
                drawCircle(Brush.radialGradient(listOf(Color(0x70ffea91),Color.Transparent),sun,95f),95f,sun)
                drawCircle(Color(0xffffedb9),37f,sun)
            }
            land(0xffb6798a) {
                lineTo(-1f,93f);lineTo(83f,124f);lineTo(123f,98f);lineTo(177f,126f);lineTo(210f,104f)
                lineTo(236f,117f);lineTo(265f,122f);lineTo(301f,104f);lineTo(355f,125f);lineTo(441f,94f)
            }
            land(0xff7d6387) {
                lineTo(-1f,100f);lineTo(32f,81f);lineTo(68f,108f);lineTo(118f,125f);lineTo(152f,113f)
                lineTo(222f,143f);lineTo(290f,132f);lineTo(359f,84f);lineTo(383f,99f);lineTo(430f,75f);lineTo(441f,74f)
            }
            land(0xff534e75) {
                lineTo(-1f,63f);cubicTo(69f,93f,59f,129f,130f,133f)
                lineTo(201f,154f);lineTo(310f,143f);lineTo(381f,118f);lineTo(441f,94f)
            }
            drawRect(Brush.verticalGradient(listOf(Color(0xffefa995),Color(0xff78698f),Color(0xff262c4d)),
                startY=141f,endY=h),Offset(0f,141f),Size(w,h-141f))
            repeat(32) {
                val y=143f+stars.nextFloat()*66
                val len=stars.nextFloat()*32f
                val x=283f+(stars.nextFloat()-.5f)*((y-140f)+18f)
                drawLine(Color(0xffffe8ae).copy(alpha=.65f-(y-140f)*.009f),Offset(x-len/2,y),Offset(x+len/2,y),1.4f)
            }
            fun pine(x:Float,y:Float,height:Float,color:Color) {
                drawLine(color,Offset(x,y),Offset(x,y-height),height*.036f)
                repeat(4) { n ->
                    val base=y-height*(.61f-n*.16f)
                    val thickness=height*(.07f+.024f*n)
                    drawPath(Path().apply {
                        moveTo(x-thickness,base)
                        lineTo(x,base-height*.4f)
                        lineTo(x+thickness,base)
                        lineTo(x,base-height*.05f);close()
                    },color)
                }
            }
            fun ridge(x: Float) = 192f-64f*((x-255f)/255f).pow(2)-39f*max(0f,(x-310)/130)
            repeat(94) {
                val x=it*4.8f
                val height=6f+stars.nextFloat()*34f*(abs(x-250)/235)
                pine(x,ridge(x)+3,height,Color(0xff30384f))
            }
            land(0xff30384f) {
                for (x in -1..442 step 3) lineTo(x.toFloat(),ridge(x.toFloat()))
            }
            land(0xff1b2639) {
                lineTo(-1f,164f);cubicTo(109f,172f,124f,224f,274f,211f)
                cubicTo(363f,195f,399f,165f,441f,164f)
            }
            listOf(9f to 102f,37f to 71f,54f to 42f,384f to 55f,406f to 98f,433f to 130f)
                .forEach { (x,height)->pine(x,191f,height,Color(0xff1b2639)) }
            for ((x,y) in listOf(179f to 69f,201f to 62f,217f to 76f)) {
                drawPath(Path().apply { moveTo(x-6,y-2);quadraticTo(x-1,y-2,x,y+2);quadraticTo(x+2,y-3,x+7,y-4) },
                    Color(0xff58405a),style=Stroke(1.6f,cap=StrokeCap.Round))
            }
        }
        drawRect(Brush.verticalGradient(listOf(Color.Transparent,Color(0x53101626)),startY=sh*.62f))
    }
}

@Composable
fun Home(vm: EditorViewModel, ui: UiState, photos:()->Unit, files:()->Unit) {
    Box(Modifier.fillMaxSize(),contentAlignment=Alignment.TopCenter) {
        LazyVerticalGrid(columns=GridCells.Adaptive(if(wideText) 224.dp else 150.dp),
            modifier=Modifier.widthIn(max=900.dp).fillMaxSize(),
            horizontalArrangement=Arrangement.spacedBy(14.dp),verticalArrangement=Arrangement.spacedBy(16.dp),
            contentPadding=PaddingValues(start=20.dp,top=14.dp,end=20.dp,bottom=32.dp)) {
            item(span={GridItemSpan(maxLineSpan)}) {
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    Image(painterResource(R.drawable.ic_launcher),null,Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)))
                    Spacer(Modifier.width(9.dp))
                    Text(tr(S.app_name),Modifier.weight(1f),fontSize=26.sp,lineHeight=32.sp,
                        fontWeight=FontWeight.Bold,letterSpacing=(-1).sp)
                    Surface(shape=CircleShape,color=cs.surfaceContainer) { IconAction(G.SETTINGS,S.settings) { vm.settings() } }
                }
            }
            item(span={GridItemSpan(maxLineSpan)}) {
                BoxWithConstraints(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))) {
                    val tall=wideText || maxWidth<315.dp
                    val h=if (tall) 312.dp else (maxWidth*.65f).coerceIn(218.dp,310.dp)
                    Horizon(Modifier.matchParentSize())
                    Column(Modifier.heightIn(min=h).fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.Bottom) {
                        if (tall) {
                            HomeButton(Modifier.fillMaxWidth(),true,photos)
                            Spacer(Modifier.height(8.dp))
                            HomeButton(Modifier.fillMaxWidth(),false,files)
                        } else Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                            HomeButton(Modifier.weight(1.15f),true,photos)
                            HomeButton(Modifier.weight(1f),false,files)
                        }
                    }
                }
            }
            item(span={GridItemSpan(maxLineSpan)}) {
                Row(Modifier.fillMaxWidth().padding(top=12.dp),verticalAlignment=Alignment.CenterVertically) {
                    Heading(tr(S.recent),Modifier.weight(1f))
                    if (ui.drafts.isNotEmpty()) Detail(ui.drafts.size.toString(),Modifier.background(cs.surfaceContainer,
                        CircleShape).padding(horizontal=12.dp,vertical=4.dp))
                }
            }
            if (ui.drafts.isEmpty() && ui.busy==null) item(span={GridItemSpan(maxLineSpan)}) {
                Column(Modifier.fillMaxWidth().padding(vertical=34.dp,horizontal=12.dp),
                    horizontalAlignment=Alignment.CenterHorizontally) {
                    Canvas(Modifier.size(85.dp,68.dp)) {
                        val stroke=Stroke(1.7.dp.toPx(),join=StrokeJoin.Round,cap=StrokeCap.Round)
                        val w=size.width;val h=size.height
                        val mid=Offset(w*.52f,h*.52f)
                        rotate(-15f,mid) {
                            drawRoundRect(Color(0xff686182),Offset(w*.15f,h*.12f),Size(w*.59f,h*.61f),
                                CornerRadius(w*.09f),style=stroke)
                        }
                        rotate(8f,mid) {
                            val top=Offset(w*.26f,h*.21f)
                            val rect=Size(w*.61f,h*.62f)
                            drawRoundRect(Color(0xff343342),top,rect,CornerRadius(w*.09f))
                            drawRoundRect(Color(0xffa49bbe),top,rect,CornerRadius(w*.09f),style=stroke)
                            drawCircle(Color(0xffffb995),w*.054f,Offset(w*.69f,h*.393f))
                            drawPath(Path().apply {
                                moveTo(w*.31f,h*.69f);lineTo(w*.47f,h*.46f);lineTo(w*.62f,h*.66f)
                                lineTo(w*.7f,h*.59f);lineTo(w*.82f,h*.73f)
                            },Color(0xffe4d8ee),style=stroke)
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(tr(S.empty),fontWeight=FontWeight.SemiBold,fontSize=17.sp)
                    Text(tr(S.empty_detail),Modifier.widthIn(max=285.dp).padding(top=6.dp),
                        style=type.bodyMedium,color=cs.onSurfaceVariant,textAlign=TextAlign.Center)
                }
            }
            items(ui.drafts,key={it.id}) { item -> DraftTile(vm,item) }
        }
    }
}

@Composable
private fun HomeButton(modifier:Modifier, main:Boolean, action:()->Unit) {
    Surface(onClick=action,modifier=modifier.heightIn(min=54.dp),shape=RoundedCornerShape(17.dp),
        color=if(main) Color(0xffffc09e) else Color(0xf2354054),
        contentColor=if(main) Color(0xff321b12) else Color.White) {
        Row(Modifier.padding(horizontal=6.dp,vertical=12.dp),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(8.dp,Alignment.CenterHorizontally)) {
            Glyph(if (main) G.IMAGE else G.FOLDER,21.dp)
            Text(tr(if(main) S.open_image else S.open_file),fontSize=15.sp,fontWeight=FontWeight.SemiBold)
        }
    }
}

@Composable
private fun DraftTile(vm:EditorViewModel,d:Draft) {
    var menu by remember { mutableStateOf(false) }
    val bmp by produceState<android.graphics.Bitmap?>(null,d.id,d.modified) {
        value=vm.thumbnail(d.id)
    }
    val time=remember(d.modified) {
        val now=System.currentTimeMillis()
        if (now-d.modified<android.text.format.DateUtils.MINUTE_IN_MILLIS) null else
            android.text.format.DateUtils.getRelativeTimeSpanString(d.modified,now,
                android.text.format.DateUtils.MINUTE_IN_MILLIS).toString()
    } ?: tr(S.just_now)
    val name=d.name.ifBlank { tr(S.draft_unavailable) }
    Column {
        Box(Modifier.fillMaxWidth().aspectRatio(1.38f).clip(RoundedCornerShape(18.dp))
            .background(cs.surfaceContainer).clickable { vm.open(d.id) },contentAlignment=Alignment.Center) {
            bmp?.let { Image(it.asImageBitmap(),name,Modifier.fillMaxSize(),contentScale=ContentScale.Crop) }
                ?: Glyph(if (d.warning!=null) G.WARNING else G.IMAGE,tint=cs.onSurfaceVariant)
        }
        Row(verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f).clickable { vm.open(d.id) }.padding(top=10.dp,bottom=4.dp)) {
                Text(name,maxLines=1,overflow=TextOverflow.MiddleEllipsis,fontWeight=FontWeight.Medium)
                if (d.size!=null) Text(tr(S.px,d.size),color=cs.onSurfaceVariant,
                    style=type.bodySmall.copy(textDirection=TextDirection.Ltr))
                Text(time,color=cs.onSurfaceVariant,style=type.bodySmall,maxLines=2,overflow=TextOverflow.Ellipsis)
            }
            Box {
                val desc=tr(S.draft_options,name)
                IconButton(onClick={menu=true},modifier=Modifier.semantics { contentDescription=desc }) {Glyph(G.MORE,21.dp)}
                DropdownMenu(menu,onDismissRequest={menu=false}) {
                    DropdownMenuItem(text={Text(tr(S.rename))},enabled=d.size!=null,onClick={menu=false;vm.prompt(Prompt.RENAME,d)})
                    DropdownMenuItem(text={Text(tr(S.delete_draft),color=cs.error)},onClick={menu=false;vm.prompt(Prompt.DELETE,d)})
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(vm:EditorViewModel, s:Settings) {
    Column {
        SubPage(S.settings,vm::back)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement=Arrangement.spacedBy(14.dp)) {
            Heading(tr(S.theme))
            Rail {
                for ((v,res) in listOf(Scheme.DARK to S.theme_dark,Scheme.LIGHT to S.theme_light,Scheme.SYSTEM to S.theme_system))
                    Choice(tr(res),s.scheme==v) {vm.preferences(s.copy(scheme=v))}
            }
            HorizontalDivider(color=cs.outlineVariant)
            Heading(tr(S.defaults))
            Detail(tr(S.defaults_desc))
            Rail { for (v in Format.entries) Choice(v.label(),s.format==v) {vm.preferences(s.copy(format=v))} }
            if (s.format!=Format.PNG) {
                val cap=if (s.format==Format.WEBP && android.os.Build.VERSION.SDK_INT<30) 99 else 100
                var quality by remember(s.quality,cap) {mutableIntStateOf(s.quality.coerceAtMost(cap))}
                ValueSlider(tr(S.quality),quality,1..cap,90,{vm.preferences(s.copy(quality=quality))}) {quality=it}
            }
            HorizontalDivider(color=cs.outlineVariant)
            Heading(tr(S.private_local))
            Detail(tr(S.private_detail))
            Detail(tr(S.version))
            var notices by rememberSaveable { mutableStateOf(false) }
            OutlinedButton(onClick={notices=true}) { Text(tr(S.licenses)) }
            if (notices) LicenseDialog { notices=false }
        }
    }
}
@Composable
private fun LicenseDialog(close:()->Unit) {
    val assets=LocalContext.current.assets
    val paragraphs by produceState<List<String>>(emptyList(),assets) {
        value=withContext(Dispatchers.IO) {
            listOf("Components","Apache-2.0","Protobuf-BSD-3-Clause").flatMap { file ->
                assets.open("notices/$file.txt").bufferedReader().use { it.readText() }
                    .split("\n\n").map { it.trim() }.filter { it.isNotEmpty() }
            }
        }
    }
    AlertDialog(onDismissRequest=close,title={Text(tr(S.licenses))},text={
        LazyColumn(Modifier.fillMaxWidth().heightIn(max=480.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            items(paragraphs) { Text(it,style=type.bodySmall) }
        }
    },confirmButton={ TextButton(onClick=close) { Text(tr(S.close)) } })
}
fun Format.label()=if (this==Format.WEBP) "WebP" else name
