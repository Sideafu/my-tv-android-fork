package top.yogiczy.mytv.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.GestureDetector
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import top.yogiczy.mytv.AppGlobal
import top.yogiczy.mytv.data.entities.EpgList
import top.yogiczy.mytv.data.entities.EpgList.Companion.currentProgrammes
import top.yogiczy.mytv.data.entities.Iptv
import top.yogiczy.mytv.data.entities.IptvGroupList
import top.yogiczy.mytv.data.entities.IptvGroupList.Companion.iptvIdx
import top.yogiczy.mytv.ui.screens.leanback.main.LeanbackMainContentState
import top.yogiczy.mytv.ui.screens.leanback.main.LeanbackMainController
import top.yogiczy.mytv.ui.screens.leanback.main.LeanbackMainUiState
import top.yogiczy.mytv.ui.screens.leanback.panel.LeanbackChannelNoView
import top.yogiczy.mytv.ui.screens.leanback.panel.LeanbackDateTimeView
import top.yogiczy.mytv.ui.screens.leanback.panel.LeanbackPanelView
import top.yogiczy.mytv.ui.screens.leanback.panel.LeanbackTempPanelView
import top.yogiczy.mytv.ui.screens.leanback.quickpanel.LeanbackQuickPanelView
import top.yogiczy.mytv.ui.screens.leanback.settings.LeanbackSettingsView
import top.yogiczy.mytv.ui.screens.leanback.update.LeanbackUpdateController
import top.yogiczy.mytv.ui.screens.leanback.update.components.LeanbackUpdateDialogView
import top.yogiczy.mytv.ui.screens.leanback.video.LeanbackVideoPlayerState
import top.yogiczy.mytv.ui.screens.leanback.video.LeanbackVideoView
import top.yogiczy.mytv.ui.screens.leanback.video.player.LeanbackVideoPlayer
import top.yogiczy.mytv.ui.utils.HttpServer
import top.yogiczy.mytv.ui.utils.SP
import top.yogiczy.mytv.ui.view.LeanbackFpsView
import top.yogiczy.mytv.ui.view.LeanbackKey
import top.yogiczy.mytv.ui.view.LeanbackToast
import top.yogiczy.mytv.ui.view.LeanbackToastOverlay
import top.yogiczy.mytv.ui.view.QrCode
import top.yogiczy.mytv.ui.view.UiColors
import top.yogiczy.mytv.ui.view.UiMetrics
import top.yogiczy.mytv.ui.view.dp
import kotlin.math.abs

/**
 * 主界面根视图：视频、信息面板、设置、更新、Toast 与输入分发。
 */
class LeanbackAppView(
    context: Context,
    private val onExit: () -> Unit,
) : FrameLayout(context) {
    private val metrics = UiMetrics(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val handler = Handler(Looper.getMainLooper())
    private val contentLayer = FrameLayout(context)
    private val topLayer = FrameLayout(context)
    private var touchDownX = 0f
    private var touchDownY = 0f
    private var touchDownTime = 0L

    private val dateTimeView = LeanbackDateTimeView(context, metrics)
    private val channelNoView = LeanbackChannelNoView(context, metrics) { no ->
        contentState?.changeCurrentIptvToChannelNo(no)
        render()
    }
    private val tempPanelView = LeanbackTempPanelView(context, metrics)
    private val fpsView = LeanbackFpsView(context)
    private val toastOverlay = LeanbackToastOverlay(context)

    private val loadingTitle = TextView(context).apply {
        textSize = 20f
        setTextColor(UiColors.onBackground)
    }
    private val loadingMessage = TextView(context).apply {
        textSize = 14f
        setTextColor(UiColors.onSurfaceVariant)
        visibility = View.GONE
    }
    private val loadingText = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        addView(loadingTitle)
        addView(loadingMessage)
    }
    private val loadingQr = ImageView(context).apply {
        setBackgroundColor(Color.WHITE)
        setPadding(context.dp(6f), context.dp(6f), context.dp(6f), context.dp(6f))
        scaleType = ImageView.ScaleType.FIT_CENTER
        visibility = View.GONE
    }
    private val loadingView = FrameLayout(context).apply {
        setBackgroundColor(UiColors.background)
        addView(loadingText, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.BOTTOM or Gravity.START
            leftMargin = context.dp(32f)
            bottomMargin = context.dp(12f)
        })
        addView(loadingQr, LayoutParams(context.dp(100f), context.dp(100f)).apply {
            gravity = Gravity.BOTTOM or Gravity.END
            rightMargin = context.dp(32f)
            bottomMargin = context.dp(12f)
        })
    }

    private var controller: LeanbackMainController? = null
    private var updateController: LeanbackUpdateController? = null
    private var contentState: LeanbackMainContentState? = null
    private var contentGroup: IptvGroupList? = null
    private var videoState: LeanbackVideoPlayerState? = null
    private var videoView: LeanbackVideoView? = null
    private var normalPanel: LeanbackPanelView? = null
    private var classicPanel: LeanbackPanelView? = null
    private var quickPanel: LeanbackQuickPanelView? = null
    private var settingsView: LeanbackSettingsView? = null
    private var updateDialogView: LeanbackUpdateDialogView? = null

    private var uiState: LeanbackMainUiState = LeanbackMainUiState.Loading()
    private var loadingSettingsVisible = false
    private var settingsWasVisible = false
    private var lastBackTime = 0L
    private var suppressSelectUp = false
    private var longTriggered = false
    private var selectLongTriggered = false

    private val focusRunnable = object : Runnable {
        override fun run() {
            val cs = contentState
            if (cs != null &&
                uiState is LeanbackMainUiState.Ready &&
                !cs.isPanelVisible &&
                !cs.isSettingsVisible &&
                !cs.isQuickPanelVisible &&
                !loadingSettingsVisible &&
                updateDialogView?.isShowing != true
            ) {
                if (!contentLayer.hasFocus()) {
                    contentLayer.requestFocus()
                }
                if (!contentLayer.hasFocus() && !hasFocus()) {
                    requestFocus()
                }
            }
            handler.postDelayed(this, 100L)
        }
    }

    private val gestureDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean = true

        override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
            contentState?.isPanelVisible = true
            return true
        }

        override fun onLongPress(e: MotionEvent) {
            contentState?.isQuickPanelVisible = true
        }

        override fun onDoubleTap(e: MotionEvent): Boolean {
            contentState?.isQuickPanelVisible = true
            return true
        }

    })

    init {
        setBackgroundColor(UiColors.background)
        isFocusable = true
        isFocusableInTouchMode = true
        contentLayer.isFocusable = true
        contentLayer.isFocusableInTouchMode = true
        contentLayer.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        topLayer.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        addView(contentLayer)
        addView(topLayer)

        contentLayer.addView(dateTimeView, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.TOP or Gravity.END
            topMargin = metrics.dp(12f)
            rightMargin = metrics.dp(24f)
        })
        contentLayer.addView(channelNoView, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.TOP or Gravity.END
            topMargin = metrics.dp(12f)
            rightMargin = metrics.dp(24f)
        })
        contentLayer.addView(tempPanelView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        topLayer.addView(loadingView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        val settings = LeanbackSettingsView(
            context,
            metrics,
            updateInfoProvider = {
                (updateController?.latestRelease?.version ?: "0.0.0") to
                        (updateController?.isUpdateAvailable ?: false)
            },
            onOpenUpdate = { updateController?.openDialog() },
        ).apply { visibility = View.GONE }
        settingsView = settings
        topLayer.addView(settings, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        topLayer.addView(fpsView, LayoutParams(context.dp(160f), context.dp(64f)).apply {
            gravity = Gravity.TOP or Gravity.START
            leftMargin = context.dp(8f)
            topMargin = context.dp(8f)
        })
        fpsView.visibility = View.GONE

        val dialog = LeanbackUpdateDialogView(
            context,
            metrics,
            onUpdate = {
                updateController?.dismissDialog()
                updateController?.downloadAndUpdate()
            },
            onDismiss = { updateController?.dismissDialog() },
        ).apply { visibility = View.GONE }
        updateDialogView = dialog
        topLayer.addView(dialog, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        topLayer.addView(toastOverlay, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        LeanbackToast.instance = toastOverlay

        loadingTitle.text = "加载中..."
        loadingView.visibility = View.VISIBLE
        contentLayer.visibility = View.GONE

        updateController = LeanbackUpdateController(context, scope) { render() }
        updateController?.startAutoCheck()
        controller = LeanbackMainController(context, scope) { state -> onMainState(state) }

        handler.postDelayed(focusRunnable, 100L)
    }

    private fun onMainState(state: LeanbackMainUiState) {
        uiState = state
        if (state is LeanbackMainUiState.Ready) {
            loadingSettingsVisible = false
            if (contentState == null || contentGroup !== state.iptvGroupList) {
                startContent(state.iptvGroupList)
            }
        }
        render()
    }

    private fun startContent(group: IptvGroupList) {
        // 释放旧内容（正常只会执行一次）
        videoView?.let { contentLayer.removeView(it); it.release() }
        normalPanel?.let { contentLayer.removeView(it); it.hide() }
        classicPanel?.let { contentLayer.removeView(it); it.hide() }
        quickPanel?.let { contentLayer.removeView(it); it.hide() }
        contentState = null
        contentGroup = group

        val state = LeanbackVideoPlayerState(
            context = context,
            coroutineScope = scope,
            defaultAspectRatioProvider = { defaultAspectRatio() },
            onChanged = { render() },
        )
        videoState = state
        val view = LeanbackVideoView(context, state, { SP.debugShowVideoPlayerMetadata })
        view.initialize()
        videoView = view
        contentLayer.addView(view, 0, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        val cs = LeanbackMainContentState(scope, state, group)
        cs.onChanged = { render() }
        contentState = cs

        createPanels(group)
        dateTimeView.start()
        handler.post(focusRunnable)
    }

    private fun defaultAspectRatio(): Float? {
        return when (SP.videoPlayerAspectRatio) {
            SP.VideoPlayerAspectRatio.ORIGINAL -> null
            SP.VideoPlayerAspectRatio.SIXTEEN_NINE -> 16f / 9f
            SP.VideoPlayerAspectRatio.FOUR_THREE -> 4f / 3f
            SP.VideoPlayerAspectRatio.AUTO -> {
                val h = resources.configuration.screenHeightDp
                val w = resources.configuration.screenWidthDp
                if (w > 0) h.toFloat() / w.toFloat() else null
            }
        }
    }

    private fun createPanels(group: IptvGroupList) {
        val metadataProvider = { videoState?.metadata ?: LeanbackVideoPlayer.Metadata() }
        val epgProvider = { currentEpgList() }

        val normal = LeanbackPanelView(
            context = context,
            metrics = metrics,
            classic = false,
            iptvGroupList = group,
            epgListProvider = epgProvider,
            currentIptvProvider = { contentState?.currentIptv ?: Iptv() },
            urlIdxProvider = { contentState?.currentIptvUrlIdx ?: 0 },
            metadataProvider = metadataProvider,
            showProgressProvider = { SP.uiShowEpgProgrammeProgress },
            favoriteListVisibleProvider = { SP.iptvChannelFavoriteListVisible },
            onFavoriteListVisibleChanged = { SP.iptvChannelFavoriteListVisible = it },
            onIptvSelected = { contentState?.changeCurrentIptv(it) },
            onFavoriteToggle = { toggleFavorite(it) },
            onClose = { contentState?.isPanelVisible = false },
        )
        normal.visibility = View.GONE
        normal.hide()
        normalPanel = normal
        contentLayer.addView(normal, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        val classic = LeanbackPanelView(
            context = context,
            metrics = metrics,
            classic = true,
            iptvGroupList = group,
            epgListProvider = epgProvider,
            currentIptvProvider = { contentState?.currentIptv ?: Iptv() },
            urlIdxProvider = { contentState?.currentIptvUrlIdx ?: 0 },
            metadataProvider = metadataProvider,
            showProgressProvider = { SP.uiShowEpgProgrammeProgress },
            favoriteListVisibleProvider = { SP.iptvChannelFavoriteListVisible },
            onFavoriteListVisibleChanged = { SP.iptvChannelFavoriteListVisible = it },
            onIptvSelected = { contentState?.changeCurrentIptv(it) },
            onFavoriteToggle = { toggleFavorite(it) },
            onClose = { contentState?.isPanelVisible = false },
        )
        classic.visibility = View.GONE
        classic.hide()
        classicPanel = classic
        contentLayer.addView(classic, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        val quick = LeanbackQuickPanelView(
            context = context,
            metrics = metrics,
            epgListProvider = epgProvider,
            currentIptvProvider = { contentState?.currentIptv ?: Iptv() },
            urlIdxProvider = { contentState?.currentIptvUrlIdx ?: 0 },
            metadataProvider = metadataProvider,
            aspectRatioProvider = { videoState?.aspectRatio ?: 16f / 9f },
            onUrlSelected = { idx ->
                val current = contentState?.currentIptv ?: return@LeanbackQuickPanelView
                contentState?.changeCurrentIptv(current, idx)
            },
            onClearCache = { clearCache() },
            onAspectRatio = { cycleAspectRatio() },
            onMoreSettings = { contentState?.isSettingsVisible = true },
            onClose = { contentState?.isQuickPanelVisible = false },
        )
        quick.visibility = View.GONE
        quick.hide()
        quickPanel = quick
        contentLayer.addView(quick, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    private fun currentEpgList(): EpgList =
        (uiState as? LeanbackMainUiState.Ready)?.epgList ?: EpgList()

    private fun toggleFavorite(iptv: Iptv) {
        if (!SP.iptvChannelFavoriteEnable) return
        val key = iptv.channelName
        if (SP.iptvChannelFavoriteList.contains(key)) {
            SP.iptvChannelFavoriteList -= key
            LeanbackToast.show("取消收藏: ${iptv.name}")
        } else {
            SP.iptvChannelFavoriteList += key
            LeanbackToast.show("已收藏: ${iptv.name}")
        }
        render()
    }

    private fun clearCache() {
        SP.iptvPlayableHostList = emptySet()
        scope.launch(Dispatchers.IO) {
            AppGlobal.cacheDir.deleteRecursively()
        }
        LeanbackToast.show("缓存已清除，请重启应用")
    }

    private fun cycleAspectRatio() {
        val state = videoState ?: return
        val screenAspectRatio =
            resources.configuration.screenWidthDp.toFloat() / resources.configuration.screenHeightDp.toFloat()
        val current = state.aspectRatio
        state.aspectRatio = when {
            abs(current - 16f / 9f) < 0.01f -> 4f / 3f
            abs(current - 4f / 3f) < 0.01f -> screenAspectRatio
            abs(current - screenAspectRatio) < 0.01f -> 16f / 9f
            else -> 16f / 9f
        }
        render()
    }

    private fun render() {
        val ready = uiState is LeanbackMainUiState.Ready && contentState != null
        if (ready) {
            contentLayer.visibility = View.VISIBLE
            loadingView.visibility = View.GONE
        } else {
            contentLayer.visibility = View.GONE
            loadingView.visibility = View.VISIBLE
            updateLoadingView()
            dateTimeView.stop()
            fpsView.stop()
            fpsView.visibility = View.GONE
        }

        val cs = contentState
        if (ready && cs != null) {
            renderContent(cs)
        }
        val settingsVisible = loadingSettingsVisible || cs?.isSettingsVisible == true
        if (settingsVisible && !settingsWasVisible) {
            settingsView?.post {
                settingsView?.refreshOnShow()
                settingsView?.requestInitialFocus()
            }
        }
        settingsView?.visibility = if (settingsVisible) View.VISIBLE else View.GONE
        settingsWasVisible = settingsVisible

        if (ready) {
            if (SP.debugShowFps) {
                fpsView.visibility = View.VISIBLE
                fpsView.start()
            } else {
                fpsView.visibility = View.GONE
                fpsView.stop()
            }
            val dialog = updateDialogView
            val showDialog = updateController?.showDialog == true && updateController?.isUpdateAvailable == true
            if (showDialog && updateController != null && dialog != null) {
                if (!dialog.isShowing) dialog.show(updateController!!.latestRelease)
            } else {
                dialog?.hide()
            }
        } else {
            updateDialogView?.hide()
        }
    }

    private fun updateLoadingView() {
        when (val state = uiState) {
            is LeanbackMainUiState.Loading -> {
                loadingTitle.text = "加载中..."
                loadingTitle.setTextColor(UiColors.onBackground)
                val msg = state.message
                if (msg.isNullOrBlank()) {
                    loadingMessage.visibility = View.GONE
                } else {
                    loadingMessage.visibility = View.VISIBLE
                    loadingMessage.text = msg
                }
                loadingQr.visibility = View.GONE
            }
            is LeanbackMainUiState.Error -> {
                loadingTitle.text = "加载失败"
                loadingTitle.setTextColor(UiColors.error)
                val msg = state.message
                if (msg.isNullOrBlank()) {
                    loadingMessage.visibility = View.GONE
                } else {
                    loadingMessage.visibility = View.VISIBLE
                    loadingMessage.text = msg
                }
                loadingQr.visibility = View.VISIBLE
                QrCode.bind(loadingQr, HttpServer.serverUrl, context.dp(88f))
            }
            is LeanbackMainUiState.Ready -> Unit
        }
    }

    private fun renderContent(cs: LeanbackMainContentState) {
        val channelNoActive = channelNoView.isActive()
        val settingsVisible = loadingSettingsVisible || cs.isSettingsVisible
        dateTimeView.setSuppressed(
            cs.isTempPanelVisible || settingsVisible || cs.isPanelVisible ||
                    cs.isQuickPanelVisible || channelNoActive
        )

        val tempVisible = cs.isTempPanelVisible && !settingsVisible && !cs.isPanelVisible &&
                !cs.isQuickPanelVisible && !channelNoActive
        if (tempVisible) {
            val current = cs.currentIptv
            val cp = currentEpgList().currentProgrammes(current)
            val programme = cp?.let { c ->
                buildString {
                    c.now?.let { append("正在播放: ${it.title}") }
                    c.next?.let {
                        if (isNotEmpty()) append("\n")
                        append("下一节目: ${it.title}")
                    }
                }
            }
            val progress = if (SP.uiShowEpgProgrammeProgress) {
                cp?.now?.let {
                    val duration = it.endAt - it.startAt
                    if (duration > 0) (System.currentTimeMillis() - it.startAt).toFloat() / duration else null
                }
            } else null
            tempPanelView.bind(
                channelNo = (contentGroup?.iptvIdx(current) ?: 0) + 1,
                iptv = current,
                url = current.urlList.getOrNull(cs.currentIptvUrlIdx),
                programme = programme,
                progress = progress,
            )
            tempPanelView.visibility = View.VISIBLE
        } else {
            tempPanelView.visibility = View.GONE
        }

        val useClassic = SP.uiUseClassicPanelScreen
        val normalVisible = cs.isPanelVisible && !useClassic
        val classicVisible = cs.isPanelVisible && useClassic
        val normal = normalPanel
        val classic = classicPanel
        if (normal != null) {
            if (normalVisible) {
                if (normal.visibility != View.VISIBLE) normal.show() else normal.refresh()
            } else {
                normal.hide()
            }
        }
        if (classic != null) {
            if (classicVisible) {
                if (classic.visibility != View.VISIBLE) classic.show() else classic.refresh()
            } else {
                classic.hide()
            }
        }

        val quickVisible = cs.isQuickPanelVisible && !settingsVisible
        val quick = quickPanel
        if (quick != null) {
            if (quickVisible) {
                if (quick.visibility != View.VISIBLE) quick.show() else quick.refresh()
            } else {
                quick.hide()
            }
        }
    }

    fun handleKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.action == KeyEvent.ACTION_UP) return handleBack()
            return true
        }
        if (updateDialogView?.isShowing == true) return false

        if (suppressSelectUp) {
            if (LeanbackKey.isSelect(event.keyCode)) {
                if (event.action == KeyEvent.ACTION_UP) {
                    suppressSelectUp = false
                }
                return true
            }
        }

        val settingsVisible = loadingSettingsVisible || contentState?.isSettingsVisible == true
        if (settingsVisible) return false

        val cs = contentState
        if (cs != null && (cs.isPanelVisible || cs.isQuickPanelVisible)) return false

        if (cs != null && uiState is LeanbackMainUiState.Ready) {
            return handleMainKey(event, cs)
        }

        if (LeanbackKey.isSettings(event.keyCode)) {
            if (event.action == KeyEvent.ACTION_UP) {
                loadingSettingsVisible = true
                render()
                return true
            }
            if (event.action == KeyEvent.ACTION_DOWN) return true
        }
        return false
    }

    private fun handleMainKey(event: KeyEvent, cs: LeanbackMainContentState): Boolean {
        val key = event.keyCode
        val action = event.action
        if (action == KeyEvent.ACTION_DOWN) {
            when {
                LeanbackKey.isSelect(key) -> {
                    if (event.repeatCount == 0) {
                        selectLongTriggered = false
                    } else if (event.repeatCount == 1 && !selectLongTriggered) {
                        selectLongTriggered = true
                        suppressSelectUp = true
                        cs.isQuickPanelVisible = true
                    }
                    return true
                }
                key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_CHANNEL_UP ||
                        key == KeyEvent.KEYCODE_DPAD_DOWN || key == KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                    if (event.repeatCount == 0) {
                        longTriggered = false
                    } else if (event.repeatCount == 1) {
                        longTriggered = true
                        if (key == KeyEvent.KEYCODE_DPAD_DOWN || key == KeyEvent.KEYCODE_CHANNEL_DOWN) {
                            cs.isQuickPanelVisible = true
                        }
                    }
                    return true
                }
                key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    if (event.repeatCount == 0) {
                        longTriggered = false
                    } else if (event.repeatCount == 1) {
                        longTriggered = true
                    }
                    return true
                }
                key == KeyEvent.KEYCODE_L -> {
                    cs.isQuickPanelVisible = true
                    return true
                }
                LeanbackKey.isSettings(key) -> return true
                LeanbackKey.number(key) != null -> return true
                else -> return false
            }
        }
        if (action == KeyEvent.ACTION_UP) {
            when {
                LeanbackKey.isSelect(key) -> {
                    if (!selectLongTriggered) cs.isPanelVisible = true
                    selectLongTriggered = false
                    return true
                }
                key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_CHANNEL_UP -> {
                    if (!longTriggered) {
                        if (SP.iptvChannelChangeFlip) cs.changeCurrentIptvToNext()
                        else cs.changeCurrentIptvToPrev()
                    }
                    longTriggered = false
                    return true
                }
                key == KeyEvent.KEYCODE_DPAD_DOWN || key == KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                    if (!longTriggered) {
                        if (SP.iptvChannelChangeFlip) cs.changeCurrentIptvToPrev()
                        else cs.changeCurrentIptvToNext()
                    }
                    longTriggered = false
                    return true
                }
                key == KeyEvent.KEYCODE_DPAD_LEFT -> {
                    if (!longTriggered) cs.changeCurrentIptvUrlToPrev()
                    longTriggered = false
                    return true
                }
                key == KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    if (!longTriggered) cs.changeCurrentIptvUrlToNext()
                    longTriggered = false
                    return true
                }
                key == KeyEvent.KEYCODE_L -> return true
                LeanbackKey.isSettings(key) -> {
                    cs.isQuickPanelVisible = true
                    return true
                }
                else -> {
                    val number = LeanbackKey.number(key)
                    if (number != null) {
                        if (SP.iptvChannelNoSelectEnable) {
                            channelNoView.input(number)
                            render()
                        }
                        return true
                    }
                }
            }
        }
        return false
    }

    fun handleBack(): Boolean {
        if (updateDialogView?.isShowing == true) {
            updateController?.dismissDialog()
            return true
        }
        val cs = contentState
        if (cs != null && uiState is LeanbackMainUiState.Ready) {
            if (cs.isPanelVisible) {
                cs.isPanelVisible = false
                return true
            }
            if (cs.isSettingsVisible) {
                cs.isSettingsVisible = false
                return true
            }
            if (cs.isQuickPanelVisible) {
                cs.isQuickPanelVisible = false
                return true
            }
        }
        if (loadingSettingsVisible) {
            loadingSettingsVisible = false
            render()
            return true
        }
        val now = SystemClock.uptimeMillis()
        if (now - lastBackTime <= 2000L) {
            lastBackTime = 0L
            onExit()
            return true
        }
        lastBackTime = now
        LeanbackToast.show("再按一次退出")
        return true
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val cs = contentState
        val ready = uiState is LeanbackMainUiState.Ready
        val intercept = cs != null && ready &&
                !cs.isPanelVisible && !cs.isSettingsVisible && !cs.isQuickPanelVisible &&
                !loadingSettingsVisible && updateDialogView?.isShowing != true
        if (intercept) {
            val cs = contentState
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    touchDownX = ev.x
                    touchDownY = ev.y
                    touchDownTime = ev.eventTime
                }
                MotionEvent.ACTION_UP -> {
                    val dt = (ev.eventTime - touchDownTime).coerceAtLeast(1L)
                    val dx = ev.x - touchDownX
                    val dy = ev.y - touchDownY
                    val vx = dx / dt * 1000f
                    val vy = dy / dt * 1000f
                    val speedThreshold = context.dp(100f).toFloat()
                    val distanceThreshold = context.dp(10f).toFloat()
                    if (abs(dx) > abs(dy)) {
                        if (abs(dx) >= distanceThreshold && abs(vx) >= speedThreshold) {
                            if (dx > 0) cs?.changeCurrentIptvUrlToPrev() else cs?.changeCurrentIptvUrlToNext()
                        }
                    } else if (abs(dy) >= distanceThreshold && abs(vy) >= speedThreshold) {
                        if (dy > 0) {
                            if (SP.iptvChannelChangeFlip) cs?.changeCurrentIptvToNext() else cs?.changeCurrentIptvToPrev()
                        } else {
                            if (SP.iptvChannelChangeFlip) cs?.changeCurrentIptvToPrev() else cs?.changeCurrentIptvToNext()
                        }
                    }
                }
            }
            gestureDetector.onTouchEvent(ev)
            return true
        }
        return super.dispatchTouchEvent(ev)
    }

    fun onActivityResume() {
        updateController?.onActivityResume()
        videoState?.play()
    }

    fun onActivityStop() {
        videoState?.pause()
    }

    fun release() {
        handler.removeCallbacksAndMessages(null)
        dateTimeView.stop()
        fpsView.stop()
        videoView?.release()
        videoView = null
        videoState = null
        contentState = null
        LeanbackToast.instance = null
        scope.cancel()
    }
}
