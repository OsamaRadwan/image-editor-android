package com.osama.stillframe

import android.content.*
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.osama.stillframe.data.*
import com.osama.stillframe.editor.*
import com.osama.stillframe.render.*
import com.osama.stillframe.export.*
import java.io.File
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

internal class TestAssets {
    private val instr=InstrumentationRegistry.getInstrumentation()
    val context: Context=instr.targetContext
    private val fixtures=File(context.cacheDir,"test-incoming").apply { mkdirs() }
    val heap=Runtime.getRuntime().maxMemory()
    val planner=MemoryPlanner(heap,Build.VERSION.SDK_INT>=28)
    val lock=Mutex()
    val decoder=DecodeAdapter(planner)
    val projects=ProjectRepository(context,decoder,lock)
    val imports=ImportRepository(context.contentResolver,projects,decoder,lock)
    val exports=ExportCoordinator(context,projects,decoder,lock)
    fun file(name: String): File {
        val out=File(fixtures,name)
        instr.context.assets.open("fixtures/$name").use { input -> out.outputStream().use { input.copyTo(it) } }
        return out
    }
    fun uri(file: File): Uri = FileProvider.getUriForFile(context,context.packageName+".fixture",file)
    fun document(): Uri = uri(File(fixtures,UUID.randomUUID().toString()+".bin").also { it.createNewFile() })
    fun inspect(file: File)=decoder.inspect(file,file.name,file.inputStream().use { it.fingerprint() })
    fun decode(file: File): Bitmap {
        val src=inspect(file)
        return decoder.read(file,src,src.upright,1,planner.budget)
    }
    fun read(uri: Uri): Bitmap = checkNotNull(context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) })
    fun discard(uri: Uri) { context.contentResolver.delete(uri,null,null) }
}

internal fun annotated(src: Pixels): Recipe {
    val size=src.w/4000f
    var r=Recipe(adjustments=Adjustments(5,-7,9,25,12),filter=Preset.SOFT,strength=70)
    val c=Point(src.w*.5f,src.h*.35f)
    r=r.put(Mark(kind=Kind.TEXT,at=c,width=src.w*.84f,height=300*size,weight=200*size,
        color=Color.WHITE,bold=true,text="Stillframe 12\nمرحبا بالعالم • ٢٠٢٦"))
    repeat(10) { i ->
        val line=List(40) { j-> Point((220+j*32)*size,(1500+i*56+j*4)*size) }
        r=r.put(Mark.stroke(line,Color.YELLOW,18*size,80))
    }
    r=r.put(Mark(kind=Kind.ARROW,at=Point(src.w*.7f,src.h*.7f),width=800*size,height=140*size,weight=35*size,
        color=Color.RED,angle=-22f))
    return r.put(Mark(kind=Kind.ELLIPSE,at=Point(src.w*.25f,src.h*.18f),width=600*size,height=320*size,
        weight=25*size,color=Color.CYAN))
}
