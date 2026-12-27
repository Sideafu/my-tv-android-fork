package top.yogiczy.mytv.ui.screens.leanback.update.components

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import top.yogiczy.mytv.data.entities.GitRelease
import top.yogiczy.mytv.ui.view.FocusableRowView
import top.yogiczy.mytv.ui.view.UiColors
import top.yogiczy.mytv.ui.view.UiMetrics
import top.yogiczy.mytv.ui.view.dp

/**
 * 更新弹窗（View 版本，替代原 AlertDialog）
 */
class LeanbackUpdateDialogView(
    context: Context,
    private val metrics: UiMetrics,
    private val onUpdate: () -> Unit = {},
    private val onDismiss: () -> Unit = {},
) : FrameLayout(context) {
    private val titleView = TextView(context).apply {
        setTextColor(UiColors.onSurface)
        textSize = 22f
        setPadding(0, 0, 0, metrics.dp(12f))
    }
    private val descriptionView = TextView(context).apply {
        setTextColor(UiColors.onSurface)
        textSize = 14f
        setLineSpacing(0f, 1.2f)
    }
    private val updateButton = FocusableRowView(context, metrics)
    private val dismissButton = FocusableRowView(context, metrics)

    init {
        setBackgroundColor(Color.argb(170, 0, 0, 0))
        isFocusable = true
        isFocusableInTouchMode = true
        setOnClickListener { }

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(metrics.dp(24f), metrics.dp(20f), metrics.dp(24f), metrics.dp(20f))
            background = GradientDrawable().apply {
                cornerRadius = metrics.dp(12f).toFloat()
                setColor(UiColors.surface)
            }
        }
        card.addView(titleView)
        val scroll = ScrollView(context).apply {
            addView(descriptionView)
        }
        card.addView(scroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            metrics.dp(220f)
        ))
        updateButton.bind("立即更新", onSelected = onUpdate)
        dismissButton.bind("忽略", onSelected = onDismiss)
        val buttons = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, metrics.dp(16f), 0, 0)
        }
        buttons.addView(updateButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        buttons.addView(dismissButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = metrics.dp(12f)
        })
        card.addView(buttons)

        addView(card, LayoutParams(metrics.dp(600f), LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.CENTER
        })
        visibility = View.GONE
    }

    val isShowing: Boolean
        get() = visibility == View.VISIBLE

    fun show(release: GitRelease) {
        titleView.text = "新版本：v${release.version}"
        descriptionView.text = release.description
        if (visibility != View.VISIBLE) {
            visibility = View.VISIBLE
            updateButton.post { updateButton.requestFocus() }
        }
    }

    fun hide() {
        visibility = View.GONE
    }
}
