"""Regression contracts for the Classic Dock and Grid page and persistent app Move Mode."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
MAIN = (ROOT / "launcher/app/src/main/java/com/gathin/tvhome/MainActivity.java").read_text(encoding="utf-8")
APP_ADAPTER = (ROOT / "launcher/app/src/main/java/com/gathin/tvhome/AppAdapter.java").read_text(encoding="utf-8")
GLIDER = (ROOT / "launcher/app/src/main/java/com/gathin/tvhome/Glider.java").read_text(encoding="utf-8")


class ProgressiveGridExpansionContractTest(unittest.TestCase):
    def test_classic_scroll_host_recalculates_bottom_dock_spacer_after_measurement(self):
        start = MAIN.index("gridWrap.addOnLayoutChangeListener")
        end = MAIN.index("// Resolve the bottom anchor", start)
        layout_listener = MAIN[start:end]
        self.assertIn("parkDock();", layout_listener)
        park = MAIN[MAIN.index("private boolean parkDock()"):MAIN.index("/** Applies the 30dp", MAIN.index("private boolean parkDock()"))]
        self.assertIn("if (classicHomeHostActive)", park)
        self.assertIn("updateClassicDockSpacer();", park)

        host = MAIN[MAIN.index("private void activateClassicHomeHost"):
                    MAIN.index("private void deactivateClassicHomeHost")]
        self.assertIn("classicHomeContent.addView(classicDockSpacer", host)
        self.assertIn("classicHomeContent.addView(dockRecycler, 1)", host)
        self.assertIn("classicHomeContent.addView(grid)", host)

    def test_classic_dock_spacer_update_is_idempotent_and_does_not_force_layout(self):
        start = MAIN.index("private void updateClassicDockSpacer()")
        end = MAIN.index("private void scrollClassicHomeToRow", start)
        method = MAIN[start:end]
        self.assertIn("if (dockLayoutChanged) dockRecycler.setLayoutParams(dockParams);", method)
        self.assertIn("if (spacerParams != null && spacerParams.height != wanted)", method)
        self.assertNotIn("classicHomeScroll.requestLayout()", method)
        park = MAIN[MAIN.index("private boolean parkDock()"):MAIN.index("/** Applies the 30dp", MAIN.index("private boolean parkDock()"))]
        self.assertIn("updateClassicDockSpacer();", park)

    def test_classic_layout_pass_does_not_refresh_dock_adapter_or_rebuild_focus_targets(self):
        start = MAIN.index("private boolean parkDock()")
        end = MAIN.index("/** Applies the 30dp", start)
        method = MAIN[start:end]
        classic = method[method.index("if (classicHomeHostActive)"):method.index("        applyDockLayout();")]
        self.assertIn("updateClassicDockSpacer();", classic)
        self.assertNotIn("dockAdapter.refresh()", classic)
        self.assertNotIn("applyDockLayout();", classic)
        self.assertIn("applyDockLayout();", method)


    def test_column_change_updates_every_consumer_at_once(self):
        columns = MAIN[MAIN.index("private void applyGridColumns(int columns)"):MAIN.index("private void applyDockLayout()")]
        for consumer in ("adapter.setGridColumns(columns);", "COLUMNS = columns;", ".setSpanCount(columns);"):
            self.assertIn(consumer, columns)
        layout = MAIN[MAIN.index("private void applyDockLayout()"):]
        self.assertLess(layout.index("applyGridColumns(preferences.capacity);"),
                        layout.index("adapter.refreshPresentation();"))
        self.assertIn("COLUMNS = DockPreferences.load(this).capacity;", MAIN)
        self.assertIn("navigationPrefs.getString(NavigationState.HOME_FOCUS_KEY, null)", MAIN)
        self.assertIn("putString(NavigationState.HOME_FOCUS_KEY, lastFocusedKey)", MAIN)

    def test_header_never_receives_focus_while_move_mode_is_open(self):
        method = MAIN[MAIN.index("private boolean focusTopBarFallback"):MAIN.index("private void focusLastTile")]
        self.assertIn("movingPos >= 0", method)


class ThreeRowFramePopupContractTest(unittest.TestCase):

    def test_move_mode_does_not_leave_recycler_item_animation_ghosts(self):
        self.assertNotIn("DefaultItemAnimator moveSlide", MAIN)
        self.assertNotIn("recycler.setItemAnimator(moveSlide)", MAIN)
        start = MAIN[MAIN.index("private void startMove(String key"):MAIN.index("private void startMoveWhenLaidOut")]
        self.assertIn("recycler.setItemAnimator(null)", start)
        finish = MAIN[MAIN.index("private void finishMoveState"):MAIN.index("private void restoreMovingTile")]
        self.assertIn("movingCard.animate().cancel()", finish)
        self.assertIn("movingCard.setRotation(0f)", finish)


class FocusShapeAndMoveModeSyncContractTest(unittest.TestCase):
    def test_dock_focus_coordinates_include_visual_ancestor_translation(self):
        self.assertIn("private void offsetByAncestorTranslation(View card, Rect bounds)", MAIN)
        self.assertIn("offsetByAncestorTranslation(card, r);", MAIN)
        self.assertIn("if (inDock) glider.moveToScreen(", MAIN)

    def test_grid_scroll_does_not_apply_to_dock_owned_glider(self):
        listener = MAIN[MAIN.index("grid.addOnScrollListener"):MAIN.index("btnInputs = findViewById")]
        self.assertIn("isCurrentFocusInside(dockRecycler)", listener)
        self.assertIn("syncFocusedDockGlider();", listener)
        self.assertIn("glider.scrolled(dy);", listener)

    def test_move_mode_dock_down_repartitions_before_preserving_column(self):
        method = APP_ADAPTER[APP_ADAPTER.index("boolean unpinFromDockAtGridPosition"):
                             APP_ADAPTER.index("private void replacePresentationOrder")]
        self.assertIn("presentationSnapshot = null;", method)
        self.assertIn("DockLayoutModel.Snapshot<Entry> updatedSnapshot = dockSnapshot();", method)
        self.assertIn("new ArrayList<>(updatedSnapshot.gridItems)", method)
        self.assertIn("new ArrayList<>(updatedSnapshot.dockItems)", method)
        self.assertIn("insertAtPosition(finalGrid, selected, gridPosition)", method)

    def test_grid_scroll_carries_the_cursor_along(self):
        listener = MAIN[MAIN.index("grid.addOnScrollListener"):MAIN.index("btnInputs = findViewById")]
        self.assertIn("} else {", listener)
        self.assertIn("glider.scrolled(dy);", listener)
        self.assertIn("private void syncFocusedAppGlider()", MAIN)

    def test_move_mode_focus_suppresses_home_shelf_copy(self):
        focused = MAIN[MAIN.index("private void handleTileFocused"):MAIN.index("public boolean onDockTileKey")]
        self.assertIn("if (inDock && movingPos < 0) showHero(position);", focused)
        start = MAIN[MAIN.index("private void startMove(String key"):MAIN.index("private void startMoveWhenLaidOut")]
        self.assertIn("hideShelfImmediately();", start)


    def test_move_mode_uses_one_glider_and_removes_black_shadow(self):
        start = MAIN[MAIN.index("private void startMove(String key"):MAIN.index("private void startMoveWhenLaidOut")]
        restore = MAIN[MAIN.index("private void restoreMovingTile"):MAIN.index("private void stepMove")]
        finish = MAIN[MAIN.index("private void finishMoveState()"):MAIN.index("private void restoreMovingTile")]
        self.assertIn("glider.setMoveModeActive(true, isGlassEffectsEnabled());", start)
        self.assertIn("glider.setMoveModeActive(true, isGlassEffectsEnabled());", restore)
        self.assertIn("glider.setMoveModeActive(false, isGlassEffectsEnabled());", finish)
        mode = GLIDER[GLIDER.index("void setMoveModeActive"):GLIDER.index("void setStyle")]
        self.assertIn("style = active || glassEnabled ? GLASS : DARK;", mode)
        self.assertIn("paneHidden = false;", mode)
        self.assertNotIn("shadowMix", GLIDER)
        self.assertNotIn("drawShadow", GLIDER)
        self.assertNotIn("Bitmap shadow", GLIDER)

    def test_grid_focus_glide_is_spring_retargeted_without_snapping_each_frame(self):
        sync = MAIN[MAIN.index("private void syncFocusedAppGlider()"):
                    MAIN.index("@Override\n    public void onTileFocused")]
        self.assertIn("glider.moveTo(left + pad, top + pad,", sync)
        self.assertNotIn("glider.moveToVisualImmediately(", sync)
        self.assertIn("glider.moveToScreenImmediately(", sync)

    def test_horizontal_app_mode_uses_universal_all_app_carousel_and_classic_uses_grid(self):
        start = MAIN.index("private void applyDockLayout()")
        end = MAIN.index("private boolean sameLayoutParams", start)
        layout = MAIN[start:end]
        self.assertIn("boolean classicOrderedMode = preferences.orientation == DockPreferences.Orientation.VERTICAL;", layout)
        self.assertIn("horizontalCarouselMode = preferences.orientation == DockPreferences.Orientation.HORIZONTAL;", layout)
        self.assertIn("adapter.refreshPresentation();", layout)
        self.assertIn("adapter.invalidateCache();", layout)
        self.assertIn("adapter.reload(cards);", layout)
        self.assertIn("dockAdapter.setCarouselMode(horizontalCarouselMode);", layout)
        self.assertIn("if (!horizontalCarouselMode)", layout)
        self.assertIn("activateClassicHomeHost();", layout)
        self.assertIn("dockAdapter.dockCapacity()", MAIN)
        self.assertIn("setKeepAllCarouselItems(true, carouselPrelayoutExtent)", layout)

    def test_classic_dock_down_handoff_ignores_key_repeat_until_focus_commits(self):
        dock = MAIN[MAIN.index("public boolean onDockTileKey"):
                    MAIN.index("public boolean onDockTileHeld")]
        self.assertIn("if (classicDockGridHandoffPending) return true;", dock)
        self.assertIn("classicDockGridHandoffPending = true;", dock)
        focused = MAIN[MAIN.index("private void handleTileFocused"):
                       MAIN.index("public boolean onDockTileKey")]
        self.assertIn("if (!inDock) classicDockGridHandoffPending = false;", focused)

    def test_classic_grid_waits_for_header_layout_and_scroll_before_requesting_focus(self):
        start = MAIN.index("private void focusClassicGridTileWhenLaidOut")
        end = MAIN.index("// ---- top bar", start)
        method = MAIN[start:end]
        self.assertLess(method.index("setClassicGridChromeHidden(true)"),
                        method.index("runAfterClassicHomeLayout("))
        self.assertIn("classicHomeScroll.glideTo(targetScrollY, reducedMotion)", method)
        self.assertIn("settleClassicGridFocusAfterScroll(", method)
        self.assertLess(method.index("isScrollSettled("),
                        method.index("commitClassicGridFocus(position, card)"))
        self.assertIn("card.requestFocus()", MAIN[MAIN.index("private void commitClassicGridFocus"):MAIN.index("// ---- top bar")])
        self.assertIn("private void runAfterClassicHomeLayout", MAIN)

    def test_horizontal_layout_pass_does_not_rebind_unchanged_geometry(self):
        park = MAIN[MAIN.index("private boolean parkDock()"):MAIN.index("/** Applies the 30dp")]
        self.assertLess(park.index("if (horizontalCarouselMode && carouselGeometryIsCurrent()) return true;"),
                        park.index("        applyDockLayout();"))

    def test_move_mode_measures_cards_before_cancelling_the_running_slide(self):
        capture = MAIN[MAIN.index("private Map<String, Rect> captureClassicMoveCardRects()"):
                       MAIN.index("private void captureClassicMoveRects(")]
        self.assertLess(capture.index("captureClassicMoveRects("),
                        capture.index("cancelClassicMoveReflowAnimations();"))

    def test_classic_scroll_never_uses_framework_smooth_scroll(self):
        # ScrollView.smoothScrollTo() jumps when called twice within 250 ms.
        self.assertNotIn("classicHomeScroll.smoothScrollTo", MAIN)

    def test_classic_glider_blend_starts_from_its_drawn_position(self):
        begin = MAIN[MAIN.index("private void beginClassicGliderBlend"):
                     MAIN.index("private void syncClassicGliderBlend")]
        self.assertIn("glider.copyVisualBounds(classicGliderBlendOffset)", begin)

    def test_classic_row_target_is_always_reachable(self):
        target = MAIN[MAIN.index("private int classicHomeScrollTarget"):
                      MAIN.index("private void settleClassicGridFocusAfterScroll")]
        self.assertLess(target.index("int max ="), target.index("if (position < COLUMNS)"))

    def test_classic_move_reflow_hard_syncs_glider_to_translated_focused_card(self):
        sync = MAIN[MAIN.index("private void syncFocusedAppGliderImmediately"):
                    MAIN.index("private String lastNavSoundKey;")]
        self.assertIn("glider.moveToVisualImmediately(", sync)
        self.assertIn("syncFocusedAppGliderImmediately();", MAIN)
        self.assertIn("card.setTranslationX(dx * (1f - fraction));", MAIN)
        self.assertIn("card.setTranslationY(dy * (1f - fraction));", MAIN)
        self.assertIn("|| classicMoveReflowPending) return;", MAIN)
        self.assertIn("for (CardSlide slide : classicMoveSlides) slide.show(fraction);", MAIN)

    def test_mode_change_invalidates_the_shared_partition_and_notifies_grid(self):
        start = APP_ADAPTER.index("void refreshPresentation()")
        end = APP_ADAPTER.index("boolean isClassicVerticalMode()", start)
        method = APP_ADAPTER[start:end]
        self.assertIn("presentationSnapshot = null;", method)
        self.assertIn("notifyDataSetChanged();", method)

if __name__ == "__main__":
    unittest.main()
