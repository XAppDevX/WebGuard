package com.webguard.parental.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import androidx.appcompat.widget.AppCompatButton
import com.webguard.parental.R

/**
 * Pill-shaped button with a seamless, unclipped Google-style luminous bubble glow halo
 * and smoothly orbiting iridescent border over an EthernetWizard dark glass pill surface.
 */
class GlowBubbleButton @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = android.R.attr.buttonStyle
) : AppCompatButton(context, attrs, defStyleAttr) {

    private var variant: Int = VARIANT_GOOGLE
    private val density = resources.displayMetrics.density

    // Generous inset (15dp) so BlurMaskFilter (9dp) completely fades to 0% alpha
    // well inside the view bounds — eliminating any squared-off edge.
    private val glowInset = 15f * density
    private val strokeWidthPx = 2f * density
    private val bubbleRect = RectF()
    private val sheenRect = RectF()
    private val shaderMatrix = Matrix()

    // Wide soft ambient halo (dissolves cleanly into background with zero hard edge)
    private val wideGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 5.5f * density
        maskFilter = BlurMaskFilter(9.5f * density, BlurMaskFilter.Blur.NORMAL)
    }

    // Tighter inner luminous bloom hugging the pill curve
    private val innerGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3.5f * density
        maskFilter = BlurMaskFilter(4.5f * density, BlurMaskFilter.Blur.NORMAL)
    }

    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = strokeWidthPx
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val topSheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private var sweepShader: SweepGradient? = null
    private var sheenShader: LinearGradient? = null
    private var angle = 0f

    private val glowAnimator = ValueAnimator.ofFloat(0f, 360f).apply {
        duration = 4200L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            angle = it.animatedValue as Float
            invalidate()
        }
    }

    init {
        if (attrs != null) {
            val ta = context.obtainStyledAttributes(attrs, R.styleable.GlowBubbleButton)
            variant = ta.getInt(R.styleable.GlowBubbleButton_glowVariant, VARIANT_GOOGLE)
            ta.recycle()
        }

        // Software layer ensures BlurMaskFilter renders cleanly across all Android GPUs
        setLayerType(View.LAYER_TYPE_SOFTWARE, null)
        clipToOutline = false
        background = null
        stateListAnimator = null
        isAllCaps = false
        setTextColor(textColorForVariant(variant))
        textSize = 14.5f
        typeface = android.graphics.Typeface.DEFAULT_BOLD
        minHeight = (70 * density).toInt()
        minimumHeight = (70 * density).toInt()
        setPadding(
            (30 * density).toInt(),
            (22 * density).toInt(),
            (30 * density).toInt(),
            (22 * density).toInt()
        )
    }

    fun setGlowVariant(newVariant: Int) {
        if (variant == newVariant) return
        variant = newVariant
        setTextColor(textColorForVariant(variant))
        rebuildShaders()
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        // Prevent parent containers from clipping the soft outer glow
        (parent as? ViewGroup)?.let { vg ->
            vg.clipChildren = false
            vg.clipToPadding = false
        }
        if (isEnabled && !glowAnimator.isStarted) {
            glowAnimator.start()
        }
    }

    override fun onDetachedFromWindow() {
        glowAnimator.cancel()
        super.onDetachedFromWindow()
    }

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        alpha = if (enabled) 1f else 0.45f
        if (enabled && isAttachedToWindow && !glowAnimator.isStarted) {
            glowAnimator.start()
        } else if (!enabled) {
            glowAnimator.cancel()
        }
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // Ensure inset never exceeds available space on compact buttons (e.g. PIN keypad OK)
        val effectiveInset = minOf(glowInset, w * 0.22f, h * 0.24f)
        bubbleRect.set(
            effectiveInset,
            effectiveInset,
            w - effectiveInset,
            h - effectiveInset
        )
        sheenRect.set(
            bubbleRect.left + 2f * density,
            bubbleRect.top + 1.5f * density,
            bubbleRect.right - 2f * density,
            bubbleRect.top + bubbleRect.height() * 0.46f
        )
        rebuildShaders()
    }

    private fun rebuildShaders() {
        if (width <= 0 || height <= 0) return
        val cx = width / 2f
        val cy = height / 2f
        val colors = gradientColorsForVariant(variant)
        sweepShader = SweepGradient(cx, cy, colors, null)
        wideGlowPaint.shader = sweepShader
        innerGlowPaint.shader = sweepShader
        borderPaint.shader = sweepShader

        fillPaint.color = fillColorForVariant(variant)
        sheenShader = LinearGradient(
            0f,
            sheenRect.top,
            0f,
            sheenRect.bottom,
            intArrayOf(Color.argb(44, 255, 255, 255), Color.argb(0, 255, 255, 255)),
            null,
            Shader.TileMode.CLAMP
        )
        topSheenPaint.shader = sheenShader
    }

    override fun onDraw(canvas: Canvas) {
        val radius = bubbleRect.height() / 2f
        sweepShader?.let { shader ->
            shaderMatrix.setRotate(angle, width / 2f, height / 2f)
            shader.setLocalMatrix(shaderMatrix)
        }

        // 1. Wide feathered ambient Google bubble halo (fades smoothly to 0 before view edges)
        wideGlowPaint.alpha = if (isPressed) 200 else if (variant == VARIANT_SUBTLE) 95 else 145
        canvas.drawRoundRect(bubbleRect, radius, radius, wideGlowPaint)

        // 2. Tighter inner luminous bloom
        innerGlowPaint.alpha = if (isPressed) 245 else if (variant == VARIANT_SUBTLE) 140 else 205
        canvas.drawRoundRect(bubbleRect, radius, radius, innerGlowPaint)

        // 3. Glossy dark bubble interior
        fillPaint.color = if (isPressed) pressedFillColorForVariant(variant) else fillColorForVariant(variant)
        canvas.drawRoundRect(bubbleRect, radius, radius, fillPaint)

        // 4. Soft glass bubble highlight along top edge
        canvas.drawRoundRect(sheenRect, radius, radius, topSheenPaint)

        // 5. Crisp luminous orbiting gradient rim
        borderPaint.alpha = if (variant == VARIANT_SUBTLE) 185 else 245
        canvas.drawRoundRect(bubbleRect, radius, radius, borderPaint)

        super.onDraw(canvas)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (isEnabled) {
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    animate().scaleX(0.97f).scaleY(0.97f).setDuration(80).start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    animate().scaleX(1f).scaleY(1f).setDuration(120).start()
                }
            }
        }
        return super.onTouchEvent(event)
    }

    private fun gradientColorsForVariant(v: Int): IntArray {
        return when (v) {
            VARIANT_MATRIX -> intArrayOf(
                Color.parseColor("#00FF41"),
                Color.parseColor("#00FFFF"),
                Color.parseColor("#4A9EFF"),
                Color.parseColor("#00FF41")
            )
            VARIANT_DANGER -> intArrayOf(
                Color.parseColor("#FF5252"),
                Color.parseColor("#FF8C42"),
                Color.parseColor("#FF69B4"),
                Color.parseColor("#FF5252")
            )
            VARIANT_SUBTLE -> intArrayOf(
                Color.parseColor("#4A9EFF"),
                Color.parseColor("#00FF41"),
                Color.parseColor("#8A2BE2"),
                Color.parseColor("#00FFFF"),
                Color.parseColor("#4A9EFF")
            )
            else -> intArrayOf(
                Color.parseColor("#4285F4"),
                Color.parseColor("#00FFFF"),
                Color.parseColor("#00FF41"),
                Color.parseColor("#FBBC05"),
                Color.parseColor("#EA4335"),
                Color.parseColor("#8A2BE2"),
                Color.parseColor("#4285F4")
            )
        }
    }

    private fun fillColorForVariant(v: Int): Int = when (v) {
        VARIANT_MATRIX -> Color.parseColor("#0E2616")
        VARIANT_DANGER -> Color.parseColor("#2A1014")
        VARIANT_SUBTLE -> Color.parseColor("#161A1D")
        else -> Color.parseColor("#121A24")
    }

    private fun pressedFillColorForVariant(v: Int): Int = when (v) {
        VARIANT_MATRIX -> Color.parseColor("#153A22")
        VARIANT_DANGER -> Color.parseColor("#3D161C")
        VARIANT_SUBTLE -> Color.parseColor("#20262B")
        else -> Color.parseColor("#1A2636")
    }

    private fun textColorForVariant(v: Int): Int = when (v) {
        VARIANT_MATRIX -> Color.parseColor("#D5FFE0")
        VARIANT_DANGER -> Color.parseColor("#FFD2D2")
        else -> Color.parseColor("#FFFFFF")
    }

    companion object {
        const val VARIANT_GOOGLE = 0
        const val VARIANT_MATRIX = 1
        const val VARIANT_DANGER = 2
        const val VARIANT_SUBTLE = 3
    }
}
