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

import android.os.Build
import androidx.core.net.toUri
import android.provider.DocumentsContract
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.input.ImeAction

@Composable
private fun Section(label:Int,content:@Composable ColumnScope.()->Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(cs.surfaceContainer)
        .padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Text(tr(label),style=type.titleMedium,fontWeight=FontWeight.SemiBold,modifier=Modifier.semantics { heading() })
        content()
    }
}

@Composable
fun ExportSettings(vm: EditorViewModel, ui:UiState) {
    val e=ui.editor ?: return
    val focus=LocalFocusManager.current
    val out=ui.output ?: return
    val native=e.project.native
    val safe=remember(e.project.id,native,out.size,e.preview.bytes) { vm.safeSize(e,out) }
    var width by rememberSaveable(e.project.id) { mutableStateOf(out.size.w.toString()) }
    var height by rememberSaveable(e.project.id) { mutableStateOf(out.size.h.toString()) }
    val valid=width.toIntOrNull()==out.size.w && height.toIntOrNull()==out.size.h
    val updateSize:(Pixels)->Unit={ sz ->
        width=sz.w.toString()
        height=sz.h.toString()
        vm.output(out.copy(size=sz))
    }
    // Choosing a preset finishes numeric entry. Closing the IME gives back both
    // the navigation bar and the pinned save controls on a phone.
    val chooseSize:(Pixels)->Unit={ sz ->
        focus.clearFocus()
        updateSize(sz)
    }
    val issue=ui.result?.problem
    val reduced=ui.smaller ?: safe?.takeIf { it!=out.size }
    val typing=WindowInsets.ime.getBottom(LocalDensity.current)>0
    Column(Modifier.fillMaxSize(),horizontalAlignment=Alignment.CenterHorizontally) {
        if (!typing) SubPage(S.export_image,vm::back)
        Column(Modifier.widthIn(max=670.dp).fillMaxWidth().weight(1f)
            .verticalScroll(rememberScrollState()).padding(horizontal=16.dp,vertical=8.dp),
            verticalArrangement=Arrangement.spacedBy(14.dp)) {
            if (issue!=null) {
                Section(if (ui.result.phase==Phase.UNKNOWN) S.already else S.notification) {
                    Detail(tr(issue.label()),color=if (issue==Issue.CANCELED) cs.onSurfaceVariant else cs.error)
                    if (ui.result.phase==Phase.UNKNOWN) ui.result.uri?.let { Detail(it) }
                }
            }
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.spacedBy(14.dp)) {
                Thumbnail(e,Modifier.size(80.dp).clip(RoundedCornerShape(14.dp)),matte=out.background.takeIf {
                    out.format==Format.JPEG })
                Column(Modifier.weight(1f)) {
                    Text(out.filename,maxLines=1,overflow=TextOverflow.MiddleEllipsis,fontWeight=FontWeight.SemiBold)
                    Detail(tr(S.summary,out.format.label(),out.size))
                }
            }
            Section(S.format) {
                Rail {
                    Format.entries.forEach { f -> Choice(f.label(),f==out.format) {
                        focus.clearFocus()
                        vm.output(out.copy(format=f,lossless=false))
                    } }
                }
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    OutlinedTextField(value=out.stem,onValueChange={vm.output(out.copy(stem=it.take(72)))},
                        label={Text(tr(S.filename))},suffix={Text(".${out.format.ext}")},
                        modifier=Modifier.fillMaxWidth(),singleLine=true,isError=Output.cleanStem(out.stem).isEmpty())
                }
                if (out.format==Format.WEBP) {
                    if (Build.VERSION.SDK_INT>=30) Rail {
                        Choice(tr(S.lossy),!out.lossless) { vm.output(out.copy(lossless=false)) }
                        Choice(tr(S.lossless),out.lossless) { vm.output(out.copy(lossless=true)) }
                    } else Detail(tr(S.legacy))
                }
                if (out.format!=Format.PNG && !out.lossless) {
                    val cap=if (out.format==Format.WEBP && Build.VERSION.SDK_INT<30) 99 else 100
                    ValueSlider(tr(S.quality),out.quality,1..cap,90) {vm.output(out.copy(quality=it))}
                }
                if (out.format==Format.JPEG && e.project.source.alpha) {
                    Text(tr(S.background),style=type.titleSmall)
                    ColorRail(out.background) { vm.output(out.copy(background=it)) }
                    Detail(tr(S.opaque))
                }
            }
            Section(S.dimensions) {
                val key=KeyboardOptions(keyboardType=KeyboardType.Number,imeAction=ImeAction.Done)
                @Composable fun field(horizontal:Boolean,modifier:Modifier) {
                    val dimension=if(horizontal) width else height
                    val limit=if(horizontal) native.w else native.h
                    OutlinedTextField(dimension,{ input ->
                        val s=input.filter(Char::isDigit).take(6)
                        if (horizontal) width=s else height=s
                        val n=s.toIntOrNull()
                        if (n!=null && n in 1..limit) updateSize(if (horizontal) native.width(n) else native.height(n))
                    },modifier=modifier,
                        label={Text(tr(if(horizontal) S.width else S.height))},singleLine=true,
                        isError=(dimension.toIntOrNull() ?: 0) !in 1..limit,
                        keyboardOptions=key,keyboardActions=KeyboardActions(onDone={ focus.clearFocus() }))
                }
                if(wideText) {
                    field(true,Modifier.fillMaxWidth())
                    field(false,Modifier.fillMaxWidth())
                } else Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    field(true,Modifier.weight(1f))
                    val desc=tr(S.lock)
                    Box(Modifier.padding(10.dp).semantics { contentDescription=desc }) { Glyph(G.LOCK,18.dp,cs.onSurfaceVariant) }
                    field(false,Modifier.weight(1f))
                }
                Detail(tr(S.max_size,native),color=if(valid) cs.onSurfaceVariant else cs.error)
                Rail {
                    Choice(tr(S.native_size),native==out.size && valid) {chooseSize(native)}
                    for (n in listOf(75,50,25)) {
                        val scaled=native.fit(snap(native.longEdge*n/100.0))
                        Choice("$n%",scaled==out.size && valid) {chooseSize(scaled)}
                    }
                }
                if(safe==null) Detail(tr(S.problem_memory),color=cs.error)
            }
            Section(S.destination) {
                if(Build.VERSION.SDK_INT>=29) Rail {
                    Choice(tr(S.gallery),out.destination==Destination.GALLERY) { focus.clearFocus(); vm.output(out.copy(destination=Destination.GALLERY)) }
                    Choice(tr(S.save_as),out.destination==Destination.DOCUMENT) { focus.clearFocus(); vm.output(out.copy(destination=Destination.DOCUMENT)) }
                }
                Detail(tr(if(out.destination==Destination.GALLERY) S.gallery_path else S.save_as_info))
            }
            Spacer(Modifier.height(2.dp))
        }
        if (!typing) Column(Modifier.widthIn(max=670.dp).fillMaxWidth().padding(horizontal=16.dp,vertical=10.dp)) {
            if (reduced!=null && valid) {
                Detail(tr(S.too_big,reduced),Modifier.padding(bottom=8.dp),color=cs.primary)
                Button(onClick={updateSize(reduced)},modifier=Modifier.fillMaxWidth().heightIn(min=54.dp)) {
                    Text(tr(S.smaller,reduced))
                }
            } else WideButton(if (issue!=null && issue!=Issue.CANCELED) S.choose_again else
                if (out.destination==Destination.DOCUMENT) S.save_as else S.gallery,G.SAVE,
                enabled=valid && out.validFor(native) && safe==out.size && ui.phase==null && ui.busy==null) {
                vm.startExport()
            }
        }
    }
}

@Composable
private fun destinationLabel(r:ExportRecord):String {
    if (r.settings.destination==Destination.GALLERY) return tr(S.gallery_path)
    val uri=r.uri.orEmpty().toUri()
    val context=LocalContext.current
    return when (uri.authority) {
        "com.android.providers.downloads.documents" -> tr(S.downloads)
        "com.android.externalstorage.documents" -> {
            val docId=runCatching { DocumentsContract.getDocumentId(uri) }.getOrDefault("")
            val storage=if(docId.substringBefore(':')=="primary") tr(S.device_storage) else tr(S.selected_folder)
            listOf(storage,docId.substringAfter(':',"").substringBeforeLast('/',"")).filter { it.isNotBlank() }
                .joinToString(" / ")
        }
        else -> remember(uri) {
            runCatching {
                val pm=context.packageManager
                uri.authority?.let { pm.resolveContentProvider(it,0)?.loadLabel(pm)?.toString() }
            }.getOrNull()
        } ?: tr(S.selected_folder)
    }
}

@Composable
fun Success(vm:EditorViewModel,r:ExportRecord,open:(ExportRecord,Boolean)->Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
        Box(Modifier.size(80.dp).background(cs.secondaryContainer,CircleShape),contentAlignment=Alignment.Center) {
            Glyph(G.CHECK,42.dp,cs.onSecondaryContainer)
        }
        Spacer(Modifier.height(24.dp))
        Text(tr(S.exported),style=type.headlineMedium,fontWeight=FontWeight.Bold)
        Spacer(Modifier.height(18.dp))
        Text(r.name,textAlign=TextAlign.Center,style=type.titleMedium)
        Detail(tr(S.summary,r.settings.format.label(),r.settings.size))
        Spacer(Modifier.height(6.dp))
        Text(destinationLabel(r),color=cs.onSurfaceVariant,textAlign=TextAlign.Center,
            style=type.bodySmall)
        Spacer(Modifier.height(36.dp))
        Column(Modifier.widthIn(max=440.dp).fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(10.dp)) {
            WideButton(S.share,G.SHARE) { open(r,true) }
            OutlinedButton(onClick={open(r,false)},modifier=Modifier.fillMaxWidth().heightIn(min=54.dp)) {
                Glyph(G.OPEN,20.dp);Spacer(Modifier.width(8.dp)); Text(tr(S.open))
            }
            TextButton(onClick=vm::backToEditor,modifier=Modifier.fillMaxWidth()) { Text(tr(S.return_edit)) }
        }
    }
}
