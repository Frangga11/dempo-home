"""Who this app is to Android and to the person using it. The application id can never change after release."""
import pathlib
import re
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
APP = ROOT / "launcher/app"
RES = APP / "src/main/res"
JAVA = APP / "src/main/java/com/gathin/tvhome"
GRADLE = (APP / "build.gradle").read_text(encoding="utf-8")
# Everything that talks to the installed app from outside: each must use its id and full class names.
OUTSIDE = [ROOT / "launcher/build-and-install.sh", ROOT / "launcher/build-and-install.ps1",
           ROOT / "AGENTS.md", ROOT / "docs/TROUBLESHOOTING.md", ROOT / "docs/cache-clean.md",
           *(ROOT / "tools").glob("*.*"), *(ROOT / "examples").glob("*/debloat.txt"),
           *JAVA.glob("*.java"), *RES.glob("values*/strings.xml")]


def text(path):
    try:
        return path.read_text(encoding="utf-8")
    except UnicodeDecodeError:
        return ""


class AppIdentityTest(unittest.TestCase):
    def test_application_id_is_permanent(self):
        self.assertEqual(re.findall(r"^\s*applicationId\s+(.+)$", GRADLE, re.M), ["'id.dempo.home'"])

    def test_java_namespace_stays_where_the_code_is(self):
        self.assertEqual(re.findall(r"^\s*namespace\s+(.+)$", GRADLE, re.M), ["'com.gathin.tvhome'"])

    def test_the_app_has_one_name_in_every_language(self):
        for path in RES.glob("values*/strings.xml"):
            for name in re.findall(r'<string name="app_name">([^<]*)<', text(path)):
                self.assertEqual(name, "Dempo Home", path)

    def test_no_screen_still_shows_the_old_name(self):
        for path in [*RES.rglob("*.xml"), *JAVA.glob("*.java")]:
            # The phone installer is still the original one; it gets its name with its own release.
            body = text(path).replace("Glass TV Installer", "")
            self.assertNotRegex(body, r"(?i)glass tv", path)

    def test_nothing_outside_the_app_uses_the_old_id(self):
        for path in OUTSIDE:
            body = text(path)
            self.assertNotRegex(body, r"com\.gathin\.tvhome/", path)
            self.assertNotRegex(body, r"id\.dempo\.home/\.", path)
            self.assertNotIn("-p com.gathin.tvhome", body, path)
            self.assertNotIn("Android/data/com.gathin", body, path)

    def test_original_authors_stay_credited(self):
        self.assertIn("Gathin", text(ROOT / "LICENSE"))
        self.assertIn("Mihir Gupta", text(ROOT / "THIRD_PARTY_NOTICES.md"))
        readme = text(ROOT / "README.md")
        for name in ("Gathin", "aqmangge", "Mihir Gupta"):
            self.assertIn(name, readme)

    def test_nobody_is_asked_for_money(self):
        for path in [*RES.rglob("*.xml"), *JAVA.glob("*.java")]:
            self.assertNotRegex(text(path), r"(?i)coffee|gxbank|qr_donat", path)
        self.assertEqual([p.name for p in RES.rglob("*coffee*")], [])


if __name__ == "__main__":
    unittest.main()
