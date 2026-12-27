#![cfg_attr(windows, windows_subsystem = "windows")]

#[macro_use]
mod keys;

mod account;
mod app;
mod core_client;
mod core_process;
mod dates;
mod http;
mod icons;
mod instance;
mod notes;
mod settings;
mod text_input;
mod theme;

use std::borrow::Cow;
use std::sync::Arc;
use std::sync::atomic::{AtomicBool, Ordering};

use gpui::{
    App, AppContext, Bounds, Pixels, QuitMode, TitlebarOptions, WindowBounds, WindowOptions, px,
    size,
};
use gpui_platform::application;

const TITLE_BAR_ROOM: Pixels = px(80.);

const FONTS: [&[u8]; 4] = [
    include_bytes!("../../androidApp/src/main/res/font/inter_regular.ttf"),
    include_bytes!("../../androidApp/src/main/res/font/inter_medium.ttf"),
    include_bytes!("../../androidApp/src/main/res/font/inter_semibold.ttf"),
    include_bytes!("../../androidApp/src/main/res/font/inter_bold.ttf"),
];

fn main() {
    env_logger::init();
    let focus_requested = Arc::new(AtomicBool::new(false));
    let focus_flag = focus_requested.clone();
    let runtime_dir = core_process::paths().runtime_dir;
    let _ = std::fs::create_dir_all(&runtime_dir);
    let first = instance::acquire(&runtime_dir, move || {
        focus_flag.store(true, Ordering::Relaxed);
    });
    if !first {
        println!("Tipot is already running.");
        return;
    }
    application()
        .with_quit_mode(QuitMode::LastWindowClosed)
        .run(move |cx: &mut App| {
            text_input::init(cx);
            app::init(cx);
            if let Err(error) = cx
                .text_system()
                .add_fonts(FONTS.map(Cow::Borrowed).to_vec())
            {
                eprintln!("Could not load the Inter font: {error:?}");
            }
            let height = cx.primary_display().map_or(px(760.), |display| {
                px(760.).min(display.visible_bounds().size.height - TITLE_BAR_ROOM)
            });
            let bounds = Bounds::centered(None, size(px(1180.), height), cx);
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
