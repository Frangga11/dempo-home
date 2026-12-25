"""Test APKs must install over each other: one signing key for every CI run, checked before upload."""
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
CI = (ROOT / ".github/workflows/ci.yml").read_text(encoding="utf-8")


class TestApkSigningContractTest(unittest.TestCase):
    def test_key_is_restored_before_the_build(self):
        keep = CI.index("path: ~/.android/debug.keystore")
        make = CI.index("keytool -genkeypair")
        build = CI.index("testReleaseUnitTest assembleRelease")
        self.assertLess(keep, make)
        self.assertLess(make, build)

    def test_apk_is_verified_before_it_is_published(self):
        self.assertLess(CI.index('apksigner" verify'), CI.index("Publish the test APK"))

    def test_gradle_uses_the_kept_key(self):
        self.assertIn("ANDROID_USER_HOME: /home/runner/.android", CI)
        self.assertIn("The APK is not signed with the kept test key", CI)

    def test_no_key_file_in_the_repository(self):
        found = [p for ext in ("*.jks", "*.keystore", "*.p12") for p in ROOT.rglob(ext)]
        self.assertEqual([], found)


RELEASE = (ROOT / ".github/workflows/release-signed.yml").read_text(encoding="utf-8")
GRADLE = (ROOT / "launcher/app/build.gradle").read_text(encoding="utf-8")


class ReleaseSigningContractTest(unittest.TestCase):
    def test_release_runs_only_on_a_version_tag_or_by_hand(self):
        self.assertIn('tags: ["v*"]', RELEASE)
        self.assertIn("workflow_dispatch:", RELEASE)
        self.assertNotIn("pull_request", RELEASE)

    def test_the_key_comes_from_secrets_and_is_removed(self):
        for name in ("DEMPO_RELEASE_KEYSTORE_BASE64", "DEMPO_RELEASE_STORE_PASSWORD",
                     "DEMPO_RELEASE_KEY_ALIAS", "DEMPO_RELEASE_KEY_PASSWORD"):
            self.assertIn("secrets." + name, RELEASE)
        self.assertIn('$RUNNER_TEMP/dempo-release.p12', RELEASE)
        self.assertIn('rm -f "$RUNNER_TEMP/dempo-release.p12"', RELEASE)
        self.assertNotIn("upload-artifact", RELEASE)

    def test_the_release_stays_a_draft_only_the_owner_sees(self):
        self.assertIn('--notes "$notes" --draft', RELEASE)
        self.assertNotIn("--prerelease", RELEASE)

    def test_a_test_signed_apk_is_never_published_as_a_release(self):
        self.assertLess(RELEASE.index('grep -q "CN=Android Debug"'), RELEASE.index("gh release create"))

    def test_a_build_by_hand_is_a_marked_test_apk_on_one_replaced_draft(self):
        self.assertIn("DEMPO_TEST_BUILD: ${{ github.ref_type != 'tag' && github.run_number || '' }}", RELEASE)
        self.assertIn('name="Dempo-Home-${version}-uji-${GITHUB_RUN_NUMBER}.apk"', RELEASE)
        self.assertLess(RELEASE.index("gh release delete uji --yes"), RELEASE.index("gh release create uji"))
        creates = RELEASE.count("gh release create")
        self.assertEqual(creates, RELEASE.count("--draft\n") + RELEASE.count("--draft \\\n"))
        self.assertIn("System.getenv('DEMPO_TEST_BUILD')", GRADLE)

    def test_test_builds_keep_the_test_key(self):
        self.assertIn("signingConfig releaseStore ? signingConfigs.release : signingConfigs.debug", GRADLE)
        self.assertIn("System.getenv('DEMPO_RELEASE_STORE_FILE')", GRADLE)
        self.assertNotIn("storePassword '", GRADLE)


if __name__ == "__main__":
    unittest.main()
