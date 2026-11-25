package com.persona.keyboard.ime

import android.content.Context
import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.media.AudioManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.persona.keyboard.PersonaApp
import com.persona.keyboard.settings.MainActivity
import com.persona.keyboard.ui.keyboard.KeyboardRoot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

class PersonaIME : InputMethodService(), LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore = ViewModelStore()
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val state = KeyboardState()
    private lateinit var engine: KeyboardEngine
    lateinit var feedback: Feedback
        private set

    override fun onCreate() {
        super.onCreate()
        savedStateController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        engine = KeyboardEngine(this, state, scope)
        feedback = Feedback(this)
        PersonaApp.instance.clipboard.startListening()
    }

    override fun onCreateInputView(): View {
        window.window?.decorView?.let { decor ->
            decor.setViewTreeLifecycleOwner(this)
            decor.setViewTreeViewModelStoreOwner(this)
            decor.setViewTreeSavedStateRegistryOwner(this)
        }
        return ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@PersonaIME)
            setViewTreeViewModelStoreOwner(this@PersonaIME)
            setViewTreeSavedStateRegistryOwner(this@PersonaIME)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent { KeyboardRoot(engine, state, this@PersonaIME) }
        }
    }

    override fun onStartInput(attribute: EditorInfo, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        engine.onStartInput(attribute, restarting)
    }

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        engine.updateShift()
        com.persona.keyboard.update.Updater.keyboardVisible = true
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        // A downloaded update waits until the keyboard is closed, so typing is never interrupted.
        com.persona.keyboard.update.Updater.keyboardVisible = false
        if (PersonaApp.instance.settings.value.autoUpdate) com.persona.keyboard.update.Updater.install(this, manual = false)
    }

    override fun onFinishInput() {
        engine.onFinishInput()
        super.onFinishInput()
    }

    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int, candidatesStart: Int, candidatesEnd: Int,
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        engine.onUpdateSelection(newSelStart, newSelEnd, candidatesStart, candidatesEnd)
    }

    /** The keyboard never takes over the screen in landscape. */
    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onDestroy() {
        PersonaApp.instance.clipboard.stopListening()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        scope.cancel()
        viewModelStore.clear()
        super.onDestroy()
    }

    fun openSettings(screen: String? = null) {
        requestHideSelf(0)
        startActivity(Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            screen?.let { putExtra(MainActivity.EXTRA_SCREEN, it) }
        })
    }

    fun showImePicker() {
        getSystemService(InputMethodManager::class.java).showInputMethodPicker()
    }

    fun switchToPreviousIme() {
        if (Build.VERSION.SDK_INT >= 28) switchToPreviousInputMethod() else showImePicker()
    }
}

/** Key press vibration and click sounds, honouring the strengths chosen in settings. */
class Feedback(context: Context) {
    private val vibrator: Vibrator = if (Build.VERSION.SDK_INT >= 31) {
        context.getSystemService(VibratorManager::class.java).defaultVibrator
    } else {
        @Suppress("DEPRECATION") context.getSystemService(Vibrator::class.java)
    }
    private val audio = context.getSystemService(AudioManager::class.java)
    private val settings = PersonaApp.instance.settings

    enum class Sound { STANDARD, DELETE, SPACE, RETURN }

    fun keyPress(sound: Sound = Sound.STANDARD) {
        val s = settings.value
        if (s.vibration > 0) vibrate(s.vibration, light = false)
        if (s.sound > 0) {
            val fx = when (sound) {
                Sound.STANDARD -> AudioManager.FX_KEYPRESS_STANDARD
                Sound.DELETE -> AudioManager.FX_KEYPRESS_DELETE
                Sound.SPACE -> AudioManager.FX_KEYPRESS_SPACEBAR
                Sound.RETURN -> AudioManager.FX_KEYPRESS_RETURN
            }
            audio.playSoundEffect(fx, s.sound / 100f)
        }
    }

    /** Fainter tick for sliding between keys, popups and the space-bar cursor. */
    fun tick() {
        val s = settings.value.vibration
        if (s > 0) vibrate(s, light = true)
    }

    /**
     * A short, crisp tap rather than a buzz. Phones with a modern haptic motor (Android 11+) play the system's
     * "click" primitive scaled to the chosen strength; older ones get a predefined tick/click or a very short pulse.
     */
    private val hasPrimitives = Build.VERSION.SDK_INT >= 30 && runCatching {
        vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK, VibrationEffect.Composition.PRIMITIVE_LOW_TICK)
    }.getOrDefault(false)

    private fun vibrate(strength: Int, light: Boolean) {
        if (!vibrator.hasVibrator()) return
        val level = (strength / 100f).coerceIn(0.05f, 1f)
        val effect = when {
            hasPrimitives && Build.VERSION.SDK_INT >= 30 -> VibrationEffect.startComposition()
                .addPrimitive(
                    if (light) VibrationEffect.Composition.PRIMITIVE_LOW_TICK else VibrationEffect.Composition.PRIMITIVE_CLICK,
                    if (light) (level * 0.8f).coerceAtLeast(0.05f) else level,
                )
                .compose()
            Build.VERSION.SDK_INT >= 29 && (light || strength <= 50) -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
            Build.VERSION.SDK_INT >= 29 -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
            else -> {
                val duration = (if (light) 4 else 6) + strength / 20
                val amplitude = if (vibrator.hasAmplitudeControl()) (level * 255).toInt().coerceIn(1, 255) else VibrationEffect.DEFAULT_AMPLITUDE
                VibrationEffect.createOneShot(duration.toLong(), amplitude)
            }
        }
        runCatching { vibrator.vibrate(effect) }
    }
}
