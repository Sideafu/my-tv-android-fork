package top.yogiczy.mytv.ui.screens.leanback.video.player

import android.content.Context
import android.net.Uri
import android.view.SurfaceView
import com.google.android.exoplayer2.DefaultRenderersFactory
import com.google.android.exoplayer2.Format
import com.google.android.exoplayer2.MediaItem
import com.google.android.exoplayer2.PlaybackException as ExoPlaybackException
import com.google.android.exoplayer2.Player
import com.google.android.exoplayer2.SimpleExoPlayer
import com.google.android.exoplayer2.analytics.AnalyticsListener
import com.google.android.exoplayer2.decoder.DecoderReuseEvaluation
import com.google.android.exoplayer2.source.MediaSource
import com.google.android.exoplayer2.source.ProgressiveMediaSource
import com.google.android.exoplayer2.source.hls.HlsMediaSource
import com.google.android.exoplayer2.source.rtsp.RtspMediaSource
import com.google.android.exoplayer2.upstream.DefaultDataSource
import com.google.android.exoplayer2.upstream.DefaultHttpDataSource
import com.google.android.exoplayer2.util.EventLogger
import com.google.android.exoplayer2.video.VideoSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import top.yogiczy.mytv.ui.utils.SP

/**
 * ExoPlayer 2.x 播放器实现，接口与 LeanbackVideoPlayer 保持一致。
 */
class LeanbackExo2VideoPlayer(
    private val context: Context,
    private val coroutineScope: CoroutineScope,
) : LeanbackVideoPlayer(coroutineScope) {

    private val player: SimpleExoPlayer = SimpleExoPlayer.Builder(
        context,
        DefaultRenderersFactory(context)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
    ).build().apply {
        playWhenReady = true
    }

    private val dataSourceFactory = DefaultDataSource.Factory(
        context,
        DefaultHttpDataSource.Factory()
            .setUserAgent(SP.videoPlayerUserAgent)
            .setConnectTimeoutMs(SP.videoPlayerLoadTimeout.toInt())
            .setReadTimeoutMs(SP.videoPlayerLoadTimeout.toInt())
            .setKeepPostFor302Redirects(true)
            .setAllowCrossProtocolRedirects(true)
    )

    private var currentUrl = ""
    private var currentType = TYPE_OTHER
    private var hlsTried = false
    private var otherTried = false
    private var updatePositionJob: Job? = null

    private val playerListener = object : Player.Listener {
        override fun onVideoSizeChanged(videoSize: VideoSize) {
            triggerResolution(videoSize.width, videoSize.height)
        }

        override fun onPlayerError(error: ExoPlaybackException) {
            if (error.errorCode == ExoPlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                player.seekToDefaultPosition()
                player.prepare()
                return
            }

            if (error.errorCode == ExoPlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED) {
                when {
                    currentType == TYPE_HLS && !otherTried -> {
                        otherTried = true
                        prepareInternal(currentUrl, TYPE_OTHER)
                        return
                    }
                    currentType == TYPE_OTHER && !hlsTried -> {
                        hlsTried = true
                        prepareInternal(currentUrl, TYPE_HLS)
                        return
                    }
                }
            }

            triggerError(PlaybackException(error.errorCodeName, error.errorCode))
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_BUFFERING -> {
                    triggerError(null)
                    triggerBuffering(true)
                }

                Player.STATE_READY -> {
                    triggerReady()
                    startPositionLoop()
                }

                else -> {
                    updatePositionJob?.cancel()
                    triggerBuffering(false)
                }
            }
        }
    }

    private val analyticsListener = object : AnalyticsListener {
        override fun onVideoInputFormatChanged(
            eventTime: AnalyticsListener.EventTime,
            format: Format,
            decoderReuseEvaluation: DecoderReuseEvaluation?,
        ) {
            metadata = metadata.copy(
                videoMimeType = format.sampleMimeType ?: "",
                videoWidth = format.width,
                videoHeight = format.height,
                videoColor = format.colorInfo?.toString() ?: "",
                videoFrameRate = format.frameRate,
                videoBitrate = format.bitrate,
            )
            triggerMetadata(metadata)
        }

        override fun onVideoDecoderInitialized(
            eventTime: AnalyticsListener.EventTime,
            decoderName: String,
            initializedTimestampMs: Long,
            initializationDurationMs: Long,
        ) {
            metadata = metadata.copy(videoDecoder = decoderName)
            triggerMetadata(metadata)
        }

        override fun onAudioInputFormatChanged(
            eventTime: AnalyticsListener.EventTime,
            format: Format,
            decoderReuseEvaluation: DecoderReuseEvaluation?,
        ) {
            metadata = metadata.copy(
                audioMimeType = format.sampleMimeType ?: "",
                audioChannels = format.channelCount,
                audioSampleRate = format.sampleRate,
            )
            triggerMetadata(metadata)
        }

        override fun onAudioDecoderInitialized(
            eventTime: AnalyticsListener.EventTime,
            decoderName: String,
            initializedTimestampMs: Long,
            initializationDurationMs: Long,
        ) {
            metadata = metadata.copy(audioDecoder = decoderName)
            triggerMetadata(metadata)
        }
    }

    override fun initialize() {
        super.initialize()
        player.addListener(playerListener)
        player.addAnalyticsListener(analyticsListener)
        player.addAnalyticsListener(EventLogger("MyTV"))
    }

    override fun release() {
        updatePositionJob?.cancel()
        updatePositionJob = null
        player.removeListener(playerListener)
        player.removeAnalyticsListener(analyticsListener)
        player.release()
        super.release()
    }

    override fun prepare(url: String) {
        currentUrl = url
        val type = inferType(url)
        hlsTried = type == TYPE_HLS
        otherTried = type == TYPE_OTHER
        prepareInternal(url, type)
    }

    private fun prepareInternal(url: String, type: Int) {
        if (url.isBlank()) {
            triggerError(PlaybackException.UNSUPPORTED_TYPE)
            return
        }
        updatePositionJob?.cancel()
        updatePositionJob = null
        triggerCurrentPosition(-1)
        currentType = type
        val uri = Uri.parse(url)
        val mediaSource: MediaSource = when (type) {
            TYPE_HLS -> HlsMediaSource.Factory(dataSourceFactory).createMediaSource(MediaItem.fromUri(uri))
            TYPE_RTSP -> RtspMediaSource.Factory().createMediaSource(MediaItem.fromUri(uri))
            else -> ProgressiveMediaSource.Factory(dataSourceFactory)
                .createMediaSource(MediaItem.fromUri(uri))
        }
        player.setMediaSource(mediaSource)
        player.prepare()
        player.playWhenReady = true
        triggerPrepared()
    }

    private fun inferType(url: String): Int {
        val lower = url.lowercase()
        return when {
            lower.startsWith("rtsp://") -> TYPE_RTSP
            lower.contains("m3u8") -> TYPE_HLS
            else -> TYPE_OTHER
        }
    }

    private fun startPositionLoop() {
        updatePositionJob?.cancel()
        updatePositionJob = coroutineScope.launch {
            triggerCurrentPosition(-1)
            while (isActive) {
                delay(1000)
                triggerCurrentPosition(player.currentPosition)
            }
        }
    }

    override fun play() {
        player.playWhenReady = true
    }

    override fun pause() {
        player.playWhenReady = false
    }

    override fun setVideoSurfaceView(surfaceView: SurfaceView) {
        player.setVideoSurfaceView(surfaceView)
    }

    private companion object {
        const val TYPE_HLS = 0
        const val TYPE_RTSP = 1
        const val TYPE_OTHER = 2
    }
}
