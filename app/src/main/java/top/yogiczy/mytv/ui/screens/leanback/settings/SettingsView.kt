package top.yogiczy.mytv.ui.screens.leanback.settings

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import top.yogiczy.mytv.data.repositories.epg.EpgRepository
import top.yogiczy.mytv.data.repositories.iptv.IptvRepository
import top.yogiczy.mytv.data.utils.Constants
import top.yogiczy.mytv.ui.utils.HttpServer
import top.yogiczy.mytv.ui.utils.SP
import top.yogiczy.mytv.ui.view.Dialogs
import top.yogiczy.mytv.ui.view.FocusableRowView
import top.yogiczy.mytv.ui.view.LeanbackToast
import top.yogiczy.mytv.ui.view.UiColors
import top.yogiczy.mytv.ui.view.UiMetrics
import top.yogiczy.mytv.ui.view.dp
import top.yogiczy.mytv.utils.Logger
import top.yogiczy.mytv.utils.humanizeMs
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Locale

enum class LeanbackSettingsCategories(val title: String) {
    ABOUT("关于"),
    APP("应用"),
    IPTV("直播源"),
    EPG("节目单"),
    UI("界面"),
    FAVORITE("收藏"),
    UPDATE("更新"),
    VIDEO_PLAYER("播放器"),
    HTTP("网络"),
    DEBUG("调试"),
    LOG("日志"),
    MORE("更多设置"),
}

private data class SettingsRow(
    val title: String,
    val supporting: String? = null,
    val trailing: String? = null,
    val locked: Boolean = false,
    val remote: Boolean = false,
    val action: (() -> Unit)? = null,
    val longAction: (() -> Unit)? = null,
)

/**
 * 设置页（View 实现）：左侧分类、右侧设置项
 */
class LeanbackSettingsView(
    context: Context,
    private val metrics: UiMetrics,
    private val updateInfoProvider: () -> Pair<String, Boolean> = { "0.0.0" to false },
    private val onOpenUpdate: () -> Unit = {},
    private val onClose: () -> Unit = {},
) : FrameLayout(context) {
    private val categoryList = ListView(context).apply {
        setBackgroundColor(UiColors.surface)
        divider = null
        dividerHeight = 0
        isFocusable = true
    }
    private val contentList = ListView(context).apply {
        setBackgroundColor(UiColors.surface)
        divider = null
        dividerHeight = 0
        isFocusable = true
    }
    private var focusedCategory = LeanbackSettingsCategories.ABOUT
    private var rows: List<SettingsRow> = emptyList()
    private var selectedRowIndex = 0
    private var selectLongPressed = false

    private val categoryAdapter = object : BaseAdapter() {
        private val categories = LeanbackSettingsCategories.entries
        override fun getCount(): Int = categories.size
        override fun getItem(position: Int): Any = categories[position]
        override fun getItemId(position: Int): Long = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val category = categories[position]
            val view = (convertView as? FocusableRowView) ?: FocusableRowView(context, metrics).apply {
                asListRow()
                minimumHeight = metrics.dp(48f)
            }
            view.bind(
                title = category.title,
                supporting = null,
                trailing = null,
                remoteConfig = false,
                locked = false,
                onSelected = null,
                onLongSelected = null,
            )
            view.isSelected = category == focusedCategory
            return view
        }
    }

    private val contentAdapter = object : BaseAdapter() {
        override fun getCount(): Int = rows.size
        override fun getItem(position: Int): Any = rows[position]
        override fun getItemId(position: Int): Long = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val row = rows[position]
            val view = (convertView as? FocusableRowView) ?: FocusableRowView(context, metrics).apply {
                asListRow()
                // ListView 行使用自身可聚焦节点时交给 ListView 统一导航
            }
            view.bind(
                title = row.title,
                supporting = row.supporting,
                trailing = row.trailing,
                locked = row.locked,
                remoteConfig = row.remote,
                onSelected = null,
                onLongSelected = null,
            )
            return view
        }
    }

    init {
        setBackgroundColor(UiColors.surface)
        isFocusable = true
        isFocusableInTouchMode = true

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(metrics.dp(24f), metrics.dp(20f), metrics.dp(24f), metrics.dp(12f))
        }
        root.addView(categoryList, LinearLayout.LayoutParams(metrics.dp(200f), LinearLayout.LayoutParams.MATCH_PARENT))
        root.addView(View(context).apply {
            layoutParams = LinearLayout.LayoutParams(metrics.dp(40f), LinearLayout.LayoutParams.MATCH_PARENT)
        })
        root.addView(contentList, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        addView(root, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        categoryList.adapter = categoryAdapter
        contentList.adapter = contentAdapter
        categoryList.setOnItemClickListener { _, _, position, _ ->
            val category = LeanbackSettingsCategories.entries[position]
            if (category != focusedCategory) {
                focusedCategory = category
                categoryAdapter.notifyDataSetChanged()
                rebuildContent(0)
            }
            contentList.requestFocus()
            contentList.post { contentList.requestFocus() }
        }
        categoryList.setOnItemSelectedListener(object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val category = LeanbackSettingsCategories.entries.getOrNull(position) ?: return
                if (category != focusedCategory) {
                    focusedCategory = category
                    categoryAdapter.notifyDataSetChanged()
                    rebuildContent(0)
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        })
        contentList.setOnItemClickListener { _, _, position, _ ->
            val row = rows.getOrNull(position) ?: return@setOnItemClickListener
            selectedRowIndex = position
            if (row.action != null) {
                row.action.invoke()
            } else if (row.remote) {
                Dialogs.showQr(context, HttpServer.serverUrl, "扫码前往设置页面")
            }
        }
        contentList.setOnItemLongClickListener { _, _, position, _ ->
            val row = rows.getOrNull(position) ?: return@setOnItemLongClickListener false
            selectedRowIndex = position
            row.longAction?.invoke()
            row.longAction != null
        }

        categoryList.setOnKeyListener { _, keyCode, event ->
            if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT && event.action == KeyEvent.ACTION_UP) {
                contentList.requestFocus()
                true
            } else false
        }
        contentList.setOnKeyListener { _, keyCode, event ->
            val isSelect = keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                keyCode == KeyEvent.KEYCODE_ENTER ||
                keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
            if (isSelect) {
                if (event.action == KeyEvent.ACTION_UP && selectLongPressed) {
                    selectLongPressed = false
                    return@setOnKeyListener true
                }
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 1) {
                    val row = rows.getOrNull(contentList.selectedItemPosition)
                    if (row?.longAction != null) {
                        selectedRowIndex = contentList.selectedItemPosition
                        selectLongPressed = true
                        row.longAction.invoke()
                        return@setOnKeyListener true
                    }
                }
            } else if (event.action == KeyEvent.ACTION_DOWN) {
                selectLongPressed = false
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT && event.action == KeyEvent.ACTION_UP) {
                categoryList.requestFocus()
                true
            } else false
        }
        // 返回键由根视图处理
        rebuildContent(0)
    }

    fun requestInitialFocus() {
        categoryList.post { categoryList.requestFocus() }
    }

    /** 重新进入设置页时刷新当前分类，避免显示旧的配置/更新状态。 */
    fun refreshOnShow() {
        rebuildContent(contentList.selectedItemPosition.coerceAtLeast(0))
    }

    /** 返回 true 表示已消费 */
    fun handleBack(): Boolean {
        if (contentList.hasFocus()) {
            categoryList.requestFocus()
            return true
        }
        return false
    }

    private fun rebuildContent(preserveSelection: Int) {
        rows = buildRows()
        contentAdapter.notifyDataSetChanged()
        selectedRowIndex = preserveSelection.coerceIn(0, (rows.size - 1).coerceAtLeast(0))
        contentList.post { contentList.setSelection(selectedRowIndex) }
    }

    private fun showQr(text: String, description: String? = null) {
        Dialogs.showQr(context, text, description)
    }

    private fun rebuildAfterAction() {
        val selection = contentList.selectedItemPosition.coerceAtLeast(0)
        // 延迟到点击事件结束后重建，保留当前焦点行
        contentList.post {
            rebuildContent(selection)
            contentList.requestFocus()
            contentList.post { contentList.setSelection(selection) }
        }
    }

    private fun buildRows(): List<SettingsRow> {
        val result = mutableListOf<SettingsRow>()
        fun add(row: SettingsRow) = result.add(row)

        when (focusedCategory) {
            LeanbackSettingsCategories.ABOUT -> {
                val versionName = try {
                    context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
                } catch (_: Throwable) {
                    ""
                }
                add(SettingsRow("应用名称", trailing = Constants.APP_TITLE))
                add(SettingsRow("应用版本", trailing = versionName))
                add(SettingsRow(
                    title = "代码仓库",
                    trailing = Constants.APP_REPO,
                    action = { showQr(Constants.APP_REPO, "扫码前往代码仓库") },
                ))
            }

            LeanbackSettingsCategories.APP -> {
                add(SettingsRow(
                    title = "开机自启",
                    supporting = "请确保当前设备支持该功能",
                    trailing = if (SP.appBootLaunch) "开" else "关",
                    action = {
                        SP.appBootLaunch = !SP.appBootLaunch
                        rebuildAfterAction()
                    },
                ))
                add(SettingsRow(
                    title = "显示模式",
                    supporting = "短按切换应用显示模式",
                    trailing = when (SP.appDeviceDisplayType) {
                        SP.AppDeviceDisplayType.LEANBACK -> "TV"
                        SP.AppDeviceDisplayType.PAD -> "Pad"
                        SP.AppDeviceDisplayType.MOBILE -> "手机"
                    },
                    action = {
                        LeanbackToast.show("暂未开放")
                    },
                ))
                val (latestVersion, updateAvailable) = updateInfoProvider()
                add(SettingsRow(
                    title = "应用更新",
                    supporting = "最新版本：v$latestVersion",
                    trailing = if (updateAvailable) "发现新版本" else "无更新",
                    action = {
                        if (updateAvailable) onOpenUpdate()
                    },
                ))
            }

            LeanbackSettingsCategories.IPTV -> {
                add(SettingsRow(
                    title = "数字选台",
                    supporting = "通过数字选择频道",
                    trailing = if (SP.iptvChannelNoSelectEnable) "开" else "关",
                    action = {
                        SP.iptvChannelNoSelectEnable = !SP.iptvChannelNoSelectEnable
                        rebuildAfterAction()
                    },
                ))
                add(SettingsRow(
                    title = "换台反转",
                    supporting = if (SP.iptvChannelChangeFlip) "方向键上：下一个频道；方向键下：上一个频道"
                    else "方向键上：上一个频道；方向键下：下一个频道",
                    trailing = if (SP.iptvChannelChangeFlip) "开" else "关",
                    action = {
                        SP.iptvChannelChangeFlip = !SP.iptvChannelChangeFlip
                        rebuildAfterAction()
                    },
                ))
                add(SettingsRow(
                    title = "直播源精简",
                    supporting = if (SP.iptvSourceSimplify) "显示精简直播源(仅央视、地方卫视)" else "显示完整直播源",
                    trailing = if (SP.iptvSourceSimplify) "开" else "关",
                    action = {
                        SP.iptvSourceSimplify = !SP.iptvSourceSimplify
                        rebuildAfterAction()
                    },
                ))
                add(SettingsRow(
                    title = "直播源缓存时间",
                    supporting = "短按增加1小时，长按设为0小时",
                    trailing = SP.iptvSourceCacheTime.humanizeMs(),
                    action = {
                        SP.iptvSourceCacheTime = (SP.iptvSourceCacheTime + 60L * 60 * 1000) % (24L * 60 * 60 * 1000)
                        rebuildAfterAction()
                    },
                    longAction = {
                        SP.iptvSourceCacheTime = 0
                        rebuildAfterAction()
                    },
                ))
                add(SettingsRow(
                    title = "自定义直播源",
                    supporting = if (SP.iptvSourceUrl != Constants.IPTV_SOURCE_URL) SP.iptvSourceUrl else null,
                    trailing = if (SP.iptvSourceUrl != Constants.IPTV_SOURCE_URL) "已启用" else "未启用",
                    remote = true,
                    action = { showIptvSourceHistory() },
                ))
                add(SettingsRow(
                    title = "清除缓存",
                    supporting = "短按清除直播源缓存文件、可播放域名列表",
                    action = {
                        SP.iptvPlayableHostList = emptySet()
                        IptvRepository().clearCache()
                        LeanbackToast.show("清除缓存成功")
                    },
                ))
            }

            LeanbackSettingsCategories.EPG -> {
                add(SettingsRow(
                    title = "节目单启用",
                    supporting = "首次加载时可能会有跳帧风险",
                    trailing = if (SP.epgEnable) "开" else "关",
                    action = {
                        SP.epgEnable = !SP.epgEnable
                        rebuildAfterAction()
                    },
                ))
                add(SettingsRow(
                    title = "节目单刷新时间阈值",
                    supporting = "短按增加1小时，长按设为0小时；时间不到${SP.epgRefreshTimeThreshold}:00节目单将不会刷新",
                    trailing = "${SP.epgRefreshTimeThreshold}小时",
                    action = {
                        SP.epgRefreshTimeThreshold = (SP.epgRefreshTimeThreshold + 1) % 12
                        rebuildAfterAction()
                    },
                    longAction = {
                        SP.epgRefreshTimeThreshold = 0
                        rebuildAfterAction()
                    },
                ))
                add(SettingsRow(
                    title = "自定义节目单",
                    supporting = if (SP.epgXmlUrl != Constants.EPG_XML_URL) SP.epgXmlUrl else null,
                    trailing = if (SP.epgXmlUrl != Constants.EPG_XML_URL) "已启用" else "未启用",
                    remote = true,
                    action = { showEpgSourceHistory() },
                ))
                add(SettingsRow(
                    title = "清除缓存",
                    supporting = "短按清除节目单缓存文件",
                    action = {
                        EpgRepository().clearCache()
                        LeanbackToast.show("清除缓存成功")
                    },
                ))
            }

            LeanbackSettingsCategories.UI -> {
                val rangeSeconds = Constants.UI_TIME_SHOW_RANGE / 1000
                val timeModes = SP.UiTimeShowMode.entries
                add(SettingsRow(
                    title = "节目进度",
                    supporting = "在频道项底部显示当前节目进度条",
                    trailing = if (SP.uiShowEpgProgrammeProgress) "开" else "关",
                    action = {
                        SP.uiShowEpgProgrammeProgress = !SP.uiShowEpgProgrammeProgress
                        rebuildAfterAction()
                    },
                ))
                add(SettingsRow(
                    title = "经典选台界面",
                    supporting = "将选台界面替换为经典三段式结构",
                    trailing = if (SP.uiUseClassicPanelScreen) "开" else "关",
                    action = {
                        SP.uiUseClassicPanelScreen = !SP.uiUseClassicPanelScreen
                        rebuildAfterAction()
                    },
                ))
                add(SettingsRow(
                    title = "时间显示",
                    supporting = when (SP.uiTimeShowMode) {
                        SP.UiTimeShowMode.HIDDEN -> "不显示时间"
                        SP.UiTimeShowMode.ALWAYS -> "总是显示时间"
                        SP.UiTimeShowMode.EVERY_HOUR -> "整点前后${rangeSeconds}s显示时间"
                        SP.UiTimeShowMode.HALF_HOUR -> "半点前后${rangeSeconds}s显示时间"
                    },
                    trailing = when (SP.uiTimeShowMode) {
                        SP.UiTimeShowMode.HIDDEN -> "隐藏"
                        SP.UiTimeShowMode.ALWAYS -> "常显"
                        SP.UiTimeShowMode.EVERY_HOUR -> "整点"
                        SP.UiTimeShowMode.HALF_HOUR -> "半点"
                    },
                    action = {
                        SP.uiTimeShowMode = timeModes[(timeModes.indexOf(SP.uiTimeShowMode) + 1) % timeModes.size]
                        rebuildAfterAction()
                    },
                ))
                add(SettingsRow(
                    title = "画中画模式",
                    trailing = if (SP.uiPipMode) "开" else "关",
                    action = {
                        SP.uiPipMode = !SP.uiPipMode
                        rebuildAfterAction()
                    },
                ))
                add(SettingsRow(
                    title = "超时自动关闭界面",
                    supporting = "影响选台界面，快捷操作界面",
                    trailing = Constants.UI_SCREEN_AUTO_CLOSE_DELAY.humanizeMs(),
                    locked = true,
                ))
                add(SettingsRow(
                    title = "界面整体缩放比例",
                    supporting = "短按切换缩放比例，长按恢复默认；部分界面受影响",
                    trailing = "×${DecimalFormat("#.#").format(SP.uiDensityScaleRatio)}",
                    action = {
                        SP.uiDensityScaleRatio = if (SP.uiDensityScaleRatio >= 2f) 1f
                        else (SP.uiDensityScaleRatio + 0.1f).coerceIn(1f, 2f)
                        rebuildAfterAction()
                    },
                    longAction = {
                        SP.uiDensityScaleRatio = 1f
                        rebuildAfterAction()
                    },
                ))
                add(SettingsRow(
                    title = "界面字体缩放比例",
                    supporting = "短按切换缩放比例，长按恢复默认；部分界面受影响",
                    trailing = "×${DecimalFormat("#.#").format(SP.uiFontScaleRatio)}",
                    action = {
                        SP.uiFontScaleRatio = if (SP.uiFontScaleRatio >= 2f) 1f
                        else (SP.uiFontScaleRatio + 0.1f).coerceIn(1f, 2f)
                        rebuildAfterAction()
                    },
                    longAction = {
                        SP.uiFontScaleRatio = 1f
                        rebuildAfterAction()
                    },
                ))
            }

            LeanbackSettingsCategories.FAVORITE -> {
                add(SettingsRow(
                    title = "收藏启用",
                    trailing = if (SP.iptvChannelFavoriteEnable) "开" else "关",
                    action = {
                        SP.iptvChannelFavoriteEnable = !SP.iptvChannelFavoriteEnable
                        if (!SP.iptvChannelFavoriteEnable) {
                            SP.iptvChannelFavoriteListVisible = false
                        }
                        rebuildAfterAction()
                    },
                ))
                add(SettingsRow(
                    title = "当前已收藏",
                    supporting = "包括不存在直播源中的频道",
                    trailing = "${SP.iptvChannelFavoriteList.size}个频道",
                ))
                add(SettingsRow(
                    title = "清空全部收藏",
                    supporting = "短按立即清空全部收藏",
                    action = {
                        SP.iptvChannelFavoriteList = emptySet()
                        SP.iptvChannelFavoriteListVisible = false
                        rebuildAfterAction()
                    },
                ))
            }

            LeanbackSettingsCategories.UPDATE -> {
                add(SettingsRow(
                    title = "更新强提醒",
                    supporting = if (SP.updateForceRemind) "检测到新版本时会弹窗提醒"
                    else "检测到新版本时仅在左上角提示",
                    trailing = if (SP.updateForceRemind) "开" else "关",
                    action = {
                        SP.updateForceRemind = !SP.updateForceRemind
                        rebuildAfterAction()
                    },
                ))
            }

            LeanbackSettingsCategories.VIDEO_PLAYER -> {
                val ratios = SP.VideoPlayerAspectRatio.entries
                add(SettingsRow(
                    title = "全局画面比例",
                    trailing = when (SP.videoPlayerAspectRatio) {
                        SP.VideoPlayerAspectRatio.ORIGINAL -> "原始"
                        SP.VideoPlayerAspectRatio.SIXTEEN_NINE -> "16:9"
                        SP.VideoPlayerAspectRatio.FOUR_THREE -> "4:3"
                        SP.VideoPlayerAspectRatio.AUTO -> "自动拉伸"
                    },
                    action = {
                        SP.videoPlayerAspectRatio =
                            ratios[(ratios.indexOf(SP.videoPlayerAspectRatio) + 1) % ratios.size]
                        rebuildAfterAction()
                    },
                ))
                add(SettingsRow(
                    title = "播放器加载超时",
                    supporting = "影响超时换源、断线重连",
                    trailing = SP.videoPlayerLoadTimeout.humanizeMs(),
                    action = {
                        SP.videoPlayerLoadTimeout = if (SP.videoPlayerLoadTimeout >= 30000L) 5000L
                        else (SP.videoPlayerLoadTimeout + 5000L).coerceAtMost(30000L)
                        rebuildAfterAction()
                    },
                ))
                add(SettingsRow(
                    title = "播放器自定义UA",
                    supporting = SP.videoPlayerUserAgent,
                    remote = true,
                    action = { showQr(HttpServer.serverUrl, "扫码前往设置页面") },
                ))
            }

            LeanbackSettingsCategories.HTTP -> {
                add(SettingsRow(
                    title = "HTTP请求重试次数",
                    supporting = "影响直播源、节目单数据获取",
                    trailing = Constants.HTTP_RETRY_COUNT.toString(),
                    locked = true,
                ))
                add(SettingsRow(
                    title = "HTTP请求重试间隔时间",
                    supporting = "影响直播源、节目单数据获取",
                    trailing = Constants.HTTP_RETRY_INTERVAL.humanizeMs(),
                    locked = true,
                ))
            }

            LeanbackSettingsCategories.DEBUG -> {
                add(SettingsRow(
                    title = "显示FPS",
                    supporting = "在屏幕左上角显示fps和柱状图",
                    trailing = if (SP.debugShowFps) "开" else "关",
                    action = {
                        SP.debugShowFps = !SP.debugShowFps
                        rebuildAfterAction()
                    },
                ))
                add(SettingsRow(
                    title = "显示播放器信息",
                    supporting = "显示播放器详细信息（编码、解码器、采样率等）",
                    trailing = if (SP.debugShowVideoPlayerMetadata) "开" else "关",
                    action = {
                        SP.debugShowVideoPlayerMetadata = !SP.debugShowVideoPlayerMetadata
                        rebuildAfterAction()
                    },
                ))
            }

            LeanbackSettingsCategories.LOG -> {
                val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
                Logger.history.sortedByDescending { it.time }.forEach {
                    add(SettingsRow(
                        title = "${it.level.name.first()} ${it.tag}",
                        supporting = it.message,
                        trailing = timeFormat.format(it.time),
                    ))
                }
            }

            LeanbackSettingsCategories.MORE -> {
                add(SettingsRow(
                    title = "设置页面",
                    trailing = HttpServer.serverUrl,
                ))
                add(SettingsRow(
                    title = "扫码前往设置页面",
                    supporting = "使用手机扫码打开设置页面",
                    action = { showQr(HttpServer.serverUrl, "扫码前往设置页面") },
                ))
            }
        }
        return result
    }

    private fun showIptvSourceHistory() {
        val sources = listOf(Constants.IPTV_SOURCE_URL) +
                SP.iptvSourceUrlHistoryList.filter { it != Constants.IPTV_SOURCE_URL }
        Dialogs.showHistory(
            context = context,
            title = "历史直播源",
            items = sources,
            current = SP.iptvSourceUrl,
            label = { if (it == Constants.IPTV_SOURCE_URL) "默认直播源（网络需要支持ipv6）" else it },
            onSelected = { source ->
                if (SP.iptvSourceUrl != source) {
                    SP.iptvSourceUrl = source
                    IptvRepository().clearCache()
                }
                rebuildAfterAction()
            },
            onDeleted = { source ->
                SP.iptvSourceUrlHistoryList -= source
            },
            onAdd = { showQr(HttpServer.serverUrl, "扫码前往设置页面") },
        )
    }

    private fun showEpgSourceHistory() {
        val sources = listOf(Constants.EPG_XML_URL) +
                SP.epgXmlUrlHistoryList.filter { it != Constants.EPG_XML_URL }
        Dialogs.showHistory(
            context = context,
            title = "历史节目单",
            items = sources,
            current = SP.epgXmlUrl,
            label = { if (it == Constants.EPG_XML_URL) "默认节目单" else it },
            onSelected = { source ->
                if (SP.epgXmlUrl != source) {
                    SP.epgXmlUrl = source
                    EpgRepository().clearCache()
                }
                rebuildAfterAction()
            },
            onDeleted = { source ->
                SP.epgXmlUrlHistoryList -= source
            },
            onAdd = { showQr(HttpServer.serverUrl, "扫码前往设置页面") },
        )
    }
}
