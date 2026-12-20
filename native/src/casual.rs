//! Words people type on purpose that a book dictionary doesn't know: chat slang and romanised Hindi.
//! Autocorrect never rewrites these.

use std::collections::HashSet;
use std::sync::OnceLock;

static WORDS: &str = include_str!("../data/casual.txt");

fn set() -> &'static HashSet<&'static str> {
    static SET: OnceLock<HashSet<&'static str>> = OnceLock::new();
    SET.get_or_init(|| WORDS.lines().map(str::trim).filter(|w| !w.is_empty()).collect())
}

/// Slang and romanised words that are always typed as they are. Expects a lower-case word.
pub fn is_casual(lower: &str) -> bool {
    set().contains(lower)
}

#[cfg(test)]
mod tests {
    #[test]
    fn knows_slang_and_hinglish() {
        assert!(super::is_casual("lol"));
        assert!(super::is_casual("kya"));
        assert!(!super::is_casual("rohan"));
    }
}
