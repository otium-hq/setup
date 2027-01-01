package run.otium.setup

import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo

private const val SWITCH_MS = 1_000L

/** Does `step` on this screen. False if it can't be done yet. */
fun List<AccessibilityNodeInfo>.perform(step: Step): Boolean {
    val fields = filter { it.isEditable }
    return when (step) {
        is Step.Type -> fields.size == step.of && fields[step.field].type(step.text)

        is Step.Tap -> labelled(step.label).around { it.isClickable && it.isEnabled }?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true

        is Step.TurnOn -> labelled(step.label).around { it.isCheckable }?.let { switch ->
            if (!switch.isChecked) {
                switch.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                // Reason: a second click before the app shows the first would turn it off again
                Thread.sleep(SWITCH_MS)
            }
            switch.refresh() && switch.isChecked
        } == true

        is Step.See -> listOfNotNull(step.label, step.or).flatMap { labelled(it) }.any { it.words?.contains(step.with) == true }

        is Step.IfAsked -> error("never done as one step")
    }
}

/** Whether the switch called `label` is on. */
fun List<AccessibilityNodeInfo>.isOn(label: String): Boolean = labelled(label).around { it.isCheckable }?.isChecked == true

private fun List<AccessibilityNodeInfo>.labelled(label: String) = filter { it.words?.startsWith(label) == true }

private val AccessibilityNodeInfo.words: CharSequence? get() = text ?: contentDescription

/** The first button or switch one of these labels sits on: the label is often a part of its own inside it. */
private fun List<AccessibilityNodeInfo>.around(fits: (AccessibilityNodeInfo) -> Boolean) = firstNotNullOfOrNull { label -> generateSequence(label) { it.parent }.firstOrNull(fits) }

// Reason: Flutter apps drop text set on a field that isn't focused, so the first try only focuses it
private fun AccessibilityNodeInfo.type(text: String): Boolean = if (isFocused) {
    performAction(
        AccessibilityNodeInfo.ACTION_SET_TEXT,
        Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) },
    )
} else {
    performAction(AccessibilityNodeInfo.ACTION_CLICK)
    false
}

/** This node and everything below it, top to bottom. */
fun AccessibilityNodeInfo.all(): List<AccessibilityNodeInfo> = listOf(this) + (0 until childCount).mapNotNull { getChild(it) }.flatMap { it.all() }
