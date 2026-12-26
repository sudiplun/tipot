mod account;
mod app;
mod core_client;
mod core_process;
mod dates;
mod http;
mod icons;
mod notes;
mod settings;
mod text_input;
mod theme;

use std::borrow::Cow;
use std::os::unix::fs::PermissionsExt;
use std::os::unix::net::{UnixListener, UnixStream};
use std::sync::Arc;
use std::sync::atomic::AtomicBool;

use gpui::{App, AppContext, Bounds, TitlebarOptions, WindowBounds, WindowOptions, px, size};
use gpui_platform::application;

const FONTS: [&[u8]; 4] = [
    include_bytes!("../../androidApp/src/main/res/font/inter_regular.ttf"),
    include_bytes!("../../androidApp/src/main/res/font/inter_medium.ttf"),
    include_bytes!("../../androidApp/src/main/res/font/inter_semibold.ttf"),
    include_bytes!("../../androidApp/src/main/res/font/inter_bold.ttf"),
];

fn single_instance() -> Option<UnixListener> {
    let paths = core_process::paths();
    let _ = std::fs::create_dir_all(&paths.runtime_dir);
    let path = paths.runtime_dir.join("desktop.lock");
    if let Ok(listener) = UnixListener::bind(&path) {
        let _ = std::fs::set_permissions(&path, std::fs::Permissions::from_mode(0o600));
        return Some(listener);
    }
    if UnixStream::connect(&path).is_ok() {
        return None;
    }
    let _ = std::fs::remove_file(&path);
    UnixListener::bind(&path).ok()
}

fn main() {
    env_logger::init();
    let Some(listener) = single_instance() else {
        let lock = core_process::paths().runtime_dir.join("desktop.lock");
        let _ = UnixStream::connect(lock);
        println!("Tipot is already running.");
        return;
    };
    let focus_requested = Arc::new(AtomicBool::new(false));
    let focus_flag = focus_requested.clone();
    std::thread::spawn(move || {
        for stream in listener.incoming() {
            if stream.is_ok() {
                focus_flag.store(true, std::sync::atomic::Ordering::Relaxed);
            }
        }
    });
    application().run(move |cx: &mut App| {
        text_input::init(cx);
        app::init(cx);
        if let Err(error) = cx
            .text_system()
            .add_fonts(FONTS.map(Cow::Borrowed).to_vec())
        {
            eprintln!("Could not load the Inter font: {error:?}");
        }
        let bounds = Bounds::centered(None, size(px(1180.), px(760.)), cx);
        let focus = focus_requested.clone();
        let opening = cx.open_window(
            WindowOptions {
                window_bounds: Some(WindowBounds::Windowed(bounds)),
                titlebar: Some(TitlebarOptions {
                    title: Some("Tipot".into()),
                    ..Default::default()
                }),
                window_min_size: Some(size(px(380.), px(420.))),
                app_id: Some("tipot-desktop".to_string()),
                ..Default::default()
            },
            move |window, cx| {
                let view = cx.new(|cx| app::TipotApp::new(window, cx, focus));
                let handle = view.read(cx).initial_focus(cx);
                window.focus(&handle, cx);
                view
            },
        );
        cx.spawn(async move |_cx| {
            if let Err(error) = opening.await {
                eprintln!("Could not open the Tipot window: {error:?}");
            }
        })
        .detach();
        cx.activate(true);
    });
}
