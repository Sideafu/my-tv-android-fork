package top.yogiczy.mytv.ui.screens.leanback.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yogiczy.mytv.AppGlobal
import top.yogiczy.mytv.data.entities.GitRelease
import top.yogiczy.mytv.data.repositories.git.GitRepository
import top.yogiczy.mytv.data.utils.Constants
import top.yogiczy.mytv.ui.utils.SP
import top.yogiczy.mytv.ui.view.LeanbackToast
import top.yogiczy.mytv.utils.ApkInstaller
import top.yogiczy.mytv.utils.Downloader
import top.yogiczy.mytv.utils.Logger
import top.yogiczy.mytv.utils.compareVersion
import java.io.File

/**
 * 更新检查、下载与安装（替代原 ViewModel + Compose 副作用）
 */
class LeanbackUpdateController(
    private val context: Context,
    private val coroutineScope: CoroutineScope,
    private val onChanged: () -> Unit = {},
) {
    private val log = Logger.create(javaClass.simpleName)
    private val latestFile = File(AppGlobal.cacheDir, "latest.apk")

    var latestRelease: GitRelease = GitRelease()
        private set

    var isUpdateAvailable: Boolean = false
        private set

    private var isChecking = false
    private var isUpdating = false
    private var pendingInstallPermission = false

    var showDialog: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            onChanged()
        }

    private fun notifyChanged() = onChanged()

    fun startAutoCheck() {
        coroutineScope.launch {
            delay(3000)
            val versionName = try {
                context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0.0.0"
            } catch (e: Exception) {
                "0.0.0"
            }
            checkUpdate(versionName)

            if (isUpdateAvailable && latestRelease.version != SP.appLastLatestVersion) {
                SP.appLastLatestVersion = latestRelease.version
                if (SP.updateForceRemind) {
                    showDialog = true
                } else {
                    LeanbackToast.show("新版本: v${latestRelease.version}")
                }
            }
        }
    }

    suspend fun checkUpdate(currentVersion: String) {
        if (isChecking || isUpdateAvailable) return
        try {
            isChecking = true
            latestRelease = withContext(Dispatchers.IO) {
                GitRepository().latestRelease(Constants.GIT_RELEASE_LATEST_URL)
            }
            isUpdateAvailable = latestRelease.version.compareVersion(currentVersion) > 0
            notifyChanged()
        } catch (e: Exception) {
            log.e("检查更新失败", e)
        } finally {
            isChecking = false
        }
    }

    fun openDialog() {
        if (isUpdateAvailable) showDialog = true
    }

    fun dismissDialog() {
        showDialog = false
    }

    fun downloadAndUpdate() {
        if (!isUpdateAvailable || isUpdating) return
        isUpdating = true
        coroutineScope.launch(Dispatchers.IO) {
            try {
                withContext(Dispatchers.Main) {
                    LeanbackToast.show("开始下载更新", 10_000L)
                }
                Downloader.downloadTo(latestRelease.downloadUrl, latestFile.path) { percent ->
                    coroutineScope.launch(Dispatchers.Main) {
                        LeanbackToast.show(
                            "正在下载更新: $percent%",
                            10_000L,
                            "downloadProcess"
                        )
                    }
                }
                withContext(Dispatchers.Main) {
                    LeanbackToast.show("下载更新成功")
                    installDownloaded()
                }
            } catch (ex: Exception) {
                log.e("下载更新失败", ex)
                withContext(Dispatchers.Main) {
                    LeanbackToast.show("下载更新失败")
                }
            } finally {
                isUpdating = false
            }
        }
    }

    private fun installDownloaded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            ApkInstaller.installApk(context, latestFile.path)
            return
        }
        if (context.packageManager.canRequestPackageInstalls()) {
            ApkInstaller.installApk(context, latestFile.path)
        } else {
            pendingInstallPermission = true
            try {
                val intent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                )
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
            } catch (e: Exception) {
                pendingInstallPermission = false
                log.e("无法打开安装权限设置", e)
                LeanbackToast.show("未授予安装权限")
            }
        }
    }

    /** 从安装权限设置页返回时调用 */
    fun onActivityResume() {
        if (!pendingInstallPermission) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        pendingInstallPermission = false
        if (context.packageManager.canRequestPackageInstalls()) {
            ApkInstaller.installApk(context, latestFile.path)
        } else {
            LeanbackToast.show("未授予安装权限")
        }
    }
}
