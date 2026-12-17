package com.milad.frostpro.engine.a11y

import org.w3c.dom.Element
import javax.xml.parsers.DocumentBuilderFactory

/** Loads a uiautomator-XML window dump from test resources as [UiWindow]s (see resources/screens/README.md). */
object XmlScreens {
    class XmlNode(private val e: Element, override val parent: XmlNode?, override val windowId: Int) : UiNode {
        private fun a(name: String): String? = e.getAttribute(name).takeIf { e.hasAttribute(name) }
        override val text: CharSequence? get() = a("text")?.ifEmpty { null }
        override val desc: CharSequence? get() = a("content-desc")?.ifEmpty { null }
        override val viewId: String? get() = a("resource-id")?.ifEmpty { null }
        override val className: CharSequence? get() = a("class")
        override val clickable: Boolean get() = a("clickable") == "true"
        override val enabled: Boolean get() = a("enabled") != "false"
        override val visible: Boolean get() = a("visible-to-user") != "false"
        override val scrollable: Boolean get() = a("scrollable") == "true"
        override val box: Box get() {
            val m = Regex("""\[(-?\d+),(-?\d+)]\[(-?\d+),(-?\d+)]""").find(a("bounds").orEmpty()) ?: return Box.EMPTY
            val (l, t, r, b) = m.destructured
            return Box(l.toInt(), t.toInt(), r.toInt(), b.toInt())
        }
        val pkg: String? get() = a("package")
        private val kids: List<XmlNode> by lazy {
            val out = ArrayList<XmlNode>()
            val nl = e.childNodes
            for (i in 0 until nl.length) (nl.item(i) as? Element)?.takeIf { it.tagName == "node" }?.let { out += XmlNode(it, this, windowId) }
            out
        }
        override val childCount: Int get() = kids.size
        override fun child(i: Int): UiNode? = kids.getOrNull(i)
        override fun equals(other: Any?) = other is XmlNode && other.e === e
        override fun hashCode() = System.identityHashCode(e)
        override fun toString() = "XmlNode(${className}, '${text}', ${viewId})"
    }

    fun load(name: String): List<UiWindow> {
        val stream = XmlScreens::class.java.classLoader!!.getResourceAsStream("screens/$name") ?: error("fixture $name missing")
        val doc = stream.use { DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(it) }
        val root = doc.documentElement
        val out = ArrayList<UiWindow>()
        val nl = root.childNodes
        var idx = 0
        for (i in 0 until nl.length) {
            val el = nl.item(i) as? Element ?: continue
            if (el.tagName != "node") continue
            val id = el.getAttribute("window-id").toIntOrNull() ?: idx
            val node = XmlNode(el, null, id)
            out += UiWindow(node, node.pkg)
            idx++
        }
        return out
    }

    /** Every node of every window. */
    fun all(ws: List<UiWindow>): List<UiNode> = buildList { ws.forEach { w -> w.root.walk(10_000) { add(it) } } }
}
