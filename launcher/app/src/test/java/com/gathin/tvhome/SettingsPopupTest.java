package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ScrollView;
import android.widget.TextView;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowInstrumentation;

import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/** Opens the real settings popup on a 1080p TV and walks every category. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 30, qualifiers = "in-w960dp-h540dp-land-xhdpi")
public class SettingsPopupTest {
    private static final int[] TABS = {
            NavigationState.TAB_PROFILE, NavigationState.TAB_HOME_SCREEN, NavigationState.TAB_APPEARANCE,
            NavigationState.TAB_STANDBY, NavigationState.TAB_DEVICE_SETTINGS,
            NavigationState.TAB_GENERAL};

    private ActivityController<HomeModesIntegrationTest.FocusReportingHome> controller;
    private MainActivity home;

    @Before public void launchHome() {
        // A TV is driven by its remote, never by touch.
        ShadowInstrumentation.getInstrumentation().setInTouchMode(false);
        controller = Robolectric.buildActivity(HomeModesIntegrationTest.FocusReportingHome.class).setup();
        home = controller.get();
        settle();
    }

    @After public void closeHome() {
        if (controller != null) controller.pause().stop().destroy();
    }

    @Test public void everySearchResultLeadsToItsOwnControl() {
        for (ModernSettingsDialog.SearchEntry entry : ModernSettingsDialog.buildSearchEntries(home)) {
            View popup = open(entry.tabId, entry.page);
            View control = popup.findViewWithTag(entry.id);
            assertNotNull(entry.id + " is in the search but not on its page", control);
            assertTrue(entry.id + " must take the cursor", control.isFocusable());
            assertEquals(entry.id, entry.title, String.valueOf(control.getContentDescription()));
        }
    }

    @Test public void theWholePopupFitsAndReadsInFull() throws Exception {
        walkEveryPage("");
    }

    @Test public void theFamilysTwoGroupsStandSideBySideForTheRemote() throws Exception {
        Object[][] people = {{"Aisyah", "Anak ke-1", Family.WOMAN, 2012}, {"Haji Hasan", "Kakek", Family.MAN, 1950},
                {"Ahmad", "Ayah", Family.MAN, 1985}};
        for (Object[] who : people) {
            assertTrue(Family.save(home, Family.parse(new org.json.JSONObject().put("name", who[0]).put("relation", who[1])
                    .put("gender", who[2]).put("year", who[3]).put("month", 5).put("day", 17), java.util.Calendar.getInstance())));
        }
        List<Family.Member> all = Family.all(home);
        String grandpa = "family.member." + all.get(0).id, father = "family.member." + all.get(1).id;
        View popup = open(NavigationState.TAB_PROFILE, 5);
        AlertDialog dialog = (AlertDialog) ShadowAlertDialog.getLatestAlertDialog();
        String core = FamilySettings.GROUP_TAB + 0, wide = FamilySettings.GROUP_TAB + 1;
        assertTrue(popup.findViewWithTag("family.add").requestFocus());
        press(dialog, KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals("down from Add: the group showing", core, focusTag(popup));
        press(dialog, KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals("then its oldest", father, focusTag(popup));
        press(dialog, KeyEvent.KEYCODE_DPAD_UP);
        assertEquals(core, focusTag(popup));
        press(dialog, KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals(wide, focusTag(popup));
        press(dialog, KeyEvent.KEYCODE_DPAD_CENTER);
        settle();
        assertEquals("the cursor stays on the group just opened", wide, focusTag(popup));
        assertNotNull(popup.findViewWithTag(grandpa));
        assertTrue("one group at a time", popup.findViewWithTag(father) == null);
        popup.measure(View.MeasureSpec.makeMeasureSpec(popup.getWidth(), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(popup.getHeight(), View.MeasureSpec.EXACTLY));
        popup.layout(0, 0, popup.getMeasuredWidth(), popup.getMeasuredHeight());
        popup.getViewTreeObserver().dispatchOnPreDraw();
        File pictures = new File("build/test-results/testReleaseUnitTest/setup");
        pictures.mkdirs();
        picture(popup, new File(pictures, "family-11-popup-wide.png"));
        press(dialog, KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals(grandpa, focusTag(popup));
        press(dialog, KeyEvent.KEYCODE_DPAD_UP);
        assertEquals(wide, focusTag(popup));
        press(dialog, KeyEvent.KEYCODE_DPAD_UP);
        assertEquals("family.add", focusTag(popup));
    }

    @Test public void englishFitsToo() throws Exception {
        closeHome();
        AppLanguage.setLanguage(home, AppLanguage.LANG_EN);
        launchHome();
        assertEquals("Home Screen", home.getString(R.string.settings_tab_home));
        walkEveryPage("en-");
    }

    private void walkEveryPage(String prefix) throws Exception {
        List<String> cutOff = new ArrayList<>();
        File pictures = new File("build/test-results/testReleaseUnitTest/popup");
        pictures.mkdirs();
        for (int tab : TABS) {
            int pages = tab == NavigationState.TAB_STANDBY ? 4 : tab == NavigationState.TAB_PROFILE ? 5
                    : tab == NavigationState.TAB_HOME_SCREEN ? 2 : 1;
            for (int subtab = 0; subtab < pages; subtab++) {
                View popup = open(tab, subtab);
                String at = "tab " + tab + "." + subtab;
                picture(popup, new File(pictures, "tab-" + prefix + tab + "-" + subtab + ".png"));
                List<ScrollView> panes = new ArrayList<>();
                collect(popup, ScrollView.class, panes);
                panes.removeIf(pane -> pane.getHeight() == 0 || !pane.isShown());
                assertEquals(at + ": categories and page", 2, panes.size());
                View lastPane = panes.get(panes.size() - 1);
                int[] bottom = new int[2];
                lastPane.getLocationInWindow(bottom);
                assertTrue(at + ": the panels reach the bottom of the popup",
                        popup.getHeight() - bottom[1] - lastPane.getHeight() <= 50 * 2);
                for (ScrollView pane : panes) {
                    View list = pane.getChildAt(0);
                    if (pane != lastPane) {
                        assertTrue(at + ": the categories must fit without scrolling, " + list.getHeight()
                                + " in " + pane.getHeight(), list.getHeight() <= pane.getHeight());
                    } else if (tab == NavigationState.TAB_PROFILE && subtab == 0) {
                        assertTrue(at + ": the front page never scrolls, " + list.getHeight() + " in " + pane.getHeight(),
                                list.getHeight() <= pane.getHeight());
                    } else if (list.getHeight() > pane.getHeight()) {
                        pane.scrollTo(0, list.getHeight());
                        picture(popup, new File(pictures, "tab-" + prefix + tab + "-" + subtab + "-bottom.png"));
                        pane.scrollTo(0, 0);
                    }
                }
                List<TextView> texts = new ArrayList<>();
                collect(popup, TextView.class, texts);
                for (TextView text : texts) {
                    if (!text.isShown() || text.getLayout() == null) continue;
                    assertTrue(at + ": clipped \"" + text.getText() + "\"", text.getLayout().getLineWidth(0)
                            <= text.getWidth() - text.getPaddingLeft() - text.getPaddingRight() + 1);
                    int lines = text.getLineCount();
                    if (lines > 0 && text.getLayout().getEllipsisCount(lines - 1) > 0) cutOff.add(at + " " + text.getText());
                }
            }
        }
        assertTrue("cut off: " + cutOff, cutOff.isEmpty());
    }

    @Test public void rebuildingAPageLeavesTheCursorWhereItWas() {
        View popup = open(NavigationState.TAB_STANDBY, 0);
        View control = popup.findViewWithTag("standby.enabled");
        assertTrue("the remote can reach it", control.requestFocus());
        ModernSettingsDialog.refreshPane();
        settle();
        View after = popup.findFocus();
        assertNotNull(after);
        assertEquals("standby.enabled", after.getTag());
        assertFalse("the page was rebuilt", after == control);

        press(ShadowAlertDialog.getLatestAlertDialog(), KeyEvent.KEYCODE_DPAD_LEFT);
        assertTrue("left returns to the categories", popup.findFocus() != after);
    }

    @Test public void backLeavesAProfilePageOnTheRowThatOpenedIt() {
        for (int page = 1; page < ModernSettingsDialog.PROFILE_PAGE_ROWS.length; page++) {
            String row = ModernSettingsDialog.PROFILE_PAGE_ROWS[page];
            View popup = open(NavigationState.TAB_PROFILE, page);
            AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
            assertNotNull(row + " opens a page", popup.findViewWithTag("settings.back"));
            assertNotNull(row + ": the page takes the cursor", popup.findFocus());
            assertFalse(row + ": but not on the way out", "settings.back".equals(popup.findFocus().getTag()));

            dialog.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK));
            dialog.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK));
            settle();
            assertTrue("the popup stays open", dialog.isShowing());
            assertEquals(null, popup.findViewWithTag("settings.back"));
            assertEquals(row, popup.findFocus().getTag());
        }
    }

    @Test public void upAndDownStayInThePageUntilLeftOrBack() {
        for (int tab : TABS) {
            for (int page = 0; page < (tab == NavigationState.TAB_STANDBY || tab == NavigationState.TAB_PROFILE ? 4 : 1); page++) {
                String at = "tab " + tab + "." + page;
                View popup = open(tab, page);
                AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
                boolean behindAnArrow = tab == NavigationState.TAB_PROFILE && page > 0;
                if (!behindAnArrow) {
                    assertEquals(at + ": opens on its category", "settings.tab." + tab, focusTag(popup));
                    press(dialog, KeyEvent.KEYCODE_DPAD_CENTER);
                }
                assertTrue(at + ": OK enters the page, not " + focusTag(popup), inPage(popup));
                for (int key : new int[]{KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_UP}) {
                    for (int i = 0; i < 25; i++) {
                        press(dialog, key);
                        assertTrue(at + ": left the page for " + focusTag(popup), inPage(popup));
                    }
                }
                press(dialog, KeyEvent.KEYCODE_BACK);
                assertTrue(at + ": back does not close the popup from a page", dialog.isShowing());
                if (behindAnArrow) {
                    assertTrue(at + ": one level at a time", inPage(popup));
                    press(dialog, KeyEvent.KEYCODE_BACK);
                }
                assertEquals(at, "settings.tab." + tab, focusTag(popup));

                press(dialog, KeyEvent.KEYCODE_DPAD_RIGHT);
                assertTrue(at + ": right enters too", inPage(popup));
                for (int i = 0; i < 8 && inPage(popup); i++) press(dialog, KeyEvent.KEYCODE_DPAD_LEFT);
                assertEquals(at + ": left leaves", "settings.tab." + tab, focusTag(popup));

                press(dialog, KeyEvent.KEYCODE_BACK);
                assertFalse(at + ": back on the category closes the popup", dialog.isShowing());
            }
        }
    }

    @Test public void searchIsReachedOnlyFromTheFirstCategory() {
        View popup = open(NavigationState.TAB_GENERAL, 0);
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        press(dialog, KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals("the list ends here", "settings.tab." + NavigationState.TAB_GENERAL, focusTag(popup));
        for (int i = 1; i < TABS.length; i++) {
            press(dialog, KeyEvent.KEYCODE_DPAD_UP);
            assertTrue(String.valueOf(focusTag(popup)), focusTag(popup).startsWith("settings.tab."));
        }
        assertEquals("settings.tab." + NavigationState.TAB_PROFILE, focusTag(popup));
        press(dialog, KeyEvent.KEYCODE_DPAD_UP);
        assertEquals("settings.search", focusTag(popup));
        press(dialog, KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals("the header ends here", "settings.search", focusTag(popup));
        press(dialog, KeyEvent.KEYCODE_DPAD_LEFT);
        assertEquals("settings.search", focusTag(popup));
        press(dialog, KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals("settings.tab." + NavigationState.TAB_PROFILE, focusTag(popup));
    }

    /** Search heads the categories, under the brand; Profile's top is level with the page's first box. */
    @Test public void searchHeadsTheCategoriesAndProfileIsLevelWithThePage() {
        View popup = open(NavigationState.TAB_PROFILE, 0);
        View search = popup.findViewWithTag("settings.search");
        View gap = popup.findViewWithTag("settings.categories-top");
        assertEquals("search and the categories share one column", search.getParent(), gap.getParent());
        ViewGroup page = (ViewGroup) pagePane(popup).getChildAt(0);
        View firstBox = page.getChildAt(1);
        ViewGroup column = (ViewGroup) gap.getParent();
        View categories = column.getChildAt(column.indexOfChild(gap) + 1);
        View profileTab = ((ViewGroup) ((ViewGroup) categories).getChildAt(0)).getChildAt(0);
        int[] box = new int[2], tab = new int[2], s = new int[2];
        firstBox.getLocationInWindow(box);
        profileTab.getLocationInWindow(tab);
        search.getLocationInWindow(s);
        assertTrue("search is above Profile", s[1] + search.getHeight() <= tab[1]);
        assertEquals("Profile's top is level with the first box", box[1], tab[1], 2f);
    }

    /** Category, page, and the row whose popup is opened; after ">" a row inside that popup. */
    private static final Object[][] POPUPS = {
            {NavigationState.TAB_PROFILE, 0, "settings.search"},
            {NavigationState.TAB_PROFILE, 0, "profile.rename"},
            {NavigationState.TAB_PROFILE, 2, "profile.add"},
            {NavigationState.TAB_PROFILE, 2, "profile.profile."},
            {NavigationState.TAB_PROFILE, 3, "profile.pin"},
            {NavigationState.TAB_HOME_SCREEN, 0, "home.dock-orientation"},
            {NavigationState.TAB_HOME_SCREEN, 0, "home.dock-capacity"},
            {NavigationState.TAB_DEVICE_SETTINGS, 0, "home.interface-sound"},
            {NavigationState.TAB_APPEARANCE, 0, "appearance.wallpaper-collection"},
            {NavigationState.TAB_APPEARANCE, 0, "appearance.wallpaper-interval"},
            {NavigationState.TAB_APPEARANCE, 0, "appearance.custom-wallpaper"},
            {NavigationState.TAB_APPEARANCE, 0, "appearance.custom-wallpaper>photos.delete-all"},
            {NavigationState.TAB_APPEARANCE, 0, "appearance.custom-wallpaper>photos.file."},
            {NavigationState.TAB_HOME_SCREEN, 0, "prayer.azan"},
            {NavigationState.TAB_HOME_SCREEN, 0, "prayer.azan>azan.sound"},
            {NavigationState.TAB_STANDBY, 2, "standby.shape"},
            {NavigationState.TAB_STANDBY, 3, "standby.times"},
            {NavigationState.TAB_STANDBY, 3, "standby.android-screensaver"},
            {NavigationState.TAB_STANDBY, 3, "standby.screensaver-after"},
            {NavigationState.TAB_STANDBY, 3, "standby.screen-off"},
            {NavigationState.TAB_HOME_SCREEN, 1, "home.apps-order"},
            {NavigationState.TAB_HOME_SCREEN, 1, "home.apps-hide"},
            {NavigationState.TAB_HOME_SCREEN, 1, "home.apps-remove"},
            {NavigationState.TAB_PROFILE, 4, "timer.start"},
            {NavigationState.TAB_PROFILE, 4, "timer.daily"},
            {NavigationState.TAB_PROFILE, 4, "timer.bed-start"},
            {NavigationState.TAB_PROFILE, 4, "timer.end"},
            {NavigationState.TAB_PROFILE, 4, "timer.auto-off"},
            {NavigationState.TAB_DEVICE_SETTINGS, 0, "device.default-launcher"},
            {NavigationState.TAB_DEVICE_SETTINGS, 0, "device.default-launcher>launcher.adb"},
            {NavigationState.TAB_DEVICE_SETTINGS, 0, "device.home-key"},
            {NavigationState.TAB_DEVICE_SETTINGS, 0, "device.home-key>homekey.hold"},
            {NavigationState.TAB_DEVICE_SETTINGS, 0, "device.home-key>homekey.service"},
            {NavigationState.TAB_DEVICE_SETTINGS, 0, "device.input-key"},
            {NavigationState.TAB_DEVICE_SETTINGS, 0, "device.notification-access"},
            {NavigationState.TAB_GENERAL, 0, "device.information"},
            {NavigationState.TAB_DEVICE_SETTINGS, 0, "device.power"},
            {NavigationState.TAB_DEVICE_SETTINGS, 0, "device.restart"},
            {NavigationState.TAB_DEVICE_SETTINGS, 0, "device.clear-cache"},
            {NavigationState.TAB_GENERAL, 0, "general.language"},
            {NavigationState.TAB_GENERAL, 0, "general.updates"},
            {NavigationState.TAB_GENERAL, 0, "general.info-actions"},
            {NavigationState.TAB_GENERAL, 0, "general.info-actions>info.prayer"},
            {NavigationState.TAB_GENERAL, 0, "general.info-actions>info.tips"},
    };

    @Test public void everyPopupIsTheSharedOne() throws Exception {
        openEveryPopup("");
    }

    @Test public void everyPopupFitsInEnglishToo() throws Exception {
        closeHome();
        AppLanguage.setLanguage(home, AppLanguage.LANG_EN);
        launchHome();
        openEveryPopup("en-");
    }

    private void openEveryPopup(String prefix) throws Exception {
        assertNotNull(ProfileManager.addProfile(home, "Adik", 2, false));
        File photos = new File(home.getFilesDir(), "custom_wallpapers");
        photos.mkdirs();
        Bitmap photo = Bitmap.createBitmap(320, 180, Bitmap.Config.ARGB_8888);
        photo.eraseColor(0xFF2F6F5F);
        try (FileOutputStream out = new FileOutputStream(new File(photos, "wall_1.jpg"))) {
            photo.compress(Bitmap.CompressFormat.JPEG, 90, out);
        }
        int number = 0;
        for (Object[] popup : POPUPS) {
            String path = (String) popup[2];
            View settings = open((Integer) popup[0], (Integer) popup[1]);
            AlertDialog behind = ShadowAlertDialog.getLatestAlertDialog();
            String[] steps = path.split(">");
            View surface = settings;
            for (String step : steps) {
                View row = byTag(surface, step, "profile.profile." + ProfileManager.getActiveProfile(home).id);
                assertNotNull(path + ": no " + step, row);
                row.performClick();
                settle();
                surface = ShadowAlertDialog.getLatestAlertDialog().getWindow().getDecorView();
            }
            if (number % 9 == 5) onScreen("screen-" + prefix + number, behind, ShadowAlertDialog.getLatestAlertDialog());
            assertBesideTheCategories(path, behind, ShadowAlertDialog.getLatestAlertDialog());
            check(path, prefix, number++, surface);
            AlertDialog top = ShadowAlertDialog.getLatestAlertDialog();
            press(top, KeyEvent.KEYCODE_BACK);
            assertFalse(path + ": back closes it", top.isShowing());
            assertTrue(path + ": and only it", behind.isShowing());
        }
        home.showPhoneUploadQrDialog(home.getString(R.string.standby_qr_title),
                home.getString(R.string.standby_qr_instructions), "http://192.168.1.20:8080/standby/abcdef123456");
        settle();
        check("qr", prefix, number++, ShadowAlertDialog.getLatestAlertDialog().getWindow().getDecorView());
        ShadowAlertDialog.getLatestAlertDialog().dismiss();
        ModernSettingsDialog.showAppLockPickerAuthorized(home, 2f, null, false, null);
        settle();
        check("lock-apps", prefix, number++, ShadowAlertDialog.getLatestAlertDialog().getWindow().getDecorView());
        ShadowAlertDialog.getLatestAlertDialog().dismiss();
        ModernSettingsDialog.showNewPinDialog(home, R.string.new_pin_required_message, null, null);
        settle();
        check("new-pin", prefix, number, ShadowAlertDialog.getLatestAlertDialog().getWindow().getDecorView());
        ShadowAlertDialog.getLatestAlertDialog().dismiss();
    }

    private static void check(String path, String prefix, int number, View decor) throws Exception {
        View sheet = decor.findViewWithTag("settings.sheet");
        assertNotNull(path + " is not a shared popup", sheet);
        assertNotNull(path + ": the remote needs a starting point", decor.findFocus());
        int width = ShadowAlertDialog.getLatestAlertDialog().getWindow().getAttributes().width;
        decor.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.AT_MOST));
        decor.layout(0, 0, decor.getMeasuredWidth(), decor.getMeasuredHeight());
        assertTrue(path + ": height " + decor.getHeight(), decor.getHeight() <= TvUiTokens.SETTINGS_POPUP_HEIGHT_DP * 2);
        List<TextView> texts = new ArrayList<>();
        collect(decor, TextView.class, texts);
        for (TextView text : texts) {
            if (!text.isShown() || text.getLayout() == null || text.getLineCount() == 0) continue;
            assertEquals(path + ": cut off \"" + text.getText() + "\"", 0,
                    text.getLayout().getEllipsisCount(text.getLineCount() - 1));
            assertTrue(path + ": squeezed \"" + text.getText() + "\"", text.getWidth() > 0 && text.getHeight() > 0);
        }
        File pictures = new File("build/test-results/testReleaseUnitTest/popup");
        pictures.mkdirs();
        picture(decor, new File(pictures, String.format(java.util.Locale.ROOT, "sheet-%s%02d.png", prefix, number)));
    }

    /** Standby › Android with debugging on: a press changes the TV, the page says so, and it can be undone. */
    @Test public void theScreenTimesAreSetFromTheirPage() throws Exception {
        CacheCleaner.Shell before = CacheCleaner.tv;
        FakeTv.plugIn(home);
        FakeTv.stockScreensaver(home, true);
        FakeTv.set(home, ScreenTimes.ENABLED, "1");
        FakeTv.set(home, ScreenTimes.ON_SLEEP, "1");
        FakeTv.set(home, ScreenTimes.COMPONENT, FakeTv.STOCK.flattenToString());
        FakeTv.set(home, ScreenTimes.START, "600000");
        FakeTv.set(home, ScreenTimes.SLEEP, "3600000");
        try {
            for (String language : new String[] {AppLanguage.LANG_ID, AppLanguage.LANG_EN}) {
                closeHome();
                AppLanguage.setLanguage(home, language);
                launchHome();
                String prefix = "times-" + language + "-";
                View popup = open(NavigationState.TAB_STANDBY, 3);
                AlertDialog page = ShadowAlertDialog.getLatestAlertDialog();
                assertEquals(null, popup.findViewWithTag("standby.times-restore"));
                View row = popup.findViewWithTag("standby.times");
                row.requestFocus();
                row.performClick();
                settle();
                assertTrue(ScreenTimes.isRecommended(home));
                assertEquals("the cursor stays", "standby.times", focusTag(popup));
                popup.layout(0, 0, popup.getWidth(), popup.getHeight());
                View restore = popup.findViewWithTag("standby.times-restore");
                assertNotNull("the way back appears", restore);
                View again = open(NavigationState.TAB_STANDBY, 3);
                File pictures = new File("build/test-results/testReleaseUnitTest/popup");
                pictures.mkdirs();
                picture(again, new File(pictures, "tab-" + prefix + "page.png"));
                List<TextView> texts = new ArrayList<>();
                collect(again, TextView.class, texts);
                for (TextView text : texts) {
                    if (!text.isShown() || text.getLayout() == null || text.getLineCount() == 0) continue;
                    assertEquals("cut off \"" + text.getText() + "\"", 0, text.getLayout().getEllipsisCount(text.getLineCount() - 1));
                }
                int number = 0;
                for (String id : new String[] {"standby.android-screensaver", "standby.screensaver-after", "standby.screen-off"}) {
                    page = ShadowAlertDialog.getLatestAlertDialog();
                    again.findViewWithTag(id).performClick();
                    settle();
                    AlertDialog sheet = ShadowAlertDialog.getLatestAlertDialog();
                    assertTrue(id + " opens its choices", sheet != page);
                    check(id, prefix, number++, sheet.getWindow().getDecorView());
                    press(sheet, KeyEvent.KEYCODE_BACK);
                    assertFalse(sheet.isShowing());
                }
                View back = again.findViewWithTag("standby.times-restore");
                back.requestFocus();
                back.performClick();
                settle();
                assertEquals("600000", FakeTv.get(home, ScreenTimes.START));
                assertEquals("nothing left to undo", null, again.findViewWithTag("standby.times-restore"));
                assertEquals("the cursor moves to the row above", "standby.times", focusTag(again));
            }
        } finally {
            FakeTv.unplug(home, before);
        }
    }

    /** What opens from a page stays off the categories and in the middle of the page. */
    private static void assertBesideTheCategories(String path, AlertDialog settings, AlertDialog sheet) {
        View popup = settings.getWindow().getDecorView();
        android.view.WindowManager.LayoutParams place = sheet.getWindow().getAttributes();
        View page = (View) pagePane(popup).getParent();
        int[] at = new int[2];
        page.getLocationInWindow(at);
        int centre = popup.getWidth() / 2 + place.x;
        assertEquals(path + ": centred on the page", at[0] + page.getWidth() / 2, centre, 2);
        assertTrue(path + ": wider than the page", place.width <= page.getWidth());
    }

    @Test public void everyCapsuleOfAPageHasTheSameHeightAndGap() {
        for (int tab : TABS) {
            for (int page = 0; page < (tab == NavigationState.TAB_STANDBY ? 4 : 1); page++) {
                if (tab == NavigationState.TAB_PROFILE) continue; // its front page has larger rows beside the portrait
                ViewGroup rows = (ViewGroup) pagePane(open(tab, page)).getChildAt(0);
                View before = null;
                for (int i = 0; i < rows.getChildCount(); i++) {
                    View row = rows.getChildAt(i);
                    boolean capsule = row.getTag() instanceof String && row.isClickable();
                    if (capsule) {
                        assertEquals(row.getTag() + ": height", TvUiTokens.SETTINGS_ROW_MIN_HEIGHT_DP * 2, row.getHeight());
                        if (before != null) assertEquals(row.getTag() + ": gap",
                                TvUiTokens.SETTINGS_ROW_GAP_DP * 2, row.getTop() - before.getBottom());
                    }
                    before = capsule ? row : null;
                }
            }
        }
    }

    /** Home is not darkened behind its settings: no veil, no window dimming. */
    @Test public void homeStaysBrightWhileItsSettingsAreOpen() {
        open(NavigationState.TAB_HOME_SCREEN, 0);
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        assertEquals(null, home.findViewById(R.id.root).findViewWithTag("settings.scrim"));
        assertEquals(0f, dialog.getWindow().getAttributes().dimAmount, 0.001f);
        assertEquals(null, dialog.getWindow().getDecorView().findViewWithTag("settings.wifi"));
    }

    /** The home screen, the settings and a popup as the TV stacks them. */
    private void onScreen(String name, AlertDialog... windows) throws Exception {
        Bitmap screen = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(screen);
        home.getWindow().getDecorView().draw(canvas);
        for (AlertDialog window : windows) {
            View decor = window.getWindow().getDecorView();
            canvas.save();
            android.view.WindowManager.LayoutParams at = window.getWindow().getAttributes();
            if (at.gravity == (android.view.Gravity.TOP | android.view.Gravity.RIGHT)) {
                canvas.translate(1920 - decor.getWidth() - at.x, at.y);  // the Wi-Fi popup, from the right
            } else if ((at.gravity & android.view.Gravity.TOP) == android.view.Gravity.TOP
                    && (at.gravity & android.view.Gravity.START) == android.view.Gravity.START) {
                canvas.translate(at.x, at.y);  // anchored to a capsule, as the Profile popup is
            } else {
                canvas.translate((1920 - decor.getWidth()) / 2f + at.x, (1080 - decor.getHeight()) / 2f);
            }
            decor.draw(canvas);
            canvas.restore();
        }
        File pictures = new File("build/test-results/testReleaseUnitTest/popup");
        pictures.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(pictures, name + ".png"))) {
            screen.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    /** Pictures of the four standby widgets over a light, a dark and a busy picture, by day and by night. */
    @Test public void standbyWidgetShapes() throws Exception {
        Bitmap dark = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888);
        new Canvas(dark).drawPaint(gradient(0xFF0B1A2E, 0xFF2B3F66));
        Bitmap bright = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888);
        new Canvas(bright).drawPaint(gradient(0xFFDDEEFF, 0xFFE9F6FF));
        Bitmap busy = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888);
        Canvas b = new Canvas(busy);
        b.drawPaint(gradient(0xFF7FB0D8, 0xFFF2A65A));
        android.graphics.Paint dot = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        java.util.Random random = new java.util.Random(7);
        for (int i = 0; i < 160; i++) {
            dot.setColor(0xFF000000 | random.nextInt(0xFFFFFF));
            b.drawCircle(random.nextInt(640), random.nextInt(360), 6 + random.nextInt(26), dot);
        }
        String[] shapes = {StandbyWidgetLayoutController.COMPACT, StandbyWidgetLayoutController.LINEAR,
                StandbyWidgetLayoutController.COLUMN, StandbyWidgetLayoutController.BENTANG};
        java.lang.reflect.Method dismiss = MainActivity.class.getDeclaredMethod("dismissScreensaver");
        dismiss.setAccessible(true);
        try {
            for (String shape : shapes) {
                for (String light : new String[]{"light", "dark", "busy", "night"}) {
                    StandbyWidgetLayoutController.nightForPictures = "night".equals(light);
                    home.getSharedPreferences("standby_prefs", Context.MODE_PRIVATE).edit()
                            .putString("widget_layout", shape).remove(StandbyWidgetLayoutController.xKey(shape))
                            .remove(StandbyWidgetLayoutController.yKey(shape)).commit();
                    home.showNightstandScreensaver();
                    settle();
                    View stand = home.findViewById(R.id.nightstandRoot);
                    android.widget.ImageView picture = stand.findViewById(R.id.nightstandWallpaper);
                    if ("light".equals(light)) picture.setImageBitmap(bright);
                    if ("dark".equals(light) || "night".equals(light)) picture.setImageBitmap(dark);
                    if ("busy".equals(light)) picture.setImageBitmap(busy);
                    settle();
                    onScreen("screen-standby-" + shape + "-" + light);
                    dismiss.invoke(home);
                    settle();
                }
            }
        } finally {
            StandbyWidgetLayoutController.nightForPictures = null;
        }
    }

    private static android.graphics.Paint gradient(int top, int bottom) {
        android.graphics.Paint paint = new android.graphics.Paint();
        paint.setShader(new android.graphics.LinearGradient(0, 0, 0, 360, top, bottom,
                android.graphics.Shader.TileMode.CLAMP));
        return paint;
    }

    @Test public void theHomeScreenAndItsSettingsTogether() throws Exception {
        onScreen("screen-home");
        open(NavigationState.TAB_HOME_SCREEN, 0);
        onScreen("screen-settings", ShadowAlertDialog.getLatestAlertDialog());
    }

    /** The standby widget editor over the standby screen, as the TV shows it. */
    @Test public void theWidgetEditorShowsItsKeysAndButtons() throws Exception {
        home.showStandbyWidgetEditor();
        settle();
        android.app.Dialog editor = org.robolectric.shadows.ShadowDialog.getLatestDialog();
        assertNotNull(editor);
        View decor = editor.getWindow().getDecorView();
        decor.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY));
        decor.layout(0, 0, 1920, 1080);
        assertNotNull(decor.findViewWithTag("standby_widget_editor"));
        File pictures = new File("build/test-results/testReleaseUnitTest/popup");
        pictures.mkdirs();
        picture(decor, new File(pictures, "screen-widget-editor.png"));
        // OK goes to the buttons and the cursor lands on Save.
        editor.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER));
        settle();
        assertEquals(home.getString(R.string.widget_editor_save),
                String.valueOf(((TextView) decor.findFocus()).getText()));
        picture(decor, new File(pictures, "screen-widget-editor-buttons.png"));
        editor.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK));
        settle();
        assertFalse(editor.isShowing());
    }

    /** The watch timer's warning, and its "time is up" screen over a video. */
    @Test public void theWatchTimerWarnsThenAsks() throws Exception {
        File pictures = new File("build/test-results/testReleaseUnitTest/popup");
        pictures.mkdirs();
        WatchTimer.startSession(home, 30, System.currentTimeMillis() - 26 * 60_000L);
        WatchTimerActivity warning = showCard(WatchTimerActivity.MODE_WARN, 330 * 2, pictures);
        assertEquals("watch_timer.ok", String.valueOf(warning.getWindow().getDecorView().findFocus().getTag()));
        warning.finish();
        WatchTimer.startSession(home, 30, System.currentTimeMillis() - 31 * 60_000L);
        assertTrue(WatchTimer.timeIsUp(home, System.currentTimeMillis()));
        WatchTimerActivity up = showCard(WatchTimerActivity.MODE_TIME_UP, 1920, pictures);
        View decor = up.getWindow().getDecorView();
        assertEquals("OK alone turns it off", "watch_timer.off", String.valueOf(decor.findFocus().getTag()));
        assertNotNull(decor.findViewWithTag("watch_timer.continue"));
        up.onBackPressed();
        assertFalse("Back does not get past it", up.isFinishing());
        // Going on: the PIN first, then how long.
        decor.findViewWithTag("watch_timer.continue").performClick();
        settle();
        // Without a PIN the picker comes at once; a picture of it over the screen, the card stepped aside.
        home.getSharedPreferences("watch_timer", Context.MODE_PRIVATE).edit().putBoolean("pin", false).commit();
        decor.findViewWithTag("watch_timer.continue").performClick();
        settle();
        up.onWindowFocusChanged(false);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));
        AlertDialog picker = ShadowAlertDialog.getLatestAlertDialog();
        View sheet = picker.getWindow().getDecorView();
        sheet.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.AT_MOST));
        sheet.layout(0, 0, sheet.getMeasuredWidth(), sheet.getMeasuredHeight());
        Bitmap both = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(both);
        decor.draw(canvas);
        canvas.translate((1920 - sheet.getWidth()) / 2f, (1080 - sheet.getHeight()) / 2f);
        sheet.draw(canvas);
        try (FileOutputStream out = new FileOutputStream(new File(pictures, "screen-timer-picker.png"))) {
            both.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        picker.dismiss();
        WatchTimer.extend(home, 30);
        assertFalse(WatchTimer.timeIsUp(home, System.currentTimeMillis()));
        up.finish();
        WatchTimer.stopSession(home);
    }

    private WatchTimerActivity showCard(int mode, int width, File pictures) throws Exception {
        android.content.Intent intent = new android.content.Intent(home, WatchTimerActivity.class)
                .putExtra(WatchTimerActivity.EXTRA_MODE, mode);
        WatchTimerActivity card = Robolectric.buildActivity(WatchTimerActivity.class, intent).setup().get();
        settle();
        View decor = card.getWindow().getDecorView();
        decor.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                mode == WatchTimerActivity.MODE_TIME_UP ? View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY)
                        : View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.AT_MOST));
        decor.layout(0, 0, decor.getMeasuredWidth(), decor.getMeasuredHeight());
        assertNotNull(decor.findViewWithTag("watch_timer_card"));
        assertNotNull("the remote starts somewhere", decor.findFocus());
        picture(decor, new File(pictures, "screen-timer-" + (mode == WatchTimerActivity.MODE_TIME_UP ? "up" : "warn") + ".png"));
        return card;
    }

    /** The home screen's Profile popup: under its capsule, with the watch timer below the profiles. */
    @Test public void theProfilePopupSitsUnderItsCapsuleAndOpensTheTimer() throws Exception {
        UserSwitchDialog.show(home, null);
        settle();
        AlertDialog profiles = ShadowAlertDialog.getLatestAlertDialog();
        View decor = profiles.getWindow().getDecorView();
        assertNotNull(decor.findViewWithTag("profile.popup"));
        assertTrue("starts on the profile in use", String.valueOf(decor.findFocus().getTag()).startsWith("profile.switch."));
        assertTrue(decor.findFocus().isSelected());
        View capsule = home.findViewById(R.id.btnCandyBox);
        int[] nav = new int[2];
        capsule.getLocationOnScreen(nav);
        android.view.WindowManager.LayoutParams at = profiles.getWindow().getAttributes();
        assertEquals("5dp under the Profile capsule", nav[1] + capsule.getHeight() + 10, at.y);
        assertEquals("not dimmed, as Quick Settings", 0f, at.dimAmount, 0.001f);
        assertEquals("centred on it", nav[0] + capsule.getWidth() / 2f,
                at.x + decor.getWidth() / 2f, 2f);
        View timer = decor.findViewWithTag("profile.watch-timer");
        assertNotNull("the watch timer is under the profiles", timer);
        onScreen("screen-profile", profiles);
        timer.performClick();
        settle();
        AlertDialog picker = ShadowAlertDialog.getLatestAlertDialog();
        // The timer takes the Profile popup's place, under the Profile capsule as far as Quick Settings is
        // under Settings, with Cancel beside Start.
        assertTrue("the timer replaces the Profile popup", picker != profiles && picker.isShowing() && !profiles.isShowing());
        View timerDecor = picker.getWindow().getDecorView();
        assertNotNull("the timer's own picker", timerDecor.findViewWithTag("timer.value"));
        assertNotNull("Cancel beside Start", timerDecor.findViewWithTag("timer.cancel"));
        assertEquals("Quick Settings' look: no dimming", 0f, picker.getWindow().getAttributes().dimAmount, 0.001f);
        android.view.WindowManager.LayoutParams timerAt = picker.getWindow().getAttributes();
        assertEquals("5dp under the Profile capsule", nav[1] + capsule.getHeight() + 10, timerAt.y);
        assertEquals("centred on it", nav[0] + capsule.getWidth() / 2f, timerAt.x + timerDecor.getWidth() / 2f, 2f);
        onScreen("screen-profile-timer", picker);
        timerDecor.findViewWithTag("timer.cancel").performClick();
        settle();
        assertTrue("Cancel closes it", !picker.isShowing());
        assertEquals("the cursor is back on the Profile capsule", capsule, home.getCurrentFocus());
        settle();
    }

    /** The Wi-Fi popup in Quick Settings' look, without dimming. */
    @Test public void theWifiPopupLooksLikeQuickSettings() throws Exception {
        home.showWifiPopup(null);
        settle();
        AlertDialog wifi = ShadowAlertDialog.getLatestAlertDialog();
        assertEquals(0f, wifi.getWindow().getAttributes().dimAmount, 0.001f);
        assertTrue("Quick Settings' cursor", wifi.getWindow().getDecorView().getTag() instanceof Glider);
        onScreen("screen-wifi", wifi);
        wifi.dismiss();
        settle();
    }

    /** Quick Settings' own popups hang under Settings, undimmed, wide and low, in the home popups' look. */
    @Test public void quickSettingsPopupsAreCompact() throws Exception {
        String[] names = {"wallpaper", "wallpaper-list", "restart", "power", "language", "cache", "cache-result"};
        for (String name : names) {
            AlertDialog popup;
            switch (name) {
                case "wallpaper": popup = HomeQuickPopups.wallpaper(home); break;
                case "wallpaper-list":
                    popup = HomeQuickPopups.wallpaper(home);
                    settle();
                    popup.getWindow().getDecorView().findViewWithTag("wallpaper.collection").performClick();
                    break;
                case "restart": popup = HomeQuickPopups.restart(home); break;
                case "power": popup = HomeQuickPopups.power(home); break;
                case "language": popup = HomeQuickPopups.language(home); break;
                case "cache": popup = HomeQuickPopups.cache(home); break;
                default:
                    CacheCleaner.Report report = new CacheCleaner.Report();
                    report.launcherCacheBytes = 4_200_000L;
                    report.tempFiles = 2;
                    report.tempBytes = 18_000_000L;
                    report.freeBefore = 3_100_000_000L;
                    report.freeAfter = 3_420_000_000L;
                    report.totalBytes = 8_000_000_000L;
                    report.percentBefore = 61;
                    report.percentAfter = 57;
                    report.tookMs = 2400;
                    popup = HomeQuickPopups.cacheResult(home, report);
                    break;
            }
            settle();
            if (popup == null) popup = ShadowAlertDialog.getLatestAlertDialog();
            assertEquals(name, 0f, popup.getWindow().getAttributes().dimAmount, 0.001f);
            onScreen("screen-qs-" + name, popup);
            popup.dismiss();
            settle();
        }
        home.showInputs();
        settle();
        AlertDialog inputs = ShadowAlertDialog.getLatestAlertDialog();
        assertEquals("Inputs is a home popup", 0f, inputs.getWindow().getAttributes().dimAmount, 0.001f);
        onScreen("screen-qs-inputs", inputs);
        inputs.dismiss();
        settle();
    }

    /** The two Home capsules divide on the same vertical line, whatever the weather says. */
    @Test public void theHomeCapsulesShareOneCentreLine() throws Exception {
        View location = home.findViewById(R.id.locationPill);
        View weather = home.findViewById(R.id.weatherAirQuality);
        View divider = home.findViewById(R.id.locationAltitudeDivider);
        com.gathin.tvhome.Location.Zone zone = com.gathin.tvhome.Location.chosen(home);
        if (location.getVisibility() != View.VISIBLE || divider.getVisibility() != View.VISIBLE) return;
        int[] l = new int[2];
        int[] w = new int[2];
        int[] d = new int[2];
        location.getLocationOnScreen(l);
        weather.getLocationOnScreen(w);
        divider.getLocationOnScreen(d);
        assertEquals("same width", location.getWidth(), weather.getWidth());
        assertEquals("same left edge", l[0], w[0]);
        float locationCentre = d[0] + divider.getWidth() / 2f;
        float weatherCentre = w[0] + weather.getPaddingLeft()
                + (weather.getWidth() - weather.getPaddingLeft() - weather.getPaddingRight()) / 2f;
        assertEquals("one vertical line", locationCentre, weatherCentre, 2f);
    }

    /** A tag, or the first one that begins with it when it ends in a dot. */
    private static View byTag(View view, String tag, String except) {
        String own = view.getTag() instanceof String ? (String) view.getTag() : "";
        if (own.equals(tag) || tag.endsWith(".") && own.startsWith(tag) && !own.equals(except)) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = byTag(group.getChildAt(i), tag, except);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static ScrollView pagePane(View popup) {
        List<ScrollView> panes = new ArrayList<>();
        collect(popup, ScrollView.class, panes);
        panes.removeIf(pane -> pane.getHeight() == 0 || !pane.isShown());
        return panes.get(panes.size() - 1);
    }

    private static boolean inPage(View popup) {
        View page = pagePane(popup);
        for (View view = popup.findFocus(); view != null;
                view = view.getParent() instanceof View ? (View) view.getParent() : null) {
            if (view == page) return true;
        }
        return false;
    }

    private static String focusTag(View popup) {
        View focused = popup.findFocus();
        return focused == null ? "nothing" : String.valueOf(focused.getTag());
    }

    /** One press on the remote: the dialog first, then the focus search Android falls back to. */
    private static void press(AlertDialog dialog, int key) {
        View decor = dialog.getWindow().getDecorView();
        boolean used = dialog.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, key));
        dialog.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, key));
        int direction = key == KeyEvent.KEYCODE_DPAD_UP ? View.FOCUS_UP
                : key == KeyEvent.KEYCODE_DPAD_DOWN ? View.FOCUS_DOWN
                : key == KeyEvent.KEYCODE_DPAD_LEFT ? View.FOCUS_LEFT
                : key == KeyEvent.KEYCODE_DPAD_RIGHT ? View.FOCUS_RIGHT : 0;
        if (!used && direction != 0 && decor.findFocus() != null) {
            View next = decor.findFocus().focusSearch(direction);
            if (next != null) next.requestFocus(direction);
        }
        settle();
    }

    private View open(int tab, int page) {
        AlertDialog before = ShadowAlertDialog.getLatestAlertDialog();
        if (before != null) before.dismiss();
        home.getSharedPreferences(NavigationState.PREFS, Context.MODE_PRIVATE).edit().clear()
                .putInt(NavigationState.SETTINGS_TAB, tab)
                .putInt("home_subtab", tab == NavigationState.TAB_HOME_SCREEN ? page : 0).commit();
        home.getSharedPreferences("standby_prefs", Context.MODE_PRIVATE).edit()
                .putInt("settings_subtab", tab == NavigationState.TAB_STANDBY ? page : 0).commit();
        ModernSettingsDialog.show(home);
        settle();
        View decor = ShadowAlertDialog.getLatestAlertDialog().getWindow().getDecorView();
        if (tab == NavigationState.TAB_PROFILE && page > 0) {
            // The family is Daftar profil's second subtab, not a page of its own.
            boolean family = page >= ModernSettingsDialog.PROFILE_PAGE_ROWS.length;
            View row = decor.findViewWithTag(ModernSettingsDialog.PROFILE_PAGE_ROWS[family ? 2 : page]);
            row.requestFocus();
            row.performClick();
            settle();
            if (family) {
                View subtab = findText(decor, home.getString(R.string.family_title));
                assertNotNull("the family subtab", subtab);
                subtab.performClick();
                settle();
            }
        }
        decor.measure(View.MeasureSpec.makeMeasureSpec(TvDialogStyle.resolveWidthPx(1920, 2f, TvUiTokens.SETTINGS_POPUP_WIDTH_DP), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(TvDialogStyle.resolveHeightPx(1080, 2f, TvUiTokens.SETTINGS_POPUP_HEIGHT_DP), View.MeasureSpec.EXACTLY));
        decor.layout(0, 0, decor.getMeasuredWidth(), decor.getMeasuredHeight());
        return decor;
    }

    private static void settle() {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300));
    }

    private static <T extends View> void collect(View view, Class<T> type, List<T> found) {
        if (type.isInstance(view)) found.add(type.cast(view));
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i), type, found);
        }
    }

    private static void picture(View view, File file) throws Exception {
        Bitmap bitmap = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(0xFF3A4654);
        view.draw(canvas);
        try (FileOutputStream out = new FileOutputStream(file)) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    private static View findText(View v, String text) {
        if (v instanceof android.widget.TextView && text.contentEquals(((android.widget.TextView) v).getText())) return v;
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View found = findText(g.getChildAt(i), text);
                if (found != null) return found;
            }
        }
        return null;
    }
}
