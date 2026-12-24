package com.gathin.tvhome;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.pm.PackageInfo;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** A downloaded file is opened for installing only when it is the update that was offered. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30)
public class AppUpdateManagerTest {
    private static final String OWN = "id.dempo.home";

    private static PackageInfo apk(String name, int code) {
        PackageInfo info = new PackageInfo();
        info.packageName = name;
        info.versionCode = code;
        return info;
    }

    @Test
    public void theAnnouncedVersionIsAccepted() {
        assertTrue("no SHA-256 announced", AppUpdateManager.isTheUpdate(apk(OWN, 3), OWN, 3, "ab12", ""));
        assertTrue(AppUpdateManager.isTheUpdate(apk(OWN, 3), OWN, 3, "ab12", "AB12"));
    }

    @Test
    public void anythingElseIsRefused() {
        assertFalse("damaged", AppUpdateManager.isTheUpdate(null, OWN, 3, "ab12", ""));
        assertFalse("another app", AppUpdateManager.isTheUpdate(apk("other.app", 3), OWN, 3, "ab12", ""));
        assertFalse("the old version again", AppUpdateManager.isTheUpdate(apk(OWN, 2), OWN, 3, "ab12", ""));
        assertFalse("not the released file", AppUpdateManager.isTheUpdate(apk(OWN, 3), OWN, 3, "ab12", "cd34"));
    }
}
