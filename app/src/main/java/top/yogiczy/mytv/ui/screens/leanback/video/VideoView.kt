package top.yogiczy.mytv.ui.screens.leanback.video

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import top.yogiczy.mytv.ui.view.UiColors
import top.yogiczy.mytv.ui.view.dp

/**
 * 播放器画面与信息叠层
 */
class LeanbackVideoView(
    context: Context,
    val state: LeanbackVideoPlayerState,
    private val showMetadataProvider: () -> Boolean = { false },
) : FrameLayout(context) {
    private val surfaceView = SurfaceView(context)
    private val surfaceContainer = AspectRatioLayout(context)

    private val errorPanel = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        visibility = View.GONE
        setBackgroundColor(Color.argb(204, 0, 0, 0))
        setPadding(context.dp(24f), context.dp(24f), context.dp(24f), context.dp(24f))
    }
    private val errorTitle = TextView(context).apply {
        text = "播放失败"
        setTextColor(UiColors.error)
        textSize = 24f
        gravity = Gravity.CENTER
    }
    private val errorMessage = TextView(context).apply {
        setTextColor(Color.WHITE)
        textSize = 14f
        gravity = Gravity.CENTER
        setPadding(0, context.dp(8f), 0, 0)
    }

    private val metadataPanel = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        visibility = View.GONE
        setBackgroundColor(Color.argb(128, 0, 0, 0))
        setPadding(context.dp(10f), context.dp(6f), context.dp(10f), context.dp(6f))
    }
    private val metadataText = TextView(context).apply {
        setTextColor(Color.WHITE)
        textSize = 11f
        setLineSpacing(0f, 1.15f)
    }

    init {
        setBackgroundColor(Color.BLACK)
        surfaceContainer.addView(
            surfaceView,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        )
        addView(surfaceContainer, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        errorPanel.addView(errorTitle)
        errorPanel.addView(errorMessage)
        addView(errorPanel, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        metadataPanel.addView(metadataText)
        val metadataLp = LayoutParams(
            LayoutParams.WRAP_CONTENT,
            LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.START
        )
        metadataLp.leftMargin = context.dp(24f)
        metadataLp.topMargin = context.dp(12f)
        addView(metadataPanel, metadataLp)

        state.addOnChangedListener { render() }
        surfaceView.post { state.setVideoSurfaceView(surfaceView) }
        render()
    }

    fun initialize() {
        state.initialize()
    }

    fun release() {
        state.release()
    }

    fun play() {
        state.play()
    }

    fun pause() {
        state.pause()
    }

    private fun render() {
        surfaceContainer.aspectRatio = state.aspectRatio
        surfaceContainer.requestLayout()

        val error = state.error
        if (error.isNullOrBlank()) {
            errorPanel.visibility = View.GONE
        } else {
            errorPanel.visibility = View.VISIBLE
            errorMessage.text = error
        }

        if (showMetadataProvider()) {
            metadataPanel.visibility = View.VISIBLE
            metadataText.text = formatMetadata(state)
        } else {
            metadataPanel.visibility = View.GONE
        }
    }

    private fun formatMetadata(state: LeanbackVideoPlayerState): String {
        val m = state.metadata
        return buildString {
            append("视频\n")
            append("编码: ${m.videoMimeType}\n")
            append("解码器: ${m.videoDecoder}\n")
            append("分辨率: ${m.videoWidth}x${m.videoHeight}\n")
            if (m.videoColor.isNotBlank()) append("色彩: ${m.videoColor}\n")
            if (m.videoFrameRate > 0) append("帧率: ${m.videoFrameRate}\n")
            if (m.videoBitrate > 0) append("比特率: ${m.videoBitrate / 1024} kbps\n")
            append("\n音频\n")
            append("编码: ${m.audioMimeType}\n")
            append("解码器: ${m.audioDecoder}\n")
            append("声道数: ${m.audioChannels}\n")
            append("采样率: ${m.audioSampleRate}")
        }
    }

    private class AspectRatioLayout(context: Context) : ViewGroup(context) {
        var aspectRatio: Float = 16f / 9f

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val width = MeasureSpec.getSize(widthMeasureSpec)
            val height = MeasureSpec.getSize(heightMeasureSpec)
            val childWidth: Int
            val childHeight: Int
            if (width > 0 && height > 0) {
                if (width.toFloat() / height > aspectRatio) {
                    childHeight = height
                    childWidth = (height * aspectRatio).toInt()
                } else {
                    childWidth = width
                    childHeight = (width / aspectRatio).toInt()
                }
            } else {
                childWidth = width
                childHeight = height
            }
            setMeasuredDimension(width, height)
            for (i in 0 until childCount) {
                getChildAt(i).measure(
                    MeasureSpec.makeMeasureSpec(childWidth, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(childHeight, MeasureSpec.EXACTLY)
                )
            }
        }

        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            val width = r - l
            val height = b - t
            for (i in 0 until childCount) {
                val child = getChildAt(i)
                val childWidth = child.measuredWidth
                val childHeight = child.measuredHeight
                val left = (width - childWidth) / 2
                val top = (height - childHeight) / 2
                child.layout(left, top, left + childWidth, top + childHeight)
            }
        }
    }
}
