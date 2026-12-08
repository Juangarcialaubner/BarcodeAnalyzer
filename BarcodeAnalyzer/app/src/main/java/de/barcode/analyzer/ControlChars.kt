package de.barcode.analyzer

/** Macht Steuerzeichen (ASCII 0–31 und 127) sichtbar, z. B. <GS>, <CR>, <LF>. */
object ControlChars {

    private val names = arrayOf(
        "NUL", "SOH", "STX", "ETX", "EOT", "ENQ", "ACK", "BEL",
        "BS", "TAB", "LF", "VT", "FF", "CR", "SO", "SI",
        "DLE", "DC1", "DC2", "DC3", "DC4", "NAK", "SYN", "ETB",
        "CAN", "EM", "SUB", "ESC", "FS", "GS", "RS", "US",
    )

    private fun isControl(c: Char) = c.code < 32 || c.code == 127

    private fun nameOf(c: Char) = if (c.code == 127) "DEL" else names[c.code]

    /** Text mit sichtbaren Steuerzeichen. */
    fun visible(s: String): String = buildString {
        for (c in s) {
            if (isControl(c)) {
                append('<').append(nameOf(c)).append('>')
                if (c == '\n') append('\n') // Zeilenumbruch zusätzlich ausführen, bleibt lesbar
            } else append(c)
        }
    }

    /** Text ohne Steuerzeichen. */
    fun stripped(s: String): String = s.filterNot { isControl(it) }

    /** Zusammenfassung, z. B. "3 (GS ×2, CR ×1)" oder "keine". */
    fun summary(s: String): String {
        val counts = linkedMapOf<String, Int>()
        for (c in s) if (isControl(c)) {
            val n = "${nameOf(c)} (0x%02X)".format(c.code)
            counts[n] = (counts[n] ?: 0) + 1
        }
        if (counts.isEmpty()) return "keine"
        return "${counts.values.sum()} – " +
            counts.entries.joinToString(", ") { "${it.key} ×${it.value}" }
    }

    /** Fertiger Textblock für die Anzeige. */
    fun block(s: String): String = buildString {
        val sum = summary(s)
        appendLine("Steuerzeichen: $sum")
        appendLine("Länge: ${s.length} Zeichen (ohne Steuerzeichen: ${stripped(s).length})")
        appendLine()
        if (sum != "keine") {
            appendLine("── Inhalt MIT Steuerzeichen ──")
            appendLine(visible(s))
            appendLine()
            appendLine("── Inhalt OHNE Steuerzeichen ──")
            append(stripped(s))
        } else {
            appendLine("── Inhalt ──")
            append(s)
        }
    }
}
