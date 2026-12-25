package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, qualifiers = "w960dp-h540dp-land-xhdpi")
public class OnlineWallpapersTest {

    @Test
    public void prunesOldestImagesUntilAggregateByteBudgetIsMet() throws Exception {
        File dir = java.nio.file.Files.createTempDirectory("online-wallpaper-budget").toFile();
        File oldest = new File(dir, "oldest.jpg");
        File middle = new File(dir, "middle.jpg");
        File newest = new File(dir, "newest.jpg");
        try (FileOutputStream out = new FileOutputStream(oldest)) { out.write(new byte[4]); }
        try (FileOutputStream out = new FileOutputStream(middle)) { out.write(new byte[4]); }
        try (FileOutputStream out = new FileOutputStream(newest)) { out.write(new byte[4]); }
        java.nio.file.Files.write(new File(dir, "oldest.txt").toPath(), new byte[]{1});
        oldest.setLastModified(1_000L);
        middle.setLastModified(2_000L);
        newest.setLastModified(3_000L);

        OnlineWallpapers.pruneCache(dir, 10, 8L);

        assertTrue(!oldest.exists());
        assertTrue(!new File(dir, "oldest.txt").exists());
        assertTrue(middle.exists());
        assertTrue(newest.exists());
        assertEquals(8L, middle.length() + newest.length());

        middle.delete();
        newest.delete();
        dir.delete();
    }

    @Test
    public void pruneCacheHonorsFileCountAndAggregateBudgetsTogether() throws Exception {
        File dir = java.nio.file.Files.createTempDirectory("online-wallpaper-count").toFile();
        File a = new File(dir, "a.jpg");
        File b = new File(dir, "b.jpg");
        File c = new File(dir, "c.jpg");
        try (FileOutputStream out = new FileOutputStream(a)) { out.write(new byte[2]); }
        try (FileOutputStream out = new FileOutputStream(b)) { out.write(new byte[2]); }
        try (FileOutputStream out = new FileOutputStream(c)) { out.write(new byte[2]); }
        a.setLastModified(1_000L);
        b.setLastModified(2_000L);
        c.setLastModified(3_000L);

        OnlineWallpapers.pruneCache(dir, 2, 100L);

        assertTrue(!a.exists());
        assertTrue(b.exists());
        assertTrue(c.exists());
        b.delete();
        c.delete();
        dir.delete();
    }

    @Test
    public void describeReadsCompanionTextFile() throws Exception {
        File dir = File.createTempFile("online_test", "");
        dir.delete();
        dir.mkdirs();

        File jpg = new File(dir, "photo1.jpg");
        jpg.createNewFile();

        File txt = new File(dir, "photo1.txt");
        try (FileOutputStream os = new FileOutputStream(txt)) {
            os.write("Moody Alpine Mountains\nDark 4K Landscape\nUnsplash\n".getBytes(StandardCharsets.UTF_8));
        }

        String[] about = OnlineWallpapers.describe(jpg);
        assertNotNull(about);
        assertEquals(3, about.length);
        assertEquals("Moody Alpine Mountains", about[0]);
        assertEquals("Dark 4K Landscape", about[1]);
        assertEquals("Unsplash", about[2]);

        jpg.delete();
        txt.delete();
        dir.delete();
    }

    private static OnlineWallpapers.WallpaperItem[] catalog() throws Exception {
        java.lang.reflect.Field f = OnlineWallpapers.class.getDeclaredField("CURATED_CATALOG");
        f.setAccessible(true);
        return (OnlineWallpapers.WallpaperItem[]) f.get(null);
    }

    private static File download(android.content.Context context, String url, String note) throws Exception {
        java.lang.reflect.Method name = OnlineWallpapers.class.getDeclaredMethod("hashFilename", String.class);
        name.setAccessible(true);
        File dir = OnlineWallpapers.dir(context);
        dir.mkdirs();
        File jpg = new File(dir, name.invoke(null, url) + ".jpg");
        try (FileOutputStream os = new FileOutputStream(jpg)) { os.write(new byte[20_000]); }
        try (FileOutputStream os = new FileOutputStream(new File(dir, jpg.getName().replace(".jpg", ".txt")))) {
            os.write(note.getBytes(StandardCharsets.UTF_8));
        }
        return jpg;
    }

    @Test
    public void everyPhotoIsInOneCollectionWithWordsInBothLanguages() throws Exception {
        String[] collections = {"Natural", "Skyscraper", "Space", "Ocean", "Minimalist"};
        int[] sizes = {7, 5, 12, 4, 20}, found = new int[5];
        java.util.Set<String> urls = new java.util.HashSet<>(), titles = new java.util.HashSet<>();
        for (OnlineWallpapers.WallpaperItem item : catalog()) {
            org.junit.Assert.assertTrue("twice: " + item.url, urls.add(item.url));
            org.junit.Assert.assertTrue("twice: " + item.title, titles.add(item.title));
            org.junit.Assert.assertNotEquals(item.title, item.description);
            org.junit.Assert.assertFalse(item.description.isEmpty() || item.titleEn.isEmpty() || item.descriptionEn.isEmpty());
            int in = 0;
            for (int i = 0; i < collections.length; i++) {
                if (OnlineWallpapers.matchesCategory(item.category, collections[i])) { found[i]++; in++; }
            }
            assertEquals(item.title, 1, in);
        }
        org.junit.Assert.assertArrayEquals(sizes, found);
    }

    @Test
    public void aTvThatHasThePhotoGetsTheCorrectedWordsInItsLanguage() throws Exception {
        android.content.Context context = org.robolectric.RuntimeEnvironment.getApplication();
        OnlineWallpapers.WallpaperItem item = catalog()[0];
        File jpg = download(context, item.url, "Old Title\nOld words\nMinimalist_OLED");
        try {
            AppLanguage.setLanguage(context, AppLanguage.LANG_ID);
            org.junit.Assert.assertArrayEquals(new String[]{item.title, item.description, "Alam"},
                    OnlineWallpapers.describe(context, jpg));
            AppLanguage.setLanguage(context, AppLanguage.LANG_EN);
            assertEquals(item.titleEn, OnlineWallpapers.describe(context, jpg)[0]);
        } finally {
            AppLanguage.setLanguage(context, AppLanguage.LANG_ID);
        }
        assertEquals("its own collection, whatever the old note says",
                java.util.Collections.singletonList(jpg), OnlineWallpapers.listByCategory(context, "Natural"));
        assertEquals(0, OnlineWallpapers.listByCategory(context, "Minimalist").size());
        org.junit.Assert.assertTrue("the rest is still to be fetched", OnlineWallpapers.incomplete(context, "Natural"));
    }

    @Test
    public void aPhotoTakenOutOfACollectionLeavesTheTv() throws Exception {
        android.content.Context context = org.robolectric.RuntimeEnvironment.getApplication();
        File old = download(context, "https://example.com/controller.jpg", "Tokyo Cyberpunk Alley\nNeon\nCityscape");
        assertEquals(0, OnlineWallpapers.listByCategory(context, "Skyscraper").size());
        org.junit.Assert.assertFalse(old.exists());
    }

    @Test
    public void anUpdateTakesAwayWhatItLeftBehindAndNothingElse() throws Exception {
        android.content.Context context = org.robolectric.RuntimeEnvironment.getApplication();
        OnlineWallpapers.WallpaperItem item = catalog()[0];
        File kept = download(context, item.url, "a\nb\n" + item.category);
        File retired = download(context, "https://example.com/controller.jpg", "Tokyo\nNeon\nCityscape");
        File themes = new File(kept.getParentFile(), "my-photo.jpg");
        File apk = new File(context.getExternalCacheDir(), "dempo-home-update.apk");
        for (File f : new File[]{themes, apk}) java.nio.file.Files.write(f.toPath(), new byte[2_000]);

        assertTrue(Leftovers.tidy(context, false) == 2_000 && retired.exists());
        assertTrue(Leftovers.tidy(context, true) > 0);
        org.junit.Assert.assertFalse(retired.exists());
        org.junit.Assert.assertFalse(new File(retired.getPath().replace(".jpg", ".txt")).exists());
        org.junit.Assert.assertFalse(apk.exists());
        assertTrue(kept.exists() && themes.exists());
        themes.delete();
    }

    @Test
    public void aCompleteCollectionAsksForNothing() throws Exception {
        android.content.Context context = org.robolectric.RuntimeEnvironment.getApplication();
        for (OnlineWallpapers.WallpaperItem item : catalog()) {
            if ("Ocean".equals(item.category)) download(context, item.url, "a\nb\nOceans");
        }
        org.junit.Assert.assertFalse(OnlineWallpapers.incomplete(context, "Ocean"));
        assertEquals(4, OnlineWallpapers.listByCategory(context, "Ocean").size());
    }
}
