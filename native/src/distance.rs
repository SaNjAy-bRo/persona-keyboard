//! Spelling distance tuned for touch typing.

use crate::layout::KeyMap;

const VOWELS: &str = "aeiou";

/// What was typed, with every per-letter cost worked out once per keystroke instead of once per dictionary word.
pub struct Typed<'a> {
    chars: &'a [char],
    taps: &'a [Option<(f32, f32)>],
    /// Cost of replacing letter `i` with each ASCII character.
    sub: Vec<[f32; 128]>,
    /// Cost of letter `i` being an extra one (typed by mistake).
    del: Vec<f32>,
}

impl<'a> Typed<'a> {
    /// `taps` holds where each letter was touched, or is empty.
    pub fn new(chars: &'a [char], keys: &KeyMap, taps: &'a [Option<(f32, f32)>]) -> Self {
        let n = chars.len();
        let mut sub = vec![[1.0f32; 128]; n];
        let mut del = vec![1.0f32; n];
        for i in 0..n {
            let ca = chars[i];
            let tap = taps.get(i).copied().flatten();
            for (b, cost) in sub[i].iter_mut().enumerate() {
                *cost = substitution(ca, b as u8 as char, tap, keys);
            }
            // Typing a letter twice, or brushing the key next to the one you meant, is very common.
            del[i] = if i >= 1 && chars[i - 1] == ca {
                0.4
            } else if (i >= 1 && keys.is_neighbour(chars[i - 1], ca))
                || (i + 1 < n && keys.is_neighbour(chars[i + 1], ca))
            {
                0.8
            } else {
                1.0
            };
        }
        Self { chars, taps, sub, del }
    }

    #[inline]
    fn sub(&self, i: usize, cb: char, keys: &KeyMap) -> f32 {
        if cb.is_ascii() {
            self.sub[i][cb as usize]
        } else {
            substitution(self.chars[i], cb, self.taps.get(i).copied().flatten(), keys)
        }
    }

    pub fn len(&self) -> usize {
        self.chars.len()
    }
}

/// Reusable rows so the thousands of comparisons per keystroke don't allocate.
#[derive(Default)]
pub struct Scratch {
    prev2: Vec<f32>,
    prev: Vec<f32>,
    cur: Vec<f32>,
    ins: Vec<f32>,
}

/// Optimal-string-alignment distance from what was typed to a dictionary word (`b`), with costs for the mistakes
/// thumbs actually make. A tap near the edge of a key makes swapping it for the key next door cheap.
/// Gives up early, returning `f32::MAX`, once the distance must be above `max`.
pub fn distance(a: &Typed, b: &[char], max: f32, keys: &KeyMap, s: &mut Scratch) -> f32 {
    let n = a.len();
    let m = b.len();
    let ac = a.chars;
    s.prev2.clear();
    s.prev2.resize(m + 1, 0.0);
    s.prev.clear();
    s.prev.extend((0..=m).map(|j| j as f32));
    s.cur.clear();
    s.cur.resize(m + 1, 0.0);
    // Missing a double letter, or dropping the h of wh/ch/sh/th, is cheap; so is the e of "happened".
    s.ins.clear();
    s.ins.push(0.0);
    s.ins.extend((1..=m).map(|j| {
        let cb = b[j - 1];
        if j >= 2 && b[j - 2] == cb {
            0.35
        } else if cb == 'h' && j >= 2 && "wcstgp".contains(b[j - 2]) {
            0.45
        } else if cb == 'e' && j + 1 == m && b[m - 1] == 'd' {
            0.4
        } else {
            1.0
        }
    }));
    let mut prev_row_min = 0.0f32;
    for i in 1..=n {
        s.cur[0] = i as f32;
        let mut row_min = s.cur[0];
        let ca = ac[i - 1];
        let del = a.del[i - 1];
        for j in 1..=m {
            let cb = b[j - 1];
            let mut v = (s.prev[j] + del)
                .min(s.cur[j - 1] + s.ins[j])
                .min(s.prev[j - 1] + a.sub(i - 1, cb, keys));
            if i > 1 && j > 1 && ca == b[j - 2] && ac[i - 2] == cb {
                v = v.min(s.prev2[j - 2] + 0.45);
            }
            s.cur[j] = v;
            row_min = row_min.min(v);
        }
        // A transposition can still bring the cost down from two rows back, so check both rows.
        if row_min > max && prev_row_min > max {
            return f32::MAX;
        }
        prev_row_min = row_min;
        std::mem::swap(&mut s.prev2, &mut s.prev);
        std::mem::swap(&mut s.prev, &mut s.cur);
    }
    s.prev[m]
}

fn substitution(typed: char, meant: char, tap: Option<(f32, f32)>, keys: &KeyMap) -> f32 {
    if typed == meant {
        return 0.0;
    }
    if keys.is_neighbour(typed, meant) {
        // A tap in the middle of the key costs the same as before; one on the border with `meant` much less.
        return match tap.and_then(|p| keys.distance_to(p, meant)) {
            Some(d) => (0.55 + 0.6 * (d - 1.0)).clamp(0.15, 0.75),
            None => 0.55,
        };
    }
    if VOWELS.contains(typed) && VOWELS.contains(meant) {
        0.8
    } else {
        1.0
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn d(a: &str, b: &str) -> f32 {
        let keys = KeyMap::qwerty();
        let a: Vec<char> = a.chars().collect();
        let b: Vec<char> = b.chars().collect();
        distance(&Typed::new(&a, &keys, &[]), &b, 5.0, &keys, &mut Scratch::default())
    }

    #[test]
    fn common_slips_are_cheap() {
        assert!(d("teh", "the") < 0.5); // swapped letters
        assert!(d("helo", "hello") < 0.4); // missed double letter
        assert!(d("tge", "the") < 0.6); // key next door
        assert_eq!(d("same", "same"), 0.0);
        assert!(d("cat", "dog") > 2.0); // c/d far apart, a/o vowels, t/g neighbours
    }

    #[test]
    fn a_tap_on_the_key_border_makes_the_neighbour_cheaper() {
        let keys = KeyMap::qwerty();
        let a: Vec<char> = "tge".chars().collect();
        let b: Vec<char> = "the".chars().collect();
        let mut s = Scratch::default();
        let towards_h = vec![None, keys.tap_point('g', 0.45, 0.0), None];
        let centred = vec![None, keys.tap_point('g', 0.0, 0.0), None];
        let near = distance(&Typed::new(&a, &keys, &towards_h), &b, 5.0, &keys, &mut s);
        let mid = distance(&Typed::new(&a, &keys, &centred), &b, 5.0, &keys, &mut s);
        assert!(near < mid, "{near} < {mid}");
        assert!((mid - 0.55).abs() < 1e-4);
    }
}
