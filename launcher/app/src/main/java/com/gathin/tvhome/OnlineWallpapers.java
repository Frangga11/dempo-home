package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The wallpaper collections: 3840x2160 photos fetched from Unsplash and Pexels (or a theme's feed).
 * Caches wallpapers locally for instant loading and offline resilience.
 */
final class OnlineWallpapers {
    private static final String TAG = "TvHome.Online";
    static final String DIR = "online-wallpapers";
    private static final String PREFS_NAME = "online_wallpapers";
    private static final String PREF_LAST_SYNC = "last_sync_time";
    private static final long REFRESH_INTERVAL_MS = 6L * 60 * 60 * 1000; // 6 hours
    private static final int MAX_CACHE_FILES = 150;
    // Bound total on-disk cache as well as file count: 150 x 25 MB could otherwise approach 3.75 GB.
    static final long MAX_CACHE_BYTES = 512L * 1024L * 1024L;
    private static final int MAX_IMAGE_BYTES = 25 * 1024 * 1024; // 25 MB limit per 4K/8K image

    /** Anything smaller is an error page, not a photo. */
    private static final int MIN_IMAGE_BYTES = 10_000;

    static class WallpaperItem {
        final String url;
        final String title;
        final String description;
        final String titleEn;
        final String descriptionEn;
        final String category;

        /** A feed's picture: one language. */
        WallpaperItem(String url, String title, String description, String category) {
            this(url, title, description, title, description, category);
        }

        WallpaperItem(String url, String title, String description, String titleEn, String descriptionEn,
                String category) {
            this.titleEn = titleEn;
            this.descriptionEn = descriptionEn;
            this.url = url;
            this.title = title;
            this.description = description;
            this.category = category;
        }
    }

    /** The collections of Settings > Wallpaper: every photo was looked at, and its title says what is in it. */
    private static final WallpaperItem[] CURATED_CATALOG = new WallpaperItem[]{
            // Alam
            new WallpaperItem("https://images.unsplash.com/photo-1519681393784-d120267933ba?auto=format&fit=crop&w=3840&h=2160&q=80",
                    "Bima Sakti di Atas Gunung Salju", "Langit penuh bintang membentang di atas puncak bersalju dan hutan pinus.",
                    "Milky Way over Snowy Peaks", "A sky full of stars above snowy peaks and pine forest.", "Nature"),
            new WallpaperItem("https://images.unsplash.com/photo-1531366936337-7c912a4589a7?auto=format&fit=crop&w=3840&h=2160&q=80",
                    "Aurora di Padang Salju", "Cahaya hijau dan ungu menari di atas hamparan salju.",
                    "Aurora over the Snow", "Green and purple light dancing over a field of snow.", "Nature"),
            new WallpaperItem("https://images.unsplash.com/photo-1598644656788-c77be17dfc56?auto=format&fit=crop&w=3840&h=2160&q=80",
                    "Bintang di Atas Pinus", "Siluet pohon pinus berdiri di bawah langit biru bertabur bintang.",
                    "Stars over the Pines", "Pine silhouettes under a blue sky scattered with stars.", "Nature"),
            new WallpaperItem("https://images.unsplash.com/photo-1448375240586-882707db888b?auto=format&fit=crop&w=3840&h=2160&q=80",
                    "Hutan Berkabut", "Cahaya pagi menembus kabut di sela pepohonan.",
                    "Misty Forest", "Morning light coming through the mist between the trees.", "Nature"),
            new WallpaperItem("https://images.unsplash.com/photo-1470071459604-3b5ec3a7fe05?auto=format&fit=crop&w=3840&h=2160&q=80",
                    "Fajar di Perbukitan Hijau", "Awan rendah melintasi bukit saat matahari mulai terbit.",
                    "Dawn on the Green Hills", "Low clouds crossing the hills as the sun comes up.", "Nature"),
            new WallpaperItem("https://images.pexels.com/photos/3408744/pexels-photo-3408744.jpeg?auto=compress&cs=tinysrgb&w=3840&h=2160",
                    "Aurora di Tepi Laut", "Aurora hijau di atas gunung bersalju dan pantai yang sunyi.",
                    "Aurora by the Sea", "A green aurora above snowy mountains and a quiet shore.", "Nature"),
            new WallpaperItem("https://images.unsplash.com/photo-1508739773434-c26b3d09e071?auto=format&fit=crop&w=3840&h=2160&q=80",
                    "Gunung Batu Saat Senja", "Cahaya terakhir hari itu menyentuh tebing dan lerengnya.",
                    "Rocky Peak at Dusk", "The last light of the day on the cliffs and slopes.", "Nature"),
            // Kota
            new WallpaperItem("https://images.unsplash.com/photo-1599939571322-792a326991f2?auto=format&fit=crop&w=3840&h=2160&q=80",
                    "Purnama di Atas Kota", "Bulan purnama dan sekawanan burung di atas gedung yang mulai menyala.",
                    "Full Moon over the City", "A full moon and a flock of birds above the lights of the city.", "City"),
            new WallpaperItem("https://images.pexels.com/photos/374870/pexels-photo-374870.jpeg?auto=compress&cs=tinysrgb&w=3840&h=2160",
                    "Toronto Menjelang Malam", "Menara CN menjulang di antara gedung saat lampu kota mulai menyala.",
                    "Toronto at Nightfall", "The CN Tower above the skyline as the city lights come on.", "City"),
            new WallpaperItem("https://images.unsplash.com/photo-1514565131-fce0801e5785?auto=format&fit=crop&w=3840&h=2160&q=80",
                    "Manhattan Saat Senja", "Bulan muncul di atas deretan gedung di tepi sungai.",
                    "Manhattan at Dusk", "The moon above the towers along the river.", "City"),
            new WallpaperItem("https://images.unsplash.com/photo-1500632907344-a073709b2448?auto=format&fit=crop&w=3840&h=2160&q=80",
                    "Jembatan Brooklyn di Malam Hari", "Lampu jembatan dan gedung memantul di permukaan air.",
                    "Brooklyn Bridge at Night", "The lights of the bridge and the towers on the water.", "City"),
            new WallpaperItem("https://images.pexels.com/photos/169647/pexels-photo-169647.jpeg?auto=compress&cs=tinysrgb&w=3840&h=2160",
                    "Shanghai di Malam Hari", "Menara pencakar langit menyala di bawah langit ungu.",
                    "Shanghai at Night", "Bright skyscrapers under a purple sky.", "City"),
            // Luar angkasa
            new WallpaperItem("https://images.unsplash.com/photo-1451187580459-43490279c0fa?auto=format&fit=crop&w=3840&h=2160&q=80",
                    "Bumi di Malam Hari", "Lampu kota tampak seperti jaring cahaya dari orbit.",
                    "Earth at Night", "City lights seen from orbit, like a web of light.", "Space"),
            new WallpaperItem("https://images.unsplash.com/photo-1506703719100-a0f3a48c0f86?auto=format&fit=crop&w=3840&h=2160&q=80",
                    "Galaksi Andromeda", "Galaksi besar terdekat dari Bima Sakti.",
                    "Andromeda Galaxy", "The nearest large galaxy to the Milky Way.", "Space"),
            new WallpaperItem("https://images.unsplash.com/photo-1446776811953-b23d57bd21aa?auto=format&fit=crop&w=3840&h=2160&q=80",
                    "Bumi dari Orbit", "Awan dan lautan dilihat dari wahana di luar angkasa.",
                    "Earth from Orbit", "Clouds and ocean seen from a spacecraft.", "Space"),
            new WallpaperItem("https://images.unsplash.com/photo-1419242902214-272b3f66ee7a?auto=format&fit=crop&w=3840&h=2160&q=80",
                    "Langit Malam Ungu", "Bintang bermunculan di atas siluet pegunungan.",
                    "Purple Night Sky", "Stars coming out above the outline of the mountains.", "Space"),
            new WallpaperItem("https://images.unsplash.com/photo-1736590559824-17b0962c94c1?auto=format&fit=crop&w=3840&h=2160&q=80",
                    "Tebing Kosmik Carina", "Gas dan debu tempat bintang-bintang baru lahir.",
                    "Cosmic Cliffs of Carina", "Gas and dust where new stars are born.", "Space"),
            new WallpaperItem("https://images.unsplash.com/photo-1708112292872-fd5612affa79?auto=format&fit=crop&w=3840&h=2160&q=80",
                    "Pilar Penciptaan", "Menara gas dan debu di Nebula Elang.",
                    "Pillars of Creation", "Towers of gas and dust in the Eagle Nebula.", "Space"),
            new WallpaperItem("https://images.unsplash.com/photo-1778336110797-0deff0dd4b39?auto=format&fit=crop&w=3840&h=2160&q=80",
                    "Nebula Mawar", "Awan gas merah yang bentuknya menyerupai mawar.",
                    "Rosette Nebula", "A red cloud of gas shaped like a rose.", "Space"),
            new WallpaperItem("https://images.unsplash.com/photo-1717705422478-0b42e89e06b7?auto=format&fit=crop&w=3840&h=2160&q=80",
                    "Nebula Kepala Kuda", "Awan debu gelap berbentuk kepala kuda di rasi Orion.",
                    "Horsehead Nebula", "A dark cloud of dust shaped like a horse's head, in Orion.", "Space"),
            new WallpaperItem("https://images.unsplash.com/photo-1502134249126-9f3755a50d78?auto=format&fit=crop&w=3840&h=2160&q=80",
                    "Jantung Bima Sakti", "Bagian paling terang dari galaksi tempat kita tinggal.",
                    "Heart of the Milky Way", "The brightest part of the galaxy we live in.", "Space"),
            new WallpaperItem("https://images.unsplash.com/photo-1639921884918-8d28ab2e39a4?auto=format&fit=crop&w=3840&h=2160&q=80",
                    "Neptunus", "Planet terjauh dari Matahari, dalam gambar komputer.",
                    "Neptune", "The planet farthest from the Sun, in a computer image.", "Space"),
            new WallpaperItem("https://images.unsplash.com/photo-1534996858221-380b92700493?auto=format&fit=crop&w=3840&h=2160&q=80",
                    "Tepi Atmosfer Bumi", "Lapisan biru tipis yang memisahkan Bumi dari gelapnya angkasa.",
                    "Edge of the Atmosphere", "The thin blue layer between Earth and the dark of space.", "Space"),
            new WallpaperItem("https://images.unsplash.com/photo-1777047023579-5007a6d402bc?auto=format&fit=crop&w=3840&h=2160&q=80",
                    "Bumi Sabit", "Hanya tepi Bumi yang terkena cahaya Matahari.",
                    "Crescent Earth", "Only the edge of the Earth lit by the Sun.", "Space"),
            // Laut
            new WallpaperItem("https://images.unsplash.com/photo-1544551763-46a013bb70d5?auto=format&fit=crop&w=3840&h=2160&q=80",
                    "Penyelam dan Ikan Kuning", "Kawanan ikan kuning berenang di dekat terumbu karang.",
                    "Divers and Yellow Fish", "A school of yellow fish beside the reef.", "Ocean"),
            new WallpaperItem("https://images.unsplash.com/photo-1507525428034-b723cf961d3e?auto=format&fit=crop&w=3840&h=2160&q=80",
                    "Matahari Rendah di Pantai", "Ombak kecil menyentuh pasir di bawah langit yang hangat.",
                    "Low Sun on the Beach", "Small waves on the sand under a warm sky.", "Ocean"),
            new WallpaperItem("https://images.unsplash.com/photo-1637308106210-e42d5b322c9c?auto=format&fit=crop&w=3840&h=2160&q=80",
                    "Penyu di Tengah Kawanan Ikan", "Seekor penyu berenang tenang di antara ratusan ikan.",
                    "Turtle among the Fish", "A sea turtle swimming calmly among hundreds of fish.", "Ocean"),
            new WallpaperItem("https://images.pexels.com/photos/1295138/pexels-photo-1295138.jpeg?auto=compress&cs=tinysrgb&w=3840&h=2160",
                    "Gulungan Ombak", "Ombak hijau toska melengkung sebelum pecah.",
                    "Rolling Wave", "A turquoise wave curling before it breaks.", "Ocean"),
            // Minimalis gelap
            new WallpaperItem("https://images.unsplash.com/photo-1484950763426-56b5bf172dbb?auto=format&fit=crop&w=3840&h=2160&q=80",
                    "Siluet Mobil di Bawah Bintang", "Seseorang berdiri di atas mobil, memandang langit malam.",
                    "Silhouette under the Stars", "Someone standing on a car, looking at the night sky.", "Minimalist"),
            new WallpaperItem("https://images.unsplash.com/photo-1533134486753-c833f0ed4866?auto=format&fit=crop&w=3840&h=2160&q=80",
                    "Gelombang Pasir Hitam", "Alur halus yang dibentuk angin di pasir gelap.",
                    "Black Sand Ripples", "Fine lines drawn by the wind on dark sand.", "Minimalist"),
            new WallpaperItem("https://images.unsplash.com/photo-1762417108293-91614140073a?auto=format&fit=crop&w=3840&h=2160&q=80",
                    "Tekstur Silinder Hitam", "Deretan silinder hitam dengan tinggi berbeda.",
                    "Black Cylinders", "Rows of black cylinders of different heights.", "Minimalist"),
            new WallpaperItem("https://images.unsplash.com/photo-1507752533523-5186b0bc4c43?auto=format&fit=crop&w=3840&h=2160&q=80",
                    "Kota di Senja Merah", "Siluet gedung dan pantulan lampu di bawah langit merah gelap.",
                    "City in a Red Dusk", "Towers and reflected lights under a dark red sky.", "Minimalist"),
            new WallpaperItem("https://images.unsplash.com/photo-1470813740244-df37b8c1edcb?auto=format&fit=crop&w=3840&h=2160&q=80",
                    "Bintang dari Dalam Ngarai", "Langit berbintang di antara dinding batu yang melengkung.",
                    "Stars from the Canyon", "A starry sky between curved walls of rock.", "Minimalist"),
            new WallpaperItem("https://images.unsplash.com/photo-1509023464722-18d996393ca8?auto=format&fit=crop&w=3840&h=2160&q=80",
                    "Gunung Fuji dan Danau", "Puncak bersalju di atas danau yang tenang menjelang malam.",
                    "Mount Fuji and the Lake", "A snowy peak above a calm lake at nightfall.", "Minimalist"),
            new WallpaperItem("https://images.unsplash.com/photo-1491466424936-e304919aada7?auto=format&fit=crop&w=3840&h=2160&q=80",
                    "Lembah Salju di Malam Hari", "Satu cahaya kecil di antara tebing bersalju.",
                    "Snowy Valley at Night", "One small light between snowy cliffs.", "Minimalist"),
            new WallpaperItem("https://images.unsplash.com/photo-1622737133809-d95047b9e673?auto=format&fit=crop&w=3840&h=2160&q=80",
                    "Kubus dalam Cahaya Redup", "Kubus melayang dengan cahaya jingga yang lembut.",
                    "Cubes in Low Light", "Floating cubes in a soft orange light.", "Minimalist"),
            new WallpaperItem("https://images.unsplash.com/photo-1693648793394-0b76b7eb042e?auto=format&fit=crop&w=3840&h=2160&q=80",
                    "Lekuk Hitam Mengilap", "Lengkungan hitam yang memantulkan sedikit cahaya.",
                    "Glossy Black Curves", "Black curves catching a little light.", "Minimalist"),
            new WallpaperItem("https://images.unsplash.com/photo-1532024802178-20dbc87a312a?auto=format&fit=crop&w=3840&h=2160&q=80",
                    "Pakis dalam Gelap", "Daun pakis muncul samar dari bayangan.",
                    "Fern in the Dark", "Fern leaves showing faintly from the shadow.", "Minimalist"),
            new WallpaperItem("https://images.unsplash.com/photo-1507499739999-097706ad8914?auto=format&fit=crop&w=3840&h=2160&q=80",
                    "Bulan di Langit Senja", "Bulan yang tenang di langit biru kehijauan.",
                    "Moon in the Evening Sky", "A quiet moon in a blue-green sky.", "Minimalist"),
            new WallpaperItem("https://images.unsplash.com/photo-1534447677768-be436bb09401?auto=format&fit=crop&w=3840&h=2160&q=80",
                    "Perahu di Bawah Bintang", "Perahu layar kecil di laut yang memantulkan langit.",
                    "Boat under the Stars", "A small sailing boat on a sea that mirrors the sky.", "Minimalist"),
            new WallpaperItem("https://images.unsplash.com/photo-1518770660439-4636190af475?auto=format&fit=crop&w=3840&h=2160&q=80",
                    "Papan Sirkuit", "Komponen elektronik dilihat dari dekat.",
                    "Circuit Board", "Electronic parts seen up close.", "Minimalist"),
            new WallpaperItem("https://images.unsplash.com/photo-1541701494587-cb58502866ab?auto=format&fit=crop&w=3840&h=2160&q=80",
                    "Tinta Warna dalam Air", "Tinta biru dan jingga menyebar di dalam air gelap.",
                    "Ink in Water", "Blue and orange ink spreading through dark water.", "Minimalist"),
            new WallpaperItem("https://images.unsplash.com/photo-1579783900882-c0d3dad7b119?auto=format&fit=crop&w=3840&h=2160&q=80",
                    "Lukisan Bunga Klasik", "Buket bunga pada lukisan lama berlatar gelap.",
                    "Classic Flower Painting", "A bouquet in an old painting on a dark background.", "Minimalist"),
            new WallpaperItem("https://images.unsplash.com/photo-1551309292-e185c0b6e22a?auto=format&fit=crop&w=3840&h=2160&q=80",
                    "Cahaya Terakhir di Puncak", "Sisa cahaya sore di puncak gunung yang gelap.",
                    "Last Light on the Peak", "The end of the day on dark mountain tops.", "Minimalist"),
            new WallpaperItem("https://images.unsplash.com/photo-1475257026007-0753d5429e10?auto=format&fit=crop&w=3840&h=2160&q=80",
                    "Daun Gelap Berembun", "Butiran air di atas daun yang hampir hitam.",
                    "Dark Leaves with Dew", "Drops of water on leaves that are almost black.", "Minimalist"),
            new WallpaperItem("https://images.unsplash.com/photo-1511447333015-45b65e60f6d5?auto=format&fit=crop&w=3840&h=2160&q=80",
                    "Lorong Cahaya Ungu", "Lampu ungu membentuk lorong segitiga.",
                    "Purple Light Tunnel", "Purple lights forming a tunnel of triangles.", "Minimalist"),
            new WallpaperItem("https://images.unsplash.com/photo-1478760329108-5c3ed9d495a0?auto=format&fit=crop&w=3840&h=2160&q=80",
                    "Awan Malam", "Awan gelap dengan sedikit cahaya kebiruan.",
                    "Night Clouds", "Dark clouds with a trace of blue light.", "Minimalist"),
            new WallpaperItem("https://images.unsplash.com/photo-1705875999426-b2899c13a70c?auto=format&fit=crop&w=3840&h=2160&q=80",
                    "Pohon Sendiri di Bukit Biru", "Satu pohon kecil di atas bukit dalam cahaya biru.",
                    "Lone Tree on a Blue Hill", "One small tree on a hill in blue light.", "Minimalist"),
    };

    private OnlineWallpapers() {
    }

    static File dir(Context ctx) {
        File base = Config.dir(ctx);
        return base != null ? new File(base, DIR) : null;
    }

    /** Returns all valid downloaded 4K wallpapers in sorted order. */
    static List<File> list(Context ctx) {
        List<File> out = new ArrayList<>();
        File d = dir(ctx);
        File[] files = d != null ? d.listFiles() : null;
        if (files == null) return out;
        for (File f : files) {
            if (f.isFile() && f.length() > 0) {
                String name = f.getName().toLowerCase(Locale.ROOT);
                if (name.endsWith(".jpg") || name.endsWith(".jpeg") || name.endsWith(".png")) {
                    out.add(f);
                }
            }
        }
        Collections.sort(out);
        return out;
    }

    public static boolean matchesCategory(String itemCat, String selectedCat) {
        if (selectedCat == null || selectedCat.isEmpty() || "All".equalsIgnoreCase(selectedCat)) return true;
        if (itemCat == null) return false;
        String ic = itemCat.toLowerCase(Locale.ROOT);
        String sc = selectedCat.toLowerCase(Locale.ROOT);
        if (sc.contains("malay")) return false; // Retired regional category.
        if (sc.contains("sky") || sc.contains("arch") || sc.contains("city")) {
            return ic.contains("sky") || ic.contains("arch") || ic.contains("city") || ic.contains("urban");
        }
        if (sc.contains("nat") || sc.contains("land")) {
            return ic.contains("nat") || ic.contains("land") || ic.contains("mount") || ic.contains("forest") || ic.contains("desert");
        }
        if (sc.contains("space") || sc.contains("cosmo") || sc.contains("astro")) {
            return ic.contains("space") || ic.contains("astro") || ic.contains("cosmo");
        }
        if (sc.contains("ocean") || sc.contains("water") || sc.contains("coast")) {
            return ic.contains("ocean") || ic.contains("underwater") || ic.contains("coast");
        }
        if (sc.contains("minim") || sc.contains("oled") || sc.contains("dark")) {
            return ic.contains("minim") || ic.contains("oled") || ic.contains("dark") || ic.contains("atmos") || ic.contains("weather");
        }
        return ic.contains(sc);
    }

    static void cleanOutdatedCategoryWallpapers(File d, String category) {
        if (d == null || !d.exists()) return;
        Set<String> validHashes = new HashSet<>();
        for (WallpaperItem item : CURATED_CATALOG) {
            if (matchesCategory(item.category, category)) {
                validHashes.add(hashFilename(item.url));
            }
        }
        File[] files = d.listFiles((dir, name) -> name.endsWith(".jpg"));
        if (files == null) return;
        for (File f : files) {
            String base = f.getName().replace(".jpg", "");
            if (!validHashes.contains(base)) {
                if (matchesCategory(categoryOf(f), category)) {
                    f.delete();
                    File txt = new File(d, base + ".txt");
                    if (txt.exists()) txt.delete();
                    Log.i(TAG, "Removed outdated " + category + " wallpaper: " + f.getName());
                }
            }
        }
    }

    /** Photos of any collection that the catalogue no longer has, with their notes; returns the bytes freed. */
    static synchronized long removeRetired(Context ctx) {
        File d = dir(ctx);
        File[] files = d == null ? null : d.listFiles((dir, name) -> name.startsWith("online_") && name.endsWith(".jpg"));
        if (files == null) return 0;
        long freed = 0;
        for (File f : files) {
            if (inCatalog(f) != null) continue;
            long size = f.length();
            if (!f.delete()) continue;
            freed += size;
            //noinspection ResultOfMethodCallIgnored
            new File(d, f.getName().replace(".jpg", ".txt")).delete();
        }
        return freed;
    }

    static List<File> listByCategory(Context ctx, String category) {
        File d = dir(ctx);
        if (d != null && d.exists()) {
            cleanOutdatedCategoryWallpapers(d, category);
        }
        List<File> all = list(ctx);
        if (category == null || category.equalsIgnoreCase("All")) return all;
        List<File> filtered = new ArrayList<>();
        for (File f : all) {
            if (matchesCategory(categoryOf(f), category)) filtered.add(f);
        }
        return filtered;
    }

    /** The catalogue's entry for a downloaded picture, or null for one that is no longer in it or came from a feed. */
    private static WallpaperItem inCatalog(File picture) {
        String name = picture == null ? "" : picture.getName();
        for (WallpaperItem item : CURATED_CATALOG) {
            if (name.equals(hashFilename(item.url) + ".jpg")) return item;
        }
        return null;
    }

    /** The catalogue's word first: the note beside an older download may name another collection. */
    private static String categoryOf(File picture) {
        WallpaperItem item = inCatalog(picture);
        if (item != null) return item.category;
        String[] note = describe(picture);
        return note == null ? null : note[2];
    }

    private static boolean cached(File picture) {
        return picture.length() > MIN_IMAGE_BYTES;
    }

    /** Whether some photo of this collection is not on the TV yet: a new version brought it, or a download failed. */
    static boolean incomplete(Context ctx, String category) {
        File d = dir(ctx);
        if (d == null) return false;
        for (WallpaperItem item : CURATED_CATALOG) {
            if (matchesCategory(item.category, category) && !cached(new File(d, hashFilename(item.url) + ".jpg"))) {
                return true;
            }
        }
        return false;
    }

    static synchronized boolean syncCategory(Context ctx, String category) {
        File d = dir(ctx);
        if (d == null) return false;
        if (!d.exists() && !d.mkdirs()) return false;

        cleanOutdatedCategoryWallpapers(d, category);

        List<WallpaperItem> candidates = new ArrayList<>();
        for (WallpaperItem item : CURATED_CATALOG) {
            if (matchesCategory(item.category, category)) {
                candidates.add(item);
            }
        }
        if (candidates.isEmpty()) return false;

        boolean anyDownloaded = false;
        int targetNew = candidates.size();
        int count = 0;

        for (WallpaperItem item : candidates) {
            if (count >= targetNew) break;
            String fileName = hashFilename(item.url) + ".jpg";
            File targetFile = new File(d, fileName);
            if (cached(targetFile)) {
                continue;
            }

            File tempFile = new File(d, fileName + ".tmp");
            File tempTxt = new File(d, fileName.replace(".jpg", ".txt") + ".tmp");
            try {
                if (downloadUrlToFile(item.url, tempFile)) {
                    String meta = (item.title != null ? item.title : "4K Wallpaper") + "\n"
                            + (item.description != null ? item.description : "") + "\n"
                            + (item.category != null ? item.category : category);
                    try (OutputStream os = new FileOutputStream(tempTxt)) {
                        os.write(meta.getBytes(StandardCharsets.UTF_8));
                    }
                    File finalTxt = new File(d, fileName.replace(".jpg", ".txt"));
                    if (tempFile.renameTo(targetFile)) {
                        tempTxt.renameTo(finalTxt);
                        anyDownloaded = true;
                        count++;
                        Log.i(TAG, "Saved category wallpaper [" + category + "]: " + item.title);
                    }
                }
            } catch (Exception e) {
                Log.w(TAG, "Failed downloading " + item.url + ": " + e);
            } finally {
                if (tempFile.exists()) tempFile.delete();
                if (tempTxt.exists()) tempTxt.delete();
            }
        }
        return anyDownloaded;
    }

    /** Returns true if sync is needed (empty local pool or refresh interval elapsed). */
    static boolean due(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        long last = sp.getLong(PREF_LAST_SYNC, 0);
        return list(ctx).isEmpty() || (System.currentTimeMillis() - last >= REFRESH_INTERVAL_MS);
    }

    /**
     * {title, description, collection} in the app's language. The words come from the catalogue, not from the note
     * saved with the download, so a TV that already has the photo gets corrected words too.
     */
    static String[] describe(Context ctx, File picture) {
        WallpaperItem item = inCatalog(picture);
        if (item == null) return describe(picture);
        boolean english = AppLanguage.LANG_EN.equals(AppLanguage.getLanguage(ctx));
        int collection = matchesCategory(item.category, "Natural") ? R.string.wallpaper_natural
                : matchesCategory(item.category, "Skyscraper") ? R.string.wallpaper_skyscraper
                : matchesCategory(item.category, "Space") ? R.string.wallpaper_space
                : matchesCategory(item.category, "Ocean") ? R.string.wallpaper_ocean
                : R.string.wallpaper_minimalist;
        return new String[]{english ? item.titleEn : item.title,
                english ? item.descriptionEn : item.description,
                LocaleContext.wrap(ctx).getString(collection)};
    }

    /**
     * Reads companion .txt file (same name as picture with .txt extension).
     * Line 1: Title
     * Line 2: Description / Overview
     * Line 3: Category / Source
     */
    static String[] describe(File picture) {
        if (picture == null) return null;
        String name = picture.getName();
        int dot = name.lastIndexOf('.');
        if (dot <= 0) return null;
        File text = new File(picture.getParentFile(), name.substring(0, dot) + ".txt");
        if (!text.isFile() || text.length() == 0 || text.length() > 8192) return null;
        try (BufferedReader r = new BufferedReader(
                new InputStreamReader(new FileInputStream(text), StandardCharsets.UTF_8))) {
            String title = r.readLine();
            if (title == null || title.trim().isEmpty()) return null;
            String desc = r.readLine();
            String cat = r.readLine();
            return new String[]{
                    title.trim(),
                    desc == null ? "" : desc.trim(),
                    cat == null ? "" : cat.trim()
            };
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Synchronizes wallpapers from an online feed or the built-in curated catalog.
     * Downloads on the caller's thread; call from a background thread.
     * Returns true if one or more fresh pictures were added to the local pool.
     */
    static boolean sync(Context ctx, String feedUrl) {
        File d = dir(ctx);
        if (d == null) return false;
        if (!d.exists() && !d.mkdirs()) return false;

        List<WallpaperItem> items = new ArrayList<>();
        if (feedUrl != null && !feedUrl.trim().isEmpty()) {
            List<WallpaperItem> remote = fetchFeed(feedUrl.trim());
            if (remote != null && !remote.isEmpty()) {
                items.addAll(remote);
                Log.i(TAG, "Loaded " + items.size() + " wallpapers from remote feed: " + feedUrl);
            }
        }

        // If no remote items, use the curated catalog
        if (items.isEmpty()) {
            Collections.addAll(items, CURATED_CATALOG);
        }

        // Shuffle candidate pool so rotation changes over time
        List<WallpaperItem> pool = new ArrayList<>(items);
        Collections.shuffle(pool);

        boolean anyDownloaded = false;
        int targetNew = 5; // Download up to 5 fresh pictures per sync
        int downloadedCount = 0;

        for (WallpaperItem item : pool) {
            if (downloadedCount >= targetNew) break;
            String fileName = hashFilename(item.url) + ".jpg";
            File targetFile = new File(d, fileName);
            if (targetFile.exists() && targetFile.length() > 50_000) {
                continue; // Already cached
            }

            File tempFile = new File(d, fileName + ".tmp");
            File tempTxt = new File(d, fileName.replace(".jpg", ".txt") + ".tmp");
            try {
                if (downloadUrlToFile(item.url, tempFile)) {
                    // Write metadata
                    String meta = (item.title != null ? item.title : "4K Wallpaper") + "\n"
                            + (item.description != null ? item.description : "") + "\n"
                            + (item.category != null ? item.category : "Desktop");
                    try (OutputStream os = new FileOutputStream(tempTxt)) {
                        os.write(meta.getBytes(StandardCharsets.UTF_8));
                    }

                    File finalTxt = new File(d, fileName.replace(".jpg", ".txt"));
                    if (tempFile.renameTo(targetFile)) {
                        tempTxt.renameTo(finalTxt);
                        anyDownloaded = true;
                        downloadedCount++;
                        Log.i(TAG, "Saved 4K wallpaper: " + item.title + " (" + targetFile.length() + " bytes)");
                    }
                }
            } catch (Exception e) {
                Log.w(TAG, "Failed downloading " + item.url + ": " + e);
            } finally {
                if (tempFile.exists()) tempFile.delete();
                if (tempTxt.exists()) tempTxt.delete();
            }
        }

        // Prune old files if cache exceeds maximum allowed files
        pruneCache(d);

        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putLong(PREF_LAST_SYNC, System.currentTimeMillis())
                .apply();

        return anyDownloaded;
    }

    private static String hashFilename(String url) {
        return "online_" + Math.abs(url.hashCode());
    }

    private static boolean downloadUrlToFile(String strUrl, File dest) {
        HttpURLConnection conn = null;
        InputStream in = null;
        OutputStream out = null;
        try {
            URL url = new URL(strUrl);
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(10_000);
            conn.setReadTimeout(15_000);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 10; TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36 DempoHome/1.0.0 (https://github.com/Frangga11/dempo-home)");
            conn.setInstanceFollowRedirects(true);
            conn.connect();

            int code = conn.getResponseCode();
            if (code != HttpURLConnection.HTTP_OK) {
                Log.w(TAG, "HTTP " + code + " for " + strUrl);
                return false;
            }

            in = conn.getInputStream();
            out = new FileOutputStream(dest);
            byte[] buf = new byte[8192];
            int read;
            long total = 0;
            while ((read = in.read(buf)) != -1) {
                total += read;
                if (total > MAX_IMAGE_BYTES) {
                    Log.w(TAG, "Image exceeds byte limit, aborting: " + strUrl);
                    return false;
                }
                out.write(buf, 0, read);
            }
            out.flush();
            return total > MIN_IMAGE_BYTES;
        } catch (Exception e) {
            Log.w(TAG, "Download error: " + e.getMessage());
            return false;
        } finally {
            try { if (in != null) in.close(); } catch (Exception ignored) {}
            try { if (out != null) out.close(); } catch (Exception ignored) {}
            if (conn != null) conn.disconnect();
        }
    }

    private static List<WallpaperItem> fetchFeed(String feedUrl) {
        List<WallpaperItem> list = new ArrayList<>();
        HttpURLConnection conn = null;
        try {
            URL url = new URL(feedUrl);
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(8_000);
            conn.setReadTimeout(10_000);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (DempoHome; Android)");
            conn.connect();
            if (conn.getResponseCode() != HttpURLConnection.HTTP_OK) return list;

            BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) sb.append(line);
            reader.close();

            String raw = sb.toString().trim();
            if (raw.startsWith("[")) {
                JSONArray arr = new JSONArray(raw);
                for (int i = 0; i < arr.length(); i++) {
                    Object o = arr.get(i);
                    if (o instanceof String) {
                        list.add(new WallpaperItem((String) o, "Online Wallpaper", "", "Web Server"));
                    } else if (o instanceof JSONObject) {
                        JSONObject obj = (JSONObject) o;
                        String u = obj.optString("url");
                        if (!u.isEmpty()) {
                            list.add(new WallpaperItem(
                                    u,
                                    obj.optString("title", "Online Wallpaper"),
                                    obj.optString("description", ""),
                                    obj.optString("category", "Web Server")));
                        }
                    }
                }
            } else if (raw.startsWith("{")) {
                JSONObject obj = new JSONObject(raw);
                JSONArray arr = obj.optJSONArray("wallpapers");
                if (arr == null) arr = obj.optJSONArray("images");
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) {
                        Object o = arr.get(i);
                        if (o instanceof String) {
                            list.add(new WallpaperItem((String) o, "Online Wallpaper", "", "Web Server"));
                        } else if (o instanceof JSONObject) {
                            JSONObject item = (JSONObject) o;
                            String u = item.optString("url");
                            if (!u.isEmpty()) {
                                list.add(new WallpaperItem(
                                        u,
                                        item.optString("title", "Online Wallpaper"),
                                        item.optString("description", ""),
                                        item.optString("category", "Web Server")));
                            }
                        }
                    }
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Feed parse error: " + e);
        } finally {
            if (conn != null) conn.disconnect();
        }
        return list;
    }

    private static void pruneCache(File dir) {
        pruneCache(dir, MAX_CACHE_FILES, MAX_CACHE_BYTES);
    }

    /** Removes oldest cached images until both the file-count and aggregate-byte budgets are met. */
    static void pruneCache(File dir, int maxFiles, long maxBytes) {
        File[] files = dir != null ? dir.listFiles((d, name) -> name.endsWith(".jpg")) : null;
        if (files == null) return;
        List<File> list = new ArrayList<>();
        Collections.addAll(list, files);
        Collections.sort(list, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));

        long totalBytes = 0L;
        for (File file : list) {
            long length = Math.max(0L, file.length());
            totalBytes = Long.MAX_VALUE - totalBytes < length ? Long.MAX_VALUE : totalBytes + length;
        }
        int remaining = list.size();
        int fileBudget = Math.max(0, maxFiles);
        long byteBudget = Math.max(0L, maxBytes);
        for (File file : list) {
            if (remaining <= fileBudget && totalBytes <= byteBudget) break;
            long length = Math.max(0L, file.length());
            if (file.delete()) {
                remaining--;
                totalBytes = Math.max(0L, totalBytes - length);
                File metadata = new File(dir, file.getName().substring(0, file.getName().length() - 4) + ".txt");
                if (metadata.exists()) metadata.delete();
            }
        }
    }
}
