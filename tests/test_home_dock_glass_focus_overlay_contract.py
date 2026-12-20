from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
MAIN = (ROOT / "launcher/app/src/main/java/com/gathin/tvhome/MainActivity.java").read_text(encoding="utf-8")
GRID_DECORATION = (ROOT / "launcher/app/src/main/java/com/gathin/tvhome/GridFocusDecoration.java").read_text(encoding="utf-8")
GLIDER = (ROOT / "launcher/app/src/main/java/com/gathin/tvhome/Glider.java").read_text(encoding="utf-8")


class HomeDockGlassFocusOverlayContractTest(unittest.TestCase):
    def test_grid_does_not_register_a_competing_static_glider_outline(self):
        self.assertNotIn("grid.addItemDecoration(new GridFocusDecoration(glider));", MAIN)
        self.assertNotIn("glider.addCompanion(grid);", MAIN)

    def test_legacy_grid_decoration_source_remains_non_authoritative(self):
        # The legacy class may remain in the source tree, but it is not attached to the Grid.
        self.assertIn("void onDrawOver(", GRID_DECORATION)
        self.assertIn("View focused = parent.findFocus();", GRID_DECORATION)
        self.assertIn("focused.findViewById(R.id.card)", GRID_DECORATION)
        self.assertIn("focusRim.setStyle(Paint.Style.STROKE);", GRID_DECORATION)
        self.assertIn("canvas.drawRoundRect(outline", GRID_DECORATION)
        self.assertNotIn("drawShape(", GRID_DECORATION)
        self.assertNotIn("drawFocusOutline(", GRID_DECORATION)
        self.assertNotIn("void onDraw(", GRID_DECORATION)


if __name__ == "__main__":
    unittest.main()
