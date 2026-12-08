package de.barcode.analyzer

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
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
    private lateinit var executor: ExecutorService

    @Volatile private var paused = false
    private var lastText: String? = null

    private val cameraPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) startCamera()
            else resultView.text = "Keine Kamera-Berechtigung. Du kannst aber Bilder analysieren."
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
        executor = Executors.newSingleThreadExecutor()

        btnPause.setOnClickListener {
            paused = !paused
            btnPause.text = if (paused) "Weiter" else "Pause"
        }
        findViewById<Button>(R.id.btnImage).setOnClickListener {
            paused = true
            btnPause.text = "Weiter"
            pickImage.launch("image/*")
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) startCamera() else cameraPermission.launch(Manifest.permission.CAMERA)
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val provider = future.get()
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
            val plane = image.planes[0]              // Y-Ebene = Helligkeit
            val w = image.width
            val h = image.height
            val rowStride = plane.rowStride
            val buf = plane.buffer
            val y = ByteArray(w * h)
            for (row in 0 until h) {
                buf.position(row * rowStride)
                buf.get(y, row * w, w)
            }
            // Kamerabild ins Hochformat drehen, damit es zur Vorschau passt
            val rot = image.imageInfo.rotationDegrees
            val (data, dw, dh) = rotate(y, w, h, rot)
            val source = PlanarYUVLuminanceSource(data, dw, dh, 0, 0, dw, dh, false)
            val a = BarcodeDecoder.analyze(source) ?: return
            val text = BarcodeDecoder.toText(a)
            if (text != lastText) {
                lastText = text
                runOnUiThread {
                    resultView.text = text
                    previewView.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM)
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
                BarcodeDecoder.analyze(src)?.let { "📷 Aus Bild:\n" + BarcodeDecoder.toText(it) }
                    ?: "Im Bild wurde kein Barcode gefunden."
            }
            runOnUiThread {
                resultView.text = msg
                Toast.makeText(this, "Tippe auf »Weiter« für die Kamera", Toast.LENGTH_SHORT).show()
            }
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
