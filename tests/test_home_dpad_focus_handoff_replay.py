"""DPAD navigation acts on real key events only; what each press does is replayed in HomeModesIntegrationTest."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
MAIN = (ROOT / "launcher/app/src/main/java/com/gathin/tvhome/MainActivity.java").read_text()


class HomeDpadFocusHandoffTest(unittest.TestCase):

    def test_navigation_never_replays_synthetic_keys(self):
        self.assertNotIn("super.dispatchKeyEvent(new KeyEvent", MAIN)
        self.assertNotIn("new KeyEvent(KeyEvent.ACTION_DOWN", MAIN)

    def test_retired_raised_dock_states_do_not_return(self):
        # One flag per mode decides the layout. These belonged to an older third layout that no
        # mode could reach; every fix had to be reasoned through them as well.
        for name in ("dockVertical", "horizontalGridExpanded", "horizontalGridViewportRows",
                     "horizontalThreeRowFrameActive", "horizontalDockCollapseInProgress",
                     "horizontalDockExpansionInProgress", "horizontalGridTransitionRunning",
                     "moveHandoffPending"):
            self.assertNotIn(name, MAIN)


if __name__ == "__main__":
    unittest.main()
