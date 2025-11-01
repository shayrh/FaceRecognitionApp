package com.shay.facerecognition.ml

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel

class FaceEmbedder(private val context: Context) {

    private var interpreter: Interpreter? = null

    init {
        try {
            val model = loadModelFile("mobile_facenet.tflite")
            interpreter = Interpreter(model)
        } catch (t: Throwable) {
            Log.w(TAG, "MobileFaceNet model missing or invalid; embeddings disabled: ${t.message}")
        }
    }

    fun isReady(): Boolean = interpreter != null

    fun embed(bitmap: Bitmap): FloatArray {
        val input = preprocess(bitmap, INPUT_SIZE, INPUT_SIZE)
        val output = Array(1) { FloatArray(EMBEDDING_SIZE) }
        val intp = interpreter
        if (intp != null) {
            intp.run(input, output)
            return l2Normalize(output[0])
        }
        // Fallback: zeros (stub)
        return FloatArray(EMBEDDING_SIZE) { 0f }
    }

    private fun preprocess(src: Bitmap, width: Int, height: Int): ByteBuffer {
        val bmp = Bitmap.createScaledBitmap(src, width, height, true)
        val buffer = ByteBuffer.allocateDirect(4 * width * height * 3)
        buffer.order(ByteOrder.nativeOrder())
        val pixels = IntArray(width * height)
        bmp.getPixels(pixels, 0, width, 0, 0, width, height)
        var idx = 0
        // ArcFace/MobileFaceNet convention: normalize to [-1, 1] via (x-127.5)/128.0
        for (y in 0 until height) {
            for (x in 0 until width) {
                val p = pixels[idx++]
                val r = ((p shr 16) and 0xFF)
                val g = ((p shr 8) and 0xFF)
                val b = (p and 0xFF)
                buffer.putFloat((r - 127.5f) / 128f)
                buffer.putFloat((g - 127.5f) / 128f)
                buffer.putFloat((b - 127.5f) / 128f)
            }
        }
        buffer.rewind()
        return buffer
    }

    private fun l2Normalize(vec: FloatArray): FloatArray {
        var sum = 0f
        for (v in vec) sum += v * v
        val norm = kotlin.math.sqrt(sum)
        if (norm > 0f) {
            for (i in vec.indices) vec[i] /= norm
        }
        return vec
    }

    private fun loadModelFile(assetName: String): MappedByteBuffer {
        val afd = context.assets.openFd(assetName)
        FileInputStream(afd.fileDescriptor).use { fis ->
            val channel: FileChannel = fis.channel
            return channel.map(FileChannel.MapMode.READ_ONLY, afd.startOffset, afd.declaredLength)
        }
    }

    companion object {
        private const val TAG = "FaceEmbedder"
        private const val INPUT_SIZE = 112
        private const val EMBEDDING_SIZE = 128
    }
}
