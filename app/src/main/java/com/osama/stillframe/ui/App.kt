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

import androidx.activity.compose.BackHandler
import android.net.Uri
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

fun Issue.label()=when (this) {
    Issue.TYPE -> S.problem_type
    Issue.ANIMATION -> S.problem_animation
    Issue.CORRUPT -> S.problem_corrupt
    Issue.HDR -> S.problem_hdr
    Issue.TOO_LARGE -> S.problem_too_large
    Issue.SPACE -> S.problem_space
    Issue.PROVIDER -> S.problem_provider
    Issue.MULTIPLE -> S.problem_multiple
    Issue.MEMORY -> S.problem_memory
    Issue.SAVE -> S.problem_save
    Issue.FUTURE -> S.problem_future
    Issue.RECOVERED -> S.problem_recovered
    Issue.MISSING -> S.problem_missing
    Issue.CONVERTED -> S.problem_converted
    Issue.EXPORT -> S.problem_export
    Issue.PARTIAL -> S.problem_partial
    Issue.UNKNOWN -> S.problem_unknown
    Issue.INTERRUPTED -> S.problem_interrupted
    Issue.OBJECT_LIMIT -> S.problem_object_limit
    Issue.OPEN_FAILED -> S.problem_open_failed
    Issue.CANCELED -> S.problem_canceled
    Issue.ACCESS -> S.problem_access
    Issue.INVALID_NAME -> S.problem_invalid_name
    Issue.BUSY -> S.problem_busy
    Issue.DELETED -> S.problem_deleted
}

@Composable
fun App(vm:EditorViewModel, ui:UiState, photos:()->Unit, files:()->Unit, open:(ExportRecord,Boolean)->Unit) {
    BackHandler(enabled=ui.page!=Page.HOME || ui.busy!=null) { vm.back() }
    Surface(Modifier.fillMaxSize(),color=cs.background,contentColor=cs.onBackground) {
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding()) {
            when(ui.page) {
                Page.HOME -> Home(vm,ui,photos,files)
                Page.EDIT -> ui.editor?.let { Editor(vm,it) }
                Page.SETTINGS -> SettingsScreen(vm,ui.settings)
                Page.EXPORT -> ExportSettings(vm,ui)
                Page.SAVED -> ui.result?.let { Success(vm,it,open) }
            }
        }
        val busy=ui.busy
        val phase=ui.phase
        if (busy!=null || phase!=null) {
            val label=when {
                ui.canceling -> S.canceling
                busy==Busy.STARTING -> S.loading
                busy==Busy.IMPORTING -> S.importing
                busy==Busy.OPENING -> S.opening
                busy==Busy.FINISHING -> S.saving
                phase==Phase.RENDERING -> S.rendering
                phase==Phase.ENCODING -> S.encoding
                phase==Phase.PUBLISHING -> S.publishing
                phase==Phase.CHOOSING -> S.choosing
                else -> S.preparing
            }
            val cancelable=(phase!=null || busy==Busy.IMPORTING) && !ui.canceling
            val stop={ if(phase!=null) vm.cancelExport() else vm.cancelImport() }
            Dialog(onDismissRequest={if(cancelable)stop()},properties=DialogProperties(dismissOnClickOutside=false)) {
                Surface(shape=RoundedCornerShape(24.dp),color=cs.surfaceContainer) {
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(28.dp),
                        horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(16.dp)) {
                        CircularProgressIndicator(Modifier.size(34.dp),strokeWidth=3.dp)
                        Text(tr(label),Modifier.semantics {liveRegion=LiveRegionMode.Polite},style=type.titleMedium)
                        if (cancelable) TextButton(onClick=stop) {Text(tr(S.cancel))}
                    }
                }
            }
        } else if (ui.issue!=null) {
            val issue=ui.issue
            val retry=ui.retryUri
            val ok={ vm.error(null) }
            AlertDialog(onDismissRequest=ok,
                title={ Text(tr(if(issue==Issue.CONVERTED || issue==Issue.RECOVERED) S.info else S.editor_error)) },
                text={Text(tr(issue.label()))},
                confirmButton={
                    if (retry==null) TextButton(onClick=ok){ Text(tr(S.ok)) }
                    else TextButton(onClick={ok();photos()}) {Text(tr(S.choose_another))}
                },
                dismissButton={ if(retry!=null) {
                    TextButton(onClick={ok();vm.import(retry)}) {Text(tr(S.retry))}
                }})
        } else Prompts(vm,ui)
    }
}

@Composable
private fun Prompts(vm:EditorViewModel,ui:UiState) {
    val dismiss={vm.prompt(null)}
    when(ui.prompt) {
        Prompt.RESET -> Question(S.reset_title,S.reset_desc,S.reset_all,vm::reset,dismiss,destructive=true)
        Prompt.INCOMING -> Question(S.incoming,S.incoming_detail,S.open,vm::acceptIncoming,dismiss)
        Prompt.DELETE -> ui.draft?.let { d ->
            Question(S.delete_title,S.delete_desc,S.delete_draft,{vm.manage(d)},dismiss,destructive=true)
        }
        Prompt.DELETE_MARK -> Question(S.delete_item,S.delete_message,S.delete,vm::deleteMark,dismiss,destructive=true)
        Prompt.RETRY_UNKNOWN -> Question(S.unknown_title,S.unknown_desc,S.continue_export,{vm.startExport(true)},dismiss)
        Prompt.RENAME -> ui.draft?.let { d ->
            var name by rememberSaveable(d.id) { mutableStateOf(d.name) }
            AlertDialog(onDismissRequest=dismiss,title={Text(tr(S.rename))},text={
                OutlinedTextField(name,{name=it.take(120)},singleLine=true,label={Text(tr(S.draft_name))})
            },confirmButton={TextButton(enabled=name.isNotBlank(),onClick={vm.manage(d,name)}) { Text(tr(S.save)) }},
                dismissButton={TextButton(onClick=dismiss) { Text(tr(S.cancel)) }})
        }
        Prompt.LEAVE_TOOL -> AlertDialog(onDismissRequest=dismiss,title={Text(tr(S.leave_tool))},
            text={Text(tr(S.leave_tool_desc))},
            confirmButton={TextButton(onClick={vm.resolve(true)}) {Text(tr(S.apply))}},
            dismissButton={
                Column(horizontalAlignment=Alignment.End) {
                    TextButton(onClick={vm.resolve(false)}) { Text(tr(S.discard),color=cs.error) }
                    TextButton(onClick=dismiss) { Text(tr(S.keep)) }
                }
            })
        Prompt.LEAVE_UNSAVED -> AlertDialog(onDismissRequest=vm::stay,title={Text(tr(S.failed))},
            text={Text(tr(S.lost_body))},confirmButton={TextButton(onClick=vm::leave){Text(tr(S.retry))}},
            dismissButton={
                Column(horizontalAlignment=Alignment.End) {
                    TextButton(onClick=vm::exitUnsaved){ Text(tr(S.leave_without),color=cs.error) }
                    TextButton(onClick=vm::stay){ Text(tr(S.stay)) }
                }
            })
        null -> Unit
    }
}
