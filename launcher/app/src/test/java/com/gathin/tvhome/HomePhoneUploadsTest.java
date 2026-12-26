package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowInstrumentation;
import org.robolectric.shadows.ShadowNetworkCapabilities;
import org.robolectric.shadows.ShadowToast;
import org.robolectric.util.ReflectionHelpers;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;

/**
 * Photos and forms sent from the phone, and the user's own wallpapers: the "phone" here is a real connection to the
 * page the QR code points at, so each test covers the popup, the server behind it and what Home does with the result.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, qualifiers = "in-w960dp-h540dp-land-xhdpi")
public class HomePhoneUploadsTest {
    /** A plain 64 x 36 picture. */
    private static final byte[] PHOTO = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAEAAAAAkCAIAAAC2bqvFAAAAOklEQVR42u3PQQkAAAgEsItiNKMZ1Qw+hcEKLNXzWgQEBAQE"
            + "BAQEBAQEBAQEBAQEBAQEBAQEBAQEbhboSyCXnvMx4QAAAABJRU5ErkJggg==");

    private ActivityController<HomeModesIntegrationTest.FocusReportingHome> controller;
    private MainActivity home;

    @Before public void launchHome() {
        ShadowInstrumentation.getInstrumentation().setInTouchMode(false);
        controller = Robolectric.buildActivity(HomeModesIntegrationTest.FocusReportingHome.class).setup();
        home = controller.get();
        settle();
    }

    @After public void closeHome() {
        if (controller != null) controller.pause().stop().destroy();
    }

    // The QR popup and the server behind it

    @Test public void withoutTheHomeNetworkNothingOpens() {
        String profile = ProfileManager.getActiveProfile(home).id;
        Runnable[] openers = {home::showWallpaperUploadQrDialog, home::showStandbyUploadQrDialog,
                () -> home.showAvatarUploadQrDialog(profile, null), () -> home.showFamilyQrDialog(null, null),
                home::showSettingsBackupQrDialog};
        for (int i = 0; i < openers.length; i++) {
            ShadowToast.reset();
            openers[i].run();
            settle();
            assertEquals("opener " + i, home.getString(R.string.tv_network_required), ShadowToast.getTextOfLatestToast());
            assertNull("opener " + i, ShadowAlertDialog.getLatestAlertDialog());
        }
    }

    @Test public void eachQrOpensItsOwnPageAndClosingItStopsTheServer() throws Exception {
        connectToTheHomeNetwork();
        String profile = ProfileManager.getActiveProfile(home).id;
        Runnable[] openers = {home::showWallpaperUploadQrDialog, home::showStandbyUploadQrDialog,
                () -> home.showAvatarUploadQrDialog(profile, null), () -> home.showFamilyQrDialog(null, null),
                home::showSettingsBackupQrDialog};
        String[] pages = {"/wallpaper/", "/standby/", "/avatar/", "/keluarga/", "/backup/"};
        int[] titles = {R.string.wallpaper_qr_title, R.string.standby_qr_title, R.string.avatar_qr_title,
                R.string.family_qr_title_add, R.string.backup_qr_title};
        for (int i = 0; i < openers.length; i++) {
            openers[i].run();
            URI url = shownUrl();
            assertTrue(url.toString(), url.getPath().startsWith(pages[i]));
            assertNotNull(pages[i], text(decor(), home.getString(titles[i])));
            assertNotNull(pages[i], text(decor(), home.getString(R.string.qr_waiting_for_photo)));
            assertEquals(pages[i], 200, get(url));
            assertTrue(pages[i], overlayShowing());
            AlertDialog sheet = shown();
            decor().findViewWithTag("settings.primary").performClick();
            settle();
            assertFalse(pages[i], sheet.isShowing());
            assertFalse(pages[i], overlayShowing());
            assertClosed(url);
        }
    }

    @Test public void aSecondQrReplacesTheFirstAndKeepsRunning() throws Exception {
        connectToTheHomeNetwork();
        home.showWallpaperUploadQrDialog();
        AlertDialog first = shown();
        URI wallpaper = shownUrl();
        // Android reports the first popup's dismissal only after the second one is up.
        home.showStandbyUploadQrDialog();
        assertFalse(first.isShowing());
        URI standby = shownUrl();
        settle(1000);
        assertTrue(shown().isShowing());
        assertTrue(overlayShowing());
        assertEquals(200, get(standby));
        assertNotEquals("the first page is gone", 200,
                get(new URI("http://" + standby.getAuthority() + wallpaper.getPath())));
        // The words of the popup now showing still follow the upload.
        assertEquals(200, post(at(standby, "/standby/", "/standby-upload/"), "", PHOTO));
        await("the count", () -> text(decor(), home.getString(R.string.standby_photo_saved_count, 1)) != null);
    }

    @Test public void closingHomeStopsTheServer() throws Exception {
        connectToTheHomeNetwork();
        home.showWallpaperUploadQrDialog();
        URI url = shownUrl();
        assertEquals(200, get(url));
        controller.pause().stop().destroy();
        controller = null;
        assertClosed(url);
    }

    @Test public void backupAsksForTheParentsPinOnceThereIsOne() throws Exception {
        connectToTheHomeNetwork();
        ChildModeManager.setPin(home, "2468");
        home.showSettingsBackupQrDialog();
        assertTrue(shown().isShowing());
        assertNull("no page before the PIN", startingWith(decor(), "http://"));
        assertFalse(overlayShowing());
    }

    // What arrives from the phone

    @Test public void anUploadedWallpaperIsShownAndThePopupCloses() throws Exception {
        connectToTheHomeNetwork();
        prefs().edit().putBoolean("custom_single_mode", true).putString("custom_single_file", "old.png").commit();
        home.showWallpaperUploadQrDialog();
        URI url = shownUrl();
        AlertDialog sheet = shown();
        assertEquals(200, post(url, "/upload", PHOTO));
        await("the words", () -> text(decor(), home.getString(R.string.wallpaper_upload_success)) != null);
        assertNotNull(text(decor(), home.getString(R.string.wallpaper_active_file)));
        await("the photo in place of the code", () -> cropped(decor()) != null);
        assertEquals("Custom", prefs().getString("active_category", null));
        assertFalse("all own photos take turns", prefs().getBoolean("custom_single_mode", true));
        assertFalse(prefs().contains("custom_single_file"));
        assertEquals(1, home.uploadedWallpapers().length);
        assertEquals(Arrays.asList(home.uploadedWallpapers()), home.wallpapers);
        assertEquals(home.getString(R.string.wallpaper_uploaded_from_phone), ShadowToast.getTextOfLatestToast());
        settle(3500);
        assertFalse("closes by itself", sheet.isShowing());
        assertClosed(url);
    }

    @Test public void anUploadedStandbyPhotoJoinsThatCollectionOnly() throws Exception {
        connectToTheHomeNetwork();
        String category = home.getActiveWallpaperCategory();
        List<File> before = home.wallpapers;
        home.showStandbyUploadQrDialog();
        URI url = at(shownUrl(), "/standby/", "/standby-upload/");
        for (int count = 1; count <= 2; count++) {
            final int sent = count;
            assertEquals(200, post(url, "", PHOTO));
            await("photo " + sent,
                    () -> text(decor(), home.getString(R.string.standby_photo_saved_count, sent)) != null);
            assertNotNull(text(decor(), home.getString(R.string.standby_collection_count, sent,
                    StandbyPhotoStore.MAX_PHOTO_COUNT)));
            assertEquals(sent, StandbyPhotoStore.getPhotoCount(home));
        }
        assertTrue("stays open for the next one", shown().isShowing());
        assertEquals(category, home.getActiveWallpaperCategory());
        assertEquals(before, home.wallpapers);
        assertEquals(0, home.uploadedWallpapers().length);
    }

    @Test public void anUploadedProfilePhotoReplacesTheOldOne() throws Exception {
        connectToTheHomeNetwork();
        String profile = ProfileManager.getActiveProfile(home).id;
        int[] told = {0};
        home.showAvatarUploadQrDialog(profile, () -> told[0]++);
        URI url = shownUrl();
        assertEquals(200, post(at(url, "/avatar/", "/avatar-upload/"), "", PHOTO));
        await("the words", () -> text(decor(), home.getString(R.string.avatar_photo_updated)) != null);
        assertNotNull(text(decor(), home.getString(R.string.avatar_photo_saved)));
        assertEquals("the caller hears of it once", 1, told[0]);
        String saved = ProfileManager.getActiveProfile(home).customAvatarPath;
        assertNotNull(saved);
        assertTrue(new File(saved).isFile());
    }

    @Test public void aFamilyMemberFromThePhoneIsSaved() throws Exception {
        connectToTheHomeNetwork();
        int[] told = {0};
        home.showFamilyQrDialog(null, () -> told[0]++);
        URI url = shownUrl();
        JSONObject siti = new JSONObject().put("name", "Siti").put("relation", "Nenek").put("gender", Family.WOMAN)
                .put("place", "Pagar Alam").put("year", 1963).put("month", 5).put("day", 17);
        assertEquals(200, post(at(url, "/keluarga/", "/keluarga-save/"), "",
                siti.toString().getBytes(StandardCharsets.UTF_8)));
        await("the words", () -> text(decor(), home.getString(R.string.family_saved_tv, "Siti")) != null);
        assertEquals("the caller hears of it once", 1, told[0]);
        assertTrue("stays open for the next one", shown().isShowing());
    }

    @Test public void thePhoneChoosesAndDeletesOwnWallpapers() throws Exception {
        connectToTheHomeNetwork();
        File older = photo("older.png", 1), newer = photo("newer.png", 2);
        home.showWallpaperUploadQrDialog();
        URI url = shownUrl();

        assertEquals(200, post(url, "/api/select?file=older.png", new byte[0]));
        await("pinned", () -> prefs().getBoolean("custom_single_mode", false));
        assertPinned(older);

        assertEquals(200, post(url, "/api/slideshow", new byte[0]));
        await("taking turns", () -> !prefs().getBoolean("custom_single_mode", true));
        assertTakingTurns(newer, older);

        assertEquals(200, post(url, "/api/select?file=newer.png", new byte[0]));
        await("pinned", () -> prefs().getBoolean("custom_single_mode", false));
        assertEquals(200, post(url, "/api/delete?file=newer.png", new byte[0]));
        await("deleted", () -> !prefs().getBoolean("custom_single_mode", true));
        assertTakingTurns(older);
        assertEquals(home.getString(R.string.wallpaper_deleted_remaining, 1), ShadowToast.getTextOfLatestToast());

        assertEquals(200, post(url, "/api/clear", new byte[0]));
        await("cleared", () -> "Natural".equals(prefs().getString("active_category", null)));
        assertFalse(older.exists());
    }

    @Test public void deletingAPhotoLeavesAnotherCollectionAlone() throws Exception {
        connectToTheHomeNetwork();
        photo("older.png", 1);
        photo("newer.png", 2);
        String category = home.getActiveWallpaperCategory();
        List<File> before = home.wallpapers;
        home.showWallpaperUploadQrDialog();
        URI url = shownUrl();
        ShadowToast.reset();
        assertEquals(200, post(url, "/api/delete?file=newer.png", new byte[0]));
        await("said so", () -> home.getString(R.string.wallpaper_removed_storage)
                .equals(ShadowToast.getTextOfLatestToast()));
        assertEquals(category, home.getActiveWallpaperCategory());
        assertEquals(before, home.wallpapers);
    }

    // The list of own wallpapers on the TV

    @Test public void withNoPhotosTheListOnlyOffersToUpload() throws Exception {
        connectToTheHomeNetwork();
        home.showCustomWallpaperManagerDialog(false);
        assertNotNull(text(decor(), home.getString(R.string.wallpaper_manage_empty)));
        assertNull(decor().findViewWithTag("photos.slideshow"));
        assertNull(decor().findViewWithTag("photos.delete-all"));
        AlertDialog list = shown();
        click("photos.upload");
        assertFalse(list.isShowing());
        assertTrue(shownUrl().getPath().startsWith("/wallpaper/"));
    }

    @Test public void pinAndSlideshowFromTheList() throws Exception {
        File older = photo("older.png", 1), newer = photo("newer.png", 2);
        home.showCustomWallpaperManagerDialog(false);
        click("photos.file.older.png");
        click("photo.pin");
        assertPinned(older);
        assertEquals(home.getString(R.string.wallpaper_pinned), ShadowToast.getTextOfLatestToast());

        home.showCustomWallpaperManagerDialog(false);
        assertNotNull("the pinned one says so", text(decor().findViewWithTag("photos.file.older.png"),
                home.getString(R.string.wallpaper_pinned_label)));
        assertNull(text(decor().findViewWithTag("photos.file.newer.png"), home.getString(R.string.wallpaper_pinned_label)));
        click("photos.slideshow");
        assertTakingTurns(newer, older);
        assertEquals(home.getString(R.string.wallpaper_shuffle_enabled, 2), ShadowToast.getTextOfLatestToast());
    }

    @Test public void deletingOnePhotoAsksFirst() throws Exception {
        File older = photo("older.png", 1), newer = photo("newer.png", 2);
        home.showCustomWallpaperManagerDialog(false);
        click("photos.slideshow");
        home.showCustomWallpaperManagerDialog(false);
        click("photos.file.newer.png");
        click("photo.delete");
        click("settings.cancel");
        assertTrue("Cancel keeps it", newer.exists());

        home.showCustomWallpaperManagerDialog(false);
        click("photos.file.newer.png");
        click("photo.delete");
        click("settings.primary");
        assertFalse(newer.exists());
        assertTakingTurns(older);
        assertNotNull("back to the list", decor().findViewWithTag("photos.file.older.png"));
        assertNull(decor().findViewWithTag("photos.file.newer.png"));
    }

    @Test public void keepingOnlyOnePhotoDeletesTheOthers() throws Exception {
        File older = photo("older.png", 1), newer = photo("newer.png", 2);
        home.showCustomWallpaperManagerDialog(false);
        click("photos.file.older.png");
        click("photo.keep-only");
        click("settings.primary");
        assertFalse(newer.exists());
        assertTrue(older.exists());
        assertPinned(older);
        assertEquals(home.getString(R.string.wallpaper_other_deleted), ShadowToast.getTextOfLatestToast());
    }

    @Test public void deletingAllGoesBackToTheOnlinePhotos() throws Exception {
        File older = photo("older.png", 1), newer = photo("newer.png", 2);
        home.showCustomWallpaperManagerDialog(false);
        click("photos.slideshow");
        home.showCustomWallpaperManagerDialog(false);
        click("photos.delete-all");
        click("settings.primary");
        assertFalse(older.exists());
        assertFalse(newer.exists());
        assertEquals("Natural", prefs().getString("active_category", null));
        assertFalse(prefs().getBoolean("custom_single_mode", true));
    }

    @Test public void aPhotoThatCannotBeDeletedStaysAndIsReported() throws Exception {
        File older = photo("older.png", 1);
        File stuck = photo("stuck.png", 2);
        // A folder with something in it is the one "file" that never deletes, on any machine.
        assertTrue(stuck.delete() && stuck.mkdir() && new File(stuck, "inside").createNewFile());
        prefs().edit().putString("active_category", "Custom").putBoolean("custom_single_mode", true)
                .putString("custom_single_file", "older.png").commit();
        home.showCustomWallpaperManagerDialog(false);
        click("photos.delete-all");
        click("settings.primary");
        assertFalse(older.exists());
        assertTrue(stuck.exists());
        assertEquals("Custom", prefs().getString("active_category", null));
        assertTakingTurns(stuck);
        assertEquals(home.getString(R.string.wallpaper_delete_failed), ShadowToast.getTextOfLatestToast());
    }

    private void assertPinned(File file) {
        assertEquals("Custom", prefs().getString("active_category", null));
        assertTrue(prefs().getBoolean("custom_single_mode", false));
        assertEquals(file.getName(), prefs().getString("custom_single_file", null));
        assertEquals(Collections.singletonList(file), home.wallpapers);
    }

    private void assertTakingTurns(File... newestFirst) {
        assertEquals("Custom", prefs().getString("active_category", null));
        assertFalse(prefs().getBoolean("custom_single_mode", true));
        assertFalse(prefs().contains("custom_single_file"));
        assertEquals(Arrays.asList(newestFirst), home.wallpapers);
    }

    private SharedPreferences prefs() {
        return home.getSharedPreferences("wallpaper_prefs", Context.MODE_PRIVATE);
    }

    /** One of the user's own photos; a higher {@code age} is a later one. */
    private File photo(String name, int age) throws Exception {
        File folder = new File(home.getFilesDir(), "custom_wallpapers");
        assertTrue(folder.isDirectory() || folder.mkdirs());
        File file = new File(folder, name);
        Files.write(file.toPath(), PHOTO);
        assertTrue(file.setLastModified(1_700_000_000_000L + age * 60_000L));
        return file;
    }

    private boolean overlayShowing() {
        return ReflectionHelpers.callInstanceMethod(MainActivity.class, home, "isInternalMoveOverlayShowing");
    }

    /** The TV is on Wi-Fi with this machine's own address, so the pages can really be opened. */
    private void connectToTheHomeNetwork() throws Exception {
        InetAddress own = null;
        for (NetworkInterface card : Collections.list(NetworkInterface.getNetworkInterfaces())) {
            for (InetAddress address : Collections.list(card.getInetAddresses())) {
                if (own == null && card.isUp() && address instanceof Inet4Address
                        && LocalNetworkAddress.isUsableLanIpv4(address, 24)) own = address;
            }
        }
        assertNotNull("this machine needs a network address", own);
        ConnectivityManager manager = home.getSystemService(ConnectivityManager.class);
        Network active = manager.getActiveNetwork();
        assertNotNull(active);
        NetworkCapabilities wifi = ShadowNetworkCapabilities.newInstance();
        Shadows.shadowOf(wifi).addTransportType(NetworkCapabilities.TRANSPORT_WIFI);
        LinkProperties properties = new LinkProperties();
        properties.setLinkAddresses(Collections.singletonList(ReflectionHelpers.callConstructor(LinkAddress.class,
                ReflectionHelpers.ClassParameter.from(InetAddress.class, own),
                ReflectionHelpers.ClassParameter.from(int.class, 24))));
        Shadows.shadowOf(manager).setNetworkCapabilities(active, wifi);
        Shadows.shadowOf(manager).setLinkProperties(active, properties);
        assertEquals(own.getHostAddress(), LocalNetworkAddress.getActiveLanIpv4(home));
    }

    /** Where that page sends what the user filled in. */
    private static URI at(URI page, String path, String sendPath) throws Exception {
        return new URI("http://" + page.getAuthority() + page.getPath().replace(path, sendPath));
    }

    private static int get(URI url) throws Exception {
        return send("GET", url, url.getPath(), new byte[0]);
    }

    private static int post(URI url, String more, byte[] body) throws Exception {
        return send("POST", url, url.getPath() + more, body);
    }

    /** The answer's status; a plain socket, so no proxy setting comes between. */
    private static int send(String method, URI url, String path, byte[] body) throws Exception {
        try (Socket phone = new Socket()) {
            phone.connect(new InetSocketAddress(url.getHost(), url.getPort()), 5000);
            phone.setSoTimeout(10_000);
            ByteArrayOutputStream request = new ByteArrayOutputStream();
            request.write((method + " " + path + " HTTP/1.1\r\nHost: " + url.getAuthority() + "\r\n"
                    + ("POST".equals(method) ? "Content-Length: " + body.length + "\r\n" : "")
                    + "Connection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            request.write(body);
            phone.getOutputStream().write(request.toByteArray());
            phone.getOutputStream().flush();
            ByteArrayOutputStream answer = new ByteArrayOutputStream();
            InputStream in = phone.getInputStream();
            byte[] buffer = new byte[8192];
            for (int read; (read = in.read(buffer)) > 0; ) answer.write(buffer, 0, read);
            String[] status = answer.toString("UTF-8").split(" ", 3);
            assertTrue(method + " " + path + " got no answer", status.length == 3);
            return Integer.parseInt(status[1]);
        }
    }

    /**
     * The server stops for good. The system frees the port only once the thread waiting on it has woken up, a moment
     * after the server is closed, so one connection may still get through: asked again until refused.
     */
    private static void assertClosed(URI url) throws Exception {
        for (int i = 0; i < 100; i++) {
            try (Socket phone = new Socket()) {
                phone.connect(new InetSocketAddress(url.getHost(), url.getPort()), 2000);
            } catch (IOException refused) {
                return;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("still open: " + url);
    }

    /** Work done on the server's or the decoder's thread reaches the screen a moment later. */
    private static void await(String what, Callable<Boolean> done) throws Exception {
        for (int i = 0; i < 200; i++) {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            if (done.call()) return;
            Thread.sleep(50);
        }
        throw new AssertionError("never happened: " + what);
    }

    private static void click(String tag) {
        View row = decor().findViewWithTag(tag);
        assertNotNull("no " + tag, row);
        assertTrue(tag, row.performClick());
        settle();
    }

    private static URI shownUrl() throws Exception {
        settle();
        TextView line = startingWith(decor(), "http://");
        assertNotNull("no address in the popup", line);
        return new URI(line.getText().toString());
    }

    private static AlertDialog shown() {
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(dialog);
        return dialog;
    }

    private static View decor() {
        return shown().getWindow().getDecorView();
    }

    private static TextView startingWith(View view, String wanted) {
        if (view instanceof TextView && ((TextView) view).getText().toString().startsWith(wanted)) return (TextView) view;
        for (int i = 0; view instanceof ViewGroup && i < ((ViewGroup) view).getChildCount(); i++) {
            TextView found = startingWith(((ViewGroup) view).getChildAt(i), wanted);
            if (found != null) return found;
        }
        return null;
    }

    private static TextView text(View view, String wanted) {
        if (view instanceof TextView && wanted.contentEquals(((TextView) view).getText())) return (TextView) view;
        for (int i = 0; view instanceof ViewGroup && i < ((ViewGroup) view).getChildCount(); i++) {
            TextView found = text(((ViewGroup) view).getChildAt(i), wanted);
            if (found != null) return found;
        }
        return null;
    }

    private static View cropped(View view) {
        if (view instanceof ImageView && ((ImageView) view).getScaleType() == ImageView.ScaleType.CENTER_CROP) return view;
        for (int i = 0; view instanceof ViewGroup && i < ((ViewGroup) view).getChildCount(); i++) {
            View found = cropped(((ViewGroup) view).getChildAt(i));
            if (found != null) return found;
        }
        return null;
    }

    private static void settle() {
        settle(300);
    }

    private static void settle(long ms) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }
}
