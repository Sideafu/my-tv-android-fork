package top.yogiczy.mytv.utils

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileNotFoundException

/**
 * 极简的只读文件共享 Provider，用于替代 Support Library 中的 FileProvider。
 *
 * 只允许访问 [Context.getCacheDir] 目录内的文件，且仅支持只读模式，兼容 API 17。
 */
class ApkFileProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String = MIME_TYPE_APK

    override fun insert(uri: Uri, values: ContentValues?): Uri? {
        throw UnsupportedOperationException("ApkFileProvider 不支持 insert")
    }

    override fun delete(
        uri: Uri,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val ctx = context ?: throw FileNotFoundException("无法获取 Context")

        if (uri.scheme != "content" || uri.authority != authority(ctx)) {
            throw FileNotFoundException("非法的 Uri: $uri")
        }

        // 只允许只读访问
        if (mode != "r") {
            throw FileNotFoundException("ApkFileProvider 不支持写模式: $mode")
        }

        val relativePath = uri.lastPathSegment ?: throw FileNotFoundException("缺少文件名: $uri")
        val file = resolveCacheFile(ctx, relativePath)

        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    companion object {
        private const val MIME_TYPE_APK = "application/vnd.android.package-archive"

        private fun authority(context: Context): String =
            context.packageName + ".FileProvider"

        /**
         * 生成指向 cacheDir 内文件的 content Uri。
         */
        fun getUriForFile(context: Context, file: File): Uri {
            val relativePath = relativePathInCache(context, file)
            return Uri.Builder()
                .scheme("content")
                .authority(authority(context))
                .appendPath(relativePath)
                .build()
        }

        /**
         * 计算文件相对 cacheDir 的路径，并校验其确实位于 cacheDir 内。
         */
        private fun relativePathInCache(context: Context, file: File): String {
            val cacheDir = context.cacheDir.canonicalFile
            val canonicalFile = file.canonicalFile
            val prefix = cacheDir.path + File.separator

            if (!canonicalFile.path.startsWith(prefix)) {
                throw IllegalArgumentException("文件不在缓存目录内: $file")
            }

            return canonicalFile.path.substring(prefix.length)
        }

        /**
         * 由相对路径还原文件，并再次校验规范化路径，防止目录穿越。
         */
        private fun resolveCacheFile(context: Context, relativePath: String): File {
            if (relativePath.isEmpty()) {
                throw FileNotFoundException("文件名为空")
            }

            val cacheDir = context.cacheDir.canonicalFile
            val file = File(cacheDir, relativePath).canonicalFile
            val prefix = cacheDir.path + File.separator

            if (!file.path.startsWith(prefix) || !file.isFile) {
                throw FileNotFoundException("文件不存在或不允许访问: $relativePath")
            }

            return file
        }
    }
}
