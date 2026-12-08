package de.barcode.analyzer

/**
 * Zerlegt GS1-Daten (GS1-128, GS1 DataMatrix, GS1 QR, GS1 DataBar) in ihre
 * Datenbezeichner (AIs), z. B. (01) GTIN, (10) Charge, (17) Verfallsdatum.
 */
object Gs1 {

    private const val GS = '\u001D'

    /** fixed = feste Länge der Daten (ohne AI), sonst max = Höchstlänge. */
    private data class Ai(
        val name: String,
        val fixed: Int? = null,
        val max: Int = 0,
        val kind: Kind = Kind.TEXT,
        val unit: String = "",
    )

    private enum class Kind { TEXT, NUM, DATE, CHECK, DECIMAL }

    private val table: Map<String, Ai> = buildMap {
        put("00", Ai("SSCC (Versandeinheit)", fixed = 18, kind = Kind.CHECK))
        put("01", Ai("GTIN (Artikelnummer)", fixed = 14, kind = Kind.CHECK))
        put("02", Ai("GTIN der enthaltenen Ware", fixed = 14, kind = Kind.CHECK))
        put("10", Ai("Charge / Los", max = 20))
        put("11", Ai("Herstellungsdatum", fixed = 6, kind = Kind.DATE))
        put("12", Ai("Fälligkeitsdatum", fixed = 6, kind = Kind.DATE))
        put("13", Ai("Verpackungsdatum", fixed = 6, kind = Kind.DATE))
        put("15", Ai("Mindesthaltbarkeitsdatum", fixed = 6, kind = Kind.DATE))
        put("16", Ai("Verkaufsdatum", fixed = 6, kind = Kind.DATE))
        put("17", Ai("Verfallsdatum", fixed = 6, kind = Kind.DATE))
        put("20", Ai("Produktvariante", fixed = 2, kind = Kind.NUM))
        put("21", Ai("Seriennummer", max = 20))
        put("22", Ai("Konsumgüter-Variante", max = 20))
        put("235", Ai("Serienkomponente (TPX)", max = 28))
        put("240", Ai("Zusätzliche Produkt-ID", max = 30))
        put("241", Ai("Kunden-Artikelnummer", max = 30))
        put("242", Ai("Variantennummer (MTO)", max = 6, kind = Kind.NUM))
        put("243", Ai("Verpackungskomponente", max = 20))
        put("250", Ai("Sekundäre Seriennummer", max = 30))
        put("251", Ai("Referenz Ursprungsartikel", max = 30))
        put("253", Ai("GDTI (Dokument-ID)", max = 30))
        put("254", Ai("GLN-Erweiterung", max = 20))
        put("255", Ai("GCN (Coupon)", max = 25))
        put("30", Ai("Menge (variabel)", max = 8, kind = Kind.NUM))
        put("37", Ai("Anzahl enthaltener Einheiten", max = 8, kind = Kind.NUM))
        put("400", Ai("Auftragsnummer des Kunden", max = 30))
        put("401", Ai("GINC (Sendungsnummer)", max = 30))
        put("402", Ai("GSIN (Lieferungsnummer)", fixed = 17, kind = Kind.CHECK))
        put("403", Ai("Routing-Code", max = 30))
        put("410", Ai("GLN Warenempfänger", fixed = 13, kind = Kind.CHECK))
        put("411", Ai("GLN Rechnungsempfänger", fixed = 13, kind = Kind.CHECK))
        put("412", Ai("GLN Lieferant", fixed = 13, kind = Kind.CHECK))
        put("413", Ai("GLN Endempfänger", fixed = 13, kind = Kind.CHECK))
        put("414", Ai("GLN physischer Ort", fixed = 13, kind = Kind.CHECK))
        put("415", Ai("GLN Rechnungssteller", fixed = 13, kind = Kind.CHECK))
        put("416", Ai("GLN Produktions-/Serviceort", fixed = 13, kind = Kind.CHECK))
        put("417", Ai("GLN Partei", fixed = 13, kind = Kind.CHECK))
        put("420", Ai("Postleitzahl Empfänger", max = 20))
        put("421", Ai("PLZ Empfänger mit Ländercode", max = 12))
        put("422", Ai("Ursprungsland (ISO)", fixed = 3, kind = Kind.NUM))
        put("423", Ai("Land der Erstverarbeitung", max = 15, kind = Kind.NUM))
        put("424", Ai("Land der Verarbeitung", fixed = 3, kind = Kind.NUM))
        put("425", Ai("Land der Zerlegung", max = 15, kind = Kind.NUM))
        put("426", Ai("Land der vollständigen Verarbeitung", fixed = 3, kind = Kind.NUM))
        put("7001", Ai("NATO-Versorgungsnummer", fixed = 13, kind = Kind.NUM))
        put("7002", Ai("UNECE Fleischklassifizierung", max = 30))
        put("7003", Ai("Ablaufdatum und -uhrzeit", fixed = 10, kind = Kind.NUM))
        put("7004", Ai("Aktive Potenz", max = 4, kind = Kind.NUM))
        put("7006", Ai("Erstes Einfrierdatum", fixed = 6, kind = Kind.DATE))
        put("8001", Ai("Rollenprodukt-Maße", fixed = 14, kind = Kind.NUM))
        put("8002", Ai("Mobilfunk-Seriennummer", max = 20))
        put("8003", Ai("GRAI (Mehrwegbehälter)", max = 30))
        put("8004", Ai("GIAI (Anlagegut)", max = 30))
        put("8005", Ai("Preis pro Einheit", fixed = 6, kind = Kind.NUM))
        put("8006", Ai("ITIP (Artikelkomponente)", fixed = 18, kind = Kind.NUM))
        put("8007", Ai("IBAN", max = 34))
        put("8008", Ai("Herstellungsdatum und -uhrzeit", max = 12, kind = Kind.NUM))
        put("8010", Ai("CPID (Komponenten-ID)", max = 30))
        put("8011", Ai("CPID-Seriennummer", max = 12, kind = Kind.NUM))
        put("8012", Ai("Software-Version", max = 20))
        put("8013", Ai("GMN (Modellnummer)", max = 25))
        put("8017", Ai("GSRN Dienstleister", fixed = 18, kind = Kind.CHECK))
        put("8018", Ai("GSRN Empfänger", fixed = 18, kind = Kind.CHECK))
        put("8020", Ai("Zahlungsbeleg-Referenz", max = 25))
        put("8200", Ai("Produkt-URL", max = 70))
        put("90", Ai("Intern vereinbart", max = 30))
        for (i in 91..99) put("$i", Ai("Firmenintern", max = 90))

        // Maße / Gewichte: 4-stellig, letzte Ziffer = Anzahl Nachkommastellen
        val measures = mapOf(
            "310" to ("Nettogewicht" to "kg"), "311" to ("Länge" to "m"),
            "312" to ("Breite" to "m"), "313" to ("Höhe/Tiefe" to "m"),
            "314" to ("Fläche" to "m²"), "315" to ("Nettovolumen" to "l"),
            "316" to ("Nettovolumen" to "m³"), "320" to ("Nettogewicht" to "lb"),
            "330" to ("Bruttogewicht" to "kg"), "331" to ("Länge (Logistik)" to "m"),
            "332" to ("Breite (Logistik)" to "m"), "333" to ("Höhe (Logistik)" to "m"),
            "334" to ("Fläche (Logistik)" to "m²"), "335" to ("Bruttovolumen" to "l"),
            "336" to ("Bruttovolumen" to "m³"),
        )
        for ((p, nu) in measures) for (d in 0..5)
            put("$p$d", Ai(nu.first, fixed = 6, kind = Kind.DECIMAL, unit = nu.second))
        for (d in 0..9) {
            put("390$d", Ai("Zahlbetrag", max = 15, kind = Kind.DECIMAL))
            put("391$d", Ai("Zahlbetrag mit Währung (ISO)", max = 18, kind = Kind.NUM))
            put("392$d", Ai("Preis (variabel)", max = 15, kind = Kind.DECIMAL))
            put("393$d", Ai("Preis mit Währung (ISO)", max = 18, kind = Kind.NUM))
        }
    }

    /** Ist die AIM-Kennung eine GS1-Variante? */
    fun isGs1Aim(aim: String?): Boolean =
        aim in setOf("]C1", "]e0", "]d2", "]Q3", "]Q5", "]J1")

    private data class Field(val ai: String, val def: Ai, val value: String)

    private class ParseResult(val fields: List<Field>, val rest: String?)

    private fun parse(input: String): ParseResult {
        var s = input.trimStart(GS)
        if (s.startsWith("]C1") || s.startsWith("]d2") || s.startsWith("]Q3") ||
            s.startsWith("]e0") || s.startsWith("]J1")) s = s.substring(3)
        val fields = mutableListOf<Field>()
        var i = 0
        while (i < s.length) {
            if (s[i] == GS) { i++; continue }
            val key = (2..4).map { n -> if (i + n <= s.length) s.substring(i, i + n) else "" }
                .firstOrNull { it.isNotEmpty() && table.containsKey(it) }
                ?: return ParseResult(fields, s.substring(i))
            val def = table.getValue(key)
            i += key.length
            val value: String
            if (def.fixed != null) {
                val end = minOf(i + def.fixed, s.length)
                value = s.substring(i, end)
                i = end
            } else {
                var end = i
                while (end < s.length && s[end] != GS && end - i < def.max) end++
                value = s.substring(i, end)
                i = end
            }
            fields += Field(key, def, value)
        }
        return ParseResult(fields, null)
    }

    /** Wahrscheinlich GS1, auch ohne Kennung? (z. B. Tastatur-Modus ohne AIM-Präfix) */
    fun looksLike(data: String): Boolean {
        val d = data.trimStart(GS)
        if (!(d.startsWith("00") || d.startsWith("01") || d.startsWith("02"))) return false
        if (d.length < 16 || !d.substring(2, 16).all { it.isDigit() }) return false
        val r = parse(d)
        val f = r.fields.firstOrNull() ?: return false
        return r.rest == null && checkDigitOk(f.value)
    }

    /** Fertiger Textblock mit den aufgeschlüsselten Feldern. */
    fun block(data: String, guessed: Boolean = false): String = buildString {
        val r = parse(data)
        appendLine()
        appendLine()
        appendLine(if (guessed) "── GS1-Daten (vermutlich GS1) ──" else "── GS1-Daten ──")
        if (r.fields.isEmpty()) {
            appendLine("Keine bekannten GS1-Datenbezeichner gefunden.")
        }
        for (f in r.fields) {
            appendLine("(${f.ai}) ${f.def.name}")
            appendLine("     ${format(f)}")
        }
        r.rest?.let { appendLine("Nicht zuzuordnender Rest: ${ControlChars.visible(it)}") }
        append("Klartext: " + r.fields.joinToString("") { "(${it.ai})${it.value}" })
    }

    private fun format(f: Field): String {
        val v = f.value
        val def = f.def
        val lenNote = if (def.fixed != null && v.length != def.fixed)
            "  ⚠ Länge ${v.length} statt ${def.fixed}" else ""
        val numNote = if ((def.kind != Kind.TEXT) && !v.all { it.isDigit() })
            "  ⚠ enthält Nicht-Ziffern" else ""
        val text = when (def.kind) {
            Kind.DATE -> formatDate(v)
            Kind.CHECK -> "$v  " + if (checkDigitOk(v)) "(Prüfziffer ✓)" else "(Prüfziffer ✗ falsch)"
            Kind.DECIMAL -> {
                val dec = f.ai.last().digitToIntOrNull() ?: 0
                val n = v.trimStart('0').ifEmpty { "0" }.padStart(dec + 1, '0')
                val shown = if (dec == 0) n else n.dropLast(dec) + "," + n.takeLast(dec)
                "$shown ${def.unit}".trim() + "  (roh: $v)"
            }
            else -> v
        }
        return text + lenNote + numNote
    }

    private fun formatDate(v: String): String {
        if (v.length != 6 || !v.all { it.isDigit() }) return v
        val yy = v.substring(0, 2)
        val mm = v.substring(2, 4)
        val dd = v.substring(4, 6)
        val day = if (dd == "00") "Monatsende" else dd
        return "$day.$mm.20$yy  (roh: $v)"
    }

    /** GS1-Prüfziffer (Modulo 10, Gewichtung 3-1 von rechts). */
    private fun checkDigitOk(v: String): Boolean {
        if (v.length < 2 || !v.all { it.isDigit() }) return false
        val body = v.dropLast(1)
        var sum = 0
        for ((idx, c) in body.reversed().withIndex()) {
            sum += (c - '0') * if (idx % 2 == 0) 3 else 1
        }
        return (10 - sum % 10) % 10 == v.last() - '0'
    }
}
