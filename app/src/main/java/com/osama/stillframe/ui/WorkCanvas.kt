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

import androidx.compose.foundation.gestures.*
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.*
import com.osama.stillframe.render.*
import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import android.graphics.BitmapShader
import android.graphics.Shader.TileMode
import android.graphics.Canvas as ACanvas
import android.graphics.Paint as APaint
import kotlinx.coroutines.delay

private fun Offset.pt()=Point(x,y)
private fun Point.off()=Offset(x,y)
private fun Box.points()=listOf(start,Point(r,t),end,Point(l,b))
private fun distance(a:Point,b:Point) = hypot(a.x-b.x,a.y-b.y)
private fun angle(p:Point) = Math.toDegrees(atan2(p.y,p.x).toDouble()).toFloat()
private fun orientation(p:Point,q:Point,center:Point) = angle(q-center)-angle(p-center)

@Composable private fun checkPaint(): APaint {
    val cell=with(LocalDensity.current) { 9.dp.roundToPx().coerceAtLeast(2) }
    return remember(cell) {
        val bmp=createBitmap(cell*2,cell*2,Bitmap.Config.ARGB_8888)
        val paint=APaint().apply { color=0xffababaf.toInt() }
        bmp.eraseColor(0xffd6d6d9.toInt())
        ACanvas(bmp).apply {
            val n=cell.toFloat()
            drawRect(0f,0f,n,n,paint);drawRect(n,n,2*n,2*n,paint)
        }
        APaint().apply { shader=BitmapShader(bmp,TileMode.REPEAT,TileMode.REPEAT) }
    }
}

private fun ACanvas.drawPhoto(
    image:Bitmap, src:Pixels, recipe:Recipe, region:Box, map:ViewMap,
    paint:APaint, matte:Int?=null, full:Boolean=false, ink:List<Point>?=null,
    pen:Pen?=null, width:Float=0f
) {
    val start=map.screen(region.start); val end=map.screen(region.end)
    val save=save()
    clipRect(start.x,start.y,end.x,end.y)
    if (image.hasAlpha()) {
        if (matte!=null) drawColor(matte) else drawRect(start.x,start.y,end.x,end.y,paint)
    }
    translate(map.origin.x,map.origin.y); scale(map.scale,map.scale)
    ImageRenderer.scene(this,image,src,recipe,full)
    if (ink!=null && pen!=null) {
        concat(recipe.axes.matrix(src))
        ImageRenderer.ink(this,ink,pen.color,width,pen.opacity)
    }
    restoreToCount(save)
}

@Composable
fun Thumbnail(e: EditorState,modifier:Modifier,preset:Preset?=null,matte:Int?=null) {
    val check=checkPaint()
    val recipe=if (preset!=null) e.recipe.copy(filter=preset,strength=100,objects=emptyList()) else e.recipe
    Canvas(modifier.background(Color(0xff0d0f13))) {
        val box=recipe.visible(e.size)
        val scale=if(preset!=null) max(size.width/box.w,size.height/box.h) else min(size.width/box.w,size.height/box.h)
        val map=ViewMap(scale,center.pt()-box.center*scale,center.pt(),Point.Zero)
        drawIntoCanvas { it.nativeCanvas.drawPhoto(e.preview.interactive,e.size,recipe,box,map,check,matte) }
    }
}

private data class Handles(val corners: List<Point>,val turn:Point,val stretch:Point)
private fun handles(m:Mark, r:Recipe, src:Pixels, map:ViewMap, dp:Float):Handles {
    val center=map.screen(r.axes.map(m.at,src))
    val w=max(m.width*m.scale*map.scale/2,16*dp)+5*dp
    val h=max(ImageRenderer.objectHeight(m)*m.scale*map.scale/2,16*dp)+5*dp
    fun local(x:Float,y:Float) = center+r.axes.vector(m.basis.vector(Point(x,y)).rotate(m.angle))
    return Handles(Box(-w,-h,w,h).points().map {local(it.x,it.y)},local(w,-h),local(w,h))
}

private fun DrawScope.selection(handles:Handles,dp:Float) {
    val list=handles.corners
    for(i in list.indices) {
        drawLine(Color(0x77000000),list[i].off(),list[(i+1)%4].off(),3*dp)
        drawLine(Color.White,list[i].off(),list[(i+1)%4].off(),1.4f*dp)
    }
    val rot=handles.turn.off()
    val resize=handles.stretch.off()
    for (p in listOf(rot,resize)) {
        drawCircle(Color(0xff203446),12*dp,p)
        drawCircle(Color.White,12*dp,p,style=Stroke(1.5f*dp))
    }
    drawArc(Color.White,-60f,290f,false,rot-Offset(5*dp,5*dp),Size(10*dp,10*dp),style=Stroke(1.6f*dp))
    drawLine(Color.White,rot+Offset(4f*dp,0f),rot+Offset(5f*dp,-4*dp),1.5f*dp)
    for (i in -1..1) {
        val v=i*3*dp
        drawLine(Color.White,resize+Offset(-4*dp+v,4*dp),resize+Offset(4*dp,-4*dp+v),1.1f*dp)
    }
}

private fun DrawScope.cropMask(b:Box,map:ViewMap,dp:Float) {
    val a=map.screen(b.start).off(); val z=map.screen(b.end).off()
    val shade=Color(0x9e000000)
    val w=z.x-a.x;val h=z.y-a.y
    fun mask(x:Float,y:Float,width:Float,height:Float) {
        if(width>0 && height>0) drawRect(shade,Offset(x,y),Size(width,height))
    }
    mask(0f,0f,size.width,a.y)
    mask(0f,z.y,size.width,size.height-z.y)
    mask(0f,a.y,a.x,h);mask(z.x,a.y,size.width-z.x,h)
    drawRect(Color.White,a,Size(w,h),style=Stroke(1.2f*dp))
    for (i in 1..2) {
        val x=a.x+w*i/3;val y=a.y+h*i/3
        drawLine(Color.White.copy(alpha=.56f),Offset(x,a.y),Offset(x,z.y),dp)
        drawLine(Color.White.copy(alpha=.56f),Offset(a.x,y),Offset(z.x,y),dp)
    }
    for (c in Box(a.x,a.y,z.x,z.y).points()) {
        drawLine(Color.White,c.off(),c.off()+Offset(if(c.x==a.x) min(w/3,20*dp) else -min(w/3,20*dp),0f),4*dp,StrokeCap.Square)
        drawLine(Color.White,c.off(),c.off()+Offset(0f,if(c.y==a.y) min(h/3,20*dp) else -min(h/3,20*dp)),4*dp,StrokeCap.Square)
    }
}

private fun centerMap(e:EditorState, width:Int,height:Int,dp:Float,view:Viewport=e.view):ViewMap {
    return (if(e.compare) Viewport() else view).matrix(Pixels(max(1,width),max(1,height)),
        e.visible,if(e.tool==Tool.CROP && !e.compare) 25*dp else 12*dp)
}

@Composable
internal fun WorkCanvas(vm:EditorViewModel,e:EditorState,motion:ViewportMotion,modifier:Modifier) {
    val dp=LocalDensity.current.density
    val checker=checkPaint()
    val latest by rememberUpdatedState(e)
    val photoPaint=remember { APaint(APaint.FILTER_BITMAP_FLAG) }
    // A new editor revision, tool or memory trim invalidates the cached bitmap
    // synchronously. A late background completion can only update its own state.
    val layer=remember(e.project.id,e.project.revision,e.preview,e.tool) { mutableStateOf<Bitmap?>(null) }
    if (e.tool==null && e.project.recipe.objects.isNotEmpty()) {
        LaunchedEffect(layer) {
            delay(500)
            layer.value=vm.motionImage(e.project,e.preview)
        }
    }
    var transient by remember { mutableStateOf<Recipe?>(null) }
    var line by remember { mutableStateOf<List<Point>?>(null) }
    var lineWidth by remember { mutableFloatStateOf(0f) }
    var moving by remember { mutableStateOf(false) }
    var settled by remember { mutableStateOf(true) }
    LaunchedEffect(e.session?.working?.adjustments,e.session?.working?.filter,e.session?.working?.strength) {
        if (e.tool==Tool.ADJUST || e.tool==Tool.FILTERS) {
            settled=false
            delay(140)
        }
        settled=true
    }
    val desc=tr(S.view_image,e.visible.pixels,(if(e.compare) 100 else (e.view.zoom*100).roundToInt()))
    Canvas(modifier.clipToBounds().followMotion(motion)
        .onSizeChanged { if (it.width>0 && it.height>0) vm.measuredCanvas(Pixels(it.width,it.height),if (e.tool==Tool.CROP) 25*dp else 12*dp) }
        .semantics {contentDescription=desc}
        .pointerInput(e.project.id,e.tool,e.compare,e.recipe.axes,e.project.revision) {
            if (e.compare) return@pointerInput
            awaitEachGesture {
                val first=awaitFirstDown(requireUnconsumed=false)
                val snapshot=latest
                val r=snapshot.recipe
                val src=snapshot.size
                val map=centerMap(snapshot,size.width,size.height,dp)
                val start=first.position.pt()
                val origin=map.document(start,r.axes,src)
                val framing=r.visible(src)
                val inside=framing.contains(map.image(start))
                val isCrop=snapshot.tool==Tool.CROP
                val active=snapshot.selected
                val grips=active?.let { handles(it,r,src,map,dp) }
                val turn=grips!=null && distance(start,grips.turn)<24*dp
                val stretch=!turn && grips!=null && distance(start,grips.stretch)<24*dp
                val hit=when {
                    turn || stretch -> active
                    snapshot.tool==Tool.TEXT -> active?.takeIf {ImageRenderer.hit(it,origin,18*dp/map.scale)}
                    snapshot.tool==Tool.OBJECTS || snapshot.tool==Tool.SHAPES ->
                        if(inside) r.objects.lastOrNull {ImageRenderer.hit(it,origin,12*dp/map.scale)} else null
                    else -> null
                }
                val drawing=snapshot.tool==Tool.DRAW && inside
                val ink=mutableStateListOf(origin)
                val corner=if(isCrop) {
                    val distances=framing.points().map {distance(start,map.screen(it))}
                    val best=distances.indices.minBy {distances[it]}
                    if (distances[best]<34*dp) best else if (inside) 4 else -1
                } else -1
                var multi=false
                var view=snapshot.view
                var last=start
                var dragged=false
                var completed=false
                var changed:Mark?=null
                var newCrop:Recipe?=null
                try {
                    if (drawing) {
                        lineWidth=(snapshot.pen.dp*dp/map.scale).coerceIn(.01f,32768f)
                        line=listOf(origin)
                    }
                    if (hit!=null && snapshot.tool!=Tool.TEXT) vm.select(hit.id)
                    first.consume()
                    do {
                        val event=awaitPointerEvent()
                        if (event.changes.any { it.isConsumed }) break
                        val down=event.changes.filter { it.pressed }
                        val lifted=down.isEmpty()
                        if (down.size>=2) {
                            multi=true;line=null;transient=null
                            val focus=event.calculateCentroid(useCurrent=false)
                            if (focus.isSpecified) {
                                val curr=centerMap(snapshot,size.width,size.height,dp,view)
                                view=view.gesture(curr,focus.pt(),event.calculatePan().pt(),event.calculateZoom())
                                motion.moveTo(view)
                            }
                        } else if (!multi) {
                            // ACTION_UP can carry the final move, especially for a short stroke.
                            val cur=(down.firstOrNull() ?: event.changes.first()).position.pt()
                            val p=map.document(cur,r.axes,src)
                            val delta=cur-start
                            if (distance(cur,start)>viewConfiguration.touchSlop/2) dragged=true
                            when {
                                drawing -> {
                                    if (ink.size<50000 && distance(ink.last(),p)*map.scale>.7f) {
                                        ink.add(p)
                                        line=ink.toList()
                                    }
                                }
                                !dragged -> Unit
                                isCrop && corner>=0 -> {
                                    val rect=framing.drag(corner,delta*(1f/map.scale),r.axes.size(src),snapshot.session?.ratio)
                                    newCrop=r.setCrop(rect,src)
                                    transient=newCrop
                                }
                                hit!=null -> {
                                    changed=when {
                                        turn -> hit.copy(angle=(hit.angle+orientation(origin,p,hit.at))%360)
                                        stretch -> hit.copy(scale=(hit.scale*distance(hit.at,p)/max(.001f,distance(hit.at,origin))).coerceIn(.01f,100f))
                                        else -> EditReducer.move(hit,p-origin,src)
                                    }
                                    transient=r.put(changed)
                                }
                                else -> {
                                    val curr=centerMap(snapshot,size.width,size.height,dp,view)
                                    view=view.gesture(curr,cur,cur-last,1f)
                                    motion.moveTo(view)
                                }
                            }
                            last=cur
                        }
                        moving=true
                        event.changes.forEach { it.consume() }
                        if (lifted) { completed=true;break }
                    } while (true)
                    // Only the canvas and zoom indicator observe per-frame changes.
                    // One completed gesture publishes its final viewport to the editor.
                    if (completed && view!=snapshot.view) vm.view(view)
                    if (completed && !multi) {
                        when {
                            drawing -> vm.put(Mark.stroke(ink,snapshot.pen.color,lineWidth,snapshot.pen.opacity))
                            changed!=null -> vm.put(changed)
                            newCrop!=null -> vm.preview(newCrop)
                            hit==null && !dragged && (snapshot.tool==Tool.SHAPES || snapshot.tool==Tool.OBJECTS) -> vm.select(null)
                        }
                    }
                } finally { line=null;transient=null;moving=false;motion.moveTo(null) }
            }
        }) {
        val shown=motion.value ?: e.view
        val map=centerMap(e,size.width.toInt(),size.height.toInt(),dp,shown)
        val r=if(e.compare) Recipe() else transient ?: e.displayed
        val crop=e.tool==Tool.CROP && !e.compare
        val image=if ((!settled || moving) && shown.zoom<1.4f && !e.compare)
            e.preview.interactive else e.preview.settled
        val flat=if (motion.value!=null && !e.compare && e.tool==null) layer.value else null
        val region=e.visible
        val a=map.screen(region.start)
        val b=map.screen(region.end)
        // At high zoom an opaque image often covers the entire canvas.
        // Only clear visible margins. The checker still backs transparent pixels.
        val surround=Color(0xff0c0d10)
        if (flat==null || flat.hasAlpha()) drawRect(surround)
        else {
            val top=a.y.coerceIn(0f,size.height)
            val bottom=b.y.coerceIn(0f,size.height)
            if (top>0f) drawRect(surround,size=Size(size.width,top))
            if (bottom<size.height) drawRect(surround,Offset(0f,bottom),Size(size.width,size.height-bottom))
            if (a.x>0f) drawRect(surround,Offset(0f,top),Size(a.x,bottom-top))
            if (b.x<size.width) drawRect(surround,Offset(b.x,top),Size(size.width-b.x,bottom-top))
        }
        drawIntoCanvas { canvas ->
            val c=canvas.nativeCanvas
            if (flat==null) {
                c.drawPhoto(image,e.size,r,e.visible,map,checker,full=crop,ink=line,pen=e.pen,width=lineWidth)
            } else {
                val bounds=android.graphics.RectF(a.x,a.y,b.x,b.y)
                if (flat.hasAlpha()) c.drawRect(bounds,checker)
                c.drawBitmap(flat,null,bounds,photoPaint)
            }
        }
        if(crop) cropMask(r.visible(e.size),map,dp)
        else if(!e.compare) r.find(e.selection)?.let { selection(handles(it,r,e.size,map,dp),dp) }
    }
}
