//! JNI entry points for `com.persona.keyboard.dictionary.NativeCore`.
//!
//! Every call is wrapped so that a panic or JNI error returns a harmless default instead of crashing the keyboard.
//! The engine sits behind a read-write lock: suggestions (read) run in parallel; learning and saving (write) are short.

use crate::dict::{apply_case, write_files, Engine, Lexicon};
use jni::objects::{JByteArray, JClass, JFloatArray, JObject, JObjectArray, JString};
use jni::sys::{jboolean, jint, jlong, jobjectArray, jstring, JNI_FALSE, JNI_TRUE};
use jni::JNIEnv;
use std::panic::{catch_unwind, AssertUnwindSafe};
use std::sync::{Mutex, RwLock, RwLockReadGuard, RwLockWriteGuard};

/// One save at a time, so an older snapshot can never be written over a newer one.
static SAVING: Mutex<()> = Mutex::new(());

type Handle = RwLock<Engine>;

fn handle(h: jlong) -> Option<&'static Handle> {
    // SAFETY: `h` comes from `create`, which leaks a Box<Handle> that lives for the rest of the process.
    (h != 0).then(|| unsafe { &*(h as *const Handle) })
}

fn read(h: jlong) -> Option<RwLockReadGuard<'static, Engine>> {
    handle(h).map(|l| l.read().unwrap_or_else(|e| e.into_inner()))
}

fn write(h: jlong) -> Option<RwLockWriteGuard<'static, Engine>> {
    handle(h).map(|l| l.write().unwrap_or_else(|e| e.into_inner()))
}

fn guard<T>(default: T, f: impl FnOnce() -> Option<T>) -> T {
    catch_unwind(AssertUnwindSafe(f)).ok().flatten().unwrap_or(default)
}

fn string(env: &mut JNIEnv, s: &JString) -> Option<String> {
    if s.is_null() {
        return None;
    }
    env.get_string(s).ok().map(Into::into)
}

fn bool(b: bool) -> jboolean {
    if b {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

fn string_array(env: &mut JNIEnv, items: &[String]) -> Option<jobjectArray> {
    let class = env.find_class("java/lang/String").ok()?;
    let array = env.new_object_array(items.len() as i32, &class, JObject::null()).ok()?;
    for (i, item) in items.iter().enumerate() {
        let s = env.new_string(item).ok()?;
        env.set_object_array_element(&array, i as i32, &s).ok()?;
        env.delete_local_ref(s).ok()?;
    }
    Some(array.into_raw())
}

fn empty_array(env: &mut JNIEnv) -> jobjectArray {
    string_array(env, &[]).unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_persona_keyboard_dictionary_NativeCore_create(
    mut env: JNIEnv,
    _: JClass,
    dir: JString,
) -> jlong {
    guard(0, || {
        let dir = string(&mut env, &dir)?;
        Some(Box::into_raw(Box::new(RwLock::new(Engine::new(dir)))) as jlong)
    })
}

/// Parses the word list outside the lock (the slow part), then installs it with the user's words.
#[no_mangle]
pub extern "system" fn Java_com_persona_keyboard_dictionary_NativeCore_load(
    env: JNIEnv,
    _: JClass,
    h: jlong,
    words: JByteArray,
    typos: JByteArray,
) -> jboolean {
    guard(JNI_FALSE, || {
        let words = env.convert_byte_array(&words).ok()?;
        let typos = if typos.is_null() {
            None
        } else {
            env.convert_byte_array(&typos).ok()
        };
        let words = String::from_utf8_lossy(&words);
        let typos = typos.as_deref().map(String::from_utf8_lossy);
        let lex = Lexicon::parse(&words, typos.as_deref());
        write(h)?.install(lex);
        Some(JNI_TRUE)
    })
}

#[no_mangle]
pub extern "system" fn Java_com_persona_keyboard_dictionary_NativeCore_setLayout(
    mut env: JNIEnv,
    _: JClass,
    h: jlong,
    rows: JString,
) {
    guard((), || {
        let rows = string(&mut env, &rows)?;
        let rows: Vec<&str> = rows.split('\n').collect();
        write(h)?.set_layout(&rows);
        Some(())
    })
}

/// Returns `[autocorrect or "", word, word, …]`.
#[no_mangle]
pub extern "system" fn Java_com_persona_keyboard_dictionary_NativeCore_suggest(
    mut env: JNIEnv,
    _: JClass,
    h: jlong,
    typed: JString,
    allow_autocorrect: jboolean,
    cap_on_purpose: jboolean,
    taps: JFloatArray,
) -> jobjectArray {
    let out = guard(None, || {
        let typed = string(&mut env, &typed)?;
        let mut points = Vec::new();
        if !taps.is_null() {
            let n = env.get_array_length(&taps).ok()?;
            points = vec![0f32; n as usize];
            env.get_float_array_region(&taps, 0, &mut points).ok()?;
        }
        let s = read(h)?.suggest(
            &typed,
            allow_autocorrect != JNI_FALSE,
            cap_on_purpose != JNI_FALSE,
            &points,
        );
        let mut items = Vec::with_capacity(s.words.len() + 1);
        items.push(s.autocorrect.unwrap_or_default());
        items.extend(s.words);
        Some(Some(items))
    });
    match out {
        Some(items) => string_array(&mut env, &items).unwrap_or_else(|| empty_array(&mut env)),
        None => empty_array(&mut env),
    }
}

#[no_mangle]
pub extern "system" fn Java_com_persona_keyboard_dictionary_NativeCore_predictNext(
    mut env: JNIEnv,
    _: JClass,
    h: jlong,
    prev: JString,
) -> jobjectArray {
    let out = guard(Vec::new(), || {
        let prev = string(&mut env, &prev)?;
        Some(read(h)?.predict_next(&prev))
    });
    string_array(&mut env, &out).unwrap_or_else(|| empty_array(&mut env))
}

#[no_mangle]
pub extern "system" fn Java_com_persona_keyboard_dictionary_NativeCore_isKnown(
    mut env: JNIEnv,
    _: JClass,
    h: jlong,
    word: JString,
) -> jboolean {
    guard(JNI_FALSE, || {
        let word = string(&mut env, &word)?;
        Some(bool(read(h)?.is_known(&word)))
    })
}

#[no_mangle]
pub extern "system" fn Java_com_persona_keyboard_dictionary_NativeCore_isLearned(
    mut env: JNIEnv,
    _: JClass,
    h: jlong,
    word: JString,
) -> jboolean {
    guard(JNI_FALSE, || {
        let word = string(&mut env, &word)?;
        Some(bool(read(h)?.is_learned(&word)))
    })
}

#[no_mangle]
pub extern "system" fn Java_com_persona_keyboard_dictionary_NativeCore_wordCommitted(
    mut env: JNIEnv,
    _: JClass,
    h: jlong,
    word: JString,
    previous: JString,
    mid_sentence: jboolean,
) {
    guard((), || {
        let word = string(&mut env, &word)?;
        let previous = string(&mut env, &previous);
        write(h)?.on_word_committed(&word, previous.as_deref(), mid_sentence != JNI_FALSE);
        Some(())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_persona_keyboard_dictionary_NativeCore_addWord(
    mut env: JNIEnv,
    _: JClass,
    h: jlong,
    word: JString,
    mid_sentence: jboolean,
) {
    guard((), || {
        let word = string(&mut env, &word)?;
        write(h)?.add_word(&word, mid_sentence != JNI_FALSE);
        Some(())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_persona_keyboard_dictionary_NativeCore_addUserWord(
    mut env: JNIEnv,
    _: JClass,
    h: jlong,
    word: JString,
) -> jboolean {
    guard(JNI_FALSE, || {
        let word = string(&mut env, &word)?;
        Some(bool(write(h)?.add_user_word(&word)))
    })
}

#[no_mangle]
pub extern "system" fn Java_com_persona_keyboard_dictionary_NativeCore_setForm(
    mut env: JNIEnv,
    _: JClass,
    h: jlong,
    word: JString,
    form: JString,
) {
    guard((), || {
        let word = string(&mut env, &word)?;
        let form = string(&mut env, &form)?;
        write(h)?.set_form(&word, &form);
        Some(())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_persona_keyboard_dictionary_NativeCore_importNames(
    mut env: JNIEnv,
    _: JClass,
    h: jlong,
    names: JObjectArray,
) -> jint {
    guard(0, || {
        let n = env.get_array_length(&names).ok()?;
        let mut list = Vec::with_capacity(n as usize);
        for i in 0..n {
            let item = env.get_object_array_element(&names, i).ok()?;
            let s = JString::from(item);
            if let Some(v) = string(&mut env, &s) {
                list.push(v);
            }
            env.delete_local_ref(s).ok()?;
        }
        Some(write(h)?.import_names(&list))
    })
}

#[no_mangle]
pub extern "system" fn Java_com_persona_keyboard_dictionary_NativeCore_removeLearned(
    mut env: JNIEnv,
    _: JClass,
    h: jlong,
    word: JString,
) {
    guard((), || {
        let word = string(&mut env, &word)?;
        write(h)?.remove_learned(&word);
        Some(())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_persona_keyboard_dictionary_NativeCore_clearLearned(_: JNIEnv, _: JClass, h: jlong) {
    guard((), || {
        let _saving = SAVING.lock().unwrap_or_else(|e| e.into_inner());
        let files = {
            let mut e = write(h)?;
            e.clear_learned();
            e.snapshot()
        };
        write_files(&files);
        Some(())
    })
}

/// Returns one `word<TAB>display<TAB>uses<TAB>daysAgo` line per learned word, strongest first.
#[no_mangle]
pub extern "system" fn Java_com_persona_keyboard_dictionary_NativeCore_learnedWords(
    mut env: JNIEnv,
    _: JClass,
    h: jlong,
) -> jobjectArray {
    let out = guard(Vec::new(), || {
        Some(
            read(h)?
                .learned_words()
                .into_iter()
                .map(|w| format!("{}\t{}\t{}\t{}", w.word, w.display, w.uses, w.days_ago))
                .collect(),
        )
    });
    string_array(&mut env, &out).unwrap_or_else(|| empty_array(&mut env))
}

/// Takes a snapshot under the lock, then writes the files without holding it, so typing never waits on storage.
#[no_mangle]
pub extern "system" fn Java_com_persona_keyboard_dictionary_NativeCore_save(_: JNIEnv, _: JClass, h: jlong) {
    guard((), || {
        let _saving = SAVING.lock().unwrap_or_else(|e| e.into_inner());
        let files = write(h)?.snapshot();
        write_files(&files);
        Some(())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_persona_keyboard_dictionary_NativeCore_applyCase(
    mut env: JNIEnv,
    _: JClass,
    typed: JString,
    word: JString,
) -> jstring {
    let out = guard(None, || {
        let typed = string(&mut env, &typed)?;
        let word = string(&mut env, &word)?;
        Some(Some(apply_case(&typed, &word)))
    });
    match out.and_then(|s| env.new_string(s).ok()) {
        Some(s) => s.into_raw(),
        None => std::ptr::null_mut(),
    }
}
