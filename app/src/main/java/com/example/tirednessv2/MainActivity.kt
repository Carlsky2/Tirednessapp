package com.example.tirednessv2

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.os.Bundle
import android.util.Size
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import com.example.tirednessv2.TfliteClassifier
import java.util.concurrent.Executors
import android.util.Log



class MainActivity : ComponentActivity() {

    private val DEMO_MODE = false

    private lateinit var previewView: PreviewView
    private lateinit var resultText: TextView
    private lateinit var classifier: TfliteClassifier
    private val cameraExecutor = Executors.newSingleThreadExecutor()

    private val askCamera =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted && !DEMO_MODE) {
                startCamera()
            } else {
                // NO cierres la app
                resultText.text = if (DEMO_MODE) "Demo: UI sin cámara"
                else "Permiso de cámara denegado"
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        previewView = findViewById(R.id.previewView)
        resultText  = findViewById(R.id.resultText)

        if (!DEMO_MODE) {
            // solo inicializa el modelo cuando no estás en demo
            classifier = TfliteClassifier(
                this,
                modelPath = "modelo_float32.tflite",
                normalizeInput = false
            )
        } else {
            // pinta algo en la UI para que se vea vivo
            startDemoTicker()
        }

        // Pide permiso si no es demo
        if (!DEMO_MODE) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED
            ) startCamera() else askCamera.launch(Manifest.permission.CAMERA)
        }
    }

    private fun startCamera() {
        Log.d("Tiredness", "Iniciando cámara...")
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            Log.d("Tiredness", "Obteniendo proveedor de cámara...")
            val provider = providerFuture.get()
            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }

            val analysis = ImageAnalysis.Builder()
                .setTargetResolution(Size(224, 224))
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()

            analysis.setAnalyzer(cameraExecutor) { imageProxy ->
                try {
                    val bitmap = imageProxyToBitmap(imageProxy)
                    Log.d("Tiredness", "Frame convertido a Bitmap")
                    val resized = Bitmap.createScaledBitmap(bitmap, 224, 224, true)
                    val rgb = IntArray(224 * 224)
                    resized.getPixels(rgb, 0, 224, 0, 0, 224, 224)

                    val input = classifier.preprocessToBuffer(rgb)
                    val out = classifier.infer(input)
                    Log.d("Tiredness", "Inferencia ejecutada")

                    val (idx, conf) = argmax(out)
                    val label = classifier.labels.getOrElse(idx) { "unknown" }
                    val text = if (conf >= 0.70f)
                        "$label (${String.format("%.1f", conf * 100)}%)"
                    else "Ninguna expresión detectada"

                    runOnUiThread { resultText.text = text }
                } catch (t: Throwable) {
                    Log.e("Tiredness", "Error en análisis", t)
                } finally {
                    imageProxy.close()
                }
            }

            val cameraSelector = CameraSelector.DEFAULT_FRONT_CAMERA
            try {
                provider.unbindAll()
                provider.bindToLifecycle(this, cameraSelector, preview, analysis)
                Log.d("Tiredness", "Cámara enlazada ✅")
            } catch (e: Exception) {
                // si algo falla, mantené la UI abierta
                Log.e("Tiredness", "Error en startCamera", e)
                runOnUiThread { resultText.text = "No se pudo iniciar la cámara" }
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun startDemoTicker() {
        val labels = listOf("neutral", "yawn", "microsleep")
        val handler = android.os.Handler(mainLooper)
        val runnable = object : Runnable {
            var i = 0
            override fun run() {
                val label = labels[i % labels.size]
                val conf = listOf(0.25f, 0.62f, 0.81f)[i % 3]
                resultText.text = "$label (${String.format("%.1f", conf * 100)}%)"
                i++
                handler.postDelayed(this, 1200)
            }
        }
        handler.post(runnable)
    }

    private fun argmax(a: FloatArray): Pair<Int, Float> {
        var iMax = 0
        var vMax = Float.NEGATIVE_INFINITY
        for (i in a.indices) if (a[i] > vMax) { vMax = a[i]; iMax = i }
        return iMax to vMax
    }

    private fun imageProxyToBitmap(imageProxy: ImageProxy): Bitmap {
        require(imageProxy.format == ImageFormat.YUV_420_888)
        val converter = YuvToRgbConverter()
        val bmp = Bitmap.createBitmap(imageProxy.width, imageProxy.height, Bitmap.Config.ARGB_8888)
        converter.yuvToRgb(imageProxy, bmp)
        val rot = imageProxy.imageInfo.rotationDegrees.toFloat()
        return if (rot != 0f) {
            val matrix = Matrix().apply { postRotate(rot) }
            Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true)
        } else bmp
    }


    override fun onDestroy() {
        super.onDestroy()
        if (!DEMO_MODE) {
            classifier.close()
            cameraExecutor.shutdown()
        }
    }
}
