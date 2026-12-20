package com.persona.keyboard

import android.app.Application
import android.os.Build
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.persona.keyboard.ai.GeminiClient
import com.persona.keyboard.clipboard.ClipboardRepository
import com.persona.keyboard.core.MediaProviderId
import com.persona.keyboard.core.SecureStore
import com.persona.keyboard.core.SettingsStore
import com.persona.keyboard.dictionary.Dictionary
import com.persona.keyboard.emoji.EmojiRepository
import com.persona.keyboard.layout.Layouts
import com.persona.keyboard.media.MediaRepository
import com.persona.keyboard.update.Updater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class PersonaApp : Application(), ImageLoaderFactory {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var settings: SettingsStore
        private set
    lateinit var secure: SecureStore
        private set
    lateinit var dictionary: Dictionary
        private set
    lateinit var emoji: EmojiRepository
        private set
    lateinit var clipboard: ClipboardRepository
        private set
    lateinit var media: MediaRepository
        private set
    lateinit var gemini: GeminiClient
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        settings = SettingsStore(this)
        secure = SecureStore(this)
        dictionary = Dictionary({ assets.open("words_en.tsv") }, { filesDir }, { assets.open("typos_en.tsv") })
        emoji = EmojiRepository(this)
        clipboard = ClipboardRepository(this, { settings.value.clipboardMax }, { settings.value.clipboardHistory })
        media = MediaRepository(
            this,
            provider = { settings.value.mediaProvider },
            apiKey = { secure.get(if (it == MediaProviderId.GIPHY) SecureStore.GIPHY else SecureStore.KLIPY) },
            rating = { settings.value.contentRating },
        )
        gemini = GeminiClient { secure.get(SecureStore.GEMINI) }
        appScope.launch {
            dictionary.load()
            // Touch correction follows the letter layout in use (QWERTY, AZERTY, …).
            settings.flow.map { it.layoutId }.distinctUntilChanged().collect { id ->
                dictionary.setLayout((Layouts.letterLayouts.firstOrNull { it.id == id } ?: Layouts.letterLayouts.first()).rows)
            }
        }
        appScope.launch { emoji.load() }
        Updater.schedule(this)
        Updater.announceIfUpdated(this)
        // Also look for an update when the app starts, at most every few hours.
        appScope.launch {
            val prefs = getSharedPreferences("update", MODE_PRIVATE)
            val now = System.currentTimeMillis()
            if (settings.value.autoUpdate && now - prefs.getLong("checked", 0) > 3 * 60 * 60 * 1000L && Updater.networkAllowed(this@PersonaApp)) {
                prefs.edit().putLong("checked", now).apply()
                Updater.check(this@PersonaApp, manual = false)
            }
        }
    }

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .components {
            if (Build.VERSION.SDK_INT >= 28) add(ImageDecoderDecoder.Factory()) else add(GifDecoder.Factory())
        }
        .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.15).build() }
        .diskCache { DiskCache.Builder().directory(cacheDir.resolve("coil")).maxSizeBytes(80L * 1024 * 1024).build() }
        .crossfade(true)
        .build()

    companion object {
        lateinit var instance: PersonaApp
            private set
    }
}
