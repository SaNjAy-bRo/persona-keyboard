//! Where the letter keys are, so corrections can tell a slip onto the next key from a real spelling mistake.

use std::collections::HashMap;

/// Keys are about 1.4 times taller than they are wide, so one row up is further than one key across.
const ROW_ASPECT: f32 = 1.4;

pub struct KeyMap {
    /// Key centre in key widths (x) and rows (y).
    centres: HashMap<char, (f32, f32)>,
    neighbours: HashMap<char, Vec<char>>,
    /// Neighbour bits for ASCII keys: bit `b` of `ascii[a]` is set when `a` and `b` are next to each other.
    ascii: Box<[u128; 128]>,
}

impl KeyMap {
    /// Builds the map from the letter rows, top to bottom. Shorter rows are centred, as on screen.
    pub fn new(rows: &[&str]) -> Self {
        let widest = rows.iter().map(|r| r.chars().count()).max().unwrap_or(0) as f32;
        let mut order = Vec::new();
        let mut centres = HashMap::new();
        for (r, row) in rows.iter().enumerate() {
            let offset = (widest - row.chars().count() as f32) / 2.0;
            for (c, ch) in row.chars().enumerate() {
                if centres.insert(ch, (offset + c as f32 + 0.5, r as f32 + 0.5)).is_none() {
                    order.push(ch);
                }
            }
        }
        let mut neighbours = HashMap::new();
        for &a in &order {
            let pa = centres[&a];
            let near: Vec<char> = order
                .iter()
                .copied()
                .filter(|&b| {
                    let pb = centres[&b];
                    b != a && ((pa.0 - pb.0).powi(2) + (pa.1 - pb.1).powi(2)).sqrt() < 1.3
                })
                .collect();
            neighbours.insert(a, near);
        }
        let mut ascii = Box::new([0u128; 128]);
        for (&a, near) in &neighbours {
            for &b in near {
                if a.is_ascii() && b.is_ascii() {
                    ascii[a as usize] |= 1u128 << (b as u32);
                }
            }
        }
        Self {
            centres,
            neighbours,
            ascii,
        }
    }

    pub fn qwerty() -> Self {
        Self::new(&["qwertyuiop", "asdfghjkl", "zxcvbnm"])
    }

    pub fn neighbours(&self, c: char) -> &[char] {
        self.neighbours.get(&c).map(Vec::as_slice).unwrap_or(&[])
    }

    #[inline]
    pub fn is_neighbour(&self, a: char, b: char) -> bool {
        if a.is_ascii() && b.is_ascii() {
            return self.ascii[a as usize] >> (b as u32) & 1 == 1;
        }
        self.neighbours.get(&a).is_some_and(|n| n.contains(&b))
    }

    /// Where a tap landed: the centre of the key that was hit, moved by the tap's offset from that centre
    /// (as fractions of the key's width and height).
    pub fn tap_point(&self, key: char, dx: f32, dy: f32) -> Option<(f32, f32)> {
        if !dx.is_finite() || !dy.is_finite() {
            return None;
        }
        let (x, y) = *self.centres.get(&key)?;
        Some((x + dx.clamp(-1.0, 1.0), y + dy.clamp(-1.0, 1.0)))
    }

    /// Distance from a tap to the centre of `key`, in key widths.
    pub fn distance_to(&self, p: (f32, f32), key: char) -> Option<f32> {
        let (x, y) = *self.centres.get(&key)?;
        Some(((p.0 - x).powi(2) + ((p.1 - y) * ROW_ASPECT).powi(2)).sqrt())
    }
}

#[cfg(test)]
mod tests {
    use super::KeyMap;

    #[test]
    fn qwerty_neighbours_match_the_keyboard() {
        let k = KeyMap::qwerty();
        assert!(k.is_neighbour('a', 's'));
        assert!(k.is_neighbour('g', 'h'));
        assert!(k.is_neighbour('s', 'w'));
        assert!(!k.is_neighbour('a', 'p'));
    }

    #[test]
    fn a_tap_on_the_edge_is_close_to_the_next_key() {
        let k = KeyMap::qwerty();
        let edge = k.tap_point('g', 0.45, 0.0).unwrap();
        let centre = k.tap_point('g', 0.0, 0.0).unwrap();
        assert!(k.distance_to(edge, 'h').unwrap() < 0.6);
        assert!((k.distance_to(centre, 'h').unwrap() - 1.0).abs() < 1e-4);
    }
}
