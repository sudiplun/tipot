use std::time::Duration;

use gpui::{
    AnyView, App, Context, Div, ElementId, FontWeight, Render, Role, SharedString, Stateful, Svg,
    TimedTransformation, Toggled, Transformation, Window, div, prelude::*, px, transparent_black,
};

use crate::icons::{self, Icon, icon};
use crate::keys;
use crate::theme;

pub struct Tooltip(SharedString);

impl Render for Tooltip {
    fn render(&mut self, _: &mut Window, _: &mut Context<Self>) -> impl IntoElement {
        div()
            .px(px(10.))
            .py(px(5.))
            .rounded(px(8.))
            .bg(theme::surface_highest())
            .border_1()
            .border_color(theme::divider())
            .font_family("Inter")
            .text_size(theme::text_px(12.))
            .text_color(theme::text())
            .child(self.0.clone())
    }
}

pub fn tooltip(text: impl Into<SharedString>) -> impl Fn(&mut Window, &mut App) -> AnyView {
    let text = text.into();
    move |_, cx| cx.new(|_| Tooltip(text.clone())).into()
}

pub struct DragLabel(pub SharedString);

impl Render for DragLabel {
    fn render(&mut self, _: &mut Window, _: &mut Context<Self>) -> impl IntoElement {
        div()
            .max_w(px(220.))
            .px(px(12.))
            .py(px(6.))
            .rounded(px(10.))
            .bg(theme::primary_container())
            .text_color(theme::on_primary_container())
            .font_family("Inter")
            .text_size(theme::text_px(13.))
            .truncate()
            .child(self.0.clone())
    }
}

#[derive(Clone, Copy, PartialEq)]
pub enum ButtonKind {
    Primary,
    Tonal,
    Text,
    Danger,
}

pub fn pressable(id: impl Into<ElementId>) -> Stateful<Div> {
    div()
        .id(id)
        .flex()
        .flex_none()
        .items_center()
        .justify_center()
        .cursor_pointer()
        .tab_index(0)
        .border_1()
        .border_color(transparent_black())
        .focus_visible(|style| style.border_color(theme::primary()))
}

pub fn icon_button(id: impl Into<ElementId>, source: Icon, tip: &'static str) -> Stateful<Div> {
    let tip = keys::label(tip);
    pressable(id)
        .size(px(34.))
        .rounded(px(10.))
        .hover(|style| style.bg(theme::surface_high()))
        .active(|style| style.bg(theme::surface_highest()))
        .tooltip(tooltip(tip.clone()))
        .role(Role::Button)
        .aria_label(tip)
        .child(icon(source, 20., theme::dim()))
}

pub fn button(
    id: impl Into<ElementId>,
    label: impl Into<SharedString>,
    kind: ButtonKind,
    enabled: bool,
) -> Stateful<Div> {
    let label = label.into();
    let (background, hover, color) = match kind {
        ButtonKind::Primary => (
            theme::primary(),
            theme::primary().opacity(0.88),
            theme::on_primary(),
        ),
        ButtonKind::Tonal => (
            theme::surface_high(),
            theme::surface_highest(),
            theme::text(),
        ),
        ButtonKind::Text => (
            theme::background().opacity(0.),
            theme::surface_high(),
            theme::primary(),
        ),
        ButtonKind::Danger => (
            theme::error().opacity(0.14),
            theme::error().opacity(0.24),
            theme::error(),
        ),
    };
    pressable(id)
        .min_h(px(36.))
        .px(px(16.))
        .py(px(6.))
        .rounded(px(10.))
        .bg(background)
        .text_size(theme::text_px(13.))
        .font_weight(FontWeight::MEDIUM)
        .text_color(color)
        .when(enabled, |el| {
            el.hover(move |style| style.bg(hover))
                .active(move |style| style.opacity(0.8))
        })
        .when(!enabled, |el| el.opacity(0.45).cursor_default())
        .role(Role::Button)
        .aria_label(label.clone())
        .child(label)
}

pub fn choice(
    id: impl Into<ElementId>,
    label: impl Into<SharedString>,
    active: bool,
) -> Stateful<Div> {
    let label = label.into();
    pressable(id)
        .role(Role::Button)
        .aria_label(label.clone())
        .aria_selected(active)
        .min_h(px(32.))
        .px(px(14.))
        .rounded(px(8.))
        .text_size(theme::text_px(13.))
        .when(active, |el| {
            el.bg(theme::selected())
                .text_color(theme::on_selected())
                .font_weight(FontWeight::MEDIUM)
        })
        .when(!active, |el| {
            el.text_color(theme::dim())
                .hover(|style| style.bg(theme::surface_high()))
        })
        .child(label)
}

pub fn option_card(
    id: impl Into<ElementId>,
    title: &'static str,
    body: &'static str,
    active: bool,
) -> Stateful<Div> {
    div()
        .id(id)
        .role(Role::RadioButton)
        .aria_label(title)
        .aria_toggled(if active {
            Toggled::True
        } else {
            Toggled::False
        })
        .tab_index(0)
        .cursor_pointer()
        .p(px(14.))
        .rounded(px(12.))
        .border_1()
        .border_color(if active {
            theme::primary()
        } else {
            theme::divider()
        })
        .bg(if active {
            theme::primary_container().opacity(0.35)
        } else {
            theme::surface()
        })
        .focus_visible(|style| style.border_color(theme::text()))
        .child(div().font_weight(FontWeight::MEDIUM).child(title))
        .child(hint(body))
}

pub fn segmented() -> Div {
    div()
        .flex()
        .flex_none()
        .gap(px(2.))
        .p(px(3.))
        .rounded(px(11.))
        .bg(theme::background())
}

pub fn switch(id: impl Into<ElementId>, label: &'static str, active: bool) -> Stateful<Div> {
    pressable(id)
        .role(Role::Switch)
        .aria_label(label)
        .aria_toggled(if active {
            Toggled::True
        } else {
            Toggled::False
        })
        .w(px(42.))
        .h(px(24.))
        .px(px(3.))
        .rounded(px(12.))
        .bg(if active {
            theme::primary()
        } else {
            theme::surface_highest()
        })
        .when(active, |el| el.justify_end())
        .when(!active, |el| el.justify_start())
        .child(div().size(px(16.)).rounded(px(8.)).bg(if active {
            theme::on_primary()
        } else {
            theme::outline()
        }))
}

pub fn menu_item(
    id: impl Into<ElementId>,
    source: Icon,
    label: impl Into<SharedString>,
    shortcut: &'static str,
    danger: bool,
) -> Stateful<Div> {
    let color = if danger {
        theme::error()
    } else {
        theme::text()
    };
    let label = label.into();
    pressable(id)
        .role(Role::MenuItem)
        .aria_label(label.clone())
        .justify_start()
        .gap(px(12.))
        .px(px(10.))
        .min_h(px(34.))
        .rounded(px(8.))
        .text_size(theme::text_px(13.))
        .text_color(color)
        .hover(|style| style.bg(theme::surface_highest()))
        .child(icon(
            source,
            18.,
            if danger { theme::error() } else { theme::dim() },
        ))
        .child(div().flex_1().child(label))
        .child(
            div()
                .text_size(theme::text_px(11.))
                .text_color(theme::dim())
                .child(keys::label(shortcut)),
        )
}

pub fn menu_separator() -> Div {
    div()
        .h(px(1.))
        .mx(px(6.))
        .my(px(4.))
        .bg(theme::outline().opacity(0.25))
}

pub fn nav_row(id: impl Into<ElementId>, active: bool) -> Stateful<Div> {
    pressable(id)
        .role(Role::Button)
        .aria_selected(active)
        .justify_start()
        .w_full()
        .gap(px(12.))
        .px(px(10.))
        .min_h(px(36.))
        .rounded(px(10.))
        .text_size(theme::text_px(14.))
        .when(active, |el| {
            el.bg(theme::selected()).text_color(theme::on_selected())
        })
        .when(!active, |el| {
            el.hover(|style| style.bg(theme::surface_high()))
        })
}

pub fn dot(color: Option<&str>, size: f32) -> Div {
    div()
        .flex_none()
        .size(px(size))
        .rounded(px(size / 2.))
        .bg(theme::parse_hex(color, gpui::rgb(0x6c5ce7)))
}

pub fn spinner(size: f32) -> Svg {
    icon(icons::SYNC, size, theme::primary()).with_timed_transformation(
        TimedTransformation::rotation(Duration::from_millis(1100), Transformation::default()),
    )
}

pub fn heading(text: impl Into<SharedString>) -> Div {
    div()
        .text_size(theme::text_px(18.))
        .font_weight(FontWeight::SEMIBOLD)
        .child(text.into())
}

pub fn hint(text: impl Into<SharedString>) -> Div {
    div()
        .text_size(theme::text_px(13.))
        .line_height(theme::text_px(19.))
        .text_color(theme::dim())
        .child(text.into())
}

pub fn top_bar() -> Div {
    div()
        .flex()
        .flex_none()
        .items_center()
        .gap(px(6.))
        .h(px(56.))
        .px(px(14.))
        .border_b_1()
        .border_color(theme::divider())
}

pub fn empty_state(source: Icon, title: &'static str, body: impl Into<SharedString>) -> Div {
    div()
        .flex_1()
        .min_h(px(0.))
        .flex()
        .flex_col()
        .items_center()
        .justify_center()
        .gap(px(8.))
        .p(px(24.))
        .child(icon(source, 40., theme::outline().opacity(0.6)))
        .child(
            div()
                .mt(px(4.))
                .text_size(theme::text_px(16.))
                .font_weight(FontWeight::MEDIUM)
                .child(title),
        )
        .child(hint(body).max_w(px(320.)).text_center())
}
