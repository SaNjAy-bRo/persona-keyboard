# Persona Keyboard

An Android keyboard with offline autocorrect, the full Unicode emoji set, GIFs, stickers and a Gemini-powered
AI button that rewrites or replies in four personalities.

A Rust typing engine (dictionary, autocorrect, prediction, learning) with a Kotlin + Jetpack Compose keyboard
and settings app on top, the same split Gboard and AOSP use. minSdk 26 (Android 8.0), targetSdk 35.

## Features

**Typing**
- QWERTY, QWERTZ, AZERTY, Colemak, Dvorak; optional number row; numpad and phone pad for number fields
- Autocorrect tuned for touch typing (neighbouring keys, doubled/missing letters, swapped letters, `dont → don't`,
  `i → I`); press ⌫ right after a correction to undo it, and the word is learned
- Suggestions + completions, next-word predictions learned from your own typing, emoji suggestions (`fire → 🔥`)
- Auto-capitalisation, double-space full stop, smart punctuation spacing after a picked suggestion
- Long-press any key for accents and symbols (slide to choose); corner hints show what's there
- Swipe the space bar to move the cursor
- Swipe left from ⌫ to select words (live highlight in the text field), release to delete; slide to the
  far left to clear everything. An **Undo** chip restores it. Holding ⌫ accelerates to whole words.
- Multi-touch rollover, slide-to-correct between keys, key preview bubbles, press animations
- Touch-aware correction: a tap on the border between two keys is read either way, whichever makes a word
- Landscape keeps to just over half the screen (counting the system strip), with its own height and padding
  settings and an optional split layout for two thumbs; key labels scale with key height, so large font or
  display sizes never crowd them
- Email/URL fields get `@`, `/` and `.com` keys; password fields disable suggestions, learning and AI

**Emoji, GIFs, stickers**
- All Unicode Emoji 18.0 emoji (1,923 + skin tones), category tabs, recents, keyword search
  (`lol`, `party`…), remembered skin tone per emoji, emoticons tab
- Emoji that the phone's font can't draw are hidden automatically (no empty boxes)
- GIFs and stickers from **GIPHY** or **KLIPY** (the Tenor API was shut down in June 2026), with trending,
  quick searches, infinite scroll; sent as real images in apps that support it (WhatsApp, Telegram,
  Messages…), or as a link otherwise
- **My stickers**: turn your own photos/GIFs into stickers

**AI (Gemini)**
- ✨ AI button: Rewrite your text in 4 personalities, Reply to a copied message, Fix grammar,
  Translate, Ask AI
- 12 built-in personalities (Professional, Friendly, Funny, Short, Flirty, Savage, Hinglish…) plus your own;
  choose which 4 appear
- One structured-JSON request returns all 4 replies; tap a card to replace the text, or Insert/Copy
- Model picker loads the models your key can use; default `gemini-flash-lite-latest`

**Clipboard**: history with pin/delete, one-tap paste chip for what you just copied, skips sensitive clips.

**Customisation**: 10 themes + Auto light/dark + Material You + fully custom colours, background photo with
dim, key corner radius, gaps, borders, shadows, label size, keyboard height, bottom padding, one-handed mode,
vibration and sound strength, long-press delay. A live preview updates as you change things.

## Build & install

Requirements: JDK 17, Android SDK 35 with NDK 29.0.14206865, and Rust with the Android targets:

```bash
curl https://sh.rustup.rs -sSf | sh
rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android
cargo install cargo-ndk
```

Gradle builds the Rust engine (`native/`) for phones and emulators before packaging.

```bash
./gradlew assembleRelease          # app/build/outputs/apk/release/app-release.apk
adb install -r app/build/outputs/apk/release/app-release.apk
```

Or copy the APK to your phone and open it (allow "install unknown apps"). The release build is signed with
the debug key so it installs directly; use your own keystore before publishing to Play.

Then open **Persona Keyboard** → *Enable* → *Switch*.

## API keys (all free tiers)

| Feature | Where | Paste into |
|---|---|---|
| AI | https://aistudio.google.com/apikey | Settings → AI assistant |
| GIFs/stickers (GIPHY) | https://developers.giphy.com/dashboard/ | Settings → GIFs & stickers |
| GIFs/stickers (KLIPY) | https://partner.klipy.com | Settings → GIFs & stickers |

Keys are encrypted with Android Keystore. Typed text never leaves the phone except when you tap ✨ AI
(sent to Google with your key) or search GIFs (sent to the chosen provider). On Gemini's free tier, Google may
use requests to improve its products.

## Project layout

```
app/src/main/java/com/persona/keyboard/
  ime/          PersonaIME (InputMethodService + Compose host), KeyboardEngine (all text logic), state
  ui/keyboard/  KeyGrid (keys + touch), toolbar, emoji / GIF / clipboard / AI panels
  dictionary/   Kotlin handle on the Rust engine (NativeCore, JNI)
native/         Rust engine: word list, touch-aware autocorrect (weighted Damerau-Levenshtein), prediction, learning
  emoji/ media/ clipboard/ ai/   data sources
  settings/     settings app (Compose)
tools/gen_assets.py   regenerates app/src/main/assets from Unicode, CLDR and word-frequency data
```

Run the tests with `./gradlew testDebugUnitTest` (Kotlin, against the real Rust engine) and
`cargo test` in `native/`.

## Regenerating assets

```bash
curl -LO https://unicode.org/Public/emoji/latest/emoji-test.txt
curl -L -o annotations.json https://raw.githubusercontent.com/unicode-org/cldr-json/main/cldr-json/cldr-annotations-full/annotations/en/annotations.json
curl -L -o annotations_derived.json https://raw.githubusercontent.com/unicode-org/cldr-json/main/cldr-json/cldr-annotations-derived-full/annotationsDerived/en/annotations.json
curl -LO https://raw.githubusercontent.com/hermitdave/FrequencyWords/master/content/2018/en/en_50k.txt
python3 tools/gen_assets.py emoji-test.txt annotations.json annotations_derived.json en_50k.txt app/src/main/assets /usr/share/dict/words
```

The word list and misspelling list come from `tools/gen_words.py` (run it after `gen_assets.py`; it needs
`pip install wordfreq`, dwyl/english-words `words_alpha.txt`, codespell's `dictionary.txt` and Wikipedia's
"common misspellings for machines" list):

```bash
python3 tools/gen_words.py words_alpha.txt codespell.txt wiki_typos.txt \
  app/src/main/java/com/persona/keyboard/dictionary/ChatWords.kt app/src/main/assets
```

## Updates

The app updates itself from this repository's GitHub releases. Each release carries the APK and an `update.json`
(`versionCode`, `versionName`, `url`, `sha256`, and optional `notes`: a few lines on what changed, shown in the
"update ready" notice). The app checks the feed in the background every few hours (Settings → Updates),
verifies the download's hash, package name and signing certificate, then installs it: silently on Android 12+
once "Install unknown apps" is allowed for Persona, with a confirmation on older versions.
Every release must be signed with the same key as the installed app.

A notice tells the person when an update is ready and again once it is installed. The installed notice shows
`update/WhatsNew.kt`, which is part of the app so it works whichever version the phone updated from: rewrite it
for every release. The notices need the notification permission, which the app asks for once after setup.

## Credits

Emoji data © Unicode, Inc. (Unicode License v3). Word frequencies from wordfreq by Robyn Speer (CC BY-SA 4.0).
Misspelling pairs from codespell and Wikipedia (CC BY-SA). GIFs powered by GIPHY / KLIPY.
