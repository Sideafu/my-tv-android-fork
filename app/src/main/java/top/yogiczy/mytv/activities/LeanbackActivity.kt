package top.yogiczy.mytv.activities

import android.app.Activity
import android.app.PictureInPictureParams
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import top.yogiczy.mytv.ui.LeanbackAppView
import top.yogiczy.mytv.ui.utils.HttpServer
import top.yogiczy.mytv.ui.utils.SP
import top.yogiczy.mytv.ui.view.LeanbackToast
import kotlin.system.exitProcess

class LeanbackActivity : Activity() {
    private var appView: LeanbackAppView? = null

    override fun onUserLeaveHint() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && SP.uiPipMode) {
            enterPictureInPictureMode(
                PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(16, 9))
                    .build()
            )
        }
        super.onUserLeaveHint()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 隐藏状态栏、导航栏
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        var flags = View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
            flags = flags or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        }
        window.decorView.systemUiVisibility = flags

        val view = LeanbackAppView(this) {
            finish()
            exitProcess(0)
        }
        appView = view
        setContentView(view)

        HttpServer.start(applicationContext, showToast = {
            LeanbackToast.show(it, id = "httpServer")
        })
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (appView?.handleKeyEvent(event) == true) return true
        return super.dispatchKeyEvent(event)
    }

    override fun onResume() {
        super.onResume()
        appView?.onActivityResume()
    }

    override fun onStop() {
        appView?.onActivityStop()
        super.onStop()
    }

    override fun onDestroy() {
        appView?.release()
        appView = null
        super.onDestroy()
    }
}
