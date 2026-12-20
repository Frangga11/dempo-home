package com.gathin.tvhome;

import android.app.ActivityManager;
import android.content.Context;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaFormat;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.SystemClock;
import android.view.Display;
import android.view.WindowManager;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What this TV is, read from Android's own APIs: memory, processor, screen, HDR, hardware codecs, network,
 * uptime, and how quickly Dempo Home opened. Read when asked; nothing is kept running.
 */
final class DeviceSpecs {
    private DeviceSpecs() { }

    /** Milliseconds from the launcher's process starting to its first frame on screen; -1 until measured. */
    private static volatile long startupMs = -1L;

    static void markFirstFrame() {
        if (startupMs >= 0 || Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return;
        long ms = SystemClock.uptimeMillis() - android.os.Process.getStartUptimeMillis();
        if (ms > 0 && ms < 120_000) startupMs = ms;
    }

    static long startupMs() {
        return startupMs;
    }

    // ---------------------------------------------------------------- memory

    static final class Memory {
        final long totalBytes, availableBytes;
        final boolean lowRam;

        Memory(long totalBytes, long availableBytes, boolean lowRam) {
            this.totalBytes = totalBytes;
            this.availableBytes = availableBytes;
            this.lowRam = lowRam;
        }

        int usedPercent() {
            return totalBytes <= 0 ? 0 : (int) Math.round(100.0 * (totalBytes - availableBytes) / totalBytes);
        }
    }

    static Memory memory(Context ctx) {
        ActivityManager am = ctx.getSystemService(ActivityManager.class);
        if (am == null) return new Memory(0, 0, false);
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(info);
        return new Memory(info.totalMem, info.availMem, am.isLowRamDevice());
    }

    // ---------------------------------------------------------------- processor

    static int cores() {
        return Math.max(1, Runtime.getRuntime().availableProcessors());
    }

    /** "32-bit (armeabi-v7a)" or "64-bit (arm64-v8a)". */
    static String bits() {
        String[] abis = Build.SUPPORTED_ABIS;
        String first = abis != null && abis.length > 0 ? abis[0] : "?";
        // What apps run as here: many TV boxes have a 64-bit chip but a 32-bit Android.
        boolean wide = first.contains("64");
        return (wide ? "64-bit" : "32-bit") + " · " + first;
    }

    /** The chip's name where Android knows it (Android 12+), else the board name. */
    static String chip() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && Build.SOC_MODEL != null
                && !Build.SOC_MODEL.isEmpty() && !Build.UNKNOWN.equals(Build.SOC_MODEL)) {
            String maker = Build.SOC_MANUFACTURER == null || Build.UNKNOWN.equals(Build.SOC_MANUFACTURER)
                    ? "" : Build.SOC_MANUFACTURER + " ";
            return maker + Build.SOC_MODEL;
        }
        return Build.HARDWARE;
    }

    // ---------------------------------------------------------------- screen

    static final class Screen {
        final int width, height, hertz, maxHertz;
        final List<String> hdr;

        Screen(int width, int height, int hertz, int maxHertz, List<String> hdr) {
            this.width = width;
            this.height = height;
            this.hertz = hertz;
            this.maxHertz = maxHertz;
            this.hdr = hdr;
        }

        String panel() {
            return width >= 3840 || height >= 2160 ? "4K Ultra HD" : width >= 2560 || height >= 1440 ? "2K QHD"
                    : width >= 1920 || height >= 1080 ? "Full HD" : width >= 1280 || height >= 720 ? "HD" : "SD";
        }
    }

    static Screen screen(Context ctx) {
        WindowManager wm = ctx.getSystemService(WindowManager.class);
        Display display = wm == null ? null : wm.getDefaultDisplay();
        if (display == null) return new Screen(0, 0, 60, 60, new ArrayList<>());
        Display.Mode mode = display.getMode();
        int maxHz = Math.round(mode.getRefreshRate());
        for (Display.Mode other : display.getSupportedModes()) {
            if (other.getPhysicalWidth() == mode.getPhysicalWidth()) maxHz = Math.max(maxHz, Math.round(other.getRefreshRate()));
        }
        List<String> hdr = new ArrayList<>();
        Display.HdrCapabilities caps = display.getHdrCapabilities();
        if (caps != null) {
            for (int type : caps.getSupportedHdrTypes()) {
                String name = hdrName(type);
                if (name != null && !hdr.contains(name)) hdr.add(name);
            }
        }
        return new Screen(mode.getPhysicalWidth(), mode.getPhysicalHeight(), Math.round(mode.getRefreshRate()), maxHz, hdr);
    }

    static String hdrName(int type) {
        switch (type) {
            case Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION: return "Dolby Vision";
            case Display.HdrCapabilities.HDR_TYPE_HDR10: return "HDR10";
            case Display.HdrCapabilities.HDR_TYPE_HLG: return "HLG";
            case 4: return "HDR10+";  // HDR_TYPE_HDR10_PLUS, Android 10
            default: return null;
        }
    }

    // ---------------------------------------------------------------- codecs

    /** One format: whether a hardware decoder plays it, and up to what height. */
    static final class Codec {
        final String name;
        final boolean hardware;
        final int maxHeight;

        Codec(String name, boolean hardware, int maxHeight) {
            this.name = name;
            this.hardware = hardware;
            this.maxHeight = maxHeight;
        }

        /** "4K", "1080p", or "" when it is not played in hardware. */
        String reach() {
            if (!hardware) return "";
            return maxHeight >= 2160 ? "4K" : maxHeight >= 1440 ? "1440p" : maxHeight >= 1080 ? "1080p"
                    : maxHeight >= 720 ? "720p" : maxHeight > 0 ? maxHeight + "p" : "";
        }
    }

    private static final String[][] VIDEO = {
            {"H.264", MediaFormat.MIMETYPE_VIDEO_AVC}, {"HEVC", MediaFormat.MIMETYPE_VIDEO_HEVC},
            {"VP9", MediaFormat.MIMETYPE_VIDEO_VP9}, {"AV1", "video/av01"}};
    private static final String[][] AUDIO = {
            {"Dolby Digital", MediaFormat.MIMETYPE_AUDIO_AC3}, {"Dolby Digital+", MediaFormat.MIMETYPE_AUDIO_EAC3},
            {"Dolby Atmos", "audio/eac3-joc"}, {"DTS", "audio/vnd.dts"}};

    static List<Codec> videoCodecs() {
        return codecs(VIDEO, true);
    }

    static List<Codec> audioCodecs() {
        return codecs(AUDIO, false);
    }

    private static List<Codec> codecs(String[][] wanted, boolean video) {
        Map<String, Codec> found = new LinkedHashMap<>();
        for (String[] w : wanted) found.put(w[1], new Codec(w[0], false, 0));
        MediaCodecInfo[] infos;
        try {
            infos = new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos();
        } catch (RuntimeException unavailable) {
            return new ArrayList<>(found.values());
        }
        for (MediaCodecInfo info : infos) {
            if (info.isEncoder() || !isHardware(info)) continue;
            for (String type : info.getSupportedTypes()) {
                String mime = type.toLowerCase(java.util.Locale.ROOT);
                Codec known = found.get(mime);
                if (known == null) continue;
                int height = 0;
                if (video) {
                    try {
                        MediaCodecInfo.VideoCapabilities caps = info.getCapabilitiesForType(type).getVideoCapabilities();
                        if (caps != null) height = caps.getSupportedHeights().getUpper();
                    } catch (RuntimeException ignored) { }
                }
                found.put(mime, new Codec(known.name, true, Math.max(known.maxHeight, height)));
            }
        }
        return new ArrayList<>(found.values());
    }

    /** Hardware, not a software fallback such as Google's c2.android.* or OMX.google.*. */
    static boolean isHardware(MediaCodecInfo info) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return info.isHardwareAccelerated() && !info.isAlias();
        String name = info.getName().toLowerCase(java.util.Locale.ROOT);
        return !name.startsWith("omx.google.") && !name.startsWith("c2.android.") && !name.contains(".sw.");
    }

    /** What the TV is ready to stream, from its screen and decoders: "4K HDR", "4K", "Full HD"… */
    static String streamingReady(Screen screen, List<Codec> video) {
        int best = 0;
        for (Codec codec : video) {
            if (codec.hardware && !codec.name.equals("H.264")) best = Math.max(best, codec.maxHeight);
        }
        boolean uhd = best >= 2160 && screen.height >= 2160;
        if (uhd && !screen.hdr.isEmpty()) return "4K HDR";
        if (uhd) return "4K";
        return screen.height >= 1080 ? "Full HD" : "HD";
    }

    // ---------------------------------------------------------------- network

    static final class Net {
        final String kind;     // "wifi", "ethernet", "" when offline
        final int signal;      // 0..4 bars, -1 unknown
        final String band;     // "5 GHz", "2.4 GHz", ""
        final int linkMbps;    // -1 unknown
        final String ip;

        Net(String kind, int signal, String band, int linkMbps, String ip) {
            this.kind = kind;
            this.signal = signal;
            this.band = band;
            this.linkMbps = linkMbps;
            this.ip = ip;
        }
    }

    @SuppressWarnings("deprecation")
    static Net network(Context ctx) {
        String ip = LocalNetworkAddress.getActiveLanIpv4(ctx);
        ConnectivityManager cm = ctx.getSystemService(ConnectivityManager.class);
        Network active = cm == null ? null : cm.getActiveNetwork();
        NetworkCapabilities caps = active == null ? null : cm.getNetworkCapabilities(active);
        if (caps == null) return new Net("", -1, "", -1, ip);
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) return new Net("ethernet", -1, "", -1, ip);
        if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return new Net("other", -1, "", -1, ip);
        WifiManager wifi = ctx.getApplicationContext().getSystemService(WifiManager.class);
        WifiInfo info = wifi == null ? null : wifi.getConnectionInfo();
        if (info == null) return new Net("wifi", -1, "", -1, ip);
        int bars = WifiManager.calculateSignalLevel(info.getRssi(), 5);
        int mhz = info.getFrequency();
        String band = mhz >= 5925 ? "6 GHz" : mhz >= 4900 ? "5 GHz" : mhz >= 2400 ? "2.4 GHz" : "";
        return new Net("wifi", bars, band, info.getLinkSpeed(), ip);
    }

    // ---------------------------------------------------------------- time on

    /** How long since the TV last started, in milliseconds. */
    static long uptimeMs() {
        return SystemClock.elapsedRealtime();
    }
}
