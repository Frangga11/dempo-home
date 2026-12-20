package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.format.Formatter;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/**
 * Settings → TV device → TV specifications: one popup of tiles, read from Android at the moment it opens.
 * The first tile names the TV and what it is ready to stream; the others go into memory, processor, screen,
 * HDR, the formats it plays in hardware, storage, network, how long it has been on and Dempo Home itself.
 * Every tile takes the cursor, so the remote scrolls through all of them.
 */
final class DeviceInfoSheet {
    private DeviceInfoSheet() { }

    /** The model on the row that opens this popup. */
    static String model() {
        String maker = Build.MANUFACTURER == null ? "" : Build.MANUFACTURER;
        String model = Build.MODEL == null ? "" : Build.MODEL;
        if (!maker.isEmpty() && model.toLowerCase(java.util.Locale.ROOT).startsWith(maker.toLowerCase(java.util.Locale.ROOT))) {
            return model;
        }
        return (capitalise(maker) + " " + model).trim();
    }

    static void show(MainActivity activity) {
        float density = activity.getResources().getDisplayMetrics().density;
        Typeface font = activity.getResources().getFont(R.font.inter);
        SettingsSheet sheet = new SettingsSheet(activity, R.drawable.ic_tv_display,
                activity.getString(R.string.device_specs_title), activity.getString(R.string.device_specs_summary));

        DeviceSpecs.Memory memory = DeviceSpecs.memory(activity);
        DeviceSpecs.Screen screen = DeviceSpecs.screen(activity);
        List<DeviceSpecs.Codec> video = DeviceSpecs.videoCodecs();
        List<DeviceSpecs.Codec> audio = DeviceSpecs.audioCodecs();
        DeviceSpecs.Net net = DeviceSpecs.network(activity);
        DisplayMetrics dm = activity.getResources().getDisplayMetrics();

        // The TV, its Android, and what it is ready to stream.
        String patch = Build.VERSION.SECURITY_PATCH;
        LinearLayout hero = tile(activity, density, font, "specs.device", R.drawable.ic_tv_display,
                activity.getString(R.string.device_specs_device), model(),
                activity.getString(R.string.device_specs_android, Build.VERSION.RELEASE, Build.VERSION.SDK_INT)
                        + (patch == null || patch.isEmpty() ? "" : "\n" + activity.getString(R.string.device_specs_patch, patch)));
        TextView ready = chip(activity, density, font,
                activity.getString(R.string.device_specs_ready, DeviceSpecs.streamingReady(screen, video)), true);
        ready.setTag("specs.ready");
        LinearLayout.LayoutParams readyLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        readyLp.topMargin = px(density, 10);
        hero.addView(ready, readyLp);
        sheet.view(full(hero, density));

        sheet.view(pair(density,
                tile(activity, density, font, "specs.memory", R.drawable.ic_memory,
                        activity.getString(R.string.device_specs_memory), gigabytes(memory.totalBytes),
                        activity.getString(R.string.device_specs_memory_detail,
                                Formatter.formatShortFileSize(activity, memory.availableBytes), memory.usedPercent())
                                + (memory.lowRam ? "\n" + activity.getString(R.string.device_specs_low_ram) : "")),
                tile(activity, density, font, "specs.cpu", R.drawable.ic_cpu,
                        activity.getString(R.string.device_specs_cpu),
                        activity.getString(R.string.device_specs_cores, DeviceSpecs.cores()),
                        DeviceSpecs.bits() + "\n" + DeviceSpecs.chip())));

        sheet.view(pair(density,
                tile(activity, density, font, "specs.screen", R.drawable.ic_tv_display,
                        activity.getString(R.string.device_specs_screen), screen.panel(),
                        screen.width + " × " + screen.height + " · " + screen.hertz + " Hz"
                                + (screen.maxHertz > screen.hertz ? " (" + activity.getString(R.string.device_specs_max_hz, screen.maxHertz) + ")" : "")
                                + "\n" + activity.getString(R.string.device_specs_ui, dm.widthPixels, dm.heightPixels,
                                Math.round(density * 160))),
                tile(activity, density, font, "specs.hdr", R.drawable.ic_hdr,
                        activity.getString(R.string.device_specs_hdr),
                        screen.hdr.isEmpty() ? activity.getString(R.string.device_specs_hdr_none)
                                : android.text.TextUtils.join(", ", screen.hdr),
                        activity.getString(screen.hdr.isEmpty() ? R.string.device_specs_hdr_none_detail
                                : R.string.device_specs_hdr_detail))));

        sheet.view(full(formats(activity, density, font, "specs.video", R.drawable.ic_film,
                activity.getString(R.string.device_specs_video), video, true), density));
        sheet.view(full(formats(activity, density, font, "specs.audio", R.drawable.ic_sound,
                activity.getString(R.string.device_specs_audio), audio, false), density));

        long free = CacheCleaner.getFreeStorageBytes(), total = CacheCleaner.getTotalStorageBytes();
        sheet.view(pair(density,
                tile(activity, density, font, "specs.storage", R.drawable.ic_storage,
                        activity.getString(R.string.device_specs_storage),
                        activity.getString(R.string.device_specs_storage_free, Formatter.formatShortFileSize(activity, free)),
                        activity.getString(R.string.device_specs_storage_detail, Formatter.formatShortFileSize(activity, total),
                                total <= 0 ? 0 : (int) Math.round(100.0 * (total - free) / total))),
                tile(activity, density, font, "specs.network", "ethernet".equals(net.kind) ? R.drawable.ic_ethernet : R.drawable.ic_wifi,
                        activity.getString(R.string.device_specs_network), networkValue(activity, net),
                        networkDetail(activity, net))));

        long up = DeviceSpecs.uptimeMs();
        long startup = DeviceSpecs.startupMs();
        sheet.view(pair(density,
                tile(activity, density, font, "specs.uptime", R.drawable.ic_standby_clock,
                        activity.getString(R.string.device_specs_uptime),
                        WatchTimerActivity.minutes(activity, (int) (up / 60_000L)),
                        activity.getString(R.string.device_specs_uptime_detail, WatchTimerActivity.clock(
                                WatchTimerSettings.minuteOfDay(System.currentTimeMillis() - up)))),
                tile(activity, density, font, "specs.launcher", R.drawable.ic_header_home,
                        activity.getString(R.string.settings_brand),
                        activity.getString(R.string.version_value, activity.getAppVersionName()),
                        startup >= 0 ? activity.getString(R.string.device_specs_startup, startup)
                                : activity.getString(R.string.device_specs_startup_unknown))));

        sheet.focus(hero);
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }

    /** A tile: icon and label, the value large, and a line or two of detail. It takes the cursor. */
    static LinearLayout tile(Context ctx, float density, Typeface font, String tag, int icon,
                             String label, String value, String detail) {
        LinearLayout tile = new LinearLayout(ctx);
        tile.setTag(tag);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setPadding(px(density, 16), px(density, 12), px(density, 16), px(density, 14));
        tile.setFocusable(true);
        tile.setDefaultFocusHighlightEnabled(false);
        tile.setBackground(SettingsRows.capsule(ctx, density, TvUiTokens.NAV_ROW_RADIUS_DP));
        tile.setContentDescription(label + ", " + value);
        LinearLayout head = new LinearLayout(ctx);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(SettingsRows.glyph(ctx, icon), new LinearLayout.LayoutParams(px(density, 16), px(density, 16)));
        TextView name = text(ctx, label.toUpperCase(java.util.Locale.getDefault()), TvUiTokens.SETTINGS_EYEBROW_SP,
                TvUiTokens.TEXT_SECONDARY, font, Typeface.BOLD);
        name.setLetterSpacing(0.12f);
        name.setPadding(px(density, 8), 0, 0, 0);
        head.addView(name);
        tile.addView(head);
        TextView big = text(ctx, value, 17f, TvUiTokens.TEXT_PRIMARY, font, Typeface.BOLD);
        big.setTag(tag + ".value");
        big.setPadding(0, px(density, 8), 0, 0);
        tile.addView(big);
        if (detail != null && !detail.isEmpty()) {
            TextView small = text(ctx, detail, TvUiTokens.SETTINGS_HINT_SP, TvUiTokens.TEXT_SECONDARY, font, Typeface.NORMAL);
            small.setLineSpacing(0, 1.15f);
            small.setPadding(0, px(density, 4), 0, 0);
            tile.addView(small);
        }
        return tile;
    }

    /** A tile of formats, each a chip: lit when the TV plays it in hardware, with how far. */
    private static LinearLayout formats(Context ctx, float density, Typeface font, String tag, int icon, String label,
                                        List<DeviceSpecs.Codec> codecs, boolean video) {
        int yes = 0;
        for (DeviceSpecs.Codec codec : codecs) if (codec.hardware) yes++;
        LinearLayout tile = tile(ctx, density, font, tag, icon, label,
                ctx.getString(R.string.device_specs_formats_count, yes, codecs.size()),
                ctx.getString(video ? R.string.device_specs_video_detail : R.string.device_specs_audio_detail));
        LinearLayout chips = new LinearLayout(ctx);
        chips.setPadding(0, px(density, 10), 0, 0);
        for (DeviceSpecs.Codec codec : codecs) {
            String reach = codec.reach();
            TextView chip = chip(ctx, density, font, (codec.hardware ? "✓ " : "✕ ") + codec.name
                    + (video && !reach.isEmpty() ? " · " + reach : ""), codec.hardware);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (chips.getChildCount() > 0) lp.setMarginStart(px(density, 6));
            chips.addView(chip, lp);
        }
        tile.addView(chips);
        return tile;
    }

    private static TextView chip(Context ctx, float density, Typeface font, String label, boolean on) {
        TextView chip = text(ctx, label, TvUiTokens.SETTINGS_HINT_SP, on ? TvUiTokens.TEXT_PRIMARY : TvUiTokens.TEXT_SECONDARY,
                font, on ? Typeface.BOLD : Typeface.NORMAL);
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(px(density, 8), px(density, 5), px(density, 8), px(density, 5));
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(8 * density);
        shape.setColor(on ? 0x33FFFFFF : 0x14FFFFFF);
        shape.setStroke(Math.max(1, Math.round(density)), on ? 0x66FFFFFF : 0x22FFFFFF);
        chip.setBackground(shape);
        return chip;
    }

    private static View full(View tile, float density) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = px(density, TvUiTokens.SETTINGS_ROW_GAP_DP);
        tile.setLayoutParams(lp);
        return tile;
    }

    /** Two tiles side by side, as tall as each other. */
    private static View pair(float density, View left, View right) {
        LinearLayout row = new LinearLayout(left.getContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setBaselineAligned(false);
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        LinearLayout.LayoutParams r = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        r.setMarginStart(px(density, TvUiTokens.SETTINGS_ROW_GAP_DP));
        row.addView(left, l);
        row.addView(right, r);
        return full(row, density);
    }

    private static String networkValue(Context ctx, DeviceSpecs.Net net) {
        if ("ethernet".equals(net.kind)) return ctx.getString(R.string.ethernet);
        if ("wifi".equals(net.kind)) return net.band.isEmpty() ? "Wi-Fi" : "Wi-Fi " + net.band;
        if (net.kind.isEmpty()) return ctx.getString(R.string.offline);
        return ctx.getString(R.string.connected);
    }

    private static String networkDetail(Context ctx, DeviceSpecs.Net net) {
        StringBuilder line = new StringBuilder();
        if (net.signal >= 0) line.append(ctx.getString(R.string.device_specs_signal, net.signal, 4));
        if (net.linkMbps > 0) line.append(line.length() > 0 ? " · " : "").append(net.linkMbps).append(" Mbps");
        if (net.ip != null && !net.ip.isEmpty()) line.append(line.length() > 0 ? "\n" : "").append("IP ").append(net.ip);
        return line.toString();
    }

    /** RAM as people know it: "2 GB", not "1,9 GB" (Android reports a little less than the chip holds). */
    static String gigabytes(long bytes) {
        double gb = bytes / (1024.0 * 1024 * 1024);
        if (gb <= 0) return "—";
        if (gb < 0.9) return Math.round(bytes / (1024.0 * 1024)) + " MB";
        double[] sizes = {1, 1.5, 2, 3, 4, 6, 8, 12, 16};
        for (double size : sizes) {
            if (gb <= size * 1.02) return (size == Math.floor(size) ? String.valueOf((int) size) : String.valueOf(size)) + " GB";
        }
        return Math.round(gb) + " GB";
    }

    private static TextView text(Context ctx, String value, float sp, int color, Typeface font, int style) {
        TextView view = new TextView(ctx);
        view.setText(value);
        view.setTextSize(sp);
        view.setTextColor(color);
        view.setTypeface(font, style);
        view.setIncludeFontPadding(false);
        return view;
    }

    private static String capitalise(String value) {
        return value.isEmpty() ? value : Character.toUpperCase(value.charAt(0)) + value.substring(1);
    }

    private static int px(float density, float dp) {
        return Math.round(dp * density);
    }
}
