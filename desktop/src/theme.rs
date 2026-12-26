use std::sync::atomic::{AtomicBool, AtomicU8, AtomicU32, Ordering};

use gpui::{Pixels, Rgba, WindowAppearance, px, rgb};

pub const DARK: u8 = 0;
pub const LIGHT: u8 = 1;
pub const AMOLED: u8 = 2;
pub const SYSTEM: u8 = 3;

pub const PALETTE: [&str; 12] = [
    "#06b6d4", "#0ea5e9", "#3b82f6", "#6366f1", "#8b5cf6", "#ec4899", "#14b8a6", "#22c55e",
    "#84cc16", "#eab308", "#f97316", "#ef4444",
];

static MODE: AtomicU8 = AtomicU8::new(SYSTEM);
static SYSTEM_LIGHT: AtomicBool = AtomicBool::new(false);
static FONT_PERCENT: AtomicU32 = AtomicU32::new(100);

pub fn set_mode(name: &str) {
    let mode = match name {
        "light" => LIGHT,
        "amoled" => AMOLED,
        "dark" => DARK,
        _ => SYSTEM,
    };
    MODE.store(mode, Ordering::Relaxed);
}

pub fn mode_name() -> &'static str {
    match MODE.load(Ordering::Relaxed) {
        LIGHT => "light",
        AMOLED => "amoled",
        DARK => "dark",
        _ => "system",
    }
}

pub fn set_system_appearance(appearance: WindowAppearance) {
    let light = matches!(
        appearance,
        WindowAppearance::Light | WindowAppearance::VibrantLight
    );
    SYSTEM_LIGHT.store(light, Ordering::Relaxed);
}

fn active_mode() -> u8 {
    match MODE.load(Ordering::Relaxed) {
        SYSTEM if SYSTEM_LIGHT.load(Ordering::Relaxed) => LIGHT,
        SYSTEM => DARK,
        mode => mode,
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
    match active_mode() {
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

#[cfg(test)]
mod tests {
    use gpui::{WindowAppearance, rgb};

    use super::{background, mode_name, set_mode, set_system_appearance};

    #[test]
    fn follows_the_system_unless_a_theme_is_chosen() {
        set_mode("system");
        set_system_appearance(WindowAppearance::Light);
        assert_eq!(background(), rgb(0xf5fafb));
        set_system_appearance(WindowAppearance::Dark);
        assert_eq!(background(), rgb(0x0e1415));
        set_mode("light");
        assert_eq!(background(), rgb(0xf5fafb));
        set_mode("amoled");
        assert_eq!(background(), rgb(0x000000));
        set_mode("unknown");
        assert_eq!(mode_name(), "system");
    }
}
