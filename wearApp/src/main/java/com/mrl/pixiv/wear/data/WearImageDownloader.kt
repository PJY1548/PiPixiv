package com.mrl.pixiv.wear.data

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * 把作品大图保存到系统相册。
 *
 * 保存位置固定为 `Pictures/PiPixiv/`：
 * - 走 MediaStore，应用卸载后图片仍留在相册里，用户能正常看到；
 * - minSdk 30 已强制 scoped storage，写入自建目录**不需要任何存储权限**，
 *   因此清单里也不必声明 `WRITE_EXTERNAL_STORAGE`。
 *
 * `i.pximg.net` 对缺少 `Referer` 的请求直接返回 403，
 * 所以这里不能复用系统的下载器，必须自己带请求头。
 */
class WearImageDownloader(private val context: Context) {

    /**
     * 下载并保存单张图片。
     *
     * @param url 图片地址，通常是详情的 large 尺寸。
     * @param fileName 不带扩展名的文件名，调用方用「作品 ID_页码」保证唯一。
     * @return 保存成功时返回相对路径，失败时返回异常，由界面层转成提示。
     */
    suspend fun saveToGallery(url: String, fileName: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(url.isNotEmpty()) { "图片地址为空" }
                val bytes = download(url)
                insertToMediaStore(bytes, fileName)
            }
        }

    /**
     * 下载原始字节。
     *
     * @throws IOException 状态码非 2xx 或读取失败时抛出。
     */
    private fun download(url: String): ByteArray {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = CONNECT_TIMEOUT_MILLIS
            readTimeout = READ_TIMEOUT_MILLIS
            // 缺少 Referer 会被 i.pximg.net 拒绝，这是 Pixiv 的防盗链策略。
            setRequestProperty("Referer", "https://www.pixiv.net/")
            setRequestProperty("User-Agent", USER_AGENT)
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("下载失败：HTTP $code")
            val out = ByteArrayOutputStream(INITIAL_BUFFER_BYTES)
            connection.inputStream.use { input ->
                val buffer = ByteArray(COPY_BUFFER_BYTES)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    out.write(buffer, 0, read)
                }
            }
            return out.toByteArray()
        } finally {
            connection.disconnect()
        }
    }

    /**
     * 写入 MediaStore，返回相对路径字符串。
     *
     * 图片先完整下载再写库，避免下载中途失败时在相册里留下 0 字节的残片。
     */
    private fun insertToMediaStore(bytes: ByteArray, fileName: String): String {
        val relativePath = "${Environment.DIRECTORY_PICTURES}/$ALBUM_NAME"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "$fileName.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, MIME_TYPE_JPEG)
            put(MediaStore.Images.Media.RELATIVE_PATH, relativePath)
            // 标记为待处理，写完后再置为已就绪；
            // 否则相册应用可能读到不完整的文件。
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }

        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("无法创建相册条目")

        try {
            val output = resolver.openOutputStream(uri) ?: throw IOException("无法写入相册")
            output.use { it.write(bytes) }
            resolver.update(
                uri,
                ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) },
                null,
                null,
            )
        } catch (error: Throwable) {
            // 写入失败要清掉占位条目，否则相册里会留一条打不开的空白记录。
            runCatching { resolver.delete(uri, null, null) }
            throw error
        }

        return "$relativePath/$fileName.jpg"
    }

    private companion object {
        const val ALBUM_NAME = "PiPixiv"
        const val MIME_TYPE_JPEG = "image/jpeg"
        const val USER_AGENT = "PiPixiv-Wear"
        const val CONNECT_TIMEOUT_MILLIS = 15_000
        const val READ_TIMEOUT_MILLIS = 30_000
        const val INITIAL_BUFFER_BYTES = 64 * 1024
        const val COPY_BUFFER_BYTES = 8 * 1024
    }
}
