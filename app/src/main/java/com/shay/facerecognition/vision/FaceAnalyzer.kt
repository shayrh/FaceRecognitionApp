package com.shay.facerecognition.vision

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.RectF
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetector
import com.google.mlkit.vision.face.FaceDetectorOptions

class FaceAnalyzer(
    context: Context,
    private val overlayView: OverlayView,
    private val onFaces: ((faces: List<Face>) -> Unit)? = null,
    private val onFrameSampled: ((bitmap: android.graphics.Bitmap, faces: List<Face>, rotationDegrees: Int) -> Unit)? = null,
    private val sampleIntervalMs: Long = 500L
) : ImageAnalysis.Analyzer {

    private val detector: FaceDetector
    @Volatile var isFrontCamera: Boolean = false

    init {
        val options = FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .enableTracking()
            .build()
        detector = FaceDetection.getClient(options)
    }

    private var lastSampleTime: Long = 0L

    @SuppressLint("UnsafeOptInUsageError")
    override fun analyze(imageProxy: ImageProxy) {
        val mediaImage = imageProxy.image
        if (mediaImage == null) {
            imageProxy.close()
            return
        }

        val rotation = imageProxy.imageInfo.rotationDegrees
        val cropW = imageProxy.cropRect.width().takeIf { it > 0 } ?: imageProxy.width
        val cropH = imageProxy.cropRect.height().takeIf { it > 0 } ?: imageProxy.height
        overlayView.setFrameInfo(cropW, cropH, rotation, frontCamera = isFrontCamera)

        val input = InputImage.fromMediaImage(mediaImage, rotation)
        detector.process(input)
            .addOnSuccessListener { faces ->
                onFaces?.invoke(faces)
                overlayView.updateBoxes(
                    faces.map { it.boundingBox.toRectF() },
                    faces.map { "" }
                )

                val now = System.currentTimeMillis()
                if (onFrameSampled != null && now - lastSampleTime >= sampleIntervalMs && faces.isNotEmpty()) {
                    try {
                        val bmp = com.shay.facerecognition.util.ImageUtils.imageProxyToBitmap(imageProxy)
                        onFrameSampled.invoke(bmp, faces, rotation)
                    } catch (_: Throwable) {
                        // ignore conversion errors
                    } finally {
                        lastSampleTime = now
                    }
                }
            }
            .addOnFailureListener {
                // ignore, usually transient
            }
            .addOnCompleteListener {
                imageProxy.close()
            }
    }

    fun close() {
        detector.close()
    }

    private fun android.graphics.Rect.toRectF(): RectF = RectF(this)
}
