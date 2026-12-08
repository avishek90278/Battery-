package com.example.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.example.model.ChartSamplePoint
import com.example.model.TelemetrySnapshot
import kotlin.math.abs

/**
 * Draggable translucent AMOLED Floating Telemetry HUD overlay (`SYSTEM_ALERT_WINDOW`).
 * Shows compact pill (`38.2°C • 3.6W • -112dBm • CPU 34%`) and expands on tap
 * to reveal a live mini sparkline graph + 1-tap Quick Cool trigger.
 */
class FloatingHudOverlayManager(
    private val context: Context,
    private val onQuickCoolClick: () -> Unit,
    private val onOpenAppClick: () -> Unit
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private var rootContainer: LinearLayout? = null
    private var pillTextView: TextView? = null
    private var expandedPanel: LinearLayout? = null
    private var sparklineView: MiniSparklineView? = null
    private var causeLabelView: TextView? = null
    private var quickCoolButton: TextView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var isExpanded = false

    val isShowing: Boolean get() = rootContainer != null

    @SuppressLint("ClickableViewAccessibility")
    fun show() {
        if (rootContainer != null) return
        if (!Settings.canDrawOverlays(context)) return

        val dp = context.resources.displayMetrics.density
        val bgDrawable = GradientDrawable().apply {
            setColor(Color.argb(226, 10, 14, 22))
            cornerRadius = 18f * dp
            setStroke((1.2f * dp).toInt(), Color.argb(110, 0, 229, 255))
        }

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = bgDrawable
            setPadding((12 * dp).toInt(), (8 * dp).toInt(), (12 * dp).toInt(), (8 * dp).toInt())
        }

        val pillText = TextView(context).apply {
            text = "--.-°C • -.--W • --dBm • CPU --%"
            setTextColor(Color.parseColor("#E6F4FF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.MONOSPACE
            fontFeatureSettings = "tnum"
        }
        container.addView(pillText)

        // Expandable mini sparkline + Quick Cool action row
        val expanded = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(0, (8 * dp).toInt(), 0, 0)
        }

        val causeLabel = TextView(context).apply {
            text = "Thermal Equilibrium"
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        }
        expanded.addView(causeLabel)

        val sparkline = MiniSparklineView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                (210 * dp).toInt(),
                (44 * dp).toInt()
            ).apply {
                topMargin = (6 * dp).toInt()
                bottomMargin = (8 * dp).toInt()
            }
        }
        expanded.addView(sparkline)

        val buttonRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val coolBtnBg = GradientDrawable().apply {
            setColor(Color.argb(60, 0, 229, 255))
            cornerRadius = 12f * dp
            setStroke((1 * dp).toInt(), Color.parseColor("#00E5FF"))
        }
        val coolBtn = TextView(context).apply {
            text = "Quick Cool"
            setTextColor(Color.parseColor("#00E5FF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            background = coolBtnBg
            setPadding((12 * dp).toInt(), (6 * dp).toInt(), (12 * dp).toInt(), (6 * dp).toInt())
            setOnClickListener { onQuickCoolClick() }
        }

        val openBtnBg = GradientDrawable().apply {
            setColor(Color.argb(40, 255, 255, 255))
            cornerRadius = 12f * dp
        }
        val openBtn = TextView(context).apply {
            text = "Open App"
            setTextColor(Color.parseColor("#CBD5E1"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            background = openBtnBg
            setPadding((12 * dp).toInt(), (6 * dp).toInt(), (12 * dp).toInt(), (6 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = (8 * dp).toInt() }
            setOnClickListener { onOpenAppClick() }
        }

        buttonRow.addView(coolBtn)
        buttonRow.addView(openBtn)
        expanded.addView(buttonRow)
        container.addView(expanded)

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (16 * dp).toInt()
            y = (96 * dp).toInt()
        }

        // Smooth drag + tap-to-expand gesture handler
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var moved = false

        container.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialTouchX).toInt()
                    val dy = (event.rawY - initialTouchY).toInt()
                    if (abs(dx) > 8 || abs(dy) > 8) moved = true
                    params.x = initialX + dx
                    params.y = initialY + dy
                    runCatching { windowManager.updateViewLayout(container, params) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        isExpanded = !isExpanded
                        expanded.visibility = if (isExpanded) View.VISIBLE else View.GONE
                        runCatching { windowManager.updateViewLayout(container, params) }
                    }
                    true
                }
                else -> false
            }
        }

        runCatching {
            windowManager.addView(container, params)
            rootContainer = container
            pillTextView = pillText
            expandedPanel = expanded
            sparklineView = sparkline
            causeLabelView = causeLabel
            quickCoolButton = coolBtn
            layoutParams = params
        }
    }

    fun update(snapshot: TelemetrySnapshot, history: List<ChartSamplePoint>) {
        val pill = pillTextView ?: return
        val temp = snapshot.power.batteryTempC
        val watts = snapshot.power.wattageW
        val rsrpText = snapshot.primaryRsrpDbm?.let { "${it}dBm" } ?: "--dBm"
        val cpuText = if (snapshot.peakCpuPercent > 0f) "${snapshot.peakCpuPercent.toInt()}%" else "--%"

        pill.text = "${"%.1f".format(temp)}°C • ${"%.1f".format(watts)}W • $rsrpText • CPU $cpuText"
        causeLabelView?.text = "${snapshot.heatClassification.primaryCause.shortBadge} • ${snapshot.power.thermalStatusLabel}"

        val accentColor = when {
            temp >= 41f -> Color.parseColor("#FF2A5F")
            temp >= 38f -> Color.parseColor("#FFB300")
            temp >= 36f -> Color.parseColor("#00E676")
            else -> Color.parseColor("#00E5FF")
        }
        (rootContainer?.background as? GradientDrawable)?.setStroke(
            (1.2f * context.resources.displayMetrics.density).toInt(),
            Color.argb(145, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
        )
        sparklineView?.updateData(history.takeLast(30).map { it.batteryTempC }, accentColor)
    }

    fun hide() {
        rootContainer?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        rootContainer = null
        pillTextView = null
        expandedPanel = null
        sparklineView = null
        causeLabelView = null
        quickCoolButton = null
        layoutParams = null
        isExpanded = false
    }

    private class MiniSparklineView(context: Context) : View(context) {
        private var points: List<Float> = emptyList()
        private var strokeColor: Int = Color.parseColor("#00E5FF")

        private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 4f
            strokeCap = Paint.Cap.ROUND
        }

        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }

        fun updateData(newPoints: List<Float>, accentColor: Int) {
            points = newPoints
            strokeColor = accentColor
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (points.size < 2 || width <= 0 || height <= 0) return

            val minVal = (points.minOrNull() ?: 25f) - 1f
            val maxVal = (points.maxOrNull() ?: 45f) + 1f
            val span = (maxVal - minVal).coerceAtLeast(2f)

            val path = Path()
            val fillPath = Path()
            val stepX = width.toFloat() / (points.size - 1).coerceAtLeast(1)

            points.forEachIndexed { idx, value ->
                val x = idx * stepX
                val y = height - (((value - minVal) / span) * (height - 8f)) - 4f
                if (idx == 0) {
                    path.moveTo(x, y)
                    fillPath.moveTo(x, height.toFloat())
                    fillPath.lineTo(x, y)
                } else {
                    path.lineTo(x, y)
                    fillPath.lineTo(x, y)
                }
            }
            fillPath.lineTo(width.toFloat(), height.toFloat())
            fillPath.close()

            fillPaint.shader = LinearGradient(
                0f, 0f, 0f, height.toFloat(),
                Color.argb(90, Color.red(strokeColor), Color.green(strokeColor), Color.blue(strokeColor)),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
            linePaint.color = strokeColor

            canvas.drawPath(fillPath, fillPaint)
            canvas.drawPath(path, linePaint)
        }
    }
}
