package com.example.tirednessv2

import android.graphics.*
import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageProxy
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

/**
 * YUV_420_888 (ImageProxy) -> Bitmap sin RenderScript.
 * Convierte a NV21 y luego a JPEG para obtener un Bitmap.
 */
class YuvToRgbConverter {

    @OptIn(ExperimentalGetImage::class)
    fun yuvToRgb(imageProxy: ImageProxy, output: Bitmap) {
        val image = imageProxy.image ?: return
        val nv21 = yuv420ToNv21(imageProxy)

        val yuvImage = YuvImage(nv21, ImageFormat.NV21, imageProxy.width, imageProxy.height, null)
        val out = ByteArrayOutputStream()
        // calidad 80 por velocidad; sube si quieres menos compresión
        yuvImage.compressToJpeg(Rect(0, 0, imageProxy.width, imageProxy.height), 80, out)
        val jpegBytes = out.toByteArray()

        val bmp = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size)

        // Copiamos al Bitmap destino (mismas dimensiones que output)
        val canvas = Canvas(output)
        val src = Rect(0, 0, bmp.width, bmp.height)
        val dst = Rect(0, 0, output.width, output.height)
        canvas.drawBitmap(bmp, src, dst, null)
    }

    @OptIn(ExperimentalGetImage::class)
    private fun yuv420ToNv21(imageProxy: ImageProxy): ByteArray {
        val image = imageProxy.image ?: return ByteArray(0)
        val yBuffer: ByteBuffer = image.planes[0].buffer // Y
        val uBuffer: ByteBuffer = image.planes[1].buffer // U
        val vBuffer: ByteBuffer = image.planes[2].buffer // V

        val ySize = yBuffer.remaining()
        val uSize = uBuffer.remaining()
        val vSize = vBuffer.remaining()

        val nv21 = ByteArray(ySize + uSize + vSize)

        // Y
        yBuffer.get(nv21, 0, ySize)

        // interleave VU (NV21)
        val pixelStrideV = image.planes[2].pixelStride
        val rowStrideV = image.planes[2].rowStride
        val pixelStrideU = image.planes[1].pixelStride
        val rowStrideU = image.planes[1].rowStride

        var pos = ySize
        val w = imageProxy.width
        val h = imageProxy.height
        val uvHeight = h / 2

        for (row in 0 until uvHeight) {
            var col = 0
            while (col < w) {
                val vIndex = row * rowStrideV + (col / 2) * pixelStrideV
                val uIndex = row * rowStrideU + (col / 2) * pixelStrideU
                nv21[pos++] = vBuffer.get(vIndex)
                nv21[pos++] = uBuffer.get(uIndex)
                col += 2
            }
        }
        return nv21
    }
}
