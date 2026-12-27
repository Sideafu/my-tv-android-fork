package top.yogiczy.mytv.ui.screens.leanback.video

import android.content.Context
import android.view.SurfaceView
import kotlinx.coroutines.CoroutineScope
import top.yogiczy.mytv.ui.screens.leanback.video.player.LeanbackExo2VideoPlayer
import top.yogiczy.mytv.ui.screens.leanback.video.player.LeanbackVideoPlayer

/**
 * 播放器状态（替代原 Compose State）
 */
class LeanbackVideoPlayerState(
    context: Context,
    coroutineScope: CoroutineScope,
    private val defaultAspectRatioProvider: () -> Float? = { null },
    var onChanged: () -> Unit = {},
) {
    private val instance = LeanbackExo2VideoPlayer(context, coroutineScope)
    private val changeListeners = mutableListOf<() -> Unit>()

    var aspectRatio: Float = defaultAspectRatioProvider() ?: (16f / 9f)
        set(value) {
            if (field != value) {
                field = value
                notifyChanged()
            }
        }

    var error: String? = null
        set(value) {
            if (field != value) {
                field = value
                notifyChanged()
            }
        }

    var metadata: LeanbackVideoPlayer.Metadata = LeanbackVideoPlayer.Metadata()
        set(value) {
            if (field != value) {
                field = value
                notifyChanged()
            }
        }

    fun addOnChangedListener(listener: () -> Unit) {
        changeListeners.add(listener)
    }

    private fun notifyChanged() {
        onChanged()
        changeListeners.toList().forEach { it() }
    }

    fun prepare(url: String) {
        error = null
        instance.prepare(url)
    }

    fun play() {
        instance.play()
    }

    fun pause() {
        instance.pause()
    }

    fun setVideoSurfaceView(surfaceView: SurfaceView) {
        instance.setVideoSurfaceView(surfaceView)
    }

    private val onReadyListeners = mutableListOf<() -> Unit>()
    private val onErrorListeners = mutableListOf<() -> Unit>()
    private val onCutoffListeners = mutableListOf<() -> Unit>()

    fun onReady(listener: () -> Unit) {
        onReadyListeners.add(listener)
    }

    fun onError(listener: () -> Unit) {
        onErrorListeners.add(listener)
    }

    fun onCutoff(listener: () -> Unit) {
        onCutoffListeners.add(listener)
    }

    fun initialize() {
        instance.initialize()
        instance.onResolution { width, height ->
            val defaultAspectRatio = defaultAspectRatioProvider()
            if (defaultAspectRatio == null) {
                if (width > 0 && height > 0) {
                    aspectRatio = width.toFloat() / height
                }
            } else {
                aspectRatio = defaultAspectRatio
            }
        }
        instance.onError { ex ->
            error = if (ex != null) "${ex.errorCodeName}(${ex.errorCode})" else null
            if (error != null) onErrorListeners.toList().forEach { it.invoke() }
        }
        instance.onReady { onReadyListeners.toList().forEach { it.invoke() } }
        instance.onBuffering { if (it) error = null }
        instance.onPrepared { }
        instance.onMetadata { metadata = it }
        instance.onCutoff { onCutoffListeners.toList().forEach { it.invoke() } }
    }

    fun release() {
        onReadyListeners.clear()
        onErrorListeners.clear()
        onCutoffListeners.clear()
        changeListeners.clear()
        instance.release()
    }
}
