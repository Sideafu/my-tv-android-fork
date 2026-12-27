package top.yogiczy.mytv.ui.screens.leanback.panel

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import top.yogiczy.mytv.data.entities.EpgList
import top.yogiczy.mytv.data.entities.EpgList.Companion.currentProgrammes
import top.yogiczy.mytv.data.entities.Iptv
import top.yogiczy.mytv.data.entities.IptvGroup
import top.yogiczy.mytv.data.entities.IptvGroupList
import top.yogiczy.mytv.data.entities.IptvGroupList.Companion.iptvIdx
import top.yogiczy.mytv.data.entities.IptvGroupList.Companion.iptvList
import top.yogiczy.mytv.data.entities.IptvList
import top.yogiczy.mytv.data.utils.Constants
import top.yogiczy.mytv.ui.screens.leanback.video.player.LeanbackVideoPlayer
import top.yogiczy.mytv.ui.utils.SP
import top.yogiczy.mytv.ui.view.SimpleTextAdapter
import top.yogiczy.mytv.ui.view.UiColors
import top.yogiczy.mytv.ui.view.UiMetrics
import top.yogiczy.mytv.ui.view.LeanbackInfoPanel
import top.yogiczy.mytv.ui.view.dp
import top.yogiczy.mytv.utils.humanizeMs
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

/**
 * 选台面板（普通/经典两种形态）
 */
class LeanbackPanelView(
    context: Context,
    private val metrics: UiMetrics,
    private val classic: Boolean,
    private val iptvGroupList: IptvGroupList,
    private val epgListProvider: () -> EpgList,
    private val currentIptvProvider: () -> Iptv,
    private val urlIdxProvider: () -> Int,
    private val metadataProvider: () -> LeanbackVideoPlayer.Metadata,
    private val showProgressProvider: () -> Boolean = { true },
    private val favoriteListVisibleProvider: () -> Boolean = { false },
    private val onFavoriteListVisibleChanged: (Boolean) -> Unit = {},
    private val onIptvSelected: (Iptv) -> Unit = {},
    private val onFavoriteToggle: (Iptv) -> Unit = {},
    private val onClose: () -> Unit = {},
) : FrameLayout(context) {
    private val handler = Handler(Looper.getMainLooper())
    private val dateFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val timeText = TextView(context).apply {
        setTextColor(UiColors.onSurface)
        textSize = 18f
        setPadding(metrics.dp(8f), metrics.dp(4f), metrics.dp(8f), metrics.dp(4f))
        background = GradientDrawable().apply {
            cornerRadius = metrics.dp(4f).toFloat()
            setColor(Color.argb(204, 0x1A, 0x1C, 0x1E))
        }
    }
    private val channelNoText = TextView(context).apply {
        setTextColor(Color.WHITE)
        textSize = 24f
        gravity = Gravity.END or Gravity.CENTER_VERTICAL
    }

    private val groupList = ListView(context).apply {
        setBackgroundColor(Color.TRANSPARENT)
        divider = null
        dividerHeight = 0
    }
    private val channelList = ListView(context).apply {
        setBackgroundColor(Color.TRANSPARENT)
        divider = null
        dividerHeight = 0
    }
    private val epgList = ListView(context).apply {
        setBackgroundColor(Color.TRANSPARENT)
        divider = null
        dividerHeight = 0
    }

    private val infoPanel = LeanbackInfoPanel(context, metrics)
    private val metadataText = TextView(context).apply {
        setTextColor(UiColors.onSurfaceVariant)
        textSize = 11f
        setPadding(metrics.dp(16f), metrics.dp(4f), metrics.dp(16f), 0)
    }
    private val hintText = TextView(context).apply {
        text = "向右查看节目单"
        setTextColor(UiColors.onSurfaceVariant)
        textSize = 13f
        gravity = Gravity.CENTER
    }

    private var selectedGroupIndex = 0
    private var groups: List<IptvGroup> = emptyList()
    private var channels: List<Iptv> = emptyList()
    private var timeoutRunnable: Runnable? = null

    init {
        setBackgroundColor(Color.argb(128, 0, 0, 0))
        isFocusable = true
        isFocusableInTouchMode = true
        addView(buildContent(), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        setOnClickListener { close() }
        setOnKeyListener { _, _, event ->
            if (event.action == KeyEvent.ACTION_DOWN) resetAutoClose()
            false
        }
        resetAutoClose()
    }

    private fun buildContent(): View {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(metrics.dp(24f), metrics.dp(12f), metrics.dp(24f), metrics.dp(12f))
        }

        val top = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
        }
        top.addView(channelNoText, LinearLayout.LayoutParams(0, metrics.dp(44f), 1f))
        top.addView(timeText, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        root.addView(top, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        val body = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
        }

        val groupWidth = metrics.dp(170f)
        val channelWidth = metrics.dp(220f)
        groupList.layoutParams = LinearLayout.LayoutParams(groupWidth, LinearLayout.LayoutParams.MATCH_PARENT)
        channelList.layoutParams = LinearLayout.LayoutParams(channelWidth, LinearLayout.LayoutParams.MATCH_PARENT)
        epgList.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)

        body.addView(groupList)
        body.addView(channelList)
        if (classic) {
            body.addView(epgList)
        } else {
            val right = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.BOTTOM
            }
            right.addView(hintText, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ))
            right.addView(epgList, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            ))
            body.addView(right, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        }

        root.addView(body, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            0,
            1f
        ))

        if (!classic) {
            root.addView(infoPanel, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = metrics.dp(6f) })
            root.addView(metadataText, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ))
        }

        return root
    }

    fun show() {
        visibility = View.VISIBLE
        refresh()
        resetAutoClose()
        channelList.post { channelList.requestFocus() }
    }

    fun hide() {
        visibility = View.GONE
        cancelAutoClose()
    }

    fun onUserAction() {
        if (visibility == View.VISIBLE) resetAutoClose()
    }

    fun refresh() {
        if (visibility != View.VISIBLE) return
        val current = currentIptvProvider()
        channelNoText.text = (iptvGroupList.iptvIdx(current) + 1).toString().padStart(2, '0')
        timeText.text = dateFormat.format(Date())

        val favoriteEnabled = SP.iptvChannelFavoriteEnable
        groups = buildList {
            addAll(iptvGroupList)
            if (favoriteEnabled) add(IptvGroup(name = "我的收藏", iptvList = IptvList()))
        }

        val currentGroupIdx = iptvGroupList.indexOfFirst { group ->
            group.iptvList.any { it == current }
        }
        selectedGroupIndex = when {
            favoriteListVisibleProvider() && favoriteEnabled -> groups.lastIndex
            currentGroupIdx >= 0 -> currentGroupIdx
            else -> 0
        }
        if (!favoriteEnabled && selectedGroupIndex == groups.lastIndex && groups.isNotEmpty()) {
            selectedGroupIndex = 0
        }

        val group = groups.getOrNull(selectedGroupIndex)
        channels = if (favoriteListVisibleProvider() && favoriteEnabled) {
            iptvGroupList.iptvList.filter { SP.iptvChannelFavoriteList.contains(it.channelName) }
        } else {
            group?.iptvList?.toList() ?: emptyList()
        }

        groupList.adapter = SimpleTextAdapter(context, groups.map { it.name }.toMutableList())
        groupList.setOnItemClickListener { _, _, position, _ ->
            selectedGroupIndex = position
            val selected = groups.getOrNull(position) ?: return@setOnItemClickListener
            val isFavorite = favoriteEnabled && position == groups.lastIndex
            onFavoriteListVisibleChanged(isFavorite)
            channels = if (isFavorite) {
                iptvGroupList.iptvList.filter { SP.iptvChannelFavoriteList.contains(it.channelName) }
            } else {
                selected.iptvList.toList()
            }
            bindChannels()
            resetAutoClose()
            channelList.post { channelList.requestFocus() }
        }

        bindChannels()
        bindInfo(current)
        bindEpg(current)

        channelNoText.text = (iptvGroupList.iptvIdx(current) + 1).toString().padStart(2, '0')
        metadataText.visibility = if (SP.debugShowVideoPlayerMetadata) View.VISIBLE else View.GONE
        if (SP.debugShowVideoPlayerMetadata) {
            val m = metadataProvider()
            metadataText.text = "视频 ${m.videoMimeType} ${m.videoWidth}x${m.videoHeight}  ${m.videoDecoder}\n" +
                    "音频 ${m.audioMimeType} ${m.audioChannels}ch ${m.audioSampleRate}Hz  ${m.audioDecoder}"
        }

        val groupPosition = selectedGroupIndex.coerceIn(0, max(0, groups.size - 1))
        groupList.setSelection(groupPosition)
        if (favoriteListVisibleProvider() != (favoriteEnabled && selectedGroupIndex == groups.lastIndex)) {
            // keep provider stable; view is refreshed by controller
        }
    }

    private fun bindChannels() {
        channelList.adapter = SimpleTextAdapter(context, channels.map { it.name }.toMutableList())
        channelList.setOnItemClickListener { _, _, position, _ ->
            val iptv = channels.getOrNull(position) ?: return@setOnItemClickListener
            onIptvSelected(iptv)
            resetAutoClose()
        }
        channelList.setOnItemLongClickListener { _, _, position, _ ->
            val iptv = channels.getOrNull(position) ?: return@setOnItemLongClickListener false
            onFavoriteToggle(iptv)
            resetAutoClose()
            true
        }
        val current = currentIptvProvider()
        val index = channels.indexOf(current)
        if (index >= 0) channelList.setSelection(max(0, index - 3))
    }

    private fun bindInfo(current: Iptv) {
        val currentProgrammes = epgListProvider().currentProgrammes(current)
        val subtitle = current.urlList.getOrNull(urlIdxProvider())
        val programme = currentProgrammes?.let { c ->
            buildString {
                c.now?.let { append("正在播放: ${it.title}") }
                c.next?.let {
                    if (isNotEmpty()) append("\n")
                    append("下一节目: ${it.title}")
                }
            }
        }
        val progress = if (showProgressProvider()) {
            currentProgrammes?.now?.let {
                val duration = it.endAt - it.startAt
                if (duration > 0) (System.currentTimeMillis() - it.startAt).toFloat() / duration else null
            }
        } else null
        infoPanel.bind(current.name, subtitle, programme, progress)
    }

    private fun bindEpg(current: Iptv) {
        val epg = epgListProvider().firstOrNull { it.channel == current.channelName }
        val rows = epg?.programmes?.map {
            val now = if (System.currentTimeMillis() in it.startAt..<it.endAt) "▶ " else "  "
            "$now${formatTime(it.startAt)} ${it.title}"
        } ?: emptyList()
        epgList.adapter = SimpleTextAdapter(context, rows.toMutableList())
        epgList.visibility = if (classic || rows.isNotEmpty()) View.VISIBLE else View.GONE
        hintText.visibility = if (!classic && rows.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun formatTime(timestamp: Long): String =
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(timestamp))

    private fun resetAutoClose() {
        cancelAutoClose()
        timeoutRunnable = Runnable { close() }.also {
            handler.postDelayed(it, Constants.UI_SCREEN_AUTO_CLOSE_DELAY)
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

    @Suppress("unused")
    private fun formatDuration(timeout: Long): String = timeout.humanizeMs()
}
