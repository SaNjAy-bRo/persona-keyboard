//! Persona Keyboard's typing engine: dictionary, autocorrect, next-word prediction and learning.
//!
//! The Android keyboard (Kotlin) owns the screen and the connection to the text box; everything that
//! decides *what* to type lives here and is called through JNI (see `jni_api`).

mod casual;
mod dict;
mod distance;
mod jni_api;
mod laughter;
mod layout;

pub use dict::{apply_case, Engine, LearnedWord, Lexicon, Suggestions};
pub use layout::KeyMap;
