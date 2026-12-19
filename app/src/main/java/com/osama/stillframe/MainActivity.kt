package com.osama.stillframe

import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.ReportDrawnWhen
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.*
import androidx.core.content.IntentCompat
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.osama.stillframe.data.*
import com.osama.stillframe.export.ExportRecord
import com.osama.stillframe.ui.*

class MainActivity : ComponentActivity() {
    private val vm by viewModels<EditorViewModel>()
    private val photos=registerForActivityResult(PickVisualMedia()) { it?.let(vm::import) }
    private val files=registerForActivityResult(OpenDocument()) { it?.let(vm::import) }
    private val destination=registerForActivityResult(StartActivityForResult()) {
        val uri=it.data?.data?.takeIf { _ -> it.resultCode==Activity.RESULT_OK }
        vm.picked(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState==null) incoming(intent)
        setContent {
            val state by vm.state.collectAsStateWithLifecycle()
            ReportDrawnWhen { state.busy==null }
            val dark=state.settings.scheme==Scheme.DARK ||
                state.settings.scheme==Scheme.SYSTEM && isSystemInDarkTheme()
            LaunchedEffect(dark) {
                val bars=if(dark) SystemBarStyle.dark(0) else SystemBarStyle.light(0,0x66000000)
                enableEdgeToEdge(statusBarStyle=bars,navigationBarStyle=bars)
            }
            LaunchedEffect(state.document) {
                state.document?.let { out ->
                    vm.sentPicker()
                    runCatching {
                        destination.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                            addCategory(Intent.CATEGORY_OPENABLE)
                            type=out.format.mime
                            putExtra(Intent.EXTRA_TITLE,out.filename)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
                        })
                    }.onFailure { vm.picked(null); vm.error(Issue.OPEN_FAILED) }
                }
            }
            StillTheme(state.settings.scheme) {
                App(vm,state,
                    photos={ safely { photos.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) } },
                    files={ safely { files.launch(arrayOf("image/jpeg","image/png","image/webp")) } },
                    open={ item,share -> safely { useOutput(item,share) } })
            }
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); incoming(intent) }

    @Suppress("DEPRECATION") // Earlier releases deliver additional low-memory events.
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) vm.trimPreviews()
    }

    override fun onStart() {
        super.onStart()
        vm.restorePreview()
    }

    private fun incoming(intent: Intent?) {
        if (intent==null) return
        if (intent.action==Intent.ACTION_SEND_MULTIPLE) { vm.error(Issue.MULTIPLE);return }
        if (intent.action!=Intent.ACTION_SEND) return
        try {
            val clip=intent.clipData
            if ((clip?.itemCount ?: 0)>1) { vm.error(Issue.MULTIPLE);return }
            val stream=IntentCompat.getParcelableExtra(intent,Intent.EXTRA_STREAM,Uri::class.java)
            val item=if (clip?.itemCount==1) clip.getItemAt(0).uri else null
            if (stream!=null && item!=null && item!=stream) { vm.error(Issue.MULTIPLE);return }
            val uri=stream ?: item
            if (uri==null || uri.scheme!="content") vm.error(Issue.ACCESS) else vm.incoming(uri)
        } catch (_: Exception) { vm.error(Issue.ACCESS) }
    }
    private fun safely(action:()->Unit) {
        try { action() } catch (_: Exception) { vm.error(Issue.OPEN_FAILED) }
    }
    private fun useOutput(record: ExportRecord, share: Boolean) {
        check(record.phase==com.osama.stillframe.export.Phase.SUCCEEDED)
        val uri=requireNotNull(record.uri).toUri()
        require(uri.scheme=="content")
        val mime=record.settings.format.mime
        val target=if (share) Intent(Intent.ACTION_SEND).setType(mime)
            .putExtra(Intent.EXTRA_STREAM,uri) else Intent(Intent.ACTION_VIEW).setDataAndType(uri,mime)
        target.clipData=ClipData.newRawUri(record.name,uri)
        target.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(if (share) Intent.createChooser(target,getString(R.string.share)) else target)
    }
}
