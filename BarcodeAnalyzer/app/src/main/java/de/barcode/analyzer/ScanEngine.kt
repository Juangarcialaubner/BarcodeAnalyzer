package de.barcode.analyzer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat

/** Ein Scan von der eingebauten Scan-Engine. */
data class EngineScan(
    val source: String,        // "Zebra", "Honeywell", "Datalogic", "Tastatur"
    val type: String,
    val data: String,
    val rawType: String?,
    val inverted: Boolean?,    // null = unbekannt
)

/**
 * Anbindung an die eingebauten Scanner von Zebra, Honeywell und Datalogic per Intent.
 * Andere Geräte: Tastatur-Modus (siehe MainActivity).
 */
class ScanEngine(
    private val ctx: Context,
    private val onScan: (EngineScan) -> Unit,
    private val onStatus: (String) -> Unit,
) {
    companion object {
        const val ACTION_SCAN = "de.barcode.analyzer.SCAN"
        private const val PROFILE = "BarcodeAnalyzer"

        // Zebra DataWedge
        private const val DW_ACTION = "com.symbol.datawedge.api.ACTION"
        private const val DW_DATA = "com.symbol.datawedge.data_string"
        private const val DW_LABEL = "com.symbol.datawedge.label_type"
        private const val DW_PKG = "com.symbol.datawedge"

        // Honeywell
        private const val HW_PKG = "com.intermec.datacollectionservice"
        private const val HW_CLAIM = "com.honeywell.aidc.action.ACTION_CLAIM_SCANNER"
        private const val HW_RELEASE = "com.honeywell.aidc.action.ACTION_RELEASE_SCANNER"
        private const val HW_CONTROL = "com.honeywell.aidc.action.ACTION_CONTROL_SCANNER"

        // Datalogic Intent Wedge (Standardwerte)
        private const val DL_ACTION = "com.datalogic.decodewedge.decode_action"
        private const val DL_CATEGORY = "com.datalogic.decodewedge.decode_category"
        private const val DL_DATA = "com.datalogic.decode.intentwedge.barcode_string"
        private const val DL_TYPE = "com.datalogic.decode.intentwedge.barcode_type"
    }

    private val handler = Handler(Looper.getMainLooper())
    private var registered = false

    val isZebra: Boolean get() = isInstalled(DW_PKG)
    val isHoneywell: Boolean get() = isInstalled(HW_PKG)

    // ---- Invertierungs-Prüfung (nur Zebra, 1D) ----
    private enum class Check { NONE, NORMAL, INVERSE }
    private var check = Check.NONE
    private val timeout = Runnable { onCheckTimeout() }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when {
                i.hasExtra(DW_DATA) -> {
                    val label = i.getStringExtra(DW_LABEL)
                    val inv = when (check) {
                        Check.NORMAL -> false
                        Check.INVERSE -> true
                        Check.NONE -> null
                    }
                    if (check != Check.NONE) finishCheck()
                    onScan(EngineScan("Zebra", Symbology.fromZebra(label),
                        i.getStringExtra(DW_DATA) ?: "", label, inv))
                }
                i.hasExtra(DL_DATA) -> {
                    val t = i.getStringExtra(DL_TYPE)
                    onScan(EngineScan("Datalogic", t ?: "unbekannt",
                        i.getStringExtra(DL_DATA) ?: "", t, null))
                }
                i.hasExtra("data") -> { // Honeywell
                    val aim = i.getStringExtra("aimId")
                    val code = i.getStringExtra("codeId")
                    val type = Symbology.fromAim(aim) ?: Symbology.fromHoneywellCodeId(code)
                        ?: "unbekannt"
                    onScan(EngineScan("Honeywell", type, i.getStringExtra("data") ?: "",
                        listOfNotNull(aim?.let { "AIM $it" }, code?.let { "codeId $it" })
                            .joinToString(", "), null))
                }
            }
        }
    }

    fun start() {
        if (!registered) {
            val f = IntentFilter().apply {
                addAction(ACTION_SCAN)
                addAction(DL_ACTION)
                addCategory(Intent.CATEGORY_DEFAULT)
                addCategory(DL_CATEGORY)
            }
            ContextCompat.registerReceiver(ctx, receiver, f, ContextCompat.RECEIVER_EXPORTED)
            registered = true
        }
        val found = mutableListOf<String>()
        if (isZebra) { setupZebraProfile(); found += "Zebra DataWedge" }
        if (isHoneywell) { claimHoneywell(); found += "Honeywell" }
        onStatus(
            if (found.isEmpty())
                "Kein Zebra/Honeywell-Dienst gefunden.\n" +
                    "• Datalogic: In den Einstellungen »Intent Wedge« aktivieren.\n" +
                    "• Andere Geräte: Scanner auf Tastatur-Ausgabe stellen (am besten mit AIM-Präfix) " +
                    "und einfach scannen."
            else "Verbunden mit: ${found.joinToString()}. Hardware-Taste drücken oder »Scannen«."
        )
    }

    fun stop() {
        handler.removeCallbacks(timeout)
        if (check != Check.NONE) finishCheck()
        if (isHoneywell) {
            ctx.sendBroadcast(Intent(HW_RELEASE).setPackage(HW_PKG))
        }
        if (registered) {
            try { ctx.unregisterReceiver(receiver) } catch (_: Exception) {}
            registered = false
        }
    }

    /** Software-Auslöser (Knopf in der App). */
    fun trigger() {
        if (isZebra) dwSoftTrigger(true)
        if (isHoneywell) {
            ctx.sendBroadcast(Intent(HW_CONTROL).setPackage(HW_PKG)
                .putExtra("com.honeywell.aidc.extra.EXTRA_SCAN", true))
        }
    }

    // ------------------------------------------------------------------ Zebra

    private fun setupZebraProfile() {
        val barcodeParams = Bundle().apply {
            putString("scanner_selection", "auto")
            putString("scanner_input_enabled", "true")
            for (d in listOf(
                "decoder_ean13", "decoder_ean8", "decoder_upca", "decoder_upce0",
                "decoder_code128", "decoder_gs1_128", "decoder_code39", "decoder_code93",
                "decoder_codabar", "decoder_i2of5", "decoder_gs1_databar",
                "decoder_gs1_databar_exp", "decoder_gs1_databar_lim",
                "decoder_qrcode", "decoder_microqr", "decoder_datamatrix",
                "decoder_gs1_datamatrix", "decoder_gs1_qrcode", "decoder_aztec",
                "decoder_pdf417", "decoder_micropdf", "decoder_maxicode",
            )) putString(d, "true")
            putString("inverse1dmode", "2") // Auto: normal + invertiert lesen
        }
        val barcode = Bundle().apply {
            putString("PLUGIN_NAME", "BARCODE")
            putString("RESET_CONFIG", "true")
            putBundle("PARAM_LIST", barcodeParams)
        }
        val intentOut = Bundle().apply {
            putString("PLUGIN_NAME", "INTENT")
            putString("RESET_CONFIG", "true")
            putBundle("PARAM_LIST", Bundle().apply {
                putString("intent_output_enabled", "true")
                putString("intent_action", ACTION_SCAN)
                putString("intent_delivery", "2") // Broadcast
            })
        }
        val keystroke = Bundle().apply {
            putString("PLUGIN_NAME", "KEYSTROKE")
            putString("RESET_CONFIG", "true")
            putBundle("PARAM_LIST", Bundle().apply {
                putString("keystroke_output_enabled", "false")
            })
        }
        val app = Bundle().apply {
            putString("PACKAGE_NAME", ctx.packageName)
            putStringArray("ACTIVITY_LIST", arrayOf("*"))
        }
        val config = Bundle().apply {
            putString("PROFILE_NAME", PROFILE)
            putString("PROFILE_ENABLED", "true")
            putString("CONFIG_MODE", "CREATE_IF_NOT_EXIST")
            putParcelableArray("APP_LIST", arrayOf(app))
            putParcelableArrayList("PLUGIN_CONFIG", arrayListOf(barcode, intentOut, keystroke))
        }
        dwSend("com.symbol.datawedge.api.SET_CONFIG", config)
    }

    private fun dwSetInverse(mode: String) {
        val cfg = Bundle().apply {
            putString("PROFILE_NAME", PROFILE)
            putString("PROFILE_ENABLED", "true")
            putString("CONFIG_MODE", "UPDATE")
            putBundle("PLUGIN_CONFIG", Bundle().apply {
                putString("PLUGIN_NAME", "BARCODE")
                putString("RESET_CONFIG", "false")
                putBundle("PARAM_LIST", Bundle().apply { putString("inverse1dmode", mode) })
            })
        }
        dwSend("com.symbol.datawedge.api.SET_CONFIG", cfg)
    }

    private fun dwSoftTrigger(on: Boolean) {
        ctx.sendBroadcast(Intent(DW_ACTION).setPackage(DW_PKG)
            .putExtra("com.symbol.datawedge.api.SOFT_SCAN_TRIGGER",
                if (on) "START_SCANNING" else "STOP_SCANNING"))
    }

    private fun dwSend(extra: String, value: Bundle) {
        ctx.sendBroadcast(Intent(DW_ACTION).setPackage(DW_PKG).putExtra(extra, value))
    }

    /**
     * Prüft, ob ein 1D-Code invertiert ist (nur Zebra):
     * 1. Scanner auf »nur normal« stellen und scannen → gelesen = normal.
     * 2. Sonst auf »nur invertiert« stellen und erneut scannen → gelesen = invertiert.
     */
    fun startInverseCheck() {
        if (!isZebra) { onStatus("Invertierungs-Prüfung geht nur mit Zebra."); return }
        check = Check.NORMAL
        onStatus("Prüfung 1/2: lese nur NORMALE Codes … Gerät ruhig auf den Code halten.")
        dwSetInverse("0")
        handler.postDelayed({ dwSoftTrigger(true) }, 400)
        handler.postDelayed(timeout, 3400)
    }

    private fun onCheckTimeout() {
        dwSoftTrigger(false)
        if (check == Check.NORMAL) {
            check = Check.INVERSE
            onStatus("Prüfung 2/2: lese nur INVERTIERTE Codes …")
            dwSetInverse("1")
            handler.postDelayed({ dwSoftTrigger(true) }, 400)
            handler.postDelayed(timeout, 3400)
        } else {
            finishCheck()
            onStatus("Kein Code gelesen – weder normal noch invertiert.")
        }
    }

    private fun finishCheck() {
        handler.removeCallbacks(timeout)
        handler.removeCallbacksAndMessages(null)
        dwSoftTrigger(false)
        check = Check.NONE
        handler.postDelayed({ dwSetInverse("2") }, 300)
    }

    // -------------------------------------------------------------- Honeywell

    private fun claimHoneywell() {
        val props = Bundle().apply {
            putBoolean("DPR_DATA_INTENT", true)
            putString("DPR_DATA_INTENT_ACTION", ACTION_SCAN)
            putBoolean("TRIG_AUTO_MODE_TIMEOUT", true)
        }
        ctx.sendBroadcast(Intent(HW_CLAIM).setPackage(HW_PKG)
            .putExtra("com.honeywell.aidc.extra.EXTRA_SCANNER", "dcs.scanner.imager")
            .putExtra("com.honeywell.aidc.extra.EXTRA_PROFILE", "DEFAULT")
            .putExtra("com.honeywell.aidc.extra.EXTRA_PROPERTIES", props))
    }

    private fun isInstalled(pkg: String): Boolean = try {
        ctx.packageManager.getPackageInfo(pkg, 0); true
    } catch (_: Exception) { false }
}
