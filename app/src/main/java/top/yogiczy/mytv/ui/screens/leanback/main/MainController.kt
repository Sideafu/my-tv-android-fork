package top.yogiczy.mytv.ui.screens.leanback.main

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yogiczy.mytv.data.entities.EpgList
import top.yogiczy.mytv.data.entities.IptvGroupList
import top.yogiczy.mytv.data.entities.IptvGroupList.Companion.iptvList
import top.yogiczy.mytv.data.repositories.epg.EpgRepository
import top.yogiczy.mytv.data.repositories.iptv.IptvRepository
import top.yogiczy.mytv.data.utils.Constants
import top.yogiczy.mytv.ui.utils.SP

sealed interface LeanbackMainUiState {
    data class Loading(val message: String? = null) : LeanbackMainUiState
    data class Error(val message: String? = null) : LeanbackMainUiState
    data class Ready(
        val iptvGroupList: IptvGroupList = IptvGroupList(),
        val epgList: EpgList = EpgList(),
    ) : LeanbackMainUiState
}

/**
 * 主数据加载控制器（替代原 ViewModel/StateFlow）
 */
class LeanbackMainController(
    private val context: Context,
    private val coroutineScope: CoroutineScope,
    private val onStateChanged: (LeanbackMainUiState) -> Unit,
) {
    private val iptvRepository = IptvRepository()
    private val epgRepository = EpgRepository()

    var uiState: LeanbackMainUiState = LeanbackMainUiState.Loading()
        private set

    init {
        coroutineScope.launch {
            refreshIptv()
            refreshEpg()
        }
    }

    private fun setState(state: LeanbackMainUiState) {
        uiState = state
        onStateChanged(state)
    }

    private suspend fun refreshIptv() {
        var attempt = 0L
        while (true) {
            try {
                val iptvGroupList = iptvRepository.getIptvGroupList(
                    sourceUrl = SP.iptvSourceUrl,
                    cacheTime = SP.iptvSourceCacheTime,
                    simplify = SP.iptvSourceSimplify,
                )
                SP.iptvSourceUrlHistoryList += SP.iptvSourceUrl
                setState(LeanbackMainUiState.Ready(iptvGroupList = iptvGroupList))
                return
            } catch (e: Exception) {
                if (attempt >= Constants.HTTP_RETRY_COUNT) {
                    SP.iptvSourceUrlHistoryList -= SP.iptvSourceUrl
                    setState(LeanbackMainUiState.Error(e.message))
                    return
                }
                attempt++
                setState(
                    LeanbackMainUiState.Loading(
                        "获取远程直播源($attempt/${Constants.HTTP_RETRY_COUNT})..."
                    )
                )
                delay(Constants.HTTP_RETRY_INTERVAL)
            }
        }
    }

    private suspend fun refreshEpg() {
        val ready = uiState as? LeanbackMainUiState.Ready ?: return
        val iptvGroupList = ready.iptvGroupList
        var attempt = 0L
        while (true) {
            try {
                val epgList = epgRepository.getEpgList(
                    xmlUrl = SP.epgXmlUrl,
                    filteredChannels = iptvGroupList.iptvList.map { it.channelName },
                    refreshTimeThreshold = SP.epgRefreshTimeThreshold,
                )
                SP.epgXmlUrlHistoryList += SP.epgXmlUrl
                val current = uiState
                if (current is LeanbackMainUiState.Ready) {
                    setState(current.copy(epgList = epgList))
                }
                return
            } catch (e: Exception) {
                if (attempt >= Constants.HTTP_RETRY_COUNT) {
                    SP.epgXmlUrlHistoryList -= SP.epgXmlUrl
                    val current = uiState
                    if (current is LeanbackMainUiState.Ready) {
                        setState(current.copy(epgList = EpgList()))
                    }
                    return
                }
                attempt++
                delay(Constants.HTTP_RETRY_INTERVAL)
            }
        }
    }
}
