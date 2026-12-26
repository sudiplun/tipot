use gpui::{
    AnyElement, ClickEvent, Context, FontWeight, MouseButton, MouseDownEvent, SharedString,
};

use super::sidebar::{DraggedGroup, DraggedNotes};
use super::widgets::{DragLabel, dot, empty_state, icon_button, top_bar};
use super::*;
use crate::icons::{self, icon};

impl TipotApp {
    pub(super) fn group_column(&mut self, cx: &mut Context<Self>) -> AnyElement {
        let narrow = self.window_layout == WindowLayout::Narrow;
        let groups = self.visible_groups();
        let title = self
            .selected_category
            .as_ref()
            .and_then(|id| self.category(id))
            .map(|category| category.title.clone())
            .unwrap_or_else(|| "No category".to_string());
        let header = top_bar()
            .when(narrow, |el| {
                el.child(
                    icon_button("groups-back", icons::BACK, "Back")
                        .on_click(cx.listener(|app, _, window, cx| app.step_back(window, cx))),
                )
            })
            .child(
                div()
                    .flex_1()
                    .min_w(px(0.))
                    .truncate()
                    .text_size(theme::text_px(16.))
                    .font_weight(FontWeight::SEMIBOLD)
                    .child(title),
            )
            .child(
                icon_button("new-group", icons::ADD, "New group (Ctrl+N)")
                    .on_click(cx.listener(|app, _, _, cx| app.quick_create_group(cx))),
            );
        let body = if groups.is_empty() && self.library_ready {
            empty_state(
                icons::FOLDER,
                "No groups yet",
                "A group holds one stream of notes and tasks.",
            )
            .into_any_element()
        } else {
            div()
                .id("groups")
                .flex()
                .flex_col()
                .flex_1()
                .min_h(px(0.))
                .gap(px(2.))
                .p(px(8.))
                .overflow_y_scroll()
                .children(groups.into_iter().map(|group| self.group_row(group, cx)))
                .into_any_element()
        };
        div()
            .flex()
            .flex_col()
            .flex_none()
            .h_full()
            .border_r_1()
            .border_color(theme::divider())
            .map(|el| match self.window_layout {
                WindowLayout::Wide => el.w(px(264.)),
                WindowLayout::Medium => el.w(px(220.)),
                WindowLayout::Narrow => el.w_full(),
            })
            .child(header)
            .child(body)
            .into_any_element()
    }

    fn group_row(&self, group: Group, cx: &mut Context<Self>) -> AnyElement {
        let active = self.window_layout != WindowLayout::Narrow
            && self.selected_group.as_deref() == Some(group.id.as_str());
        let quiet = theme::dim_on(active);
        let preview = self.previews.get(&group.id);
        let text = match (self.drafts.get(&group.id), preview) {
            (Some(draft), _) if !active => format!("Draft: {}", notes::summary(0, draft)),
            (_, Some(preview)) => notes::summary(preview.item_type, &preview.text),
            _ => "No notes".to_string(),
        };
        let stamp = preview
            .map(|preview| dates::short_stamp(preview.at, self.hour24))
            .unwrap_or_default();
        let name = SharedString::from(format!("group-{}", group.id));
        let id = group.id.clone();
        let menu_id = group.id.clone();
        let more_id = group.id.clone();
        let order_id = group.id.clone();
        let notes_id = group.id.clone();
        super::widgets::nav_row(name.clone(), active)
            .aria_label(group.title.clone())
            .group(name.clone())
            .relative()
            .py(px(8.))
            .on_click(
                cx.listener(move |app, _, window, cx| app.select_group(id.clone(), window, cx)),
            )
            .on_mouse_down(
                MouseButton::Right,
                cx.listener(move |app, event: &MouseDownEvent, _, cx| {
                    app.open_menu(MenuKind::Group(menu_id.clone()), event.position, cx)
                }),
            )
            .on_drag(
                DraggedGroup(group.id.clone(), group.title.clone()),
                |dragged, _, _, cx| cx.new(|_| DragLabel(dragged.1.clone().into())),
            )
            .drag_over::<DraggedGroup>(|style, _, _, _| style.bg(theme::surface_highest()))
            .drag_over::<DraggedNotes>(|style, _, _, _| style.bg(theme::primary_container()))
            .on_drop(cx.listener(move |app, dragged: &DraggedGroup, _, cx| {
                app.drop_on(Kind::Groups, &dragged.0, &order_id, cx)
            }))
            .on_drop(cx.listener(move |app, dragged: &DraggedNotes, _, cx| {
                app.move_notes(dragged.0.clone(), notes_id.clone(), cx)
            }))
            .child(dot(group.color.as_deref(), 10.))
            .child(
                div()
                    .flex_1()
                    .min_w(px(0.))
                    .child(
                        div()
                            .flex()
                            .items_center()
                            .gap(px(8.))
                            .child(
                                div()
                                    .flex_1()
                                    .min_w(px(0.))
                                    .truncate()
                                    .font_weight(FontWeight::MEDIUM)
                                    .child(group.title.clone()),
                            )
                            .child(
                                div()
                                    .flex_none()
                                    .text_size(theme::text_px(11.))
                                    .text_color(quiet)
                                    .group_hover(name.clone(), |style| style.invisible())
                                    .child(stamp),
                            ),
                    )
                    .child(
                        div()
                            .mt(px(2.))
                            .text_size(theme::text_px(12.))
                            .text_color(quiet)
                            .truncate()
                            .child(text),
                    ),
            )
            .child(
                div()
                    .id("more")
                    .absolute()
                    .top(px(7.))
                    .right(px(8.))
                    .invisible()
                    .group_hover(name, |style| style.visible())
                    .child(icon(icons::MORE, 18., quiet))
                    .on_click(cx.listener(move |app, event: &ClickEvent, _, cx| {
                        cx.stop_propagation();
                        app.open_menu(MenuKind::Group(more_id.clone()), event.position(), cx)
                    })),
            )
            .into_any_element()
    }
}
