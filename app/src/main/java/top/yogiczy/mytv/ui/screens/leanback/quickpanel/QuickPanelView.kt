package top.yogiczy.mytv.ui.screens.leanback.quickpanel

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import top.yogiczy.mytv.data.entities.EpgList
import top.yogiczy.mytv.data.entities.EpgList.Companion.currentProgrammes
import top.yogiczy.mytv.data.entities.Iptv
import top.yogiczy.mytv.ui.screens.leanback.video.player.LeanbackVideoPlayer
import top.yogiczy.mytv.ui.utils.SP
import top.yogiczy.mytv.ui.view.FocusableRowView
import top.yogiczy.mytv.ui.view.LeanbackInfoPanel
import top.yogiczy.mytv.ui.view.UiColors
import top.yogiczy.mytv.ui.view.UiMetrics
import top.yogiczy.mytv.ui.view.dp
import top.yogiczy.mytv.ui.view.Dialogs
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 快捷操作面板
 */
class LeanbackQuickPanelView(
    context: Context,
    private val metrics: UiMetrics,
    private val epgListProvider: () -> EpgList,
    private val currentIptvProvider: () -> Iptv,
    private val urlIdxProvider: () -> Int,
    private val metadataProvider: () -> LeanbackVideoPlayer.Metadata,
    private val aspectRatioProvider: () -> Float = { 16f / 9f },
    private val onUrlSelected: (Int) -> Unit = {},
    private val onClearCache: () -> Unit = {},
    private val onAspectRatio: () -> Unit = {},
    private val onMoreSettings: () -> Unit = {},
    private val onClose: () -> Unit = {},
) : FrameLayout(context) {
    private val handler = Handler(Looper.getMainLooper())
    private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val infoPanel = LeanbackInfoPanel(context, metrics)
    private val timeText = TextView(context).apply {
        setTextColor(UiColors.onSurface)
        textSize = 18f
        setPadding(metrics.dp(8f), metrics.dp(4f), metrics.dp(8f), metrics.dp(4f))
        background = GradientDrawable().apply {
            cornerRadius = metrics.dp(4f).toFloat()
            setColor(Color.argb(204, 0x1A, 0x1C, 0x1E))
        }
    }
    private val metadataText = TextView(context).apply {
        setTextColor(UiColors.onSurfaceVariant)
        textSize = 11f
        setPadding(metrics.dp(16f), metrics.dp(4f), metrics.dp(16f), 0)
    }
    private val card = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(metrics.dp(16f), metrics.dp(12f), metrics.dp(16f), metrics.dp(12f))
        background = GradientDrawable().apply {
            cornerRadius = metrics.dp(8f).toFloat()
            setColor(Color.argb(235, 0x1A, 0x1C, 0x1E))
        }
    }
    private val firstRow = FocusableRowView(context, metrics)
    private val versionRow = FocusableRowView(context, metrics)
    private val aspectRow = FocusableRowView(context, metrics)
    private val settingsRow = FocusableRowView(context, metrics)
    private var timeoutRunnable: Runnable? = null

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        addView(card, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.START or Gravity.BOTTOM
            leftMargin = metrics.dp(24f)
            bottomMargin = metrics.dp(12f)
            width = metrics.dp(520f)
        })

        card.addView(infoPanel)
        card.addView(metadataText)
        card.addView(firstRow)
        card.addView(versionRow)
        card.addView(aspectRow)
        card.addView(settingsRow)

        firstRow.bind("多线路", onSelected = { showLines() })
        versionRow.bind("清除缓存", onSelected = { onClearCache() })
        aspectRow.bind("画面比例", onSelected = { onAspectRatio(); refresh() })
        settingsRow.bind("更多设置", onSelected = { onMoreSettings() })

        addView(timeText, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.END or Gravity.TOP
            topMargin = metrics.dp(12f)
            rightMargin = metrics.dp(24f)
        })

        setOnClickListener { close() }
        setOnKeyListener { _, _, event ->
            if (event.action == KeyEvent.ACTION_DOWN) resetAutoClose()
            false
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent?): Boolean {
        if (event?.action == KeyEvent.ACTION_DOWN) resetAutoClose()
        return super.dispatchKeyEvent(event)
    }

    fun show() {
        visibility = View.VISIBLE
        refresh()
        resetAutoClose()
        val target = if (firstRow.visibility == View.VISIBLE) firstRow else versionRow
        target.post { target.requestFocus() }
    }

    fun onUserAction() {
        if (visibility == View.VISIBLE) resetAutoClose()
    }

    fun hide() {
        visibility = View.GONE
        cancelAutoClose()
    }

    fun refresh() {
        if (visibility != View.VISIBLE) return
        val iptv = currentIptvProvider()
        val currentProgrammes = epgListProvider().currentProgrammes(iptv)
        infoPanel.bind(
            iptv.name,
            iptv.urlList.getOrNull(urlIdxProvider()),
            currentProgrammes?.let { "${it.now?.title ?: ""}  ${it.next?.title ?: ""}" },
            currentProgrammes?.now?.let {
                val duration = it.endAt - it.startAt
                if (duration > 0) (System.currentTimeMillis() - it.startAt).toFloat() / duration else null
            }
        )
        timeText.text = timeFormat.format(Date())
        firstRow.visibility = if (iptv.urlList.size > 1) View.VISIBLE else View.GONE
        firstRow.bind("多线路（${urlIdxProvider() + 1}/${iptv.urlList.size}）", onSelected = { showLines() })
        versionRow.bind("清除缓存", onSelected = { onClearCache() })
        aspectRow.bind("画面比例：${aspectRatioLabel(aspectRatioProvider())}", onSelected = { onAspectRatio(); refresh() })
        settingsRow.bind("更多设置", onSelected = { onMoreSettings() })

        metadataText.visibility = if (SP.debugShowVideoPlayerMetadata) View.VISIBLE else View.GONE
        if (SP.debugShowVideoPlayerMetadata) {
            val m = metadataProvider()
            metadataText.text = "视频 ${m.videoMimeType} ${m.videoWidth}x${m.videoHeight}\n" +
                    "音频 ${m.audioMimeType} ${m.audioChannels}ch"
        }
    }

    private fun aspectRatioLabel(aspectRatio: Float): String {
        val screenAspectRatio =
            resources.configuration.screenWidthDp.toFloat() / resources.configuration.screenHeightDp.toFloat()
        return when {
            kotlin.math.abs(aspectRatio - 16f / 9f) < 0.01f -> "16:9"
            kotlin.math.abs(aspectRatio - 4f / 3f) < 0.01f -> "4:3"
            kotlin.math.abs(aspectRatio - screenAspectRatio) < 0.01f -> "自动拉伸"
            else -> "原始"
        }
    }

    private fun showLines() {
        val iptv = currentIptvProvider()
        if (iptv.urlList.isEmpty()) return
        Dialogs.showHistory(
            context = context,
            title = "选择线路",
            items = iptv.urlList,
            current = iptv.urlList.getOrNull(urlIdxProvider()) ?: "",
            onSelected = { url ->
                val index = iptv.urlList.indexOf(url)
                if (index >= 0) {
                    onUrlSelected(index)
                    close()
                }
            }
        )
    }

    private fun resetAutoClose() {
        cancelAutoClose()
        timeoutRunnable = Runnable { close() }.also {
            handler.postDelayed(it, 15000L)
        }
    }

    private fun cancelAutoClose() {
        timeoutRunnable?.let { handler.removeCallbacks(it) }
        timeoutRunnable = null
    }

    private fun close() {
        cancelAutoClose()
        visibility = View.GONE
        onClose()
    }

    override fun onDetachedFromWindow() {
        cancelAutoClose()
        super.onDetachedFromWindow()
    }
}
