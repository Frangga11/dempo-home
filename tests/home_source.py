"""Home's whole source: MainActivity plus the classes split out of it.

Contract tests that look for a line of Home's code read this instead of MainActivity.java alone, so moving a
piece of Home into its own class (to keep MainActivity readable) does not hide it from them.
"""
from pathlib import Path

JAVA = Path(__file__).resolve().parents[1] / "launcher/app/src/main/java/com/gathin/tvhome"

# MainActivity first, then each part split out of it, in the order they were split.
HOME_PARTS = (
    "MainActivity.java",
    "HomeAyahReader.java",
    "NowPlayingPopup.java",
    "HomeWallpaperLibrary.java",
    "HomeInputsMenu.java",
    "HomePrayerSettings.java",
    "HomeSystemDialogs.java",
    "HomePhoneUploads.java",
    "HomeStandby.java",
    "HomeWallpaperEngine.java",
)


def home_source():
    return "\n".join((JAVA / name).read_text(encoding="utf-8") for name in HOME_PARTS)
