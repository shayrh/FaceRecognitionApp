package com.shay.facerecognition.util

import android.graphics.*
import java.io.ByteArrayOutputStream
import androidx.camera.core.ImageProxy
import kotlin.math.max
import kotlin.math.min

object ImageUtils {

    fun imageProxyToBitmap(image: ImageProxy): Bitmap {
        val yuv = yuv420ToNv21(image)
        val yuvImage = YuvImage(yuv, ImageFormat.NV21, image.width, image.height, null)
        val out = ByteArrayOutputStream()
        yuvImage.compressToJpeg(Rect(0, 0, image.width, image.height), 90, out)
        val jpegBytes = out.toByteArray()
        return BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size)
    }

    private fun yuv420ToNv21(image: ImageProxy): ByteArray {
        val yBuffer = image.planes[0].buffer // Y
        val uBuffer = image.planes[1].buffer // U
        val vBuffer = image.planes[2].buffer // V

        val ySize = yBuffer.remaining()
        val uSize = uBuffer.remaining()
        val vSize = vBuffer.remaining()

        val nv21 = ByteArray(ySize + uSize + vSize)

        yBuffer.get(nv21, 0, ySize)
        // VU order for NV21
        val uvStride = image.planes[1].pixelStride
        if (uvStride == 2) {
            // Most devices: copy interleaved VU
            val uBytes = ByteArray(uSize)
            val vBytes = ByteArray(vSize)
            uBuffer.get(uBytes)
            vBuffer.get(vBytes)
            var pos = ySize
            var i = 0
            while (i < vSize && i < uSize) {
                nv21[pos++] = vBytes[i]
                nv21[pos++] = uBytes[i]
                i += 2
            }
        } else {
            // Fallback: copy buffers directly (may distort colors on rare devices)
            vBuffer.get(nv21, ySize, vSize)
            uBuffer.get(nv21, ySize + vSize, uSize)
        }
        return nv21
    }

    fun cropFace(src: Bitmap, bbox: Rect, paddingRatio: Float = 0.2f): Bitmap {
        val padX = (bbox.width() * paddingRatio).toInt()
        val padY = (bbox.height() * paddingRatio).toInt()
        val left = max(0, bbox.left - padX)
        val top = max(0, bbox.top - padY)
        val right = min(src.width, bbox.right + padX)
        val bottom = min(src.height, bbox.bottom + padY)
        val w = max(1, right - left)
        val h = max(1, bottom - top)
        return Bitmap.createBitmap(src, left, top, w, h)
    }

    fun rotateBitmap(src: Bitmap, rotationDegrees: Int): Bitmap {
        if (rotationDegrees % 360 == 0) return src
        val m = Matrix()
        m.postRotate(rotationDegrees.toFloat())
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
    }
}
