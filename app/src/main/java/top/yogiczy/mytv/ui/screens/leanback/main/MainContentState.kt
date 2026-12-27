package top.yogiczy.mytv.ui.screens.leanback.main

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yogiczy.mytv.data.entities.Iptv
import top.yogiczy.mytv.data.entities.IptvGroupList
import top.yogiczy.mytv.data.entities.IptvGroupList.Companion.iptvIdx
import top.yogiczy.mytv.data.entities.IptvGroupList.Companion.iptvList
import top.yogiczy.mytv.data.utils.Constants
import top.yogiczy.mytv.ui.screens.leanback.video.LeanbackVideoPlayerState
import top.yogiczy.mytv.ui.utils.SP
import top.yogiczy.mytv.utils.Loggable
import kotlin.math.max

/**
 * 主界面播放状态（替代原 Compose 状态）
 */
class LeanbackMainContentState(
    private val coroutineScope: CoroutineScope,
    private val videoPlayerState: LeanbackVideoPlayerState,
    private val iptvGroupList: IptvGroupList,
) : Loggable() {
    var onChanged: () -> Unit = {}

    var currentIptv: Iptv = Iptv()
        private set

    var currentIptvUrlIdx: Int = 0
        private set

    var isPanelVisible: Boolean = false
        set(value) {
            field = value
            onChanged()
        }

    var isSettingsVisible: Boolean = false
        set(value) {
            field = value
            onChanged()
        }

    var isTempPanelVisible: Boolean = false
        set(value) {
            field = value
            onChanged()
        }

    var isQuickPanelVisible: Boolean = false
        set(value) {
            field = value
            onChanged()
        }

    init {
        val initialIptv = iptvGroupList.iptvList.getOrElse(SP.iptvLastIptvIdx) {
            iptvGroupList.firstOrNull()?.iptvList?.firstOrNull() ?: Iptv()
        }
        changeCurrentIptv(initialIptv)

        videoPlayerState.onReady {
            coroutineScope.launch {
                val name = currentIptv.name
                val urlIdx = currentIptvUrlIdx
                delay(Constants.UI_TEMP_PANEL_SCREEN_SHOW_DURATION)
                if (name == currentIptv.name && urlIdx == currentIptvUrlIdx) {
                    isTempPanelVisible = false
                }
            }

            val url = currentIptv.urlList.getOrNull(currentIptvUrlIdx)
            if (url != null) {
                SP.iptvPlayableHostList += getUrlHost(url)
            }
        }

        videoPlayerState.onError {
            val oldIdx = currentIptvUrlIdx
            if (oldIdx < currentIptv.urlList.size - 1) {
                changeCurrentIptv(currentIptv, oldIdx + 1)
            }
            currentIptv.urlList.getOrNull(oldIdx)?.let {
                SP.iptvPlayableHostList -= getUrlHost(it)
            }
        }

        videoPlayerState.onCutoff {
            changeCurrentIptv(currentIptv, currentIptvUrlIdx)
        }
    }

    private fun getPrevIptv(): Iptv {
        val currentIndex = iptvGroupList.iptvIdx(currentIptv)
        return iptvGroupList.iptvList.getOrElse(currentIndex - 1) {
            iptvGroupList.lastOrNull()?.iptvList?.lastOrNull() ?: Iptv()
        }
    }

    private fun getNextIptv(): Iptv {
        val currentIndex = iptvGroupList.iptvIdx(currentIptv)
        return iptvGroupList.iptvList.getOrElse(currentIndex + 1) {
            iptvGroupList.firstOrNull()?.iptvList?.firstOrNull() ?: Iptv()
        }
    }

    fun changeCurrentIptv(iptv: Iptv, urlIdx: Int? = null) {
        isPanelVisible = false

        if (iptv == currentIptv && urlIdx == null) return

        val oldUrl = currentIptv.urlList.getOrNull(currentIptvUrlIdx)
        if (iptv == currentIptv && urlIdx != currentIptvUrlIdx && oldUrl != null) {
            SP.iptvPlayableHostList -= getUrlHost(oldUrl)
        }

        currentIptv = iptv
        SP.iptvLastIptvIdx = iptvGroupList.iptvIdx(currentIptv)

        if (iptv.urlList.isEmpty()) {
            isTempPanelVisible = false
            log.d("频道${iptv.name}没有可用播放地址")
            onChanged()
            return
        }

        isTempPanelVisible = true

        currentIptvUrlIdx = if (urlIdx == null) {
            max(0, currentIptv.urlList.indexOfFirst {
                SP.iptvPlayableHostList.contains(getUrlHost(it))
            })
        } else {
            (urlIdx + currentIptv.urlList.size) % currentIptv.urlList.size
        }

        val url = iptv.urlList[currentIptvUrlIdx]
        log.d("播放${iptv.name}（${currentIptvUrlIdx + 1}/${iptv.urlList.size}）: $url")
        videoPlayerState.prepare(url)
        onChanged()
    }

    fun changeCurrentIptvToPrev() {
        changeCurrentIptv(getPrevIptv())
    }

    fun changeCurrentIptvToNext() {
        changeCurrentIptv(getNextIptv())
    }

    fun changeCurrentIptvUrlToPrev() {
        if (currentIptv.urlList.size > 1) {
            changeCurrentIptv(currentIptv, currentIptvUrlIdx - 1)
        }
    }

    fun changeCurrentIptvUrlToNext() {
        if (currentIptv.urlList.size > 1) {
            changeCurrentIptv(currentIptv, currentIptvUrlIdx + 1)
        }
    }

    fun changeCurrentIptvToChannelNo(channelNo: Int) {
        val iptv = iptvGroupList.iptvList.getOrNull(channelNo - 1) ?: return
        changeCurrentIptv(iptv)
    }
}

internal fun getUrlHost(url: String): String {
    return url.split("://").getOrElse(1) { "" }.split("/").firstOrNull() ?: url
}
