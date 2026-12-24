use std::sync::atomic::{AtomicU8, Ordering};

use gpui::{Rgba, rgb};

pub const DARK: u8 = 0;
pub const LIGHT: u8 = 1;
pub const AMOLED: u8 = 2;

static MODE: AtomicU8 = AtomicU8::new(DARK);

pub fn set_mode(name: &str) {
    let mode = match name {
        "light" => LIGHT,
        "amoled" => AMOLED,
        _ => DARK,
    };
    MODE.store(mode, Ordering::Relaxed);
}

pub fn mode_name() -> &'static str {
    match MODE.load(Ordering::Relaxed) {
        LIGHT => "light",
        AMOLED => "amoled",
        _ => "dark",
    }
}

fn mode() -> u8 {
    MODE.load(Ordering::Relaxed)
}

fn color(dark: u32, light: u32, amoled: u32) -> Rgba {
    match mode() {
        LIGHT => rgb(light),
        AMOLED => rgb(amoled),
        _ => rgb(dark),
    }
}

pub fn background() -> Rgba {
    color(0x11111b, 0xf5f5f9, 0x000000)
}

pub fn surface() -> Rgba {
    color(0x1e1e2e, 0xffffff, 0x0a0a0a)
}

pub fn text() -> Rgba {
    color(0xcdd6f4, 0x1e1e2e, 0xcdd6f4)
}

pub fn dim() -> Rgba {
    color(0x7f849c, 0x6c7086, 0x8a8fa3)
}

pub fn primary() -> Rgba {
    color(0x89b4fa, 0x1e66f5, 0x89b4fa)
}

pub fn outline() -> Rgba {
    color(0x313244, 0xd9d9e3, 0x262626)
}

pub fn error() -> Rgba {
    color(0xf38ba8, 0xd20f39, 0xf38ba8)
}

pub fn success() -> Rgba {
    color(0xa6e3a1, 0x40a02b, 0xa6e3a1)
}

pub fn parse_hex(value: Option<&str>, fallback: Rgba) -> Rgba {
    let Some(text) = value else {
        return fallback;
    };
    let text = text.trim().trim_start_matches('#');
    if text.len() != 6 {
        return fallback;
    }
    match u32::from_str_radix(text, 16) {
        Ok(value) => rgb(value),
        Err(_) => fallback,
    }
}
