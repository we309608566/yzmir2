package com.example.mir2tester

import android.graphics.Bitmap
import android.content.ContentResolver
import androidx.documentfile.provider.DocumentFile
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

/**
 * SAF adapter around the native Java WIX/WIL decoder.
 * A content:// URI is not a filesystem path: WIL bytes are streamed into an app-cache
 * file before memory mapping, so providers such as the Android document picker work.
 */
class WilDecoder(
    private val resolver: ContentResolver,
    private val wixFile: DocumentFile,
    private val wilFile: DocumentFile
) : AutoCloseable {
    data class ImageInfo(
        val index: Int, val width: Int, val height: Int,
        val offsetX: Int, val offsetY: Int, val bits: Int
    )
    data class LibraryInfo(
        val title: String, val count: Int, val colorCount: Int,
        val paletteSize: Int, val images: List<ImageInfo>
    )

    private var engine: Mir2WixWilReader? = null
    private var cachedWil: File? = null
    var info: LibraryInfo? = null
        private set

    @Synchronized
    fun load(maxBytes: Int = 128 * 1024 * 1024): LibraryInfo {
        require(wixFile.exists() && wixFile.isFile) { "WIX 文件不存在：${wixFile.name}" }
        require(wilFile.exists() && wilFile.isFile) { "WIL 文件不存在：${wilFile.name}" }

        val wix = readAll(wixFile, 32 * 1024 * 1024)
        val declaredLength = wilFile.length()
        require(declaredLength <= 0L || declaredLength <= maxBytes.toLong()) {
            "文件过大：${wilFile.name}（$declaredLength 字节）"
        }

        val mappedFile = File.createTempFile("mir2-wil-", ".wil", resolverCacheDir())
        try {
            val input = resolver.openInputStream(wilFile.uri)
                ?: throw IllegalArgumentException("无法打开文件：${wilFile.name}")
            input.use { source ->
                FileOutputStream(mappedFile).use { target ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val n = source.read(buffer)
                        if (n < 0) break
                        total += n
                        require(total <= maxBytes.toLong()) {
                            "读取超过大小限制：${wilFile.name}（$total 字节）"
                        }
                        target.write(buffer, 0, n)
                    }
                    target.fd.sync()
                }
            }

            val reader = Mir2WixWilReader.open(wix, mappedFile, Mir2Palette.rgba())
            val images = ArrayList<ImageInfo>(reader.imageCount())
            for (i in 0 until reader.imageCount()) {
                val im = reader.imageInfo(i)
                images.add(
                    if (im == null) ImageInfo(i, 0, 0, 0, 0, 0)
                    else ImageInfo(i, im.width, im.height, im.px, im.py, im.bits)
                )
            }

            cachedWil?.delete()
            cachedWil = mappedFile
            engine = reader
            val result = LibraryInfo(wixFile.name ?: "WIL", reader.imageCount(), 256, 1024, images)
            info = result
            return result
        } catch (failure: Exception) {
            mappedFile.delete()
            throw failure
        }
    }

    fun decode(index: Int): Bitmap {
        val decoder = engine ?: throw IllegalStateException("请先加载 WIL/WIX")
        return decoder.decode(index) ?: Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
    }

    private fun resolverCacheDir(): File {
        // ContentResolver has no cache directory; use the app's private cache through
        // the DocumentFile URI owner context supplied by the activity's cache provider.
        return cacheDirectory
    }

    /** Set by the caller to its private cache directory before load(). */
    var cacheDirectory: File = File(System.getProperty("java.io.tmpdir") ?: ".", "mir2-cache")
        set(value) {
            require(value.exists() || value.mkdirs()) { "无法创建缓存目录：$value" }
            field = value
        }

    private fun readAll(file: DocumentFile, maxBytes: Int): ByteArray {
        require(file.exists() && file.isFile) { "文件不存在：${file.name}" }
        require(file.length() <= maxBytes.toLong()) { "文件过大：${file.name}（${file.length()} 字节）" }
        val input = resolver.openInputStream(file.uri)
            ?: throw IllegalArgumentException("无法打开文件：${file.name}")
        input.use {
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = it.read(buffer)
                if (n < 0) break
                require(out.size().toLong() + n <= maxBytes.toLong()) {
                    "读取超过大小限制：${file.name}"
                }
                out.write(buffer, 0, n)
            }
            return out.toByteArray()
        }
    }

    @Synchronized
    override fun close() {
        engine = null
        info = null
        cachedWil?.delete()
        cachedWil = null
    }
}
