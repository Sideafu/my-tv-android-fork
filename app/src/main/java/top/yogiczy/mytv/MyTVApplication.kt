package top.yogiczy.mytv

import androidx.multidex.MultiDexApplication
import top.yogiczy.mytv.ui.utils.SP

class MyTVApplication : MultiDexApplication() {
    override fun onCreate() {
        super.onCreate()

        UnsafeTrustManager.enableUnsafeTrustManager()
        AppGlobal.cacheDir = applicationContext.cacheDir
        SP.init(applicationContext)
    }
}
