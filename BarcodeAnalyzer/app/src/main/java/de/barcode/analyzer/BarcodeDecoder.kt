package de.barcode.analyzer

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.Result
import com.google.zxing.ResultMetadataType
import com.google.zxing.common.HybridBinarizer

/** Ergebnis einer Analyse. */
data class Analysis(
    val result: Result,
    val inverted: Boolean,
    val rotated: Boolean,
)

/**
 * Dekodiert Barcodes und stellt fest, ob sie invertiert sind
 * (helle Striche/Module auf dunklem Hintergrund).
 *
 * Vorgehen: zuerst normal lesen. Klappt das nicht, wird das Bild invertiert
 * und erneut gelesen. Gelingt nur der invertierte Versuch, ist der Code invertiert.
 */
object BarcodeDecoder {

    private val hints = mapOf(
        DecodeHintType.POSSIBLE_FORMATS to BarcodeFormat.values().toList(),
        DecodeHintType.TRY_HARDER to true,
    )

    private val reader = MultiFormatReader().apply { setHints(hints) }

    @Synchronized
    fun analyze(source: LuminanceSource): Analysis? {
        // 1) normal, 2) invertiert, jeweils auch 90° gedreht (für 1D-Codes quer im Bild)
        tryDecode(source)?.let { return Analysis(it, inverted = false, rotated = false) }
        val inv = source.invert()
        tryDecode(inv)?.let { return Analysis(it, inverted = true, rotated = false) }
        val rot = rotate90(source)
        tryDecode(rot)?.let { return Analysis(it, inverted = false, rotated = true) }
        tryDecode(rot.invert())?.let { return Analysis(it, inverted = true, rotated = true) }
        return null
    }

    /** Dreht ein Graustufenbild um 90° (die ZXing-Quellen können das selbst nicht). */
    private fun rotate90(src: LuminanceSource): LuminanceSource {
        val w = src.width
        val h = src.height
        val m = src.matrix
        val out = ByteArray(w * h)
        for (y in 0 until h) for (x in 0 until w) out[x * h + (h - 1 - y)] = m[y * w + x]
        return PlanarYUVLuminanceSource(out, h, w, 0, 0, h, w, false)
    }

    private fun tryDecode(src: LuminanceSource): Result? = try {
        reader.decodeWithState(BinaryBitmap(HybridBinarizer(src)))
    } catch (e: NotFoundException) {
        null
    } catch (e: Exception) {
        null
    } finally {
        reader.reset()
    }

    /** Lesbarer Name + Kategorie des Barcode-Typs. */
    fun describeFormat(f: BarcodeFormat): String = when (f) {
        BarcodeFormat.QR_CODE -> "QR-Code (2D)"
        BarcodeFormat.DATA_MATRIX -> "Data Matrix (2D)"
        BarcodeFormat.AZTEC -> "Aztec (2D)"
        BarcodeFormat.PDF_417 -> "PDF417 (gestapelt 2D)"
        BarcodeFormat.MAXICODE -> "MaxiCode (2D)"
        BarcodeFormat.EAN_13 -> "EAN-13 (1D, Handel)"
        BarcodeFormat.EAN_8 -> "EAN-8 (1D, Handel)"
        BarcodeFormat.UPC_A -> "UPC-A (1D, Handel)"
        BarcodeFormat.UPC_E -> "UPC-E (1D, Handel)"
        BarcodeFormat.UPC_EAN_EXTENSION -> "UPC/EAN-Zusatzcode"
        BarcodeFormat.CODE_128 -> "Code 128 (1D)"
        BarcodeFormat.CODE_39 -> "Code 39 (1D)"
        BarcodeFormat.CODE_93 -> "Code 93 (1D)"
        BarcodeFormat.CODABAR -> "Codabar (1D)"
        BarcodeFormat.ITF -> "ITF / Interleaved 2 of 5 (1D)"
        BarcodeFormat.RSS_14 -> "GS1 DataBar (1D)"
        BarcodeFormat.RSS_EXPANDED -> "GS1 DataBar Expanded (1D)"
    }

    fun toText(a: Analysis): String {
        val r = a.result
        val sb = StringBuilder()
        val sym = r.resultMetadata?.get(ResultMetadataType.SYMBOLOGY_IDENTIFIER) as? String
        val gs1 = Gs1.isGs1Aim(sym) ||
            r.barcodeFormat == BarcodeFormat.RSS_14 || r.barcodeFormat == BarcodeFormat.RSS_EXPANDED
        val type = when {
            r.barcodeFormat == BarcodeFormat.CODE_128 && gs1 -> "GS1-128 (Code 128 mit FNC1, 1D)"
            r.barcodeFormat == BarcodeFormat.DATA_MATRIX && gs1 -> "GS1 Data Matrix (2D)"
            r.barcodeFormat == BarcodeFormat.QR_CODE && gs1 -> "GS1 QR-Code (2D)"
            else -> describeFormat(r.barcodeFormat)
        }
        sb.appendLine("Typ: $type")
        sb.appendLine("Invertiert: ${if (a.inverted) "JA (hell auf dunkel)" else "nein (dunkel auf hell)"}")
        sb.appendLine("Ausrichtung: ${if (a.rotated) "quer/gedreht" else "normal"}")
        val md = r.resultMetadata
        md?.get(ResultMetadataType.SYMBOLOGY_IDENTIFIER)?.let { sb.appendLine("Symbologie-ID: $it") }
        md?.get(ResultMetadataType.ERROR_CORRECTION_LEVEL)?.let { sb.appendLine("Fehlerkorrektur: $it") }
        md?.get(ResultMetadataType.POSSIBLE_COUNTRY)?.let { sb.appendLine("Land (GS1-Präfix): $it") }
        md?.get(ResultMetadataType.UPC_EAN_EXTENSION)?.let { sb.appendLine("Zusatzcode: $it") }
        sb.append(ControlChars.block(r.text))
        if (gs1) sb.append(Gs1.block(r.text))
        else if (Gs1.looksLike(r.text)) sb.append(Gs1.block(r.text, guessed = true))
        return sb.toString()
    }
}
