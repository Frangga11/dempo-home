"""Regression contracts for the global Frosted Silver Glass visual system."""
from pathlib import Path
import re
import unittest
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "launcher/app/src/main/java/com/gathin/tvhome"
RES = ROOT / "launcher/app/src/main/res"


def java_int(name):
    source = (JAVA / "TvUiTokens.java").read_text(encoding="utf-8")
    match = re.search(rf"static final int {name} = (0x[0-9A-Fa-f]+);", source)
    if not match:
        raise AssertionError(f"Missing Java token: {name}")
    return "#" + match.group(1)[2:].upper()


def java_float(name):
    source = (JAVA / "TvUiTokens.java").read_text(encoding="utf-8")
    match = re.search(rf"static final float {name} = ([0-9.]+)f;", source)
    if not match:
        raise AssertionError(f"Missing Java float token: {name}")
    return float(match.group(1))


class GlobalFrostedSilverGlassContractTest(unittest.TestCase):
    def test_java_and_xml_semantic_palette_stay_synchronized(self):
        xml = ET.parse(RES / "values/colors.xml").getroot()
        values = {node.attrib["name"]: node.text.strip().upper()
                  for node in xml.findall("color")}
        mapping = {
            "SHELL": "tv_ui_shell",
            "SURFACE": "tv_ui_surface",
            "SURFACE_FOCUSED": "tv_ui_surface_focused",
            "SURFACE_SELECTED": "tv_ui_surface_selected",
            "POPUP_SURFACE": "tv_ui_popup_surface",
            "DOCK_SURFACE": "tv_ui_dock_surface",
            "TEXT_PRIMARY": "tv_ui_text_primary",
            "TEXT_SECONDARY": "tv_ui_text_secondary",
            "ACCENT_BLUE": "tv_ui_accent_blue",
            "ACCENT_CYAN": "tv_ui_focus_cyan",
            "FOCUS_BORDER": "tv_ui_focus_border",
            "BORDER": "tv_ui_border",
            "DISABLED_SURFACE": "tv_ui_disabled_surface",
            "DISABLED_BORDER": "tv_ui_disabled_border",
            "DISABLED_TEXT": "tv_ui_disabled_text",
            "FOCUS_HALO": "tv_ui_focus_halo",
            "GLASS_VEIL_COLOR": "tv_ui_glass_veil",
            "NAV_SELECTION_BORDER": "tv_ui_selected_border",
        }
        for java_name, xml_name in mapping.items():
            with self.subTest(token=java_name):
                self.assertEqual(values[xml_name], java_int(java_name))

    def test_focused_selected_and_pressed_are_distinct_states(self):
        self.assertNotEqual(java_int("ACCENT_CYAN"), java_int("NAV_SELECTION_BORDER"))
        selector = ET.parse(RES / "drawable/selector_glass_dialog_list_item_bg.xml").getroot()
        ns = "{http://schemas.android.com/apk/res/android}"
        states = {item.attrib.get(ns + "state_focused"): item for item in selector.findall("item")}
        self.assertIn("true", states)
        focused = states["true"].find("shape/stroke")
        activated = next(item for item in selector.findall("item")
                         if item.attrib.get(ns + "state_activated") == "true")
        selected = activated.find("shape/stroke")
        self.assertEqual(focused.attrib[ns + "color"], "@color/tv_ui_settings_cursor")
        self.assertEqual(selected.attrib[ns + "color"], "@color/tv_ui_selected_border")

    def test_recent_apps_focus_does_not_scale_cards_and_keeps_readable_label(self):
        source = (JAVA / "RecentAppsAdapter.java").read_text(encoding="utf-8")
        self.assertNotIn("scaleX(1.06f)", source)
        self.assertNotIn("scaleX(0.94f)", source)
        self.assertNotIn("scaleX(1.16f)", source)
        self.assertIn("tvAppLabel.setTextColor(TvUiTokens.TEXT_PRIMARY)", source)
        layout = ET.parse(RES / "layout/item_recent_app.xml").getroot()
        ns = "{http://schemas.android.com/apk/res/android}"
        card = next(node for node in layout.iter()
                    if node.attrib.get("{http://schemas.android.com/apk/res/android}id") == "@+id/cardContainer")
        self.assertEqual(card.attrib.get(ns + "foreground"), "@drawable/bg_recent_card_focus")
        # AppAdapter replaces bg_recent_card.xml with a dynamic GradientDrawable.
        # Keep its 1dp normal silver stroke and 26dp radius in the runtime drawable.
        bind = source.split("GradientDrawable cardBg = new GradientDrawable();", 1)[1].split(
            "// Squircle style adaptation", 1
        )[0]
        self.assertIn("cardBg.setStroke(Math.round(1f * density), 0x99DCE5ED)", bind)
        self.assertIn("cardBg.setCornerRadius(26 * density)", bind)
        self.assertLess(bind.index("cardBg.setStroke("), bind.index("cardContainer.setBackground(cardBg)"))
        ring = ET.parse(RES / "drawable/bg_recent_card_focus.xml").getroot()
        focused = next(item for item in ring.findall("item")
                       if item.attrib.get(ns + "state_focused") == "true")
        self.assertEqual(focused.find("shape/stroke").attrib[ns + "color"], "@color/tv_ui_focus_border")

    def test_popup_choices_keep_selected_state_without_focus_zoom(self):
        sheet = (JAVA / "SettingsSheet.java").read_text(encoding="utf-8")
        rows = (JAVA / "SettingsRows.java").read_text(encoding="utf-8")
        self.assertIn("row.setSelected(true)", sheet)
        self.assertIn("static Drawable capsule(", rows)
        for source in (sheet, rows):
            self.assertNotIn("scaleX(", source)
            self.assertNotIn("scaleY(", source)

    def test_media_popup_dpad_focus_does_not_zoom_controls(self):
        main = (JAVA / "MainActivity.java").read_text(encoding="utf-8")
        listener = main.split("View.OnFocusChangeListener btnFocus", 1)[1].split("dialog.show();", 1)[0]
        self.assertNotIn("scaleX(", listener)
        self.assertNotIn("scaleY(", listener)
        self.assertIn("SoundEffects.playNav()", listener)

    def test_weather_and_shared_focus_helpers_never_scale_controls(self):
        weather = (JAVA / "WeatherActivity.java").read_text(encoding="utf-8")
        helper = weather.split("private void setupFocusAnimation", 1)[1].split("private void setupCardFocus", 1)[0]
        self.assertNotIn("scaleX(", helper)
        self.assertNotIn("scaleY(", helper)
        indicator = (JAVA / "TvFocusIndicator.java").read_text(encoding="utf-8")
        self.assertNotIn(".scaleX(hasFocus", indicator)
        self.assertNotIn(".scaleY(hasFocus", indicator)
        self.assertIn("new int[]{android.R.attr.state_pressed}, pressed", indicator)
        self.assertIn("new int[]{-android.R.attr.state_enabled}, disabled", indicator)
        self.assertIn("TvUiTokens.DISABLED_TEXT", indicator)
        self.assertIn("createRoundedStateBackground", indicator)
        self.assertIn("createOvalStateBackground", indicator)

    def test_interactive_glass_selectors_distinguish_disabled_pressed_and_focus(self):
        ns = "{http://schemas.android.com/apk/res/android}"
        expected = {
            "bg_dialog_btn.xml": ["enabled", "pressed", "focused"],
            "bg_np_round_btn.xml": ["enabled", "pressed", "focused"],
            "bg_circle_close_all.xml": ["enabled", "pressed", "focused"],
            "bg_location_pill.xml": ["enabled", "pressed", "focused"],
            "weather_card_bg.xml": ["enabled", "pressed", "focused"],
            "weather_pill_bg.xml": ["enabled", "pressed", "focused"],
            "selector_glass_dialog_button_bg.xml": ["enabled", "pressed", "focused"],
            "selector_glass_dialog_list_item_bg.xml": ["enabled", "pressed", "focused", "activated"],
            "bg_location_state_pill.xml": ["enabled", "pressed", "focused", "selected"],
            "prayer_pill_bg.xml": ["enabled", "pressed", "focused"],
            "input_row_bg.xml": ["enabled", "pressed", "focused"],
            "bg_location_zone_card.xml": ["enabled", "pressed", "focused"],
            "bg_track_info_selector.xml": ["enabled", "pressed", "focused"],
            "header_nav_tab_bg.xml": ["enabled", "focused", "pressed", "selected"],
            "bg_recent_card_focus.xml": ["enabled", "pressed", "focused"],
        }
        for filename, states in expected.items():
            root = ET.parse(RES / "drawable" / filename).getroot()
            actual = []
            for item in root.findall("item"):
                state = next((name for name in ("enabled", "pressed", "focused", "activated", "selected")
                              if item.attrib.get(ns + "state_" + name) == ("false" if name == "enabled" else "true")), None)
                if state:
                    actual.append(state)
            with self.subTest(resource=filename):
                self.assertEqual(actual[:len(states)], states)

        text_selector = ET.parse(RES / "drawable/dialog_btn_text.xml").getroot()
        disabled = text_selector.findall("item")[0]
        self.assertEqual(disabled.attrib.get(ns + "state_enabled"), "false")
        self.assertEqual(disabled.attrib.get(ns + "color"), "@color/tv_ui_disabled_text")

    def test_pressed_state_precedes_focused_and_selected_selector_states(self):
        ns = "{http://schemas.android.com/apk/res/android}"
        button = ET.parse(RES / "drawable/selector_glass_dialog_button_bg.xml").getroot()
        button_items = button.findall("item")
        button_pressed = next(i for i, item in enumerate(button_items)
                              if item.attrib.get(ns + "state_pressed") == "true")
        button_focused = next(i for i, item in enumerate(button_items)
                              if item.attrib.get(ns + "state_focused") == "true")
        self.assertLess(button_pressed, button_focused)
        self.assertEqual(button_items[0].attrib.get(ns + "state_enabled"), "false")
        rows = ET.parse(RES / "drawable/selector_glass_dialog_list_item_bg.xml").getroot()
        row_items = rows.findall("item")
        row_pressed = next(i for i, item in enumerate(row_items)
                           if item.attrib.get(ns + "state_pressed") == "true")
        row_focused = next(i for i, item in enumerate(row_items)
                           if item.attrib.get(ns + "state_focused") == "true")
        self.assertLess(row_pressed, row_focused)
        self.assertEqual(row_items[0].attrib.get(ns + "state_enabled"), "false")

    def test_app_focus_scale_matches_classic_values_without_changing_layout_or_elevation(self):
        adapter = (JAVA / "AppAdapter.java").read_text(encoding="utf-8")
        self.assertEqual(java_float("CARD_FOCUS_SCALE"), 1.0)
        self.assertEqual(java_float("NAV_FOCUS_SCALE"), 1.0)
        self.assertIn("static final float DOCK_FOCUS_SCALE = 1.12f;", adapter)
        self.assertIn("static final float GRID_FOCUS_SCALE = 1.10f;", adapter)
        self.assertIn("static final float LAYOUT_FOCUS_RESERVATION_SCALE = 1.07f;", adapter)
        self.assertIn("/ LAYOUT_FOCUS_RESERVATION_SCALE", adapter)
        self.assertNotIn("setElevation(", adapter)
        self.assertNotIn("translationZ(", adapter)
        self.assertNotIn(".translationY(focused ? density * 4f : -density * 6f)", adapter)
        self.assertIn(".translationY(0f)", adapter)

    def test_glider_is_the_single_focus_cursor_and_grid_has_one_scroll_owner(self):
        source = (JAVA / "Glider.java").read_text(encoding="utf-8")
        self.assertIn("paint.setColor(TvUiTokens.FOCUS_HALO)", source)
        self.assertIn("focusStroke.setColor(TvUiTokens.FOCUS_BORDER)", source)
        self.assertIn("focusStroke.setAlpha(Math.round(220 * opacity))", source)
        self.assertIn("rim = new GlassRim(", source)
        self.assertNotIn("FOCUS_ALPHA", source)
        main = (JAVA / "MainActivity.java").read_text(encoding="utf-8")
        self.assertIn("new FocusControlledGridLayoutManager(this, COLUMNS)", main)
        self.assertNotIn("R.id.glass", main)
        self.assertNotIn("GlassView", main)
        scroll_owner = (JAVA / "FocusControlledGridLayoutManager.java").read_text(encoding="utf-8")
        self.assertIn("onRequestChildFocus(", scroll_owner)
        self.assertIn("return true;", scroll_owner)

    def test_classic_mode_label_move_transaction_and_column_rebuild_are_explicit(self):
        strings = ET.parse(RES / "values/strings.xml").getroot()
        label = next(node for node in strings.findall("string")
                     if node.attrib.get("name") == "apps_other_label")
        self.assertEqual(label.text, 'APLIKASI LAINNYA • TAHAN OK UNTUK ATUR')
        main = (JAVA / "MainActivity.java").read_text(encoding="utf-8")
        self.assertIn("startMove(key, false);", main)
        self.assertIn("adapter.beginMoveTransaction()", main)
        self.assertIn("finishMoveFromUser(true)", main)
        self.assertIn("finishMoveFromUser(false)", main)
        self.assertIn("dpadCenterHeld = event.getAction() == KeyEvent.ACTION_DOWN;", main)
        self.assertIn("moveWaitRelease = dpadCenterHeld;", main)
        self.assertIn("applyGridColumns(preferences.capacity);", main)
        adapter = (JAVA / "AppAdapter.java").read_text(encoding="utf-8")
        self.assertIn("boolean beginMoveTransaction()", adapter)
        self.assertIn("boolean commitMoveTransaction()", adapter)
        self.assertIn("void cancelMoveTransaction()", adapter)

    def test_glass_rim_uses_neutral_silver_and_restrained_cyan(self):
        source = (JAVA / "GlassRim.java").read_text(encoding="utf-8")
        self.assertIn("0xD9E2E8EE", source)
        self.assertIn("0xA650DDF2", source)
        self.assertNotIn("0xC084FC", source)
        self.assertNotIn("0xFDE047", source)

    def test_core_surfaces_keep_opaque_fallback_and_silver_identity(self):
        fallback = (JAVA / "GlassDrawable.java").read_text(encoding="utf-8")
        tokens = (JAVA / "TvUiTokens.java").read_text(encoding="utf-8")
        self.assertIn("TvUiTokens.GLASS_VEIL_COLOR, VEIL_ALPHA,", fallback)
        self.assertIn("TvUiTokens.POPUP_SURFACE, TvUiTokens.BORDER);", fallback)
        self.assertIn("solidSurface.setColor(fallbackSurfaceColor)", fallback)
        self.assertIn("solidBorder.setColor(fallbackBorderColor)", fallback)
        self.assertEqual(int(java_int("POPUP_SURFACE")[1:3], 16), 255)
        self.assertEqual(int(java_int("DOCK_SURFACE")[1:3], 16), 255)
        self.assertIn("0x88343E48", tokens)

    def test_dynamic_islamic_text_and_active_prayer_use_protected_gold_tokens(self):
        main = (JAVA / "MainActivity.java").read_text(encoding="utf-8")
        tokens = (JAVA / "TvUiTokens.java").read_text(encoding="utf-8")
        self.assertIn("labels[i].setTextColor(TvUiTokens.ISLAMIC_GOLD)", main)
        self.assertIn("times[i].setTextColor(TvUiTokens.ISLAMIC_GOLD)", main)
        self.assertIn("labels[i].setShadowLayer(3f * density", main)
        self.assertIn("times[i].setShadowLayer(3f * density", main)
        self.assertIn("ayahArabic.setTextColor(TvUiTokens.ISLAMIC_GOLD)", main)
        self.assertIn("ayahArabic.setShadowLayer(3f * density", main)
        self.assertIn("static final int ISLAMIC_GOLD = 0xFFFFC45A", tokens)
        self.assertIn("static final int ISLAMIC_TEXT_SHADOW = 0xCC000000", tokens)
        self.assertIn("meaningLabel.setTextColor(TvUiTokens.TEXT_SECONDARY)", main)
        self.assertIn("hijri.setTextColor(TvUiTokens.TEXT_SECONDARY)", main)
        self.assertIn("arabic.setTextDirection(View.TEXT_DIRECTION_RTL)", main)
        self.assertIn("arabic.setGravity(Gravity.RIGHT)", main)

    def test_islamic_arabic_visual_uses_gold_and_preserves_rtl(self):
        ns = "{http://schemas.android.com/apk/res/android}"
        home = ET.parse(RES / "layout/activity_main.xml").getroot()
        ayah = next(node for node in home.iter()
                    if node.attrib.get(ns + "id") == "@+id/ayahArabic")
        self.assertEqual(ayah.attrib[ns + "textDirection"], "rtl")
        self.assertEqual(ayah.attrib[ns + "layoutDirection"], "ltr")
        self.assertEqual(ayah.attrib[ns + "gravity"], "end")
        self.assertEqual(ayah.attrib[ns + "textColor"], "@color/tv_ui_islamic_gold")
        self.assertEqual(ayah.attrib[ns + "fontFamily"], "@font/amiri_quran")
        self.assertEqual(ayah.attrib[ns + "shadowColor"], "#CC000000")
        translation = next(node for node in home.iter()
                           if node.attrib.get(ns + "id") == "@+id/ayahText")
        self.assertEqual(translation.attrib[ns + "textColor"], "#F2FFFFFF")
        self.assertEqual(translation.attrib[ns + "textDirection"], "ltr")
        self.assertEqual(translation.attrib[ns + "shadowColor"], "#99000000")
        self.assertEqual(translation.attrib[ns + "maxLines"], "2")
        nightstand = ET.parse(RES / "layout/view_nightstand.xml").getroot()
        hijri = next(node for node in nightstand.iter()
                     if node.attrib.get(ns + "id") == "@+id/nightstandHijri")
        self.assertEqual(hijri.attrib[ns + "textColor"], "@color/tv_ui_text_secondary")

    def test_remaining_location_and_recent_surfaces_keep_silver_fallbacks(self):
        ns = "{http://schemas.android.com/apk/res/android}"
        zone = ET.parse(RES / "drawable/bg_location_zone_card.xml").getroot()
        zone_focused = next(item for item in zone.findall("item")
                            if item.attrib.get(ns + "state_focused") == "true")
        self.assertEqual(zone_focused.find("shape/solid").attrib[ns + "color"], "@color/tv_ui_focus_halo")
        self.assertEqual(zone_focused.find("shape/stroke").attrib[ns + "color"], "@color/tv_ui_settings_cursor")
        recent = ET.parse(RES / "drawable/bg_recent_card.xml").getroot()
        self.assertEqual(recent.find("solid").attrib[ns + "color"], "#C83B4651")
        self.assertEqual(recent.find("stroke").attrib[ns + "color"], "#99DCE5ED")

    def test_profile_active_state_is_silver_and_distinct_from_cyan_focus(self):
        modern = (JAVA / "ModernSettingsDialog.java").read_text(encoding="utf-8")
        switch = (JAVA / "UserSwitchDialog.java").read_text(encoding="utf-8")
        self.assertIn("tvTag.setTextColor(TvUiTokens.ACCENT_SECTION)", modern)
        self.assertIn("pRow.setSelected(isCur)", modern)
        self.assertIn("pRow.setBackground(capsule(activity, density, TvUiTokens.NAV_ROW_RADIUS_DP))", modern)
        self.assertIn("activeLabel.setTextColor(TvUiTokens.ACCENT_SECTION)", switch)
        self.assertIn("itemCol.setSelected(isActive)", switch)
        self.assertIn("HomePopupStyle.show(activity, root, controls.toArray(new View[0]), first, onDismiss)", switch)
        style = (JAVA / "HomePopupStyle.java").read_text(encoding="utf-8")
        self.assertIn("QuickSettingsDialog.installDialogGlider(activity, dialog, controls, density)", style)
        indicator = (JAVA / "TvFocusIndicator.java").read_text(encoding="utf-8")
        self.assertIn("states.addState(new int[]{android.R.attr.state_focused}, focused)", indicator)
        self.assertIn("states.addState(new int[]{android.R.attr.state_selected}, selected)", indicator)

    def test_dynamic_location_cards_expose_disabled_pressed_and_focus_states(self):
        source = (JAVA / "LocationActivity.java").read_text(encoding="utf-8")
        self.assertGreaterEqual(source.count("new int[]{-android.R.attr.state_enabled}, disabled"), 2)
        self.assertGreaterEqual(source.count("new int[]{android.R.attr.state_pressed}, pressed"), 2)
        self.assertGreaterEqual(source.count("new int[]{android.R.attr.state_focused}, on"), 2)
        self.assertIn("TvUiTokens.DISABLED_SURFACE", source)
        self.assertIn("TvUiTokens.DISABLED_BORDER", source)

    def test_home_islamic_and_manual_update_focus_use_shared_silver_tokens(self):
        main = (JAVA / "MainActivity.java").read_text(encoding="utf-8")
        self.assertNotIn("0xFF7DD3FC", main)
        self.assertNotIn("0x997DD3FC", main)
        self.assertNotIn("0x443B5872", main)
        self.assertNotIn("0x553B5872", main)
        self.assertNotIn("0x8064D2FF", main)
        self.assertIn("TvFocusIndicator.createRoundedStateBackground(", main)
        # Daily Ayah now intentionally uses one rounded footer TUTUP capsule; its old oval X control was removed.
        self.assertIn("TvFocusIndicator.createRoundedStateBackground(", main)
        self.assertIn("closeAction.setBackground(closeFocus)", main)
        self.assertIn("TvUiTokens.FOCUS_HALO", main)
        self.assertIn("TvUiTokens.FOCUS_BORDER", main)

    def test_dynamic_dialog_focus_surfaces_use_shared_silver_tokens(self):
        main = (JAVA / "MainActivity.java").read_text(encoding="utf-8")
        # Popups take every focus surface from the shared rows; the main activity paints none itself.
        rows = (JAVA / "SettingsRows.java").read_text(encoding="utf-8")
        self.assertIn("cursor ? TvUiTokens.SETTINGS_CURSOR : TvUiTokens.NAV_SELECTION_BORDER", rows)
        self.assertNotIn("setSingleChoiceItems", main)
        self.assertNotIn("new int[]{0xFF000000", main)
        settings = (JAVA / "ModernSettingsDialog.java").read_text(encoding="utf-8")
        self.assertNotIn("0xFF176B87", settings)
        self.assertNotIn("0xFF4A4E5C", settings)

    def test_changed_drawable_resources_are_valid_xml(self):
        names = [
            "bg_glass_dialog.xml", "glass_panel.xml", "bg_floating_dock.xml",
            "bg_location_pill.xml",
            "bg_app_pill.xml", "bg_app_pill_focused.xml", "bg_app_pill_unfocused.xml",
            "bg_recent_card_focus.xml",
            "selector_glass_dialog_button_bg.xml", "selector_glass_dialog_list_item_bg.xml",
            "header_nav_tab_bg.xml", "bg_recent_apps_glass.xml", "bg_media_app_pill.xml",
            "bg_np_round_btn.xml", "input_row_bg.xml", "bg_dialog_btn.xml",
            "bg_location_state_pill.xml", "bg_location_zone_card.xml", "prayer_pill_bg.xml",
            "bg_track_info_selector.xml", "tile_bg.xml", "bg_ram_pill.xml",
            "bg_circle_close_all.xml", "header_glass_pill_bg.xml", "bg_recent_card.xml",
            "bg_app_squircle.xml", "dialog_btn_text.xml", "pill_text.xml",
            "pill_text_dim.xml", "pill_text_mid.xml", "top_text.xml", "top_text_dim.xml",
            "weather_card_bg.xml", "weather_pill_bg.xml", "bg_weather_tab_active.xml",
            "selector_daily_row_bg.xml",
        ]
        for name in names:
            with self.subTest(resource=name):
                ET.parse(RES / "drawable" / name)


    def test_recent_apps_ram_pill_preserves_original_content_insets(self):
        ns = "{http://schemas.android.com/apk/res/android}"
        ram = ET.parse(RES / "drawable/bg_ram_pill.xml").getroot()
        padding = ram.find("padding")
        self.assertEqual(padding.attrib[ns + "left"], "20dp")
        self.assertEqual(padding.attrib[ns + "top"], "9dp")
        self.assertEqual(padding.attrib[ns + "right"], "20dp")
        self.assertEqual(padding.attrib[ns + "bottom"], "9dp")

    def test_single_focus_cursor_uses_shared_glass_rim_and_cyan_tokens(self):
        source = (JAVA / "Glider.java").read_text(encoding="utf-8")
        self.assertIn("private final GlassRim rim;", source)
        self.assertIn("focusStroke.setColor(TvUiTokens.FOCUS_BORDER)", source)
        self.assertIn("rim = new GlassRim(", source)
        self.assertNotIn("DockBreathingBorderView", source)


if __name__ == "__main__":
    unittest.main()
