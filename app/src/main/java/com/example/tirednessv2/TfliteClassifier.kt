package com.example.tirednessv2


import android.content.Context
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.MappedByteBuffer
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

class TfliteClassifier(
    context: Context,
    private val modelPath: String = "modelo_float32.tflite",
    private val labelsPath: String = "labels.txt",
    private val imageSize: Int = 224,
    private val normalizeInput: Boolean = false // ⬅️ Tenés Rescaling en el modelo → false
) {
    private val interpreter: Interpreter
    val labels: List<String>

    init {
        interpreter = Interpreter(loadModelFile(context, modelPath), Interpreter.Options().apply {
            numThreads = Runtime.getRuntime().availableProcessors().coerceAtMost(4)
        })
        labels = context.assets.open(labelsPath).bufferedReader().readLines()
    }

    private fun loadModelFile(context: Context, modelPath: String): MappedByteBuffer {
        val fd = context.assets.openFd(modelPath)
        FileInputStream(fd.fileDescriptor).use { fis ->
            return fis.channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength)
        }
    }

    fun preprocessToBuffer(rgbData: IntArray): ByteBuffer {
        val input = ByteBuffer.allocateDirect(1 * imageSize * imageSize * 3 * 4)
        input.order(ByteOrder.nativeOrder())
        for (i in 0 until imageSize * imageSize) {
            val c = rgbData[i]
            var r = (c shr 16 and 0xFF).toFloat()
            var g = (c shr 8 and 0xFF).toFloat()
            var b = (c and 0xFF).toFloat()
            if (normalizeInput) { r /= 255f; g /= 255f; b /= 255f } // solo si quitas Rescaling
            input.putFloat(r)
            input.putFloat(g)
            input.putFloat(b)
        }
        input.rewind()
        return input
    }

    fun infer(inputBuffer: ByteBuffer): FloatArray {
        val output = Array(1) { FloatArray(labels.size) }
        interpreter.run(inputBuffer, output)
        return output[0]
    }

    fun close() = interpreter.close()
}
