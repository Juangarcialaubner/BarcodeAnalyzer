package de.barcode.analyzer

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.RadioGroup
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var previewView: PreviewView
    private lateinit var resultView: TextView
    private lateinit var btnPause: Button
    private lateinit var enginePanel: View
    private lateinit var cameraButtons: View
    private lateinit var engineStatus: TextView
    private lateinit var wedgeInput: EditText
    private lateinit var executor: ExecutorService
    private lateinit var engine: ScanEngine

    private var cameraProvider: ProcessCameraProvider? = null
    private var useCamera = true
    private var resumed = false
    private var askedPermission = false

    @Volatile private var paused = false
    private var lastText: String? = null

    private val prefs by lazy { getSharedPreferences("settings", MODE_PRIVATE) }

    private val cameraPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) startCamera()
            else resultView.text = "Keine Kamera-Berechtigung. Nutze die Scan-Engine oder »Bild analysieren«."
        }

    private val pickImage =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
            uri?.let { analyzeImage(it) }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        previewView = findViewById(R.id.preview)
        resultView = findViewById(R.id.result)
        btnPause = findViewById(R.id.btnPause)
        enginePanel = findViewById(R.id.enginePanel)
        cameraButtons = findViewById(R.id.cameraButtons)
        engineStatus = findViewById(R.id.engineStatus)
        wedgeInput = findViewById(R.id.wedgeInput)
        executor = Executors.newSingleThreadExecutor()

        engine = ScanEngine(this,
            onScan = { s -> runOnUiThread { showEngineScan(s) } },
            onStatus = { msg -> runOnUiThread { engineStatus.text = msg } })

        btnPause.setOnClickListener {
            paused = !paused
            btnPause.text = if (paused) "Weiter" else "Pause"
        }
        findViewById<Button>(R.id.btnImage).setOnClickListener {
            paused = true
            btnPause.text = "Weiter"
            pickImage.launch("image/*")
        }
        findViewById<Button>(R.id.btnScan).setOnClickListener { engine.trigger() }
        findViewById<Button>(R.id.btnInverse).setOnClickListener { engine.startInverseCheck() }

        // Tastatur-Modus: Scan endet mit Enter
        wedgeInput.setOnEditorActionListener { v, actionId, event ->
            val enter = actionId == EditorInfo.IME_ACTION_DONE ||
                (event != null && event.keyCode == KeyEvent.KEYCODE_ENTER &&
                    event.action == KeyEvent.ACTION_DOWN)
            if (enter) {
                handleWedge(v.text.toString())
                v.text = ""
                true
            } else false
        }

        val group = findViewById<RadioGroup>(R.id.modeGroup)
        useCamera = prefs.getBoolean("camera", true)
        group.check(if (useCamera) R.id.modeCamera else R.id.modeEngine)
        group.setOnCheckedChangeListener { _, id ->
            useCamera = id == R.id.modeCamera
            prefs.edit().putBoolean("camera", useCamera).apply()
            applyMode()
        }
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        applyMode()
    }

    override fun onPause() {
        super.onPause()
        resumed = false
        engine.stop()
    }

    private fun applyMode() {
        if (!resumed) return
        lastText = null
        if (useCamera) {
            engine.stop()
            enginePanel.visibility = View.GONE
            previewView.visibility = View.VISIBLE
            cameraButtons.visibility = View.VISIBLE
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED
            ) startCamera() else if (!askedPermission) {
                askedPermission = true
                cameraPermission.launch(Manifest.permission.CAMERA)
            }
            resultView.text = "Halte die Kamera auf einen Barcode …"
        } else {
            cameraProvider?.unbindAll()
            previewView.visibility = View.GONE
            cameraButtons.visibility = View.GONE
            enginePanel.visibility = View.VISIBLE
            engine.start()
            wedgeInput.requestFocus()
            resultView.text = "Scan-Engine bereit."
        }
    }

    // ------------------------------------------------------------ Scan-Engine

    private fun showEngineScan(s: EngineScan) {
        val sb = StringBuilder()
        sb.appendLine("Quelle: Scan-Engine (${s.source})")
        sb.appendLine("Typ: ${s.type}")
        sb.appendLine("Invertiert: " + when (s.inverted) {
            true -> "JA (hell auf dunkel)"
            false -> "nein (dunkel auf hell)"
            null -> "unbekannt" + if (engine.isZebra) " – »Invertierung prüfen« nutzen" else
                " – Scan-Engine meldet das nicht, dafür Kamera-Modus nutzen"
        })
        s.rawType?.takeIf { it.isNotBlank() }?.let { sb.appendLine("Roh-Kennung: $it") }
        sb.append(ControlChars.block(s.data))
        val gs1 = s.type.contains("GS1") || Gs1.isGs1Aim(s.rawType?.removePrefix("AIM ")?.take(3))
        if (gs1) sb.append(Gs1.block(s.data))
        else if (Gs1.looksLike(s.data)) sb.append(Gs1.block(s.data, guessed = true))
        if (s.source == "Tastatur") sb.append("\n\nHinweis: Im Tastatur-Modus gehen Steuerzeichen oft verloren.")
        resultView.text = sb.toString()
        resultView.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
    }

    private fun handleWedge(raw: String) {
        val text = raw.trimEnd('\r', '\n')
        if (text.isEmpty()) return
        val aim = if (text.length >= 3 && text[0] == ']') text.substring(0, 3) else null
        val data = if (aim != null) text.substring(3) else text
        val type = Symbology.fromAim(aim)
            ?: "unbekannt (im Scanner »AIM-Code-ID als Präfix« aktivieren)"
        showEngineScan(EngineScan("Tastatur", type, data, aim?.let { "AIM $it" }, null))
    }

    // ----------------------------------------------------------------- Kamera

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val provider = future.get()
            cameraProvider = provider
            if (!useCamera) return@addListener
            val preview = Preview.Builder().build().also {
                it.surfaceProvider = previewView.surfaceProvider
            }
            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            analysis.setAnalyzer(executor) { image -> analyzeFrame(image) }

            provider.unbindAll()
            provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
        }, ContextCompat.getMainExecutor(this))
    }

    private fun analyzeFrame(image: ImageProxy) {
        try {
            if (paused) return
            val plane = image.planes[0]
            val w = image.width
            val h = image.height
            val rowStride = plane.rowStride
            val buf = plane.buffer
            val y = ByteArray(w * h)
            for (row in 0 until h) {
                buf.position(row * rowStride)
                buf.get(y, row * w, w)
            }
            val rot = image.imageInfo.rotationDegrees
            val (data, dw, dh) = rotate(y, w, h, rot)
            val source = PlanarYUVLuminanceSource(data, dw, dh, 0, 0, dw, dh, false)
            val a = BarcodeDecoder.analyze(source) ?: return
            val text = "Quelle: Kamera\n" + BarcodeDecoder.toText(a)
            if (text != lastText) {
                lastText = text
                runOnUiThread {
                    resultView.text = text
                    previewView.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                }
            }
        } finally {
            image.close()
        }
    }

    private fun rotate(src: ByteArray, w: Int, h: Int, deg: Int): Triple<ByteArray, Int, Int> {
        if (deg == 0) return Triple(src, w, h)
        val out = ByteArray(src.size)
        when (deg) {
            90 -> { for (yy in 0 until h) for (xx in 0 until w) out[xx * h + (h - 1 - yy)] = src[yy * w + xx]; return Triple(out, h, w) }
            180 -> { for (i in src.indices) out[src.size - 1 - i] = src[i]; return Triple(out, w, h) }
            270 -> { for (yy in 0 until h) for (xx in 0 until w) out[(w - 1 - xx) * h + yy] = src[yy * w + xx]; return Triple(out, h, w) }
        }
        return Triple(src, w, h)
    }

    private fun analyzeImage(uri: Uri) {
        resultView.text = "Analysiere Bild …"
        executor.execute {
            val bmp = loadScaled(uri, 2000)
            val msg = if (bmp == null) {
                "Bild konnte nicht geladen werden."
            } else {
                val px = IntArray(bmp.width * bmp.height)
                bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
                val src = RGBLuminanceSource(bmp.width, bmp.height, px)
                BarcodeDecoder.analyze(src)?.let { "Quelle: Bild\n" + BarcodeDecoder.toText(it) }
                    ?: "Im Bild wurde kein Barcode gefunden."
            }
            runOnUiThread { resultView.text = msg }
        }
    }

    private fun loadScaled(uri: Uri, maxSide: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxSide) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    }

    override fun onDestroy() {
        super.onDestroy()
        executor.shutdown()
    }
}
