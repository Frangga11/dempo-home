"""Regression contracts for the Home Dock, Islamic shelf anchor, and DPAD row motion."""
from pathlib import Path
import unittest
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
MAIN = (ROOT / "launcher/app/src/main/java/com/gathin/tvhome/MainActivity.java").read_text(encoding="utf-8")
GEOMETRY = (ROOT / "launcher/app/src/main/java/com/gathin/tvhome/DockGeometry.java").read_text(encoding="utf-8")
DOCK = (ROOT / "launcher/app/src/main/java/com/gathin/tvhome/DockAdapter.java").read_text(encoding="utf-8")
DECORATION = (ROOT / "launcher/app/src/main/java/com/gathin/tvhome/DockDecoration.java").read_text(encoding="utf-8")
APP = (ROOT / "launcher/app/src/main/java/com/gathin/tvhome/AppAdapter.java").read_text(encoding="utf-8")
LAYOUT = ROOT / "launcher/app/src/main/res/layout/item_app.xml"
HOME_LAYOUT = ROOT / "launcher/app/src/main/res/layout/activity_main.xml"
ANDROID = "{http://schemas.android.com/apk/res/android}"


class HomeDockIslamicShelfNavigationContractTest(unittest.TestCase):
    def test_dock_has_independent_proportional_tile_geometry(self):
        self.assertIn("DOCK_TILE_SCALE = 0.95f", GEOMETRY)
        self.assertIn("horizontalDockTileWidthPx", GEOMETRY)
        self.assertIn("verticalDockTileWidthPx", GEOMETRY)
        self.assertIn("horizontalDockSlotWidthPx", GEOMETRY)
        self.assertIn("horizontalDockTileWidthPx(horizontalWidth, capacity, density)", DOCK)
        self.assertIn("horizontalDockSlotWidthPx(horizontalWidth, capacity, density)", DOCK)
        self.assertIn("verticalDockTileWidthPx(inner, density)", DOCK)
        self.assertIn("static int tileWidthPx(int innerWidthPx, int columns, float density)", APP)
        self.assertIn("DESIGN_W_DP = 180f, DESIGN_H_DP = 101f", APP)

    def test_dock_icon_is_44dp_but_grid_icon_stays_48dp(self):
        self.assertIn("Math.round(44 * density)", DOCK)
        self.assertIn("icon.setScaleX(vertical ? 1f : 1.045f)", DOCK)
        root = ET.parse(LAYOUT).getroot()
        icon = next(node for node in root.iter()
                    if node.get(ANDROID + "id") == "@+id/icon")
        self.assertEqual(icon.get(ANDROID + "layout_width"), "48dp")
        self.assertEqual(icon.get(ANDROID + "layout_height"), "48dp")

    def test_dock_host_height_uses_refined_extra_height_and_keeps_layout_helpers(self):
        self.assertIn("DOCK_EXTRA_HEIGHT_DP = 12f", GEOMETRY)
        self.assertIn("return itemHeightPx(tileHeightPx, density) + Math.round(DOCK_EXTRA_HEIGHT_DP * density);", GEOMETRY)
        self.assertIn("horizontalShelfAnchorHeightPx", GEOMETRY)
        self.assertIn("horizontalDockBottomMarginPx", GEOMETRY)
        self.assertIn("horizontalGridBottomMarginPx", GEOMETRY)
        self.assertIn("HORIZONTAL_DOCK_ITEM_BOTTOM_OFFSET_DP = 8f", GEOMETRY)
        self.assertIn("DOCK_ITEM_BOTTOM_OFFSET_DP = 12f", GEOMETRY)
        self.assertIn("horizontalDockItemBottomOffsetPx", DECORATION)

    def test_dock_capacity_uses_separate_dock_and_grid_widths(self):
        start = MAIN.index("int dockTileWidth = DockGeometry.horizontalDockTileWidthPx(inner, preferences.capacity")
        end = MAIN.index("dockParams.height = dockHeight;", start)
        sizing = MAIN[start:end]
        self.assertIn("horizontalDockTileWidthPx", sizing)
        self.assertIn("horizontalDockSlotWidthPx", sizing)
        self.assertIn("horizontalDockBottomMarginPx(dockTileHeight, density)", sizing)

    def test_home_information_edges_use_measured_tray_edge_and_exact_30dp_gap(self):
        start = MAIN.index("private void updateHomeShelfAnchor()")
        end = MAIN.index("private void showHero(int position)", start)
        anchor = MAIN[start:end]
        self.assertIn("horizontalDockTrayTopInRoot()", anchor)
        self.assertIn("DockGeometry.islamicShelfDockGapPx(density)", anchor)
        self.assertIn("heroBottom = trayTop - shelfGapPx", anchor)
        self.assertIn("islamicShelfBottomAnchor = heroBottom + islamicShelfVisualBottomOffsetPx()", anchor)
        self.assertIn("private int islamicShelfVisualBottomOffsetPx()", anchor)
        self.assertIn("private int horizontalDockTrayTopInRoot()", MAIN)
        self.assertIn("root.offsetDescendantRectToMyCoords(item, cardRect)", MAIN)
        self.assertIn("DockGeometry.trayPaddingPx(density)", MAIN)
        self.assertIn("static int islamicShelfDockGapPx(float density)", GEOMETRY)
        self.assertIn("30f * density", GEOMETRY)
        self.assertNotIn("showHero(position, r.top)", MAIN)

    def test_islamic_shelf_has_one_bottom_anchor_for_all_layout_changes_and_focus(self):
        # One listener owns content-height changes; it delegates to the same measured
        # Dock-relative anchor used by showHero. A legacy heroBottom writer caused a
        # 10dp vertical jump whenever layout and focus callbacks interleaved.
        self.assertEqual(MAIN.count("islamicShelf.addOnLayoutChangeListener"), 1)
        self.assertIn("applyIslamicShelfPosition();", MAIN)
        self.assertIn("private void applyIslamicShelfPosition()", MAIN)
        shelf_listener_start = MAIN.index("islamicShelf.addOnLayoutChangeListener")
        shelf_listener_end = MAIN.index("GradientDrawable islamicScrim", shelf_listener_start)
        shelf_listener = MAIN[shelf_listener_start:shelf_listener_end]
        self.assertIn("applyIslamicShelfPosition();", shelf_listener)
        self.assertNotIn("heroBottom", shelf_listener)
        self.assertIn("applyIslamicShelfPosition();", MAIN[MAIN.index("private void showHero(int position)"):])
        self.assertIn("heroShelf.addOnLayoutChangeListener", MAIN)
        start = MAIN.index("private void hideShelf()")
        end = MAIN.index("private boolean isIconGlowEnabled()", start)
        hide = MAIN[start:end]
        self.assertIn("animate().alpha(0f)", hide)
        self.assertNotIn("setY(", hide)
        self.assertNotIn("translationY(", hide)

    def test_islamic_shelf_anchor_is_resolved_on_initial_layout_without_dock_focus(self):
        dock_start = MAIN.index("dockRecycler.addOnLayoutChangeListener")
        dock_end = MAIN.index("applyDockLayout();", dock_start)
        dock_listener = MAIN[dock_start:dock_end]
        self.assertIn("updateHomeShelfAnchor();", dock_listener)
        self.assertNotIn("if (heroShown)", dock_listener)

        grid_start = MAIN.index("gridWrap.addOnLayoutChangeListener")
        grid_end = MAIN.index("grid.addOnLayoutChangeListener", grid_start)
        grid_listener = MAIN[grid_start:grid_end]
        self.assertIn("updateHomeShelfAnchor();", grid_listener)
        self.assertNotIn("if (heroShown)", grid_listener)
        self.assertIn("root.post(this::updateHomeShelfAnchor);", MAIN)
        anchor_start = MAIN.index("private void updateHomeShelfAnchor()")
        anchor_end = MAIN.index("private int horizontalDockTrayTopInRoot()", anchor_start)
        anchor = MAIN[anchor_start:anchor_end]
        self.assertIn("homeShelfAnchorRetryCount < 8", anchor)
        self.assertIn("if (!homeShelfAnchorReady) updateHomeShelfAnchor();", anchor)
        self.assertNotIn("heroShown && !homeShelfAnchorReady", anchor)

    def test_islamic_headings_and_prayer_names_have_requested_typography(self):
        root = ET.parse(HOME_LAYOUT).getroot()
        by_id = {node.get(ANDROID + "id"): node for node in root.iter()
                 if node.get(ANDROID + "id")}
        for view_id in ("@+id/prayerHeader", "@+id/ayahLabel"):
            self.assertEqual(by_id[view_id].get(ANDROID + "fontVariationSettings"), "'wght' 700")
        for view_id in ("@+id/lblSubuh", "@+id/lblSyuruk", "@+id/lblZohor",
                        "@+id/lblAsar", "@+id/lblMaghrib", "@+id/lblIsyak"):
            label = by_id[view_id]
            self.assertEqual(label.get(ANDROID + "textAllCaps"), "true")
            self.assertEqual(label.get(ANDROID + "fontVariationSettings"), "'wght' 650")
            self.assertEqual(label.get(ANDROID + "textSize"), "13sp")
            self.assertEqual(label.get(ANDROID + "fontFamily"), "@font/inter")


class HomeAppModeContractTest(unittest.TestCase):
    def test_vertical_classic_and_horizontal_carousel_modes_are_distinct(self):
        self.assertIn("boolean classicOrderedMode = preferences.orientation == DockPreferences.Orientation.VERTICAL;", MAIN)
        self.assertIn("horizontalCarouselMode = preferences.orientation == DockPreferences.Orientation.HORIZONTAL;", MAIN)
        self.assertIn("dockAdapter.setCarouselMode(horizontalCarouselMode);", MAIN)
        self.assertIn("adapter.refreshPresentation();", MAIN)
        self.assertIn("adapter.reload(cards);", MAIN)
        layout = MAIN[MAIN.index("private void applyDockLayout"):MAIN.index("private boolean sameLayoutParams")]
        self.assertIn("activateClassicHomeHost();", layout)
        self.assertIn("if (!horizontalCarouselMode)", layout)
        keys = MAIN[MAIN.index("public boolean onDockTileKey"):MAIN.index("public boolean onDockTileHeld")]
        self.assertIn("ClassicGridNavigationPolicy.fromDock(", keys)
        self.assertIn("if (horizontalCarouselMode)", keys)
        self.assertIn("focusDockTile(position + 1)", keys)

    def test_horizontal_mode_uses_complete_inventory_in_carousel(self):
        dock = (ROOT / "launcher/app/src/main/java/com/gathin/tvhome/DockAdapter.java").read_text(encoding="utf-8")
        adapter = (ROOT / "launcher/app/src/main/java/com/gathin/tvhome/AppAdapter.java").read_text(encoding="utf-8")
        self.assertIn("entries = carouselMode ? source.allEntriesSnapshot()", dock)
        self.assertIn("dockAdapter.setCarouselMode(horizontalCarouselMode);", MAIN)
        self.assertIn("DockLayoutModel.split(items, pinnedComponentKeys, capacity", adapter)
        self.assertIn("found.addAll(pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN)", adapter)
        self.assertIn(".addCategory(Intent.CATEGORY_LAUNCHER), 0));", adapter)
        self.assertIn("if (!seenPackages.add(pkg)) continue;", adapter)
        self.assertIn("setKeepAllCarouselItems(true, carouselPrelayoutExtent)", MAIN)
        self.assertIn("setManualHorizontalFocus(true)", MAIN)

    def test_carousel_matches_universal_focus_scroll_contract(self):
        carousel = (ROOT / "launcher/app/src/main/java/com/gathin/tvhome/CarouselRecyclerView.java").read_text(encoding="utf-8")
        self.assertIn("CarouselRecyclerView dockRecycler;", MAIN)
        self.assertIn("dockRecycler = new CarouselRecyclerView(this);", MAIN)
        self.assertIn("new CarouselLinearLayoutManager(this, orientation, false)", MAIN)
        self.assertIn("setKeepAllCarouselItems(true, carouselPrelayoutExtent)", MAIN)
        self.assertIn("setManualHorizontalFocus(true)", MAIN)
        self.assertIn("if (manualHorizontalFocus) return false;", carousel)
        self.assertIn("calculateExtraLayoutSpace(RecyclerView.State state, int[] extraLayoutSpace)", carousel)
        self.assertIn("extraLayoutSpace[0] = extent;", carousel)
        self.assertIn("extraLayoutSpace[1] = extent;", carousel)

    def test_horizontal_carousel_is_one_dimensional_and_keeps_dock_bottom(self):
        keys = MAIN[MAIN.index("public boolean onDockTileKey"):MAIN.index("public boolean onDockTileHeld")]
        self.assertIn("if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT)", keys)
        self.assertIn("if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT)", keys)
        self.assertIn("if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) return true;", keys)
        layout = MAIN[MAIN.index("private void applyDockLayout"):MAIN.index("private boolean sameLayoutParams")]
        self.assertIn("dockParams.gravity = Gravity.BOTTOM;", layout)


    def test_horizontal_carousel_matches_universal_clipping_motion_and_capacity(self):
        dock = (ROOT / "launcher/app/src/main/java/com/gathin/tvhome/DockAdapter.java").read_text(encoding="utf-8")
        geometry = (ROOT / "launcher/app/src/main/java/com/gathin/tvhome/DockGeometry.java").read_text(encoding="utf-8")
        carousel = (ROOT / "launcher/app/src/main/java/com/gathin/tvhome/CarouselRecyclerView.java").read_text(encoding="utf-8")
        decoration = (ROOT / "launcher/app/src/main/java/com/gathin/tvhome/DockDecoration.java").read_text(encoding="utf-8")
        self.assertIn("dockRecycler.setClipChildren(horizontalCarouselMode)", MAIN)
        self.assertIn("setHorizontalViewportClip(true, dockCenterOffset)", MAIN)
        self.assertIn("int dockCenterOffset = DockGeometry.horizontalCenterOffsetPx(", MAIN)
        self.assertIn("dockRecycler.setPadding(dockCenterOffset, dockRecycler.getPaddingTop(),\n                    dockCenterOffset, dockRecycler.getPaddingBottom());", MAIN)
        self.assertIn("canvas.clipRect(left, 0, right, getHeight())", carousel)
        self.assertIn("int left = inset;", carousel)
        self.assertIn("int right = Math.max(left, getWidth() - inset);", carousel)
        self.assertIn("settleHorizontalCarouselOffset(targetOffset, slotWidth)", MAIN)
        self.assertIn("DecelerateInterpolator(1.5f)", MAIN)
        self.assertIn("horizontalDockTileWidthPx(horizontalWidth, capacity, density)", dock)
        self.assertIn("horizontalDockSlotWidthPx(horizontalWidth, capacity, density)", dock)
        self.assertNotIn("horizontalCarouselCardWidthPx", dock + geometry)
        self.assertNotIn("horizontalCarouselSlotWidthPx", dock + geometry)
        self.assertNotIn("CAROUSEL_GAP_DP", geometry)
        self.assertIn("horizontalCarouselTailInsetPx", MAIN)
        self.assertIn("outRect.right += horizontalTailInsetPx;", decoration)
        align_start = MAIN.index("private void alignHorizontalCarousel(int position, boolean animate)")
        align_end = MAIN.index("private void focusDockTileWhenLaidOut", align_start)
        align = MAIN[align_start:align_end]
        # The row is laid out at its destination once; only finished pictures move per frame.
        self.assertIn("ValueAnimator.ofFloat(shift, 0f)", align)
        update = align[align.index("addUpdateListener"):align.index("addListener(new")]
        self.assertIn("setCarouselShift(", update)
        self.assertNotIn("scrollBy(", align)
        self.assertNotIn("LinearSmoothScroller", MAIN)

    def test_latest_quick_settings_master_is_preserved_on_this_feature_branch(self):
        self.assertIn("QuickSettingsDialog.show(this, root, anchor, dockRecycler", MAIN)
        quick_settings = (ROOT / "launcher/app/src/main/java/com/gathin/tvhome/QuickSettingsDialog.java").read_text(encoding="utf-8")
        self.assertIn("QuickSettingsFocusGraph", quick_settings)


if __name__ == "__main__":
    unittest.main()
