package com.shay.facerecognition.vision

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View

class OverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val boxPaint = Paint().apply {
        style = Paint.Style.STROKE
        color = Color.GREEN
        strokeWidth = 5f
        isAntiAlias = true
    }

    private val textPaint = Paint().apply {
        style = Paint.Style.FILL
        color = Color.WHITE
        textSize = 36f
        isAntiAlias = true
    }

    private val labelBgPaint = Paint().apply {
        style = Paint.Style.FILL
        color = Color.argb(160, 0, 0, 0)
        isAntiAlias = true
    }

    private var imageWidth: Int = 0
    private var imageHeight: Int = 0
    private var rotationDegrees: Int = 0
    private var isFrontCamera: Boolean = false

    private val rects = mutableListOf<RectF>()
    private val labels = mutableListOf<String>()
    private val personIds = mutableListOf<Int?>()

    private var labelTapListener: ((personId: Int, name: String) -> Unit)? = null

    fun setFrameInfo(width: Int, height: Int, rotation: Int, frontCamera: Boolean = false) {
        imageWidth = width
        imageHeight = height
        rotationDegrees = rotation
        isFrontCamera = frontCamera
    }

    fun updateBoxes(newRects: List<RectF>, newLabels: List<String>) {
        rects.clear()
        rects.addAll(newRects)
        labels.clear()
        labels.addAll(newLabels)
        personIds.clear()
        repeat(newRects.size) { personIds.add(null) }
        postInvalidateOnAnimation()
    }

    fun updateBoxes(newRects: List<RectF>, newLabels: List<String>, newPersonIds: List<Int?>) {
        rects.clear()
        rects.addAll(newRects)
        labels.clear()
        labels.addAll(newLabels)
        personIds.clear()
        personIds.addAll(newPersonIds)
        postInvalidateOnAnimation()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (imageWidth == 0 || imageHeight == 0) return

        val (scaleX, scaleY) = computeScale()
        val (offsetX, offsetY) = computeOffset(scaleX, scaleY)

        rects.forEachIndexed { index, r ->
            val mapped = mapRect(r, scaleX, scaleY, offsetX, offsetY)
            canvas.drawRect(mapped, boxPaint)
            val label = labels.getOrNull(index) ?: ""
            if (label.isNotEmpty()) {
                val fm = textPaint.fontMetrics
                val textHeight = fm.bottom - fm.top
                val textWidth = textPaint.measureText(label)
                val padding = 8f
                val left = (mapped.left + 2f).coerceAtLeast(0f)
                val bottom = (mapped.top - 4f).coerceAtLeast(textHeight + padding * 2)
                val top = bottom - (textHeight + padding * 2)
                val right = (left + textWidth + padding * 2).coerceAtMost(width.toFloat())
                val bgRect = RectF(left, top, right, bottom)
                canvas.drawRoundRect(bgRect, 8f, 8f, labelBgPaint)
                canvas.drawText(label, left + padding, bottom - padding - fm.bottom, textPaint)
            }
        }
    }

    override fun onTouchEvent(event: android.view.MotionEvent): Boolean {
        if (event.action != android.view.MotionEvent.ACTION_UP) return true
        if (imageWidth == 0 || imageHeight == 0) return true
        val (scaleX, scaleY) = computeScale()
        val (offsetX, offsetY) = computeOffset(scaleX, scaleY)
        for (i in rects.indices.reversed()) {
            val mapped = mapRect(rects[i], scaleX, scaleY, offsetX, offsetY)
            if (mapped.contains(event.x, event.y)) {
                val pid = personIds.getOrNull(i)
                val name = labels.getOrNull(i) ?: ""
                if (pid != null && pid >= 0 && name.isNotBlank()) {
                    labelTapListener?.invoke(pid, name.substringBefore(" ("))
                }
                break
            }
        }
        return true
    }

    fun setOnLabelTapListener(listener: ((personId: Int, name: String) -> Unit)?) {
        labelTapListener = listener
    }

    private fun computeScale(): Pair<Float, Float> {
        val rotated = rotationDegrees == 90 || rotationDegrees == 270
        val iw = if (rotated) imageHeight else imageWidth
        val ih = if (rotated) imageWidth else imageHeight
        val sx = width.toFloat() / iw.toFloat()
        val sy = height.toFloat() / ih.toFloat()
        // PreviewView default is center-crop, so use max scale to fill and crop
        val scale = maxOf(sx, sy)
        return Pair(scale, scale)
    }

    private fun computeOffset(scaleX: Float, scaleY: Float): Pair<Float, Float> {
        val rotated = rotationDegrees == 90 || rotationDegrees == 270
        val iw = if (rotated) imageHeight else imageWidth
        val ih = if (rotated) imageWidth else imageHeight
        val dx = (width - iw * scaleX) / 2f
        val dy = (height - ih * scaleY) / 2f
        return Pair(dx, dy)
    }

    private fun mapRect(src: RectF, sx: Float, sy: Float, dx: Float, dy: Float): RectF {
        val rotated = rotationDegrees == 90 || rotationDegrees == 270
        val l: Float
        val t: Float
        val r: Float
        val b: Float

        if (!rotated) {
            var left = src.left * sx + dx
            val top = src.top * sy + dy
            var right = src.right * sx + dx
            val bottom = src.bottom * sy + dy
            if (isFrontCamera) {
                val vw = width.toFloat()
                val nl = vw - right
                val nr = vw - left
                left = nl
                right = nr
            }
            l = left
            t = top
            r = right
            b = bottom
        } else {
            // When rotated 90/270, swap axes: x' = y, y' = x (approximate)
            var left = src.top * sx + dx
            val top = src.left * sy + dy
            var right = src.bottom * sx + dx
            val bottom = src.right * sy + dy
            if (isFrontCamera) {
                val vw = width.toFloat()
                val nl = vw - right
                val nr = vw - left
                left = nl
                right = nr
            }
            l = left
            t = top
            r = right
            b = bottom
        }
        return RectF(l, t, r, b)
    }
}
