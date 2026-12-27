package top.yogiczy.mytv.ui.view

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import top.yogiczy.mytv.ui.utils.SP
import java.util.UUID

/**
 * 界面配色（原 Compose LeanbackTheme 的色值）
 */
object UiColors {
    val primary = Color.rgb(0xA8, 0xC8, 0xFF)
    val onPrimary = Color.rgb(0x00, 0x30, 0x62)
    val background = Color.BLACK
    val onBackground = Color.WHITE
    val surface = Color.rgb(0x1A, 0x1C, 0x1E)
    val onSurface = Color.rgb(0xE3, 0xE2, 0xE6)
    val surfaceVariant = Color.rgb(0x43, 0x47, 0x4E)
    val onSurfaceVariant = Color.rgb(0xC4, 0xC6, 0xCF)
    val error = Color.rgb(0xFF, 0xB4, 0xAB)
    val inverseSurface = Color.rgb(0xE3, 0xE2, 0xE6)
    val inverseOnSurface = Color.rgb(0x30, 0x30, 0x30)
    val focusBackground = Color.rgb(0x33, 0x3A, 0x42)
    val selectedBackground = Color.rgb(0x2A, 0x2F, 0x36)
}

/** 基础 dp（不缩放） */
fun Context.dp(value: Float): Int = (value * resources.displayMetrics.density + 0.5f).toInt()

/** 按用户设置缩放后的尺寸，用于面板等内容 */
class UiMetrics(context: Context) {
    private val density = context.resources.displayMetrics.density * SP.uiDensityScaleRatio
    private val fontDensity = context.resources.displayMetrics.scaledDensity * SP.uiFontScaleRatio

    fun dp(value: Float): Int = (value * density + 0.5f).toInt()

    fun sp(value: Float): Float = value * fontDensity
}

fun focusableRowBackground(context: Context, radius: Float = 8f): StateListDrawable {
    val focused = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = context.dp(radius).toFloat()
        setColor(UiColors.focusBackground)
    }
    val selected = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = context.dp(radius).toFloat()
        setColor(UiColors.selectedBackground)
    }
    val normal = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = context.dp(radius).toFloat()
        setColor(Color.TRANSPARENT)
    }
    return StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_focused), focused)
        addState(intArrayOf(android.R.attr.state_selected), selected)
        addState(intArrayOf(), normal)
    }
}

object LeanbackKey {
    fun isSelect(keyCode: Int): Boolean =
        keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                keyCode == KeyEvent.KEYCODE_ENTER ||
                keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER

    fun isSettings(keyCode: Int): Boolean =
        keyCode == KeyEvent.KEYCODE_MENU ||
                keyCode == KeyEvent.KEYCODE_SETTINGS ||
                keyCode == KeyEvent.KEYCODE_HELP ||
                keyCode == KeyEvent.KEYCODE_H

    fun isLongSelectKey(keyCode: Int): Boolean = keyCode == KeyEvent.KEYCODE_L

    fun number(keyCode: Int): Int? = when (keyCode) {
        in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> keyCode - KeyEvent.KEYCODE_0
        in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> keyCode - KeyEvent.KEYCODE_NUMPAD_0
        else -> null
    }
}

/** 可聚焦的设置/按钮行 */
class FocusableRowView @JvmOverloads constructor(
    context: Context,
    private val metrics: UiMetrics = UiMetrics(context),
) : LinearLayout(context) {
    private val titleView = TextView(context).apply {
        setTextColor(UiColors.onSurface)
        textSize = 16f
        maxLines = 2
        ellipsize = android.text.TextUtils.TruncateAt.END
    }
    private val supportView = TextView(context).apply {
        setTextColor(UiColors.onSurfaceVariant)
        textSize = 12f
        visibility = View.GONE
        maxLines = 2
        ellipsize = android.text.TextUtils.TruncateAt.END
    }
    private val trailingView = TextView(context).apply {
        setTextColor(UiColors.onSurfaceVariant)
        textSize = 14f
        gravity = Gravity.END or Gravity.CENTER_VERTICAL
        visibility = View.GONE
    }
    private val iconView = TextView(context).apply {
        setTextColor(UiColors.onSurfaceVariant)
        textSize = 14f
        visibility = View.GONE
        gravity = Gravity.CENTER
    }

    private var onSelected: (() -> Unit)? = null
    private var onLongSelected: (() -> Unit)? = null

    init {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        isFocusable = true
        isFocusableInTouchMode = true
        background = focusableRowBackground(context)
        setPadding(metrics.dp(12f), metrics.dp(10f), metrics.dp(12f), metrics.dp(10f))
        minimumHeight = metrics.dp(52f)

        val textContainer = LinearLayout(context).apply {
            orientation = VERTICAL
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        }
        textContainer.addView(titleView)
        textContainer.addView(supportView)
        addView(textContainer)
        addView(trailingView)
        addView(iconView)

        setOnClickListener { if (isEnabled) onSelected?.invoke() }
        setOnKeyListener { _, keyCode, event ->
            if (!LeanbackKey.isSelect(keyCode) || !isEnabled) return@setOnKeyListener false
            when (event.action) {
                KeyEvent.ACTION_DOWN -> {
                    if (event.repeatCount == 1 && onLongSelected != null) {
                        onLongSelected?.invoke()
                    }
                    true
                }
                KeyEvent.ACTION_UP -> {
                    performClick()
                    true
                }
                else -> false
            }
        }
    }

    fun bind(
        title: CharSequence,
        supporting: CharSequence? = null,
        trailing: CharSequence? = null,
        locked: Boolean = false,
        remoteConfig: Boolean = false,
        onSelected: (() -> Unit)? = null,
        onLongSelected: (() -> Unit)? = null,
    ) {
        titleView.text = title
        if (supporting.isNullOrBlank()) {
            supportView.visibility = View.GONE
        } else {
            supportView.visibility = View.VISIBLE
            supportView.text = supporting
        }
        if (trailing.isNullOrBlank()) {
            trailingView.visibility = View.GONE
        } else {
            trailingView.visibility = View.VISIBLE
            trailingView.text = trailing
        }
        iconView.visibility = if (locked || remoteConfig) View.VISIBLE else View.GONE
        iconView.text = when {
            locked -> "🔒"
            remoteConfig -> "↗"
            else -> ""
        }
        this.onSelected = onSelected
        this.onLongSelected = onLongSelected
    }

    /** ListView 行由 ListView 处理选择/点击，避免抢焦点 */
    fun asListRow() {
        isFocusable = false
        isFocusableInTouchMode = false
        setOnKeyListener(null)
    }
}

/** 通用文字样式 */
fun Context.textView(textSizeSp: Float = 14f, color: Int = UiColors.onSurface): TextView =
    TextView(this).apply {
        textSize = textSizeSp
        setTextColor(color)
    }

/** 底部居中 Toast */
class LeanbackToastOverlay(context: Context) : FrameLayout(context) {
    private val handler = Handler(Looper.getMainLooper())
    private val container = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(context.dp(16f), context.dp(12f), context.dp(16f), context.dp(12f))
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = context.dp(8f).toFloat()
            setColor(UiColors.inverseSurface)
        }
        alpha = 0f
        scaleX = 0.9f
        scaleY = 0.9f
    }
    private val textView = TextView(context).apply {
        setTextColor(UiColors.inverseOnSurface)
        textSize = 14f
        maxWidth = context.dp(556f)
    }
    private val iconView = TextView(context).apply {
        text = "ⓘ"
        setTextColor(UiColors.inverseOnSurface)
        textSize = 14f
        setPadding(0, 0, context.dp(8f), 0)
    }

    private var hideRunnable: Runnable? = null
    private var currentId: Any? = null

    init {
        visibility = View.GONE
        container.addView(iconView)
        container.addView(textView)
        val lp = LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        )
        lp.bottomMargin = context.dp(28f)
        addView(container, lp)
    }

    fun show(message: CharSequence, durationMs: Long = 2300L, id: Any = UUID.randomUUID()) {
        handler.post {
            if (visibility == View.VISIBLE && currentId != id) {
                hideNow()
                handler.postDelayed({ showInternal(message, durationMs, id) }, 300)
            } else {
                showInternal(message, durationMs, id)
            }
        }
    }

    private fun showInternal(message: CharSequence, durationMs: Long, id: Any) {
        currentId = id
        textView.text = message
        visibility = View.VISIBLE
        container.animate().cancel()
        container.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(180).start()
        hideRunnable?.let { handler.removeCallbacks(it) }
        hideRunnable = Runnable { hideNow() }.also {
            handler.postDelayed(it, durationMs)
        }
    }

    private fun hideNow() {
        container.animate().cancel()
        container.animate().alpha(0f).scaleX(0.9f).scaleY(0.9f).setDuration(150)
            .withEndAction {
                visibility = View.GONE
                currentId = null
            }
            .start()
    }
}

object LeanbackToast {
    var instance: LeanbackToastOverlay? = null

    fun show(message: String, durationMs: Long = 2300L, id: Any = UUID.randomUUID()) {
        instance?.show(message, durationMs, id)
    }
}

object QrCode {
    fun create(text: String, sizePx: Int): Bitmap? {
        if (text.isBlank() || sizePx <= 0) return null
        return try {
            val hints = mapOf(EncodeHintType.MARGIN to 0)
            val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            val width = matrix.width
            val height = matrix.height
            val pixels = IntArray(width * height)
            for (y in 0 until height) {
                for (x in 0 until width) {
                    pixels[y * width + x] = if (matrix.get(x, y)) Color.BLACK else Color.TRANSPARENT
                }
            }
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
                setPixels(pixels, 0, width, 0, 0, width, height)
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun bind(imageView: ImageView, text: String, sizePx: Int = imageView.context.dp(200f)) {
        val bitmap = create(text, sizePx)
        if (bitmap != null) {
            imageView.setImageBitmap(bitmap)
        } else {
            imageView.setImageDrawable(null)
        }
    }
}

/** 顶部居中的 FPS 监视器 */
class LeanbackFpsView(context: Context) : View(context) {
    private val choreographer = Choreographer.getInstance()
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = context.dp(14f).toFloat()
    }
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val history = IntArray(30)
    private var historyIndex = 0
    private var historySize = 0
    private var fps = 0
    private var frameCount = 0
    private var lastUpdateMs = 0L
    private var running = false

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!running) return
            frameCount++
            if (frameCount % 5 == 0) {
                val now = frameTimeNanos / 1_000_000L
                if (lastUpdateMs > 0) {
                    fps = (5000L / (now - lastUpdateMs).coerceAtLeast(1L)).toInt()
                    history[historyIndex] = fps
                    historyIndex = (historyIndex + 1) % history.size
                    if (historySize < history.size) historySize++
                }
                lastUpdateMs = now
                invalidate()
            }
            choreographer.postFrameCallback(this)
        }
    }

    init {
        setBackgroundColor(Color.argb(204, 0, 0, 0))
    }

    fun start() {
        if (running) return
        running = true
        frameCount = 0
        lastUpdateMs = 0
        choreographer.postFrameCallback(frameCallback)
    }

    fun stop() {
        running = false
        choreographer.removeFrameCallback(frameCallback)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        start()
    }

    override fun onDetachedFromWindow() {
        stop()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val padding = context.dp(8f).toFloat()
        canvas.drawText("FPS: $fps", padding, padding + textPaint.textSize, textPaint)

        val top = padding + textPaint.textSize + context.dp(4f)
        val bottom = height - padding
        val availableWidth = width - padding * 2
        val barCount = history.size
        val gap = context.dp(2f).toFloat()
        val barWidth = ((availableWidth - gap * (barCount - 1)) / barCount).coerceAtLeast(1f)
        val maxBarHeight = (bottom - top).coerceAtLeast(1f)
        for (i in 0 until barCount) {
            val valueIdx = if (historySize < barCount) i else (historyIndex + i) % barCount
            val value = if (i < historySize || historySize == barCount) history[valueIdx] else 0
            val barHeight = (value.coerceIn(0, 60) / 60f) * maxBarHeight
            barPaint.color = when {
                value in 0..30 -> Color.RED
                value in 31..45 -> Color.YELLOW
                else -> Color.BLUE
            }
            val left = padding + i * (barWidth + gap)
            canvas.drawRect(left, bottom - barHeight, left + barWidth, bottom, barPaint)
        }
    }
}

/** 简单字符串列表适配器，供面板/设置历史记录使用 */
class SimpleTextAdapter(
    context: Context,
    val items: MutableList<String> = mutableListOf(),
) : android.widget.BaseAdapter() {
    private val appContext = context.applicationContext

    override fun getCount(): Int = items.size
    override fun getItem(position: Int): Any = items[position]
    override fun getItemId(position: Int): Long = position.toLong()

    override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
        val view = (convertView as? TextView) ?: TextView(appContext).apply {
            setTextColor(UiColors.onSurface)
            textSize = 14f
            setPadding(appContext.dp(12f), appContext.dp(10f), appContext.dp(12f), appContext.dp(10f))
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        view.text = items[position]
        return view
    }

    fun submit(newItems: List<String>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }
}

object Dialogs {
    fun showQr(
        context: Context,
        text: String,
        description: String? = null,
        onDismiss: () -> Unit = {},
    ) {
        val size = context.dp(240f)
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(context.dp(16f), context.dp(16f), context.dp(16f), context.dp(8f))
        }
        if (!description.isNullOrBlank()) {
            container.addView(TextView(context).apply {
                this.text = description
                setTextColor(UiColors.onSurface)
                textSize = 14f
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, context.dp(8f))
            })
        }
        container.addView(ImageView(context).apply {
            layoutParams = LinearLayout.LayoutParams(size, size)
            QrCode.bind(this, text, size)
        })
        val dialog = android.app.AlertDialog.Builder(context)
            .setView(container)
            .setNegativeButton("关闭") { d, _ -> d.dismiss() }
            .create()
        dialog.setOnDismissListener { onDismiss() }
        dialog.show()
    }

    fun showHistory(
        context: Context,
        title: String,
        items: List<String>,
        current: String,
        label: (String) -> String = { it },
        onSelected: (String) -> Unit,
        onDeleted: ((String) -> Unit)? = null,
        onAdd: (() -> Unit)? = null,
    ) {
        val rows = items.toMutableList()
        val adapter = SimpleTextAdapter(context, rows.map(label).toMutableList())
        val listView = android.widget.ListView(context).apply {
            this.adapter = adapter
            setBackgroundColor(UiColors.surface)
            divider = ColorDrawable(UiColors.surfaceVariant)
            dividerHeight = context.dp(1f)
        }
        val dialog = android.app.AlertDialog.Builder(context)
            .setTitle(title)
            .setView(listView)
            .setNegativeButton("关闭") { d, _ -> d.dismiss() }
            .setNeutralButton("添加") { d, _ ->
                d.dismiss()
                onAdd?.invoke()
            }
            .create()

        listView.setOnItemClickListener { _, _, position, _ ->
            if (position in rows.indices) {
                dialog.dismiss()
                onSelected(rows[position])
            } else {
                dialog.dismiss()
                onAdd?.invoke()
            }
        }
        fun deleteAt(position: Int): Boolean {
            if (position !in rows.indices || onDeleted == null) return false
            val value = rows.removeAt(position)
            adapter.submit(rows.map(label))
            onDeleted.invoke(value)
            return true
        }
        var selectLongPressed = false
        listView.setOnItemLongClickListener { _, _, position, _ ->
            deleteAt(position)
        }
        listView.setOnKeyListener { _, keyCode, event ->
            val isSelect = keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                keyCode == KeyEvent.KEYCODE_ENTER ||
                keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
            if (isSelect) {
                if (event.action == KeyEvent.ACTION_UP && selectLongPressed) {
                    selectLongPressed = false
                    return@setOnKeyListener true
                }
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 1 &&
                    deleteAt(listView.selectedItemPosition)
                ) {
                    selectLongPressed = true
                    return@setOnKeyListener true
                }
            } else if (event.action == KeyEvent.ACTION_DOWN) {
                selectLongPressed = false
            }
            false
        }
        // 当前项滚动到可见位置
        val currentIndex = rows.indexOf(current)
        if (currentIndex >= 0) {
            listView.post { listView.setSelection((currentIndex - 2).coerceAtLeast(0)) }
        }
        dialog.show()
        listView.post { listView.requestFocus() }
    }
}

/** 标题、说明、进度条组成的临时信息面板 */
class LeanbackInfoPanel(context: Context, private val metrics: UiMetrics) : LinearLayout(context) {
    private val titleView = TextView(context).apply {
        setTextColor(UiColors.onSurface)
        textSize = 18f
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END
    }
    private val subtitleView = TextView(context).apply {
        setTextColor(UiColors.onSurfaceVariant)
        textSize = 12f
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END
        setPadding(0, metrics.dp(4f), 0, 0)
    }
    private val programmeView = TextView(context).apply {
        setTextColor(UiColors.onSurfaceVariant)
        textSize = 12f
        maxLines = 2
        setPadding(0, metrics.dp(6f), 0, 0)
    }
    private val progressView = View(context).apply {
        setBackgroundColor(UiColors.primary)
    }

    init {
        orientation = VERTICAL
        setPadding(metrics.dp(16f), metrics.dp(8f), metrics.dp(16f), metrics.dp(8f))
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = metrics.dp(8f).toFloat()
            setColor(Color.argb(204, 0x1A, 0x1C, 0x1E))
        }
        addView(titleView)
        addView(subtitleView)
        addView(programmeView)
        addView(progressView, LayoutParams(LayoutParams.MATCH_PARENT, metrics.dp(3f)))
    }

    fun bind(
        title: String,
        subtitle: String?,
        programme: String?,
        progress: Float?,
    ) {
        titleView.text = title
        subtitleView.text = subtitle ?: ""
        subtitleView.visibility = if (subtitle.isNullOrBlank()) View.GONE else View.VISIBLE
        programmeView.text = programme ?: ""
        programmeView.visibility = if (programme.isNullOrBlank()) View.GONE else View.VISIBLE
        if (progress == null) {
            progressView.visibility = View.GONE
        } else {
            progressView.visibility = View.VISIBLE
            progressView.post {
                val width = width
                progressView.layoutParams = (progressView.layoutParams as LayoutParams).apply {
                    this.width = (width * progress.coerceIn(0f, 1f)).toInt()
                    height = metrics.dp(3f)
                }
                progressView.requestLayout()
            }
        }
    }
}
