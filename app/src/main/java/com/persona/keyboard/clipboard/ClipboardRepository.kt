package com.persona.keyboard.clipboard

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class ClipItem(val text: String, val time: Long, val pinned: Boolean = false)

/** Clipboard history. Android only lets the active keyboard read the clipboard, so this fills while typing. */
class ClipboardRepository(private val context: Context, private val maxItems: () -> Int, private val enabled: () -> Boolean) {
    private val manager = context.getSystemService(ClipboardManager::class.java)
    private val file get() = File(context.filesDir, "clipboard.json")
    private val _items = MutableStateFlow(load())
    val items: StateFlow<List<ClipItem>> = _items

    /** The most recent copy, if it happened just now — offered as a one-tap paste chip. */
    val freshClip = MutableStateFlow<ClipItem?>(null)

    private val listener = ClipboardManager.OnPrimaryClipChangedListener { capture() }
    private var listening = false

    fun startListening() {
        if (!listening) { manager.addPrimaryClipChangedListener(listener); listening = true }
    }

    fun stopListening() {
        if (listening) { manager.removePrimaryClipChangedListener(listener); listening = false }
    }

    fun capture() {
        val clip = runCatching { manager.primaryClip }.getOrNull() ?: return
        if (isSensitive(clip.description)) return
        val text = clip.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
        if (text.isNullOrEmpty() || text.length > 5000) return
        val item = ClipItem(text, System.currentTimeMillis())
        freshClip.value = item
        if (!enabled()) return
        val existing = _items.value.firstOrNull { it.text == text }
        val rest = _items.value.filter { it.text != text }
        val list = listOf(item.copy(pinned = existing?.pinned == true)) + rest
        val pinned = list.filter { it.pinned }
        val unpinned = list.filter { !it.pinned }.take(maxItems())
        _items.value = list.filter { it in pinned || it in unpinned }
        save()
    }

    fun latestText(): String? = runCatching {
        manager.primaryClip?.takeIf { it.itemCount > 0 && !isSensitive(it.description) }
            ?.getItemAt(0)?.coerceToText(context)?.toString()
    }.getOrNull()?.takeIf { it.isNotBlank() }

    fun copy(text: String) {
        manager.setPrimaryClip(ClipData.newPlainText("text", text))
    }

    fun togglePin(item: ClipItem) {
        _items.value = _items.value.map { if (it == item) it.copy(pinned = !it.pinned) else it }
            .sortedWith(compareByDescending<ClipItem> { it.pinned }.thenByDescending { it.time })
        save()
    }

    fun remove(item: ClipItem) { _items.value = _items.value - item; save() }

    fun clearUnpinned() { _items.value = _items.value.filter { it.pinned }; save() }

    fun clearAll() { _items.value = emptyList(); freshClip.value = null; save() }

    private fun isSensitive(desc: ClipDescription?): Boolean {
        val extras: PersistableBundle = desc?.extras ?: return false
        return if (Build.VERSION.SDK_INT >= 33) extras.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE)
        else extras.getBoolean("android.content.extra.IS_SENSITIVE")
    }

    private fun load(): List<ClipItem> = runCatching {
        val arr = JSONArray(file.readText())
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            ClipItem(o.getString("t"), o.getLong("at"), o.optBoolean("p"))
        }
    }.getOrDefault(emptyList())

    private fun save() {
        runCatching {
            file.writeText(JSONArray().apply {
                _items.value.forEach { put(JSONObject().put("t", it.text).put("at", it.time).put("p", it.pinned)) }
            }.toString())
        }
    }
}
