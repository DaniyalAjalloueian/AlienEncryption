//! The window: header, navigation (side rail ≥ 900 px, bottom bar below), main card, toast, dialogs.

use super::dialogs::ConfirmAction;
use super::AlienApp;
use crate::settings::View;
use crate::theme;
use crate::ui::widgets::*;
use gpui::{div, prelude::*, px, AnimationExt, AnyElement, Context, ExternalPaths, FontWeight, Render, Window};

const NAV: [(View, &str, &str); 5] = [
    (View::Msg, "💬", "nMsg"),
    (View::Files, "📁", "nFiles"),
    (View::Keys, "🔑", "nKeys"),
    (View::Vault, "🔐", "nVault"),
    (View::Kx, "🔄", "nKx"),
];

impl AlienApp {
    fn render_header(&mut self, ui: &Ui, cx: &mut Context<Self>) -> AnyElement {
        let p = ui.p;
        let title_size = (ui.vw * 0.045).max(px(24.)).min(px(32.));
        let title_size = if ui.vw <= px(380.) { px(22.) } else { title_size };
        let other_lang = crate::i18n::tr(ui.lang.toggled(), "langBtn");
        let theme_label = if self.theme == theme::Theme::Dark { ui.t("themeLight") } else { ui.t("themeDark") };
        ui.row()
            .items_center()
            .justify_between()
            .flex_wrap()
            .gap(px(12.))
            .pt(px(6.))
            .pb(px(18.))
            .px(px(2.))
            .child(
                div()
                    .flex()
                    .flex_col()
                    .child(
                        div()
                            .font(theme::title_font())
                            .font_weight(FontWeight::SEMIBOLD)
                            .text_size(title_size)
                            .line_height(title_size * 1.1)
                            .text_color(p.tx)
                            .child(ui.txt(ui.t("appTitle"))),
                    )
                    .child(div().mt(px(4.)).text_size(px(14.)).text_color(p.mu).child(ui.txt(ui.t("tagline")))),
            )
            .child(
                ui.row()
                    .gap(px(6.))
                    .flex_wrap()
                    .child(btn(ui, "wipe", ui.t("wipeBtn"), BtnKind::Normal, true).on_click(cx.listener(|this, _, _, cx| this.confirm(ConfirmAction::Wipe, cx))))
                    .child(btn(ui, "theme", theme_label, BtnKind::Normal, true).on_click(cx.listener(|this, _, _, cx| this.toggle_theme(cx))))
                    .child(btn(ui, "lang", other_lang, BtnKind::Normal, true).on_click(cx.listener(|this, _, _, cx| this.toggle_lang(cx)))),
            )
            .into_any_element()
    }

    fn render_nav(&mut self, ui: &Ui, wide: bool, cx: &mut Context<Self>) -> AnyElement {
        let p = ui.p;
        let mut nav = if wide {
            div().flex().flex_col().gap(px(4.)).w(px(88.)).flex_none().px(px(4.)).py(px(8.)).bg(p.sf).border_1().border_color(p.ln).rounded(px(20.))
        } else {
            div().flex().flex_row().w_full().px(px(6.)).py(px(6.)).bg(p.sf).border_t_1().border_color(p.ln)
        };
        for (view, icon, key) in NAV {
            let selected = self.view == view;
            let pill = div().px(px(18.)).py(px(3.)).rounded(px(99.)).text_size(px(20.)).line_height(px(26.)).child(icon);
            let pill = if selected {
                pill.bg(p.ac)
                    .with_animation(
                        ("navpill", self.nav_gen),
                        gpui::Animation::new(std::time::Duration::from_millis(240)).with_easing(gpui::ease_out_quint()),
                        |el, t| el.opacity(0.3 + 0.7 * t),
                    )
                    .into_any_element()
            } else {
                pill.into_any_element()
            };
            let item = div()
                .id(("nav", view as usize))
                .flex()
                .flex_col()
                .items_center()
                .gap(px(2.))
                .min_h(px(56.))
                .py(px(6.))
                .px(px(2.))
                .rounded(px(14.))
                .cursor_pointer()
                .text_size(px(12.))
                .font_weight(FontWeight::SEMIBOLD)
                .text_color(if selected { p.tx } else { p.mu })
                .when(!wide, |d| d.flex_1().min_w_0())
                .child(pill)
                .child(div().child(ui.txt_nw(ui.t(key))))
                .on_click(cx.listener(move |this, _, _, cx| this.nav(view, cx)));
            nav = nav.child(item);
        }
        nav.into_any_element()
    }

    fn render_main(&mut self, ui: &Ui, cx: &mut Context<Self>) -> AnyElement {
        let p = ui.p;
        let pad = (ui.vw * 0.03).max(px(14.)).min(px(28.));
        let (pad, radius) = if ui.vw <= px(520.) { (px(12.), px(16.)) } else { (pad, px(20.)) };
        let body = match self.view {
            View::Msg => self.render_msg(ui, cx),
            View::Files => self.render_files(ui, cx),
            View::Keys => self.render_keys(ui, cx),
            View::Vault => self.render_vault(ui, cx),
            View::Kx => self.render_kx(ui, cx),
        };
        let animated = appear(div().w_full().child(body), ("view", self.nav_gen), 260, 14.);
        div()
            .w_full()
            .bg(p.sf)
            .border_1()
            .border_color(p.ln)
            .rounded(radius)
            .p(pad)
            .flex()
            .flex_col()
            .when(self.busy, |d| d.child(div().mb(px(10.)).child(progress_bar(ui))))
            .child(animated)
            .into_any_element()
    }
}

impl Render for AlienApp {
    fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
        let ui = self.ui(window);
        let p = ui.p;
        self.sync_fields(&ui, cx);
        if let Some(f) = self.focus_req.take() {
            self.focus_field(f, window, cx);
        }
        window.set_window_title(&ui.t("appTitle"));
        let wide = ui.wide(900.);

        let header = self.render_header(&ui, cx);
        let nav = self.render_nav(&ui, wide, cx);
        let main = self.render_main(&ui, cx);

        let shell = if wide {
            div()
                .size_full()
                .flex()
                .flex_col()
                .items_center()
                .px(px(16.))
                .pt(px(16.))
                .child(div().w_full().max_w(px(1160.)).child(header))
                .child(
                    ui.row()
                        .w_full()
                        .max_w(px(1160.))
                        .flex_1()
                        .min_h_0()
                        .gap(px(20.))
                        .items_start()
                        .child(nav)
                        .child(div().id("page").flex_1().min_w_0().h_full().overflow_y_scroll().pb(px(28.)).child(main)),
                )
        } else {
            div()
                .size_full()
                .flex()
                .flex_col()
                .child(
                    div().id("page").flex_1().min_h_0().overflow_y_scroll().px(px(16.)).pt(px(16.)).child(
                        div().w_full().max_w(px(1040.)).mx_auto().pb(px(28.)).child(header).child(main),
                    ),
                )
                .child(nav)
        };

        let toast = self.toast.clone().map(|(text, err)| {
            div()
                .absolute()
                .left_0()
                .right_0()
                .bottom(px(if wide { 20. } else { 78. }))
                .flex()
                .justify_center()
                .px(px(16.))
                .child(appear(
                    div()
                        .px(px(18.))
                        .py(px(10.))
                        .rounded(px(99.))
                        .max_w(ui.vw * 0.9)
                        .bg(if err { p.er } else { p.ac })
                        .text_color(p.ai)
                        .text_size(px(14.))
                        .font_weight(FontWeight::SEMIBOLD)
                        .child(ui.txt(text)),
                    ("toast", self.toast_gen as usize),
                    220,
                    14.,
                ))
        });
        let dialog = self.render_dialog(&ui, cx);

        div()
            .id("root")
            .relative()
            .size_full()
            .bg(p.bg)
            .text_color(p.tx)
            .font(theme::ui_font())
            .text_size(px(16.))
            .line_height(px(24.))
            .key_context("App")
            .track_focus(&self.focus)
            .on_key_down(cx.listener(|this, ev: &gpui::KeyDownEvent, _, cx| {
                this.touch();
                if ev.keystroke.key == "escape" {
                    if this.dialog.is_some() || this.select_open.is_some() {
                        this.dialog = None;
                        this.select_open = None;
                        cx.notify();
                    }
                }
            }))
            .on_mouse_down(gpui::MouseButton::Left, cx.listener(|this, _, _, cx| {
                this.touch();
                if this.select_open.is_some() {
                    this.select_open = None;
                    cx.notify();
                }
            }))
            .on_drop(cx.listener(|this, paths: &ExternalPaths, _, cx| this.add_paths(paths.paths().to_vec(), cx)))
            .child(shell)
            .children(toast)
            .children(dialog)
    }
}
