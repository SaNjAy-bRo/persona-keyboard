package com.persona.keyboard.media

import android.content.ClipDescription
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.core.content.FileProvider
import androidx.core.view.inputmethod.EditorInfoCompat
import androidx.core.view.inputmethod.InputConnectionCompat
import androidx.core.view.inputmethod.InputContentInfoCompat
import com.persona.keyboard.core.MediaProviderId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

enum class MediaKind { GIF, STICKER }

data class MediaItem(
    val id: String,
    val previewUrl: String,
    val sendUrl: String,
    val width: Int,
    val height: Int,
    val shareUrl: String?,
    val mime: String = "image/gif",
    /** Set for the user's own stickers. */
    val localFile: File? = null,
)

data class MediaPage(val items: List<MediaItem>, val nextCursor: Int?)

class MediaException(message: String, val needsKey: Boolean = false) : Exception(message)

enum class CommitResult { SENT, LINK_INSERTED, UNSUPPORTED, FAILED }

class MediaRepository(
    private val context: Context,
    private val provider: () -> MediaProviderId,
    private val apiKey: (MediaProviderId) -> String,
    private val rating: () -> String,
) {
    private val customerId: String by lazy {
        val prefs = context.getSharedPreferences("media", Context.MODE_PRIVATE)
        prefs.getString("cid", null) ?: UUID.randomUUID().toString().also { prefs.edit().putString("cid", it).apply() }
    }
    private val mediaDir get() = File(context.cacheDir, "media").apply { mkdirs() }
    val stickerDir get() = File(context.filesDir, "stickers").apply { mkdirs() }

    // ---------- remote ----------

    suspend fun load(kind: MediaKind, query: String, cursor: Int = 0): MediaPage = withContext(Dispatchers.IO) {
        val p = provider()
        val key = apiKey(p)
        if (key.isBlank()) throw MediaException("Add a ${p.label} API key in Persona settings → GIFs & Stickers", needsKey = true)
        when (p) {
            MediaProviderId.GIPHY -> giphy(key, kind, query, cursor)
            MediaProviderId.KLIPY -> klipy(key, kind, query, cursor)
        }
    }

    private fun giphy(key: String, kind: MediaKind, query: String, offset: Int): MediaPage {
        val type = if (kind == MediaKind.GIF) "gifs" else "stickers"
        val endpoint = if (query.isBlank()) "trending" else "search"
        val url = "https://api.giphy.com/v1/$type/$endpoint?api_key=${enc(key)}&limit=$PAGE&offset=$offset" +
            "&rating=${enc(rating())}&bundle=messaging_non_clips" + (if (query.isNotBlank()) "&q=${enc(query)}&lang=en" else "")
        val json = getJson(url)
        val data = json.optJSONArray("data") ?: return MediaPage(emptyList(), null)
        val items = (0 until data.length()).mapNotNull { i ->
            val o = data.optJSONObject(i) ?: return@mapNotNull null
            val images = o.optJSONObject("images") ?: return@mapNotNull null
            val preview = images.optJSONObject("fixed_width_small") ?: images.optJSONObject("fixed_width") ?: return@mapNotNull null
            val send = images.optJSONObject("downsized") ?: images.optJSONObject("fixed_width") ?: preview
            MediaItem(
                id = o.optString("id"),
                previewUrl = preview.optString("webp").ifEmpty { preview.optString("url") },
                sendUrl = send.optString("url"),
                width = preview.optString("width").toIntOrNull() ?: 100,
                height = preview.optString("height").toIntOrNull() ?: 100,
                shareUrl = o.optString("url").ifEmpty { null },
            )
        }
        val pagination = json.optJSONObject("pagination")
        val next = offset + (pagination?.optInt("count") ?: items.size)
        val total = pagination?.optInt("total_count") ?: 0
        return MediaPage(items, if (items.isNotEmpty() && next < total) next else null)
    }

    private fun klipy(key: String, kind: MediaKind, query: String, page: Int): MediaPage {
        val type = if (kind == MediaKind.GIF) "gifs" else "stickers"
        val p = page.coerceAtLeast(1)
        val endpoint = if (query.isBlank()) "trending" else "search"
        val url = "https://api.klipy.com/api/v1/${enc(key)}/$type/$endpoint?page=$p&per_page=$PAGE" +
            "&customer_id=$customerId&locale=en" + (if (query.isNotBlank()) "&q=${enc(query)}" else "")
        val json = getJson(url)
        val container = json.optJSONObject("data") ?: return MediaPage(emptyList(), null)
        val data = container.optJSONArray("data") ?: return MediaPage(emptyList(), null)
        val items = (0 until data.length()).mapNotNull { i ->
            val o = data.optJSONObject(i) ?: return@mapNotNull null
            val file = o.optJSONObject("file") ?: return@mapNotNull null
            fun pick(size: String): JSONObject? = file.optJSONObject(size)?.let { it.optJSONObject("gif") ?: it.optJSONObject("webp") }
            val preview = pick("sm") ?: pick("xs") ?: pick("md") ?: return@mapNotNull null
            val send = pick("md") ?: pick("hd") ?: preview
            MediaItem(
                id = o.optString("id", o.optString("slug")),
                previewUrl = preview.optString("url"),
                sendUrl = send.optString("url"),
                width = preview.optInt("width", 100),
                height = preview.optInt("height", 100),
                shareUrl = send.optString("url"),
            )
        }
        val hasNext = container.optBoolean("has_next", items.size >= PAGE)
        return MediaPage(items, if (hasNext && items.isNotEmpty()) p + 1 else null)
    }

    private fun getJson(url: String): JSONObject {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12_000; readTimeout = 20_000
        }
        try {
            val code = conn.responseCode
            if (code == 401 || code == 403) throw MediaException("Your ${provider().label} API key is invalid", needsKey = true)
            if (code == 429) throw MediaException("Too many requests — try again in a minute")
            if (code !in 200..299) throw MediaException("Couldn't load (error $code)")
            return JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
        } catch (e: IOException) {
            throw MediaException("No connection. Check your internet.")
        } finally {
            conn.disconnect()
        }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    // ---------- sending ----------

    fun supports(editorInfo: EditorInfo?, mime: String): Boolean {
        val types = editorInfo?.let { EditorInfoCompat.getContentMimeTypes(it) } ?: return false
        return types.any { ClipDescription.compareMimeTypes(mime, it) }
    }

    /**
     * Sends a GIF or sticker as real rich content (like Gboard). Falls back to inserting a link when
     * the app doesn't accept images.
     */
    suspend fun commit(item: MediaItem, ic: InputConnection?, editorInfo: EditorInfo?): CommitResult {
        ic ?: return CommitResult.FAILED
        if (!supports(editorInfo, item.mime)) {
            val link = item.shareUrl ?: return CommitResult.UNSUPPORTED
            ic.commitText(link, 1)
            return CommitResult.LINK_INSERTED
        }
        val file = item.localFile ?: withContext(Dispatchers.IO) { download(item) } ?: return CommitResult.FAILED
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.media", file)
        val info = InputContentInfoCompat(uri, ClipDescription(item.id, arrayOf(item.mime)), item.shareUrl?.let(Uri::parse))
        val ok = InputConnectionCompat.commitContent(ic, editorInfo!!, info, InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null)
        return if (ok) CommitResult.SENT else CommitResult.FAILED
    }

    private fun download(item: MediaItem): File? = runCatching {
        cleanCache()
        val ext = if (item.mime.endsWith("png")) "png" else if (item.mime.endsWith("webp")) "webp" else "gif"
        val out = File(mediaDir, "${item.id.hashCode().toUInt()}.$ext")
        if (out.exists() && out.length() > 0) return@runCatching out
        val conn = URL(item.sendUrl).openConnection() as HttpURLConnection
        conn.connectTimeout = 12_000; conn.readTimeout = 30_000
        conn.inputStream.use { input -> out.outputStream().use { input.copyTo(it) } }
        conn.disconnect()
        out
    }.getOrNull()

    private fun cleanCache() {
        val cutoff = System.currentTimeMillis() - 24 * 3600_000L
        mediaDir.listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.delete() }
    }

    // ---------- the user's own stickers ----------

    fun localStickers(): List<MediaItem> =
        stickerDir.listFiles()?.filter { it.extension == "png" || it.extension == "gif" }
            ?.sortedByDescending { it.lastModified() }
            ?.map { f ->
                MediaItem(f.name, f.toURI().toString(), f.toURI().toString(), 1, 1, null,
                    mime = if (f.extension == "gif") "image/gif" else "image/png", localFile = f)
            }.orEmpty()

    /** Imports an image as a sticker: GIFs are kept animated, everything else becomes a 512px PNG. */
    suspend fun importSticker(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val type = resolver.getType(uri).orEmpty()
            val name = "s_${System.currentTimeMillis()}"
            if (type == "image/gif") {
                resolver.openInputStream(uri)!!.use { input -> File(stickerDir, "$name.gif").outputStream().use { input.copyTo(it) } }
            } else {
                val bitmap = resolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it) } ?: return@runCatching false
                val scale = 512f / maxOf(bitmap.width, bitmap.height)
                val scaled = if (scale < 1f) Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt(), (bitmap.height * scale).toInt(), true) else bitmap
                File(stickerDir, "$name.png").outputStream().use { scaled.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            true
        }.getOrDefault(false)
    }

    fun deleteSticker(item: MediaItem) { item.localFile?.delete() }

    companion object { private const val PAGE = 30 }
}

val MediaProviderId.label: String get() = when (this) {
    MediaProviderId.GIPHY -> "GIPHY"
    MediaProviderId.KLIPY -> "KLIPY"
}
