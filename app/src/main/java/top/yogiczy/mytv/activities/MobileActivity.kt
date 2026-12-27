package top.yogiczy.mytv.activities

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView
import top.yogiczy.mytv.ui.view.UiColors

class MobileActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val text = TextView(this).apply {
            text = "MobileActivity"
            gravity = Gravity.CENTER
            setTextColor(UiColors.onBackground)
            setBackgroundColor(UiColors.background)
            textSize = 20f
        }
        setContentView(text)
    }
}
