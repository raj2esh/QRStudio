package app.qrstudio

import app.qrstudio.core.*
import app.qrstudio.domain.*
import org.junit.Assert.*
import org.junit.Test
import org.w3c.dom.Element
import javax.xml.parsers.DocumentBuilderFactory

class SvgTest {
    private val payload = "https://example.com/svg?q=1"
    private fun parse(svg: String) = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(svg.byteInputStream()).documentElement

    @Test fun wellFormedForEveryStyle() {
        val m = QrEngine.encode(payload, EcLevel.Q).getOrThrow()
        for (d in DotStyle.entries) for (c in CornerStyle.entries) for (g in listOf(null, 0xFF2563EB.toInt())) {
            val svg = QrSvg.build(m, QrStyle(dots = d, corners = c, gradientEnd = g, ec = EcLevel.Q), null)
            val root = parse(svg)
            assertEquals("svg", root.tagName); assertTrue(root.getAttribute("viewBox").startsWith("0 0 "))
            assertEquals(g != null, svg.contains("linearGradient"))
        }
    }
    @Test fun logoIsEmbeddedAsDataUri() {
        val m = QrEngine.encode(payload, EcLevel.H).getOrThrow()
        val svg = QrSvg.build(m, QrStyle(ec = EcLevel.H, hasLogo = true, logoFraction = 0.2), "QUJD")
        parse(svg); assertTrue(svg.contains("data:image/png;base64,QUJD"))
        assertFalse(QrSvg.build(m, QrStyle(ec = EcLevel.H, hasLogo = false), "QUJD").contains("<image"))
    }
    /** Square-style SVG is only <rect>/<path> primitives: rasterise them and decode, proving the vector output scans. */
    @Test fun squareSvgRasterisesAndDecodes() {
        val m = QrEngine.encode(payload, EcLevel.M).getOrThrow()
        val style = QrStyle(ec = EcLevel.M, foreground = 0xFF000000.toInt(), background = 0xFFFFFFFF.toInt())
        val root = parse(QrSvg.build(m, style, null))
        val vb = root.getAttribute("viewBox").split(" ").map { it.toInt() }; val total = vb[2]; val scale = 8; val px = total * scale
        val img = IntArray(px * px) { 0xFFFFFFFF.toInt() }
        fun fill(x: Int, y: Int, w: Int, h: Int) { for (yy in y * scale until (y + h) * scale) for (xx in x * scale until (x + w) * scale) img[yy * px + xx] = 0xFF000000.toInt() }
        val rects = root.getElementsByTagName("rect")
        for (i in 0 until rects.length) { val e = rects.item(i) as Element; if (e.hasAttribute("x")) fill(e.getAttribute("x").toInt(), e.getAttribute("y").toInt(), e.getAttribute("width").toInt(), e.getAttribute("height").toInt()) }
        // finder rings are paths: "M x y h7 v7 h-7 z M x+1 y+1 v5 h5 v-5 z" (evenodd)
        val paths = root.getElementsByTagName("path")
        for (i in 0 until paths.length) { val d = (paths.item(i) as Element).getAttribute("d"); val n = Regex("M(\\d+) (\\d+) h7").find(d)!!.groupValues; val x = n[1].toInt(); val y = n[2].toInt()
            fill(x, y, 7, 1); fill(x, y + 6, 7, 1); fill(x, y + 1, 1, 5); fill(x + 6, y + 1, 1, 5) }
        assertEquals(payload, QrEngine.decode(px, px, img))
    }
    @Test fun squareSvgContainsOneRectPerDataModule() {
        val m = QrEngine.encode(payload, EcLevel.M).getOrThrow()
        val svg = QrSvg.build(m, QrStyle(), null)
        var dataDark = 0; for (y in 0 until m.size) for (x in 0 until m.size) if (m.isDark(x, y) && !m.isFinder(x, y)) dataDark++
        // data rects + 3 finder centres + 1 background rect
        assertEquals(dataDark + 3 + 1, Regex("<rect ").findAll(svg).count())
    }
}
