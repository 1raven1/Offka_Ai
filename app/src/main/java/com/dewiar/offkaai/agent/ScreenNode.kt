package com.dewiar.offkaai.agent

import android.view.accessibility.AccessibilityNodeInfo

/** One on-screen element in the compact form the model will receive. */
data class ScreenNode(
    val viewId: String,
    val text: String,
    val className: String,
    val clickable: Boolean,
    val scrollable: Boolean,
) {
    /** One-line rendering used when the tree is sent to the model as text. */
    fun render(index: Int): String =
        "#$viewId text=\"$text\" class=$className clickable=$clickable scrollable=$scrollable"
}

/** Flattens an accessibility subtree into at most [MAX_NODES] compact nodes. */
object ScreenNodeParser {

    private const val MAX_NODES = 200

    fun from(root: AccessibilityNodeInfo?): List<ScreenNode> {
        val collected = ArrayList<ScreenNode>(MAX_NODES)
        collect(node = root, out = collected)
        return collected
    }

    private fun collect(node: AccessibilityNodeInfo?, out: MutableList<ScreenNode>) {
        if (node == null || out.size >= MAX_NODES) return

        out.add(
            ScreenNode(
                viewId = node.viewIdResourceName ?: "",
                text = node.text?.toString().orEmpty(),
                className = node.className?.toString() ?: "",
                clickable = node.isClickable,
                scrollable = node.isScrollable,
            )
        )

        for (childIndex in 0 until node.childCount) {
            collect(node.getChild(childIndex), out)
        }
    }
}
