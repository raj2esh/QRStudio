package app.qrstudio.core

import app.qrstudio.domain.*
import java.util.Locale

/** Vector export of a styled QR code. Geometry mirrors [QrEngine.render]. */
object QrSvg {
    private fun hex(c: Int) = String.format(Locale.ROOT, "#%06X", c and 0xFFFFFF)
    private fun n(v: Double): String = java.math.BigDecimal(v).setScale(3, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

    /** [logoPngBase64] is a PNG of the logo; it is embedded as a data URI so the SVG is self-contained. */
    fun build(m: QrMatrix, style: QrStyle, logoPngBase64: String?): String {
        val q = style.quietZone.coerceIn(QrStyle.MIN_QUIET, QrStyle.MAX_QUIET)
        val total = m.size + 2 * q
        val lm = if (logoPngBase64 != null && style.hasLogo) QrEngine.logoModules(m.size, style.ec, style.logoFraction) else 0
        val lo = (m.size - lm) / 2
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8"?>""").append('\n')
        sb.append("""<svg xmlns="http://www.w3.org/2000/svg" xmlns:xlink="http://www.w3.org/1999/xlink" viewBox="0 0 $total $total" width="${style.sizePx}" height="${style.sizePx}" shape-rendering="${if (style.dots == DotStyle.SQUARE && style.corners == CornerStyle.SQUARE) "crispEdges" else "geometricPrecision"}">""").append('\n')
        val fill: String
        if (style.gradientEnd != null) {
            sb.append("""<defs><linearGradient id="g" gradientUnits="userSpaceOnUse" x1="0" y1="0" x2="$total" y2="$total"><stop offset="0" stop-color="${hex(style.foreground)}"/><stop offset="1" stop-color="${hex(style.gradientEnd)}"/></linearGradient></defs>""").append('\n')
            fill = "url(#g)"
        } else fill = hex(style.foreground)
        sb.append("""<rect width="$total" height="$total" fill="${hex(style.background)}"/>""").append('\n')
        sb.append("""<g fill="$fill">""").append('\n')
        for (y in 0 until m.size) for (x in 0 until m.size) {
            if (!m.isDark(x, y) || m.isFinder(x, y)) continue
            if (lm > 0 && x >= lo && x < lo + lm && y >= lo && y < lo + lm) continue
            val ox = x + q; val oy = y + q
            when (style.dots) {
                DotStyle.SQUARE -> sb.append("""<rect x="$ox" y="$oy" width="1" height="1"/>""")
                DotStyle.ROUNDED -> sb.append("""<rect x="$ox" y="$oy" width="1" height="1" rx="0.32"/>""")
                DotStyle.CIRCLE -> sb.append("""<circle cx="${ox + 0.5}" cy="${oy + 0.5}" r="0.46"/>""")
            }
            sb.append('\n')
        }
        for ((fx, fy) in listOf(0 to 0, m.size - 7 to 0, 0 to m.size - 7)) {
            val x = fx + q; val y = fy + q
            when (style.corners) {
                CornerStyle.SQUARE -> {
                    sb.append("""<path fill-rule="evenodd" d="M$x $y h7 v7 h-7 z M${x + 1} ${y + 1} v5 h5 v-5 z"/>""")
                    sb.append("""<rect x="${x + 2}" y="${y + 2}" width="3" height="3"/>""")
                }
                CornerStyle.ROUNDED -> {
                    sb.append("""<path fill-rule="evenodd" d="${rrPath(x.toDouble(), y.toDouble(), 7.0, 2.0)} ${rrPath(x + 1.0, y + 1.0, 5.0, 1.0)}"/>""")
                    sb.append("""<rect x="${x + 2}" y="${y + 2}" width="3" height="3" rx="0.9"/>""")
                }
                CornerStyle.CIRCLE -> {
                    sb.append("""<path fill-rule="evenodd" d="${circlePath(x + 3.5, y + 3.5, 3.5)} ${circlePath(x + 3.5, y + 3.5, 2.5)}"/>""")
                    sb.append("""<circle cx="${x + 3.5}" cy="${y + 3.5}" r="1.5"/>""")
                }
            }
            sb.append('\n')
        }
        sb.append("</g>\n")
        if (lm > 0 && logoPngBase64 != null) {
            val px = lo + q
            sb.append("""<rect x="$px" y="$px" width="$lm" height="$lm" fill="${hex(style.background)}"/>""").append('\n')
            sb.append("""<image x="${n(px + 0.5)}" y="${n(px + 0.5)}" width="${lm - 1}" height="${lm - 1}" preserveAspectRatio="xMidYMid meet" xlink:href="data:image/png;base64,$logoPngBase64"/>""").append('\n')
        }
        sb.append("</svg>\n")
        return sb.toString()
    }

    private fun rrPath(x: Double, y: Double, s: Double, r: Double): String =
        "M${n(x + r)} ${n(y)} h${n(s - 2 * r)} a${n(r)} ${n(r)} 0 0 1 ${n(r)} ${n(r)} v${n(s - 2 * r)} a${n(r)} ${n(r)} 0 0 1 ${n(-r)} ${n(r)} h${n(-(s - 2 * r))} a${n(r)} ${n(r)} 0 0 1 ${n(-r)} ${n(-r)} v${n(-(s - 2 * r))} a${n(r)} ${n(r)} 0 0 1 ${n(r)} ${n(-r)} z"
    private fun circlePath(cx: Double, cy: Double, r: Double): String =
        "M${n(cx - r)} ${n(cy)} a${n(r)} ${n(r)} 0 1 0 ${n(2 * r)} 0 a${n(r)} ${n(r)} 0 1 0 ${n(-2 * r)} 0 z"
}
