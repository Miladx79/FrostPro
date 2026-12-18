/*
 * FrostPro — Copyright (C) 2026 Miladx79. GPL-3.0-or-later.
 */
package com.milad.frostpro.engine.a11y

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo

/** Screen bounds of a node (plain ints, so the decision code runs in JVM unit tests without Android). */
data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val isEmpty get() = right <= left || bottom <= top
    val centerX get() = (left + right) / 2
    val centerY get() = (top + bottom) / 2
    fun toRect() = Rect(left, top, right, bottom)
    /** Do the two boxes share any area (touching edges do not count)? */
    fun overlaps(o: Box) = !isEmpty && !o.isEmpty && left < o.right && o.left < right && top < o.bottom && o.top < bottom
    fun contains(x: Int, y: Int) = x in left until right && y in top until bottom
    companion object { val EMPTY = Box(0, 0, 0, 0) }
}

/**
 * The parts of an accessibility node that FrostPro's clear-cache decisions read. The service wraps the real
 * [AccessibilityNodeInfo] ([A11yNode]); unit tests build trees from recorded window dumps (uiautomator XML) of AOSP and
 * HyperOS screens, so the never-clear-data rules are tested on whole screens, not only on single labels.
 */
interface UiNode {
    val text: CharSequence?
    val desc: CharSequence?
    val viewId: String?
    val className: CharSequence?
    /** isClickable, or ACTION_CLICK in its action list. */
    val clickable: Boolean
    val enabled: Boolean
    val visible: Boolean
    val scrollable: Boolean
    val box: Box
    val windowId: Int
    val parent: UiNode?
    val childCount: Int
    fun child(i: Int): UiNode?
}

/** A window on screen: its root node and the package that drew it. */
data class UiWindow(val root: UiNode, val pkg: String?)

/** The real thing. Equality follows AccessibilityNodeInfo's (same source node in the same window). */
class A11yNode(val raw: AccessibilityNodeInfo) : UiNode {
    override val text: CharSequence? get() = raw.text
    override val desc: CharSequence? get() = raw.contentDescription
    override val viewId: String? get() = raw.viewIdResourceName
    override val className: CharSequence? get() = raw.className
    override val clickable: Boolean get() = raw.isClickable || raw.actionList.any { it.id == AccessibilityNodeInfo.ACTION_CLICK }
    override val enabled: Boolean get() = raw.isEnabled
    override val visible: Boolean get() = raw.isVisibleToUser
    override val scrollable: Boolean get() = raw.isScrollable
    override val box: Box get() = Rect().also { raw.getBoundsInScreen(it) }.let { Box(it.left, it.top, it.right, it.bottom) }
    override val windowId: Int get() = raw.windowId
    override val parent: UiNode? get() = raw.parent?.let(::A11yNode)
    override val childCount: Int get() = raw.childCount
    override fun child(i: Int): UiNode? = raw.getChild(i)?.let(::A11yNode)
    override fun equals(other: Any?) = other is A11yNode && other.raw == raw
    override fun hashCode() = raw.hashCode()
}

/** Breadth-first walk (at most [limit] nodes). */
inline fun UiNode.walk(limit: Int = 2500, block: (UiNode) -> Unit) {
    val queue = ArrayDeque<UiNode>()
    queue.add(this)
    var n = 0
    while (queue.isNotEmpty() && n < limit) {
        val node = queue.removeFirst(); n++
        block(node)
        for (i in 0 until node.childCount) node.child(i)?.let { queue.add(it) }
    }
}
