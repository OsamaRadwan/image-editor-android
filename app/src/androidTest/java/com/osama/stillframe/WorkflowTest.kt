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

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider

@RunWith(AndroidJUnit4::class)
class WorkflowTest {
    @get:Rule val screen=createAndroidComposeRule<MainActivity>()
    private val t=TestAssets()
    private lateinit var vm:EditorViewModel
    private val ids=mutableSetOf<String>()

    private fun waitFor(predicate: (UiState)->Boolean) {
        screen.waitUntil(20000) { predicate(vm.state.value) }
        screen.waitForIdle()
    }
    @Before fun start() {
        screen.runOnIdle { vm=ViewModelProvider(screen.activity)[EditorViewModel::class.java] }
        waitFor {it.busy==null}
        screen.onNodeWithText("Open image").assertExists()
        val uri=t.uri(t.file("progressive.jpg"))
        screen.runOnIdle {
            screen.activity.startActivity(Intent(screen.activity, MainActivity::class.java)
                .setAction(Intent.ACTION_SEND).setType("image/png")
                .putExtra(Intent.EXTRA_STREAM,uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        }
        waitFor { it.editor!=null && it.busy==null }
        val p=vm.state.value.editor!!.project
        assertEquals("image/jpeg",p.source.mime)
        ids.add(p.id)
    }

    @After fun cleanup() {
        screen.activityRule.scenario.close()
        runBlocking {
            ids.forEach { id ->
                runCatching { t.exports.dismiss(id) }
                runCatching { t.projects.delete(id) }
            }
        }
    }
    private fun choose(name:String) {screen.onNodeWithText(name).performScrollTo().performClick()}
    @Test fun cancelCropRecoversTheOpeningViewport() {
        val before=Viewport(2.744f,Point(-140f,78f))
        screen.runOnIdle { vm.view(before) }
        val original=vm.state.value.editor!!.project
        choose("Crop")
        choose("1:1")
        choose("Rotate right")
        screen.activityRule.scenario.recreate()
        waitFor { it.editor?.session?.tool==Tool.CROP }
        screen.onNodeWithContentDescription("Cancel").performClick()
        waitFor { it.editor?.tool==null }
        val returned=vm.state.value.editor!!
        assertEquals(original,returned.project)
        assertFalse(returned.canUndo)
        assertEquals(before,returned.view)
    }

    @Test fun zoomButtonsForgetOldPanAtFit() {
        screen.runOnIdle { vm.view(Viewport(1.4f,Point(800f,0f))) }
        screen.onNodeWithContentDescription("Zoom out").performClick()
        waitFor { it.editor?.view?.zoom==1f }
        screen.onNodeWithContentDescription("Zoom in").performClick()
        waitFor { it.editor?.view?.zoom==1.4f }
        assertEquals(Point.Zero,vm.state.value.editor!!.view.pan)
        assertFalse(vm.state.value.editor!!.canUndo)
    }

    @Test fun completedAndInterruptedStrokesHaveSeparateHistory() {
        choose("Draw")
        val canvas=screen.onNode(hasContentDescription("Image canvas",substring=true))
        val gap=androidx.compose.ui.geometry.Offset(48f,0f)
        canvas.performTouchInput {
            down(center-gap)
            moveTo(center)
            moveTo(center+gap)
            up()
        }
        waitFor { it.editor?.project?.recipe?.objects?.size==1 && it.editor?.dirty==false }
        val first=vm.state.value.editor!!.project
        assertEquals(Kind.STROKE,first.recipe.objects.single().kind)
        assertTrue(first.recipe.objects.single().points.size>=2)
        canvas.performTouchInput {
            down(center+gap)
            moveTo(center-gap)
            cancel()
        }
        screen.waitForIdle()
        assertEquals(first,vm.state.value.editor!!.project)
        screen.onNodeWithContentDescription("Undo stroke").performClick()
        waitFor { it.editor?.project?.recipe?.objects?.isEmpty()==true }
        screen.onNodeWithContentDescription("Undo").performClick()
        waitFor { it.editor?.project?.recipe==first.recipe && it.editor?.dirty==false }
    }

    @Test fun resizingLinksBothDirectionsAndNeverUpscales() {
        screen.onNodeWithText("Export").performClick()
        waitFor { it.page==Page.EXPORT && it.editor!!.preview.edge<=512 }
        fun dimension(name:String)=screen.onNode(hasSetTextAction() and hasText(name)).performScrollTo()
        dimension("Width").performTextReplacement("601")
        waitFor { it.output?.size==Pixels(601,451) }
        dimension("Height").performTextReplacement("450")
        waitFor { it.output?.size==Pixels(600,450) }
        dimension("Width").performTextReplacement("1201")
        screen.waitForIdle()
        assertEquals(Pixels(600,450),vm.state.value.output!!.size)
        screen.onNodeWithText("Native size").performScrollTo().performClick()
        waitFor { it.output?.size==Pixels(1200,900) }
        screen.onNodeWithText("50%").performScrollTo().performClick()
        waitFor { it.output?.size==Pixels(600,450) }
        // The IME inset animates independently of Compose's test clock.
        screen.waitUntil(3000) { screen.onAllNodesWithContentDescription("Back").fetchSemanticsNodes().size==1 }
        screen.onNodeWithContentDescription("Back").performClick()
        waitFor { it.page==Page.EDIT }
        assertFalse(vm.state.value.editor!!.canUndo)
    }

    @Test fun pinchDoesNotDrawOrEnterUndoHistory() {
        choose("Draw")
        val canvas=screen.onNode(hasContentDescription("Image canvas",substring=true))
        val gap=androidx.compose.ui.geometry.Offset(42f,0f)
        val project=vm.state.value.editor!!.project
        canvas.performTouchInput {
            down(0,center-gap)
            down(1,center+gap)
            for (step in 2..4) {
                updatePointerTo(0,center-gap*step.toFloat())
                updatePointerTo(1,center+gap*step.toFloat())
                move()
            }
            up(1)
            up(0)
        }
        waitFor { (it.editor?.view?.zoom ?: 1f)>1.4f }
        val after=vm.state.value.editor!!
        assertEquals(project,after.project)
        assertFalse(after.canUndo)
        assertTrue(after.recipe.objects.isEmpty())
    }

    @Test fun rotationAndTransactionBoundaries() {
        choose("Adjust")
        screen.onNodeWithContentDescription("Export").assertDoesNotExist()
        screen.onNodeWithText("Export").assertIsNotEnabled()
        screen.onNodeWithContentDescription("Brightness").performSemanticsAction(
            androidx.compose.ui.semantics.SemanticsActions.SetProgress) { it(42f) }
        waitFor {it.editor?.recipe?.adjustments?.brightness==42}
        screen.activityRule.scenario.recreate()
        waitFor {it.editor?.session?.working?.adjustments?.brightness==42}
        screen.onNodeWithContentDescription("Cancel").performClick()
        assertEquals(0,vm.state.value.editor!!.recipe.adjustments.brightness)
        screen.onNodeWithContentDescription("Undo").assertIsNotEnabled()
        choose("Crop")
        choose("1:1")
        choose("Rotate right")
        screen.onNodeWithText("Apply").performClick()
        waitFor {it.editor?.project?.native==Pixels(900,900) && it.editor?.dirty==false}
        screen.onNodeWithContentDescription("Undo").performClick()
        waitFor { it.editor?.project?.native==Pixels(1200,900) }
        screen.onNodeWithContentDescription("Redo").performClick()
        waitFor {it.editor?.project?.native==Pixels(900,900)}
        screen.onNodeWithText("Compare").performClick()
        assertTrue(vm.state.value.editor!!.compare)
        screen.onNodeWithText("Show edits").performClick()
        assertFalse(vm.state.value.editor!!.compare)
    }
    @Test fun textAndShapeEditingViaControls() {
        choose("Text")
        screen.onNode(hasSetTextAction()).performTextInput("Sunset 12\nمرحبا")
        screen.runOnIdle {
            val text=checkNotNull(vm.state.value.editor?.selected)
            vm.live(text.copy(weight=77f))
            vm.finishLive()
        }
        screen.onNode(hasSetTextAction()).performTextReplacement("Sunset 123\nمرحبا")
        waitFor {it.editor?.selected?.text=="Sunset 123\nمرحبا" && it.editor?.liveMark==null}
        screen.onNodeWithText("Apply").performClick()
        waitFor {it.editor?.project?.recipe?.objects?.size==1 && it.editor?.dirty==false}
        assertEquals(77f,vm.state.value.editor!!.recipe.objects.single().weight,0f)
        choose("Shapes")
        choose("Rectangle")
        waitFor {it.editor?.project?.recipe?.objects?.size==2}
        choose("Order")
        choose("Send backward")
        waitFor {it.editor?.project?.recipe?.objects?.firstOrNull()?.kind==Kind.RECTANGLE}
        screen.onNodeWithText("Done").performClick()
        choose("Objects")
        screen.onNodeWithText("Objects (2)").performScrollTo().performClick()
        screen.onNodeWithText("Text 2").performClick()
        screen.onNodeWithContentDescription("Delete object").performClick()
        screen.onNodeWithText("Delete").performClick()
        waitFor { it.editor?.project?.recipe?.objects?.size==1 }
        screen.onNodeWithContentDescription("Undo").performClick()
        waitFor {it.editor?.project?.recipe?.objects?.size==2 && it.editor?.dirty==false}
        val full=runBlocking { t.projects.open(ids.first()) }
        assertTrue(full.project.recipe.objects.last().text.contains("مرحبا"))
    }
    @Test fun unreadablePublicationStatusRequiresDeliberateRetry() {
        val project=vm.state.value.editor!!.project
        screen.runOnIdle { vm.leave() }
        waitFor { it.page==Page.HOME && it.busy==null }
        val ledger=File(t.context.noBackupFilesDir,"exports/${project.id}.json")
        ledger.writeText("{invalid")
        screen.runOnIdle { vm.open(project.id) }
        waitFor { it.page==Page.EXPORT && it.busy==null }
        assertEquals(Phase.UNKNOWN,vm.state.value.result?.phase)
        screen.runOnIdle { vm.startExport() }
        waitFor { it.prompt==Prompt.RETRY_UNKNOWN }
        assertNull(vm.state.value.phase)
        assertEquals("{invalid",ledger.readText())
        screen.onNodeWithText("Cancel").performClick()
        waitFor { it.prompt==null }
        assertEquals(project,vm.state.value.editor!!.project)
    }
    @Test fun duplicateTapIsSingleExportAndBackDoesNotDiscardDraft() {
        val initialEdge=vm.state.value.editor!!.preview.edge
        screen.onNodeWithText("Export").performClick()
        waitFor {it.page==Page.EXPORT && it.editor!!.preview.edge<=512}
        val p=vm.state.value.editor!!.project
        screen.runOnIdle {
            vm.output(Output("test",p.native.width(200),Format.PNG,destination=Destination.GALLERY))
            if (Build.VERSION.SDK_INT>=29) { vm.startExport(); vm.startExport() }
        }
        if(Build.VERSION.SDK_INT>=29) {
            waitFor {it.page==Page.SAVED}
            val r=vm.state.value.result!!
            val uri=Uri.parse(r.uri)
            try {
                assertEquals(200,t.read(uri).width)
                screen.onNodeWithText("Back to editor").performScrollTo().performClick()
            } finally {t.discard(uri)}
        } else screen.onNodeWithContentDescription("Back").performClick()
        waitFor { it.page==Page.EDIT && it.editor!!.preview.edge==initialEdge }
        screen.onNodeWithContentDescription("Back").performClick()
        waitFor { it.page==Page.HOME && it.drafts.any {d->d.id==p.id} }
    }
}
