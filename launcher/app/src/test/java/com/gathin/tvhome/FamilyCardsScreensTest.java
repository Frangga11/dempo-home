package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.os.Looper;
import android.text.Layout;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowInstrumentation;
import org.robolectric.shadows.ShadowSettings;

import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * The birthday card, the corner cards and Home's dark glass, as a 1080p TV draws them: pictures for review,
 * every word whole, and the remote's OK and Back doing what the card says.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 30, qualifiers = "w960dp-h540dp-land-xhdpi")
public class FamilyCardsScreensTest {
    private static final File PICTURES = new File("build/test-results/testReleaseUnitTest/setup");
    private Context context;
    private final List<ActivityController<?>> opened = new ArrayList<>();

    @Before
    public void clean() {
        ShadowInstrumentation.getInstrumentation().setInTouchMode(false);
        context = RuntimeEnvironment.getApplication();
        Family.prefs(context).edit().clear().commit();
        AppLanguage.setLanguage(context, AppLanguage.LANG_ID);
        CornerNotice.clear();
        BirthdayCard.dismiss();
        PICTURES.mkdirs();
        // Robolectric plays no sound: it is told the tune is a 13-second piece that is ready at once.
        org.robolectric.shadows.ShadowMediaPlayer.setMediaInfoProvider(
                source -> new org.robolectric.shadows.ShadowMediaPlayer.MediaInfo(13_300, 0));
    }

    @After
    public void close() {
        CornerNotice.clear();
        BirthdayCard.dismiss();
        idleFor(50);
        for (ActivityController<?> c : opened) {
            try {
                c.pause().stop().destroy();
            } catch (RuntimeException gone) {
                // Finished by the test.
            }
        }
        opened.clear();
        ShadowSettings.setCanDrawOverlays(false);
    }

    private Family.Member member(String name, String gender, String message) throws Exception {
        Calendar today = Calendar.getInstance();
        JSONObject o = new JSONObject().put("name", name).put("gender", gender).put("place", "Pagar Alam")
                .put("year", today.get(Calendar.YEAR) - 63).put("month", today.get(Calendar.MONTH) + 1)
                .put("day", today.get(Calendar.DAY_OF_MONTH)).put("message", message);
        Family.Member m = Family.parse(o, today);
        assertTrue(Family.save(context, m));
        return m;
    }

    @Test
    public void twoBirthdaysTodayShowOneAfterTheOtherThenClose() throws Exception {
        ShadowSettings.setCanDrawOverlays(true);
        member("Ibu Siti Aminah", Family.WOMAN,
                "Semoga Ibu selalu sehat, panjang umur, dan bahagia bersama cucu-cucu. Kami sayang Ibu.");
        member("Bapak Ahmad", Family.MAN, null);
        assertTrue("shown at once, over whatever is on screen", Family.showIfDue(context));
        View card = openCard();
        assertEquals("Ibu Siti Aminah", name(card));
        assertTrue("the tune plays while the card shows", BirthdayCard.tunePlayingForTests());
        picture(card, "family-01-birthday-woman");
        checkWords(card);
        View ok = card.findFocus();
        assertNotNull("the remote starts on OK", ok);
        assertEquals("birthday_ok", ok.getTag());
        assertEquals(LocaleContext.wrap(context).getString(R.string.birthday_next), ((TextView) ok).getText().toString());
        press(card, KeyEvent.KEYCODE_DPAD_LEFT);
        press(card, KeyEvent.KEYCODE_DPAD_UP);
        assertEquals("nothing else takes the cursor", "birthday_ok", card.findFocus().getTag());
        press(card, KeyEvent.KEYCODE_DPAD_CENTER);
        idleFor(500);
        layOut(card);
        assertEquals("one OK shows the next one", "Bapak Ahmad", name(card));
        TextView words = card.findViewWithTag("birthday_message");
        assertEquals("no words written: the default wish",
                LocaleContext.wrap(context).getString(R.string.birthday_default_message),
                words.getText().toString());
        picture(card, "family-02-birthday-man");
        checkWords(card);
        press(card, KeyEvent.KEYCODE_DPAD_CENTER);
        idleFor(700);
        assertFalse("one OK on the last one closes it", BirthdayCard.showing());
        assertFalse("and the tune stops with it", BirthdayCard.tunePlayingForTests());
    }

    @Test
    public void backClosesAndTheCardComesAgainOnlyWhenTheTvIsTurnedOnAgain() throws Exception {
        ShadowSettings.setCanDrawOverlays(true);
        member("Ibu Siti Aminah", Family.WOMAN, "Sehat selalu, Bu.");
        Family.screenOn(context);
        View card = openCard();
        assertTrue("Home coming up after the wake adds no second card", Family.showIfDue(context));
        assertEquals("still the one card", card, BirthdayCard.windowForTests());
        press(card, KeyEvent.KEYCODE_BACK);
        idleFor(700);
        assertFalse(BirthdayCard.showing());
        assertFalse("Home after it: not again", Family.showIfDue(context));
        Family.screenOn(context);
        assertFalse("the same wake told twice: not again", BirthdayCard.showing());
        Family.screenOff(context);
        Family.screenOn(context);
        assertTrue("turned off and on: again", BirthdayCard.showing());
        BirthdayCard.dismiss();
        idleFor(100);
    }

    @Test
    public void theScreenGoingOffTakesTheCardAndItsTune() throws Exception {
        ShadowSettings.setCanDrawOverlays(true);
        member("Ibu Siti Aminah", Family.WOMAN, "Sehat selalu, Bu.");
        assertTrue(Family.showIfDue(context));
        openCard();
        assertTrue(BirthdayCard.tunePlayingForTests());
        Family.screenOff(context);
        idleFor(100);
        assertFalse(BirthdayCard.showing());
        assertFalse(BirthdayCard.tunePlayingForTests());
    }

    @Test
    public void withTheMusicOffNoTunePlays() throws Exception {
        ShadowSettings.setCanDrawOverlays(true);
        Family.setMusic(context, false);
        member("Ibu Siti Aminah", Family.WOMAN, "Sehat selalu, Bu.");
        assertTrue(Family.showIfDue(context));
        openCard();
        assertFalse(BirthdayCard.tunePlayingForTests());
        BirthdayCard.dismiss();
        idleFor(100);
    }

    private android.app.Activity homeForPictures;

    @Test
    public void cornerCardsSitSideBySideAndLeaveAfterTenSeconds() throws Exception {
        ShadowSettings.setCanDrawOverlays(true);
        ActivityController<HomeModesIntegrationTest.FocusReportingHome> home =
                Robolectric.buildActivity(HomeModesIntegrationTest.FocusReportingHome.class).setup();
        opened.add(home);
        idleFor(1500);
        homeForPictures = home.get();
        assertTrue(CornerNotice.show(context, CornerNotice.WATCH_TIMER, R.drawable.ic_timer,
                LocaleContext.wrap(context).getResources().getQuantityString(R.plurals.watch_timer_soon_line, 5, 5)));
        idleFor(3000);
        assertTrue(PrayerSoonReceiver.show(context, 4, System.currentTimeMillis() + 5 * 60_000L));
        idleFor(400);
        View timer = CornerNotice.card(CornerNotice.WATCH_TIMER), prayer = CornerNotice.card(CornerNotice.PRAYER_SOON);
        assertNotNull(timer);
        assertNotNull(prayer);
        TextView title = (TextView) prayer;
        assertTrue("in the TV's language: " + title.getText(), title.getText().toString().contains("menit"));
        float density = context.getResources().getDisplayMetrics().density;
        assertEquals("the newest in the corner", 0f, prayer.getTranslationX(), 0.5f);
        prayer.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        assertEquals("the first slid left by the new one and the gap",
                -(prayer.getMeasuredWidth() + CornerNotice.GAP_DP * density), timer.getTranslationX(), 1.5f);
        int[] wifi = new int[2];
        homeForPictures.findViewById(R.id.btnWifi).getLocationOnScreen(wifi);
        assertTrue("above the Wi-Fi capsule, not over it: " + wifi[1] / density,
                (CornerNotice.TOP_DP + CornerNotice.HEIGHT_DP + 2) * density <= wifi[1]);
        pictureCorner("family-03-corner-two-cards");
        idleFor(7500);
        assertFalse("the first leaves after its ten seconds", CornerNotice.showing(CornerNotice.WATCH_TIMER));
        assertTrue(CornerNotice.showing(CornerNotice.PRAYER_SOON));
        assertEquals("the other comes back to the corner", 0f, CornerNotice.card(CornerNotice.PRAYER_SOON).getTranslationX(), 0.5f);
        pictureCorner("family-04-corner-one-card");
        idleFor(3500);
        assertFalse(CornerNotice.showing(CornerNotice.PRAYER_SOON));
        assertEquals("nothing left on screen", null, CornerNotice.windowForTests());
    }

    @Test
    public void loweredForATvThatCutsItsEdgesTheReminderTakesTheWifisPlace() throws Exception {
        ShadowSettings.setCanDrawOverlays(true);
        ActivityController<HomeModesIntegrationTest.FocusReportingHome> home =
                Robolectric.buildActivity(HomeModesIntegrationTest.FocusReportingHome.class).setup();
        opened.add(home);
        idleFor(1500);
        homeForPictures = home.get();
        float density = context.getResources().getDisplayMetrics().density;
        View wifi = home.get().findViewById(R.id.btnWifi);
        int[] at = new int[2];
        wifi.getLocationOnScreen(at);
        assertEquals("level with the Wi-Fi capsule", at[1] / density, CornerNotice.LOWERED_TOP_DP, 1.5f);
        CornerNotice.setLowered(context, true);
        try {
            assertTrue(PrayerSoonReceiver.show(context, 4, System.currentTimeMillis() + 5 * 60_000L));
            idleFor(2000);
            assertTrue(CornerNotice.show(context, CornerNotice.WATCH_TIMER, R.drawable.ic_timer,
                    LocaleContext.wrap(context).getResources().getQuantityString(R.plurals.watch_timer_soon_line, 5, 5)));
            idleFor(600);
            assertEquals("Wi-Fi steps aside", 0f, wifi.getAlpha(), 0.01f);
            assertEquals("the older one goes under the newer", (CornerNotice.HEIGHT_DP + CornerNotice.GAP_DP) * density,
                    CornerNotice.card(CornerNotice.PRAYER_SOON).getTranslationY(), 1f);
            loweredForPicture = true;
            pictureCorner("family-08-corner-lowered");
            idleFor(12_000);
            assertEquals("nothing left on screen", null, CornerNotice.windowForTests());
            assertEquals("Wi-Fi is back", 1f, wifi.getAlpha(), 0.01f);
        } finally {
            loweredForPicture = false;
            CornerNotice.setLowered(context, false);
        }
    }

    private boolean loweredForPicture;

    @Test
    public void withoutThePermissionTheWatchTimerKeepsItsOwnCard() {
        ShadowSettings.setCanDrawOverlays(false);
        WatchTimer.Plan plan = WatchTimer.plan(context, System.currentTimeMillis());
        WatchTimerReceiver.warn(context, plan, System.currentTimeMillis());
        Intent started = shadowOf(RuntimeEnvironment.getApplication()).getNextStartedActivity();
        assertNotNull("the old warning card", started);
        assertEquals(WatchTimerActivity.class.getName(), started.getComponent().getClassName());
        assertFalse(CornerNotice.showing(CornerNotice.WATCH_TIMER));
    }

    @Test
    public void homeWithGlassOffIsDarkGlass() throws Exception {
        for (boolean glass : new boolean[]{true, false}) {
            context.getSharedPreferences("wallpaper_prefs", Context.MODE_PRIVATE).edit()
                    .putBoolean("glass_effects_enabled", glass).commit();
            ActivityController<HomeModesIntegrationTest.FocusReportingHome> c =
                    Robolectric.buildActivity(HomeModesIntegrationTest.FocusReportingHome.class).setup();
            opened.add(c);
            idleFor(1500);
            picture(c.get(), glass ? "family-05-home-glass-on" : "family-06-home-glass-off");
            if (!glass) {
                View nav = c.get().findViewById(R.id.navPill);
                assertTrue("the Home capsules are dark glass", nav.getBackground() instanceof DarkGlass);
                assertTrue("popups are dark glass too",
                        UniversalGlassMaterial.panel(c.get(), null, 2f, 20f, 0, 0) instanceof DarkGlass);
                ModernSettingsDialog.show(c.get());
                idleFor(900);
                android.app.Dialog settings = org.robolectric.shadows.ShadowDialog.getLatestDialog();
                assertNotNull(settings);
                View popup = settings.getWindow().getDecorView();
                if (popup.getWidth() > 0) {
                    // The popup over Home, as the TV shows it.
                    Bitmap screen = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
                    Canvas canvas = new Canvas(screen);
                    View decor = c.get().getWindow().getDecorView();
                    canvas.save();
                    canvas.scale(1920f / decor.getWidth(), 1080f / decor.getHeight());
                    decor.draw(canvas);
                    canvas.restore();
                    canvas.translate((1920 - popup.getWidth()) / 2f, (1080 - popup.getHeight()) / 2f);
                    popup.draw(canvas);
                    save(screen, "family-07-settings-glass-off");
                }
                settings.dismiss();
                idleFor(300);
            }
        }
    }

    @Test
    public void withTheHomeButtonOnRemindersNeedNoOtherPermission() throws Exception {
        ShadowSettings.setCanDrawOverlays(false);
        long soon = System.currentTimeMillis() + 5 * 60_000L;
        assertFalse("neither the permission nor the service", PrayerSoonReceiver.show(context, 4, soon));
        org.robolectric.android.controller.ServiceController<HomeKeyService> service =
                Robolectric.buildService(HomeKeyService.class).create();
        service.get().onServiceConnected();
        assertTrue(PrayerSoonReceiver.show(context, 4, soon));
        idleFor(400);
        assertTrue(CornerNotice.showing(CornerNotice.PRAYER_SOON));
        assertEquals("a window of the service's", android.view.WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                ((android.view.WindowManager.LayoutParams) CornerNotice.windowForTests().getLayoutParams()).type);
        member("Ibu Siti Aminah", Family.WOMAN, "Sehat selalu, Bu.");
        assertTrue("the birthday card too", Family.showIfDue(context));
        service.destroy();
        idleFor(300);
        assertEquals("its windows go with it", null, CornerNotice.windowForTests());
        assertFalse(BirthdayCard.showing());
        assertFalse("and it cannot show without either", PrayerSoonReceiver.show(context, 4, soon));
    }

    @Test
    public void theWiderFamilyHasItsOwnSubtabOnceItHasSomeone() throws Exception {
        ActivityController<HomeModesIntegrationTest.FocusReportingHome> c =
                Robolectric.buildActivity(HomeModesIntegrationTest.FocusReportingHome.class).setup();
        opened.add(c);
        idleFor(300);
        relative("Aisyah", "Anak ke-1", Family.WOMAN, 2012);
        relative("Siti Aminah", "Ibu", Family.WOMAN, 1988);
        relative("Ahmad", "Ayah", Family.MAN, 1985);
        android.widget.LinearLayout page = familyPage(c.get());
        assertEquals("only the household: no subtabs", null, page.findViewWithTag(FamilySettings.GROUP_TAB + 0));
        assertEquals("[Ahmad, Siti Aminah, Aisyah]", names(page).toString());
        familyPicture(page, "family-09-list-core");

        Family.Member grandpa = relative("Haji Hasan", "Kakek", Family.MAN, 1950);
        page = familyPage(c.get());
        View core = page.findViewWithTag(FamilySettings.GROUP_TAB + 0), wide = page.findViewWithTag(FamilySettings.GROUP_TAB + 1);
        assertNotNull(core);
        assertNotNull(wide);
        assertEquals("[Ahmad, Siti Aminah, Aisyah]", names(page).toString());
        wide.performClick();
        page = familyPage(c.get());
        assertEquals("[Haji Hasan]", names(page).toString());
        assertTrue(page.findViewWithTag(FamilySettings.GROUP_TAB + 1).isSelected());
        familyPicture(page, "family-10-list-wide");
        Family.remove(context, grandpa.id);
        page = familyPage(c.get());
        assertEquals("the last one gone, so is the subtab", null, page.findViewWithTag(FamilySettings.GROUP_TAB + 1));
        assertEquals("[Ahmad, Siti Aminah, Aisyah]", names(page).toString());
    }

    private Family.Member relative(String name, String relation, String gender, int year) throws Exception {
        Family.Member m = Family.parse(new JSONObject().put("name", name).put("relation", relation).put("gender", gender)
                .put("place", "Pagar Alam").put("year", year).put("month", 5).put("day", 17), Calendar.getInstance());
        assertTrue(Family.save(context, m));
        return m;
    }

    private static android.widget.LinearLayout familyPage(MainActivity home) {
        android.widget.LinearLayout page = new android.widget.LinearLayout(home);
        page.setOrientation(android.widget.LinearLayout.VERTICAL);
        FamilySettings.addRows(home, page, home.getResources().getDisplayMetrics().density,
                home.getResources().getFont(R.font.outfit), () -> { });
        return page;
    }

    /** Whoever the page lists, in its order. */
    private List<String> names(android.widget.LinearLayout page) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < page.getChildCount(); i++) {
            Object tag = page.getChildAt(i).getTag();
            if (tag instanceof String && ((String) tag).startsWith("family.member.")) {
                out.add(Family.get(context, ((String) tag).substring("family.member.".length())).name);
            }
        }
        return out;
    }

    private void familyPicture(android.widget.LinearLayout page, String name) throws Exception {
        float d = page.getResources().getDisplayMetrics().density;
        int w = Math.round(520 * d);
        page.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED);
        page.layout(0, 0, w, page.getMeasuredHeight());
        Bitmap screen = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(screen);
        canvas.drawColor(0xFF26323C);
        canvas.translate((1920 - w) / 2f, 40);
        page.draw(canvas);
        save(screen, name);
    }

    // ---- Helpers -------------------------------------------------------------------------------------------

    /** The card's window, laid out as a 1080p TV lays it out, once its photo is in. */
    private View openCard() throws Exception {
        assertTrue("the card is on screen", BirthdayCard.showing());
        for (int i = 0; i < 100 && !BirthdayCard.backdropReadyForTests(); i++) {
            Thread.sleep(20);
            shadowOf(Looper.getMainLooper()).idle();
        }
        idleFor(700);
        View card = BirthdayCard.windowForTests();
        assertNotNull(card);
        layOut(card);
        return card;
    }

    private static void layOut(View window) {
        window.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY));
        window.layout(0, 0, 1920, 1080);
    }

    private static String name(View card) {
        return ((TextView) card.findViewWithTag("birthday_name")).getText().toString();
    }

    private static void press(View window, int key) {
        window.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, key));
        window.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, key));
        idleFor(100);
    }

    private static void idleFor(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }

    private static void checkWords(View root) {
        List<TextView> texts = new ArrayList<>();
        collect(root, texts);
        Rect screen = new Rect(0, 0, root.getWidth(), root.getHeight());
        for (TextView t : texts) {
            if (t.getVisibility() != View.VISIBLE || t.getText().length() == 0) continue;
            Layout layout = t.getLayout();
            assertNotNull(layout);
            for (int i = 0; i < layout.getLineCount(); i++) {
                assertEquals("'" + t.getText() + "' is not cut short", 0, layout.getEllipsisCount(i));
            }
            assertTrue("'" + t.getText() + "' fits its box",
                    layout.getHeight() <= t.getHeight() - t.getPaddingTop() - t.getPaddingBottom() + 2);
            Rect r = new Rect(0, 0, t.getWidth(), t.getHeight());
            ((ViewGroup) root).offsetDescendantRectToMyCoords(t, r);
            assertTrue("'" + t.getText() + "' is on screen", screen.contains(r));
        }
    }

    private static void collect(View v, List<TextView> out) {
        if (v instanceof TextView) out.add((TextView) v);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collect(g.getChildAt(i), out);
        }
    }

    private static void picture(android.app.Activity a, String name) throws Exception {
        picture(a.getWindow().getDecorView(), name);
    }

    private static void picture(View decor, String name) throws Exception {
        Bitmap screen = Bitmap.createBitmap(decor.getWidth(), decor.getHeight(), Bitmap.Config.ARGB_8888);
        decor.draw(new Canvas(screen));
        save(screen, name);
    }

    /** The corner's window drawn where the TV puts it, over Home. */
    private void pictureCorner(String name) throws Exception {
        View window = CornerNotice.windowForTests();
        assertNotNull(window);
        int w = 1920, h = 1080;
        float d = context.getResources().getDisplayMetrics().density;
        if (window.getWidth() == 0) {
            // Laid out as its window would be.
            int width = Math.round(CornerNotice.ROOM_DP * d);
            window.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.AT_MOST));
            window.layout(0, 0, width, window.getMeasuredHeight());
        }
        Bitmap screen = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(screen);
        // Over Home as it is, so the picture shows the card clear of the Wi-Fi and mic capsules.
        assertNotNull("Home opened before the cards", homeForPictures);
        View decor = homeForPictures.getWindow().getDecorView();
        canvas.save();
        canvas.scale(w / (float) decor.getWidth(), h / (float) decor.getHeight());
        decor.draw(canvas);
        canvas.restore();
        float density = context.getResources().getDisplayMetrics().density;
        canvas.save();
        canvas.translate(w - Math.round(CornerNotice.RIGHT_DP * density) - window.getWidth(),
                Math.round((loweredForPicture ? CornerNotice.LOWERED_TOP_DP : CornerNotice.TOP_DP) * density));
        window.draw(canvas);
        canvas.restore();
        save(screen, name);
    }

    private static void save(Bitmap bitmap, String name) throws Exception {
        try (FileOutputStream out = new FileOutputStream(new File(PICTURES, name + ".png"))) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        bitmap.recycle();
    }
}
