# Keep the IME service and settings entry points referenced from the manifest/XML.
-keep class com.persona.keyboard.ime.PersonaIME { *; }

# The Rust engine looks up its JNI functions by class and method name.
-keep class com.persona.keyboard.dictionary.NativeCore { native <methods>; }
