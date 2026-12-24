package com.luna.android.sticker

import android.graphics.RectF
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

data class StickerRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f

    fun toRectF(): RectF = RectF(left, top, right, bottom)
}

/**
 * Resolution-independent framing transform on the square sticker canvas:
 * - [scale] multiplies the Fit/Fill base scale ([MIN_SCALE]..[MAX_SCALE]).
 * - [offsetX], [offsetY] shift the media center as fractions of the canvas side length.
 */
data class StickerTransform(
    val scale: Float = 1f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
) {
    val isIdentity: Boolean
        get() = abs(scale - 1f) < EPSILON && abs(offsetX) < EPSILON && abs(offsetY) < EPSILON

    /** Computes the destination rectangle inside a square canvas of [canvasSize] x [canvasSize]. */
    fun destRect(
        sourceWidth: Int,
        sourceHeight: Int,
        canvasSize: Float,
        cropSquare: Boolean,
    ): StickerRect {
        val sw = sourceWidth.coerceAtLeast(1).toFloat()
        val sh = sourceHeight.coerceAtLeast(1).toFloat()
        val safeCanvas = canvasSize.coerceAtLeast(1f)
        val baseScale = if (cropSquare) {
            maxOf(safeCanvas / sw, safeCanvas / sh)
        } else {
            minOf(safeCanvas / sw, safeCanvas / sh)
        }
        val effectiveScale = baseScale * scale.coerceIn(MIN_SCALE, MAX_SCALE)
        val w = sw * effectiveScale
        val h = sh * effectiveScale
        val cx = safeCanvas * 0.5f + offsetX * safeCanvas
        val cy = safeCanvas * 0.5f + offsetY * safeCanvas
        return StickerRect(
            left = cx - w * 0.5f,
            top = cy - h * 0.5f,
            right = cx + w * 0.5f,
            bottom = cy + h * 0.5f,
        )
    }

    /** Clamps scale and offsets so at least a visible portion of the media stays inside the canvas. */
    fun clamped(
        sourceWidth: Int,
        sourceHeight: Int,
        cropSquare: Boolean,
    ): StickerTransform {
        val clampedScale = scale.coerceIn(MIN_SCALE, MAX_SCALE)
        val sw = sourceWidth.coerceAtLeast(1).toFloat()
        val sh = sourceHeight.coerceAtLeast(1).toFloat()
        val baseScale = if (cropSquare) maxOf(1f / sw, 1f / sh) else minOf(1f / sw, 1f / sh)
        val normW = sw * baseScale * clampedScale
        val normH = sh * baseScale * clampedScale
        val keepX = minOf(MIN_VISIBLE_FRACTION, normW * 0.5f)
        val keepY = minOf(MIN_VISIBLE_FRACTION, normH * 0.5f)
        val maxOffX = (0.5f + normW * 0.5f - keepX).coerceAtLeast(0f)
        val maxOffY = (0.5f + normH * 0.5f - keepY).coerceAtLeast(0f)
        return StickerTransform(
            scale = clampedScale,
            offsetX = offsetX.coerceIn(-maxOffX, maxOffX),
            offsetY = offsetY.coerceIn(-maxOffY, maxOffY),
        )
    }

    /**
     * Applies a relative [zoomFactor] around a normalized canvas pivot ([pivotX], [pivotY]) in 0..1
     * plus an optional normalized pan ([panX], [panY]), then clamps to valid bounds.
     */
    fun zoomAround(
        zoomFactor: Float,
        pivotX: Float,
        pivotY: Float,
        panX: Float = 0f,
        panY: Float = 0f,
        sourceWidth: Int,
        sourceHeight: Int,
        cropSquare: Boolean,
    ): StickerTransform {
        if (!zoomFactor.isFinite() || zoomFactor <= 0f) return this
        val newScale = (scale * zoomFactor).coerceIn(MIN_SCALE, MAX_SCALE)
        val actualFactor = newScale / scale.coerceAtLeast(MIN_SCALE)
        val oldCx = 0.5f + offsetX
        val oldCy = 0.5f + offsetY
        val newCx = pivotX + (oldCx - pivotX) * actualFactor + panX
        val newCy = pivotY + (oldCy - pivotY) * actualFactor + panY
        return StickerTransform(
            scale = newScale,
            offsetX = newCx - 0.5f,
            offsetY = newCy - 0.5f,
        ).clamped(sourceWidth, sourceHeight, cropSquare)
    }

    /** The next 25% mark above or below the current scale, for the zoom buttons. */
    fun nextScaleStep(zoomIn: Boolean): Float {
        val steps = scale / SCALE_STEP
        val next = if (zoomIn) floor(steps + EPSILON) + 1f else ceil(steps - EPSILON) - 1f
        return (next * SCALE_STEP).coerceIn(MIN_SCALE, MAX_SCALE)
    }

    companion object {
        const val MIN_SCALE = 0.25f
        const val MAX_SCALE = 4.0f
        const val CENTER_SNAP_THRESHOLD = 0.025f
        private const val SCALE_STEP = 0.25f
        private const val MIN_VISIBLE_FRACTION = 0.15f
        private const val EPSILON = 0.001f

        val IDENTITY = StickerTransform()
    }
}
