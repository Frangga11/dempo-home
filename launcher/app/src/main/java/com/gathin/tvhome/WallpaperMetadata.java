package com.gathin.tvhome;

import java.io.File;

/**
 * Metadata for the bundled Default wallpapers, which carry no descriptive text of their own: five pictures of
 * Pagar Alam and Gunung Dempo, each copied from the APK's assets to a file of its own.
 * Custom and downloaded wallpaper metadata remains owned by their existing providers.
 */
final class WallpaperMetadata {
    private static final String PLACE = "Pagar Alam, Sumatera Selatan";

    /** {asset in the APK, file on the TV, title, description}, in the order they are shown. */
    static final String[][] DEFAULTS = {
            {"kabut-pagi-dempo.jpg", "kabut-pagi-dempo-default.jpg", "Kabut Pagi Dempo",
                    "Udara sejuk turun perlahan, menyelimuti lereng dan kebun teh Pagar Alam."},
            {"dempo-tebat-gheban.jpg", "dempo-tebat-gheban-default.jpg", "Tebat Gheban",
                    "Danau kecil di tengah kota, membawa sepenggal ketenangan di kaki Gunung Dempo."},
            {"dempo-kaki-gunung.jpg", "dempo-kaki-gunung-default.jpg", "Kaki Gunung Dempo",
                    "Ketika keindahan alam bertemu gemerlap cahaya kota."},
            {"dempo-pelataran-puncak.jpg", "dempo-pelataran-puncak-default.jpg", "Pelataran Puncak Dempo",
                    "Menikmati ketenangan alam di ketinggian Gunung Dempo."},
            {"dempo-puncak-merapi.jpg", "dempo-puncak-merapi-default.jpg", "Puncak Dempo Merapi",
                    "Keagungan alam di puncak tertinggi Sumatera Selatan, tempat bumi terasa lebih dekat dengan langit."},
    };

    private WallpaperMetadata() { }

    /**
     * Returns [title, description, attribution/country] for a known bundled wallpaper,
     * or null when the file is not managed by this metadata registry.
     */
    static String[] describe(File picture) {
        if (picture == null) return null;
        for (String[] item : DEFAULTS) {
            if (item[1].equals(picture.getName())) return new String[] {item[2], item[3], PLACE};
        }
        return null;
    }

    static boolean isManagedDefault(File picture) {
        return describe(picture) != null;
    }
}
