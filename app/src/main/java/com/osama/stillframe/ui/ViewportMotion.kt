package com.osama.stillframe.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import com.osama.stillframe.editor.Viewport
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * UI-thread-only state for an in-progress gesture. The two draw layers attach
 * only while mounted. Changing an offset never schedules a text layout or
 * editor recomposition. The ViewModel receives the final viewport at lift.
 */
internal class ViewportMotion {
    var value: Viewport? = null
        private set
    var canvas: MotionNode? = null
    var label: MotionNode? = null
    fun moveTo(next: Viewport?) {
        val old=value
        if (old==next) return
        value=next
        canvas?.repaint()
        if (next==null) label?.finishReadout()
        else if (old?.percent() != next.percent()) label?.scheduleReadout()
    }
    private fun Viewport.percent() = (zoom*100).roundToInt()
}

internal fun Modifier.followMotion(motion:ViewportMotion, label:Boolean=false):Modifier =
    this.then(MotionElement(motion,label))

private data class MotionElement(val motion:ViewportMotion,val label:Boolean):ModifierNodeElement<MotionNode>() {
    override fun create() = MotionNode(motion,label)
    override fun update(node:MotionNode) { node.update(motion,label) }
    override fun InspectorInfo.inspectableProperties() { name="followMotion" }
}

internal class MotionNode(private var motion:ViewportMotion,private var label:Boolean) :
    Modifier.Node(), DrawModifierNode {
    private var readoutJob: Job?=null

    // Only the number is coalesced. The photo follows every move. One pending
    // repaint reads the latest percentage even if the fingers pause in place.
    fun scheduleReadout() {
        if (!isAttached || readoutJob!=null) return
        readoutJob=coroutineScope.launch {
            delay(85)
            readoutJob=null
            repaint()
        }
    }
    fun finishReadout() {
        readoutJob?.cancel()
        readoutJob=null
        repaint()
    }

    private fun bind() {
        if (label) motion.label=this else motion.canvas=this
    }
    private fun unbind() {
        readoutJob?.cancel()
        readoutJob=null
        if (motion.label===this) motion.label=null
        if (motion.canvas===this) motion.canvas=null
    }
    override fun onAttach() = bind()
    override fun onDetach() = unbind()
    fun update(newMotion:ViewportMotion,readout:Boolean) {
        unbind()
        motion=newMotion
        label=readout
        if (isAttached) bind()
    }
    fun repaint() { if (isAttached) invalidateDraw() }
    override fun ContentDrawScope.draw() = drawContent()
}
