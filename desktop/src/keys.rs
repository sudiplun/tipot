use gpui::SharedString;

#[cfg(target_os = "macos")]
macro_rules! primary {
    ($key:literal) => {
        concat!("cmd-", $key)
    };
}

#[cfg(not(target_os = "macos"))]
macro_rules! primary {
    ($key:literal) => {
        concat!("ctrl-", $key)
    };
}

#[cfg(target_os = "macos")]
macro_rules! word {
    ($key:literal) => {
        concat!("alt-", $key)
    };
}

#[cfg(not(target_os = "macos"))]
macro_rules! word {
    ($key:literal) => {
        concat!("ctrl-", $key)
    };
}

pub fn label(text: &'static str) -> SharedString {
    if cfg!(target_os = "macos") {
        text.replace("Ctrl", "Cmd").replace("Alt", "Option").into()
    } else {
        text.into()
    }
}
