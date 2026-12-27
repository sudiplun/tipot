use std::ops::Range;
use std::time::{Duration, Instant};

use gpui::{
    App, AvailableSpace, Bounds, ClipboardItem, ContentMask, Context, CursorStyle, ElementId,
    ElementInputHandler, Entity, EntityInputHandler, FocusHandle, Focusable, GlobalElementId, Hsla,
    KeyBinding, LayoutId, MouseButton, MouseDownEvent, MouseMoveEvent, MouseUpEvent, PaintQuad,
    Pixels, Point, Role, SharedString, Size, Style, TextAlign, TextRun, TextStyle, UTF16Selection,
    UnderlineStyle, Window, WrappedLine, actions, div, fill, point, prelude::*, px, relative, size,
};
use unicode_segmentation::UnicodeSegmentation;

use crate::theme;

actions!(
    text_input,
    [
        Backspace,
        Delete,
        DeleteWordLeft,
        DeleteWordRight,
        Left,
        Right,
        Up,
        Down,
        WordLeft,
        WordRight,
        SelectLeft,
        SelectRight,
        SelectUp,
        SelectDown,
        SelectWordLeft,
        SelectWordRight,
        SelectHome,
        SelectEnd,
        SelectAll,
        Home,
        End,
        DocumentStart,
        DocumentEnd,
        Paste,
        Cut,
        Copy,
        Undo,
        Redo,
        Newline,
        Submit,
    ]
);

const CONTEXT: Option<&str> = Some("TextInput");
const MASK: &str = "\u{2022}";
const UNDO_LIMIT: usize = 200;

pub fn init(cx: &mut App) {
    cx.bind_keys([
        KeyBinding::new("backspace", Backspace, CONTEXT),
        KeyBinding::new("shift-backspace", Backspace, CONTEXT),
        KeyBinding::new("delete", Delete, CONTEXT),
        KeyBinding::new(word!("backspace"), DeleteWordLeft, CONTEXT),
        KeyBinding::new(word!("delete"), DeleteWordRight, CONTEXT),
        KeyBinding::new("left", Left, CONTEXT),
        KeyBinding::new("right", Right, CONTEXT),
        KeyBinding::new("up", Up, CONTEXT),
        KeyBinding::new("down", Down, CONTEXT),
        KeyBinding::new(word!("left"), WordLeft, CONTEXT),
        KeyBinding::new(word!("right"), WordRight, CONTEXT),
        KeyBinding::new("shift-left", SelectLeft, CONTEXT),
        KeyBinding::new("shift-right", SelectRight, CONTEXT),
        KeyBinding::new("shift-up", SelectUp, CONTEXT),
        KeyBinding::new("shift-down", SelectDown, CONTEXT),
        KeyBinding::new(word!("shift-left"), SelectWordLeft, CONTEXT),
        KeyBinding::new(word!("shift-right"), SelectWordRight, CONTEXT),
        KeyBinding::new("shift-home", SelectHome, CONTEXT),
        KeyBinding::new("shift-end", SelectEnd, CONTEXT),
        KeyBinding::new("home", Home, CONTEXT),
        KeyBinding::new("end", End, CONTEXT),
        KeyBinding::new(primary!("home"), DocumentStart, CONTEXT),
        KeyBinding::new(primary!("end"), DocumentEnd, CONTEXT),
        KeyBinding::new(primary!("a"), SelectAll, CONTEXT),
        KeyBinding::new(primary!("v"), Paste, CONTEXT),
        KeyBinding::new("shift-insert", Paste, CONTEXT),
        KeyBinding::new(primary!("c"), Copy, CONTEXT),
        KeyBinding::new(primary!("insert"), Copy, CONTEXT),
        KeyBinding::new(primary!("x"), Cut, CONTEXT),
        KeyBinding::new(primary!("z"), Undo, CONTEXT),
        KeyBinding::new(primary!("shift-z"), Redo, CONTEXT),
        KeyBinding::new(primary!("y"), Redo, CONTEXT),
        KeyBinding::new("shift-enter", Newline, CONTEXT),
        KeyBinding::new("enter", Submit, CONTEXT),
    ]);
    #[cfg(target_os = "macos")]
    cx.bind_keys([
        KeyBinding::new("cmd-left", Home, CONTEXT),
        KeyBinding::new("cmd-right", End, CONTEXT),
        KeyBinding::new("cmd-shift-left", SelectHome, CONTEXT),
        KeyBinding::new("cmd-shift-right", SelectEnd, CONTEXT),
        KeyBinding::new("cmd-up", DocumentStart, CONTEXT),
        KeyBinding::new("cmd-down", DocumentEnd, CONTEXT),
    ]);
}

type Handler = Box<dyn Fn(&mut Window, &mut App)>;
type PasteHandler = Box<dyn Fn(&ClipboardItem, &mut Window, &mut App) -> bool>;

#[derive(Clone)]
struct Snapshot {
    content: SharedString,
    cursor: usize,
}

struct LineBox {
    line: WrappedLine,
    start: usize,
    top: Pixels,
}

struct TextLayout {
    lines: Vec<LineBox>,
    line_height: Pixels,
    origin: Point<Pixels>,
}

struct Row {
    start: usize,
    end: usize,
    top: Pixels,
    last: bool,
}

impl TextLayout {
    fn line_at(&self, index: usize) -> Option<&LineBox> {
        self.lines
            .iter()
            .rev()
            .find(|entry| entry.start <= index)
            .or_else(|| self.lines.first())
    }

    fn position(&self, index: usize) -> Point<Pixels> {
        let Some(entry) = self.line_at(index) else {
            return point(px(0.), px(0.));
        };
        let local = (index - entry.start.min(index)).min(entry.line.len());
        let inner = entry
            .line
            .position_for_index(local, self.line_height)
            .unwrap_or_default();
        point(inner.x, inner.y + entry.top)
    }

    fn index(&self, position: Point<Pixels>) -> usize {
        let Some(first) = self.lines.first() else {
            return 0;
        };
        if position.y < px(0.) {
            return 0;
        }
        let entry = self
            .lines
            .iter()
            .rev()
            .find(|entry| entry.top <= position.y)
            .unwrap_or(first);
        let height = entry.line.size(self.line_height).height;
        if position.y >= entry.top + height {
            return entry.start + entry.line.len();
        }
        let local = point(position.x.max(px(0.)), position.y - entry.top);
        let index = entry
            .line
            .closest_index_for_position(local, self.line_height)
            .unwrap_or_else(|index| index);
        entry.start + index.min(entry.line.len())
    }

    fn rows(&self) -> Vec<Row> {
        let mut rows = Vec::new();
        for entry in &self.lines {
            let mut start = 0;
            let mut top = entry.top;
            for boundary in entry.line.wrap_boundaries() {
                let end = entry
                    .line
                    .runs()
                    .get(boundary.run_ix)
                    .and_then(|run| run.glyphs.get(boundary.glyph_ix))
                    .map(|glyph| glyph.index)
                    .unwrap_or(start);
                rows.push(Row {
                    start: entry.start + start,
                    end: entry.start + end,
                    top,
                    last: false,
                });
                start = end;
                top += self.line_height;
            }
            rows.push(Row {
                start: entry.start + start,
                end: entry.start + entry.line.len(),
                top,
                last: true,
            });
        }
        rows
    }

    fn range_bounds(&self, range: &Range<usize>, width: Pixels) -> Vec<Bounds<Pixels>> {
        let mut bounds = Vec::new();
        for row in self.rows() {
            if range.end < row.start || range.start > row.end || range.is_empty() {
                continue;
            }
            if range.end == row.start || (range.start == row.end && !row.last) {
                continue;
            }
            let left = if range.start <= row.start {
                px(0.)
            } else {
                self.position(range.start).x
            };
            let right = if range.end > row.end {
                (self.position(row.end).x + px(6.)).min(width.max(px(6.)))
            } else {
                self.position(range.end).x
            };
            if right > left {
                bounds.push(Bounds::new(
                    point(left, row.top),
                    size(right - left, self.line_height),
                ));
            }
        }
        bounds
    }
}

pub struct TextInput {
    focus_handle: FocusHandle,
    content: SharedString,
    placeholder: SharedString,
    selected_range: Range<usize>,
    selection_reversed: bool,
    marked_range: Option<Range<usize>>,
    layout: Option<TextLayout>,
    scroll: Point<Pixels>,
    is_selecting: bool,
    frameless: bool,
    masked: bool,
    max_rows: usize,
    undo: Vec<Snapshot>,
    redo: Vec<Snapshot>,
    last_edit: Option<Instant>,
    on_submit: Option<Handler>,
    on_change: Option<Handler>,
    on_leave_up: Option<Handler>,
    on_paste: Option<PasteHandler>,
}

impl TextInput {
    pub fn new(placeholder: impl Into<SharedString>, cx: &mut Context<Self>) -> Self {
        Self {
            focus_handle: cx.focus_handle().tab_stop(true),
            content: SharedString::default(),
            placeholder: placeholder.into(),
            selected_range: 0..0,
            selection_reversed: false,
            marked_range: None,
            layout: None,
            scroll: point(px(0.), px(0.)),
            is_selecting: false,
            frameless: false,
            masked: false,
            max_rows: 1,
            undo: Vec::new(),
            redo: Vec::new(),
            last_edit: None,
            on_submit: None,
            on_change: None,
            on_leave_up: None,
            on_paste: None,
        }
    }

    pub fn frameless(mut self) -> Self {
        self.frameless = true;
        self
    }

    pub fn masked(mut self) -> Self {
        self.masked = true;
        self
    }

    pub fn multiline(mut self, max_rows: usize) -> Self {
        self.max_rows = max_rows.max(2);
        self
    }

    pub fn on_submit(mut self, handler: impl Fn(&mut Window, &mut App) + 'static) -> Self {
        self.on_submit = Some(Box::new(handler));
        self
    }

    pub fn on_change(mut self, handler: impl Fn(&mut Window, &mut App) + 'static) -> Self {
        self.on_change = Some(Box::new(handler));
        self
    }

    pub fn on_leave_up(mut self, handler: impl Fn(&mut Window, &mut App) + 'static) -> Self {
        self.on_leave_up = Some(Box::new(handler));
        self
    }

    pub fn on_paste(
        mut self,
        handler: impl Fn(&ClipboardItem, &mut Window, &mut App) -> bool + 'static,
    ) -> Self {
        self.on_paste = Some(Box::new(handler));
        self
    }

    pub fn set_placeholder(
        &mut self,
        placeholder: impl Into<SharedString>,
        cx: &mut Context<Self>,
    ) {
        self.placeholder = placeholder.into();
        cx.notify();
    }

    pub fn value(&self) -> &str {
        &self.content
    }

    pub fn set_text(&mut self, text: impl Into<SharedString>, cx: &mut Context<Self>) {
        self.content = text.into();
        self.selected_range = self.content.len()..self.content.len();
        self.selection_reversed = false;
        self.marked_range = None;
        self.layout = None;
        self.scroll = point(px(0.), px(0.));
        self.undo.clear();
        self.redo.clear();
        self.last_edit = None;
        cx.notify();
    }

    fn is_multiline(&self) -> bool {
        self.max_rows > 1
    }

    fn display_offset(&self, offset: usize) -> usize {
        if self.masked {
            self.content[..offset].chars().count() * MASK.len()
        } else {
            offset
        }
    }

    fn content_offset(&self, offset: usize) -> usize {
        if self.masked {
            self.content
                .char_indices()
                .nth(offset / MASK.len())
                .map(|(index, _)| index)
                .unwrap_or(self.content.len())
        } else {
            offset
        }
    }

    fn display_text(&self) -> SharedString {
        if self.masked {
            MASK.repeat(self.content.chars().count()).into()
        } else {
            self.content.clone()
        }
    }

    fn changed(&mut self, window: &mut Window, cx: &mut Context<Self>) {
        window.notify_text_input_changed(&self.focus_handle);
        if self.on_change.is_some() {
            let entity = cx.entity();
            window.defer(cx, move |window, cx| {
                let handler = entity.update(cx, |input, _| input.on_change.take());
                if let Some(handler) = handler {
                    handler(window, cx);
                    entity.update(cx, |input, _| input.on_change = Some(handler));
                }
            });
        }
        cx.notify();
    }

    fn remember(&mut self) {
        let recent = self
            .last_edit
            .is_some_and(|at| at.elapsed() < Duration::from_millis(500));
        self.last_edit = Some(Instant::now());
        self.redo.clear();
        if recent && !self.undo.is_empty() {
            return;
        }
        self.undo.push(Snapshot {
            content: self.content.clone(),
            cursor: self.cursor_offset(),
        });
        if self.undo.len() > UNDO_LIMIT {
            self.undo.remove(0);
        }
    }

    fn restore(&mut self, snapshot: Snapshot, window: &mut Window, cx: &mut Context<Self>) {
        self.content = snapshot.content;
        self.selected_range = snapshot.cursor..snapshot.cursor;
        self.selection_reversed = false;
        self.marked_range = None;
        self.last_edit = None;
        self.changed(window, cx);
    }

    fn undo(&mut self, _: &Undo, window: &mut Window, cx: &mut Context<Self>) {
        if let Some(snapshot) = self.undo.pop() {
            self.redo.push(Snapshot {
                content: self.content.clone(),
                cursor: self.cursor_offset(),
            });
            self.restore(snapshot, window, cx);
        }
    }

    fn redo(&mut self, _: &Redo, window: &mut Window, cx: &mut Context<Self>) {
        if let Some(snapshot) = self.redo.pop() {
            self.undo.push(Snapshot {
                content: self.content.clone(),
                cursor: self.cursor_offset(),
            });
            self.restore(snapshot, window, cx);
        }
    }

    fn submit(&mut self, _: &Submit, window: &mut Window, cx: &mut Context<Self>) {
        if self.marked_range.is_some() {
            return;
        }
        let entity = cx.entity();
        window.defer(cx, move |window, cx| {
            let handler = entity.update(cx, |input, _| input.on_submit.take());
            if let Some(handler) = handler {
                handler(window, cx);
                entity.update(cx, |input, _| input.on_submit = Some(handler));
            }
        });
    }

    fn newline(&mut self, _: &Newline, window: &mut Window, cx: &mut Context<Self>) {
        if self.is_multiline() {
            self.last_edit = None;
            self.replace_text_in_range(None, "\n", window, cx);
        } else {
            self.submit(&Submit, window, cx);
        }
    }

    fn left(&mut self, _: &Left, window: &mut Window, cx: &mut Context<Self>) {
        if self.selected_range.is_empty() {
            self.move_to(self.previous_boundary(self.cursor_offset()), window, cx);
        } else {
            self.move_to(self.selected_range.start, window, cx)
        }
    }

    fn right(&mut self, _: &Right, window: &mut Window, cx: &mut Context<Self>) {
        if self.selected_range.is_empty() {
            self.move_to(self.next_boundary(self.selected_range.end), window, cx);
        } else {
            self.move_to(self.selected_range.end, window, cx)
        }
    }

    fn vertical_offset(&self, direction: f32) -> Option<usize> {
        let layout = self.layout.as_ref()?;
        let position = layout.position(self.display_offset(self.cursor_offset()));
        let y = position.y + layout.line_height * (direction + 0.5);
        let bottom = layout
            .lines
            .last()
            .map(|entry| entry.top + entry.line.size(layout.line_height).height)?;
        if y < px(0.) || y >= bottom {
            return None;
        }
        Some(self.content_offset(layout.index(point(position.x, y))))
    }

    fn up(&mut self, _: &Up, window: &mut Window, cx: &mut Context<Self>) {
        if let Some(offset) = self.vertical_offset(-1.) {
            self.move_to(offset, window, cx);
        } else if self.content.is_empty() && self.on_leave_up.is_some() {
            let entity = cx.entity();
            window.defer(cx, move |window, cx| {
                let handler = entity.update(cx, |input, _| input.on_leave_up.take());
                if let Some(handler) = handler {
                    handler(window, cx);
                    entity.update(cx, |input, _| input.on_leave_up = Some(handler));
                }
            });
        } else {
            self.move_to(0, window, cx);
        }
    }

    fn down(&mut self, _: &Down, window: &mut Window, cx: &mut Context<Self>) {
        let offset = self.vertical_offset(1.).unwrap_or(self.content.len());
        self.move_to(offset, window, cx);
    }

    fn word_left(&mut self, _: &WordLeft, window: &mut Window, cx: &mut Context<Self>) {
        self.move_to(self.previous_word(self.cursor_offset()), window, cx);
    }

    fn word_right(&mut self, _: &WordRight, window: &mut Window, cx: &mut Context<Self>) {
        self.move_to(self.next_word(self.cursor_offset()), window, cx);
    }

    fn select_left(&mut self, _: &SelectLeft, window: &mut Window, cx: &mut Context<Self>) {
        self.select_to(self.previous_boundary(self.cursor_offset()), window, cx);
    }

    fn select_right(&mut self, _: &SelectRight, window: &mut Window, cx: &mut Context<Self>) {
        self.select_to(self.next_boundary(self.cursor_offset()), window, cx);
    }

    fn select_up(&mut self, _: &SelectUp, window: &mut Window, cx: &mut Context<Self>) {
        self.select_to(self.vertical_offset(-1.).unwrap_or(0), window, cx);
    }

    fn select_down(&mut self, _: &SelectDown, window: &mut Window, cx: &mut Context<Self>) {
        let offset = self.vertical_offset(1.).unwrap_or(self.content.len());
        self.select_to(offset, window, cx);
    }

    fn select_word_left(
        &mut self,
        _: &SelectWordLeft,
        window: &mut Window,
        cx: &mut Context<Self>,
    ) {
        self.select_to(self.previous_word(self.cursor_offset()), window, cx);
    }

    fn select_word_right(
        &mut self,
        _: &SelectWordRight,
        window: &mut Window,
        cx: &mut Context<Self>,
    ) {
        self.select_to(self.next_word(self.cursor_offset()), window, cx);
    }

    fn select_home(&mut self, _: &SelectHome, window: &mut Window, cx: &mut Context<Self>) {
        self.select_to(self.line_start(self.cursor_offset()), window, cx);
    }

    fn select_end(&mut self, _: &SelectEnd, window: &mut Window, cx: &mut Context<Self>) {
        self.select_to(self.line_end(self.cursor_offset()), window, cx);
    }

    fn select_all(&mut self, _: &SelectAll, window: &mut Window, cx: &mut Context<Self>) {
        self.move_to(0, window, cx);
        self.select_to(self.content.len(), window, cx)
    }

    fn home(&mut self, _: &Home, window: &mut Window, cx: &mut Context<Self>) {
        self.move_to(self.line_start(self.cursor_offset()), window, cx);
    }

    fn end(&mut self, _: &End, window: &mut Window, cx: &mut Context<Self>) {
        self.move_to(self.line_end(self.cursor_offset()), window, cx);
    }

    fn document_start(&mut self, _: &DocumentStart, window: &mut Window, cx: &mut Context<Self>) {
        self.move_to(0, window, cx);
    }

    fn document_end(&mut self, _: &DocumentEnd, window: &mut Window, cx: &mut Context<Self>) {
        self.move_to(self.content.len(), window, cx);
    }

    fn delete_to(&mut self, offset: usize, window: &mut Window, cx: &mut Context<Self>) {
        if self.selected_range.is_empty() {
            if self.cursor_offset() == offset {
                return;
            }
            self.select_to(offset, window, cx);
        }
        self.replace_text_in_range(None, "", window, cx);
    }

    fn backspace(&mut self, _: &Backspace, window: &mut Window, cx: &mut Context<Self>) {
        self.delete_to(self.previous_boundary(self.cursor_offset()), window, cx);
    }

    fn delete(&mut self, _: &Delete, window: &mut Window, cx: &mut Context<Self>) {
        self.delete_to(self.next_boundary(self.cursor_offset()), window, cx);
    }

    fn delete_word_left(
        &mut self,
        _: &DeleteWordLeft,
        window: &mut Window,
        cx: &mut Context<Self>,
    ) {
        self.delete_to(self.previous_word(self.cursor_offset()), window, cx);
    }

    fn delete_word_right(
        &mut self,
        _: &DeleteWordRight,
        window: &mut Window,
        cx: &mut Context<Self>,
    ) {
        self.delete_to(self.next_word(self.cursor_offset()), window, cx);
    }

    fn on_mouse_down(
        &mut self,
        event: &MouseDownEvent,
        window: &mut Window,
        cx: &mut Context<Self>,
    ) {
        window.focus(&self.focus_handle, cx);
        window.request_virtual_keyboard();
        let index = self.index_for_mouse_position(event.position);
        match event.click_count {
            2 if !self.masked => {
                let range = word_range(&self.content, index);
                self.move_to(range.start, window, cx);
                self.select_to(range.end, window, cx);
            }
            count if count >= 2 => {
                self.move_to(self.line_start(index), window, cx);
                self.select_to(self.line_end(index), window, cx);
            }
            _ => {
                self.is_selecting = true;
                if event.modifiers.shift {
                    self.select_to(index, window, cx);
                } else {
                    self.move_to(index, window, cx)
                }
            }
        }
    }

    fn on_mouse_up(&mut self, _: &MouseUpEvent, _window: &mut Window, _: &mut Context<Self>) {
        self.is_selecting = false;
    }

    fn on_mouse_move(
        &mut self,
        event: &MouseMoveEvent,
        window: &mut Window,
        cx: &mut Context<Self>,
    ) {
        if self.is_selecting {
            self.select_to(self.index_for_mouse_position(event.position), window, cx);
        }
    }

    fn paste(&mut self, _: &Paste, window: &mut Window, cx: &mut Context<Self>) {
        let Some(item) = cx.read_from_clipboard() else {
            return;
        };
        if let Some(handler) = self.on_paste.take() {
            let handled = handler(&item, window, cx);
            self.on_paste = Some(handler);
            if handled {
                return;
            }
        }
        if let Some(text) = item.text() {
            let text = text.replace("\r\n", "\n");
            let text = if self.is_multiline() {
                text
            } else {
                text.trim_end_matches('\n').replace('\n', " ")
            };
            self.last_edit = None;
            self.replace_text_in_range(None, &text, window, cx);
            self.last_edit = None;
        }
    }

    fn copy(&mut self, _: &Copy, _: &mut Window, cx: &mut Context<Self>) {
        if self.masked {
            return;
        }
        if self.selected_range.is_empty() {
            cx.propagate();
            return;
        }
        cx.write_to_clipboard(ClipboardItem::new_string(
            self.content[self.selected_range.clone()].to_string(),
        ));
    }

    fn cut(&mut self, _: &Cut, window: &mut Window, cx: &mut Context<Self>) {
        if !self.selected_range.is_empty() && !self.masked {
            cx.write_to_clipboard(ClipboardItem::new_string(
                self.content[self.selected_range.clone()].to_string(),
            ));
            self.last_edit = None;
            self.replace_text_in_range(None, "", window, cx)
        }
    }

    fn move_to(&mut self, offset: usize, window: &Window, cx: &mut Context<Self>) {
        self.selected_range = offset..offset;
        self.selection_reversed = false;
        window.notify_text_selection_changed(&self.focus_handle);
        cx.notify()
    }

    fn cursor_offset(&self) -> usize {
        if self.selection_reversed {
            self.selected_range.start
        } else {
            self.selected_range.end
        }
    }

    fn index_for_mouse_position(&self, position: Point<Pixels>) -> usize {
        if self.content.is_empty() {
            return 0;
        }
        let Some(layout) = self.layout.as_ref() else {
            return 0;
        };
        self.content_offset(layout.index(position - layout.origin))
            .min(self.content.len())
    }

    fn select_to(&mut self, offset: usize, window: &Window, cx: &mut Context<Self>) {
        if self.selection_reversed {
            self.selected_range.start = offset
        } else {
            self.selected_range.end = offset
        };
        if self.selected_range.end < self.selected_range.start {
            self.selection_reversed = !self.selection_reversed;
            self.selected_range = self.selected_range.end..self.selected_range.start;
        }
        window.notify_text_selection_changed(&self.focus_handle);
        cx.notify()
    }

    fn offset_from_utf16(&self, offset: usize) -> usize {
        let mut utf8_offset = 0;
        let mut utf16_count = 0;
        for ch in self.content.chars() {
            if utf16_count >= offset {
                break;
            }
            utf16_count += ch.len_utf16();
            utf8_offset += ch.len_utf8();
        }
        utf8_offset
    }

    fn offset_to_utf16(&self, offset: usize) -> usize {
        let mut utf16_offset = 0;
        let mut utf8_count = 0;
        for ch in self.content.chars() {
            if utf8_count >= offset {
                break;
            }
            utf8_count += ch.len_utf8();
            utf16_offset += ch.len_utf16();
        }
        utf16_offset
    }

    fn range_to_utf16(&self, range: &Range<usize>) -> Range<usize> {
        self.offset_to_utf16(range.start)..self.offset_to_utf16(range.end)
    }

    fn range_from_utf16(&self, range_utf16: &Range<usize>) -> Range<usize> {
        self.offset_from_utf16(range_utf16.start)..self.offset_from_utf16(range_utf16.end)
    }

    fn previous_boundary(&self, offset: usize) -> usize {
        self.content[..offset]
            .grapheme_indices(true)
            .next_back()
            .map(|(index, _)| index)
            .unwrap_or(0)
    }

    fn next_boundary(&self, offset: usize) -> usize {
        self.content[offset..]
            .graphemes(true)
            .next()
            .map(|grapheme| offset + grapheme.len())
            .unwrap_or(self.content.len())
    }

    fn previous_word(&self, offset: usize) -> usize {
        if self.masked {
            return 0;
        }
        previous_word(&self.content, offset)
    }

    fn next_word(&self, offset: usize) -> usize {
        if self.masked {
            return self.content.len();
        }
        next_word(&self.content, offset)
    }

    fn line_start(&self, offset: usize) -> usize {
        self.content[..offset]
            .rfind('\n')
            .map(|index| index + 1)
            .unwrap_or(0)
    }

    fn line_end(&self, offset: usize) -> usize {
        self.content[offset..]
            .find('\n')
            .map(|index| offset + index)
            .unwrap_or(self.content.len())
    }
}

fn previous_word(content: &str, offset: usize) -> usize {
    content[..offset]
        .split_word_bound_indices()
        .rev()
        .find(|(_, word)| !word.trim().is_empty())
        .map(|(index, _)| index)
        .unwrap_or(0)
}

fn next_word(content: &str, offset: usize) -> usize {
    content[offset..]
        .split_word_bound_indices()
        .find(|(_, word)| !word.trim().is_empty())
        .map(|(index, word)| offset + index + word.len())
        .unwrap_or(content.len())
}

fn word_range(content: &str, offset: usize) -> Range<usize> {
    content
        .split_word_bound_indices()
        .map(|(index, word)| index..index + word.len())
        .find(|range| range.contains(&offset))
        .unwrap_or(content.len()..content.len())
}

impl EntityInputHandler for TextInput {
    fn text_for_range(
        &mut self,
        range_utf16: Range<usize>,
        actual_range: &mut Option<Range<usize>>,
        _window: &mut Window,
        _cx: &mut Context<Self>,
    ) -> Option<String> {
        let range = self.range_from_utf16(&range_utf16);
        actual_range.replace(self.range_to_utf16(&range));
        Some(self.content[range].to_string())
    }

    fn selected_text_range(
        &mut self,
        _ignore_disabled_input: bool,
        _window: &mut Window,
        _cx: &mut Context<Self>,
    ) -> Option<UTF16Selection> {
        Some(UTF16Selection {
            range: self.range_to_utf16(&self.selected_range),
            reversed: self.selection_reversed,
        })
    }

    fn set_selected_text_range(
        &mut self,
        range_utf16: Range<usize>,
        window: &mut Window,
        cx: &mut Context<Self>,
    ) {
        self.selected_range = self.range_from_utf16(&range_utf16);
        self.selection_reversed = false;
        window.notify_text_selection_changed(&self.focus_handle);
        cx.notify();
    }

    fn text_length_utf16(
        &mut self,
        _window: &mut Window,
        _cx: &mut Context<Self>,
    ) -> Option<usize> {
        Some(self.content.encode_utf16().count())
    }

    fn marked_text_range(
        &self,
        _window: &mut Window,
        _cx: &mut Context<Self>,
    ) -> Option<Range<usize>> {
        self.marked_range
            .as_ref()
            .map(|range| self.range_to_utf16(range))
    }

    fn unmark_text(&mut self, window: &mut Window, cx: &mut Context<Self>) {
        self.marked_range = None;
        window.notify_text_input_changed(&self.focus_handle);
        cx.notify();
    }

    fn replace_text_in_range(
        &mut self,
        range_utf16: Option<Range<usize>>,
        new_text: &str,
        window: &mut Window,
        cx: &mut Context<Self>,
    ) {
        let range = range_utf16
            .as_ref()
            .map(|range_utf16| self.range_from_utf16(range_utf16))
            .or(self.marked_range.clone())
            .unwrap_or(self.selected_range.clone());
        self.remember();
        self.content =
            (self.content[0..range.start].to_owned() + new_text + &self.content[range.end..])
                .into();
        self.selected_range = range.start + new_text.len()..range.start + new_text.len();
        self.selection_reversed = false;
        self.marked_range.take();
        self.changed(window, cx);
    }

    fn replace_and_mark_text_in_range(
        &mut self,
        range_utf16: Option<Range<usize>>,
        new_text: &str,
        new_selected_range_utf16: Option<Range<usize>>,
        window: &mut Window,
        cx: &mut Context<Self>,
    ) {
        let range = range_utf16
            .as_ref()
            .map(|range_utf16| self.range_from_utf16(range_utf16))
            .or(self.marked_range.clone())
            .unwrap_or(self.selected_range.clone());
        self.remember();
        self.content =
            (self.content[0..range.start].to_owned() + new_text + &self.content[range.end..])
                .into();
        if !new_text.is_empty() {
            self.marked_range = Some(range.start..range.start + new_text.len());
        } else {
            self.marked_range = None;
        }
        let insertion_start_utf16 = self.offset_to_utf16(range.start);
        let inserted_length_utf16 = new_text.encode_utf16().count();
        self.selected_range = new_selected_range_utf16
            .map(|selected| {
                self.range_from_utf16(
                    &(insertion_start_utf16 + selected.start.min(inserted_length_utf16)
                        ..insertion_start_utf16 + selected.end.min(inserted_length_utf16)),
                )
            })
            .unwrap_or_else(|| range.start + new_text.len()..range.start + new_text.len());
        self.selection_reversed = false;
        self.changed(window, cx);
    }

    fn bounds_for_range(
        &mut self,
        range_utf16: Range<usize>,
        _bounds: Bounds<Pixels>,
        _window: &mut Window,
        _cx: &mut Context<Self>,
    ) -> Option<Bounds<Pixels>> {
        let layout = self.layout.as_ref()?;
        let range = self.range_from_utf16(&range_utf16);
        let start = layout.position(self.display_offset(range.start));
        let end = layout.position(self.display_offset(range.end));
        let width = if start.y == end.y {
            (end.x - start.x).max(px(1.))
        } else {
            px(1.)
        };
        Some(Bounds::new(
            layout.origin + start,
            size(width, layout.line_height),
        ))
    }

    fn selection_bounds_for_range(
        &mut self,
        range_utf16: Range<usize>,
        bounds: Bounds<Pixels>,
        window: &mut Window,
        cx: &mut Context<Self>,
    ) -> Vec<Bounds<Pixels>> {
        self.bounds_for_range(range_utf16, bounds, window, cx)
            .into_iter()
            .collect()
    }

    fn character_index_for_point(
        &mut self,
        point: Point<Pixels>,
        _window: &mut Window,
        _cx: &mut Context<Self>,
    ) -> Option<usize> {
        self.layout.as_ref()?;
        Some(self.offset_to_utf16(self.index_for_mouse_position(point)))
    }
}

struct TextElement {
    input: Entity<TextInput>,
}

struct PrepaintState {
    layout: Option<TextLayout>,
    cursor: Option<PaintQuad>,
    selection: Vec<PaintQuad>,
    scroll: Point<Pixels>,
}

fn shape(
    input: &TextInput,
    style: &TextStyle,
    line_height: Pixels,
    width: Option<Pixels>,
    window: &Window,
) -> Vec<LineBox> {
    let empty = input.content.is_empty();
    let display = if empty {
        input.placeholder.clone()
    } else {
        input.display_text()
    };
    let run = TextRun {
        len: display.len(),
        font: style.font(),
        color: if empty {
            Hsla::from(theme::dim()).opacity(0.8)
        } else {
            style.color
        },
        background_color: None,
        underline: None,
        strikethrough: None,
    };
    let marked = input
        .marked_range
        .as_ref()
        .filter(|_| !empty)
        .map(|range| input.display_offset(range.start)..input.display_offset(range.end));
    let runs = match marked {
        Some(marked) => [
            (marked.start, false),
            (marked.end - marked.start, true),
            (display.len() - marked.end, false),
        ]
        .into_iter()
        .filter(|(len, _)| *len > 0)
        .map(|(len, underlined)| TextRun {
            len,
            underline: underlined.then_some(UnderlineStyle {
                color: Some(run.color),
                thickness: px(1.),
                wavy: false,
            }),
            ..run.clone()
        })
        .collect(),
        None => vec![run],
    };
    let font_size = style.font_size.to_pixels(window.rem_size());
    let wrap = if input.is_multiline() { width } else { None };
    let lines = window
        .text_system()
        .shape_text(display, font_size, &runs, wrap, None)
        .unwrap_or_default();
    let mut start = 0;
    let mut top = px(0.);
    lines
        .into_iter()
        .map(|line| {
            let entry = LineBox { start, top, line };
            start += entry.line.len() + 1;
            top += entry.line.size(line_height).height;
            entry
        })
        .collect()
}

fn content_height(lines: &[LineBox], line_height: Pixels) -> Pixels {
    lines
        .last()
        .map(|entry| entry.top + entry.line.size(line_height).height)
        .unwrap_or(line_height)
}

impl Element for TextElement {
    type RequestLayoutState = ();
    type PrepaintState = PrepaintState;

    fn id(&self) -> Option<ElementId> {
        None
    }

    fn source_location(&self) -> Option<&'static core::panic::Location<'static>> {
        None
    }

    fn request_layout(
        &mut self,
        _id: Option<&GlobalElementId>,
        _inspector_id: Option<&gpui::InspectorElementId>,
        window: &mut Window,
        cx: &mut App,
    ) -> (LayoutId, Self::RequestLayoutState) {
        let mut style = Style::default();
        style.size.width = relative(1.).into();
        let max_rows = self.input.read(cx).max_rows;
        if max_rows == 1 {
            style.size.height = window.line_height().into();
            return (window.request_layout(style, [], cx), ());
        }
        let input = self.input.clone();
        let text_style = window.text_style();
        let line_height = window.line_height();
        let layout_id =
            window.request_measured_layout(style, move |known, available, window, cx| {
                let width = known.width.or(match available.width {
                    AvailableSpace::Definite(width) => Some(width),
                    _ => None,
                });
                let lines = shape(input.read(cx), &text_style, line_height, width, window);
                let height = content_height(&lines, line_height).min(line_height * max_rows as f32);
                Size {
                    width: width.unwrap_or(px(200.)),
                    height,
                }
            });
        (layout_id, ())
    }

    fn prepaint(
        &mut self,
        _id: Option<&GlobalElementId>,
        _inspector_id: Option<&gpui::InspectorElementId>,
        bounds: Bounds<Pixels>,
        _request_layout: &mut Self::RequestLayoutState,
        window: &mut Window,
        cx: &mut App,
    ) -> Self::PrepaintState {
        let style = window.text_style();
        let line_height = window.line_height();
        let input = self.input.read(cx);
        let lines = shape(input, &style, line_height, Some(bounds.size.width), window);
        let height = content_height(&lines, line_height);
        let widest = lines
            .iter()
            .map(|entry| entry.line.width())
            .fold(px(0.), |left, right| left.max(right));
        let mut layout = TextLayout {
            lines,
            line_height,
            origin: bounds.origin,
        };
        let empty = input.content.is_empty();
        let cursor = if empty {
            point(px(0.), px(0.))
        } else {
            layout.position(input.display_offset(input.cursor_offset()))
        };
        let mut scroll = input.scroll;
        if cursor.y + line_height > scroll.y + bounds.size.height {
            scroll.y = cursor.y + line_height - bounds.size.height;
        }
        scroll.y = scroll
            .y
            .min(cursor.y)
            .min((height - bounds.size.height).max(px(0.)))
            .max(px(0.));
        if input.is_multiline() || empty {
            scroll.x = px(0.);
        } else {
            let room = bounds.size.width - px(2.);
            if cursor.x > scroll.x + room {
                scroll.x = cursor.x - room;
            }
            scroll.x = scroll
                .x
                .min(cursor.x)
                .min((widest - room).max(px(0.)))
                .max(px(0.));
        }
        layout.origin = bounds.origin - scroll;
        let selection = if empty {
            Vec::new()
        } else {
            let range = input.display_offset(input.selected_range.start)
                ..input.display_offset(input.selected_range.end);
            let limit = if input.is_multiline() {
                bounds.size.width
            } else {
                widest + px(6.)
            };
            layout
                .range_bounds(&range, limit)
                .into_iter()
                .map(|area| {
                    fill(
                        Bounds::new(layout.origin + area.origin, area.size),
                        theme::primary().opacity(0.3),
                    )
                })
                .collect()
        };
        let cursor = fill(
            Bounds::new(
                layout.origin + cursor + point(px(0.), line_height * 0.1),
                size(px(2.), line_height * 0.8),
            ),
            theme::primary(),
        );
        PrepaintState {
            layout: Some(layout),
            cursor: Some(cursor),
            selection,
            scroll,
        }
    }

    fn paint(
        &mut self,
        _id: Option<&GlobalElementId>,
        _inspector_id: Option<&gpui::InspectorElementId>,
        bounds: Bounds<Pixels>,
        _request_layout: &mut Self::RequestLayoutState,
        prepaint: &mut Self::PrepaintState,
        window: &mut Window,
        cx: &mut App,
    ) {
        let focus_handle = self.input.read(cx).focus_handle.clone();
        window.handle_input(
            &focus_handle,
            ElementInputHandler::new(bounds, self.input.clone()),
            cx,
        );
        let Some(layout) = prepaint.layout.take() else {
            return;
        };
        let mask = ContentMask {
            bounds: Bounds::new(
                bounds.origin - point(px(1.), px(0.)),
                bounds.size + size(px(2.), px(0.)),
            ),
        };
        window.with_content_mask(Some(mask), |window| {
            for selection in prepaint.selection.drain(..) {
                window.paint_quad(selection);
            }
            for entry in &layout.lines {
                let origin = layout.origin + point(px(0.), entry.top);
                let _ = entry.line.paint(
                    origin,
                    layout.line_height,
                    TextAlign::Left,
                    None,
                    window,
                    cx,
                );
            }
            if focus_handle.is_focused(window)
                && let Some(cursor) = prepaint.cursor.take()
            {
                window.paint_quad(cursor);
            }
        });
        let scroll = prepaint.scroll;
        self.input.update(cx, |input, _cx| {
            input.layout = Some(layout);
            input.scroll = scroll;
        });
    }
}

impl Render for TextInput {
    fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        let focused = self.focus_handle.is_focused(window);
        let input = div()
            .id("text-input")
            .role(if self.masked {
                Role::PasswordInput
            } else {
                Role::TextInput
            })
            .aria_label(self.placeholder.clone())
            .flex()
            .items_center()
            .key_context("TextInput")
            .track_focus(&self.focus_handle(cx))
            .cursor(CursorStyle::IBeam)
            .on_action(cx.listener(Self::backspace))
            .on_action(cx.listener(Self::delete))
            .on_action(cx.listener(Self::delete_word_left))
            .on_action(cx.listener(Self::delete_word_right))
            .on_action(cx.listener(Self::left))
            .on_action(cx.listener(Self::right))
            .on_action(cx.listener(Self::up))
            .on_action(cx.listener(Self::down))
            .on_action(cx.listener(Self::word_left))
            .on_action(cx.listener(Self::word_right))
            .on_action(cx.listener(Self::select_left))
            .on_action(cx.listener(Self::select_right))
            .on_action(cx.listener(Self::select_up))
            .on_action(cx.listener(Self::select_down))
            .on_action(cx.listener(Self::select_word_left))
            .on_action(cx.listener(Self::select_word_right))
            .on_action(cx.listener(Self::select_home))
            .on_action(cx.listener(Self::select_end))
            .on_action(cx.listener(Self::select_all))
            .on_action(cx.listener(Self::home))
            .on_action(cx.listener(Self::end))
            .on_action(cx.listener(Self::document_start))
            .on_action(cx.listener(Self::document_end))
            .on_action(cx.listener(Self::paste))
            .on_action(cx.listener(Self::cut))
            .on_action(cx.listener(Self::copy))
            .on_action(cx.listener(Self::undo))
            .on_action(cx.listener(Self::redo))
            .on_action(cx.listener(Self::newline))
            .on_action(cx.listener(Self::submit))
            .on_mouse_down(MouseButton::Left, cx.listener(Self::on_mouse_down))
            .on_mouse_up(MouseButton::Left, cx.listener(Self::on_mouse_up))
            .on_mouse_up_out(MouseButton::Left, cx.listener(Self::on_mouse_up))
            .on_mouse_move(cx.listener(Self::on_mouse_move))
            .w_full()
            .min_w(px(0.))
            .text_size(theme::text_px(14.))
            .line_height(theme::text_px(21.))
            .text_color(theme::text())
            .child(TextElement { input: cx.entity() });
        if self.frameless {
            input
        } else {
            input
                .min_h(px(40.))
                .px(px(12.))
                .py(px(8.))
                .rounded(px(10.))
                .bg(theme::surface_low())
                .border_1()
                .border_color(if focused {
                    theme::primary()
                } else {
                    theme::outline().opacity(0.6)
                })
        }
    }
}

impl Focusable for TextInput {
    fn focus_handle(&self, _: &App) -> FocusHandle {
        self.focus_handle.clone()
    }
}

#[cfg(test)]
mod tests {
    use super::{next_word, previous_word, word_range};

    #[test]
    fn moves_by_words() {
        let text = "one two  three";
        assert_eq!(previous_word(text, text.len()), 9);
        assert_eq!(previous_word(text, 9), 4);
        assert_eq!(previous_word(text, 0), 0);
        assert_eq!(next_word(text, 0), 3);
        assert_eq!(next_word(text, 3), 7);
        assert_eq!(next_word(text, text.len()), text.len());
    }

    #[test]
    fn finds_word_under_cursor() {
        assert_eq!(word_range("one two", 5), 4..7);
        assert_eq!(word_range("caf\u{e9} au", 1), 0..5);
    }
}
