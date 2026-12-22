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
        PICTURES.mkdirs();
    }

    @After
    public void close() {
        CornerNotice.clear();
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
        member("Ibu Siti Aminah", Family.WOMAN,
                "Semoga Ibu selalu sehat, panjang umur, dan bahagia bersama cucu-cucu. Kami sayang Ibu.");
        member("Bapak Ahmad", Family.MAN, null);
        BirthdayActivity a = open(new Intent(context, BirthdayActivity.class));
        assertEquals("Ibu Siti Aminah", name(a));
        picture(a, "family-01-birthday-woman");
        checkWords(a);
        View ok = a.getWindow().getDecorView().findFocus();
        assertNotNull("the remote starts on OK", ok);
        assertEquals("birthday_ok", ok.getTag());
        assertEquals(a.getString(R.string.birthday_next), ((TextView) ok).getText().toString());
        press(a, KeyEvent.KEYCODE_DPAD_LEFT);
        press(a, KeyEvent.KEYCODE_DPAD_UP);
        assertEquals("nothing else takes the cursor", "birthday_ok", a.getWindow().getDecorView().findFocus().getTag());
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertEquals("OK shows the next one", "Bapak Ahmad", name(a));
        TextView words = a.getWindow().getDecorView().findViewWithTag("birthday_message");
        assertEquals("no words written: the default wish", a.getString(R.string.birthday_default_message),
                words.getText().toString());
        picture(a, "family-02-birthday-man");
        checkWords(a);
        press(a, KeyEvent.KEYCODE_DPAD_CENTER);
        assertTrue("OK on the last one closes it", a.isFinishing());
    }

    @Test
    public void backClosesAndTheCardIsNotDueAgainUntilTheTvIsTurnedOn() throws Exception {
        member("Ibu Siti Aminah", Family.WOMAN, "Sehat selalu, Bu.");
        assertTrue(Family.showIfDue(context));
        Intent started = shadowOf(RuntimeEnvironment.getApplication()).getNextStartedActivity();
        assertNotNull(started);
        assertEquals(BirthdayActivity.class.getName(), started.getComponent().getClassName());
        assertFalse("shown once since the TV came on", Family.showIfDue(context));
        BirthdayActivity a = open(started);
        a.onBackPressed();
        assertTrue(a.isFinishing());
        Thread.sleep(5);
        Family.screenOn(context);
        assertNotNull("turned on again: shown again",
                shadowOf(RuntimeEnvironment.getApplication()).getNextStartedActivity());
    }

    @Test
    public void cornerCardsSitSideBySideAndLeaveAfterTenSeconds() throws Exception {
        ShadowSettings.setCanDrawOverlays(true);
        assertTrue(CornerNotice.show(context, CornerNotice.WATCH_TIMER, R.drawable.ic_timer,
                LocaleContext.wrap(context).getString(R.string.watch_timer_soon), "5 menit lagi · Batas harian"));
        idleFor(3000);
        assertTrue(PrayerSoonReceiver.show(context, 4, System.currentTimeMillis() + 5 * 60_000L));
        idleFor(400);
        View timer = CornerNotice.card(CornerNotice.WATCH_TIMER), prayer = CornerNotice.card(CornerNotice.PRAYER_SOON);
        assertNotNull(timer);
        assertNotNull(prayer);
        TextView title = prayer.findViewWithTag("corner_title");
        assertTrue("in the TV's language: " + title.getText(), title.getText().toString().contains("menit"));
        float density = context.getResources().getDisplayMetrics().density;
        assertEquals("the newest in the corner", 0f, prayer.getTranslationX(), 0.5f);
        assertEquals("the first slid left by a card and the gap", -(CornerNotice.CARD_DP + CornerNotice.EDGE_DP) * density,
                timer.getTranslationX(), 0.5f);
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
            }
        }
    }

    // ---- Helpers -------------------------------------------------------------------------------------------

    private BirthdayActivity open(Intent intent) throws Exception {
        ActivityController<BirthdayActivity> c = Robolectric.buildActivity(BirthdayActivity.class, intent).setup();
        opened.add(c);
        BirthdayActivity a = c.get();
        for (int i = 0; i < 100 && !a.backdropReady(); i++) {
            Thread.sleep(20);
            shadowOf(Looper.getMainLooper()).idle();
        }
        idleFor(600);
        return a;
    }

    private static String name(BirthdayActivity a) {
        return ((TextView) a.getWindow().getDecorView().findViewWithTag("birthday_name")).getText().toString();
    }

    private static void idleFor(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }

    private static void press(android.app.Activity a, int key) {
        boolean used = a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, key));
        a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, key));
        int direction = key == KeyEvent.KEYCODE_DPAD_UP ? View.FOCUS_UP : key == KeyEvent.KEYCODE_DPAD_DOWN ? View.FOCUS_DOWN
                : key == KeyEvent.KEYCODE_DPAD_LEFT ? View.FOCUS_LEFT : key == KeyEvent.KEYCODE_DPAD_RIGHT ? View.FOCUS_RIGHT : 0;
        View focused = a.getWindow().getDecorView().findFocus();
        if (!used && direction != 0 && focused != null) {
            View next = focused.focusSearch(direction);
            if (next != null && next != focused) next.requestFocus(direction);
        }
        idleFor(100);
    }

    private static void checkWords(android.app.Activity a) {
        List<TextView> texts = new ArrayList<>();
        collect(a.getWindow().getDecorView(), texts);
        View root = a.getWindow().getDecorView();
        Rect screen = new Rect(0, 0, root.getWidth(), root.getHeight());
        for (TextView t : texts) {
            if (!t.isShown() || t.getText().length() == 0) continue;
            Layout layout = t.getLayout();
            assertNotNull(layout);
            for (int i = 0; i < layout.getLineCount(); i++) {
                assertEquals("'" + t.getText() + "' is not cut short", 0, layout.getEllipsisCount(i));
            }
            assertTrue("'" + t.getText() + "' fits its box",
                    layout.getHeight() <= t.getHeight() - t.getPaddingTop() - t.getPaddingBottom() + 2);
            int[] at = new int[2];
            t.getLocationOnScreen(at);
            assertTrue("'" + t.getText() + "' is on screen",
                    screen.contains(new Rect(at[0], at[1], at[0] + t.getWidth(), at[1] + t.getHeight())));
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
        View decor = a.getWindow().getDecorView();
        Bitmap screen = Bitmap.createBitmap(decor.getWidth(), decor.getHeight(), Bitmap.Config.ARGB_8888);
        decor.draw(new Canvas(screen));
        save(screen, name);
    }

    /** The corner's window drawn where the TV puts it, over a photo standing in for a film. */
    private void pictureCorner(String name) throws Exception {
        View window = CornerNotice.windowForTests();
        assertNotNull(window);
        int w = 1920, h = 1080;
        float d = context.getResources().getDisplayMetrics().density;
        if (window.getWidth() == 0) {
            // Laid out as its window would be: two cards and the gap wide, as tall as a card.
            int width = Math.round((CornerNotice.CARD_DP * 2 + CornerNotice.EDGE_DP) * d);
            window.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.AT_MOST));
            window.layout(0, 0, width, window.getMeasuredHeight());
        }
        Bitmap screen = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(screen);
        try (java.io.InputStream in = context.getAssets().open("dempo-tebat-gheban.jpg")) {
            Bitmap photo = BitmapFactory.decodeStream(in);
            canvas.drawBitmap(photo, null, new Rect(0, 0, w, h), null);
        }
        float density = context.getResources().getDisplayMetrics().density;
        int edge = Math.round(CornerNotice.EDGE_DP * density);
        canvas.save();
        canvas.translate(w - edge - window.getWidth(), edge);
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
