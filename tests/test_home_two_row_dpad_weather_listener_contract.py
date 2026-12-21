from pathlib import Path
import unittest


ROOT = Path(__file__).resolve().parents[1]
MAIN = (ROOT / "launcher/app/src/main/java/com/gathin/tvhome/MainActivity.java").read_text(encoding="utf-8")
GEOMETRY = (ROOT / "launcher/app/src/main/java/com/gathin/tvhome/DockGeometry.java").read_text(encoding="utf-8")


class HomeTwoRowDpadWeatherListenerContractTest(unittest.TestCase):
    def test_header_down_enters_primary_dock_not_overflow_grid(self):
        start = MAIN.index("View.OnKeyListener pillKeys")
        end = MAIN.index("if (locationPill != null) locationPill.setOnKeyListener", start)
        keys = MAIN[start:end]
        self.assertIn("focusDockFromHeader()", keys)
        helper = MAIN[MAIN.index("private void focusDockFromHeader()"):MAIN.index("private void focusLastDockTile()")]
        self.assertIn("else focusDockTile(0);", helper)
        self.assertIn("The Dock is the primary visible app row", keys)

    def test_weather_aqi_has_one_authoritative_key_listener(self):
        self.assertEqual(1, MAIN.count("weatherAirQualityView.setOnKeyListener("))
        start = MAIN.index("weatherAirQualityView.setOnKeyListener(")
        end = MAIN.index("});", start)
        weather_keys = MAIN[start:end]
        self.assertIn("locationPill.requestFocus()", weather_keys)
        self.assertIn("btnHome.requestFocus()", weather_keys)
        # DOWN: the Ramadan capsule when it shows, then Now Playing or the Dock.
        self.assertIn("ramadan.view().requestFocus()", weather_keys)
        self.assertIn("focusBelowLeftCapsules()", weather_keys)
        below = MAIN[MAIN.index("private void focusBelowLeftCapsules()"):]
        below = below[:below.index("\n    }\n")]
        self.assertIn("focusDockFromHeader()", below)

    def test_idle_dock_keeps_its_bottom_anchor(self):
        start = MAIN.index("private void applyDockLayout()")
        end = MAIN.index("private boolean sameLayoutParams", start)
        layout = MAIN[start:end]
        self.assertIn("gridParams.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;", layout)
        self.assertIn("dockParams.gravity = Gravity.BOTTOM | Gravity.START;", layout)
        self.assertIn("dockParams.bottomMargin = dockBottomMargin;", layout)
        self.assertNotIn("dockParams.bottomMargin = horizontalGridExpanded", layout)

    def test_geometry_uses_one_measured_overflow_viewport(self):
        self.assertIn("horizontalGridViewportHeightPx", GEOMETRY)
        self.assertIn("horizontalDockBottomMarginPx", GEOMETRY)


if __name__ == "__main__":
    unittest.main()
