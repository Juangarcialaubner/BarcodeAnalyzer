package de.barcode.analyzer

/** Übersetzt die Typ-Kennungen der verschiedenen Scan-Engines in lesbare Namen. */
object Symbology {

    /** Zebra DataWedge: z. B. "LABEL-TYPE-EAN13" */
    fun fromZebra(labelType: String?): String {
        if (labelType.isNullOrBlank()) return "unbekannt"
        val t = labelType.removePrefix("LABEL-TYPE-").uppercase()
        return when {
            t == "EAN13" -> "EAN-13 (1D, Handel)"
            t == "EAN8" -> "EAN-8 (1D, Handel)"
            t == "UPCA" -> "UPC-A (1D, Handel)"
            t.startsWith("UPCE") -> "UPC-E (1D, Handel)"
            t == "CODE128" -> "Code 128 (1D)"
            t == "GS1-128" || t == "EAN128" -> "GS1-128 (1D)"
            t == "CODE39" -> "Code 39 (1D)"
            t == "CODE93" -> "Code 93 (1D)"
            t == "CODABAR" -> "Codabar (1D)"
            t == "I2OF5" -> "Interleaved 2 of 5 / ITF (1D)"
            t == "D2OF5" -> "Discrete 2 of 5 (1D)"
            t.startsWith("GS1-DATABAR") || t.startsWith("RSS") -> "GS1 DataBar (1D) – $t"
            t == "QRCODE" -> "QR-Code (2D)"
            t == "MICROQR" -> "Micro QR (2D)"
            t == "DATAMATRIX" -> "Data Matrix (2D)"
            t == "GS1-DATAMATRIX" -> "GS1 Data Matrix (2D)"
            t == "GS1-QRCODE" -> "GS1 QR-Code (2D)"
            t == "AZTEC" -> "Aztec (2D)"
            t == "PDF417" -> "PDF417 (gestapelt 2D)"
            t == "MICROPDF" -> "MicroPDF417 (gestapelt 2D)"
            t == "MAXICODE" -> "MaxiCode (2D)"
            t == "DOTCODE" -> "DotCode (2D)"
            t == "HANXIN" -> "Han Xin (2D)"
            else -> t
        }
    }

    /**
     * AIM-Symbologie-Kennung (ISO/IEC 15424), z. B. "]E0", "]C1", "]Q1".
     * Wird von fast allen Scannern unterstützt (muss evtl. in den Scanner-Einstellungen
     * als Präfix aktiviert werden).
     */
    fun fromAim(aim: String?): String? {
        if (aim == null || aim.length < 3 || aim[0] != ']') return null
        val c = aim[1]
        val m = aim[2]
        return when (c) {
            'A' -> "Code 39 (1D)"
            'C' -> if (m == '1') "GS1-128 (1D)" else "Code 128 (1D)"
            'E' -> when (m) { '4' -> "EAN-8 (1D, Handel)"; else -> "EAN-13 / UPC (1D, Handel)" }
            'F' -> "Codabar (1D)"
            'G' -> "Code 93 (1D)"
            'I' -> "Interleaved 2 of 5 / ITF (1D)"
            'S' -> "Industrial 2 of 5 (1D)"
            'e' -> "GS1 DataBar (1D)"
            'L' -> "PDF417 (gestapelt 2D)"
            'Q' -> if (m == '3' || m == '5') "GS1 QR-Code (2D)" else "QR-Code (2D)"
            'd' -> if (m == '2') "GS1 Data Matrix (2D)" else "Data Matrix (2D)"
            'z' -> "Aztec (2D)"
            'U' -> "MaxiCode (2D)"
            'J' -> "DotCode (2D)"
            'h' -> "Han Xin (2D)"
            else -> "AIM-Kennung $aim"
        }
    }

    /** Honeywell "codeId" (Honeywell-eigene Kennbuchstaben). */
    fun fromHoneywellCodeId(id: String?): String? = when (id) {
        "d" -> "EAN-13 (1D, Handel)"
        "D" -> "EAN-8 (1D, Handel)"
        "c" -> "UPC-A (1D, Handel)"
        "E" -> "UPC-E (1D, Handel)"
        "j" -> "Code 128 / GS1-128 (1D)"
        "I" -> "GS1-128 (1D)"
        "b" -> "Code 39 (1D)"
        "i" -> "Code 93 (1D)"
        "a" -> "Codabar (1D)"
        "e" -> "Interleaved 2 of 5 / ITF (1D)"
        "y" -> "GS1 DataBar (1D)"
        "r" -> "PDF417 (gestapelt 2D)"
        "s" -> "QR-Code (2D)"
        "w" -> "Data Matrix (2D)"
        "z" -> "Aztec (2D)"
        "x" -> "MaxiCode (2D)"
        else -> null
    }
}
