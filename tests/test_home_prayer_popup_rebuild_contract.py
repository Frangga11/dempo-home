from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
MAIN = (ROOT / "launcher/app/src/main/java/com/gathin/tvhome/MainActivity.java").read_text(encoding="utf-8")
# The popup reaches Home's own views through `home.`; the contracts below are about what it does with them.
POPUP = (ROOT / "launcher/app/src/main/java/com/gathin/tvhome/PrayerPopup.java").read_text(encoding="utf-8").replace("home.", "")
END = "// end of PrayerPopup"
POPUP += END
MAIN += POPUP


def method_body(source, start, end):
    a = source.index(start)
    b = source.index(end, a)
    return source[a:b]


class HomePrayerPopupRebuildContractTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.popup = method_body(
            POPUP,
            "void showPrayerPopup()",
            END
        )
        cls.overlay = method_body(
            cls.popup,
            "private void showPrayerPopupOverlay(",
            "private void waitForFirstMove("
        )

    def test_popup_is_dedicated_and_does_not_rewire_shared_inputs_or_menu(self):
        self.assertNotIn("R.layout.popup_inputs", self.popup)
        self.assertNotIn("R.layout.item_input", self.popup)
        self.assertNotIn("showMenu(", self.popup)
        self.assertNotIn("ScrollView(", self.popup)
        self.assertIn("panel.setBackground(UniversalGlassMaterial.panel(home, panel, density, TvUiTokens.POPUP_RADIUS_DP,", self.popup)
        self.assertNotIn("prayerPopupGlassBackground", self.popup)

    def test_existing_prayer_schedule_source_and_six_cells_are_preserved(self):
        self.assertIn("PrayerTimes.getFullSchedule(home)", self.popup)
        self.assertIn("private String prayerPopup24Hour(String value)", MAIN)
        self.assertIn('"HH:mm"', MAIN)
        self.assertIn("R.drawable.ic_header_location", self.popup)
        self.assertIn("R.drawable.ic_header_mountain", self.popup)
        self.assertNotIn("800 mdpl", self.popup)
        self.assertIn("Location.chosen(home).altitudeMeters", self.popup)
        self.assertNotIn("±800", self.popup)
        self.assertIn("item.isNext", self.popup)
        self.assertIn("for (int pair = 0; pair < rowsOfTimes; pair++)", self.popup)
        self.assertIn("card.setFocusable(false);", self.popup)
        self.assertNotIn("scheduleFocus", self.popup)
        self.assertNotIn("focusOrder.add(header)", self.popup)
        self.assertIn("focusOrder.get(0)", self.popup)
        self.assertIn("prayerPopup24Hour(item.timeFormatted)", self.popup)

    def test_azan_preferences_schedule_and_existing_test_activity_are_reused(self):
        for token in (
            "Azan.isMasterEnabled(home)",
            "headingLp.topMargin = (int) (2 * density)",
            "headingLp.bottomMargin = (int) (2 * density)",
            "Azan.setMasterEnabled(home, enabled)",
            "Azan.schedule(home, PrayerTimes.getActiveZone(home))",
            "Azan.setSoundChoice(home, next)",
            "Azan.fetch(home, next)",
            "new Intent(home, AzanActivity.class)",
            'azanIntent.putExtra("prayer", 4)',
        ):
            self.assertIn(token, self.popup)

    def test_each_prayer_capsule_is_its_own_azan_switch_and_sunrise_stays_read_only(self):
        # Owner's request (2026-12-18): every capsule of today's schedule turns that prayer's azan on or off.
        self.assertIn("words.addView(createPrayerPopupText(item.name", self.popup)
        self.assertIn("prayerPopup24Hour(item.timeFormatted)", self.popup)
        self.assertIn("Azan.set(home, prayerIndex, on)", self.popup)
        self.assertIn("if (prayerIndex == 1)", self.popup)
        self.assertIn("focusOrder.addAll(prayerSwitches)", self.popup)
        self.assertIn("Azan.isMasterEnabled(home)", self.popup)
        self.assertIn("Suara Azan", self.popup)
        self.assertIn("Tes Suara", self.popup)

    def test_all_four_sound_choices_remain_available(self):
        for token in (
            "Azan.SOUND_MAKKAH", "Azan.SOUND_MADINAH",
            "Azan.SOUND_CHIME", "Azan.SOUND_SILENT"
        ):
            self.assertIn(token, self.popup)
        self.assertNotIn("SOUND_KLCC", self.popup)

    def test_compact_layout_is_measured_against_tv_safe_area_before_placement(self):
        self.assertIn("TvResponsiveLayout.safeInsetPx(root.getWidth())", self.popup)
        self.assertIn("TvResponsiveLayout.safeInsetPx(root.getHeight())", self.popup)
        self.assertIn("panel.measure(", self.popup)
        self.assertLess(
            self.popup.index("panel.setBackground(UniversalGlassMaterial.panel"),
            self.popup.index("panel.measure("),
        )
        self.assertIn("View.MeasureSpec.UNSPECIFIED", self.popup)
        self.assertIn("naturalContentHeight = panel.getMeasuredHeight()", self.popup)
        self.assertIn("Content exceeds Wi-Fi-to-Dock lane", self.popup)
        self.assertIn("Content fits Wi-Fi-to-Dock lane", self.popup)
        self.assertIn("scalePrayerPopupVerticalLayout(rows, contentScale)", self.popup)
        self.assertIn("scalePrayerPopupVerticalLayout(View view, float scale)", MAIN)
        self.assertIn("after compact reflow", self.popup)
        self.assertIn("panel.getMeasuredHeight()", self.popup)
        self.assertIn("showPrayerPopupOverlay(panel, rows, anchor, width, height, focusOrder, safeX, safeY)", self.popup)

    def test_popup_is_right_aligned_to_glass_dock_and_does_not_scroll_or_glide_content(self):
        self.assertIn("Gravity.TOP | Gravity.RIGHT", self.popup)
        self.assertIn("View prayerScheduleAnchor = findViewById(R.id.prayerTable)", self.popup)
        self.assertIn("prayerScheduleAnchor.getLocationOnScreen(scheduleOnScreen)", self.popup)
        self.assertIn("scheduleRightInRoot", self.popup)
        self.assertIn("root.getWidth() - scheduleRightInRoot", self.popup)
        self.assertIn("lp.rightMargin = Math.max(0, root.getWidth() - scheduleRightInRoot);", self.popup)
        self.assertNotIn("Math.max(safeX, root.getWidth() - scheduleRightInRoot)", self.popup)
        self.assertNotIn("wifiRightInRoot", self.popup)
        self.assertNotIn("glideToMenuRow(", self.popup)
        self.assertNotIn("ScrollView(", self.popup)

    def test_popup_top_uses_wifi_capsule_only_as_vertical_reference(self):
        self.assertIn("View topReference = findViewById(R.id.btnWifi)", self.popup)
        self.assertIn("topReference.getLocationOnScreen(topReferenceOnScreen)", self.popup)
        self.assertIn("topReference.getHeight()", self.popup)
        self.assertIn("referenceTop = topReferenceOnScreen[1]", self.popup)
        self.assertIn("Math.round(10 * density)", self.popup)
        self.assertIn("lp.topMargin = Math.max(safeY, referenceTop)", self.popup)
        self.assertIn("dockTopInRoot - Math.round(10 * density)", self.popup)
        self.assertIn("lp.height = Math.min(height, maxHeightBeforeDock)", self.popup)
        self.assertIn("bottomLimit - desiredTop", self.popup)
        self.assertNotIn("topReference.getWidth()", self.popup)

    def test_owner_refinement_header_next_prayer_schedule_cells_and_azan_status(self):
        self.assertIn("(int) (26 * density)", self.popup)
        self.assertIn("FrameLayout masterSwitch = new FrameLayout(home)", self.popup)
        self.assertIn("masterSwitch.addView(switchTrack", self.popup)
        self.assertIn("masterSwitch.addView(switchKnob", self.popup)
        self.assertIn("masterRow.setContentDescription(initialAzanEnabled", self.popup)
        self.assertIn("titleDivider", self.popup)
        self.assertIn("locationStack.setOrientation(LinearLayout.VERTICAL)", self.popup)
        self.assertIn('metres) : "", 9f,', self.popup)
        self.assertIn("(int) (54 * density)", self.popup)
        self.assertIn('createPrayerPopupText("Waktu Sholat Berikutnya", 9f', self.popup)
        self.assertIn('"JADWAL HARI INI", 10.5f', self.popup)
        self.assertNotIn("addPrayerPopupDivider(rows)", self.popup)
        self.assertNotIn("private void addPrayerPopupDivider", MAIN)
        self.assertEqual(self.popup.count("addPrayerPopupSpacing(rows)"), 6)
        self.assertIn("private void addPrayerPopupSpacing(LinearLayout rows)", MAIN)
        self.assertIn("spacer.setBackgroundColor(Color.TRANSPARENT)", MAIN)
        self.assertIn("Math.max(1, (int) density)", MAIN)
        self.assertIn("(int) density);", MAIN)
        self.assertIn('"OK Pilih . BACK Kembali.", 8f', self.popup)
        self.assertIn("Math.round(29 * density)", self.popup)

    def test_owner_typography_and_proportional_capsule_dimensions_are_exact(self):
        for token in (
            'createPrayerPopupText("WAKTU SHOLAT", 13f',
            'PrayerTimes.getShortZoneName(home), 11f',
            'metres) : "", 9f',
            '"Waktu Sholat Berikutnya", 9f',
            'nextPrayer.name : "Jadwal diperbarui", 15f',
            'prayerPopup24Hour(nextPrayer.timeFormatted) : "--:--", 14f',
            '"JADWAL HARI INI", 10.5f',
            'createPrayerPopupText(item.name, 10f',
            'prayerPopup24Hour(item.timeFormatted), 12f',
            'createPrayerPopupText(title, 11f',
            'createPrayerPopupText(description, 8f',
            '(int) (28 * density)',
            '"OK Pilih . BACK Kembali.", 8f',
            '((TextView) testRow.getChildAt(1)).setTextSize(10f)',
            '(int) (28 * density)',
            'ViewGroup.LayoutParams.MATCH_PARENT, (int) (54 * density)',
            'ViewGroup.LayoutParams.MATCH_PARENT, (int) (28 * density)',
            'headingLp.topMargin = (int) (2 * density)',
            'headingLp.bottomMargin = (int) (2 * density)',
            'view.setIncludeFontPadding(false)',
            'view.setLineSpacing(0f, 1f)',
            '(int) (12 * density));',
        ):
            self.assertIn(token, self.popup)


    def test_owner_width_contract_uses_115dp_cells_as_the_single_source_of_truth(self):
        self.assertIn("final int scheduleCapsuleWidthPx = Math.round(115 * density);", self.popup)
        self.assertIn("final int scheduleGapPx = Math.round(6 * density);", self.popup)
        self.assertIn("final int panelPaddingPx = Math.round(12 * density);", self.popup)
        self.assertIn("final int innerCapsuleWidthPx = 2 * scheduleCapsuleWidthPx + scheduleGapPx;", self.popup)
        self.assertIn("final int targetPopupWidthPx = innerCapsuleWidthPx + 2 * panelPaddingPx;", self.popup)
        self.assertIn("int width = Math.min(targetPopupWidthPx, safeWidth);", self.popup)
        self.assertIn("scheduleCapsuleWidthPx, Math.round(29 * density)", self.popup)
        self.assertIn("ViewGroup.LayoutParams.MATCH_PARENT, (int) (54 * density)", self.popup)
        self.assertIn("ViewGroup.LayoutParams.MATCH_PARENT, (int) (28 * density)", self.popup)

    def test_prayer_popup_uses_the_same_project_glassdrawable_as_other_glass_surfaces(self):
        # Quick Settings' glass, as every popup opened from the home screen.
        self.assertIn("panel.setBackground(UniversalGlassMaterial.panel(home, panel, density, TvUiTokens.POPUP_RADIUS_DP,", self.popup)
        self.assertIn("Backdrop.watch(panel)", self.popup)
        self.assertIn("glider.addCompanion(panel)", self.popup)
        self.assertNotIn("prayerPopupGlassBackground", MAIN)
        self.assertNotIn("new Backdrop.Fill()", MAIN)
        self.assertIn("UniversalGlassMaterial.controlIdle(home, density, 10f, 0x662D3741,", self.popup)
        self.assertIn("QuickSettingsDialog.installGliderIn(home, panel, new View[0], density)", self.popup)

    def test_focus_is_owned_by_popup_and_waits_for_the_first_move(self):
        for token in (
            "KEYCODE_DPAD_UP", "KEYCODE_DPAD_DOWN", "KEYCODE_DPAD_LEFT", "KEYCODE_DPAD_RIGHT",
            "KEYCODE_DPAD_CENTER", "KEYCODE_ENTER", "KEYCODE_BACK", "KEYCODE_ESCAPE",
            "findPrayerPopupDirectionalFocus(v, focusOrder, keyCode)",
            "double crossLimit = horizontal",
            "if (cross > crossLimit) continue;",
            "closeMenu(true)",
            "waitForFirstMove(panel, focusOrder.get(0))",
        ):
            self.assertIn(token, self.popup)
        self.assertNotIn("focusTopBarFallback()", self.popup)
        self.assertIn("case KeyEvent.KEYCODE_ESCAPE:", self.popup)
        self.assertIn("default:\n                            return false;", self.popup)

    def test_backdrop_and_glider_companion_are_popup_local(self):
        self.assertIn("Backdrop.watch(panel)", self.popup)
        self.assertIn("glider.addCompanion(panel)", self.popup)
        self.assertIn("glider.removeCompanion(panel)", MAIN)

    def test_azan_overlay_closes_popup_and_restores_its_original_home_anchor(self):
        self.assertIn("private View prayerPopupReturnAnchor;", MAIN)
        self.assertIn("private boolean prayerPopupRestoreFocusPending;", MAIN)
        self.assertIn("if (openMenu != null && prayerPopupReturnAnchor != null)", MAIN)
        self.assertIn("prayerPopupRestoreFocusPending = true;", MAIN)
        self.assertIn("returnAnchor.requestFocus()", MAIN)
        self.assertIn("activityResumed && openMenu == null", MAIN)
        self.assertIn("prayerPopupReturnAnchor = anchor;", self.popup)
        self.assertIn("prayerPopupRestoreFocusPending = false;", self.popup)


    def test_owner_visual_refinement_compacts_full_content_and_status_capsule(self):
        for token in (
            "(int) (4 * density)",
            "(int) (26 * density)",
            "(int) (54 * density)",
            "(int) (16 * density)",
            "headingLp.topMargin = (int) (2 * density)",
            "headingLp.bottomMargin = (int) (2 * density)",
            "Math.round(29 * density)",
            "(int) (31 * density)",
            "(int) (30 * density)",
            "createPrayerPopupText(title, 11f",
            "createPrayerPopupText(description, 8f",
            "naturalContentHeight > maxContentHeight",
            "View.MeasureSpec.UNSPECIFIED",
        ):
            self.assertIn(token, self.popup)
        self.assertNotIn("View.MeasureSpec.AT_MOST", self.popup)
        self.assertIn("private void addPrayerPopupSpacing(LinearLayout rows)", MAIN)
        self.assertIn("spacer.setBackgroundColor(Color.TRANSPARENT)", MAIN)
        self.assertIn("lp.setMargins((int) (7 * density), 0", MAIN)


    def test_owner_focus_capsules_and_indonesian_copy_are_restored(self):
        for token in (
            'createPrayerPopupText("Waktu Sholat Berikutnya", 9f',
            '"Tes Suara Azan", "Dengarkan contoh suara azan", "▶  UJI"',
            "nextCard.setBackground(prayerPopupCardBackground(false))",
            "masterRow.setBackground(prayerPopupCardBackground(false))",
            "soundRow.setBackground(prayerPopupCardBackground(false))",
            "testRow.setBackground(prayerPopupCardBackground(false))",
            "QuickSettingsDialog.moveDialogGliderTo(v, cursor, density, 10f)",
        ):
            self.assertIn(token, self.popup)
        self.assertNotIn('createPrayerPopupText("Waktu Solat Berikutnya"', self.popup)
        self.assertNotIn('"Test Sound"', self.popup)




    def test_azan_master_control_is_a_real_accessible_switch(self):
        for token in (
            "private void updatePrayerPopupSwitch(View track, View knob, boolean enabled)",
            "track.setBackground(trackShape)",
            "knob.setBackground(knobShape)",
            "knob.setTranslationX(enabled ? 16 * density : 0f)",
        ):
            self.assertIn(token, MAIN)
        # The master switch is the same small switch as each prayer's, in the same column (owner, 2026-12-18).
        self.assertIn("updateMiniSwitch(switchTrack, switchKnob, enabled)", self.popup)
        self.assertIn("(int) (24 * density), (int) (13 * density), Gravity.CENTER", self.popup)
        self.assertIn("(int) (26 * density), (int) (15 * density)", self.popup)
        self.assertIn("(int) (30 * density)", self.popup)
        self.assertIn("Azan.schedule(home, PrayerTimes.getActiveZone(home))", self.popup)

    def test_popup_reflows_full_content_before_height_is_clamped(self):
        self.assertLess(self.popup.index("scalePrayerPopupVerticalLayout(rows, contentScale)"),
                        self.popup.index("showPrayerPopupOverlay(panel, rows, anchor"))
        self.assertIn("naturalContentHeight = panel.getMeasuredHeight()", self.popup)
        self.assertIn("Content fits Wi-Fi-to-Dock lane", self.popup)


if __name__ == "__main__":
    unittest.main()

