""""Cross-regression contracts for shared app focus and horizontal Dock collapse ownership."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
MAIN = (ROOT / "launcher/app/src/main/java/com/gathin/tvhome/MainActivity.java").read_text(encoding="utf-8")
ADAPTER = (ROOT / "launcher/app/src/main/java/com/gathin/tvhome/AppAdapter.java").read_text(encoding="utf-8")
GLIDER = (ROOT / "launcher/app/src/main/java/com/gathin/tvhome/Glider.java").read_text(encoding="utf-8")


class HomeFocusIntegrationRegressionTest(unittest.TestCase):
    def test_grid_and_dock_share_one_glider_focus_cursor(self):
        self.assertIn("card.setOnFocusChangeListener", ADAPTER)
        # Glider is the moving focus glass; the historical breathing Rim is a
        # separate card-edge treatment and must coexist without replacing it.
        self.assertIn("DockBreathingBorderView", ADAPTER)
        self.assertIn("setBreathingRimFocused(focused)", ADAPTER)
        self.assertIn("private final GlassRim rim;", GLIDER)
        self.assertIn("rim = new GlassRim(", GLIDER)
        # The whole painted area, bleed included, or a piece of the cursor is left behind.
        self.assertIn("dockRecycler, tray.gliderArea", MAIN)

    def test_grid_has_no_competing_static_focus_overlay(self):
        self.assertNotIn("grid.addItemDecoration(new GridFocusDecoration(glider));", MAIN)
        self.assertNotIn("glider.addCompanion(grid);", MAIN)

    def test_header_handoff_springs_from_dock_to_navigation_and_switches_to_capsule_after_arrival(self):
        start = MAIN.index("private void moveTopHighlight(View pill)")
        end = MAIN.index("private void setHeroText", start)
        method = MAIN[start:end]
        self.assertIn("glider.setCompanionOnly(false);", method)
        self.assertIn("if (pill == null || glider == null) return;", method)
        self.assertNotIn("if (resuming) return;", method)
        self.assertIn("glider.moveToScreen(l, t,", method)
        self.assertIn("glider.onArrive(() ->", method)
        self.assertIn("if (gliderOnPill) glider.setCompanionOnly(true);", method)
        self.assertIn("glider.setCompanionOnly(false);", MAIN[
            MAIN.index("private void handleTileFocused"):
            MAIN.index("private void moveTopHighlight", MAIN.index("private void handleTileFocused"))
        ])

    def test_header_focus_uses_root_glider_during_travel_then_capsule_companion_at_rest(self):
        top = MAIN[MAIN.index("private void moveTopHighlight(View pill)"):
                   MAIN.index("private void setHeroText", MAIN.index("private void moveTopHighlight(View pill)"))]
        app = MAIN[MAIN.index("private void handleTileFocused"):
                   MAIN.index("@Override", MAIN.index("private void handleTileFocused"))]
        self.assertIn("glider.setCompanionOnly(false);", top)
        self.assertIn("glider.setCompanionOnly(true);", top)
        self.assertIn("glider.setCompanionOnly(false);", app)
        draw = GLIDER[GLIDER.index("protected void onDraw(Canvas canvas)"):
                      GLIDER.index("\n    }", GLIDER.index("protected void onDraw(Canvas canvas)"))]
        self.assertIn("if (companionOnly) return;", draw)
        self.assertIn("glider.drawShape(canvas", (ROOT / "launcher/app/src/main/java/com/gathin/tvhome/GliderFocusDrawable.java").read_text(encoding="utf-8"))


if __name__ == "__main__":
    unittest.main()
