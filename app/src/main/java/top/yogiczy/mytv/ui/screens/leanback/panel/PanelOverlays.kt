package top.yogiczy.mytv.ui.screens.leanback.panel

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import top.yogiczy.mytv.data.utils.Constants
import top.yogiczy.mytv.ui.utils.SP
import top.yogiczy.mytv.ui.view.UiColors
import top.yogiczy.mytv.ui.view.UiMetrics
import top.yogiczy.mytv.ui.view.dp
import top.yogiczy.mytv.ui.view.LeanbackInfoPanel
import top.yogiczy.mytv.data.entities.Iptv
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 右上角时间显示（按设置决定可见性）
 */
class LeanbackDateTimeView(context: Context, private val metrics: UiMetrics) : TextView(context) {
    private val handler = Handler(Looper.getMainLooper())
    private var suppressed = false
    private val tick = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, 1000L)
        }
    }

    init {
        setTextColor(UiColors.onSurface)
        textSize = 22f
        setPadding(metrics.dp(8f), metrics.dp(4f), metrics.dp(8f), metrics.dp(4f))
        background = GradientDrawable().apply {
            cornerRadius = metrics.dp(4f).toFloat()
            setColor(Color.argb(204, 0x1A, 0x1C, 0x1E))
        }
        gravity = Gravity.CENTER
        visibility = View.GONE
    }

    fun start() {
        handler.removeCallbacks(tick)
        refresh()
        handler.postDelayed(tick, 1000L)
    }

    fun stop() {
        handler.removeCallbacks(tick)
    }

    fun setSuppressed(value: Boolean) {
        if (suppressed == value) return
        suppressed = value
        refresh()
    }

    fun refresh() {
        if (suppressed) {
            visibility = View.GONE
            return
        }
        val now = System.currentTimeMillis()
        when (SP.uiTimeShowMode) {
            SP.UiTimeShowMode.HIDDEN -> {
                visibility = View.GONE
                return
            }

            SP.UiTimeShowMode.ALWAYS -> {
                visibility = View.VISIBLE
                text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(now))
            }

            SP.UiTimeShowMode.EVERY_HOUR,
            SP.UiTimeShowMode.HALF_HOUR -> {
                val period = if (SP.uiTimeShowMode == SP.UiTimeShowMode.HALF_HOUR) 1800000L else 3600000L
                val range = Constants.UI_TIME_SHOW_RANGE
                val inRange = now % period <= range + 1000L || now % period >= period - range
                visibility = if (inRange) View.VISIBLE else View.GONE
                text = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(now))
            }
        }
    }

    override fun onDetachedFromWindow() {
        stop()
        super.onDetachedFromWindow()
    }
}

/**
 * 数字选台叠层
 */
class LeanbackChannelNoView(
    context: Context,
    private val metrics: UiMetrics,
    private val onChannelNoConfirm: (Int) -> Unit = {},
) : TextView(context) {
    private val handler = Handler(Looper.getMainLooper())
    private var buffer = ""
    private val confirmRunnable = Runnable {
        val channelNo = buffer.toIntOrNull()
        buffer = ""
        text = ""
        visibility = View.GONE
        if (channelNo != null) onChannelNoConfirm(channelNo)
    }

    init {
        setTextColor(Color.WHITE)
        textSize = 32f
        gravity = Gravity.CENTER
        setPadding(metrics.dp(12f), metrics.dp(6f), metrics.dp(12f), metrics.dp(6f))
        background = GradientDrawable().apply {
            cornerRadius = metrics.dp(6f).toFloat()
            setColor(Color.argb(204, 0x1A, 0x1C, 0x1E))
        }
        visibility = View.GONE
    }

    fun input(number: Int) {
        if (number !in 0..9) return
        buffer += number.toString()
        if (buffer.length > 4) buffer = buffer.takeLast(4)
        text = buffer
        visibility = View.VISIBLE
        handler.removeCallbacks(confirmRunnable)
        val delayMs = (4 - buffer.length).coerceAtLeast(1) * 1000L
        handler.postDelayed(confirmRunnable, delayMs)
    }

    fun isActive(): Boolean = buffer.isNotEmpty()

    fun cancel() {
        handler.removeCallbacks(confirmRunnable)
        buffer = ""
        text = ""
        visibility = View.GONE
    }

    override fun onDetachedFromWindow() {
        cancel()
        super.onDetachedFromWindow()
    }
}

/**
 * 换台后的临时信息面板
 */
class LeanbackTempPanelView(
    context: Context,
    private val metrics: UiMetrics,
) : FrameLayout(context) {
    private val infoPanel = LeanbackInfoPanel(context, metrics)
    private val channelNoText = TextView(context).apply {
        setTextColor(Color.WHITE)
        textSize = 24f
    }

    init {
        addView(channelNoText, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.END or Gravity.TOP
            topMargin = metrics.dp(12f)
            rightMargin = metrics.dp(24f)
        })
        addView(infoPanel, LayoutParams(metrics.dp(400f), LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.START or Gravity.BOTTOM
            leftMargin = metrics.dp(24f)
            bottomMargin = metrics.dp(12f)
        })
        visibility = View.GONE
        isFocusable = false
    }

    fun bind(
        channelNo: Int,
        iptv: Iptv,
        url: String?,
        programme: String?,
        progress: Float?,
    ) {
        channelNoText.text = channelNo.toString().padStart(2, '0')
        infoPanel.bind(iptv.name, url, programme, progress)
        visibility = View.VISIBLE
    }
}
