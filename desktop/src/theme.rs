use std::sync::atomic::{AtomicU8, AtomicU32, Ordering};

use gpui::{Pixels, Rgba, px, rgb};

pub const DARK: u8 = 0;
pub const LIGHT: u8 = 1;
pub const AMOLED: u8 = 2;

pub const PALETTE: [&str; 12] = [
    "#06b6d4", "#0ea5e9", "#3b82f6", "#6366f1", "#8b5cf6", "#ec4899", "#14b8a6", "#22c55e",
    "#84cc16", "#eab308", "#f97316", "#ef4444",
];

static MODE: AtomicU8 = AtomicU8::new(DARK);
static FONT_PERCENT: AtomicU32 = AtomicU32::new(100);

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

pub fn set_font_percent(percent: u32) {
    FONT_PERCENT.store(percent.clamp(80, 160), Ordering::Relaxed);
}

pub fn font_percent() -> u32 {
    FONT_PERCENT.load(Ordering::Relaxed)
}

pub fn text_px(size: f32) -> Pixels {
    px((size * font_percent() as f32 / 100.).round())
}

fn color(dark: u32, light: u32, amoled: u32) -> Rgba {
    match MODE.load(Ordering::Relaxed) {
        LIGHT => rgb(light),
        AMOLED => rgb(amoled),
        _ => rgb(dark),
    }
}

pub fn background() -> Rgba {
    color(0x0e1415, 0xf5fafb, 0x000000)
}

pub fn surface_low() -> Rgba {
    color(0x171d1e, 0xeff5f6, 0x0a0a0a)
}

pub fn surface() -> Rgba {
    color(0x1b2122, 0xe9eff0, 0x121212)
}

pub fn surface_high() -> Rgba {
    color(0x252b2c, 0xe3e9ea, 0x1a1a1a)
}

pub fn surface_highest() -> Rgba {
    color(0x303637, 0xdee3e5, 0x222222)
}

pub fn text() -> Rgba {
    color(0xdee3e5, 0x171d1e, 0xdee3e5)
}

pub fn dim() -> Rgba {
    color(0xa3adaf, 0x4d5759, 0xa3adaf)
}

pub fn primary() -> Rgba {
    color(0x82d3e0, 0x006874, 0x82d3e0)
}

pub fn on_primary() -> Rgba {
    color(0x00363d, 0xffffff, 0x00363d)
}

pub fn primary_container() -> Rgba {
    color(0x004f58, 0x9eeffd, 0x004f58)
}

pub fn on_primary_container() -> Rgba {
    color(0x9eeffd, 0x001f24, 0x9eeffd)
}

pub fn selected() -> Rgba {
    color(0x334b4f, 0xcde7ec, 0x1d2f32)
}

pub fn on_selected() -> Rgba {
    color(0xcde7ec, 0x051f23, 0xcde7ec)
}

pub fn dim_on_selected() -> Rgba {
    color(0xaec6cb, 0x2e474b, 0xa3adaf)
}

pub fn dim_on(selected: bool) -> Rgba {
    if selected { dim_on_selected() } else { dim() }
}

pub fn outline() -> Rgba {
    color(0x899294, 0x6f797a, 0x899294)
}

pub fn divider() -> Rgba {
    color(0x263031, 0xd3dcde, 0x1f1f1f)
}

pub fn error() -> Rgba {
    color(0xffb4ab, 0xba1a1a, 0xffb4ab)
}

pub fn parse_hex(value: Option<&str>, fallback: Rgba) -> Rgba {
    let Some(text) = value else {
        return fallback;
    };
    let text = text.trim().trim_start_matches('#');
    let digits = match text.len() {
        6 => text,
        8 if text.is_ascii() => &text[2..],
        _ => return fallback,
    };
    match u32::from_str_radix(digits, 16) {
        Ok(value) => rgb(value),
        Err(_) => fallback,
    }
}
