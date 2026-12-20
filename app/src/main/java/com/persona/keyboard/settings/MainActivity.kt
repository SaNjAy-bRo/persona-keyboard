package com.persona.keyboard.settings

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import android.content.Context
import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.GifBox
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Spellcheck
import androidx.compose.material3.Button
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.persona.keyboard.PersonaApp
import com.persona.keyboard.theme.KeyboardTheme

enum class Screen(val title: String) {
    HOME("Persona Keyboard"), APPEARANCE("Theme & style"), LAYOUT("Layout & top bar"), TYPING("Typing & autocorrect"),
    AI("AI assistant"), MEDIA("GIFs & stickers"), STICKERS("My stickers"), CLIPBOARD("Clipboard"),
    DICTIONARY("Personal dictionary"), UPDATES("Updates"), ABOUT("About & privacy"),
}

class MainActivity : ComponentActivity() {
    private var startScreen by mutableStateOf(Screen.HOME)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        startScreen = screenFrom(intent)
        setContent { PersonaSettingsTheme { SettingsApp(startScreen) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        startScreen = screenFrom(intent)
    }

    private fun screenFrom(intent: Intent?): Screen {
        val name = intent?.getStringExtra(EXTRA_SCREEN) ?: return Screen.HOME
        return Screen.entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: Screen.HOME
    }

    override fun onResume() { super.onResume(); isResumed = true }
    override fun onPause() { isResumed = false; super.onPause() }

    companion object {
        const val EXTRA_SCREEN = "screen"
        @Volatile var isResumed = false
    }
}

/** The settings app uses the keyboard's own palette and Light/Dark mode, so both always match. */
@Composable
fun PersonaSettingsTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val settings by PersonaApp.instance.settings.flow.collectAsState()
    isSystemInDarkTheme() // re-read when the system mode changes
    val uiMode = androidx.compose.ui.platform.LocalConfiguration.current.uiMode
    val scheme: ColorScheme = remember(settings, uiMode) {
        val dark = KeyboardTheme.isDark(settings, context)
        if (settings.themeId == KeyboardTheme.MATERIAL_YOU && Build.VERSION.SDK_INT >= 31) {
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        } else {
            // Custom colours define a single look; other palettes follow the mode.
            KeyboardTheme.resolve(settings.copy(gradientBackground = false, pureBlack = false), context).toColorScheme()
        }
    }
    val activity = context as? ComponentActivity
    val dark = scheme.background.luminance() < 0.4f
    DisposableEffect(dark) {
        activity?.enableEdgeToEdge(
            statusBarStyle = if (dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = if (dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        onDispose { }
    }
    MaterialTheme(colorScheme = scheme) {
        // A Surface gives every text and icon below it the right colour for the mode. Without one, text that sets no
        // colour of its own is drawn black, unreadable on the dark background.
        Surface(Modifier.fillMaxSize(), color = scheme.surface, contentColor = scheme.onSurface, content = content)
    }
}

@Composable
private fun SettingsApp(start: Screen) {
    val stack = remember(start) { mutableStateListOf(Screen.HOME).apply { if (start != Screen.HOME) add(start) } }
    val current = stack.last()
    BackHandler(enabled = stack.size > 1) { stack.removeAt(stack.lastIndex) }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding()) {
        if (current != Screen.HOME) {
            Row(Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ stack.removeAt(stack.lastIndex) }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
                Text(current.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            }
        }
        AnimatedContent(
            targetState = current,
            transitionSpec = {
                val forward = targetState.ordinal > initialState.ordinal || initialState == Screen.HOME
                (slideInHorizontally { if (forward) it / 4 else -it / 4 } + fadeIn()) togetherWith
                    (slideOutHorizontally { if (forward) -it / 4 else it / 4 } + fadeOut())
            },
            label = "screen",
            modifier = Modifier.weight(1f),
        ) { screen ->
            Box(Modifier.fillMaxSize().imePadding()) {
                when (screen) {
                    Screen.HOME -> HomeScreen { stack.add(it) }
                    Screen.APPEARANCE -> AppearanceScreen()
                    Screen.LAYOUT -> LayoutScreen()
                    Screen.TYPING -> TypingScreen()
                    Screen.AI -> AiScreen()
                    Screen.MEDIA -> MediaScreen { stack.add(Screen.STICKERS) }
                    Screen.STICKERS -> StickersScreen()
                    Screen.CLIPBOARD -> ClipboardScreen()
                    Screen.DICTIONARY -> DictionaryScreen()
                    Screen.UPDATES -> UpdatesScreen()
                    Screen.ABOUT -> AboutScreen()
                }
            }
        }
    }
}

@Composable
private fun HomeScreen(open: (Screen) -> Unit) {
    val context = LocalContext.current
    val imm = remember { context.getSystemService(InputMethodManager::class.java) }
    var enabled by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(false) }
    var notices by remember { mutableStateOf(true) }
    fun refresh() {
        notices = androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()
        enabled = imm.enabledInputMethodList.any { it.packageName == context.packageName }
        selected = Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
            ?.startsWith(context.packageName) == true
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) refresh() }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    // The picker doesn't resume the activity, so also refresh when the window regains focus.
    val view = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(view) {
        val l = android.view.ViewTreeObserver.OnWindowFocusChangeListener { if (it) refresh() }
        view.viewTreeObserver.addOnWindowFocusChangeListener(l)
        onDispose { view.viewTreeObserver.removeOnWindowFocusChangeListener(l) }
    }

    // Update notices need the notification permission on Android 13+. Ask once, on the first visit after the keyboard
    // is set up (asking during setup would stack two system screens); after that a card offers it.
    val prefs = remember { context.getSharedPreferences("update", Context.MODE_PRIVATE) }
    val askNotices = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh() }
    LaunchedEffect(enabled, selected) {
        if (Build.VERSION.SDK_INT >= 33 && enabled && selected && !notices && !prefs.getBoolean(ASKED_NOTICES, false)) {
            prefs.edit().putBoolean(ASKED_NOTICES, true).apply()
            askNotices.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding()) {
        // Hero
        Box(
            Modifier.padding(16.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.primaryContainer)
                .padding(22.dp),
        ) {
            Column {
                Text("Persona Keyboard", color = MaterialTheme.colorScheme.onPrimaryContainer, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                Text("Your AI keyboard", color = MaterialTheme.colorScheme.primary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(10.dp))
                Text(
                    "Smart autocorrect · every emoji · GIFs & stickers · 4 AI personalities for every reply",
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f), fontSize = 13.sp,
                )
            }
        }

        if (!enabled || !selected) {
            SettingsCard {
                Column(Modifier.padding(18.dp)) {
                    Text("Set up in 2 steps", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(12.dp))
                    SetupStep(1, "Enable Persona Keyboard", "Turn it on in your phone's keyboard list", done = enabled) {
                        context.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
                    }
                    Spacer(Modifier.height(10.dp))
                    SetupStep(2, "Switch to Persona", "Choose it as your current keyboard", done = selected, enabledStep = enabled) {
                        imm.showInputMethodPicker()
                    }
                }
            }
        }

        if (enabled && selected && !notices) {
            SettingsCard {
                SettingRow(
                    "Update notices are off",
                    "Turn them on to hear when a new version is ready or installed",
                    Icons.Outlined.NotificationsOff,
                ) {
                    val activity = context as? ComponentActivity
                    val canAsk = Build.VERSION.SDK_INT >= 33 && (
                        !prefs.getBoolean(ASKED_NOTICES, false) ||
                            activity?.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) == true
                        )
                    if (canAsk) {
                        prefs.edit().putBoolean(ASKED_NOTICES, true).apply()
                        askNotices.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        // Android won't ask again once declined twice, so open the app's notification settings.
                        context.startActivity(
                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                        )
                    }
                }
            }
        }

        SectionTitle("Try it")
        var test by rememberSaveable { mutableStateOf("") }
        OutlinedTextField(
            test, { test = it }, Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
            placeholder = { Text("Type here to test your keyboard…") }, shape = RoundedCornerShape(16.dp), minLines = 2,
        )

        SectionTitle("Customize")
        val items = listOf(
            Triple(Screen.APPEARANCE, Icons.Outlined.Palette, "Light & dark, colour palettes, fonts, key style"),
            Triple(Screen.LAYOUT, Icons.Outlined.Keyboard, "QWERTY & more, height, padding, top bar tools"),
            Triple(Screen.TYPING, Icons.Outlined.Spellcheck, "Autocorrect, suggestions, gestures, sound & vibration"),
            Triple(Screen.AI, Icons.Outlined.AutoAwesome, "Gemini key, model, personalities"),
            Triple(Screen.MEDIA, Icons.Outlined.GifBox, "GIF provider, content filter, your stickers"),
            Triple(Screen.CLIPBOARD, Icons.Outlined.ContentPaste, "History, pinned clips"),
            Triple(Screen.DICTIONARY, Icons.Outlined.MenuBook, "Words Persona has learned"),
            Triple(Screen.UPDATES, Icons.Outlined.SystemUpdate, "Version ${com.persona.keyboard.BuildConfig.VERSION_NAME} · automatic updates"),
            Triple(Screen.ABOUT, Icons.Outlined.Info, "Privacy, licences, reset"),
        )
        SettingsCard {
            items.forEachIndexed { i, (screen, icon, sub) ->
                SettingRow(screen.title, sub, icon) { open(screen) }
                if (i < items.lastIndex) Divider()
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

private const val ASKED_NOTICES = "askedNotices"

@Composable
private fun SetupStep(n: Int, title: String, subtitle: String, done: Boolean, enabledStep: Boolean = true, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(34.dp).clip(CircleShape)
                .background(if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            if (done) Icon(Icons.Outlined.CheckCircle, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(20.dp))
            else Text("$n", fontWeight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            // Below the text rather than beside it, so a narrow or floating window never squeezes the words.
            if (!done) Button(onClick = onClick, enabled = enabledStep, modifier = Modifier.padding(top = 8.dp)) {
                Text(if (n == 1) "Enable" else "Switch")
            }
        }
    }
}
