package com.gathin.tvhome;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.media.tv.TvContract;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.Uri;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.ViewGroup;
import android.view.Window;
import android.view.animation.AnimationUtils;
import android.view.animation.LayoutAnimationController;
import android.widget.FrameLayout;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.util.TypedValue;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.gathin.tvhome.qrcode.QrBitmapUtil;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * tvOS style home: black, a pinned dock row, an app grid, and one glass highlight that springs between tiles.
 */
public class MainActivity extends Activity implements AppAdapter.TileListener, DockAdapter.Listener {

    static final String EXTRA_OPEN_INPUTS = "open_inputs";

    private static java.lang.ref.WeakReference<MainActivity> sInstance;

    public static MainActivity getInstance() {
        return sInstance != null ? sInstance.get() : null;
    }

    public static boolean isForeground() {
        MainActivity inst = getInstance();
        return inst != null && !inst.isFinishing() && !inst.isDestroyed() && !inst.hiddenSinceResume;
    }

    public static void openSettingsFromGlobal() {
        MainActivity inst = getInstance();
        if (inst != null) {
            inst.runOnUiThread(() -> {
                if (inst.screensaverActive) inst.dismissScreensaver();
                inst.showSettingsPopup();
            });
        }
    }

    private boolean isHomeLongPressed = false;
    private final Runnable longPressHomeRunnable = new Runnable() {
        @Override
        public void run() {
            isHomeLongPressed = true;
            SoundEffects.playSelect();
            if (screensaverActive) dismissScreensaver();
            showSettingsPopup();
        }
    };

    /** Tiles per row and dock slots (res/values/config.xml, columns). Set in onCreate. */
    static int COLUMNS = 4;
    private static final long MINUTE_MS = 60_000L;
    private String liveTvPkg;
    private String liveTvAction;
    private String inputAction;
    private String sourcePanelService;
    private String sourcePanelAction;

    private AppAdapter adapter;
    private RecyclerView grid;
    CarouselRecyclerView dockRecycler;
    private DockAdapter dockAdapter;
    private DockDecoration tray;
    /** True when the Home app inventory is rendered as one horizontal carousel row. */
    private boolean horizontalCarouselMode;
    /** Pixel animator matching TV Home Universal's 240ms horizontal carousel pan. */
    private android.animation.ValueAnimator horizontalCarouselAnimator;
    /** How far the carousel's cards are still drawn from where they already are laid out. */
    private float carouselShift;
    /** Activity-owned Quick Settings window; keeps one modal instance and closes it with its host. */
    private AlertDialog quickSettingsDialog;
    /** Monotonic token prevents delayed layout callbacks from stealing focus from a newer DPAD target. */
    private int gridFocusRequestGeneration;
    private boolean lastFocusedDock;
    private int lastDockDecorationCount = -1;
    private static final String HOME_FOCUS_REGION = "home_focus_region";
    private static final String HOME_DOCK_FOCUS_KEY = "home_dock_focus_key";
    private static String lastDockFocusedKey;
    FrameLayout root;
    private View ambient;
    /** The focus: one dark shape gliding between tiles and pills (see Glider). */
    Glider glider;
    /** Whether the glider is on the top menu, so a move down travels dark. */
    private boolean gliderOnPill;
    private final int[] pillAt = new int[2], rootAt = new int[2];
    /** How much of the space between the side paddings the top shelf may use. */
    private static final float HERO_WIDTH_SHARE = 0.40f;
    /** The name is one line, and may run wider than the description, up to this share (capped to avoid overlapping Islamic shelf). */
    private static final float HERO_NAME_WIDTH_SHARE = 0.45f;
    private static final float HERO_TITLE_MAX_SP = 40f;
    /** The breathing room between the shelf's last line and the top of the app container (50dp gives airy, balanced spacing). */
    private static final float HERO_TITLE_MIN_SP = 26f;
    /** The shelf's width in pixels, worked out once from the screen. */
    private int heroMaxWidth, heroNameMaxWidth;
    private View heroShelf;
    private TextView heroName;
    private TextView heroDesc;
    private TextView heroWhere;
    private TextView appsLabel;
    /** The place on screen and a few lines about it; null for the user's own wallpapers. */
    private String placeName;
    private String placeText = "", placeCountry = "";
    private int ambientColor = -1;
    private boolean heroShown;
    /** The glow behind the tiles. It follows every app, while the shelf only names dock apps. */
    private boolean ambientShown;

    /** The colour the glass is blending from, how far along it is, and the blend itself. */
    private int glowFrom;
    private float glowMix = 1f;
    private android.animation.ValueAnimator glowBlend;
    private Bitmap ambientShape;
    /** Where the shelf's bottom edge belongs; its top follows once the lines have been measured. */
    private float heroBottom;
    /** Stable bottom edge for the Islamic shelf; focus changes only animate visibility, never position. */
    private float islamicShelfBottomAnchor = Float.NaN;
    private boolean homeShelfAnchorReady;
    private int homeShelfAnchorRetryCount;
    private View btnInputs;
    private TextView btnWifi;
    private View btnAssistant;
    private View btnCandyBox;
    private View btnHome;
    boolean activityResumed;
    private TextView ampmView, dateView;
    private TextView shamsiDate;
    TextView prayerTimesView;
    private PrayerPopup prayerPopup;
    private TextView weatherAirQualityView;
    private View nowPlayingCard;
    private ImageView cardAlbumArt;
    private View cardTrackInfo;
    private TextView cardSubtitle;
    private TextView cardTitle;
    private ImageView btnInlinePrev;
    private ImageView btnInlinePlayPause;
    private ImageView btnInlineNext;
    private ImageView btnInlineClose;
    private boolean nowPlayingDisabledByUser = false;
    private String lastPlayedTrackKey = "";
    private NowPlayingManager.Listener nowPlayingListener;
    private View islamicShelf;
    private View ayahBlock;
    private TextView ayahLabel, ayahArabic, ayahText, prayerHeader;
    private TextView ayahOpenHint;
    private boolean ayahRunning;
    private boolean homeWeatherRunning;
    private TextView lblSubuh, lblSyuruk, lblZohor, lblAsar, lblMaghrib, lblIsyak;
    private TextView timeSubuh, timeSyuruk, timeZohor, timeAsar, timeMaghrib, timeIsyak;
    private boolean shamsi;
    private String vpnApp;
    private boolean glassShown;
    // Static so they survive the activity being destroyed while another app is open (low-memory TVs,
    // or Developer options → "Don't keep activities"); they only reset when the process dies.
    private static int lastFocused = 0;
    /** App of the last focused tile, so focus follows it when the app list changes. */
    private static String lastFocusedKey;
    /** Last focused top-bar pill, restored when returning from an external Android screen. */
    private static boolean lastFocusWasTopPill;
    private static String lastFocusedTopPillKey;
    private float density;
    /** Module cards (res/values/config.xml, module_cards): discovered on resume, shown only after the owner's Show. */
    private boolean moduleCards;
    /** Calmer motion for weak GPUs (config.xml, reduced_motion): stiff spring, short fades, no replay. */
    boolean reducedMotion;
    /** hidden_apps as the adapter sees them (config.xml or a theme's config.json): a hidden app gets no card either. */
    private Set<String> hiddenApps = Collections.emptySet();
    private List<Cards.Card> cards = Collections.emptyList();
    /** The grid has been laid out and focused since the last resume; the card prompt waits for this. */
    private boolean tilesReady;
    private boolean tilesAnimatedOnce;
    /** Original XML top inset; Dock placement must not push the App Grid below it. */
    private int gridBasePaddingTop;
    private int gridBasePaddingBottom;
    /** The longest Home holds its first frame while it puts itself together (see holdFirstFrame). */
    private static final long FIRST_FRAME_WAIT_MS = 1200;
    private static final long RETURN_SETTLE_MS = 6000;
    /** True while Home rebuilds on return; focus passes through the pills then and must not light them. */
    private boolean resuming;
    /** True while Home's first frame is held back (see holdFirstFrame). */
    private boolean firstFrameHeld;
    private Dialog cardPrompt;
    /** Set when a decision could not be saved: no more prompts until the next resume, instead of asking in a loop. */
    private boolean promptsPaused;
    /** The Inputs or Module cards dropdown while one is open, so onPause can close it. */
    private PopupWindow openPopup;

    final Handler handler = new Handler(Looper.getMainLooper());
    /** Rotating wallpaper (Config.wallpapers), the view that shows it and the bitmap on screen. */
    private List<File> wallpapers = Collections.emptyList();
    private long wallpaperIntervalMs;
    /** Decodes the next picture off the main thread, so a switch never stutters the D-pad animations. */
    private final java.util.concurrent.ExecutorService wallDecoder = java.util.concurrent.Executors.newSingleThreadExecutor();
    /** Latest-request token prevents stale wallpaper decodes from replacing newer selections. */
    private final java.util.concurrent.atomic.AtomicLong wallpaperRequestGeneration = new java.util.concurrent.atomic.AtomicLong();
    private final java.util.concurrent.atomic.AtomicLong wallpaperThumbnailGeneration = new java.util.concurrent.atomic.AtomicLong();
    private long wallShownAt;
    private android.widget.ImageView wallView;
    private android.graphics.Bitmap wallBitmap;
    /** Dynamic atmospheric weather canvas particle overlay over the wallpaper */
    private WeatherBackgroundView weatherOverlayView;
    String testWeatherOverride = null;
    /** Settings kept for the places refresh, which runs after onCreate. */
    private Config config;
    /** Pictures of places are on (see PlaceWallpapers); they are dimmed behind the tiles. */
    private boolean placesMode;
    private volatile boolean placesRefreshRunning;
    private boolean screensaverActive = false;
    private StandbyCoordinator standbyCoordinator;
    private View screensaverView;
    private String standbyPhotoUriShown = "";
    private String standbyPhotoUriLoading = "";
    private final Runnable standbyPhotoTick = new Runnable() {
        @Override public void run() {
            if (screensaverActive) {
                updateNightstandPhoto();
                handler.postDelayed(this, StandbyPhotoStore.ROTATION_INTERVAL_MS);
            }
        }
    };
    private boolean wallpaperFullscreen = false;
    private View mainContent;
    private static final int REQUEST_STANDBY_PHOTOS = 6041;
    private static final long DOUBLE_BACK_DELAY_MS = 350L;
    private Runnable singleBackRunnable = null;
    private boolean doubleBackPending = false;
    /** Refreshes the network pill when the connection changes: at boot Wi-Fi often connects after Home is shown. */
    private final ConnectivityManager.NetworkCallback networkCallback = new ConnectivityManager.NetworkCallback() {
        @Override
        public void onAvailable(@NonNull Network network) {
            handler.post(MainActivity.this::updateWifiLabel);
        }

        @Override
        public void onLost(@NonNull Network network) {
            handler.post(MainActivity.this::updateWifiLabel);
        }
    };
    /** Shows the Inputs pill once the TV registers an input: at boot HDMI inputs can appear after Home is shown. */
    private final TvInputManager.TvInputCallback inputCallback = new TvInputManager.TvInputCallback() {
        @Override
        public void onInputAdded(String inputId) {
            updateInputsButton();
        }

        @Override
        public void onInputRemoved(String inputId) {
            updateInputsButton();
        }
    };
    /** Listens for any VPN coming up or going down, even one this app's traffic is excluded from. */
    private final ConnectivityManager.NetworkCallback vpnCallback = new ConnectivityManager.NetworkCallback() {
        @Override
        public void onAvailable(@NonNull Network network) {
            handler.post(MainActivity.this::updateWifiLabel);
        }

        @Override
        public void onLost(@NonNull Network network) {
            handler.post(MainActivity.this::updateWifiLabel);
        }
    };
    private final IntentFilter packageFilter = new IntentFilter();
    private final BroadcastReceiver packageReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            // Updates send REMOVED followed by ADDED; keep the tile until the new APK is ready.
            if (Intent.ACTION_PACKAGE_REMOVED.equals(intent.getAction())
                    && intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return;
            reloadApps(false);
        }
    };
    private final Runnable minuteTick = new Runnable() {
        @Override
        public void run() {
            updateShamsiDate();
            updatePrayerTimes();
            PrayerTimes.syncIfDue(MainActivity.this, MainActivity.this::updatePrayerTimes);
            updateDateAndPeriod();
            updateWifiLabel();
            updateWeatherAqi();
            WeatherAirQuality.syncIfDue(MainActivity.this, MainActivity.this::updateWeatherAqi);
            // HomeWeather has a separate 15-minute cadence for the atmospheric wallpaper overlay.
            // Polling from the active Home minute tick keeps it fresh without starting duplicate fetches.
            updateHomeWeather();
            updateIslamicShelf();
            refreshPlacesIfDue();
            refreshOnlineWallpapersIfDue();
            refreshManualNightstand();
            handler.postDelayed(this, MINUTE_MS);
        }
    };

    private final Runnable nowPlayingPoll = new Runnable() {
        @Override
        public void run() {
            if (!isFinishing() && !isDestroyed()) {
                NowPlayingManager.updateCurrentMedia(MainActivity.this);
                handler.postDelayed(this, 3000);
            }
        }
    };

    public boolean isWeatherWidgetEnabled() {
        return getSharedPreferences("theme_prefs", MODE_PRIVATE).getBoolean("weather_widget_enabled", true);
    }

    boolean isIconAnimationsEnabled() {
        return getSharedPreferences("wallpaper_prefs", MODE_PRIVATE).getBoolean("icon_animations_enabled", true);
    }

    /** The header capsules' surfaces, glass or plain, as the Glass effect switch now says. */
    private void refreshHeaderMaterials() {
        if (glider == null) return;
        View navCapsule = findViewById(R.id.navPill);
        if (navCapsule != null) {
            navCapsule.setBackground(UniversalGlassMaterial.homeCapsule(this, density, 20f,
                    TvUiTokens.POPUP_SURFACE, TvUiTokens.BORDER));
        }
        for (int id : new int[]{R.id.weatherAirQuality, R.id.locationPill, R.id.btnWifi, R.id.btnAssistant}) {
            View pill = findViewById(id);
            if (pill == null) continue;
            Drawable glassBackground = UniversalGlassMaterial.homeCapsule(this, density, 20f,
                    TvUiTokens.POPUP_SURFACE, TvUiTokens.BORDER);
            pill.setBackground(new android.graphics.drawable.LayerDrawable(
                    new Drawable[]{glassBackground, new GliderFocusDrawable(pill, glider)}));
        }
        View shelf = findViewById(R.id.islamicShelf);
        if (shelf != null) shelf.invalidate();
    }

    void setIconAnimationsEnabled(boolean enabled) {
        getSharedPreferences("wallpaper_prefs", MODE_PRIVATE).edit().putBoolean("icon_animations_enabled", enabled).apply();
        if (adapter != null && grid != null) {
            adapter.setIconAnimationsEnabled(enabled, grid);
            if (dockAdapter != null && dockRecycler != null) dockAdapter.setIconAnimationsEnabled(enabled, dockRecycler);
            if (dockRecycler != null && dockRecycler.hasFocus()) {
                View dockItem = dockRecycler.getFocusedChild();
                int dockPosition = dockItem != null ? dockRecycler.getChildAdapterPosition(dockItem) : RecyclerView.NO_POSITION;
                View dockCard = dockItem != null ? dockItem.findViewById(R.id.card) : null;
                if (dockCard != null && dockPosition != RecyclerView.NO_POSITION) onDockTileFocused(dockAdapter.keyAt(dockPosition), dockCard);
                return;
            }
            View focusedItem = grid.getFocusedChild();
            View focusedCard = focusedItem != null ? focusedItem.findViewById(R.id.card) : null;
            int position = focusedItem != null ? grid.getChildAdapterPosition(focusedItem) : RecyclerView.NO_POSITION;
            if (focusedCard != null && position != RecyclerView.NO_POSITION) {
                onTileFocused(position, focusedCard);
            }
        }
    }

    boolean isGlassEffectsEnabled() {
        return getSharedPreferences("wallpaper_prefs", MODE_PRIVATE).getBoolean("glass_effects_enabled", true);
    }

    void setGlassEffectsEnabled(boolean enabled) {
        getSharedPreferences("wallpaper_prefs", MODE_PRIVATE).edit().putBoolean("glass_effects_enabled", enabled).apply();
        if (glider != null && ((grid != null && grid.hasFocus()) || (dockRecycler != null && dockRecycler.hasFocus()))) {
            glider.setStyle(enabled ? Glider.GLASS : Glider.DARK);
        }
        if (grid != null) grid.invalidateItemDecorations();
        if (dockRecycler != null) dockRecycler.invalidateItemDecorations();
        if (enabled && wallBitmap != null) blurBackdrop(wallBitmap);
        // The header capsules take the new material now, not only after Home restarts: with glass off they are
        // plain dark capsules, with it on they are frosted glass again.
        refreshHeaderMaterials();
        if (root != null) root.invalidate();
        if (openPopup != null && openPopup.getContentView() != null) {
            openPopup.getContentView().invalidate();
        }
        if (openMenu != null) openMenu.invalidate();
    }

    /** The location and altitude capsule on the home screen. */
    boolean isLocationPillEnabled() {
        return getSharedPreferences("theme_prefs", MODE_PRIVATE).getBoolean("location_pill_enabled", true);
    }

    void setLocationPillEnabled(boolean enabled) {
        getSharedPreferences("theme_prefs", MODE_PRIVATE).edit().putBoolean("location_pill_enabled", enabled).apply();
        updateLocationPill();
    }

    public void setWeatherWidgetEnabled(boolean enabled) {
        getSharedPreferences("theme_prefs", MODE_PRIVATE).edit().putBoolean("weather_widget_enabled", enabled).apply();
        if (weatherAirQualityView != null) {
            weatherAirQualityView.setVisibility(enabled ? View.VISIBLE : View.GONE);
        }
    }

    @Override
    protected void attachBaseContext(android.content.Context newBase) {
        super.attachBaseContext(LocaleContext.wrap(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        StandbyPhotoStore.cleanupOrphanedUploads(this);
        WallpaperUploadServer.cleanupOrphanedCustomWallpaperUploads(this);
        ProfileManager.cleanupOrphanedAvatarUploads(this);
        sInstance = new java.lang.ref.WeakReference<>(this);
        WatchTimer.listen(this);
        SoundEffects.init(this);
        SoundEffects.follow(getWindow().getDecorView());  // every arrow move on the home screen is heard
        // A fresh start (switched on, just installed, restarted) begins on Beranda, whatever was focused last.
        holdBerandaFocus = NavigationState.startAtHome;
        if (holdBerandaFocus) holdBerandaUntil = android.os.SystemClock.uptimeMillis() + 4000;
        setContentView(R.layout.activity_main);
        density = getResources().getDisplayMetrics().density;
        // config.xml, overlaid by config.json from a pushed theme (see Config and tools/theme.sh).
        Config cfg = Config.load(this);
        // One setting sizes both surfaces: the Dock holds this many apps and so does every Grid row.
        COLUMNS = DockPreferences.load(this).capacity;
        android.content.SharedPreferences navigationPrefs =
                getSharedPreferences(NavigationState.PREFS, MODE_PRIVATE);
        if (lastFocusedKey == null) {
            lastFocusedKey = NavigationState.normalizeFocusKey(
                    navigationPrefs.getString(NavigationState.HOME_FOCUS_KEY, null));
            lastFocused = Math.max(0, navigationPrefs.getInt(NavigationState.HOME_FOCUS_POSITION, 0));
        }
        lastFocusedDock = "dock".equals(navigationPrefs.getString(HOME_FOCUS_REGION, "grid"));
        lastDockFocusedKey = NavigationState.normalizeFocusKey(navigationPrefs.getString(HOME_DOCK_FOCUS_KEY, null));
        lastFocusWasTopPill = navigationPrefs.getBoolean(NavigationState.HOME_FOCUS_TOP_PILL, false);
        lastFocusedTopPillKey = NavigationState.normalizeTopPillKey(
                navigationPrefs.getString(NavigationState.HOME_FOCUS_TOP_PILL_KEY, null));
        reducedMotion = cfg.reducedMotion;
        liveTvPkg = cfg.liveTvPackage;
        liveTvAction = cfg.liveTvAction;
        inputAction = cfg.inputAction;
        sourcePanelService = cfg.sourcePanelService;
        sourcePanelAction = cfg.sourcePanelAction;

        root = findViewById(R.id.root);
        // The tiles' entrance plays once per TV boot. Android reclaims the launcher during long stays
        // in big apps; starting again then is a return to Home, not a first launch.
        long bootAt = System.currentTimeMillis() - android.os.SystemClock.elapsedRealtime();
        android.content.SharedPreferences launch = getSharedPreferences("launch", MODE_PRIVATE);
        if (Math.abs(launch.getLong("boot_at", 0) - bootAt) < 60_000) tilesAnimatedOnce = true;
        else launch.edit().putLong("boot_at", bootAt).apply();
        root.setBackgroundColor(cfg.backgroundColor);
        config = cfg;
        wallpapers = cfg.wallpapers;
        wallpaperIntervalMs = getWallpaperIntervalMs();
        placesMode = cfg.places;
        mainContent = findViewById(R.id.mainContent);
        ambient = findViewById(R.id.ambient);
        Backdrop.setWorker(wallDecoder, handler);
        heroShelf = findViewById(R.id.heroShelf);
        if (heroShelf != null) {
            heroShelf.addOnLayoutChangeListener((v, left, top, right, bottom,
                                                  oldLeft, oldTop, oldRight, oldBottom) -> {
                if (homeShelfAnchorReady && heroShown) v.setY(heroBottom - v.getHeight());
            });
        }
        heroName = findViewById(R.id.heroName);
        heroDesc = findViewById(R.id.heroDesc);
        heroWhere = findViewById(R.id.heroWhere);
        appsLabel = findViewById(R.id.appsLabel);
        int usable = getResources().getDisplayMetrics().widthPixels - Math.round(68 * density);
        heroMaxWidth = Math.round(usable * HERO_WIDTH_SHARE);
        heroNameMaxWidth = Math.round(usable * HERO_NAME_WIDTH_SHARE);
        if (heroName != null) heroName.setMaxWidth(heroNameMaxWidth);
        if (heroDesc != null) heroDesc.setMaxWidth(heroMaxWidth);

        String activeCat = reconcileActiveWallpaperCategoryForStartup();
        if ("Default".equalsIgnoreCase(activeCat)) {
            placesMode = false;
            wallpapers = getBundledDefaultWallpapers();
        } else if ("Custom".equalsIgnoreCase(activeCat)) {
            placesMode = false;
            File customDir = new File(getFilesDir(), "custom_wallpapers");
            File[] files = customDir.listFiles((dir, name) -> UploadFilePolicy.isSafeStoredImageName(name));
            boolean singleMode = getSharedPreferences("wallpaper_prefs", MODE_PRIVATE).getBoolean("custom_single_mode", false);
            String singleFile = getSharedPreferences("wallpaper_prefs", MODE_PRIVATE).getString("custom_single_file", null);
            if (singleMode && singleFile != null) {
                File sf = new File(customDir, singleFile);
                if (sf.exists() && sf.length() > 0) {
                    wallpapers = Collections.singletonList(sf);
                } else if (files != null && files.length > 0) {
                    Arrays.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
                    wallpapers = new ArrayList<>(Arrays.asList(files));
                }
            } else if (files != null && files.length > 0) {
                Arrays.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
                wallpapers = new ArrayList<>(Arrays.asList(files));
            } else if (cfg.wallpaperOnline && wallpapers.isEmpty()) {
                wallpapers = OnlineWallpapers.list(this);
            }
        } else {
            placesMode = false;
            List<File> catFiles = OnlineWallpapers.listByCategory(this, activeCat);
            if (!catFiles.isEmpty()) {
                wallpapers = catFiles;
            } else if ("Minimalist".equalsIgnoreCase(activeCat)) {
                // Do not silently show a non-OLED wallpaper while the selected OLED collection syncs.
                wallpapers = Collections.emptyList();
            } else if (cfg.wallpaperOnline && wallpapers.isEmpty()) {
                wallpapers = OnlineWallpapers.list(this);
            }
            if (wallpapers.isEmpty()) {
                new Thread(() -> {
                    OnlineWallpapers.syncCategory(getApplicationContext(), activeCat);
                    handler.post(() -> {
                        if (isDestroyed()) return;
                        List<File> fresh = OnlineWallpapers.listByCategory(MainActivity.this, activeCat);
                        if (!fresh.isEmpty()) {
                            wallpapers = fresh;
                            showNextWallpaper(false);
                        } else if ("Minimalist".equalsIgnoreCase(activeCat)) {
                            // A failed network fetch leaves a clean black OLED-safe background.
                            root.setBackgroundColor(android.graphics.Color.BLACK);
                            if (wallView != null) {
                                wallView.setImageDrawable(null);
                                wallView.setBackgroundColor(android.graphics.Color.BLACK);
                            }
                        }
                    });
                }, "wall-default-sync").start();
            }
        }
        if (!wallpapers.isEmpty()) showNextWallpaper(false);
        else if (cfg.wallpaper != null && !placesMode && !"Minimalist".equalsIgnoreCase(activeCat) && !"Default".equalsIgnoreCase(activeCat)) {
            queueWallpaperDecode(cfg.wallpaper, false, false, false);
        }
        else if ("Minimalist".equalsIgnoreCase(activeCat) || "Default".equalsIgnoreCase(activeCat)) {
            // Never fall back to a theme/legacy wallpaper when Default's bundled asset is unavailable.
            root.setBackgroundColor(android.graphics.Color.BLACK);
            if (wallView != null) {
                wallView.setImageDrawable(null);
                wallView.setBackgroundColor(android.graphics.Color.BLACK);
            }
            if ("Default".equalsIgnoreCase(activeCat)) {
                android.util.Log.e("TvHome", "Default wallpaper asset unavailable; showing safe black background");
            }
        }
        if (!isWallpaperDescEnabled() && heroShelf != null) {
            heroShelf.setVisibility(View.GONE);
            heroShelf.setAlpha(0f);
        }
        // The shelf grows and shrinks with the name and the description, so it hangs from its
        // bottom edge: every time it is measured, its top is worked out again. Positioning it by
        // the height it happened to have beforehand is what let a tall block run into the dock.
        heroShelf.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, orr, ob) -> {
            if (heroBottom > 0) v.setY(heroBottom - v.getHeight());
        });
        ampmView = findViewById(R.id.ampm);
        dateView = findViewById(R.id.date);
        updateDateAndPeriod();
        weatherAirQualityView = findViewById(R.id.weatherAirQuality);
        if (weatherAirQualityView != null) {
            weatherAirQualityView.setVisibility(isWeatherWidgetEnabled() ? View.VISIBLE : View.GONE);
            weatherAirQualityView.setOnClickListener(v -> {
                SoundEffects.playOpen();
                startActivity(new Intent(this, WeatherActivity.class));
            });
            // Single authoritative Weather/AQI DPAD listener. Keep its vertical destination
            // aligned with the Home graph: Weather/AQI DOWN enters the primary Dock row first.
            weatherAirQualityView.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                if (keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                    View locationPill = findViewById(R.id.locationPill);
                    if (locationPill != null && locationPill.isShown() && locationPill.requestFocus()) return true;
                    return true;
                }
                if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    if (btnHome != null && btnHome.isShown() && btnHome.requestFocus()) return true;
                    return false;
                }
                if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                    if (nowPlayingCard != null && nowPlayingCard.getVisibility() == View.VISIBLE) {
                        if (cardTrackInfo != null && cardTrackInfo.isShown() && cardTrackInfo.requestFocus()) return true;
                        if (nowPlayingCard.isShown() && nowPlayingCard.requestFocus()) return true;
                    }
                    focusDockFromHeader();
                    return true;
                }
                return false;
            });
        }
        updateWeatherAqi();
        WeatherAirQuality.syncIfDue(this, this::updateWeatherAqi);

        // Now Playing Widget Card
        nowPlayingCard = findViewById(R.id.nowPlayingCard);
        if (nowPlayingCard != null) {
            cardAlbumArt = findViewById(R.id.cardAlbumArt);
            cardTrackInfo = findViewById(R.id.cardTrackInfo);
            cardSubtitle = findViewById(R.id.cardSubtitle);
            cardTitle = findViewById(R.id.cardTitle);
            btnInlinePrev = findViewById(R.id.btnInlinePrev);
            btnInlinePlayPause = findViewById(R.id.btnInlinePlayPause);
            btnInlineNext = findViewById(R.id.btnInlineNext);
            btnInlineClose = findViewById(R.id.btnInlineClose);

            View.OnClickListener openDialogClick = v -> {
                SoundEffects.playSelect();
                showNowPlayingDialog();
            };
            if (cardAlbumArt != null) cardAlbumArt.setOnClickListener(openDialogClick);
            if (cardTrackInfo != null) cardTrackInfo.setOnClickListener(openDialogClick);

            if (btnInlinePlayPause != null) {
                btnInlinePlayPause.setOnClickListener(v -> {
                    SoundEffects.playSelect();
                    NowPlayingManager.togglePlayPause();
                    handler.postDelayed(() -> NowPlayingManager.updateCurrentMedia(MainActivity.this), 250);
                });
            }
            if (btnInlineNext != null) {
                btnInlineNext.setOnClickListener(v -> {
                    SoundEffects.playSelect();
                    NowPlayingManager.skipToNext();
                    handler.postDelayed(() -> NowPlayingManager.updateCurrentMedia(MainActivity.this), 300);
                });
            }
            if (btnInlinePrev != null) {
                btnInlinePrev.setOnClickListener(v -> {
                    SoundEffects.playSelect();
                    NowPlayingManager.skipToPrevious();
                    handler.postDelayed(() -> NowPlayingManager.updateCurrentMedia(MainActivity.this), 300);
                });
            }
            if (btnInlineClose != null) {
                btnInlineClose.setOnClickListener(v -> {
                    SoundEffects.playSelect();
                    disableNowPlaying();
                });
            }

            View.OnFocusChangeListener inlineFocus = (v, hasFocus) -> {
                if (hasFocus) SoundEffects.playNav();
            };
            if (cardAlbumArt != null) cardAlbumArt.setOnFocusChangeListener(inlineFocus);
            if (cardTrackInfo != null) cardTrackInfo.setOnFocusChangeListener(inlineFocus);
            if (btnInlinePrev != null) btnInlinePrev.setOnFocusChangeListener(inlineFocus);
            if (btnInlinePlayPause != null) btnInlinePlayPause.setOnFocusChangeListener(inlineFocus);
            if (btnInlineNext != null) btnInlineNext.setOnFocusChangeListener(inlineFocus);
            if (btnInlineClose != null) btnInlineClose.setOnFocusChangeListener(inlineFocus);

            View.OnKeyListener inlineKey = (v, keyCode, event) -> {
                if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                    focusDockFromHeader();
                    return true;
                }
                if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                    if (weatherAirQualityView != null && weatherAirQualityView.getVisibility() == View.VISIBLE) {
                        weatherAirQualityView.requestFocus();
                        return true;
                    }
                }
                return false;
            };
            if (cardAlbumArt != null) cardAlbumArt.setOnKeyListener(inlineKey);
            if (cardTrackInfo != null) cardTrackInfo.setOnKeyListener(inlineKey);
            if (btnInlinePrev != null) btnInlinePrev.setOnKeyListener(inlineKey);
            if (btnInlinePlayPause != null) btnInlinePlayPause.setOnKeyListener(inlineKey);
            if (btnInlineNext != null) btnInlineNext.setOnKeyListener(inlineKey);
            if (btnInlineClose != null) btnInlineClose.setOnKeyListener(inlineKey);
        }
        NowPlayingManager.init(this);
        nowPlayingListener = this::updateNowPlayingUi;
        NowPlayingManager.registerListener(nowPlayingListener);

        islamicShelf = findViewById(R.id.islamicShelf);
        if (islamicShelf != null) {
            islamicShelf.addOnLayoutChangeListener((v, left, top, right, bottom,
                                                     oldLeft, oldTop, oldRight, oldBottom) -> {
                // Keep the panel's bottom anchor fixed when Ayah/prayer content changes height.
                applyIslamicShelfPosition();
            });
            GradientDrawable islamicScrim = new GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    new int[]{0x00000000, 0x12000000, 0x26000000});
            islamicScrim.setCornerRadius(10f * density);
            islamicShelf.setBackground(islamicScrim);
        }
        applyHomeShelfSafeMargins();
        if (islamicShelf != null) {
            ayahBlock = findViewById(R.id.ayahBlock);
            ayahLabel = findViewById(R.id.ayahLabel);
            ayahArabic = findViewById(R.id.ayahArabic);
            ayahText = findViewById(R.id.ayahText);
            ayahOpenHint = findViewById(R.id.ayahOpenHint);
            prayerHeader = findViewById(R.id.prayerHeader);

            if (ayahBlock != null) {
                // The preview is display-only: never place the DPAD focus halo around the full Ayat card.
                ayahBlock.setFocusable(false);
                ayahBlock.setClickable(false);
            }
            if (ayahOpenHint != null) {
                ayahOpenHint.setText(R.string.daily_ayah_open);
                ayahOpenHint.setFocusable(true);
                ayahOpenHint.setClickable(true);
                ayahOpenHint.setOnClickListener(v -> showDailyAyahDialog());
                ayahOpenHint.setOnKeyListener((v, keyCode, event) -> {
                    if (event.getAction() != KeyEvent.ACTION_DOWN) return true;
                    if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                        if (btnAssistant != null && btnAssistant.isShown()) btnAssistant.requestFocus();
                        return true;
                    }
                    if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                        View prayerHeader = findViewById(R.id.prayerHeader);
                        if (prayerHeader != null && prayerHeader.isShown()) prayerHeader.requestFocus();
                        return true;
                    }
                    if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER
                            || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER) {
                        v.performClick();
                        return true;
                    }
                    return keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT;
                });
                ayahOpenHint.setBackground(TvFocusIndicator.createRoundedStateBackground(
                        density, 6f, 0x223F4A55, TvUiTokens.FOCUS_HALO,
                        0x223F4A55, TvUiTokens.FOCUS_BORDER));
                ayahOpenHint.setOnFocusChangeListener((v, hasFocus) -> {
                    if (hasFocus) SoundEffects.playNav();
                });
            }

            int uWidth = getResources().getDisplayMetrics().widthPixels - Math.round(68 * density);
            int iMaxWidth = Math.round(uWidth * 0.46f);
            if (ayahArabic != null) ayahArabic.setMaxWidth(iMaxWidth);
            if (ayahText != null) ayahText.setMaxWidth(iMaxWidth);

            lblSubuh = findViewById(R.id.lblSubuh);
            lblSyuruk = findViewById(R.id.lblSyuruk);
            lblZohor = findViewById(R.id.lblZohor);
            lblAsar = findViewById(R.id.lblAsar);
            lblMaghrib = findViewById(R.id.lblMaghrib);
            lblIsyak = findViewById(R.id.lblIsyak);

            timeSubuh = findViewById(R.id.timeSubuh);
            timeSyuruk = findViewById(R.id.timeSyuruk);            timeZohor = findViewById(R.id.timeZohor);            timeAsar = findViewById(R.id.timeAsar);
            timeMaghrib = findViewById(R.id.timeMaghrib);
            timeIsyak = findViewById(R.id.timeIsyak);

            updateIslamicShelf();
        }

        btnWifi = findViewById(R.id.btnWifi);
        if (!cfg.showNetworkPill) btnWifi.setVisibility(View.GONE);
        shamsiDate = findViewById(R.id.shamsiDate);
        shamsi = cfg.shamsiDate;
        if (shamsi) {
            shamsiDate.setVisibility(View.VISIBLE);
            TextView date = findViewById(R.id.date);
            date.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            date.setPadding(0, (int) (4 * density), 0, 0);
        }
        prayerPopup = new PrayerPopup(this);
        prayerTimesView = findViewById(R.id.prayerTimes);
        if (prayerTimesView != null) {
            prayerTimesView.setOnClickListener(v -> prayerPopup.showPrayerPopup());
            prayerTimesView.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    View inputs = findViewById(R.id.btnInputs);
                    View wifi = findViewById(R.id.btnWifi);
                    View settings = findViewById(R.id.btnSettings);
                    if (inputs != null && inputs.getVisibility() == View.VISIBLE) inputs.requestFocus();
                    else if (wifi != null && wifi.getVisibility() == View.VISIBLE) wifi.requestFocus();
                    else if (settings != null) settings.requestFocus();
                    return true;
                }
                if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                    focusLastTile();
                    return true;
                }
                if (keyCode == KeyEvent.KEYCODE_DPAD_UP) return true;
                if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
                    prayerPopup.showPrayerPopup();
                    return true;
                }
                return false;
            });
        }

        // The Waktu Sholat heading is the single Home DPAD/click target.
        // The six Subuh–Isya cells remain display-only and never receive focus.
        View prayerHeaderView = findViewById(R.id.prayerHeader);
        if (prayerHeaderView != null) {
            prayerHeaderView.setFocusable(true);
            prayerHeaderView.setClickable(true);
            prayerHeaderView.setOnClickListener(v -> prayerPopup.showPrayerPopup());
            prayerHeaderView.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    View inputs = findViewById(R.id.btnInputs);
                    View wifi = findViewById(R.id.btnWifi);
                    View settings = findViewById(R.id.btnSettings);
                    if (inputs != null && inputs.getVisibility() == View.VISIBLE) inputs.requestFocus();
                    else if (wifi != null && wifi.getVisibility() == View.VISIBLE) wifi.requestFocus();
                    else if (settings != null) settings.requestFocus();
                    return true;
                }
                if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                    // The prayer heading is the final upper-shelf stop; enter the primary Dock row.
                    focusDockFromHeader();
                    return true;
                }
                if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                    if (ayahOpenHint != null && ayahOpenHint.isShown() && ayahOpenHint.requestFocus()) return true;
                    if (btnAssistant != null && btnAssistant.isShown()) btnAssistant.requestFocus();
                    return true;
                }
                if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER
                        || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER || keyCode == KeyEvent.KEYCODE_BUTTON_A) {
                    v.performClick();
                    return true;
                }
                return false;
            });
            prayerHeaderView.setBackground(TvFocusIndicator.createRoundedStateBackground(
                    density, 8f, 0x00000000, TvUiTokens.FOCUS_HALO,
                    0x00000000, TvUiTokens.FOCUS_BORDER));
            prayerHeaderView.setOnFocusChangeListener((v, hasFocus) -> {
                if (hasFocus) SoundEffects.playNav();
            });
        }
        View prayerTableView = findViewById(R.id.prayerTable);
        if (prayerTableView != null) {
            prayerTableView.setFocusable(false);
            prayerTableView.setClickable(false);
            prayerTableView.setOnClickListener(null);
            prayerTableView.setOnKeyListener(null);
            prayerTableView.setBackground(null);
            prayerTableView.setOnFocusChangeListener(null);
        }
        updatePrayerTimes();
        PrayerTimes.syncIfDue(this, this::updatePrayerTimes);
        vpnApp = cfg.vpnApp;
        moduleCards = cfg.moduleCards;
        hiddenApps = new HashSet<>(cfg.hiddenApps);

        grid = findViewById(R.id.grid);
        gridWrap = findViewById(R.id.gridWrap);
        gridBasePaddingTop = grid.getPaddingTop();
        gridBasePaddingBottom = grid.getPaddingBottom();
        grid.setLayoutManager(new FocusControlledGridLayoutManager(this, COLUMNS));
        grid.setHasFixedSize(true);
        grid.setItemAnimator(null);
        Backdrop.watch(grid);

        // Dock is a sibling surface inside the same clipped/fade-aware host, not a row in the App Grid.
        dockRecycler = new CarouselRecyclerView(this);
        dockRecycler.setHasFixedSize(true);
        dockRecycler.setItemAnimator(null);
        dockRecycler.setClipChildren(false);
        dockRecycler.setClipToPadding(false);
        dockRecycler.setFocusable(true);
        dockRecycler.setOverScrollMode(View.OVER_SCROLL_NEVER);
        gridWrap.addView(dockRecycler, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        Backdrop.watch(dockRecycler);
        setUpGlider();
        // Glider is the sole app/Dock focus cursor. DockDecoration paints that same
        // Glider above the tray; Grid focus is painted by the root Glider. No per-card cursor.
        // Preserve one shared glass capsule for Home/Profile/Settings.
        // Each focusable header control paints the same moving Glider after its glass surface
        // and before its own text/icon content, so no capsule can cover the focus indicator.
        // Individual tabs below remain independent focus/click targets with transparent backgrounds.
        View navCapsule = findViewById(R.id.navPill);
        if (navCapsule != null) {
            navCapsule.setBackground(UniversalGlassMaterial.homeCapsule(this, density, 20f,
                    TvUiTokens.POPUP_SURFACE, TvUiTokens.BORDER));
            glider.addCompanion(navCapsule);
        }
        // One restrained glass surface unifies the prayer timetable and Ayat Pilihan.
        // Background-only treatment: keep shelf bounds, child layout, text, RTL and spacing unchanged.
        View islamicGlassPanel = findViewById(R.id.islamicShelf);
        if (islamicGlassPanel != null) {
            islamicGlassPanel.setBackground(new GlassDrawable(
                    islamicGlassPanel, 18f * density, density, null, 0.55f));
            Backdrop.watch(islamicGlassPanel);
        }
        for (int id : new int[]{R.id.locationPill, R.id.weatherAirQuality, R.id.btnInputs,
                R.id.btnWifi, R.id.btnAssistant, R.id.btnHome, R.id.btnCandyBox, R.id.btnSettings}) {
            View pill = findViewById(id);
            if (pill == null) continue;
            boolean navigationTab = id == R.id.btnHome || id == R.id.btnCandyBox
                    || id == R.id.btnSettings;
            if (navigationTab) {
                // Paint the same moving Glider inside each tab's own drawing pass:
                // above the shared capsule surface, but below the tab's icon and label.
                pill.setBackground(new GliderFocusDrawable(pill, glider));
            } else {
                // Compose the focus layer after the capsule glass and before the view's content.
                boolean silverCyanTarget = id == R.id.locationPill
                        || id == R.id.weatherAirQuality || id == R.id.btnWifi
                        || id == R.id.btnAssistant;
                Drawable glassBackground = silverCyanTarget
                        ? UniversalGlassMaterial.homeCapsule(this, density, 20f,
                                TvUiTokens.POPUP_SURFACE, TvUiTokens.BORDER)
                        : UniversalGlassMaterial.surface(this, density, 20f,
                                TvUiTokens.POPUP_SURFACE, TvUiTokens.BORDER);
                pill.setBackground(new android.graphics.drawable.LayerDrawable(
                        new Drawable[]{glassBackground, new GliderFocusDrawable(pill, glider)}));
            }
            glider.addCompanion(pill);
            pill.setOnFocusChangeListener((v, has) -> {
                if (has) {
                    // Any header focus supersedes a deferred Grid target.
                    gridFocusRequestGeneration++;
                    moveTopHighlight(v);
                    // Keep each tab's measured segment geometry stable inside the unified capsule.
                }
            });
        }
        if (prayerTimesView != null) {
            prayerTimesView.setOnFocusChangeListener((v, has) -> {
                if (has) {
                    SoundEffects.playNav();
                    glider.hide();
                }
            });
        }
        // The apps rise into place on the first launch after the TV starts, and only then. Setting
        // the animation arms it for the grid's first draw, so on any later fresh start (Android
        // closing Home while an app was open) it is not set at all: armed, it drew the dock's tray
        // empty while the apps faded in.
        if (!tilesAnimatedOnce && isIconAnimationsEnabled()) {
            int enterAnim = reducedMotion ? R.anim.tile_enter_reduced : R.anim.tile_enter;
            float enterDelay = reducedMotion ? 0f : 0.06f;
            grid.setLayoutAnimation(new LayoutAnimationController(
                    AnimationUtils.loadAnimation(this, enterAnim), enterDelay));
        }
        adapter = new AppAdapter(this, this, COLUMNS, cfg);
        grid.setAdapter(adapter);
        dockAdapter = new DockAdapter(this, adapter, this, reducedMotion);
        dockRecycler.setAdapter(dockAdapter);
        dockRecycler.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            int measuredWidth = Math.max(0, right - left);
            if (dockAdapter != null && measuredWidth > 0) dockAdapter.setHorizontalViewportWidth(measuredWidth);
            if (left != oldLeft || top != oldTop || right != oldRight || bottom != oldBottom) {
                homeShelfAnchorReady = false;
                // The Islamic shelf is visible on the first Home frame too; its measured
                // Dock anchor must not depend on whether a Dock tile has gained focus.
                updateHomeShelfAnchor();
            }
        });
        applyDockLayout();
        glider.addCompanion(dockRecycler, tray.gliderArea);
        holdFirstFrame();

        // Recalculate the two independent regions when the host receives a new size.
        gridWrap.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            // One geometry owner handles both hosts. In Classic mode this updates only the
            // measured spacer; it must not rebuild the Dock adapter during a layout callback.
            parkDock();
            updateTopFade();
            if (l != ol || t != ot || r != or || b != ob) {
                homeShelfAnchorReady = false;
                updateHomeShelfAnchor();
            }
        });
        // Resolve the bottom anchor during initial layout, before the first Dock focus event.
        root.post(this::updateHomeShelfAnchor);
        grid.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> updateTopFade());

        // Keep the glass glued to its tile while the grid scrolls.
        grid.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                updateTopFade();
                if (!glassShown) return;
                if (isCurrentFocusInside(dockRecycler)) {
                    // Keep the Dock's focus shape on the Dock: Grid content moving under it is not its own.
                    syncFocusedDockGlider();
                } else {
                    glider.scrolled(dy);
                }
            }
        });

        btnInputs = findViewById(R.id.btnInputs);
        btnAssistant = findViewById(R.id.btnAssistant);
        btnHome = findViewById(R.id.btnHome);
        btnCandyBox = findViewById(R.id.btnCandyBox);
        View btnSettings = findViewById(R.id.btnSettings);
        updateHeaderTabLabels();
        updateLocationPill();
        if (btnHome != null) btnHome.setOnClickListener(v -> updateHomeTabIndicator());
        if (btnInputs != null) btnInputs.setOnClickListener(v -> showInputs());
        if (btnWifi != null) {
            btnWifi.setOnClickListener(v -> showWifiPopup());
            btnWifi.setOnLongClickListener(v -> {
                open(systemIntent(Settings.ACTION_WIFI_SETTINGS));
                return true;
            });
        }
        if (btnAssistant != null) {
            btnAssistant.setOnClickListener(v -> triggerGoogleAssistant());
        }
        if (btnCandyBox != null) {
            btnCandyBox.setOnClickListener(v -> showCandyBoxPopup());
            updateTopBarUserIcon();
        }
        if (btnSettings != null) {
            btnSettings.setOnClickListener(v -> showQuickControlPopup());
            btnSettings.setOnLongClickListener(v -> {
                if (moduleCards) {
                    showModuleCards();
                    return true;
                }
                openSystemSettings(systemIntent(Settings.ACTION_SETTINGS));
                return true;
            });
        }

        // Owner-defined Home DPAD graph:
        // Header DOWN -> primary Dock row; Dock DOWN -> matching overflow Grid column.
        // Grid UP -> matching Dock column; Dock UP -> top shelf.
        // Home LEFT -> Location DOWN -> Weather/AQI DOWN -> primary Dock row.
        // Mic DOWN -> Ayah -> Prayer timetable -> primary Dock row. Inputs remains an optional branch.
        View locationPill = findViewById(R.id.locationPill);
        if (locationPill != null) locationPill.setOnClickListener(v -> showPrayerZoneDialog());
        View.OnKeyListener pillKeys = (v, keyCode, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
            int id = v.getId();
            if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER
                    || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER) {
                v.performClick();
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                if (id == R.id.btnWifi && btnInputs != null && btnInputs.isShown()
                        && btnInputs.requestFocus()) return true;
                if (id == R.id.btnAssistant && btnWifi != null && btnWifi.isShown()
                        && btnWifi.requestFocus()) return true;
                if (id == R.id.btnInputs && btnSettings != null && btnSettings.requestFocus()) return true;
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                if (id == R.id.locationPill && weatherAirQualityView != null
                        && weatherAirQualityView.isShown() && weatherAirQualityView.requestFocus()) return true;
                if (id == R.id.btnAssistant) {
                    if (ayahOpenHint != null && ayahOpenHint.isShown() && ayahOpenHint.requestFocus()) return true;
                }
                if (id == R.id.btnInputs && btnWifi != null && btnWifi.isShown()
                        && btnWifi.requestFocus()) return true;
                // The Dock is the primary visible app row; do not reveal the overflow Grid
                // directly from a header capsule.
                focusDockFromHeader();
                return true;
            }
            View target = null;
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                if (id == R.id.locationPill) return true;
                if (id == R.id.btnHome) target = locationPill;
                else if (id == R.id.btnCandyBox) target = btnHome;
                else if (id == R.id.btnSettings) target = btnCandyBox;
                else if (id == R.id.btnWifi) target = btnSettings;
                else if (id == R.id.btnAssistant) target = btnWifi;
                else if (id == R.id.btnInputs) target = btnSettings;
                else return false;
            } else if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                if (id == R.id.locationPill || id == R.id.weatherAirQuality) target = btnHome;
                else if (id == R.id.btnHome) target = btnCandyBox;
                else if (id == R.id.btnCandyBox) target = btnSettings;
                else if (id == R.id.btnSettings)
                    target = btnWifi != null && btnWifi.isShown() ? btnWifi : btnAssistant;
                else if (id == R.id.btnWifi) target = btnAssistant;
                else if (id == R.id.btnInputs)
                    target = btnWifi != null && btnWifi.isShown() ? btnWifi : btnAssistant;
                else if (id == R.id.btnAssistant) return true;
                else return false;
            } else {
                return false;
            }
            return target != null && target.isShown() && target.requestFocus();
        };
        if (locationPill != null) locationPill.setOnKeyListener(pillKeys);
        if (btnHome != null) btnHome.setOnKeyListener(pillKeys);
        if (btnCandyBox != null) btnCandyBox.setOnKeyListener(pillKeys);
        if (btnSettings != null) btnSettings.setOnKeyListener(pillKeys);
        if (btnInputs != null) btnInputs.setOnKeyListener(pillKeys);
        if (btnWifi != null) btnWifi.setOnKeyListener(pillKeys);
        if (btnAssistant != null) btnAssistant.setOnKeyListener(pillKeys);
        // Weather/AQI key handling is installed once during widget initialization above.
        // Do not register another listener here: View.setOnKeyListener replaces the previous one.

        // Measure the actual clock/date content edge, not leftBlock's constrained RelativeLayout
        // bounds. Using leftBlock.getRight() here can make the center navigation collapse to 0px.
        View leftHeader = findViewById(R.id.leftBlock);
        View dateHeader = findViewById(R.id.dateBlock);
        View rightHeader = findViewById(R.id.topButtons);
        View navHeader = findViewById(R.id.navPill);
        ViewGroup headerRow = leftHeader != null && leftHeader.getParent() instanceof ViewGroup
                ? (ViewGroup) leftHeader.getParent() : null;
        View.OnLayoutChangeListener headerMetricsListener =
                (v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) ->
                        root.post(this::applyHeaderWidths);
        if (headerRow != null) headerRow.addOnLayoutChangeListener(headerMetricsListener);
        if (leftHeader != null) leftHeader.addOnLayoutChangeListener(headerMetricsListener);
        if (dateHeader != null) dateHeader.addOnLayoutChangeListener(headerMetricsListener);
        if (rightHeader != null) rightHeader.addOnLayoutChangeListener(headerMetricsListener);
        if (navHeader != null) navHeader.addOnLayoutChangeListener(headerMetricsListener);
        root.post(this::applyHeaderWidths);

        // Hide the glass when focus leaves the tiles.
        getWindow().getDecorView().getViewTreeObserver().addOnGlobalFocusChangeListener((oldF, newF) -> {
            if (newF != null && newF == gridWrap) return; // Move Mode is holding focus between two tiles.
            boolean onTile = newF != null && newF.getId() == R.id.card;
            // Any non-Grid focus destination supersedes queued Grid/resume restoration work.
            if (newF != null && !onTile) gridFocusRequestGeneration++;
            if (newF != null && isTopPill(newF)) {
                String pillKey = topPillKeyForView(newF);
                if (pillKey != null) {
                    lastFocusWasTopPill = true;
                    lastFocusedTopPillKey = pillKey;
                    getSharedPreferences(NavigationState.PREFS, MODE_PRIVATE).edit()
                            .putBoolean(NavigationState.HOME_FOCUS_TOP_PILL, true)
                            .putString(NavigationState.HOME_FOCUS_TOP_PILL_KEY, pillKey).apply();
                }
            } else if (newF != null && !onTile) {
                lastFocusWasTopPill = false;
                lastFocusedTopPillKey = null;
                getSharedPreferences(NavigationState.PREFS, MODE_PRIVATE).edit()
                        .putBoolean(NavigationState.HOME_FOCUS_TOP_PILL, false)
                        .remove(NavigationState.HOME_FOCUS_TOP_PILL_KEY).apply();
            }
            if (newF != null && !onTile) lastNavSoundKey = null;
            if (!onTile) hideGlass();
            if (!onTile && (newF == null || !(isTopPill(newF) || inMenu(newF)))) glider.hide();
        });

        packageFilter.addAction(Intent.ACTION_PACKAGE_ADDED);
        packageFilter.addAction(Intent.ACTION_PACKAGE_REMOVED);
        packageFilter.addAction(Intent.ACTION_PACKAGE_CHANGED);
        packageFilter.addDataScheme("package");

        ConnectivityManager cm = getSystemService(ConnectivityManager.class);
        TvInputManager tim = tvInputManagerOrNull();
        if (tim != null) tim.registerCallback(inputCallback, handler);
        if (cm != null) {
            cm.registerDefaultNetworkCallback(networkCallback);
            cm.registerNetworkCallback(new NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
                    .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                    .build(), vpnCallback);
        }

        // Silent background update check after 5 seconds on launch

        if (getIntent() != null && getIntent().getBooleanExtra(EXTRA_OPEN_INPUTS, false)) {
            getIntent().removeExtra(EXTRA_OPEN_INPUTS);
            handler.postDelayed(() -> {
                if (!isFinishing() && !isDestroyed()) {
                    if (screensaverActive) dismissScreensaver();
                    showInputs();
                }
            }, 180);
        }
        if (getIntent() != null && getIntent().getBooleanExtra("open_settings", false)) {
            getIntent().removeExtra("open_settings");
            handler.postDelayed(() -> {
                if (!isFinishing() && !isDestroyed()) {
                    if (screensaverActive) dismissScreensaver();
                    showSettingsPopup();
                }
            }, 180);
        }
        if (getIntent() != null && getIntent().getBooleanExtra("open_candy_box", false)) {
            handler.postDelayed(() -> {
                if (screensaverActive) dismissScreensaver();
                showCandyBoxPopup();
            }, 100);
        }
        if (getIntent() != null && getIntent().getBooleanExtra("open_azan_settings", false)) {
            handler.postDelayed(() -> {
                if (screensaverActive) dismissScreensaver();
                showAzanSettingsDialog();
            }, 100);
        }
        if (getIntent() != null && getIntent().getBooleanExtra("open_clean_cache", false)) {
            handler.postDelayed(() -> {
                if (screensaverActive) dismissScreensaver();
                showCleanTvCacheDialog();
            }, 100);
        }
        if (getIntent() != null && getIntent().getBooleanExtra("open_wallpaper", false)) {
            handler.postDelayed(() -> {
                if (screensaverActive) dismissScreensaver();
                showWallpaperDialog();
            }, 100);
        }
        if (getIntent() != null && getIntent().getBooleanExtra("open_now_playing", false)) {
            handler.postDelayed(() -> {
                if (screensaverActive) dismissScreensaver();
                showNowPlayingDialog();
            }, 100);
        }
    }

    /**
     * A theme's full-screen picture behind everything. Decoded once, downsampled to the screen so a 4K
     * JPEG costs a 1080p bitmap at most (about 8 MB), which is the price of a wallpaper on a 1 GB TV.
     */
    private android.graphics.Bitmap decodeWallpaper(File file) {
        try {
            android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
            android.graphics.BitmapFactory.Options opts = new android.graphics.BitmapFactory.Options();
            opts.inJustDecodeBounds = true;
            android.graphics.BitmapFactory.decodeFile(file.getPath(), opts);
            int sample = 1;
            while (opts.outWidth / (sample * 2) >= dm.widthPixels && opts.outHeight / (sample * 2) >= dm.heightPixels) sample *= 2;
            opts.inJustDecodeBounds = false;
            opts.inSampleSize = sample;
            opts.inPreferredConfig = android.graphics.Bitmap.Config.RGB_565;
            return android.graphics.BitmapFactory.decodeFile(file.getPath(), opts);
        } catch (Exception | OutOfMemoryError e) {
            // A bad or huge picture must never take the home screen down; the plain colour stays.
            return null;
        }
    }

    /**
     * Decode and optionally blur away from the UI thread. A generation token coalesces rapid
     * selection changes: stale queued work exits before decoding and stale completed bitmaps are
     * released rather than being posted to a destroyed or superseded Home screen.
     */
    private void queueWallpaperDecode(File file, boolean fade, boolean prepareBlur, boolean updatePlace) {
        if (file == null) return;
        final long generation = wallpaperRequestGeneration.incrementAndGet();
        final android.util.DisplayMetrics metrics = getResources().getDisplayMetrics();
        final int screenW = metrics.widthPixels;
        final int screenH = metrics.heightPixels;
        final int multiply = placesMode ? 0xFF7A7A7A : 0;
        try {
            wallDecoder.execute(() -> {
                if (Thread.currentThread().isInterrupted()
                        || generation != wallpaperRequestGeneration.get()) return;
                android.graphics.Bitmap bmp = decodeWallpaper(file);
                if (bmp == null) {
                    android.util.Log.w("TvHome", "Wallpaper decode failed: " + file.getName());
                    return;
                }
                android.graphics.Bitmap blur = null;
                if (prepareBlur && isGlassEffectsEnabled()) {
                    blur = Backdrop.blur(bmp, screenW, screenH, multiply);
                }
                if (Thread.currentThread().isInterrupted()
                        || generation != wallpaperRequestGeneration.get()) {
                    if (!bmp.isRecycled()) bmp.recycle();
                    if (blur != null && !blur.isRecycled()) blur.recycle();
                    return;
                }
                final android.graphics.Bitmap readyBitmap = bmp;
                final android.graphics.Bitmap readyBlur = blur;
                boolean posted = handler.post(() -> {
                    if (isDestroyed() || generation != wallpaperRequestGeneration.get()) {
                        if (!readyBitmap.isRecycled()) readyBitmap.recycle();
                        if (readyBlur != null && !readyBlur.isRecycled()) readyBlur.recycle();
                        return;
                    }
                    setWallpaper(readyBitmap, fade, readyBlur);
                    if (updatePlace) setPlace(file);
                });
                if (!posted) {
                    if (!readyBitmap.isRecycled()) readyBitmap.recycle();
                    if (readyBlur != null && !readyBlur.isRecycled()) readyBlur.recycle();
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException e) {
            android.util.Log.w("TvHome", "Wallpaper decode skipped because Home is shutting down", e);
        }
    }

    /** Loads the QR-upload preview off the UI thread and discards it if the dialog/request is stale. */
    private void queueWallpaperThumbnail(File file) {
        final ImageView target = qrImageView;
        if (file == null || target == null) return;
        final long generation = wallpaperThumbnailGeneration.incrementAndGet();
        try {
            wallDecoder.execute(() -> {
                if (Thread.currentThread().isInterrupted()
                        || generation != wallpaperThumbnailGeneration.get()) return;
                android.graphics.Bitmap thumb = decodeWallpaper(file);
                if (thumb == null) return;
                if (Thread.currentThread().isInterrupted()
                        || generation != wallpaperThumbnailGeneration.get()) {
                    if (!thumb.isRecycled()) thumb.recycle();
                    return;
                }
                boolean posted = handler.post(() -> {
                    if (isDestroyed() || generation != wallpaperThumbnailGeneration.get()
                            || qrImageView != target || qrUploadDialog == null || !qrUploadDialog.isShowing()) {
                        if (!thumb.isRecycled()) thumb.recycle();
                        return;
                    }
                    target.setImageBitmap(thumb);
                    target.setScaleType(ImageView.ScaleType.CENTER_CROP);
                });
                if (!posted && !thumb.isRecycled()) thumb.recycle();
            });
        } catch (java.util.concurrent.RejectedExecutionException e) {
            android.util.Log.d("TvHome", "Wallpaper preview skipped because Home is shutting down");
        }
    }

    /** Puts a picture behind everything, cross-fading from the previous one when asked. */
    private void setWallpaper(android.graphics.Bitmap bmp, boolean fade) {
        setWallpaper(bmp, fade, null);
    }

    /** With {@code blur} made in advance, the glass changes in step with the picture. */
    private void setWallpaper(android.graphics.Bitmap bmp, boolean fade, android.graphics.Bitmap blur) {
        if (bmp == null) return;
        if (wallView == null) {
            wallView = new android.widget.ImageView(this);
            wallView.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
            // Photos are bright: dim them so the clock, names and tiles stay readable.
            if (placesMode) wallView.setColorFilter(0xFF7A7A7A, android.graphics.PorterDuff.Mode.MULTIPLY);
            root.addView(wallView, 0, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            ensureWeatherOverlayView();
        }
        android.graphics.Bitmap old = wallBitmap;
        wallBitmap = bmp;
        if (fade && old != null && !reducedMotion) {
            android.graphics.drawable.TransitionDrawable t = new android.graphics.drawable.TransitionDrawable(new android.graphics.drawable.Drawable[]{
                    new android.graphics.drawable.BitmapDrawable(getResources(), old),
                    new android.graphics.drawable.BitmapDrawable(getResources(), bmp)});
            t.setCrossFadeEnabled(true);
            wallView.setImageDrawable(t);
            t.startTransition(800);
            // The glass fades to the new picture over the same 800 ms as the wallpaper itself.
            if (blur != null) Backdrop.present(blur, 800);
            else blurBackdrop(bmp);
            // Drop the old picture once the fade is done, so only one 1080p bitmap stays in memory.
            handler.postDelayed(() -> {
                if (wallBitmap == bmp) wallView.setImageBitmap(bmp);
            }, 900);
        } else {
            wallView.setImageBitmap(bmp);
            if (blur != null) Backdrop.present(blur, 0);
            else blurBackdrop(bmp);
        }
        // An opaque picture covers the whole screen, so the black window and the plain background
        // under it are never seen. Painting them anyway cost two full-screen passes on every frame,
        // and this TV's graphics chip, not the app, is what holds each frame back.
        if (!bmp.hasAlpha()) {
            root.setBackground(null);
            getWindow().setBackgroundDrawable(null);
        }
    }

    /** Hands the picture now on screen to the glass, which blurs it once, off the main thread. */
    private void blurBackdrop(android.graphics.Bitmap bmp) {
        if (!isGlassEffectsEnabled()) return;
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        Backdrop.update(bmp, dm.widthPixels, dm.heightPixels, placesMode ? 0xFF7A7A7A : 0, wallDecoder, handler);
    }

    int getWallpaperIntervalMinutes() {
        return getSharedPreferences("wallpaper_prefs", MODE_PRIVATE).getInt("wallpaper_interval_minutes", 5);
    }

    String getWallpaperIntervalSummary() {
        int min = getWallpaperIntervalMinutes();
        if (min == 0) return getString(R.string.wallpaper_interval_manual);
        return min == 60 ? getString(R.string.one_hour_label) : getString(R.string.minutes_label, min);
    }

    private long getWallpaperIntervalMs() {
        int min = getWallpaperIntervalMinutes();
        if (min <= 0) return 0;
        return min * 60_000L;
    }

    boolean isWallpaperDescEnabled() {
        return getSharedPreferences("wallpaper_prefs", MODE_PRIVATE).getBoolean("show_wallpaper_desc", true);
    }

    private void setWallpaperDescEnabled(boolean enabled) {
        getSharedPreferences("wallpaper_prefs", MODE_PRIVATE).edit().putBoolean("show_wallpaper_desc", enabled).apply();
    }

    /** Shows the next picture from the wallpapers folder; the position survives restarts. */
    private void showNextWallpaper(boolean fade) {
        if (wallpapers == null || wallpapers.isEmpty()) return;
        android.content.SharedPreferences prefs = getSharedPreferences("wallpaper", MODE_PRIVATE);
        int last = prefs.getInt("index", -1);
        boolean shuffle = getSharedPreferences("wallpaper_prefs", MODE_PRIVATE).getBoolean("shuffle_mode", true);
        int next;
        String selectedFileName;
        if (shuffle && wallpapers.size() > 1) {
            List<String> fileNames = new ArrayList<>();
            for (File wallpaper : wallpapers) fileNames.add(wallpaper.getName());

            android.content.SharedPreferences shufflePrefs = getSharedPreferences("wallpaper_prefs", MODE_PRIVATE);
            String previousFile = shufflePrefs.getString("shuffle_last_file", "");
            List<String> cycle = new ArrayList<>();
            int position = 0;
            boolean validCycle = false;
            String storedCycle = shufflePrefs.getString("shuffle_cycle", null);
            if (storedCycle != null) {
                try {
                    org.json.JSONArray json = new org.json.JSONArray(storedCycle);
                    for (int i = 0; i < json.length(); i++) cycle.add(json.getString(i));
                    position = shufflePrefs.getInt("shuffle_position", 0);
                    validCycle = cycle.size() == fileNames.size()
                            && new HashSet<>(cycle).size() == fileNames.size()
                            && new HashSet<>(cycle).equals(new HashSet<>(fileNames))
                            && position >= 0 && position < cycle.size();
                } catch (org.json.JSONException ignored) {
                    validCycle = false;
                }
            }

            if (!validCycle) {
                cycle = WallpaperShuffle.newCycle(fileNames, previousFile, new java.util.Random());
                org.json.JSONArray json = new org.json.JSONArray();
                for (String name : cycle) json.put(name);
                shufflePrefs.edit().putString("shuffle_cycle", json.toString())
                        .putInt("shuffle_position", 0).apply();
                position = 0;
            }

            selectedFileName = cycle.get(position);
            next = fileNames.indexOf(selectedFileName);
            if (next < 0) {
                // A file changed while the list was being refreshed; rebuild once from the live list.
                cycle = WallpaperShuffle.newCycle(fileNames, previousFile, new java.util.Random());
                selectedFileName = cycle.get(0);
                next = fileNames.indexOf(selectedFileName);
                org.json.JSONArray json = new org.json.JSONArray();
                for (String name : cycle) json.put(name);
                shufflePrefs.edit().putString("shuffle_cycle", json.toString())
                        .putInt("shuffle_position", 1).apply();
            } else {
                shufflePrefs.edit().putInt("shuffle_position", position + 1).apply();
            }
        } else {
            next = (last + 1) % wallpapers.size();
            selectedFileName = wallpapers.get(next).getName();
        }
        prefs.edit().putInt("index", next).apply();
        getSharedPreferences("wallpaper_prefs", MODE_PRIVATE).edit()
                .putString("shuffle_last_file", selectedFileName).apply();
        wallShownAt = android.os.SystemClock.elapsedRealtime();
        final File file = wallpapers.get(next);
        // On a cold start, name the place straight away: waiting for the decode showed the app's name
        // at full size and shrank it a moment later. After that the name changes with the picture,
        // or it would name the next place over the last one's picture while that one decodes.
        if (placeName == null) setPlace(file);
        final boolean firstPicture = wallBitmap == null;
        queueWallpaperDecode(file, fade, !firstPicture, true);
    }

    /** Switches to the next picture every wallpaper interval while Home is in front. */
    private final Runnable wallTick = new Runnable() {
        @Override
        public void run() {
            if (wallpapers != null && wallpapers.size() >= 2 && wallpaperIntervalMs > 0) {
                showNextWallpaper(true);
            }
            if (wallpaperIntervalMs > 0) {
                handler.postDelayed(this, wallpaperIntervalMs);
            }
        }
    };

    /** Fetches the week's places in the background, then switches the rotation to them. */
    private void refreshPlacesIfDue() {
        if (!placesMode || placesRefreshRunning || !PlaceWallpapers.due(this)) return;
        placesRefreshRunning = true;
        new Thread(() -> {
            boolean changed = PlaceWallpapers.refresh(getApplicationContext());
            handler.post(() -> {
                placesRefreshRunning = false;
                if (!changed || isDestroyed()) return;
                List<File> places = PlaceWallpapers.list(this);
                if (places.isEmpty()) return;
                // Last week's pictures are gone: show one of this week's straight away, so the
                // name on the shelf and the picture behind it always match.
                wallpapers = places;
                showNextWallpaper(wallBitmap != null);
                if (!isFinishing() && hasWindowFocus()) startWallpaperRotation();
            });
        }, "place-wallpapers").start();
    }

    private boolean onlineRefreshRunning;

    /** Fetches fresh 4K online wallpapers in the background when due. */
    private void refreshOnlineWallpapersIfDue() {
        if (config == null || !config.wallpaperOnline || onlineRefreshRunning || !OnlineWallpapers.due(this)) return;
        onlineRefreshRunning = true;
        new Thread(() -> {
            boolean changed = OnlineWallpapers.sync(getApplicationContext(), config.wallpaperFeed);
            handler.post(() -> {
                onlineRefreshRunning = false;
                if (!changed || isDestroyed()) return;
                List<File> fresh = OnlineWallpapers.list(this);
                if (fresh.isEmpty()) return;
                List<File> combined = new ArrayList<>(config.wallpapers);
                for (File f : fresh) {
                    if (!combined.contains(f)) combined.add(f);
                }
                wallpapers = combined;
                if (wallBitmap == null) showNextWallpaper(false);
                if (!isFinishing() && hasWindowFocus()) startWallpaperRotation();
            });
        }, "online-wallpapers").start();
    }

    /** Clears the TV's app caches when due, once Home has sat idle on screen for a while. */
    private final Runnable cacheClean = () -> {
        if (hasWindowFocus() && config != null) CacheCleaner.maybeRun(this, config.cacheCleanDays);
    };

    /** Whenever Home comes back: picks the rotation up where the interval left it. */
    private void startWallpaperRotation() {
        refreshPlacesIfDue();
        refreshOnlineWallpapersIfDue();
        handler.removeCallbacks(wallTick);
        wallpaperIntervalMs = getWallpaperIntervalMs();
        if (wallpapers == null || wallpapers.size() < 2 || wallpaperIntervalMs <= 0) return;
        long waited = android.os.SystemClock.elapsedRealtime() - wallShownAt;
        // A picture that fell due while you were in an app waits a few seconds: decoding, blurring
        // and fading it the moment you come back competed with Home for the TV's slow CPU.
        handler.postDelayed(wallTick, Math.max(RETURN_SETTLE_MS, wallpaperIntervalMs - waited));
    }

    void onStandbyEnabledChanged() {
        if (standbyCoordinator != null) standbyCoordinator.onStandbySettingChanged();
    }

    int getStandbyPhotoCount() {
        return StandbyPhotoStore.getPhotoCount(this);
    }

    boolean isStandbyPhotoMode() {
        return StandbyPhotoStore.isPhotoMode(this);
    }

    boolean setStandbyPhotoMode(boolean enabled) {
        if (enabled && getStandbyPhotoCount() == 0) {
            TvFeedback.show(this, R.string.standby_photo_required, Toast.LENGTH_LONG);
            return false;
        }
        if (!StandbyPhotoStore.setPhotoMode(this, enabled)) {
            TvFeedback.show(this, R.string.standby_mode_save_failed, Toast.LENGTH_LONG);
            return false;        }
        standbyPhotoUriShown = "";        updateNightstandScreensaver();
        TvFeedback.show(this, enabled ? R.string.standby_photo_mode_enabled : R.string.standby_clock_mode_enabled, Toast.LENGTH_SHORT);
        return true;
    }

    void clearStandbyPhotos() {
        List<Uri> selectedUris = StandbyPhotoStore.clearCollectionAndMode(this);
        if (selectedUris == null) {
            TvFeedback.show(this, R.string.standby_clear_failed, Toast.LENGTH_LONG);
            return;
        }
        for (Uri uri : selectedUris) {
            // Managed QR photos are file:// URIs and their files were removed by the store.
            if ("file".equalsIgnoreCase(uri.getScheme())) continue;
            try {
                getContentResolver().releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception ignored) {
            }
        }
        standbyPhotoUriShown = "";
        updateNightstandScreensaver();
        TvFeedback.show(this, R.string.standby_list_cleared, Toast.LENGTH_SHORT);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_STANDBY_PHOTOS || resultCode != Activity.RESULT_OK || data == null) return;

        List<Uri> selected = new ArrayList<>();
        Set<String> unique = new HashSet<>();
        android.content.ClipData clip = data.getClipData();
        if (clip != null) {
            for (int i = 0; i < clip.getItemCount(); i++) {
                Uri uri = clip.getItemAt(i).getUri();
                if (uri != null && unique.add(uri.toString())) selected.add(uri);
            }
        } else if (data.getData() != null) {
            Uri uri = data.getData();
            if (unique.add(uri.toString())) selected.add(uri);
        }

        if (selected.isEmpty()) return;
        List<Uri> existingUris = StandbyPhotoStore.getUris(this);
        List<Uri> granted = new ArrayList<>();
        int skippedByLimit = 0;
        for (Uri uri : selected) {
            if (existingUris.contains(uri)) continue;
            if (existingUris.size() + granted.size() >= StandbyPhotoStore.MAX_PHOTO_COUNT) {
                skippedByLimit++;
                continue;
            }
            try {
                getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                granted.add(uri);
            } catch (Exception e) {
                android.util.Log.w("TvHome.StandBy", "Persistable photo permission unavailable for " + uri, e);
            }
        }
        if (granted.isEmpty()) {
            boolean allAlreadySelected = true;
            for (Uri uri : selected) {
                if (!existingUris.contains(uri)) {
                    allAlreadySelected = false;
                    break;
                }
            }
            String message = skippedByLimit > 0
                    ? getString(R.string.standby_collection_limit, StandbyPhotoStore.MAX_PHOTO_COUNT)
                    : (allAlreadySelected ? getString(R.string.standby_photos_already_selected)
                    : getString(R.string.standby_photo_access_error));
            TvFeedback.show(this, message, Toast.LENGTH_LONG);
            return;
        }
        // Merge against the latest persisted collection inside StandbyPhotoStore's
        // serialized mutation boundary; an upload may have completed while the picker was open.
        StandbyPhotoStore.UriMergeResult update = StandbyPhotoStore.appendUris(this, granted);
        List<Uri> finalUris = StandbyPhotoStore.getUris(this);
        for (Uri uri : granted) {
            if (!finalUris.contains(uri)) {
                try {
                    getContentResolver().releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                } catch (Exception ignored) {
                }
            }
        }
        if (!update.persisted) {
            TvFeedback.show(this, R.string.standby_save_failed, Toast.LENGTH_LONG);
            return;
        }
        int added = update.addedCount;
        int skipped = skippedByLimit + update.skippedCount;
        if (added == 0) {
            String message = skipped > 0
                    ? getString(R.string.standby_collection_limit, StandbyPhotoStore.MAX_PHOTO_COUNT)
                    : getString(R.string.standby_photos_already_selected);
            TvFeedback.show(this, message, Toast.LENGTH_LONG);
            return;
        }
        standbyPhotoUriShown = "";
        updateNightstandScreensaver();
        String message = getString(R.string.standby_photos_added, added, finalUris.size());
        if (skipped > 0) message += " " + getString(R.string.standby_photos_skipped, skipped);
        TvFeedback.show(this, message, Toast.LENGTH_LONG);
    }

    /**
     * Home pressed while Home is already in front: singleTask delivers it here, then onResume runs.
     * Back to the top with the first dock tile focused, like the stock launcher. Back from an app
     * never comes this way, so returning to the app you left from is unchanged (#118).
     */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (intent != null && intent.getBooleanExtra(EXTRA_OPEN_INPUTS, false)) {
            if (screensaverActive) dismissScreensaver();
            if (cardPrompt != null) cardPrompt.dismiss();
            if (openPopup != null) openPopup.dismiss();
            boolean classicMoveActive = adapter != null && adapter.isClassicVerticalMode()
                    && adapter.isMoveTransactionActive();
            if (movingPos >= 0 && !classicMoveActive) finishMove();
            if (openMenu != null) {
                closeMenu(false);
            } else {
                showInputs();
            }
            return;
        }
        if (intent != null && intent.getBooleanExtra("open_settings", false)) {
            if (screensaverActive) dismissScreensaver();
            showSettingsPopup();
            return;
        }
        if (intent != null && intent.getBooleanExtra("open_candy_box", false)) {
            if (screensaverActive) dismissScreensaver();
            showCandyBoxPopup();
            return;
        }
        if (intent != null && intent.getBooleanExtra("open_azan_settings", false)) {
            if (screensaverActive) dismissScreensaver();
            showAzanSettingsDialog();
            return;
        }
        if (intent != null && intent.getBooleanExtra("open_clean_cache", false)) {
            if (screensaverActive) dismissScreensaver();
            showCleanTvCacheDialog();
            return;
        }
        if (intent != null && intent.getBooleanExtra("open_wallpaper", false)) {
            if (screensaverActive) dismissScreensaver();
            showWallpaperDialog();
            return;
        }
        if (intent != null && intent.getBooleanExtra("open_now_playing", false)) {
            if (screensaverActive) dismissScreensaver();
            showNowPlayingDialog();
            return;
        }
        if (intent != null && intent.getBooleanExtra("screensaver", false)) {
            showNightstandScreensaver();
            return;
        }
        if (intent == null || !intent.hasCategory(Intent.CATEGORY_HOME)) return;
        if (hiddenSinceResume) return;
        if (screensaverActive) {
            dismissScreensaver();
            return;
        }
        // Home pressed on Home: every popup closes (Settings included) and the cursor goes to Beranda, the place
        // Home always starts from.
        if (cardPrompt != null) cardPrompt.dismiss();
        if (openPopup != null) openPopup.dismiss();
        if (quickSettingsDialog != null && quickSettingsDialog.isShowing()) quickSettingsDialog.dismiss();
        SoundEffects.closeAllPopups();
        closeMenu(false);
        if (movingPos >= 0) finishMove();
        if (btnHome != null && btnHome.isShown() && btnHome.isFocusable() && btnHome.requestFocus()) {
            lastFocusWasTopPill = true;
            lastFocusedTopPillKey = "home";
        } else {
            focusTile(0);
        }
    }

    /**
     * Home went behind another app since it was last resumed. A Home press that brings it back
     * arrives before onResume, so this tells it apart from a Home press on Home itself.
     */
    private boolean hiddenSinceResume;

    @Override
    protected void onStop() {
        hiddenSinceResume = true;
        updateHomeTabIndicator();
        handler.removeCallbacks(cacheClean);
        handler.removeCallbacks(nowPlayingPoll);
        super.onStop();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        WifiSettingsDialog.onPermissionResult(requestCode);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Home is no way around the watch timer: when time is up, its screen comes back in front.
        WatchTimerReceiver.showIfTimeIsUp(this);
        activityResumed = true;
        // At most once a day, silent unless a new version appeared that has not been mentioned yet.
        AppUpdateManager.checkQuietlyIfDue(this);
        standbyCoordinator = StandbyCoordinator.get(this);
        standbyCoordinator.bindHome(this);
        standbyCoordinator.onHomeResumed();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(packageReceiver, packageFilter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(packageReceiver, packageFilter);
        }
        tilesReady = false;
        promptsPaused = false;
        resuming = true;
        reloadApps(true);
        updateShamsiDate();
        updatePrayerTimes();
        PrayerTimes.syncIfDue(this, this::updatePrayerTimes);
        updateDateAndPeriod();
        updateWifiLabel();
        ModernSettingsDialog.onHostResumed(this);
        updateWeatherAqi();
        WeatherAirQuality.syncIfDue(this, this::updateWeatherAqi);
        // The atmospheric wallpaper overlay has its own location-scoped cache and cadence.
        // Refresh it on Home entry/resume; the shared G3B pill/dashboard cache remains untouched.
        updateHomeWeather();
        updateIslamicShelf();
        updateInputsButton();
        updateTopBarUserIcon();
        updateHeaderTabLabels();
        updateLocationPill();
        updateHomeTabIndicator();
        Location.Zone chosenPlace = Location.chosen(this);
        String zoneCode = (chosenPlace != null) ? chosenPlace.code : "ID_PGA";
        Azan.schedule(this, zoneCode);
        Azan.fetch(this);
        NowPlayingManager.updateCurrentMedia(this);
        startWallpaperRotation();
        handler.postDelayed(minuteTick, MINUTE_MS);
        handler.removeCallbacks(nowPlayingPoll);
        handler.postDelayed(nowPlayingPoll, 2000);
        handler.removeCallbacks(cacheClean);
        handler.postDelayed(cacheClean, CacheCleaner.IDLE_MS);
        if (weatherOverlayView != null && weatherOverlayView.getVisibility() == View.VISIBLE) {
            weatherOverlayView.startAnimation();
        }
        hiddenSinceResume = false;
        updateHomeTabIndicator();
        WifiSettingsDialog.onHostResumed();
        prayerPopup.onHomeResumed();
    }

    /** Rebuilds the tiles (and the module cards), then puts focus back where it was. */
    private void reloadApps(boolean animate) {
        // Capture the app before rebinding can move focus and overwrite its key.
        final String returnKey = lastFocusedKey;
        final int returnSlot = lastFocused;
        final boolean restoreFocus = animate || grid.hasFocus() || (dockRecycler != null && dockRecycler.hasFocus());
        long started = android.os.SystemClock.uptimeMillis();
        boolean rebuilt = reloadTiles();
        // Nothing installed or removed: Home comes back exactly as it was left, with no rebuild and
        // no shelf, glow or selection fading back in.
        if (restoreFocus && rebuilt) {
            glassShown = false;
            glider.hideNow();
            heroShown = false;
            heroShelf.setAlpha(0f);
            ambientShown = false;
            ambient.setAlpha(0f);
            syncGlassGlow();
        }
        android.util.Log.i("TvHome.Perf", "tiles " + (rebuilt ? "rebuilt" : "unchanged") + " in "
                + (android.os.SystemClock.uptimeMillis() - started) + " ms");
        // The tiles rise into place on the first launch only. Replayed on every return from an app,
        // it showed the glass tray empty for a moment and held Home back while the tiles arrived.
        if (animate && !reducedMotion && !tilesAnimatedOnce) grid.scheduleLayoutAnimation();
        if (animate) tilesAnimatedOnce = true;

        if (restoreFocus) {
            // Follow the same app, or the nearest remaining slot when it was removed.
            restoreFocus();
        } else {
            // A package change must not steal focus from a top button or the Inputs popup.
            int dockPos = dockAdapter == null ? -1 : dockAdapter.positionOf(returnKey);
            int pos = adapter.positionOf(returnKey);
            if (dockPos >= 0) {
                lastFocusedDock = true;
                lastFocused = dockPos;
                lastFocusedKey = dockAdapter.keyAt(dockPos);
                lastDockFocusedKey = lastFocusedKey;
            } else {
                int itemCount = adapter.getItemCount();
                int resolvedPosition = NavigationState.resolveHomePosition(pos, returnSlot, itemCount);
                lastFocusedDock = false;
                lastFocused = itemCount > 0 ? resolvedPosition : 0;
                lastFocusedKey = itemCount > 0 ? NavigationState.normalizeFocusKey(adapter.keyAt(lastFocused)) : null;
            }
            android.content.SharedPreferences.Editor savedFocus =
                    getSharedPreferences(NavigationState.PREFS, MODE_PRIVATE).edit()
                            .putInt(NavigationState.HOME_FOCUS_POSITION, lastFocused)
                            .putString(HOME_FOCUS_REGION, lastFocusedDock ? "dock" : "grid");
            if (lastFocusedKey != null) savedFocus.putString(NavigationState.HOME_FOCUS_KEY, lastFocusedKey);
            else savedFocus.remove(NavigationState.HOME_FOCUS_KEY);
            savedFocus.apply();
            if (pos < 0 && dockPos < 0) hideHero();
            // A newly installed app may have brought a card with it.
            tilesReady = true;
            showCardPrompt();
        }
    }

    /**
     * Rebuilds the tiles; the module cards the owner chose to show stand in for their app's tile.
     * Every step into the card code runs under CardFeature: if it fails, the tiles are the ordinary
     * ones and cards stay off for this process.
     */
    /** The apps in their order on Home, for Settings; the Home settings tile is not one of them. */
    List<AppAdapter.Entry> homeAppsInOrder() {
        List<AppAdapter.Entry> apps = new ArrayList<>();
        if (adapter == null) return apps;
        for (AppAdapter.Entry entry : adapter.allEntriesSnapshot()) {
            if (entry.kind != AppAdapter.Entry.HOME_SETTINGS) apps.add(entry);
        }
        return apps;
    }

    /** Moves an app in Home's one order, as holding OK on its tile does, and lays Home out again. */
    boolean moveHomeApp(int from, int to) {
        if (adapter == null || dockAdapter == null || adapter.isMoveTransactionActive()) return false;
        if (!adapter.moveAllEntries(from, to)) return false;
        dockAdapter.refreshAfterMove();
        applyDockLayout();
        return true;
    }

    /** Whether the first apps in the order make up the Dock (Vertical), or all of them do (Horizontal). */
    boolean homeDockIsFirstApps() {
        return DockPreferences.load(this).orientation == DockPreferences.Orientation.VERTICAL;
    }

    boolean reloadTiles() {
        updateTopBarUserIcon();
        // Read these before reload(): rebinding can move focus to the first tile and overwrite them.
        final String returnKey = lastFocusedKey;
        final int returnSlot = lastFocused;
        final boolean returnFocusWasTopPill = lastFocusWasTopPill;
        final String returnTopPillKey = lastFocusedTopPillKey;
        final List<Cards.Card> none = Collections.emptyList();
        cards = moduleCards ? CardFeature.run(() -> Cards.discover(this, hiddenApps, Cards.load(Cards.storeFile(this))), none) : none;
        boolean previewDropped = adapter.isMoveTransactionActive(); // reload() gives up an unfinished move.
        boolean rebuilt = adapter.reload(cards.isEmpty() ? none : CardFeature.run(() -> Cards.shown(cards), none));
        // Nothing changed: every tile keeps its view, its focus and its place on screen.
        if (rebuilt || previewDropped) {
            if (dockAdapter != null) dockAdapter.refresh();
            applyDockLayout();
        }
        // RecyclerView rebinding may transiently move focus and fire onTileFocused(). Preserve
        // the user's top-bar destination across that internal rebuild; it is not a user move.
        int dockPosition = dockAdapter == null ? -1 : dockAdapter.positionOf(returnKey);
        int foundPosition = adapter.positionOf(returnKey);
        if (dockPosition >= 0) {
            lastFocusedDock = true;
            lastFocused = dockPosition;
            lastFocusedKey = dockAdapter.keyAt(dockPosition);
            lastDockFocusedKey = lastFocusedKey;
        } else {
            int itemCount = adapter.getItemCount();
            int safePosition = itemCount > 0
                    ? NavigationState.resolveHomePosition(foundPosition, returnSlot, itemCount) : 0;
            lastFocusedDock = false;
            lastFocused = safePosition;
            lastFocusedKey = itemCount > 0 ? NavigationState.normalizeFocusKey(adapter.keyAt(safePosition)) : null;
        }
        lastFocusWasTopPill = returnFocusWasTopPill
                && NavigationState.normalizeTopPillKey(returnTopPillKey) != null;
        lastFocusedTopPillKey = lastFocusWasTopPill ? returnTopPillKey : null;

        // Restore the complete persisted snapshot after RecyclerView's transient rebind focus events.
        android.content.SharedPreferences.Editor savedNavigation =
                getSharedPreferences(NavigationState.PREFS, MODE_PRIVATE).edit()
                        .putInt(NavigationState.HOME_FOCUS_POSITION, lastFocused)
                        .putString(HOME_FOCUS_REGION, lastFocusedDock ? "dock" : "grid")
                        .putBoolean(NavigationState.HOME_FOCUS_TOP_PILL, lastFocusWasTopPill);
        if (lastFocusedKey != null) savedNavigation.putString(NavigationState.HOME_FOCUS_KEY, lastFocusedKey);
        else savedNavigation.remove(NavigationState.HOME_FOCUS_KEY);
        if (lastFocusedTopPillKey != null) {
            savedNavigation.putString(NavigationState.HOME_FOCUS_TOP_PILL_KEY, lastFocusedTopPillKey);
        } else {
            savedNavigation.remove(NavigationState.HOME_FOCUS_TOP_PILL_KEY);
        }
        savedNavigation.apply();
        return rebuilt;
    }

    /**
     * Return to the app we left from, or the same slot if that app is gone. Always refocus: after
     * reload() the view that holds focus may no longer show the app it had.
     */
    private void restoreFocus() {
        if (NavigationState.startAtHome) {
            NavigationState.startAtHome = false;
            lastFocusWasTopPill = true;
            lastFocusedTopPillKey = "home";
        }
        final String returnKey = lastFocusedKey;
        final int returnSlot = lastFocused;
        final boolean returnFocusWasTopPill = lastFocusWasTopPill;
        final String returnTopPillKey = lastFocusedTopPillKey;
        // A user's newer DPAD destination must win over this queued resume restoration.
        final int restoreGeneration = gridFocusRequestGeneration;
        grid.post(() -> {
            boolean supersededByNewFocus = restoreGeneration != gridFocusRequestGeneration;
            if (!supersededByNewFocus) {
                int dockPos = dockAdapter == null ? -1 : dockAdapter.positionOf(returnKey);
                int pos = adapter.positionOf(returnKey);
                boolean restoredTopPill = false;
                if (returnFocusWasTopPill) {
                    View pill = findTopPill(returnTopPillKey);
                    restoredTopPill = pill != null && pill.getVisibility() == View.VISIBLE
                            && pill.isFocusable() && pill.requestFocus();
                    if (!restoredTopPill) {
                        lastFocusWasTopPill = false;
                        lastFocusedTopPillKey = null;
                        getSharedPreferences(NavigationState.PREFS, MODE_PRIVATE).edit()
                                .putBoolean(NavigationState.HOME_FOCUS_TOP_PILL, false)
                                .remove(NavigationState.HOME_FOCUS_TOP_PILL_KEY).apply();
                    }
                }
                if (!restoredTopPill) {
                    if (dockPos >= 0) {
                        lastFocusedDock = true;
                        lastDockFocusedKey = returnKey;
                        focusDockTile(dockPos);
                    } else {
                        lastFocusedDock = false;
                        focusTile(pos >= 0 ? pos : returnSlot);
                    }
                }
            }
            // Complete resume bookkeeping even when a newer focus destination superseded restoration.
            tilesReady = true;
            resuming = false;
            View now = getCurrentFocus();
            if (now != null && isTopPill(now)) moveTopHighlight(now);
            showCardPrompt();
        });
    }

    private boolean isInternalMoveOverlayShowing() {
        return openMenu != null
                || (openPopup != null && openPopup.isShowing())
                || (quickSettingsDialog != null && quickSettingsDialog.isShowing())
                || (cardPrompt != null && cardPrompt.isShowing())
                || (qrUploadDialog != null && qrUploadDialog.isShowing());
    }

    @Override
    protected void onPause() {
        boolean classicMoveActive = adapter != null && adapter.isClassicVerticalMode()
                && adapter.isMoveTransactionActive();
        boolean internalMoveOverlayShowing = isInternalMoveOverlayShowing();
        if (standbyCoordinator != null) standbyCoordinator.onHomePaused();
        super.onPause();
        // Invalidate focus work queued before Home yielded the window to another Activity.
        gridFocusRequestGeneration++;
        stopGridScroll();
        stopCarouselPan();
        activityResumed = false;
        updateHomeTabIndicator();
        unregisterReceiver(packageReceiver);
        handler.removeCallbacks(minuteTick);
        handler.removeCallbacks(wallTick);
        handler.removeCallbacks(nowPlayingPoll);
        if (weatherOverlayView != null) {
            weatherOverlayView.stopAnimation();
        }
        // Nothing of ours stays on screen over another app; an undecided prompt simply returns next time.
        if (cardPrompt != null) cardPrompt.dismiss();
        if (openPopup != null) openPopup.dismiss();
        prayerPopup.onHomePaused();
        closeMenu(false);
        if (!classicMoveActive || ClassicAppMovePolicy.shouldCancelOnPause(
                classicMoveActive, internalMoveOverlayShowing)) {
            finishMove();
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (!hasFocus) pressedHere.clear();  // a press that goes on in a popup is not Home's
        if (hasFocus) keepBerandaFocus();
        if (hasFocus) DeviceSpecs.markFirstFrame();  // how long Dempo Home took to open, for TV specifications
        updateHomeTabIndicator();
        if (hasFocus) showCardPrompt();
    }

    /**
     * Android is short of memory while Home sits behind another app: give back what can be remade,
     * so the launcher is less likely to be reclaimed and Home comes back without starting over.
     */
    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= TRIM_MEMORY_BACKGROUND) Backdrop.trim();
    }

    @Override
    protected void onDestroy() {
        if (standbyCoordinator != null) standbyCoordinator.unbindHome(this);
        if (quickSettingsDialog != null) {
            quickSettingsDialog.dismiss();
            quickSettingsDialog = null;
        }
        super.onDestroy();
        WifiSettingsDialog.onHostDestroyed();
        ModernSettingsDialog.onHostDestroyed(this);
        if (sInstance != null && sInstance.get() == this) {
            sInstance = null;
        }
        if (uploadServer != null) {
            uploadServer.stop();
            uploadServer = null;
        }
        if (avatarUploadServer != null) {
            avatarUploadServer.stop();
            avatarUploadServer = null;
        }
        if (settingsBackupServer != null) {
            settingsBackupServer.stop();
            settingsBackupServer = null;
        }
        if (nowPlayingListener != null) {
            NowPlayingManager.unregisterListener(nowPlayingListener);
        }
        SoundEffects.release();
        wallpaperRequestGeneration.incrementAndGet();
        wallpaperThumbnailGeneration.incrementAndGet();
        handler.removeCallbacksAndMessages(null);
        wallDecoder.shutdownNow();
        ConnectivityManager cm = getSystemService(ConnectivityManager.class);
        TvInputManager tim = tvInputManagerOrNull();
        if (tim != null) tim.unregisterCallback(inputCallback);
        if (cm != null) {
            cm.unregisterNetworkCallback(networkCallback);
            cm.unregisterNetworkCallback(vpnCallback);
        }
    }

    /**
     * TV input callbacks are only meaningful on Leanback devices. Avoid probing a hidden
     * system service on phones, generic Android hosts and Robolectric: that lookup emits a
     * ServiceNotFound stack trace on non-TV hosts and does no useful work for this launcher.
     */
    private TvInputManager tvInputManagerOrNull() {
        if (!getPackageManager().hasSystemFeature(PackageManager.FEATURE_LEANBACK)) return null;
        try {
            return (TvInputManager) getSystemService(TV_INPUT_SERVICE);
        } catch (RuntimeException unavailableOnDevice) {
            android.util.Log.w("TvHome.Inputs", "Leanback device does not expose tv_input", unavailableOnDevice);
            return null;
        }
    }

    public void refreshLocationDependentData() {
        updateLocationPill();
        updateWeatherAqi();
        updatePrayerTimes();
        WeatherAirQuality.sync(this, this::updateWeatherAqi);
        PrayerTimes.sync(this, this::updatePrayerTimes);
    }

    @Override
    public void onBackPressed() {
        handleBackPress();
    }

    private void handleBackPress() {
        SoundEffects.playBack();
        if (openMenu != null) {
            closeMenu(true);
            return;
        }
        if (screensaverActive) {
            dismissScreensaver();
            return;
        }
        if (wallpaperFullscreen) {
            setWallpaperFullscreen(false);
            return;
        }

        if (doubleBackPending) {
            if (singleBackRunnable != null) {
                handler.removeCallbacks(singleBackRunnable);
                singleBackRunnable = null;
            }
            doubleBackPending = false;
            showNightstandScreensaver();
        } else {
            doubleBackPending = true;
            singleBackRunnable = () -> {
                doubleBackPending = false;
                singleBackRunnable = null;
                setWallpaperFullscreen(true);
            };
            handler.postDelayed(singleBackRunnable, DOUBLE_BACK_DELAY_MS);
        }
    }

    private void setWallpaperFullscreen(boolean fullscreen) {
        if (wallpaperFullscreen == fullscreen) return;
        wallpaperFullscreen = fullscreen;
        float alpha = fullscreen ? 0f : 1f;
        int duration = reducedMotion ? 120 : 300;

        if (mainContent != null) {
            mainContent.animate().alpha(alpha).setDuration(duration).start();
        }
        if (heroShelf != null) {
            heroShelf.animate().alpha(alpha).setDuration(duration).start();
        }
        if (islamicShelf != null) {
            islamicShelf.animate().alpha(alpha).setDuration(duration).start();
        }
        if (glider != null) {
            glider.animate().alpha(alpha).setDuration(duration).start();
        }
        if (ambient != null && fullscreen) {
            ambient.animate().alpha(0f).setDuration(duration).start();
        }

        if (wallView != null && placesMode) {
            if (fullscreen) {
                wallView.clearColorFilter();
            } else {
                wallView.setColorFilter(0xFF7A7A7A, android.graphics.PorterDuff.Mode.MULTIPLY);
            }
        }
        updateHomeTabIndicator();
    }

    // ---- Glider focus highlight -----------------------------------------------------------------

    /** Reused by every focus move. */
    private final Rect tileRect = new Rect();

    private boolean isCurrentFocusInside(ViewGroup ancestor) {
        return isDescendantOf(getCurrentFocus(), ancestor);
    }

    private boolean isDescendantOf(View child, ViewGroup ancestor) {
        if (child == null || ancestor == null) return false;
        View current = child;
        while (current != null) {
            if (current == ancestor) return true;
            android.view.ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
        return false;
    }

    private View focusedCardFromCurrentFocus() {
        View current = getCurrentFocus();
        while (current != null && current != root) {
            if (current.getId() == R.id.card) return current;
            android.view.ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
        return null;
    }

    /** offsetDescendantRectToMyCoords omits View translation properties; add every visual translation. */
    private void offsetByAncestorTranslation(View card, Rect bounds) {
        float tx = 0f, ty = 0f;
        View current = card;
        while (current != null && current != root) {
            tx += current.getTranslationX();
            ty += current.getTranslationY();
            android.view.ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
        bounds.offset(Math.round(tx), Math.round(ty));
    }

    /** Reposition the single Glider from the actual focused Dock card after Dock geometry changes. */
    private void syncFocusedDockGlider() {
        moveFocusedDockGlider(true);
    }

    /** Move or hard-sync the shared Glider without changing the focused card's own presentation. */
    private void moveFocusedDockGlider(boolean immediate) {
        if (!glassShown || glider == null || root == null || dockRecycler == null) return;
        // A layout pass during the Classic blend must not snap the shape to its destination.
        if (classicGliderBlendActive) return;
        View card = focusedCardFromCurrentFocus();
        if (card == null || !isDescendantOf(card, dockRecycler)) return;
        Rect bounds = new Rect(0, 0, card.getWidth(), card.getHeight());
        root.offsetDescendantRectToMyCoords(card, bounds);
        offsetByAncestorTranslation(card, bounds);
        bounds.offset(-Math.round(carouselShift), 0);
        float pad = 6f * density;
        float scale = isIconAnimationsEnabled() ? AppAdapter.focusScale(true) : 1f;
        float width = card.getWidth() * scale + 2f * pad;
        float height = card.getHeight() * scale + 2f * pad;
        float left = bounds.exactCenterX() - width / 2f;
        float top = bounds.exactCenterY() - height / 2f;
        float radius = AppAdapter.cornerRadius(card.getWidth(), density) * scale;
        if (immediate) {
            glider.moveToScreenImmediately(left + pad, top + pad,
                    left + width - pad, top + height - pad, radius);
        } else {
            glider.moveToScreen(left + pad, top + pad,
                    left + width - pad, top + height - pad, radius);
        }
    }

    /** Build the Glider target from the card's current root-space rectangle. */
    private float[] classicGliderTarget(View card, boolean inDock) {
        if (card == null || root == null || card.getWidth() <= 0 || card.getHeight() <= 0
                || !isDescendantOf(card, root)) return null;
        Rect bounds = new Rect(0, 0, card.getWidth(), card.getHeight());
        root.offsetDescendantRectToMyCoords(card, bounds);
        offsetByAncestorTranslation(card, bounds);
        float pad = 6f * density;
        float scale = isIconAnimationsEnabled() ? AppAdapter.focusScale(inDock) : 1f;
        float width = card.getWidth() * scale + 2f * pad;
        float height = card.getHeight() * scale + 2f * pad;
        float left = bounds.exactCenterX() - width / 2f;
        float top = bounds.exactCenterY() - height / 2f;
        float radius = AppAdapter.cornerRadius(card.getWidth(), density) * scale;
        return new float[] { left + pad, top + pad, left + width - pad, top + height - pad, radius };
    }

    /**
     * Start a Classic-only blend from where the Glider is drawn now, not from the source card.
     * A key pressed mid-flight therefore continues the motion instead of snapping back. The gap
     * between Glider and source card is kept, so both endpoints still follow the scrolled cards.
     */
    private void beginClassicGliderBlend(View source, View target) {
        if (source != null && source == target && target == classicGliderBlendTarget) return;
        clearClassicGliderBlend();
        if (!glassShown || glider == null || classicHomeScroll == null
                || source == null || target == null || source == target) return;
        float[] from = classicGliderTarget(source, isDescendantOf(source, dockRecycler));
        if (from == null || !glider.copyVisualBounds(classicGliderBlendOffset)) return;
        for (int i = 0; i < from.length; i++) classicGliderBlendOffset[i] -= from[i];
        classicGliderBlendSource = source;
        classicGliderBlendTarget = target;
        classicGliderBlend.reset(classicHomeScroll.glideProgress());
        classicGliderBlendActive = true;
    }

    /** Draw one blend frame; called by the scroll host after it has moved for this frame. */
    private void syncClassicGliderBlend(float glideProgress) {
        if (!classicGliderBlendActive || glider == null) return;
        View source = classicGliderBlendSource;
        View target = classicGliderBlendTarget;
        // Focus went elsewhere (for example to a header capsule): that destination owns the Glider.
        if (target == null || !target.isFocused()) {
            clearClassicGliderBlend();
            return;
        }
        float[] from = classicGliderTarget(source, isDescendantOf(source, dockRecycler));
        float[] to = classicGliderTarget(target, isDescendantOf(target, dockRecycler));
        if (from == null || to == null) {
            finishClassicGliderBlend();
            return;
        }
        float progress = classicGliderBlend.advance(glideProgress);
        for (int i = 0; i < to.length; i++) {
            to[i] = ClassicGliderBlend.interpolate(from[i] + classicGliderBlendOffset[i], to[i], progress);
        }
        glider.setStyle(isGlassEffectsEnabled() ? Glider.GLASS : Glider.DARK);
        glider.moveToVisualImmediately(to[0], to[1], to[2], to[3], to[4]);
    }

    /** The scroll host came to rest: lock the Glider onto the focused card. */
    private void finishClassicGliderBlend() {
        if (!classicGliderBlendActive) return;
        View target = classicGliderBlendTarget;
        clearClassicGliderBlend();
        if (glider == null || target == null || !target.isFocused() || !target.isShown()) return;
        float[] bounds = classicGliderTarget(target, isDescendantOf(target, dockRecycler));
        if (bounds != null) {
            glider.moveToVisualImmediately(bounds[0], bounds[1], bounds[2], bounds[3], bounds[4]);
        }
    }

    private void clearClassicGliderBlend() {
        classicGliderBlendActive = false;
        classicGliderBlendSource = null;
        classicGliderBlendTarget = null;
    }

    /** Synchronize normal Grid focus with a spring; Dock cards remain pixel-locked. */
    private void syncFocusedAppGlider() {
        if (!glassShown || glider == null || root == null || classicMoveReflowPending) return;
        if (classicGliderBlendActive) return;
        View card = focusedCardFromCurrentFocus();
        if (card == null) return;
        boolean inDock = dockRecycler != null && isDescendantOf(card, dockRecycler);
        boolean inGrid = grid != null && isDescendantOf(card, grid);
        if (!inDock && !inGrid) return;
        Rect bounds = new Rect(0, 0, card.getWidth(), card.getHeight());
        root.offsetDescendantRectToMyCoords(card, bounds);
        offsetByAncestorTranslation(card, bounds);
        float pad = 6f * density;
        float scale = isIconAnimationsEnabled() ? AppAdapter.focusScale(inDock) : 1f;
        float width = card.getWidth() * scale + 2f * pad;
        float height = card.getHeight() * scale + 2f * pad;
        float left = bounds.exactCenterX() - width / 2f;
        float top = bounds.exactCenterY() - height / 2f;
        float radius = AppAdapter.cornerRadius(card.getWidth(), density) * scale;
        if (inDock) {
            glider.moveToScreenImmediately(left + pad, top + pad,
                    left + width - pad, top + height - pad, radius);
        } else {
            glider.moveTo(left + pad, top + pad,
                    left + width - pad, top + height - pad, radius);
        }
    }

    @Override
    public void onTileFocused(int position, View card) {
        if (adapter == null || card == null || position < 0 || position >= adapter.getItemCount()) return;
        if (classicPendingGridPosition == position) classicPendingGridPosition = RecyclerView.NO_POSITION;
        handleTileFocused(adapter.keyAt(position), position, card, false);
    }

    @Override
    public void onDockTileFocused(String key, View card) {
        if (dockAdapter == null || card == null) return;
        classicPendingGridPosition = RecyclerView.NO_POSITION;
        classicDockGridHandoffPending = false;
        int position = dockAdapter.positionOf(key);
        if (position < 0) return;
        // Dock is a newer, authoritative focus destination; cancel every queued Grid request.
        gridFocusRequestGeneration++;
        stopGridScroll();
        // Lay the row out at its destination first; the cursor then heads straight for the place
        // where this card comes to rest instead of chasing a moving one.
        if (horizontalCarouselMode) alignHorizontalCarousel(position, true);
        handleTileFocused(key, position, card, true);
    }

    /** Hard-sync the one Glider to the currently translated card during Classic Move Mode reflow. */
    private void syncFocusedAppGliderImmediately() {
        if (!glassShown || glider == null || root == null) return;
        View card = focusedCardFromCurrentFocus();
        if (card == null) return;
        boolean inDock = dockRecycler != null && isDescendantOf(card, dockRecycler);
        boolean inGrid = grid != null && isDescendantOf(card, grid);
        if (!inDock && !inGrid) return;
        Rect bounds = new Rect(0, 0, card.getWidth(), card.getHeight());
        root.offsetDescendantRectToMyCoords(card, bounds);
        offsetByAncestorTranslation(card, bounds);
        float pad = 6f * density;
        float scale = isIconAnimationsEnabled() ? AppAdapter.focusScale(inDock) : 1f;
        float width = card.getWidth() * scale + 2f * pad;
        float height = card.getHeight() * scale + 2f * pad;
        float left = bounds.exactCenterX() - width / 2f;
        float top = bounds.exactCenterY() - height / 2f;
        float radius = AppAdapter.cornerRadius(card.getWidth(), density) * scale;
        if (inDock) {
            glider.moveToScreenImmediately(left + pad, top + pad,
                    left + width - pad, top + height - pad, radius);
        } else {
            glider.moveToVisualImmediately(left + pad, top + pad,
                    left + width - pad, top + height - pad, radius);
        }
    }

    /** The tile whose focus sound has been played; cleared when focus leaves the apps. */
    private String lastNavSoundKey;

    private void handleTileFocused(String key, int position, View card, boolean inDock) {
        if (key == null || card == null) return;
        // App/Dock focus uses the root Glider drawing path. Header capsules are the only
        // drawing owners while a top navigation target is focused.
        glider.setCompanionOnly(false);
        // One sound per app reached. Rebinds and Move Mode report the same tile again, and Move
        // Mode plays its own step sound.
        boolean newTile = !key.equals(lastNavSoundKey);
        lastNavSoundKey = key;
        if (newTile && !resuming && hasWindowFocus() && movingPos < 0) {
            SoundEffects.playNav();
        }
        lastFocused = position;
        lastFocusedDock = inDock;
        if (!inDock) classicDockGridHandoffPending = false;
        // Classic Grid is an expanded app surface: remove the complete header row from layout.
        // Keep the current state stable while a picked-up app crosses Dock/Grid during Move Mode.
        boolean classicChromeWasHidden = classicGridChromeHidden;
        if (classicHomeHostActive) {
            boolean hideClassicChrome = ClassicAppMovePolicy.shouldHideClassicChrome(
                    true, !inDock, movingPos >= 0, classicGridChromeHidden);
            setClassicGridChromeHidden(hideClassicChrome);
        }
        if (inDock) lastDockFocusedKey = NavigationState.normalizeFocusKey(key);
        lastFocusedKey = NavigationState.normalizeFocusKey(key);
        android.content.SharedPreferences.Editor navigationEdit =
                getSharedPreferences(NavigationState.PREFS, MODE_PRIVATE).edit()
                        .putInt(NavigationState.HOME_FOCUS_POSITION, lastFocused)
                        .putString(HOME_FOCUS_REGION, inDock ? "dock" : "grid");
        if (lastFocusedKey != null) navigationEdit.putString(NavigationState.HOME_FOCUS_KEY, lastFocusedKey);
        else navigationEdit.remove(NavigationState.HOME_FOCUS_KEY);
        if (inDock && lastDockFocusedKey != null) navigationEdit.putString(HOME_DOCK_FOCUS_KEY, lastDockFocusedKey);
        navigationEdit.putBoolean(NavigationState.HOME_FOCUS_TOP_PILL, false)
                .remove(NavigationState.HOME_FOCUS_TOP_PILL_KEY).apply();
        lastFocusWasTopPill = false;
        lastFocusedTopPillKey = null;

        Rect r = tileRect;
        r.set(0, 0, card.getWidth(), card.getHeight());
        root.offsetDescendantRectToMyCoords(card, r);
        offsetByAncestorTranslation(card, r);
        if (inDock) r.offset(-Math.round(carouselShift), 0);
        float pad = 6f * density;
        float focusScale = isIconAnimationsEnabled() ? AppAdapter.focusScale(inDock) : 1f;
        float w = card.getWidth() * focusScale + 2 * pad;
        float h = card.getHeight() * focusScale + 2 * pad;
        float x = r.exactCenterX() - w / 2f;
        float y = r.exactCenterY() - h / 2f;

        float cardRadius = AppAdapter.cornerRadius(card.getWidth(), density) * focusScale;
        // A blend towards another card is out of date the moment this one takes focus.
        if (classicGliderBlendActive && classicGliderBlendTarget != card) clearClassicGliderBlend();
        if (classicGliderBlendActive) {
            // Classic vertical ScrollView owns the shape until its interpolated handoff completes.
            glider.setStyle(isGlassEffectsEnabled() ? Glider.GLASS : Glider.DARK);
        } else if (gliderOnPill) {
            if (inDock) glider.moveToScreen(x + pad, y + pad, x + w - pad, y + h - pad, cardRadius);
            else glider.moveTo(x + pad, y + pad, x + w - pad, y + h - pad, cardRadius);
            glider.onArrive(() -> {
                if (!gliderOnPill) glider.setStyle(isGlassEffectsEnabled() ? Glider.GLASS : Glider.DARK);
            });
        } else {
            glider.setStyle(isGlassEffectsEnabled() ? Glider.GLASS : Glider.DARK);
            if (!classicMoveReflowPending) {
                if (inDock) glider.moveToScreen(x + pad, y + pad, x + w - pad, y + h - pad, cardRadius);
                else glider.moveTo(x + pad, y + pad, x + w - pad, y + h - pad, cardRadius);
            }
        }
        gliderOnPill = false;
        glassShown = true;

        if (inDock && movingPos < 0) showHero(position);
        else hideShelf();

        if (inDock) {
            requestAmbient(key);
            if (classicHomeHostActive && classicHomeScroll != null) {
                classicHomeScroll.glideTo(0, reducedMotion);
            }
        } else {
            requestAmbient(key);
            if (classicHomeHostActive) {
                if (!inDock && !classicChromeWasHidden && classicGridChromeHidden) {
                    // Header removal changes gridWrap height and the bottom Dock spacer. Scroll
                    // only after that geometry has completed its next layout pass.
                    classicHomeScroll.postOnAnimation(() -> {
                        if (!classicHomeHostActive || !classicGridChromeHidden || adapter == null) return;
                        int resolved = adapter.positionOf(key);
                        RecyclerView.ViewHolder holder = resolved < 0
                                ? null : grid.findViewHolderForAdapterPosition(resolved);
                        View currentCard = holder == null ? null : holder.itemView.findViewById(R.id.card);
                        if (currentCard != null) scrollClassicHomeToRow(resolved, currentCard);
                    });
                } else {
                    scrollClassicHomeToRow(position, card);
                }
            }
        }
    }

    @Override
    public boolean onDockTileKey(String key, int keyCode) {
        if (dockAdapter == null) return false;
        int position = dockAdapter.positionOf(key);
        if (position < 0) return false;
        int count = dockAdapter.getItemCount();
        if (adapter != null && adapter.isClassicVerticalMode()) {
            ClassicGridNavigationPolicy.Target target = ClassicGridNavigationPolicy.fromDock(
                    position, keyCode, count, adapter.getItemCount(), -1,
                    dockAdapter.dockCapacity(), COLUMNS);
            if (ClassicGridNavigationPolicy.transfersOutOfDock(target, position)) {
                if (!target.dock) {
                    classicReturnSlot = position;
                    classicReturnColumn = target.position;
                    // A held DPAD key can deliver repeated DOWN events while the ScrollView is
                    // travelling. Start one handoff only; repeats must not invalidate its focus token.
                    if (classicDockGridHandoffPending) return true;
                    classicDockGridHandoffPending = true;
                    focusTile(target.position);
                } else if (target.position < 0) {
                    focusTopBarFallback();
                } else {
                    focusDockTile(target.position);
                }
            }
            return true;
        }
        if (horizontalCarouselMode) {
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                if (position > 0) focusDockTile(position - 1);
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                if (position < count - 1) focusDockTile(position + 1);
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                focusTopBarFallback();
                return true;
            }
            // The carousel is one-dimensional: there is no Grid below it.
            if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) return true;
        }
        return false;
    }

    @Override
    public boolean onDockTileHeld(String key, View card) {
        int position = dockAdapter == null ? RecyclerView.NO_POSITION : dockAdapter.positionOf(key);
        if (!horizontalCarouselMode && position != RecyclerView.NO_POSITION
                && dockAdapter.canMove(position)) {
            startMove(key, true);
            return true;
        }
        return showTileContextMenu(key, card, true);
    }

    // ---- top shelf -------------------------------------------------------------------------------

    private boolean isCustomWallpaper() {
        String activeCat = getSharedPreferences("wallpaper_prefs", MODE_PRIVATE).getString("active_category", "Natural");
        if ("Custom".equalsIgnoreCase(activeCat)) return true;
        if (wallpapers != null && !wallpapers.isEmpty()) {
            int idx = getSharedPreferences("wallpaper", MODE_PRIVATE).getInt("index", 0);
            if (idx >= 0 && idx < wallpapers.size()) {
                File f = wallpapers.get(idx);
                if (f != null && f.getAbsolutePath().contains("custom_wallpapers")) return true;
            }
        }
        return false;
    }

    private void updateHomeShelfAnchor() {
        if (root == null || gridWrap == null || gridWrap.getHeight() <= 0) return;

        // Use the DockDecoration's real visual tray edge, derived from the laid-out card
        // bounds (not a focused tile, guessed host height, or an independent margin).
        int trayTop = horizontalDockTrayTopInRoot();
        if (trayTop == Integer.MIN_VALUE) {
            homeShelfAnchorReady = false;
            // Decoration geometry can become available on the next draw after the
            // RecyclerView's first measure. Retry a bounded number of frames even when
            // the user has not focused a Dock tile yet.
            if (dockRecycler != null && homeShelfAnchorRetryCount < 8) {
                homeShelfAnchorRetryCount++;
                dockRecycler.postOnAnimation(() -> {
                    if (!homeShelfAnchorReady) updateHomeShelfAnchor();
                });
            }
            return;
        }
        // Anchor both visible information bottoms to the measured Glass tray edge.
        // prayerTable is translated upward in XML; compensate that runtime translation
        // so its visible bottom, not the container bottom, receives the exact 30dp gap.
        int shelfGapPx = DockGeometry.islamicShelfDockGapPx(density);
        heroBottom = trayTop - shelfGapPx;
        islamicShelfBottomAnchor = heroBottom + islamicShelfVisualBottomOffsetPx();

        homeShelfAnchorRetryCount = 0;
        homeShelfAnchorReady = true;
        applyIslamicShelfPosition();
        if (heroShown && heroShelf != null) heroShelf.setY(heroBottom - heroShelf.getHeight());
    }

    /**
     * Returns the top of the actual horizontal Glass tray in root coordinates.
     * DockDecoration draws the tray from the minimum laid-out card top minus its
     * 14dp inset, so this measures the same visual boundary instead of a layout margin.
     */
    private int horizontalDockTrayTopInRoot() {
        if (root == null || dockRecycler == null || dockRecycler.getWidth() <= 0) {
            return Integer.MIN_VALUE;
        }
        int firstCardTop = Integer.MAX_VALUE;
        for (int i = 0; i < dockRecycler.getChildCount(); i++) {
            View item = dockRecycler.getChildAt(i);
            View card = item.findViewById(R.id.card);
            if (card == null || card.getHeight() <= 0) continue;
            Rect cardRect = new Rect(card.getLeft(), card.getTop(), card.getRight(), card.getBottom());
            root.offsetDescendantRectToMyCoords(item, cardRect);
            firstCardTop = Math.min(firstCardTop, cardRect.top);
        }
        if (firstCardTop == Integer.MAX_VALUE && tray != null && !tray.area.isEmpty()) {
            Rect hostRect = new Rect(0, 0, dockRecycler.getWidth(), dockRecycler.getHeight());
            root.offsetDescendantRectToMyCoords(dockRecycler, hostRect);
            firstCardTop = hostRect.top + Math.round(tray.area.top)
                    + Math.round(DockGeometry.trayPaddingPx(density));
        }
        if (firstCardTop == Integer.MAX_VALUE) return Integer.MIN_VALUE;
        return firstCardTop - Math.round(DockGeometry.trayPaddingPx(density));
    }

    private int islamicShelfVisualBottomOffsetPx() {
        View prayerTable = findViewById(R.id.prayerTable);
        if (prayerTable == null || prayerTable.getVisibility() != View.VISIBLE) return 0;
        return Math.max(0, -Math.round(prayerTable.getTranslationY()));
    }

    private void applyIslamicShelfPosition() {
        if (islamicShelf == null || Float.isNaN(islamicShelfBottomAnchor)) return;
        islamicShelf.setY(islamicShelfBottomAnchor - islamicShelf.getHeight());
    }

    private void showHero(int position) {
        if (movingPos >= 0) {
            hideShelfImmediately();
            return;
        }
        final String ambientKey = dockAdapter.keyAt(position);
        if (!homeShelfAnchorReady) updateHomeShelfAnchor();

        if (islamicShelf != null) {
            applyIslamicShelfPosition();
            islamicShelf.animate().cancel();
            if (!heroShown) {
                if (firstFrameHeld || resuming) islamicShelf.setAlpha(1f);
                else islamicShelf.animate().alpha(1f).setDuration(260).start();
            } else {
                islamicShelf.setAlpha(1f);
            }
        }

        // When using custom wallpaper or when description is turned off, disable the description part
        if (isCustomWallpaper() || !isWallpaperDescEnabled()) {
            if (heroShelf != null) {
                heroShelf.animate().cancel();
                heroShelf.setAlpha(0f);
                heroShelf.setVisibility(View.GONE);
            }
            requestAmbient(ambientKey);
            heroShown = true;
            return;
        }

        if (heroShelf != null) {
            heroShelf.setVisibility(View.VISIBLE);
        }

        // The place the picture is of, when there is one; the app's own name is the fallback for
        // the user's own wallpapers, which carry no title.
        final String label = placeName != null ? placeName : dockAdapter.labelAt(position);
        final String desc = placeName != null ? placeText : "";
        final String where = placeName != null ? placeCountry : "";
        float y = heroBottom - heroShelf.getHeight();
        boolean changed = !label.contentEquals(heroName.getText());

        if (reducedMotion) {
            // Snap the shelf instead of sliding and fading it: each of those frames repaints the
            // full-screen panel, and this switch exists for the GPUs that cannot afford it.
            heroShelf.animate().cancel();
            setHeroText(label, where, desc);
            heroShelf.setY(y);
            heroShelf.setTranslationX(0f);
            heroShelf.setAlpha(1f);
            requestAmbient(ambientKey);
            heroShown = true;
            return;
        }

        if (!heroShown) {
            setHeroText(label, where, desc);
            heroShelf.setY(y);
            heroShelf.setTranslationX(0f);
            // Coming back to Home, the words are simply there with the picture: faded in after the
            // first frame, they arrived a beat behind everything else.
            heroShelf.animate().cancel();
            if (firstFrameHeld || resuming) heroShelf.setAlpha(1f);
            else heroShelf.animate().alpha(1f).setDuration(260).start();
            requestAmbient(ambientKey);
            heroShown = true;
        } else if (changed) {
            heroShelf.animate().alpha(0f).translationX(-12 * density).setDuration(120).withEndAction(() -> {
                setHeroText(label, where, desc);
                heroShelf.setY(y);
                heroShelf.setTranslationX(12 * density);
                heroShelf.animate().alpha(1f).translationX(0f).setDuration(200).start();
            }).start();
            requestAmbient(ambientKey);
        } else {
            // Same words, different app: every dock app shares the place's name, so the colour has
            // to follow focus on its own rather than ride along with a change of text.
            heroShelf.setY(y);
            requestAmbient(ambientKey);
        }
    }



    /**
     * The shared Glider remains a single geometry/animation owner. Header capsule backgrounds
     * composite that same shape above their glass and below their text; the Dock keeps its own
     * established companion drawing path.
     */
    private void setUpGlider() {
        glider = new Glider(this, reducedMotion);
        // Behind the shelf's text, the pills and the tiles, so it never draws over any of them.
        root.addView(glider, root.indexOfChild(heroShelf), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        // The Glider is the only moving focus cursor; no secondary focus overlay is inflated.
    }

    private String topPillKeyForView(View view) {
        if (view == null) return null;
        int id = view.getId();
        if (id == R.id.locationPill) return "location";
        if (id == R.id.weatherAirQuality) return "weather";
        if (id == R.id.btnHome) return "home";
        if (id == R.id.btnInputs) return "inputs";
        if (id == R.id.btnWifi) return "wifi";
        if (id == R.id.btnAssistant) return "assistant";
        if (id == R.id.btnCandyBox) return "candy_box";
        if (id == R.id.btnSettings) return "settings";
        return null;
    }

    /** Back and OK keys whose press reached Home, so their release may act here. */
    private final java.util.Set<Integer> pressedHere = new java.util.HashSet<>();

    /** Set on a fresh start: until the first key press, the cursor is kept on Beranda. */
    private boolean holdBerandaFocus;
    private long holdBerandaUntil;

    /**
     * On a fresh start the tiles, the header and the window arrive one after another, and each could take the
     * focus for itself. Beranda is asked for at once and again as they settle, until the first key press.
     */
    private void keepBerandaFocus() {
        if (!holdBerandaFocus) return;
        for (long delay : new long[]{0, 250, 700, 1500, 3000}) {
            handler.postDelayed(() -> {
                if (!holdBerandaFocus || android.os.SystemClock.uptimeMillis() > holdBerandaUntil) {
                    holdBerandaFocus = false;
                    return;
                }
                if (isFinishing() || isDestroyed() || btnHome == null || openMenu != null || screensaverActive) return;
                if (btnHome.hasFocus()) return;
                if (btnHome.isShown() && btnHome.isFocusable()) {
                    lastFocusWasTopPill = true;
                    lastFocusedTopPillKey = "home";
                    btnHome.requestFocus();
                }
            }, delay);
        }
    }

    private View findTopPill(String key) {
        String normalized = NavigationState.normalizeTopPillKey(key);
        if (normalized == null) return null;
        int id;
        switch (normalized) {
            case "location": id = R.id.locationPill; break;
            case "weather": id = R.id.weatherAirQuality; break;
            case "home": id = R.id.btnHome; break;
            case "inputs": id = R.id.btnInputs; break;
            case "wifi": id = R.id.btnWifi; break;
            case "assistant": id = R.id.btnAssistant; break;
            case "candy_box": id = R.id.btnCandyBox; break;
            case "settings": id = R.id.btnSettings; break;
            default: return null;
        }
        return findViewById(id);
    }

    private boolean isTopPill(View v) {
        int id = v.getId();
        return id == R.id.locationPill || id == R.id.weatherAirQuality || id == R.id.btnHome
                || id == R.id.btnInputs || id == R.id.btnWifi || id == R.id.btnAssistant
                || id == R.id.btnCandyBox || id == R.id.btnSettings;
    }

    /** Sends the focus shape onto a pill: from a tile it glides up and narrows into the pill. */
    private void moveTopHighlight(View pill) {
        if (pill == null || glider == null) return;
        // Keep the root Glider visible while it crosses the gap from Dock to header.
        // The capsule companion paints the same shape above its glass once it reaches the pill;
        // after arrival, companion-only mode prevents a stray shape behind transparent Home chrome.
        glider.setCompanionOnly(false);
        if (!resuming) SoundEffects.playNav();
        pill.getLocationInWindow(pillAt);
        glider.getLocationInWindow(rootAt);
        float l = pillAt[0] - rootAt[0], t = pillAt[1] - rootAt[1];
        glassShown = false;
        gliderOnPill = true;
        glider.setStyle(Glider.DARK);
        // Header coordinates are absolute to the root, so preserve the same geometry while
        // clearing the old Grid scroll compensation. moveToScreen uses the existing Glider spring.
        glider.moveToScreen(l, t, l + pill.getWidth(), t + pill.getHeight(),
                Math.min(20f * density, pill.getHeight() / 2f));
        glider.onArrive(() -> {
            if (gliderOnPill) glider.setCompanionOnly(true);
        });
    }

    /** The shelf's two lines. An empty description takes no room, so the title keeps its place. */
    private void setHeroText(String title, String where, String desc) {
        if (heroName == null || heroWhere == null || heroDesc == null) return;
        heroName.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, titleSizeSp(title));
        heroName.setText(title);
        heroWhere.setText(where);
        heroWhere.setVisibility(where == null || where.isEmpty() ? View.GONE : View.VISIBLE);
        // The description sits further down under a country line; with none, close under the name.
        ViewGroup.MarginLayoutParams descLp = (ViewGroup.MarginLayoutParams) heroDesc.getLayoutParams();
        if (descLp != null) {
            int top = Math.round(((where == null || where.isEmpty()) ? 6f : 9.5f) * density);
            if (descLp.topMargin != top) {
                descLp.topMargin = top;
                heroDesc.setLayoutParams(descLp);
            }
        }
        heroDesc.setText(desc);
        heroDesc.setVisibility(desc == null || desc.isEmpty() ? View.GONE : View.VISIBLE);
    }

    /**
     * Shouting titles are calmed down: "THE RIBBON HERO" becomes "The Ribbon Hero". A title that
     * already has lower case is left exactly as its studio wrote it, so "LEGO Star Wars" and
     * "WALL·E" keep their capitals instead of being flattened to "Lego" and "Wall·e".
     */
    private static String titleCase(String title) {
        if (title == null || title.isEmpty()) return title;
        for (int i = 0; i < title.length(); i++) {
            if (Character.isLowerCase(title.charAt(i))) return title;
        }
        StringBuilder out = new StringBuilder(title.length());
        boolean start = true;
        for (int i = 0; i < title.length(); i++) {
            char c = title.charAt(i);
            out.append(start ? Character.toUpperCase(c) : Character.toLowerCase(c));
            // A new word begins after a space or any of the marks a title tends to use.
            start = c == ' ' || c == '-' || c == ':' || c == '.' || c == '\'' || c == '(' || c == '/';
        }
        return out.toString();
    }

    /**
     * The largest size at which the name still fits on one line, up to its share of the width.
     * Names run longer than app names ("Wroclaw Market Square"), and a name cut short tells the
     * viewer nothing, so a long one is set smaller rather than clipped.
     */
    private float titleSizeSp(String title) {
        if (title == null || title.isEmpty() || heroNameMaxWidth <= 0) return HERO_TITLE_MAX_SP;
        android.text.TextPaint paint = new android.text.TextPaint(heroName.getPaint());
        float scaled = getResources().getDisplayMetrics().scaledDensity;
        for (float sp = HERO_TITLE_MAX_SP; sp > HERO_TITLE_MIN_SP; sp -= 2f) {
            paint.setTextSize(sp * scaled);
            if (paint.measureText(title) <= heroNameMaxWidth) return sp;
        }
        return HERO_TITLE_MIN_SP;
    }

    /**
     * Follows the rotation: the shelf names whichever place is on screen. Called after the picture
     * changes, so the words and the picture never disagree.
     */
    private void setPlace(File picture) {
        if ((picture != null && picture.getAbsolutePath().contains("custom_wallpapers")) || !isWallpaperDescEnabled()) {
            placeName = null;
            placeText = "";
            placeCountry = "";
            if (heroShelf != null) {
                heroShelf.animate().cancel();
                heroShelf.animate().alpha(0f).setDuration(reducedMotion ? 100 : 250).withEndAction(() -> {
                    if (heroShelf != null) heroShelf.setVisibility(View.GONE);
                }).start();
            }
            return;
        }
        if (heroShelf != null && isWallpaperDescEnabled()) {
            heroShelf.setVisibility(View.VISIBLE);
        }
        String[] about = WallpaperMetadata.describe(picture);
        if (about == null) {
            about = placesMode ? PlaceWallpapers.describe(picture) : OnlineWallpapers.describe(picture);
        }
        String title = about != null ? titleCase(about[0]) : null;
        String overview = about != null ? about[1] : "";
        String country = about != null && about.length > 2 ? about[2] : "";
        if (country != null) {
            country = country.replaceAll("(?i)\\bunsplash\\s*•?\\s*", "").trim();

        }
        if (title != null) {
            title = title.replaceAll("(?i)\\bunsplash\\s*•?\\s*", "").trim();
        }
        if (title == null ? placeName == null : title.equals(placeName)) return;
        placeName = title;
        placeText = overview;
        placeCountry = country;
        // When the shelf is up, the words fade out with the old picture and back in with the new
        // one, inside the picture's own cross-fade: swapped at once, the next place's name sat over
        // the last one's picture while it faded. The layout listener puts the shelf back where it
        // belongs once the new lines have been measured.
        if (heroShown && title != null) {
            final String t = title;
            final String c = country;
            final String o = overview;
            heroShelf.animate().cancel();
            heroShelf.animate().alpha(0f).setDuration(reducedMotion ? 100 : 250).withEndAction(() -> {
                setHeroText(t, c, o);
                if (heroShown) heroShelf.animate().alpha(1f).setDuration(reducedMotion ? 120 : 400).start();
            }).start();
        }
    }

    /**
     * The glow used to be a full-screen radial GradientDrawable. On Android 10 that drawable is
     * drawn on the CPU, so fading it for half a second redrew 1920×1080 every frame and the
     * highlight looked like it was running at a few frames per second. A small bitmap stretched
     * over the screen is one texture; changing apps only uploads it once.
     */
    private void setAmbient(int color) {
        setAmbient(color, false);
    }

    private FadeTopFrame gridWrap;
    /** Home Universal Classic's single scroll owner for the Dock row and the complete app Grid. */
    private ClassicHomeScrollView classicHomeScroll;
    private LinearLayout classicHomeContent;
    private boolean classicHomeHostActive;
    /** Header row is removed from layout while Classic Grid owns normal DPAD focus. */
    private boolean classicGridChromeHidden;
    /** Debounces repeated DPAD_DOWN events while the Dock-to-Grid focus handoff is settling. */
    private boolean classicDockGridHandoffPending;
    /** One-frame-synchronized focus interpolation owned only by the Classic vertical ScrollView. */
    private boolean classicGliderBlendActive;
    private View classicGliderBlendSource;
    private View classicGliderBlendTarget;
    /** Left, top, right, bottom and radius gap between the Glider and the source card at the start. */
    private final float[] classicGliderBlendOffset = new float[5];
    private final ClassicGliderBlend classicGliderBlend = new ClassicGliderBlend();
    /** Logical Grid destination while repeated DPAD events arrive before Android focus settles. */
    private int classicPendingGridPosition = RecyclerView.NO_POSITION;
    /** The Dock slot DOWN was last pressed on and the Grid column it led to. */
    private int classicReturnSlot;
    private int classicReturnColumn = RecyclerView.NO_POSITION;
    /** True while visible cards are being reflowed for one Classic Move Mode step. */
    private boolean classicMoveReflowPending;
    private int classicGridHeaderOriginalVisibility = View.VISIBLE;
    private View classicDockSpacer;
    private int classicDockHeightPx;
    private ViewGroup classicAppsOriginalParent;
    private ViewGroup.LayoutParams classicAppsOriginalParams;
    private int classicAppsOriginalIndex = -1;
    private long lastClassicMoveAt;

    /** Turns the top fade on while any row reaches into its band, with room for a focused tile's zoom. */
    private void updateTopFade() {
        if (gridWrap == null || grid == null) return;
        float band = 56 * density + 24 * density;
        boolean inBand = false;
        int scrollY = classicHomeHostActive && classicHomeScroll != null
                ? classicHomeScroll.getScrollY() : 0;
        for (int i = 0; i < grid.getChildCount() && !inBand; i++) {
            View child = grid.getChildAt(i);
            int top = grid.getTop() + child.getTop() + Math.round(child.getTranslationY()) - scrollY;
            inBand = top < band && top + child.getHeight() > 0;
        }
        gridWrap.setFadeStrength(inBand ? 1f : 0f);
    }

    /** Applies independent geometry to the Dock and App Grid without changing the grid span. */
    private boolean parkDock() {
        if (gridWrap == null || grid == null || dockRecycler == null || dockAdapter == null
                || gridWrap.getWidth() <= 0 || gridWrap.getHeight() <= 0) return false;
        if (classicHomeHostActive) {
            // Classic already owns the ScrollView hierarchy and adapter partition. A layout
            // pass is geometry-only: refreshing the adapter here would rebind every tile,
            // interrupt focus ownership and invalidate the Dock tray during focus movement.
            updateClassicDockSpacer();
            return true;
        }
        // applyDockLayout() rebinds the Dock, which requests another layout pass and lands here
        // again. Without this check Horizontal mode re-laid out for ever: its cards never had a
        // settled position, so the tray was not drawn and DPAD could not find a tile to focus.
        if (horizontalCarouselMode && carouselGeometryIsCurrent()) return true;
        applyDockLayout();
        return true;
    }

    private int carouselGeometryWidth, carouselGeometryHeight, carouselGeometryCapacity, carouselGeometryCount;

    private boolean carouselGeometryIsCurrent() {
        return carouselGeometryWidth == gridWrap.getWidth() && carouselGeometryHeight == gridWrap.getHeight()
                && carouselGeometryCapacity == DockPreferences.load(this).capacity
                && carouselGeometryCount == dockAdapter.getItemCount();
    }

    /** Applies the 30dp horizontal safe inset while preserving the 29dp top safe edge. */
    private void applyHomeShelfSafeMargins() {
        int inset = DockGeometry.safeHorizontalInsetPx(density);
        if (heroShelf != null && heroShelf.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) heroShelf.getLayoutParams();
            params.setMarginStart(inset);
            heroShelf.setLayoutParams(params);
        }
        if (islamicShelf != null && islamicShelf.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) islamicShelf.getLayoutParams();
            params.setMarginEnd(inset);
            params.topMargin = DockGeometry.safeTopInsetPx(density);
            islamicShelf.setLayoutParams(params);
        }
    }

    /**
     * Home Universal Classic renders the Dock and every app row in one vertical scroll surface.
     * The existing RecyclerView adapters remain the renderers, while the scroll ownership and
     * focus progression are replaced here; no second progressive Dock/Grid state is retained.
     */
    private void activateClassicHomeHost() {
        if (classicHomeScroll == null) {
            classicHomeScroll = new ClassicHomeScrollView(this);
            classicHomeContent = new LinearLayout(this);
            classicHomeContent.setOrientation(LinearLayout.VERTICAL);
            classicHomeContent.setClipChildren(false);
            classicHomeContent.setClipToPadding(false);
            classicHomeContent.setPadding(0, 0, 0, DockGeometry.safeBottomInsetPx(density));
            classicHomeScroll.addView(classicHomeContent,
                    new android.widget.ScrollView.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            Backdrop.watch(classicHomeScroll);
            classicHomeScroll.setGlideListener(new ClassicHomeScrollView.GlideListener() {
                @Override public void onGlideFrame(float progress) {
                    syncClassicGliderBlend(progress);
                }

                @Override public void onGlideEnd() {
                    finishClassicGliderBlend();
                }
            });
            classicHomeScroll.setOnScrollChangeListener((View v, int x, int y, int oldX, int oldY) -> {
                updateTopFade();
                updateHomeShelfAnchor();
                if (!glassShown || glider == null) return;
                if (movingPos >= 0) {
                    syncFocusedAppGliderImmediately();
                    return;
                }
                if (classicGliderBlendActive) return; // onGlideFrame draws this frame.
                View focused = getCurrentFocus();
                if (focused != null && isDescendantOf(focused, dockRecycler)) syncFocusedDockGlider();
                else syncFocusedAppGlider();
            });
        }
        if (classicHomeHostActive) {
            updateClassicDockSpacer();
            return;
        }

        if (appsLabel != null && appsLabel.getParent() instanceof ViewGroup) {
            classicAppsOriginalParent = (ViewGroup) appsLabel.getParent();
            classicAppsOriginalIndex = classicAppsOriginalParent.indexOfChild(appsLabel);
            classicAppsOriginalParams = appsLabel.getLayoutParams();
            classicAppsOriginalParent.removeView(appsLabel);
        }
        if (grid.getParent() instanceof ViewGroup) ((ViewGroup) grid.getParent()).removeView(grid);
        if (dockRecycler.getParent() instanceof ViewGroup) ((ViewGroup) dockRecycler.getParent()).removeView(dockRecycler);
        classicHomeContent.removeAllViews();

        dockRecycler.setLayoutManager(new CarouselLinearLayoutManager(this,
                android.widget.LinearLayout.HORIZONTAL, false));
        dockRecycler.setManualHorizontalFocus(false);
        dockRecycler.setClipChildren(false);
        dockRecycler.setClipToPadding(false);
        dockRecycler.setTranslationX(0f);
        dockRecycler.setTranslationY(0f);
        dockRecycler.setPadding(0, 0, 0, 0);

        int viewport = gridWrap.getWidth() > 0 ? gridWrap.getWidth()
                : Math.max(1, getResources().getDisplayMetrics().widthPixels - 2 * DockGeometry.safeHorizontalInsetPx(density));
        int inner = DockGeometry.horizontalContentWidthPx(viewport, density);
        int dockCapacity = dockAdapter.dockCapacity();
        int tileWidth = DockGeometry.horizontalDockTileWidthPx(inner, dockCapacity, density);
        int tileHeight = DockGeometry.tileHeightPx(tileWidth);
        int dockHeight = DockGeometry.horizontalDockHeightPx(tileHeight, density);
        int slotWidth = DockGeometry.horizontalDockSlotWidthPx(inner, dockCapacity, density);
        int dockCount = dockAdapter.getItemCount();
        int center = DockGeometry.horizontalCenterOffsetPx(inner, slotWidth, dockCount);
        dockRecycler.setPadding(center, 0, center, 0);
        dockAdapter.setHorizontalViewportWidth(viewport);
        int dockBottomMargin = DockGeometry.horizontalDockBottomMarginPx(tileHeight, density);
        LinearLayout.LayoutParams classicDockParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dockHeight);
        classicDockParams.bottomMargin = dockBottomMargin;
        dockRecycler.setLayoutParams(classicDockParams);

        classicDockHeightPx = dockHeight + dockBottomMargin;
        classicDockSpacer = new View(this);
        classicDockSpacer.setFocusable(false);
        classicDockSpacer.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        classicHomeContent.addView(classicDockSpacer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(0, gridWrap.getHeight() - classicDockHeightPx)));

        if (appsLabel != null) {
            appsLabel.setVisibility(adapter != null && adapter.getItemCount() > 0 ? View.VISIBLE : View.GONE);
            ViewGroup.LayoutParams labelParams = classicAppsOriginalParams != null
                    ? classicAppsOriginalParams
                    : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT);
            classicHomeContent.addView(appsLabel, labelParams);
        }
        grid.setVisibility(View.VISIBLE);
        grid.setTranslationY(0f);
        grid.setNestedScrollingEnabled(false);
        grid.setHasFixedSize(false);
        grid.setClipChildren(false);
        grid.setClipToPadding(false);
        grid.setPadding(grid.getPaddingLeft(), gridBasePaddingTop,
                grid.getPaddingRight(), gridBasePaddingBottom);
        grid.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        classicHomeContent.addView(dockRecycler, 1);
        classicHomeContent.addView(grid);
        gridWrap.removeAllViews();
        gridWrap.addView(classicHomeScroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        classicHomeHostActive = true;
        dockRecycler.setVisibility(dockCount > 0 ? View.VISIBLE : View.GONE);
        classicHomeScroll.jumpTo(0);
        grid.requestLayout();
        dockRecycler.requestLayout();
    }

    /** Restore the independent RecyclerView hosts only when the user explicitly selects Horizontal mode. */
    private void deactivateClassicHomeHost() {
        boolean wasActive = classicHomeHostActive;
        // Cleared first so restoring the header does not queue a scroll correction for this host.
        classicHomeHostActive = false;
        setClassicGridChromeHidden(false);
        if (!wasActive) return;
        if (classicHomeContent != null) classicHomeContent.removeAllViews();
        if (classicHomeScroll != null && classicHomeScroll.getParent() == gridWrap) {
            gridWrap.removeView(classicHomeScroll);
        }
        grid.setNestedScrollingEnabled(true);
        grid.setHasFixedSize(true);
        grid.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        dockRecycler.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        gridWrap.addView(grid);
        gridWrap.addView(dockRecycler);
        if (appsLabel != null && classicAppsOriginalParent != null
                && appsLabel.getParent() == null) {
            int index = classicAppsOriginalIndex < 0 ? classicAppsOriginalParent.getChildCount()
                    : Math.min(classicAppsOriginalIndex, classicAppsOriginalParent.getChildCount());
            classicAppsOriginalParent.addView(appsLabel, index, classicAppsOriginalParams);
        }
        clearClassicGliderBlend();
    }

    /**
     * Align the "Aplikasi lainnya" label to the actual first app card, not a screen-wide
     * guessed inset. The card is centered in its Grid column, so use its measured window
     * coordinate after RecyclerView has completed layout.
     */
    private void alignAppsLabelWithFirstGridCard() {
        if (appsLabel == null || grid == null || appsLabel.getVisibility() != View.VISIBLE) return;
        grid.post(() -> {
            if (appsLabel == null || grid == null || appsLabel.getVisibility() != View.VISIBLE) return;
            RecyclerView.ViewHolder holder = grid.findViewHolderForAdapterPosition(0);
            View card = holder == null ? null : holder.itemView.findViewById(R.id.card);
            View parent = appsLabel.getParent() instanceof View ? (View) appsLabel.getParent() : null;
            if (card == null || parent == null || card.getWidth() <= 0) return;
            int[] parentAt = new int[2];
            int[] cardAt = new int[2];
            parent.getLocationInWindow(parentAt);
            card.getLocationInWindow(cardAt);
            int start = Math.max(0, cardAt[0] - parentAt[0] - parent.getPaddingStart());
            ViewGroup.LayoutParams raw = appsLabel.getLayoutParams();
            if (!(raw instanceof ViewGroup.MarginLayoutParams)) return;
            ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) raw;
            if (params.getMarginStart() == start) return;
            params.setMarginStart(start);
            appsLabel.setLayoutParams(params);
        });
    }

    private void updateClassicDockSpacer() {
        if (!classicHomeHostActive || classicDockSpacer == null || gridWrap == null
                || classicHomeScroll == null || dockRecycler == null) return;
        int viewport = gridWrap.getWidth() > 0 ? gridWrap.getWidth()
                : Math.max(1, getResources().getDisplayMetrics().widthPixels
                        - 2 * DockGeometry.safeHorizontalInsetPx(density));
        int inner = DockGeometry.horizontalContentWidthPx(viewport, density);
        int dockCapacity = dockAdapter.dockCapacity();
        int tileWidth = DockGeometry.horizontalDockTileWidthPx(inner, dockCapacity, density);
        int tileHeight = DockGeometry.tileHeightPx(tileWidth);
        int dockHeight = DockGeometry.horizontalDockHeightPx(tileHeight, density);
        int dockBottomMargin = DockGeometry.horizontalDockBottomMarginPx(tileHeight, density);
        classicDockHeightPx = dockHeight + dockBottomMargin;
        ViewGroup.LayoutParams dockParams = dockRecycler.getLayoutParams();
        if (dockParams != null) {
            boolean dockLayoutChanged = dockParams.height != dockHeight;
            if (dockLayoutChanged) dockParams.height = dockHeight;
            if (dockParams instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) dockParams;
                if (margins.bottomMargin != dockBottomMargin) {
                    margins.bottomMargin = dockBottomMargin;
                    dockLayoutChanged = true;
                }
            }
            // setLayoutParams() always requests a parent layout. The gridWrap layout listener
            // calls this method again, so only publish params when a measured value changed.
            if (dockLayoutChanged) dockRecycler.setLayoutParams(dockParams);
        }
        dockAdapter.setHorizontalViewportWidth(viewport);
        int slot = DockGeometry.horizontalDockSlotWidthPx(inner, dockCapacity, density);
        int center = DockGeometry.horizontalCenterOffsetPx(inner, slot, dockAdapter.getItemCount());
        dockRecycler.setPadding(center, 0, center, 0);
        dockRecycler.setHorizontalViewportClip(false, center);
        ViewGroup.LayoutParams spacerParams = classicDockSpacer.getLayoutParams();
        int wanted = Math.max(0, gridWrap.getHeight() - classicDockHeightPx);
        if (spacerParams != null && spacerParams.height != wanted) {
            spacerParams.height = wanted;
            classicDockSpacer.setLayoutParams(spacerParams);
        }
    }

    private void scrollClassicHomeToRow(int position, View card) {
        if (!classicHomeHostActive || classicHomeScroll == null || classicHomeContent == null
                || card == null) return;
        int target = classicHomeScrollTarget(position, card);
        if (Math.abs(classicHomeScroll.getScrollY() - target) > Math.round(8 * density)) {
            classicHomeScroll.glideTo(target, reducedMotion);
        }
    }

    /** Refresh the two Classic adapters without rebuilding their shared ScrollView host. */
    private void refreshClassicMoveAdapters() {
        if (!classicHomeHostActive || dockAdapter == null || dockRecycler == null) {
            applyDockLayout();
            return;
        }
        // Both adapters have already been refreshed by the transaction caller. Only reconcile
        // decoration visibility here; never detach/rebuild the host or reset its ScrollView offset.
        int count = dockAdapter.getItemCount();
        if (tray != null && lastDockDecorationCount != count) {
            tray.update(count, false);
            lastDockDecorationCount = count;
            dockRecycler.invalidateItemDecorations();
        }
        dockRecycler.setVisibility(count > 0 ? View.VISIBLE : View.GONE);
    }

    /** Every consumer of the column count changes together, before the rows are laid out again. */
    private void applyGridColumns(int columns) {
        adapter.setGridColumns(columns);
        if (COLUMNS == columns) return;
        COLUMNS = columns;
        classicPendingGridPosition = RecyclerView.NO_POSITION;
        classicReturnColumn = RecyclerView.NO_POSITION;
        ((GridLayoutManager) grid.getLayoutManager()).setSpanCount(columns);
    }

    private void applyDockLayout() {
        if (gridWrap == null || grid == null || dockRecycler == null || dockAdapter == null) return;
        DockPreferences preferences = DockPreferences.load(this);
        applyGridColumns(preferences.capacity);
        // Two distinct presentation and navigation contracts:
        // VERTICAL = one scrolling page, Dock then Grid; HORIZONTAL = every app in the Dock carousel.
        boolean classicOrderedMode = preferences.orientation == DockPreferences.Orientation.VERTICAL;
        horizontalCarouselMode = preferences.orientation == DockPreferences.Orientation.HORIZONTAL;
        boolean appModeChanged = adapter.isClassicVerticalMode() != classicOrderedMode;
        adapter.setClassicVerticalMode(classicOrderedMode);
        if (appModeChanged) {
            adapter.invalidateCache();
            adapter.reload(cards);
        }
        adapter.refreshPresentation();
        dockAdapter.setVertical(false);
        dockAdapter.setCarouselMode(horizontalCarouselMode);
        dockAdapter.refresh();
        dockRecycler.setClipChildren(horizontalCarouselMode);
        if (!horizontalCarouselMode) {
            stopCarouselPan();
            stopGridScroll();
            grid.setTranslationY(0f);
            dockRecycler.setTranslationY(0f);
            dockRecycler.setClipChildren(false);
            dockRecycler.setClipToPadding(false);
            RecyclerView.LayoutManager classicManager = dockRecycler.getLayoutManager();
            if (!(classicManager instanceof CarouselLinearLayoutManager)
                    || ((CarouselLinearLayoutManager) classicManager).getOrientation()
                    != android.widget.LinearLayout.HORIZONTAL) {
                dockRecycler.setLayoutManager(new CarouselLinearLayoutManager(
                        this, android.widget.LinearLayout.HORIZONTAL, false));
            }
            int dockCount = dockAdapter.getItemCount();
            if (tray == null) {
                tray = new DockDecoration(dockCount, density, false);
                tray.setGlider(glider);
                dockRecycler.addItemDecoration(tray);
                lastDockDecorationCount = dockCount;
            } else if (lastDockDecorationCount != dockCount) {
                tray.update(dockCount, false);
                lastDockDecorationCount = dockCount;
                dockRecycler.invalidateItemDecorations();
            }
            tray.setHorizontalTailInsetPx(0);
            dockRecycler.invalidateItemDecorations();
            activateClassicHomeHost();
            int viewport = gridWrap.getWidth() > 0 ? gridWrap.getWidth()
                    : Math.max(1, getResources().getDisplayMetrics().widthPixels
                            - 2 * DockGeometry.safeHorizontalInsetPx(density));
            int inner = DockGeometry.horizontalContentWidthPx(viewport, density);
            int slot = DockGeometry.horizontalDockSlotWidthPx(inner, dockAdapter.dockCapacity(), density);
            int center = DockGeometry.horizontalCenterOffsetPx(inner, slot, dockCount);
            dockRecycler.setPadding(center, 0, center, 0);
            dockRecycler.setHorizontalViewportClip(false, center);
            dockAdapter.setHorizontalViewportWidth(viewport);
            dockRecycler.setVisibility(dockCount > 0 ? View.VISIBLE : View.GONE);
            grid.setVisibility(View.VISIBLE);
            if (appsLabel != null) appsLabel.setVisibility(adapter.getItemCount() > 0 ? View.VISIBLE : View.GONE);
            classicHomeScroll.post(() -> {
                if (classicHomeHostActive) {
                    classicHomeScroll.jumpTo(0);
                    updateTopFade();
                    updateHomeShelfAnchor();
                    alignAppsLabelWithFirstGridCard();
                }
            });
            return;
        }
        deactivateClassicHomeHost();
        dockRecycler.setClipChildren(true);
        // Use RecyclerView's full padded content area and apply a symmetric visual clip below.
        // The extra scroll extent is a final-item decoration, not host padding.
        dockRecycler.setClipToPadding(false);
        stopGridScroll();
        grid.setTranslationY(0f);
        dockRecycler.setTranslationY(0f);
        // Every app is in the Dock carousel here, so the Grid and its label stay out of sight.
        if (appsLabel != null) appsLabel.setVisibility(View.GONE);
        boolean gridVisibilityChanged = grid.getVisibility() != View.GONE;
        grid.setVisibility(View.GONE);
        grid.setClipToPadding(false);
        int orientation = android.widget.LinearLayout.HORIZONTAL;
        RecyclerView.LayoutManager current = dockRecycler.getLayoutManager();
        if (!(current instanceof CarouselLinearLayoutManager)
                || ((CarouselLinearLayoutManager) current).getOrientation() != orientation) {
            dockRecycler.setLayoutManager(new CarouselLinearLayoutManager(this, orientation, false));
        }

        int dockCount = dockAdapter.getItemCount();
        CarouselLinearLayoutManager carouselLayout =
                (CarouselLinearLayoutManager) dockRecycler.getLayoutManager();
        int carouselPrelayoutExtent =
                Math.max(1, getResources().getDisplayMetrics().widthPixels) * Math.max(1, dockCount);
        carouselLayout.setKeepAllCarouselItems(true, carouselPrelayoutExtent);
        dockRecycler.setManualHorizontalFocus(true);
        if (tray == null) {
            tray = new DockDecoration(dockCount, density, false);
            tray.setGlider(glider);
            dockRecycler.addItemDecoration(tray);
            lastDockDecorationCount = dockCount;
        } else if (lastDockDecorationCount != dockCount) {
            tray.update(dockCount, false);
            lastDockDecorationCount = dockCount;
            dockRecycler.invalidateItemDecorations();
        }

        FrameLayout.LayoutParams gridParams = new FrameLayout.LayoutParams((FrameLayout.LayoutParams) grid.getLayoutParams());
        FrameLayout.LayoutParams dockParams = new FrameLayout.LayoutParams((FrameLayout.LayoutParams) dockRecycler.getLayoutParams());
        gridParams.width = ViewGroup.LayoutParams.MATCH_PARENT;
        gridParams.height = ViewGroup.LayoutParams.MATCH_PARENT;
        dockParams.gravity = Gravity.BOTTOM;
        boolean hasDock = dockCount > 0;
        if (!hasDock) dockRecycler.setHorizontalViewportClip(false, 0);
        int wantedDockVisibility = hasDock ? View.VISIBLE : View.GONE;
        boolean dockVisibilityChanged = dockRecycler.getVisibility() != wantedDockVisibility;
        dockRecycler.setVisibility(wantedDockVisibility);

        dockRecycler.setTranslationX(0f);
        if (!hasDock) {
            dockRecycler.setPadding(0, 0, 0, 0);
        }
        gridParams.leftMargin = 0;
        gridParams.topMargin = 0;
        gridParams.rightMargin = 0;
        gridParams.bottomMargin = 0;
        if (hasDock) {
            // The Dock host, clock/header and both Home shelves share the 30dp horizontal safe frame.
            // Do not extend the host or apply a second inset: its left and right edges must match.
            int dockViewportWidth = gridWrap.getWidth();
            int inner = DockGeometry.horizontalContentWidthPx(dockViewportWidth, density);
            gridParams.width = DockGeometry.horizontalGridWidthPx(inner, preferences.capacity);
            // The approved bottom-anchored Dock baseline.
            gridParams.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            dockParams.gravity = Gravity.BOTTOM | Gravity.START;
            dockParams.width = dockViewportWidth;
            dockAdapter.setHorizontalViewportWidth(dockViewportWidth);
            dockParams.rightMargin = 0;
            // Keep the approved Dock geometry. Horizontal renders the full inventory
            // in this Carousel; Classic keeps its Dock partition and separate Grid.
            int dockTileWidth = DockGeometry.horizontalDockTileWidthPx(inner, preferences.capacity, density);
            int dockTileHeight = DockGeometry.tileHeightPx(dockTileWidth);
            int dockHeight = DockGeometry.horizontalDockHeightPx(dockTileHeight, density);
            int dockSlotWidth = DockGeometry.horizontalDockSlotWidthPx(inner, preferences.capacity, density);
            int dockCenterOffset = DockGeometry.horizontalCenterOffsetPx(
                    inner, dockSlotWidth, Math.min(dockCount, preferences.capacity));
            dockRecycler.setPadding(dockCenterOffset, dockRecycler.getPaddingTop(),
                    dockCenterOffset, dockRecycler.getPaddingBottom());
            dockRecycler.setHorizontalViewportClip(true, dockCenterOffset);

            // Keep the content viewport and its clipping symmetric. Extra horizontal travel
            // lives after the final item's decoration, so no card is resized or edge-clipped.
            int carouselTailInset = DockGeometry.horizontalCarouselTailInsetPx(dockViewportWidth,
                    dockSlotWidth, dockCount, preferences.capacity, dockCenterOffset);
            if (tray.setHorizontalTailInsetPx(carouselTailInset)) {
                dockRecycler.invalidateItemDecorations();
            }
            dockRecycler.setTranslationX(0f);

            int dockBottomMargin = DockGeometry.horizontalDockBottomMarginPx(dockTileHeight, density);
            dockParams.height = dockHeight;
            dockParams.leftMargin = 0;
            dockParams.topMargin = 0;
            dockParams.bottomMargin = dockBottomMargin;

            if (grid.getPaddingTop() != gridBasePaddingTop || grid.getPaddingBottom() != 0) {
                grid.setPadding(grid.getPaddingLeft(), gridBasePaddingTop,
                        grid.getPaddingRight(), 0);
            }
        } else {
            gridParams.width = ViewGroup.LayoutParams.MATCH_PARENT;
            gridParams.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            dockParams.width = ViewGroup.LayoutParams.MATCH_PARENT;
            dockParams.height = 0;
            dockParams.leftMargin = 0;
            dockParams.topMargin = 0;
            dockParams.rightMargin = 0;
            dockParams.bottomMargin = 0;
            gridParams.bottomMargin = 0;
            if (grid.getPaddingTop() != gridBasePaddingTop || grid.getPaddingBottom() != gridBasePaddingBottom) {
                grid.setPadding(grid.getPaddingLeft(), gridBasePaddingTop,
                        grid.getPaddingRight(), gridBasePaddingBottom);
            }
        }

        carouselGeometryWidth = gridWrap.getWidth();
        carouselGeometryHeight = gridWrap.getHeight();
        carouselGeometryCapacity = preferences.capacity;
        carouselGeometryCount = dockCount;

        boolean gridLayoutChanged = !sameLayoutParams(grid.getLayoutParams(), gridParams);
        boolean dockLayoutChanged = !sameLayoutParams(dockRecycler.getLayoutParams(), dockParams);
        if (gridLayoutChanged) grid.setLayoutParams(gridParams);
        if (dockLayoutChanged) dockRecycler.setLayoutParams(dockParams);
        if (gridLayoutChanged || dockLayoutChanged || dockVisibilityChanged || gridVisibilityChanged) {
            grid.requestLayout();
            dockRecycler.requestLayout();
        }
    }

    private boolean sameLayoutParams(ViewGroup.LayoutParams current, ViewGroup.LayoutParams next) {
        if (!(current instanceof FrameLayout.LayoutParams) || !(next instanceof FrameLayout.LayoutParams)) return false;
        FrameLayout.LayoutParams a = (FrameLayout.LayoutParams) current;
        FrameLayout.LayoutParams b = (FrameLayout.LayoutParams) next;
        return a.width == b.width && a.height == b.height && a.gravity == b.gravity
                && a.leftMargin == b.leftMargin && a.topMargin == b.topMargin
                && a.rightMargin == b.rightMargin && a.bottomMargin == b.bottomMargin;
    }

    /**
     * Home's first frame waits until Home is whole: tiles bound and laid out, the dock parked at the
     * bottom and the wallpaper in. Drawn as soon as the window was ready, it showed the glass tray
     * floating empty near the top, then the tiles, then the dock dropping into place. This matters
     * most after a long stay in another app, when Android has reclaimed the launcher and Home starts
     * from nothing. The wait is capped, so Home can never hang on a slow picture.
     */
    private void holdFirstFrame() {
        final long start = android.os.SystemClock.uptimeMillis();
        firstFrameHeld = true;
        final boolean expectsWallpaper = !wallpapers.isEmpty() || (config.wallpaper != null && !placesMode) || config.wallpaperOnline;
        root.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                // Parked here rather than by the layout listener alone: while frames are held, the
                // second layout pass that listener relies on does not always come.
                boolean parked = parkDock();
                // The place's name and lines come in the same frame as the picture they describe,
                // whenever focus lands in the dock, where the shelf shows.
                int gridCount = adapter == null ? 0 : adapter.getItemCount();
                int dockCount = dockAdapter == null ? 0 : dockAdapter.getItemCount();
                boolean hasTiles = gridCount > 0 || dockCount > 0;
                boolean gridReady = grid.getVisibility() != View.VISIBLE || gridCount == 0 || grid.getChildCount() > 0;
                boolean dockReady = dockCount == 0 || dockRecycler.getChildCount() > 0;
                boolean focusReady = heroShown || !lastFocusedDock || dockCount == 0;
                boolean whole = hasTiles && gridReady && dockReady && parked
                        && (wallBitmap != null || !expectsWallpaper) && focusReady;
                if (!whole && android.os.SystemClock.uptimeMillis() - start < FIRST_FRAME_WAIT_MS) {
                    return false;   // skip this frame; the next traversal asks again
                }
                root.getViewTreeObserver().removeOnPreDrawListener(this);
                firstFrameHeld = false;
                android.util.Log.i("TvHome.Perf", "first frame after " + (android.os.SystemClock.uptimeMillis() - start)
                        + " ms" + (whole ? "" : " (gave up waiting: tiles=" + adapter.getItemCount()
                        + " gridLaidOut=" + grid.getChildCount() + " dockItems=" + (dockAdapter == null ? 0 : dockAdapter.getItemCount()) + " dockLaidOut=" + (dockRecycler == null ? 0 : dockRecycler.getChildCount()) + " dockParked=" + parked
                        + " wallpaper=" + (wallBitmap != null) + ")"));
                return true;
            }
        });
    }

    /** Tells the glass the glow's colour and strength, so what shows through matches around it. */
    private void syncGlassGlow() {
        Backdrop.setGlow(ambientShape(), glowFrom, ambientColor, glowMix, ambient.getAlpha());
    }

    /** Runs the glass through the same colour blend as the room's TransitionDrawable. */
    private void blendGlassGlow(int from, long ms) {
        if (glowBlend != null) glowBlend.cancel();
        glowFrom = from;
        glowMix = 0f;
        glowBlend = android.animation.ValueAnimator.ofFloat(0f, 1f);
        glowBlend.setDuration(ms);
        glowBlend.addUpdateListener(a -> {
            glowMix = (float) a.getAnimatedValue();
            syncGlassGlow();
        });
        glowBlend.start();
    }

    /** The glow's shape in white, drawn on first use and kept: a tint gives it each app's colour. */
    private Bitmap ambientShape() {
        if (ambientShape != null) return ambientShape;
        int w = 480;
        int h = 270;
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setShader(new RadialGradient(
                w * 0.32f, h * 0.42f, w * 0.62f,
                new int[]{0x5CFFFFFF, 0x26FFFFFF, 0x00FFFFFF},
                new float[]{0f, 0.45f, 1f},
                Shader.TileMode.CLAMP));
        new Canvas(bmp).drawRect(0, 0, w, h, paint);
        ambientShape = bmp;
        return bmp;
    }

    /** With crossFade, the old glow fades into the new one (two small textures, one blend). */
    private void setAmbient(int color, boolean crossFade) {
        if (color == ambientColor && ambient.getBackground() != null) return;
        android.graphics.drawable.Drawable old = ambient.getBackground();
        if (old instanceof android.graphics.drawable.TransitionDrawable) {
            android.graphics.drawable.TransitionDrawable t = (android.graphics.drawable.TransitionDrawable) old;
            old = t.getDrawable(t.getNumberOfLayers() - 1);   // a blend still running: start from where it was heading
        }
        int previous = ambientColor;
        ambientColor = color;
        // Every app's glow is the same shape in a different colour, so the shape is drawn once and
        // each app only tints it. Drawing a fresh bitmap per move cost a CPU fill, half a megabyte
        // and a texture upload every time focus moved, which is what made moving around feel heavy
        // once every tile, not only the dock, tinted the room.
        BitmapDrawable drawable = new BitmapDrawable(getResources(), ambientShape());
        drawable.setGravity(Gravity.FILL);
        drawable.setColorFilter(new android.graphics.PorterDuffColorFilter(
                0xFF000000 | color, android.graphics.PorterDuff.Mode.SRC_IN));
        if (crossFade && old != null) {
            android.graphics.drawable.TransitionDrawable t = new android.graphics.drawable.TransitionDrawable(
                    new android.graphics.drawable.Drawable[]{old, drawable});
            t.setCrossFadeEnabled(true);
            ambient.setBackground(t);
            t.startTransition(450);
            // The glass blends with the room, over the same 450 ms, instead of jumping ahead of it.
            blendGlassGlow(previous, 450);
        } else {
            ambient.setBackground(drawable);
            if (glowBlend != null) glowBlend.cancel();
            glowFrom = color;
            glowMix = 1f;
            syncGlassGlow();
        }
    }

    /** Focus has left the apps altogether: both the shelf and the glow go. */
    private void hideHero() {
        handler.removeCallbacks(applyPendingAmbient);
        hideShelf();
        if (!ambientShown) return;
        ambientShown = false;
        ambient.animate().alpha(0f).setDuration(reducedMotion ? 140 : 300)
                .setUpdateListener(a -> syncGlassGlow()).start();
    }

    private void hideShelf() {
        if (!heroShown) return;
        // Visibility is animated independently; the shelf's measured Y anchor is not changed.
        heroShown = false;
        if (heroShelf != null) heroShelf.animate().alpha(0f).setDuration(reducedMotion ? 100 : 160).start();
        if (islamicShelf != null) islamicShelf.animate().alpha(0f).setDuration(reducedMotion ? 100 : 160).start();
    }

    /** Move Mode and the latched three-row frame must never expose Home copy for a frame. */
    private void hideShelfImmediately() {
        heroShown = false;
        if (heroShelf != null) {
            heroShelf.animate().cancel();
            heroShelf.setAlpha(0f);
        }
        if (islamicShelf != null) {
            islamicShelf.animate().cancel();
            islamicShelf.setAlpha(0f);
        }
    }

    /**
     * Lights the room in this app's colour. From one app to the next it blends straight across,
     * with no dip to plain in between, whether the move is along the dock, down into the grid or
     * back up again.
     */
    private boolean isIconGlowEnabled() {
        return getSharedPreferences("wallpaper_prefs", MODE_PRIVATE).getBoolean("icon_glow_effects", true);
    }

    boolean isIconGlowEffectsEnabled() {
        return getSharedPreferences("wallpaper_prefs", MODE_PRIVATE).getBoolean("icon_glow_effects", true);
    }

    void setIconGlowEffectsEnabled(boolean enabled) {
        getSharedPreferences("wallpaper_prefs", MODE_PRIVATE).edit().putBoolean("icon_glow_effects", enabled).apply();
        applyIconGlowPreference();
    }

    boolean isDynamicWeatherEffectsEnabled() {
        return getSharedPreferences("wallpaper_prefs", MODE_PRIVATE).getBoolean("dynamic_weather_overlay", true);
    }

    void setDynamicWeatherEffectsEnabled(boolean enabled) {
        getSharedPreferences("wallpaper_prefs", MODE_PRIVATE).edit().putBoolean("dynamic_weather_overlay", enabled).apply();
        testWeatherOverride = null;
        updateWeatherOverlay(HomeWeather.last(this));
        if (enabled) updateHomeWeather();
    }

    private void applyIconGlowPreference() {
        if (ambient == null) return;
        if (!isIconGlowEnabled()) {
            if (glowBlend != null) glowBlend.cancel();
            ambient.animate().cancel();
            ambientShown = false;
            ambient.setAlpha(0f);
            syncGlassGlow();
        } else if (grid != null && adapter != null) {
            if (dockRecycler != null && dockRecycler.hasFocus()) {
                View dockFocused = dockRecycler.getFocusedChild();
                int dockPosition = dockFocused == null ? RecyclerView.NO_POSITION : dockRecycler.getChildAdapterPosition(dockFocused);
                if (dockPosition != RecyclerView.NO_POSITION && dockAdapter != null) showAmbient(dockAdapter.ambientColorAt(dockPosition));
            } else {
                View focused = grid.getFocusedChild();
                int position = focused == null ? RecyclerView.NO_POSITION : grid.getChildAdapterPosition(focused);
                if (position != RecyclerView.NO_POSITION) showAmbient(adapter.ambientColorAt(position));
            }
        }
    }

    /** How long focus must rest before the room takes the app's colour. */
    private static final long AMBIENT_REST_MS = 160L;
    private String pendingAmbientKey;
    private final Runnable applyPendingAmbient = () -> {
        String key = pendingAmbientKey;
        if (key == null || adapter == null || dockAdapter == null) return;
        if (!isIconGlowEnabled()) {
            showAmbient(0);
            return;
        }
        int dockPosition = dockAdapter.positionOf(key);
        int gridPosition = dockPosition >= 0 ? -1 : adapter.positionOf(key);
        if (dockPosition >= 0) showAmbient(dockAdapter.ambientColorAt(dockPosition));
        else if (gridPosition >= 0) showAmbient(adapter.ambientColorAt(gridPosition));
    };

    /**
     * Colours the room once focus rests. Sampling the artwork, a full-screen blend and a new tinted
     * backdrop for every tile passed over all landed on the frames that were moving the focus.
     */
    private void requestAmbient(String key) {
        pendingAmbientKey = key;
        handler.removeCallbacks(applyPendingAmbient);
        if (!ambientShown) applyPendingAmbient.run();
        else handler.postDelayed(applyPendingAmbient, AMBIENT_REST_MS);
    }

    private void showAmbient(int color) {
        if (!isIconGlowEnabled()) {
            ambientShown = false;
            ambient.animate().cancel();
            ambient.setAlpha(0f);
            syncGlassGlow();
            return;
        }
        if (!ambientShown) {
            setAmbient(color);
            ambient.animate().alpha(1f).setDuration(reducedMotion ? 160 : 600)
                    .setUpdateListener(a -> syncGlassGlow()).start();
            ambientShown = true;
        } else if (color != ambientColor) {
            setAmbient(color, !reducedMotion);
        }
    }

    /** Hide the complete clock/navigation/network/weather row and reclaim its layout height. */
    private void setClassicGridChromeHidden(boolean hidden) {
        View header = findViewById(R.id.homeHeaderRow);
        if (header == null || classicGridChromeHidden == hidden) return;
        View anchor = classicHomeHostActive ? focusedCardFromCurrentFocus() : null;
        Rect before = null;
        if (anchor != null && root != null) {
            before = new Rect(0, 0, anchor.getWidth(), anchor.getHeight());
            root.offsetDescendantRectToMyCoords(anchor, before);
            offsetByAncestorTranslation(anchor, before);
        }
        if (hidden) {
            classicGridHeaderOriginalVisibility = header.getVisibility();
            header.animate().cancel();
            header.setVisibility(View.GONE);
        } else {
            header.animate().cancel();
            header.setVisibility(classicGridHeaderOriginalVisibility);
        }
        classicGridChromeHidden = hidden;
        if (before != null && classicHomeScroll != null) {
            final View stableAnchor = anchor;
            final int beforeTop = before.top;
            // Preserve the focused card's root-space Y through the header's one layout pass.
            runAfterClassicHomeLayout(() -> {
                if (!classicHomeHostActive || stableAnchor == null || !stableAnchor.isShown()
                        || root == null || classicHomeScroll == null) return;
                // The card is travelling on purpose; "correcting" that motion would undo it.
                if (classicHomeScroll.isGliding()) return;
                Rect after = new Rect(0, 0, stableAnchor.getWidth(), stableAnchor.getHeight());
                root.offsetDescendantRectToMyCoords(stableAnchor, after);
                offsetByAncestorTranslation(stableAnchor, after);
                int correction = after.top - beforeTop;
                if (correction != 0) classicHomeScroll.scrollBy(0, correction);
            });
        }
    }

    private void hideGlass() {
        glassShown = false;
    }

    // ---- navigation ------------------------------------------------------------------------------

    // ---- arranging the tiles ---------------------------------------------------------------------

    /** The tile being moved (adapter position), or -1; its card wiggles while it is. */
    private int movingPos = -1;
    /** Stable identity for the complete Move Mode session, including Dock/Grid hand-off. */
    private String moveSessionKey;
    /** Tracks the physical OK hold so touch long-presses do not wait for a key-up they never send. */
    private boolean dpadCenterHeld;
    /** The first OK release after the long hold only enters Move Mode; it must not save immediately. */
    private boolean moveWaitRelease;
    /** Stable component identity; resolve its live adapter position before every Move Mode step. */
    private String movingKey;
    private View movingCard;
    private android.animation.ObjectAnimator wiggle;
    /** A key whose release is swallowed: the OK or Back that put a moved tile down must not also open it. */
    private int swallowRelease = -1;
    /** Classic mode uses direct long-hold Move Mode; Horizontal mode keeps its existing tile menu. */
    @Override
    public boolean onTileHeld(int position, View card) {
        String key = adapter == null ? null : adapter.keyAt(position);
        if (!horizontalCarouselMode && key != null && adapter.canMove(position)) {
            startMove(key, false);
            return true;
        }
        return showTileContextMenu(key, card, false);
    }

    private boolean showTileContextMenu(String key, View card, boolean inDock) {
        if (key == null || card == null || openMenu != null || movingPos >= 0) return true;
        FrameLayout panel = (FrameLayout) getLayoutInflater().inflate(R.layout.popup_inputs, root, false);
        LinearLayout rows = panel.findViewById(R.id.rows);
        boolean canMove = inDock
                ? dockAdapter != null && dockAdapter.canMove(dockAdapter.positionOf(key))
                : adapter != null && adapter.canMove(adapter.positionOf(key));
        if (canMove) {
            addInputRow(rows, () -> {
                glider.hideNow();
                gliderOnPill = false;
                closeMenu(true);
            }, R.drawable.ic_move, getString(R.string.tile_move), -1, () -> startMove(key, inDock));
        }
        addInputRow(rows, () -> closeMenu(false), R.drawable.ic_info, getString(R.string.tile_app_info), -1,
                () -> adapter.openAppInfoByKey(key));
        panel.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        int width = Math.max((int) (190 * density), panel.getMeasuredWidth());
        panel.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED);
        card.getLocationInWindow(menuAt);
        root.getLocationInWindow(menuGliderAt);
        int below = menuAt[1] - menuGliderAt[1] + card.getHeight() + (int) (18 * density) + panel.getMeasuredHeight();
        showMenu(panel, rows, card, width, below > root.getHeight() - (int) (24 * density));
        return true;
    }

    /** Picks up one tile in its own region; identity remains stable while its position changes. */
    private boolean movingDock;
    private RecyclerView movingRecycler;
    /** Only the positional reflow animators are tracked; focus scale and Move Mode wiggle stay independent. */
    private android.animation.ValueAnimator classicMoveReflow;
    private final List<CardSlide> classicMoveSlides = new ArrayList<>();
    /** Same length and easing as the Classic scroll, so rows and cards arrive together. */
    private static final long MOVE_SLIDE_MS = 220L;

    private static final class CardSlide {
        final View card;
        final float dx, dy;

        CardSlide(View card, float dx, float dy) {
            this.card = card;
            this.dx = dx;
            this.dy = dy;
        }

        void show(float fraction) {
            card.setTranslationX(dx * (1f - fraction));
            card.setTranslationY(dy * (1f - fraction));
        }
    }
    private int classicMoveReflowGeneration;

    private void startMove(String key, boolean inDock) {
        RecyclerView recycler = inDock ? dockRecycler : grid;
        int pos = inDock ? dockAdapter.positionOf(key) : adapter.positionOf(key);
        boolean canMove = inDock ? dockAdapter.canMove(pos) : adapter.canMove(pos);
        if (recycler == null || pos < 0 || !canMove) return;
        RecyclerView.ViewHolder vh = recycler.findViewHolderForAdapterPosition(pos);
        if (vh == null) {
            recycler.scrollToPosition(pos);
            startMoveWhenLaidOut(key, inDock, pos, 3);
            return;
        }
        // Move Mode reorders use stable identities and immediate rebinding. RecyclerView item
        // animations retain old-holder snapshots during notifyDataSetChanged(), which can look
        // like a second focus cursor travelling on a different row.
        recycler.setItemAnimator(null);
        boolean startClassicSession = !horizontalCarouselMode
                && adapter != null && !adapter.isMoveTransactionActive();
        if (!horizontalCarouselMode && adapter != null && !adapter.beginMoveTransaction()) return;
        if (startClassicSession) {
            moveWaitRelease = dpadCenterHeld;
            moveSessionKey = key;
            Toast.makeText(this, R.string.app_move_hint, Toast.LENGTH_LONG).show();
        } else if (moveSessionKey == null) {
            moveSessionKey = key;
        }
        movingPos = pos;
        movingKey = key;
        movingDock = inDock;
        movingRecycler = recycler;
        hideShelfImmediately();
        movingCard = vh.itemView.findViewById(R.id.card);
        if (!inDock && classicHomeHostActive) scrollClassicHomeToRow(pos, movingCard);
        movingCard.requestFocus();
        glider.setMoveModeActive(true, isGlassEffectsEnabled());
        startMoveWiggle(movingCard);
    }

    private void startMoveWhenLaidOut(String key, boolean inDock, int position, int attemptsRemaining) {
        if (movingPos >= 0) return;        RecyclerView recycler = inDock ? dockRecycler : grid;
        int currentPosition = inDock ? dockAdapter.positionOf(key) : adapter.positionOf(key);
        if (recycler == null || currentPosition < 0) return;
        if (recycler.findViewHolderForAdapterPosition(currentPosition) != null) {
            startMove(key, inDock);
            return;
        }
        if (attemptsRemaining > 0) {
            recycler.postOnAnimation(() -> startMoveWhenLaidOut(key, inDock, currentPosition, attemptsRemaining - 1));
        }
    }

    private void startMoveWiggle(View card) {
        if (card == null) return;
        if (wiggle != null) wiggle.cancel();
        card.animate().cancel();
        card.setRotation(0f);
        movingCard = card;
        float tilt = reducedMotion ? 0.8f : 1.4f;
        wiggle = android.animation.ObjectAnimator.ofFloat(card, View.ROTATION, -tilt, tilt);
        wiggle.setDuration(reducedMotion ? 260 : 140);
        wiggle.setRepeatMode(android.animation.ValueAnimator.REVERSE);
        wiggle.setRepeatCount(android.animation.ValueAnimator.INFINITE);
        wiggle.start();
    }

    private void finishMoveFromUser(boolean commit) {
        String key = moveSessionKey != null ? moveSessionKey : movingKey;
        boolean restoreDockShelf = movingDock;
        boolean classicSession = adapter != null && adapter.isMoveTransactionActive();
        if (classicSession) {
            boolean completed = commit ? adapter.commitMoveTransaction() : cancelClassicMoveTransaction();
            if (!completed) return;
            if (commit) SoundEffects.playSelect();
            else SoundEffects.playNav();
            if (dockAdapter != null) dockAdapter.refresh();
            if (classicHomeHostActive) refreshClassicMoveAdapters();
            else applyDockLayout();
        }
        finishMoveState();
        if (classicSession) {
            restoreMoveFocus(key, restoreDockShelf);
        } else if (restoreDockShelf && dockAdapter != null) {
            int position = dockAdapter.positionOf(key);
            if (position >= 0) showHero(position);
        }
    }

    private boolean cancelClassicMoveTransaction() {
        if (adapter == null || !adapter.isMoveTransactionActive()) return true;
        adapter.cancelMoveTransaction();
        return true;
    }

    /** Cancel an unfinished Classic preview when leaving Move Mode without pressing OK. */
    private void finishMove() {
        String key = moveSessionKey != null ? moveSessionKey : movingKey;
        boolean restoreDockShelf = movingDock;
        boolean classicSession = adapter != null && adapter.isMoveTransactionActive();
        if (classicSession) {
            adapter.cancelMoveTransaction();
            if (dockAdapter != null) dockAdapter.refresh();
            if (classicHomeHostActive) refreshClassicMoveAdapters();
            else applyDockLayout();
        }
        finishMoveState();
        if (classicSession) restoreMoveFocus(key, restoreDockShelf);
    }

    private void restoreMoveFocus(String key, boolean restoreDockShelf) {
        if (key == null) return;
        int dockPosition = dockAdapter == null ? RecyclerView.NO_POSITION : dockAdapter.positionOf(key);
        if (dockPosition >= 0) {
            showHero(dockPosition);
            if (dockRecycler != null) dockRecycler.post(() -> focusDockTile(dockPosition));
            return;
        }
        int gridPosition = adapter == null ? RecyclerView.NO_POSITION : adapter.positionOf(key);
        if (gridPosition >= 0 && grid != null) grid.post(() -> focusTile(gridPosition));
    }

    private void finishMoveState() {
        cancelClassicMoveReflowAnimations();
        if (movingPos < 0 && movingCard == null && movingRecycler == null) {
            moveSessionKey = null;
            moveWaitRelease = false;
            if (glider != null) glider.setMoveModeActive(false, isGlassEffectsEnabled());
            return;
        }
        if (wiggle != null) wiggle.cancel();
        wiggle = null;
        if (movingCard != null) {
            // The selected ViewHolder may be rebound to a different app immediately after a reorder.
            // Reset synchronously so a lingering rotation cannot be inherited by that new app.
            movingCard.animate().cancel();
            movingCard.setRotation(0f);
        }
        movingCard = null;
        movingKey = null;
        movingPos = -1;
        glider.setMoveModeActive(false, isGlassEffectsEnabled());
        moveSessionKey = null;
        moveWaitRelease = false;
        RecyclerView recycler = movingRecycler;
        movingRecycler = null;
        movingDock = false;
        if (recycler != null) recycler.setItemAnimator(null);
        releaseMoveFocus();
    }

    private void restoreMovingTile(boolean inDock, String key, int position, View previousCard, int attemptsRemaining) {
        RecyclerView recycler = inDock ? dockRecycler : grid;
        if (recycler == null || movingPos != position || movingDock != inDock || movingRecycler != recycler) return;
        if (inDock && horizontalCarouselMode) alignHorizontalCarousel(position, false);
        RecyclerView.ViewHolder holder = recycler.findViewHolderForAdapterPosition(position);
        if (holder == null) {
            if (attemptsRemaining > 0) {
                recycler.postOnAnimation(() -> restoreMovingTile(inDock, key, position, previousCard, attemptsRemaining - 1));
            } else {
                finishMove();
            }
            return;
        }
        View nextCard = holder.itemView.findViewById(R.id.card);
        if (previousCard != null && previousCard != nextCard) {
            previousCard.animate().cancel();
            previousCard.setRotation(0f);
        }
        movingCard = nextCard;
        if (movingCard == null) {
            finishMove();
            return;
        }
        // Restarting the wiggle on the same card made it twitch at every step.
        if (previousCard != nextCard || wiggle == null || !wiggle.isRunning()) startMoveWiggle(movingCard);
        // A focus change reports itself; only a card that kept its focus needs the call.
        if (movingCard.isFocused()) {
            if (inDock) onDockTileFocused(key, movingCard);
            else onTileFocused(position, movingCard);
        } else {
            movingCard.requestFocus();
        }
        releaseMoveFocus();
        // The focus callback selects the normal UI style; Move Mode then reapplies its one
        // canonical glass style after every RecyclerView rebind.
        glider.setMoveModeActive(true, isGlassEffectsEnabled());
    }

    /** Capture visible Dock and Grid card rectangles before the ordered inventory is rebound. */
    private Map<String, Rect> captureClassicMoveCardRects() {
        // Measure first: a held key steps again before the last slide ends, and cancelling it
        // beforehand made every card jump to its end position at each step.
        Map<String, Rect> before = new HashMap<>();
        captureClassicMoveRects(dockRecycler, dockAdapter, before);
        if (!horizontalCarouselMode) captureClassicMoveRects(grid, adapter, before);
        cancelClassicMoveReflowAnimations();
        return before;
    }

    private void captureClassicMoveRects(RecyclerView recycler, Object source, Map<String, Rect> before) {
        if (recycler == null || source == null) return;
        boolean dock = source instanceof DockAdapter;
        int count = recycler.getAdapter() == null ? 0 : recycler.getAdapter().getItemCount();
        for (int position = 0; position < count; position++) {
            RecyclerView.ViewHolder holder = recycler.findViewHolderForAdapterPosition(position);
            if (holder == null) continue;
            String key = dock ? dockAdapter.keyAt(position) : adapter.keyAt(position);
            View card = holder.itemView.findViewById(R.id.card);
            if (key == null || card == null) continue;
            Rect bounds = cardPositionInRoot(card);
            if (bounds != null) before.put(key, bounds);
        }
    }

    /**
     * Where a card is drawn, from layout and translation only. A visible rectangle is cut at the
     * screen edge and grows with the focus zoom and the wiggle, which bent the slide.
     */
    private Rect cardPositionInRoot(View card) {
        if (card == null || root == null || card.getWidth() <= 0 || !isDescendantOf(card, root)) return null;
        Rect bounds = new Rect(0, 0, card.getWidth(), card.getHeight());
        root.offsetDescendantRectToMyCoords(card, bounds);
        offsetByAncestorTranslation(card, bounds);
        return bounds;
    }

    /**
     * Match Home Universal's 170ms decelerating positional reflow. The single focused View and
     * Glider remain owned by the existing focus path; only translation properties are animated.
     */
    private void animateClassicMoveReflow(Map<String, Rect> before, Runnable afterLayout) {
        if (before == null || before.isEmpty()) {
            afterLayout.run();
            return;
        }
        classicMoveReflowPending = true;
        final int generation = classicMoveReflowGeneration;
        final View decor = getWindow().getDecorView();
        ViewTreeObserver observer = decor.getViewTreeObserver();
        if (!observer.isAlive()) {
            decor.post(() -> animateClassicMoveReflow(before, afterLayout));
            return;
        }
        observer.addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                ViewTreeObserver current = decor.getViewTreeObserver();
                if (current.isAlive()) current.removeOnPreDrawListener(this);
                if (generation != classicMoveReflowGeneration) return true;
                // The new layout is known here and not yet drawn, so the picked-up card, the
                // scroll position and the slide all change in this one frame.
                afterLayout.run();
                if (generation != classicMoveReflowGeneration) return true;
                animateClassicMoveReflowInRecycler(before, dockRecycler, true);
                if (!horizontalCarouselMode) animateClassicMoveReflowInRecycler(before, grid, false);
                startClassicMoveSlides();
                return true;
            }
        });
    }

    private void animateClassicMoveReflowInRecycler(Map<String, Rect> before,
                                                      RecyclerView recycler, boolean dock) {
        if (recycler == null || recycler.getAdapter() == null) return;
        int count = recycler.getAdapter().getItemCount();
        for (int position = 0; position < count; position++) {
            RecyclerView.ViewHolder holder = recycler.findViewHolderForAdapterPosition(position);
            if (holder == null) continue;
            String key = dock ? dockAdapter.keyAt(position) : adapter.keyAt(position);
            Rect previous = key == null ? null : before.get(key);
            View card = holder.itemView.findViewById(R.id.card);
            if (previous == null || card == null) continue;
            Rect current = cardPositionInRoot(card);
            if (current == null) continue;
            float dx = previous.left - current.left;
            float dy = previous.top - current.top;
            if (Math.abs(dx) < 1f && Math.abs(dy) < 1f) continue;

            classicMoveSlides.add(new CardSlide(card, dx, dy));
        }
    }

    /** One animator moves every card; a set per card cost a listener chain each on every frame. */
    private void startClassicMoveSlides() {
        if (classicMoveSlides.isEmpty()) {
            classicMoveReflowPending = false;
            if (movingPos >= 0) syncFocusedAppGliderImmediately();
            return;
        }
        final android.animation.ValueAnimator animator = android.animation.ValueAnimator.ofFloat(0f, 1f);
        classicMoveReflow = animator;
        animator.setDuration(MOVE_SLIDE_MS);
        animator.setInterpolator(new android.view.animation.DecelerateInterpolator(1.5f));
        animator.addUpdateListener(value -> {
            if (classicMoveReflow != animator) return;
            float fraction = (Float) value.getAnimatedValue();
            for (CardSlide slide : classicMoveSlides) slide.show(fraction);
            // Keep the single Glider locked to the selected card's real translated bounds.
            if (movingPos >= 0) syncFocusedAppGliderImmediately();
        });
        animator.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator animation) {
                if (classicMoveReflow != animator) return;
                classicMoveReflow = null;
                classicMoveSlides.clear();
                classicMoveReflowPending = false;
                if (movingPos >= 0) syncFocusedAppGliderImmediately();
            }
        });
        animator.setCurrentPlayTime(FIRST_FRAME_MS);
        animator.start();
    }

    /** Cancel only the reflow translations; never cancel focus scale or the Move Mode wiggle. */
    private void cancelClassicMoveReflowAnimations() {
        classicMoveReflowGeneration++;
        classicMoveReflowPending = false;
        android.animation.ValueAnimator running = classicMoveReflow;
        classicMoveReflow = null;
        if (running != null) running.cancel();
        for (CardSlide slide : classicMoveSlides) slide.show(1f);
        classicMoveSlides.clear();
    }

    /**
     * A card that changes between Dock and Grid is taken off screen for one layout. Left alone,
     * Android hands its focus to the first control it finds, which announced itself with a second
     * sound. The shared frame keeps the focus until the card is back.
     */
    private void parkMoveFocus() {
        gridWrap.setFocusable(true);
        gridWrap.setFocusableInTouchMode(true);
        gridWrap.setDefaultFocusHighlightEnabled(false);
        gridWrap.requestFocus();
    }

    private void releaseMoveFocus() {
        if (gridWrap != null && gridWrap.isFocusable() && !gridWrap.isFocused()) {
            gridWrap.setFocusableInTouchMode(false);
            gridWrap.setFocusable(false);
        }
    }

    private void stepMove(int keyCode) {
        if (movingPos < 0 || movingRecycler == null) return;
        long now = android.os.SystemClock.uptimeMillis();
        if (now - lastClassicMoveAt < 130L) return;
        lastClassicMoveAt = now;
        // Keep the selected app anchored by identity, not by a RecyclerView position that
        // may have become stale during notifyDataSetChanged()/layout after the previous move.
        if (movingKey == null) {
            movingKey = movingDock
                    ? (dockAdapter == null ? null : dockAdapter.keyAt(movingPos))
                    : (adapter == null ? null : adapter.keyAt(movingPos));
        }
        if (movingKey == null) {
            finishMove();
            return;
        }

        if (!horizontalCarouselMode) {
            // Classic Home Universal moves one ordered inventory. Dock/Grid membership is
            // recalculated from the first dock-capacity entries after every preview move.
            List<AppAdapter.Entry> ordered = adapter.allEntriesSnapshot();
            int currentIndex = -1;
            int movableCount = ordered.size();
            while (movableCount > 0
                    && ordered.get(movableCount - 1).kind == AppAdapter.Entry.HOME_SETTINGS) {
                movableCount--;
            }
            for (int i = 0; i < movableCount; i++) {
                if (movingKey.equals(ordered.get(i).component.flattenToShortString())) {
                    currentIndex = i;
                    break;
                }
            }
            if (currentIndex < 0) {
                finishMove();
                return;
            }
            int dx = keyCode == KeyEvent.KEYCODE_DPAD_LEFT ? -1
                    : keyCode == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : 0;
            int dy = keyCode == KeyEvent.KEYCODE_DPAD_UP ? -1
                    : keyCode == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : 0;
            int target = ClassicAppMovePolicy.target(
                    currentIndex, movableCount, dockAdapter.dockCapacity(), COLUMNS, dx, dy);
            if (ClassicAppMovePolicy.isBoundaryBump(currentIndex, target)) {
                SoundEffects.playNav();
                return;
            }
            Map<String, Rect> previousRects = captureClassicMoveCardRects();
            int dockSlots = dockAdapter.dockCapacity();
            if ((currentIndex < dockSlots) != (target < dockSlots)) parkMoveFocus();
            if (!adapter.moveAllEntries(currentIndex, target)) return;
            SoundEffects.playNav();

            View previousCard = movingCard;
            dockAdapter.refreshAfterMove();
            boolean nowInDock = dockAdapter.positionOf(movingKey) >= 0;
            if (classicHomeHostActive) refreshClassicMoveAdapters();
            else applyDockLayout();
            int resolved = nowInDock ? dockAdapter.positionOf(movingKey) : adapter.positionOf(movingKey);
            if (resolved < 0) {
                finishMove();
                return;
            }
            movingDock = nowInDock;
            movingRecycler = nowInDock ? dockRecycler : grid;
            movingPos = resolved;
            final String key = movingKey;
            animateClassicMoveReflow(previousRects,
                    () -> restoreMovingTile(nowInDock, key, resolved, previousCard, 8));
            return;
        }

        // The carousel holds every app in one row: only LEFT and RIGHT can move one.
        int currentPosition = !movingDock || dockAdapter == null ? -1 : dockAdapter.positionOf(movingKey);
        if (currentPosition < 0) {
            finishMove();
            return;
        }
        movingPos = currentPosition;
        if (keyCode != KeyEvent.KEYCODE_DPAD_LEFT && keyCode != KeyEvent.KEYCODE_DPAD_RIGHT) return;
        int target = keyCode == KeyEvent.KEYCODE_DPAD_LEFT ? currentPosition - 1 : currentPosition + 1;
        if (target < 0 || target > dockAdapter.lastMovable()) {
            SoundEffects.playNav();
            return;
        }
        Map<String, Rect> previousRects = captureClassicMoveCardRects();
        if (!dockAdapter.move(currentPosition, target)) return;
        SoundEffects.playNav();
        int resolved = dockAdapter.positionOf(movingKey);
        if (resolved < 0) {
            finishMove();
            return;
        }
        movingPos = resolved;
        final String key = movingKey;
        final View previousCard = movingCard;
        animateClassicMoveReflow(previousRects,
                () -> restoreMovingTile(true, key, resolved, previousCard, 3));
    }

    @Override
    public void onUserInteraction() {
        super.onUserInteraction();
        if (standbyCoordinator != null) standbyCoordinator.onUserInteraction();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        SoundEffects.keyDown(event, getWindow().getDecorView());
        if (event.getAction() == KeyEvent.ACTION_DOWN) holdBerandaFocus = false;  // the owner is driving now
        // A popup or a panel (weather, the full verse) that closes on the press leaves its release to Home. Home
        // acts on Back and OK at release, so it would act a second time: Back emptied the screen down to the
        // wallpaper. A release whose press Home never had is swallowed.
        int keyCode = event.getKeyCode();
        if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE
                || keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER
                || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER) {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                // Only a fresh press: the repeats of a key held down in a window that has just gone (the azan
                // card) are not a press made here.
                if (event.getRepeatCount() == 0) pressedHere.add(keyCode);
                else if (!pressedHere.contains(keyCode)) return true;
            } else if (event.getAction() == KeyEvent.ACTION_UP && !pressedHere.remove(keyCode)) {
                return true;
            }
        }
        if (screensaverActive) {
            if (event.getAction() == KeyEvent.ACTION_UP) {
                dismissScreensaver();
            }
            return true;
        }
        int code = event.getKeyCode();
        if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER
                || code == KeyEvent.KEYCODE_NUMPAD_ENTER) {
            dpadCenterHeld = event.getAction() == KeyEvent.ACTION_DOWN;
        }
        // Standard Android TV and configured Xiaomi/vendor Input keys open the same source selector.
        // Consume the press sequence, but dispatch only the initial down event.
        if (config != null && InputKeyService.isInputKeyCode(code, config.inputKeyKeycodes)) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                if (movingPos >= 0) finishMoveFromUser(true);
                if (cardPrompt != null) cardPrompt.dismiss();
                if (openMenu != null) {
                    closeMenu(false);
                } else {
                    if (openPopup != null) openPopup.dismiss();
                    showInputs();
                }
            }
            return true;
        }
        if (wallpaperFullscreen) {
            if (event.getAction() == KeyEvent.ACTION_UP) {
                setWallpaperFullscreen(false);
                if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE) {
                    doubleBackPending = true;
                    singleBackRunnable = () -> {
                        doubleBackPending = false;
                        singleBackRunnable = null;
                    };
                    handler.postDelayed(singleBackRunnable, DOUBLE_BACK_DELAY_MS);
                }
            }
            return true;
        }
        if (doubleBackPending && code != KeyEvent.KEYCODE_BACK && code != KeyEvent.KEYCODE_ESCAPE) {
            if (singleBackRunnable != null) {
                handler.removeCallbacks(singleBackRunnable);
                singleBackRunnable = null;
            }
            doubleBackPending = false;
        }
        if (code == swallowRelease && event.getAction() == KeyEvent.ACTION_UP) {
            swallowRelease = -1;
            return true;
        }
        if (code == KeyEvent.KEYCODE_APP_SWITCH) {
            return true; // Live apps disabled per request
        }
        if (code == KeyEvent.KEYCODE_HOME || code == KeyEvent.KEYCODE_ALL_APPS) {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (event.isLongPress() || (event.getFlags() & KeyEvent.FLAG_LONG_PRESS) != 0 || event.getRepeatCount() > 0) {
                    if (!isHomeLongPressed) {
                        isHomeLongPressed = true;
                        handler.removeCallbacks(longPressHomeRunnable);
                        longPressHomeRunnable.run();
                    }
                    return true;
                }
                if (event.getRepeatCount() == 0) {
                    isHomeLongPressed = false;
                    handler.removeCallbacks(longPressHomeRunnable);
                    handler.postDelayed(longPressHomeRunnable, 450);
                }
                return true;
            }
            if (event.getAction() == KeyEvent.ACTION_UP) {
                handler.removeCallbacks(longPressHomeRunnable);
                if (isHomeLongPressed) {
                    isHomeLongPressed = false;
                    return true;
                }
                if (screensaverActive) {
                    dismissScreensaver();
                    return true;
                }
                if (cardPrompt != null) cardPrompt.dismiss();
                if (openPopup != null) openPopup.dismiss();
                closeMenu(false);
                if (movingPos >= 0) finishMove();
                focusLastTile();
                return true;
            }
            return true;
        }
        if (movingPos < 0) {
            if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE) {
                if (event.getAction() == KeyEvent.ACTION_UP) {
                    handleBackPress();
                }
                return true;
            }
            return super.dispatchKeyEvent(event);
        }
        boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
        boolean classicMove = adapter != null && adapter.isMoveTransactionActive();
        if (classicMove && moveWaitRelease) {
            if ((code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER
                    || code == KeyEvent.KEYCODE_NUMPAD_ENTER) && event.getAction() == KeyEvent.ACTION_UP) {
                moveWaitRelease = false;
            }
            return true; // Swallow the release of the long-hold that entered Move Mode.
        }
        if (classicMove) {
            switch (code) {
                case KeyEvent.KEYCODE_DPAD_LEFT:
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                case KeyEvent.KEYCODE_DPAD_UP:
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    if (down) stepMove(code);
                    return true;
                case KeyEvent.KEYCODE_DPAD_CENTER:
                case KeyEvent.KEYCODE_ENTER:
                case KeyEvent.KEYCODE_NUMPAD_ENTER:
                    if (!down) finishMoveFromUser(true);
                    return true;
                case KeyEvent.KEYCODE_BACK:
                case KeyEvent.KEYCODE_ESCAPE:
                    if (!down) finishMoveFromUser(false);
                    return true;
                default:
                    return true;
            }
        }
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (down) stepMove(code);
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_ESCAPE:
                if (down) {
                    finishMoveFromUser(true);
                    swallowRelease = code;
                }
                return true;
            default:
                return super.dispatchKeyEvent(event);
        }
    }

    @Override
    public boolean onTileVerticalKey(int position, int keyCode) {
        int count = adapter == null ? 0 : adapter.getItemCount();
        if (count <= 0) return true;

        // The two orientations deliberately own different DPAD graphs. The shared Classic
        // ScrollView is only a rendering/scroll host; it does not select navigation semantics.
        if (adapter != null && adapter.isClassicVerticalMode()) {
            int logicalPosition = classicPendingGridPosition >= 0
                    ? classicPendingGridPosition : position;
            ClassicGridNavigationPolicy.Target classicTarget = ClassicGridNavigationPolicy.fromGrid(
                    logicalPosition, keyCode, COLUMNS, count,
                    dockAdapter == null ? 0 : dockAdapter.getItemCount(),
                    dockAdapter == null ? COLUMNS : dockAdapter.dockCapacity());
            if (classicTarget.dock) {
                classicPendingGridPosition = RecyclerView.NO_POSITION;
                // Six Dock slots share five columns: going straight back up returns to the same slot.
                boolean sameColumn = logicalPosition == classicReturnColumn
                        && classicReturnSlot < dockAdapter.getItemCount();
                focusDockTile(sameColumn ? classicReturnSlot : classicTarget.position);
            } else if (classicTarget.position != logicalPosition) {
                classicPendingGridPosition = classicTarget.position;
                focusTile(classicTarget.position);
            }
            return true;
        }
        return false; // The Grid is out of sight in the carousel.
    }

    private boolean focusTopBarFallback() {
        // A started Move Mode or an open app frame must never lose focus to the Home header.
        if (movingPos >= 0 && movingCard != null && movingCard.isShown()) {
            movingCard.requestFocus();
            return true;
        }
        if (btnHome != null && btnHome.isShown() && btnHome.isFocusable() && btnHome.requestFocus()) {
            return true;
        }
        if (btnWifi != null && btnWifi.isShown() && btnWifi.isFocusable() && btnWifi.requestFocus()) {
            return true;
        }
        View settings = findViewById(R.id.btnSettings);
        return settings != null && settings.isShown() && settings.isFocusable() && settings.requestFocus();
    }

    private void focusLastTile() {
        // Capacity changes can move the same component between Dock and Grid. Resolve by identity
        // across both regions before falling back to a default position.
        int dockPosition = dockAdapter == null ? -1 : dockAdapter.positionOf(lastFocusedKey);
        if (dockPosition >= 0) {
            lastFocusedDock = true;
            focusDockTile(dockPosition);
            return;
        }
        int gridPosition = adapter == null ? -1 : adapter.positionOf(lastFocusedKey);
        if (gridPosition >= 0) {
            lastFocusedDock = false;
            focusTile(gridPosition);
            return;
        }
        if (dockAdapter != null && dockAdapter.getItemCount() > 0) focusDockTile(0);
        else if (adapter != null && adapter.getItemCount() > 0) focusTile(0);
        else focusTopBarFallback();
    }

    /** DOWN from the header: the first Dock app, or in the long carousel the app last used there. */
    private void focusDockFromHeader() {
        if (dockAdapter == null || dockAdapter.getItemCount() == 0) focusTile(0);
        else if (horizontalCarouselMode) focusLastDockTile();
        else focusDockTile(0);
    }

    private void focusLastDockTile() {
        if (dockAdapter == null || dockAdapter.getItemCount() == 0) {
            focusTile(0);
            return;
        }
        int position = dockAdapter.positionOf(lastDockFocusedKey);
        focusDockTile(position >= 0 ? position : 0);
    }

    private void focusDockTile(int position) {
        if (dockAdapter == null || dockRecycler == null || dockAdapter.getItemCount() == 0) {
            focusTile(0);
            return;
        }
        final int requestGeneration = ++gridFocusRequestGeneration;
        final int targetPosition = NavigationState.resolveHomePosition(-1, position, dockAdapter.getItemCount());
        if (classicHomeHostActive && classicHomeScroll != null) {
            RecyclerView.ViewHolder targetHolder = dockRecycler.findViewHolderForAdapterPosition(targetPosition);
            View targetCard = targetHolder == null ? null : targetHolder.itemView.findViewById(R.id.card);
            View sourceCard = focusedCardFromCurrentFocus();
            boolean ready = targetCard != null && targetCard.isShown() && targetCard.isFocusable();
            if (ready && targetCard.isFocused()) {
                onDockTileFocused(dockAdapter.keyAt(targetPosition), targetCard);
            } else if (ready) {
                if (sourceCard != null && isDescendantOf(sourceCard, grid)
                        && !ClassicAppMovePolicy.isScrollSettled(classicHomeScroll.getScrollY(), 0)) {
                    beginClassicGliderBlend(sourceCard, targetCard);
                }
                targetCard.requestFocus();
            }
            classicHomeScroll.glideTo(0, reducedMotion);
            // Focus lands in the same key event. Waiting a frame dropped a second press that
            // arrived before it, because the next step was still counted from the old tile.
            if (ready && targetCard.isFocused()) return;
            dockRecycler.postOnAnimation(() -> focusDockTileWhenLaidOut(targetPosition, 10, requestGeneration));
            return;
        }
        RecyclerView.ViewHolder vh = dockRecycler.findViewHolderForAdapterPosition(targetPosition);
        if (vh != null) {
            View card = vh.itemView.findViewById(R.id.card);
            if (card != null && card.isShown() && card.isFocusable()) {
                // Already there: falling through from here sent the focus to the header.
                if (card.isFocused()) {
                    onDockTileFocused(dockAdapter.keyAt(targetPosition), card);
                    return;
                }
                if (card.requestFocus()) return;
            }
            focusTopBarFallback();
            return;
        }
        alignHorizontalCarousel(targetPosition, true);
        focusDockTileWhenLaidOut(targetPosition, 20, requestGeneration);
    }

    /** Current pixel offset from the first carousel slot, including a partially visible child. */
    private int horizontalCarouselScrollOffsetPx(int slotWidth) {
        if (dockRecycler == null || slotWidth <= 0) return 0;
        RecyclerView.LayoutManager manager = dockRecycler.getLayoutManager();
        if (manager instanceof androidx.recyclerview.widget.LinearLayoutManager) {
            androidx.recyclerview.widget.LinearLayoutManager layout =
                    (androidx.recyclerview.widget.LinearLayoutManager) manager;
            int first = layout.findFirstVisibleItemPosition();
            View child = first == RecyclerView.NO_POSITION ? null : layout.findViewByPosition(first);
            if (child != null) {
                return Math.max(0, first * slotWidth + dockRecycler.getPaddingLeft()
                        - layout.getDecoratedLeft(child));
            }
        }
        return Math.max(0, dockRecycler.computeHorizontalScrollOffset());
    }

    /** Correct any sub-pixel/rounding residue so the carousel always rests on an exact slot. */
    private void settleHorizontalCarouselOffset(int targetOffset, int slotWidth) {
        if (!horizontalCarouselMode || dockRecycler == null || slotWidth <= 0) return;
        int actualOffset = horizontalCarouselScrollOffsetPx(slotWidth);
        int correction = targetOffset - actualOffset;
        if (correction != 0) dockRecycler.scrollBy(correction, 0);
    }

    private static final long CAROUSEL_PAN_MS = 200L;
    /** Started one frame in, so the first frame after a key press already shows movement. */
    private static final long FIRST_FRAME_MS = 16L;

    /**
     * Match Universal: the selected app rests at slot two. The row is scrolled to its destination at
     * once and its cards are drawn back where they were, then slid home. Scrolling on every frame
     * made RecyclerView lay out and repaint the whole glass tray each time; sliding moves finished
     * pictures only. Positions are final from the first frame, so a fast next press builds on them.
     */
    private void alignHorizontalCarousel(int position, boolean animate) {
        if (!horizontalCarouselMode || dockRecycler == null || dockAdapter == null
                || position < 0 || position >= dockAdapter.getItemCount()) return;
        if (dockRecycler.getWidth() <= 0) {
            dockRecycler.post(() -> alignHorizontalCarousel(position, animate));
            return;
        }
        int capacity = DockPreferences.load(this).capacity;
        int slotWidth = DockGeometry.horizontalDockSlotWidthPx(
                DockGeometry.horizontalContentWidthPx(dockRecycler.getWidth(), density), capacity, density);
        if (slotWidth <= 0) return;

        int tailInset = DockGeometry.horizontalCarouselTailInsetPx(
                dockRecycler.getWidth(), slotWidth, dockAdapter.getItemCount(),
                capacity, dockRecycler.getPaddingLeft());
        int maxOffset = Math.max(0, dockAdapter.getItemCount() * slotWidth
                + dockRecycler.getPaddingLeft() + dockRecycler.getPaddingRight()
                + tailInset - dockRecycler.getWidth());
        int targetOffset = Math.min(maxOffset, Math.max(0, position - 1) * slotWidth);
        int currentOffset = horizontalCarouselScrollOffsetPx(slotWidth);
        // A repeated report of the same destination leaves its slide running.
        if (animate && targetOffset == currentOffset && horizontalCarouselAnimator != null) return;

        float shift = carouselShift;
        stopCarouselPan();
        if (targetOffset != currentOffset) {
            settleHorizontalCarouselOffset(targetOffset, slotWidth);
            shift += horizontalCarouselScrollOffsetPx(slotWidth) - currentOffset;
        }
        if (!animate || reducedMotion || Math.abs(shift) < 1f) return;

        setCarouselShift(shift);
        final android.animation.ValueAnimator animator = android.animation.ValueAnimator.ofFloat(shift, 0f);
        horizontalCarouselAnimator = animator;
        animator.setDuration(CAROUSEL_PAN_MS);
        animator.setInterpolator(new android.view.animation.DecelerateInterpolator(1.5f));
        animator.addUpdateListener(value -> {
            if (horizontalCarouselAnimator == animator) setCarouselShift((Float) value.getAnimatedValue());
        });
        animator.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator animation) {
                if (horizontalCarouselAnimator == animator) stopCarouselPan();
            }
        });
        animator.setCurrentPlayTime(FIRST_FRAME_MS);
        animator.start();
    }

    private void setCarouselShift(float shift) {
        carouselShift = shift;
        for (int i = 0; i < dockRecycler.getChildCount(); i++) dockRecycler.getChildAt(i).setTranslationX(shift);
    }

    /** Ends any slide with every card drawn where it is laid out. */
    private void stopCarouselPan() {
        android.animation.ValueAnimator running = horizontalCarouselAnimator;
        horizontalCarouselAnimator = null;
        if (running != null) running.cancel();
        if (carouselShift != 0f) setCarouselShift(0f);
    }

    private void focusDockTileWhenLaidOut(int position, int attemptsRemaining, int requestGeneration) {
        if (requestGeneration != gridFocusRequestGeneration) return;
        if (dockAdapter == null || position < 0 || position >= dockAdapter.getItemCount()) return;
        RecyclerView.ViewHolder next = dockRecycler.findViewHolderForAdapterPosition(position);
        View card = next != null ? next.itemView.findViewById(R.id.card) : null;
        if (card != null && card.isShown() && card.isFocusable()) {
            if (card.isFocused()) onDockTileFocused(dockAdapter.keyAt(position), card);
            else card.requestFocus();
            return;
        }
        if (attemptsRemaining > 0) {
            dockRecycler.postOnAnimation(() -> focusDockTileWhenLaidOut(position, attemptsRemaining - 1, requestGeneration));
        } else {
            focusTopBarFallback();
        }
    }

    private void focusTile(int position) {
        if (adapter == null || grid == null) return;
        final int requestGeneration = ++gridFocusRequestGeneration;
        if (!classicHomeHostActive || adapter.getItemCount() <= 0) {
            // No Grid to enter: the carousel keeps it out of sight, and a short app list fits the Dock.
            if (dockAdapter != null && dockAdapter.getItemCount() > 0) focusDockTile(0);
            else focusTopBarFallback();
            return;
        }
        final int target = NavigationState.resolveHomePosition(-1, position, adapter.getItemCount());
        if (classicGridChromeHidden && !grid.isComputingLayout()
                && grid.findViewHolderForAdapterPosition(target) != null) {
            focusClassicGridTileWhenLaidOut(target, requestGeneration, 10);
        } else {
            grid.post(() -> focusClassicGridTileWhenLaidOut(target, requestGeneration, 10));
        }
    }

    private void stopGridScroll() {
        if (grid != null && grid.getScrollState() != RecyclerView.SCROLL_STATE_IDLE) grid.stopScroll();
    }

    private void focusClassicGridTileWhenLaidOut(int position, int requestGeneration, int attemptsRemaining) {
        if (!classicHomeHostActive || requestGeneration != gridFocusRequestGeneration
                || adapter == null || grid == null || position < 0 || position >= adapter.getItemCount()) return;

        // Expand the usable Grid area before measuring/scrolling to its destination. Previously
        // the target was focused while the header was still in layout, then GONE changed the
        // geometry underneath the active focus/glider.
        if (!classicGridChromeHidden) {
            setClassicGridChromeHidden(true);
            runAfterClassicHomeLayout(
                    () -> focusClassicGridTileWhenLaidOut(position, requestGeneration, attemptsRemaining));
            return;
        }

        RecyclerView.ViewHolder holder = grid.findViewHolderForAdapterPosition(position);
        View card = holder != null ? holder.itemView.findViewById(R.id.card) : null;
        if (card != null && card.isShown() && card.isFocusable()) {
            int targetScrollY = classicHomeScrollTarget(position, card);
            if (!ClassicAppMovePolicy.isScrollSettled(classicHomeScroll.getScrollY(), targetScrollY)) {
                // Commit the destination immediately, then let the Classic ScrollView and Glider
                // travel together. The logical focus no longer waits for a polling loop at rest.
                View sourceCard = focusedCardFromCurrentFocus();
                beginClassicGliderBlend(sourceCard, card);
                card.requestFocus();
                classicHomeScroll.glideTo(targetScrollY, reducedMotion);
                classicHomeScroll.postOnAnimation(() -> settleClassicGridFocusAfterScroll(
                        position, requestGeneration, 48));
                return;
            }
            commitClassicGridFocus(position, card);
            return;
        }
        if (attemptsRemaining > 0) {
            grid.scrollToPosition(position);
            grid.requestLayout();
            grid.postOnAnimation(() -> focusClassicGridTileWhenLaidOut(
                    position, requestGeneration, attemptsRemaining - 1));
        } else {
            classicDockGridHandoffPending = false;
            classicPendingGridPosition = RecyclerView.NO_POSITION;
            clearClassicGliderBlend();
            android.util.Log.w("TvHome.Classic", "Unable to resolve Classic Grid focus at " + position);
        }
    }

    /** Runs only after Android has measured and laid out the header/Grid height change. */
    private void runAfterClassicHomeLayout(Runnable action) {
        if (classicHomeScroll == null || action == null) return;
        ViewTreeObserver observer = classicHomeScroll.getViewTreeObserver();
        if (!observer.isAlive()) {
            classicHomeScroll.post(action);
            return;
        }
        observer.addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                ViewTreeObserver current = classicHomeScroll.getViewTreeObserver();
                if (current.isAlive()) current.removeOnPreDrawListener(this);
                classicHomeScroll.post(action);
                return true;
            }
        });
        classicHomeScroll.requestLayout();
    }

    private int classicHomeScrollTarget(int position, View card) {
        int max = Math.max(0, classicHomeContent.getHeight() - classicHomeScroll.getHeight());
        if (position < COLUMNS) {
            // With only a few app rows the content ends before this offset. An unreachable target
            // never settles, which left the Glider short of its card and polled on every frame.
            return Math.max(0, Math.min(dockRecycler.getTop() - Math.round(22 * density), max));
        }
        View item = card.getParent() instanceof View ? (View) card.getParent() : card;
        int y = grid.getTop() + item.getTop();
        int screenHeight = getResources().getDisplayMetrics().heightPixels;
        int target = y - (int) (screenHeight * 0.42f);
        return Math.max(0, Math.min(target, max));
    }

    private void settleClassicGridFocusAfterScroll(int position, int requestGeneration,
                                                    int attemptsRemaining) {
        if (!classicHomeHostActive || requestGeneration != gridFocusRequestGeneration
                || adapter == null || grid == null || classicHomeScroll == null
                || position < 0 || position >= adapter.getItemCount()) return;
        RecyclerView.ViewHolder holder = grid.findViewHolderForAdapterPosition(position);
        View card = holder == null ? null : holder.itemView.findViewById(R.id.card);
        if (card == null || !card.isShown() || !card.isFocusable()) {
            focusClassicGridTileWhenLaidOut(position, requestGeneration, 8);
            return;
        }
        int resolvedTarget = classicHomeScrollTarget(position, card);
        if (attemptsRemaining >= 0
                && !ClassicAppMovePolicy.isScrollSettled(classicHomeScroll.getScrollY(), resolvedTarget)) {
            // Bounded recovery: on the last attempt jump to the exact measured position.
            if (attemptsRemaining == 0) classicHomeScroll.jumpTo(resolvedTarget);
            else classicHomeScroll.glideTo(resolvedTarget, reducedMotion);
            classicHomeScroll.postOnAnimation(() -> settleClassicGridFocusAfterScroll(
                    position, requestGeneration, attemptsRemaining - 1));
            return;
        }
        if (card.isFocused()) {
            // Focus was already handled (and its sound played) when the glide started.
            finishClassicGliderBlend();
            syncFocusedAppGlider();
            return;
        }
        commitClassicGridFocus(position, card);
    }

    private void commitClassicGridFocus(int position, View card) {
        if (card.isFocused()) {
            onTileFocused(position, card);
        } else if (!card.requestFocus() || !card.isFocused()) {
            android.util.Log.w("TvHome.Classic", "Grid focus request rejected at " + position);
            clearClassicGliderBlend();
            return;
        }
        finishClassicGliderBlend();
    }

    // ---- top bar ---------------------------------------------------------------------------------

    private void updateShamsiDate() {
        if (shamsi) shamsiDate.setText(Shamsi.today());
    }

    private void updateHeaderTabLabels() {
        boolean indonesian = "id".equals(AppLanguage.getLanguage(this));
        if (btnHome instanceof TextView) {
            ((TextView) btnHome).setText(indonesian ? "Beranda" : "Home");
            ((TextView) btnHome).setContentDescription(indonesian ? "Beranda" : "Home");
        }
        if (btnCandyBox instanceof TextView) {
            ((TextView) btnCandyBox).setText(indonesian ? "Profil" : "Profile");
        }
        View settings = findViewById(R.id.btnSettings);
        if (settings instanceof TextView) {
            ((TextView) settings).setText(indonesian ? "Pengaturan" : "Settings");
        }
        if (root != null) root.post(this::applyHeaderWidths);
    }

    private void updateLocationPill() {
        TextView name = findViewById(R.id.locationName);
        TextView altitude = findViewById(R.id.locationAltitude);
        View pill = findViewById(R.id.locationPill);
        if (name == null || altitude == null || pill == null) return;
        Location.Zone zone = Location.chosen(this);
        if (!isLocationPillEnabled() || zone == null || zone.town == null || zone.town.trim().isEmpty()) {
            pill.setVisibility(View.GONE);
            return;
        }
        pill.setVisibility(View.VISIBLE);
        name.setText(zone.town);
        View divider = findViewById(R.id.locationAltitudeDivider);
        View mountain = findViewById(R.id.locationMountainIcon);
        View altitudeGroup = findViewById(R.id.locationAltitudeGroup);
        if (zone.altitudeMeters != null && zone.altitudeMeters > 0) {
            altitude.setText(getString(R.string.location_altitude_format, zone.altitudeMeters));
            altitude.setVisibility(View.VISIBLE);
            if (divider != null) divider.setVisibility(View.VISIBLE);
            if (mountain != null) mountain.setVisibility(View.VISIBLE);
            if (altitudeGroup != null) altitudeGroup.setVisibility(View.VISIBLE);
        } else {
            altitude.setText("");
            altitude.setVisibility(View.GONE);
            if (divider != null) divider.setVisibility(View.GONE);
            if (mountain != null) mountain.setVisibility(View.GONE);
            if (altitudeGroup != null) altitudeGroup.setVisibility(View.GONE);
        }
        if (root != null) root.post(this::applyHeaderWidths);
    }

    private void updateHomeTabIndicator() {
        if (btnHome == null) return;
        // Beranda is a peer navigation tab, not a permanently selected/raised Home badge.
        btnHome.setSelected(false);
        btnHome.setElevation(0f);
        btnHome.invalidate();
    }

    /**
     * Sizes the left information pills and center navigation inside the same measured header frame.
     * The left edge comes from dateBlock's content, not leftBlock's potentially constrained width.
     */
    private void applyHeaderWidths() {
        View left = findViewById(R.id.leftBlock);
        View date = findViewById(R.id.dateBlock);
        View right = findViewById(R.id.topButtons);
        View nav = findViewById(R.id.navPill);
        View location = findViewById(R.id.locationPill);
        View weather = findViewById(R.id.weatherAirQuality);
        if (left == null || date == null || right == null || nav == null
                || !(left.getParent() instanceof ViewGroup)) return;
        ViewGroup header = (ViewGroup) left.getParent();
        int width = header.getWidth();
        if (width <= 0 || left.getHeight() <= 0 || right.getWidth() <= 0 || date.getWidth() <= 0) return;

        // The location pill defines the shared width for both left information pills.
        // Keep this single calculation independent of either view's visibility.
        int locationWidth = Math.round(width * 0.30f);
        if (location != null) {
            ViewGroup.LayoutParams params = location.getLayoutParams();
            if (params.width != locationWidth) {
                params.width = locationWidth;
                location.setLayoutParams(params);
            }
        }
        if (weather != null) {
            // Both information pills share the location pill's measured width. Their XML
            // anchors already share the same parent-start edge, so equal widths produce
            // identical left and right geometry without changing the location reference.
            ViewGroup.LayoutParams params = weather.getLayoutParams();
            if (params.width != locationWidth) {
                params.width = locationWidth;
                weather.setLayoutParams(params);
            }
        }

        int gap = Math.round(12f * density);
        int leftContentEnd = left.getLeft() + date.getRight() + gap;
        int rightContentStart = right.getLeft() - gap;
        int desired = Math.round(width * 0.39f);
        int available = HomeHeaderGeometry.centeredWidthPx(width, leftContentEnd, rightContentStart, desired);
        if (available <= 0) {
            android.util.Log.e("TvHome.Header", "No measured space for centered Home navigation; header geometry needs review");
            return;
        }
        ViewGroup.LayoutParams navParams = nav.getLayoutParams();
        if (navParams.width != available) {
            navParams.width = available;
            nav.setLayoutParams(navParams);
        }
        if (nav.getVisibility() != View.VISIBLE) nav.setVisibility(View.VISIBLE);
        if (nav.getLayoutParams() instanceof android.widget.RelativeLayout.LayoutParams) {
            android.widget.RelativeLayout.LayoutParams params =
                    (android.widget.RelativeLayout.LayoutParams) nav.getLayoutParams();
            int centeredTop = Math.max(0, (left.getHeight() - nav.getHeight()) / 2);
            if (params.topMargin != centeredTop) {
                params.topMargin = centeredTop;
                nav.setLayoutParams(params);
            }
        }
        // Beranda, Profil and Pengaturan keep their names on every TV: a long Wi-Fi name gives way first,
        // down to its icon, before the navigation is squeezed.
        int needed = Math.min(desired, Math.round(330f * density));
        TextView wifi = findViewById(R.id.btnWifi);
        if (available < needed && wifi != null && wifi.getWidth() > 0) {
            int floor = Math.round(44f * density);
            int narrower = Math.max(floor, wifi.getWidth() - (needed - available + 1) / 2 - Math.round(4f * density));
            if (narrower < wifi.getWidth() && narrower < wifi.getMaxWidth()) {
                wifi.setMaxWidth(narrower);
                header.post(this::applyHeaderWidths);
                return;
            }
        }
        if (available < Math.round(210f * density)) {
            android.util.Log.w("TvHome.Header", "Centered navigation is compressed to " + available + "px at this resolution");
        }
    }

    private void updatePrayerTimes() {
        if (prayerTimesView != null) {
            prayerTimesView.setText(PrayerTimes.getFormatted(this));
        }
        updateIslamicShelf();
        if (screensaverActive) {
            updateNightstandScreensaver();
        }
    }

    private void updateWeatherAqi() {
        if (weatherAirQualityView == null) return;
        // The Home pill and Weather dashboard must read the same location-scoped cache.
        // Do not let the legacy lightweight HomeWeather cache overwrite the full G3B line:
        // it can contain temperature only while the dashboard already has a valid AQI record.
        weatherAirQualityView.setText(WeatherAirQuality.getFormatted(this));
    }

    private void updateHomeWeather() {
        if (weatherAirQualityView == null || !isDynamicWeatherEffectsEnabled()
                || homeWeatherRunning) return;

        // Restore the last location/language-scoped overlay immediately on Home entry.
        // The refresh cadence gates network fetching, not applying a valid cached visual state.
        HomeWeather.Line cached = HomeWeather.last(this);
        if (cached != null) updateWeatherOverlay(cached);

        if (!HomeWeather.due(this)) return;
        homeWeatherRunning = true;
        Location.Zone zone = Location.chosen(this);
        final double lat = (zone != null) ? zone.lat : -4.0212;
        final double lon = (zone != null) ? zone.lon : 103.2517;
        new Thread(() -> {
            HomeWeather.Line line = HomeWeather.refresh(getApplicationContext(), lat, lon);
            handler.post(() -> {
                homeWeatherRunning = false;
                if (line != null && !isDestroyed()) {
                    showHomeWeather(line);
                } else if (!isDestroyed() && HomeWeather.due(this)) {
                    // A superseded response is intentionally not cached; immediately fetch the current location.
                    updateHomeWeather();
                }
            });
        }, "home-weather").start();
    }

    private void showHomeWeather(HomeWeather.Line line) {
        if (weatherAirQualityView == null) return;
        // Keep the visible weather/AQI text on the same location-scoped G3B cache as WeatherActivity.
        // The legacy HomeWeather refresh is retained only for its atmospheric wallpaper overlay;
        // it must never overwrite the shared weather/AQI line or hide an available AQI value.
        updateWeatherAqi();
        if (line != null) updateWeatherOverlay(line);
    }

    public void ensureWeatherOverlayView() {
        if (weatherOverlayView == null && root != null) {
            weatherOverlayView = new WeatherBackgroundView(this);
            weatherOverlayView.setOverlayMode(true);
            try {
                android.app.ActivityManager am = (android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE);
                android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
                if (am != null) {
                    am.getMemoryInfo(mi);
                    if (mi.totalMem <= 1610612736L) {
                        weatherOverlayView.setLowSpecMode(true);
                    }
                }
            } catch (Exception ignored) {}
            weatherOverlayView.setReducedMotion(config != null && config.reducedMotion);

            int idx = (wallView != null) ? root.indexOfChild(wallView) + 1 : 0;
            root.addView(weatherOverlayView, idx, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            weatherOverlayView.setVisibility(View.GONE);
        }
    }

    public void updateWeatherOverlay(HomeWeather.Line line) {
        ensureWeatherOverlayView();
        if (weatherOverlayView == null) return;

        boolean enabled = getSharedPreferences("wallpaper_prefs", MODE_PRIVATE).getBoolean("dynamic_weather_overlay", true);
        if (!enabled) {
            weatherOverlayView.setCondition(WeatherBackgroundView.ConditionType.NONE);
            weatherOverlayView.stopAnimation();
            weatherOverlayView.setVisibility(View.GONE);
            return;
        }

        String wText = "";
        if (testWeatherOverride != null && !testWeatherOverride.isEmpty()) {
            wText = testWeatherOverride.toLowerCase(Locale.ROOT);
        } else if (line != null && line.weather != null) {
            wText = line.weather.toLowerCase(Locale.ROOT);
        }

        WeatherBackgroundView.ConditionType cond = WeatherBackgroundView.ConditionType.NONE;
        if (wText.contains("thunder") || wText.contains("storm") || wText.contains("ribut") || wText.contains("petir")) {
            cond = WeatherBackgroundView.ConditionType.THUNDERSTORM;
        } else if (wText.contains("heavy rain") || wText.contains("lebat") || wText.contains("showers")) {
            cond = WeatherBackgroundView.ConditionType.RAIN;
        } else if (wText.contains("rain") || wText.contains("drizzle") || wText.contains("hujan") || wText.contains("renyai")) {
            cond = WeatherBackgroundView.ConditionType.DRIZZLE;
        }

        if (cond == WeatherBackgroundView.ConditionType.NONE) {
            weatherOverlayView.setCondition(WeatherBackgroundView.ConditionType.NONE);
            weatherOverlayView.stopAnimation();
            weatherOverlayView.setVisibility(View.GONE);
        } else {
            weatherOverlayView.setVisibility(View.VISIBLE);
            weatherOverlayView.setCondition(cond);
            weatherOverlayView.startAnimation();
        }
    }

    public void setTestWeatherOverride(String condition) {
        if ("reset".equalsIgnoreCase(condition) || "clear".equalsIgnoreCase(condition) || "none".equalsIgnoreCase(condition)) {
            this.testWeatherOverride = null;
        } else {
            this.testWeatherOverride = condition;
        }
        updateWeatherOverlay(HomeWeather.last(this));
    }

    public boolean isIslamicShelfEnabled() {
        return getSharedPreferences("theme_prefs", MODE_PRIVATE).getBoolean("islamic_shelf_enabled", true);
    }

    public void setIslamicShelfEnabled(boolean enabled) {
        getSharedPreferences("theme_prefs", MODE_PRIVATE).edit().putBoolean("islamic_shelf_enabled", enabled).apply();
        if (islamicShelf != null) {
            islamicShelf.setVisibility(enabled ? View.VISIBLE : View.GONE);
            if (enabled) updateIslamicShelf();
        }
    }

    void updateIslamicShelf() {
        if (islamicShelf == null) return;
        if (!isIslamicShelfEnabled()) {
            islamicShelf.setVisibility(View.GONE);
            return;
        }

        if (WeeklyAyah.shown(this)) {
            WeeklyAyah.Ayah a = WeeklyAyah.stored(this);
            if (a == null) a = WeeklyAyah.last(this);
            showAyah(a);
            updateAyah();
        } else if (ayahBlock != null) {
            ayahBlock.setVisibility(View.GONE);
        }

        Location.Zone currentZone = Location.chosen(this);
        String zoneTitle = (currentZone != null && currentZone.town != null) ? currentZone.town.toUpperCase(Locale.ROOT) : PrayerTimes.getShortZoneName(this);
        if (prayerHeader != null) {
            String pPrefix = AppLanguage.getPrayerHeaderPrefix(this);
            prayerHeader.setText(pPrefix + " " + zoneTitle + "  •  " + PrayerTimes.getHijriDate(this).toUpperCase(Locale.ROOT));
            prayerHeader.setTextColor(0xFFF4F7FC);
        }

        PrayerTimes.PrayerItem[] items = PrayerTimes.getPrayerItems(this);
        if (items != null && items.length >= 6) {
            TextView[] labels = {lblSubuh, lblSyuruk, lblZohor, lblAsar, lblMaghrib, lblIsyak};
            TextView[] times = {timeSubuh, timeSyuruk, timeZohor, timeAsar, timeMaghrib, timeIsyak};

            for (int i = 0; i < 6; i++) {
                if (times[i] != null) times[i].setText(items[i].timeStr);
                if (labels[i] != null) {
                    labels[i].setText(items[i].name);
                    if (items[i].isNext) {
                        labels[i].setTextColor(TvUiTokens.ISLAMIC_GOLD);
                        if (times[i] != null) times[i].setTextColor(TvUiTokens.ISLAMIC_GOLD);
                    } else {
                        labels[i].setTextColor(TvUiTokens.TEXT_SECONDARY);
                        if (times[i] != null) times[i].setTextColor(TvUiTokens.TEXT_PRIMARY);
                    }
                    labels[i].setShadowLayer(3f * density, 0f, 1f * density, TvUiTokens.ISLAMIC_TEXT_SHADOW);
                    if (times[i] != null) {
                        times[i].setShadowLayer(3f * density, 0f, 1f * density, TvUiTokens.ISLAMIC_TEXT_SHADOW);
                    }
                }
            }
        }
    }

    void updateAyah() {
        if (ayahBlock == null || ayahRunning || !WeeklyAyah.shown(this) || !WeeklyAyah.shouldAttemptRefresh(this)) return;
        ayahRunning = true;
        new Thread(() -> {
            WeeklyAyah.Ayah a = WeeklyAyah.refresh(getApplicationContext());
            handler.post(() -> {
                ayahRunning = false;
                if (a != null && !isDestroyed()) showAyah(a);
            });
        }, "weekly-ayah").start();
    }

    void showAyah(WeeklyAyah.Ayah a) {
        if (ayahBlock == null) return;
        if (!WeeklyAyah.shown(this) || (nowPlayingCard != null && nowPlayingCard.getVisibility() == View.VISIBLE)) {
            ayahBlock.setVisibility(View.GONE);
            return;
        }
        if (a == null || a.arabic == null || a.arabic.trim().isEmpty()) {
            ayahBlock.setVisibility(View.GONE);
            return;
        }

        int usable = getResources().getDisplayMetrics().widthPixels - Math.round(68 * density);
        int islamicMaxWidth = Math.round(usable * 0.46f);
        boolean is4K = (getResources().getDisplayMetrics().widthPixels >= 3840
                || getResources().getDisplayMetrics().heightPixels >= 2160);

        if (ayahLabel != null) {
            ayahLabel.setText(AppLanguage.getAyahLabel(this, a.reference,
                    WeeklyAyah.stored(this) != null, WeeklyAyah.hasCached(this)));
            ayahLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, is4K ? 13f : 11f);
        }
        if (ayahArabic != null) {
            // A fixed shared line box gives RTL Arabic a stable right edge.
            ViewGroup.LayoutParams arabicParams = ayahArabic.getLayoutParams();
            if (arabicParams != null && arabicParams.width != islamicMaxWidth) {
                arabicParams.width = islamicMaxWidth;
                ayahArabic.setLayoutParams(arabicParams);
            }
            ayahArabic.setMaxWidth(islamicMaxWidth);
            ayahArabic.setSingleLine(false);
            ayahArabic.setMaxLines(2);
            ayahArabic.setEllipsize(TextUtils.TruncateAt.END);
            // Text direction controls Arabic shaping; layout direction controls relative gravity.
            // Keep physical alignment LTR/right while the glyph run itself remains RTL.
            ayahArabic.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            ayahArabic.setTextDirection(View.TEXT_DIRECTION_RTL);
            ayahArabic.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            ayahArabic.setGravity(Gravity.RIGHT | Gravity.TOP);
            ayahArabic.setTextColor(TvUiTokens.ISLAMIC_GOLD);
            ayahArabic.setShadowLayer(3f * density, 0f, 2f * density, TvUiTokens.ISLAMIC_TEXT_SHADOW);
            ayahArabic.setIncludeFontPadding(true);
            ayahArabic.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_HIGH_QUALITY);
            ayahArabic.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
            ayahArabic.setTextSize(TypedValue.COMPLEX_UNIT_SP, is4K ? 22f : 20f);
            ayahArabic.setText(a.arabic.trim());
        }
        if (ayahText != null) {
            // Keep translation in the same measured column as the Arabic preview.
            ViewGroup.LayoutParams translationParams = ayahText.getLayoutParams();
            if (translationParams != null && translationParams.width != islamicMaxWidth) {
                translationParams.width = islamicMaxWidth;
                ayahText.setLayoutParams(translationParams);
            }
            ayahText.setTextDirection(View.TEXT_DIRECTION_LTR);
            ayahText.setGravity(Gravity.END);
            ayahText.setMaxWidth(islamicMaxWidth);
            ayahText.setSingleLine(false);
            ayahText.setMaxLines(2);
            ayahText.setEllipsize(TextUtils.TruncateAt.END);
            ayahText.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_HIGH_QUALITY);
            ayahText.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
            ayahText.setLineSpacing(0, 1.04f);
            String tr = a.translation(AppLanguage.getLanguage(this));
            ayahText.setText(tr != null ? tr.trim() : "");
            ayahText.setTextSize(TypedValue.COMPLEX_UNIT_SP, is4K ? 15f : 14f);
            ayahText.setVisibility(tr != null && !tr.trim().isEmpty() ? View.VISIBLE : View.GONE);
        }
        ayahBlock.setVisibility(View.VISIBLE);
    }

    /**
     * Opens the complete daily verse in a centered, bounded glass reader. The Home shelf remains a
     * deliberately short preview, so verse length cannot resize or displace the prayer timetable.
     */
    private void showDailyAyahDialog() {
        if (isFinishing() || isDestroyed()) return;
        View originFocus = getCurrentFocus();
        WeeklyAyah.Ayah ayah = WeeklyAyah.last(this);
        if (ayah == null || ayah.arabic == null || ayah.arabic.trim().isEmpty()) {
            TvFeedback.show(this, R.string.no_daily_ayah, Toast.LENGTH_SHORT);
            return;
        }

        final int screenHeightPx = getResources().getDisplayMetrics().heightPixels;
        final int screenWidthPx = getResources().getDisplayMetrics().widthPixels;
        final int panelHeightDp = Math.max(1, Math.round(screenHeightPx * 0.42f / density));
        final int panelWidthDp = Math.max(360, Math.round(screenWidthPx * 0.55f / density));

        // The reader follows the same GlassDrawable + Backdrop material as the Prayer popup.
        // Owner-approved proportion: 55% display width x 42% display height; no ScrollView is permitted.
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        panel.setPadding(Math.round(12 * density), Math.round(7 * density),
                Math.round(12 * density), Math.round(7 * density));
        panel.setClipToPadding(true);
        panel.setClipChildren(true);
        panel.setElevation(12 * density);
        panel.setBackground(new GlassDrawable(panel, 20 * density, density, null, 0.5f));
        Backdrop.watch(panel);

        FrameLayout header = new FrameLayout(this);

        LinearLayout heading = new LinearLayout(this);
        heading.setOrientation(LinearLayout.VERTICAL);
        heading.setGravity(Gravity.CENTER);
        TextView title = new TextView(this);
        title.setText(R.string.daily_ayah_popup_title);
        title.setTextColor(TvUiTokens.TEXT_PRIMARY);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        title.setTypeface(getResources().getFont(R.font.inter), Typeface.BOLD);
        title.setLetterSpacing(0.055f);
        title.setGravity(Gravity.CENTER);
        title.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        heading.addView(title, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        TextView reference = new TextView(this);
        reference.setText(ayah.reference != null ? ayah.reference : "");
        reference.setTextColor(TvUiTokens.TEXT_SECONDARY);
        reference.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        reference.setTypeface(getResources().getFont(R.font.inter), Typeface.NORMAL);
        reference.setGravity(Gravity.CENTER);
        reference.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        reference.setSingleLine(true);
        reference.setEllipsize(TextUtils.TruncateAt.END);
        reference.setLetterSpacing(0.035f);
        GradientDrawable referenceChip = new GradientDrawable();
        referenceChip.setColor(0x223C7893);
        referenceChip.setCornerRadius(18 * density);
        referenceChip.setStroke(Math.max(1, Math.round(density)), 0x447FC5D8);
        reference.setBackground(referenceChip);
        reference.setPadding(Math.round(12 * density), Math.round(2 * density),
                Math.round(12 * density), Math.round(2 * density));
        LinearLayout.LayoutParams referenceLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, 0);
        referenceLp.weight = 1f;
        referenceLp.gravity = Gravity.CENTER;
        referenceLp.topMargin = Math.round(3 * density); // Exact 3dp breathing gap below the title.
        heading.addView(reference, referenceLp);
        FrameLayout.LayoutParams headingLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER);
        heading.setPadding(Math.round(8 * density), 0, Math.round(8 * density), 0);
        header.addView(heading, headingLp);
        panel.addView(header, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.round(39 * density)));

        View divider = new View(this);
        divider.setBackgroundColor(0x66FFFFFF);
        LinearLayout.LayoutParams dividerLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Math.round(density)));
        dividerLp.topMargin = Math.round(3 * density);
        dividerLp.bottomMargin = Math.round(3 * density);
        panel.addView(divider, dividerLp);

        // Two independent, weighted text regions keep Arabic and translation inside this frame.
        // Auto-size reduces type size before either region can clip a one- or two-line passage.
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setGravity(Gravity.CENTER_HORIZONTAL);
        body.setClipChildren(true);
        body.setClipToPadding(true);

        FrameLayout arabicStage = new FrameLayout(this);
        GradientDrawable arabicGlow = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{0x223A9BB8, 0x102C7897, 0x002C7897});
        arabicGlow.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        arabicGlow.setGradientRadius(190 * density);
        arabicGlow.setGradientCenter(0.5f, 0.5f);
        arabicStage.setBackground(arabicGlow);
        arabicStage.setClipToPadding(true);
        TextView arabic = new TextView(this);
        arabic.setText(ayah.arabic.trim());
        arabic.setTextColor(TvUiTokens.ISLAMIC_GOLD);
        arabic.setTextSize(TypedValue.COMPLEX_UNIT_SP, 33f);
        arabic.setAutoSizeTextTypeUniformWithConfiguration(
                20, 35, 1, TypedValue.COMPLEX_UNIT_SP);
        arabic.setTypeface(getResources().getFont(R.font.amiri_quran));
        arabic.setTextDirection(View.TEXT_DIRECTION_RTL);
        arabic.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        arabic.setIncludeFontPadding(false);
        arabic.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_HIGH_QUALITY);
        arabic.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
        arabic.setLineSpacing(0, 1.0f);
        arabic.setMaxLines(2);
        arabic.setEllipsize(null);
        arabic.setShadowLayer(3 * density, 0, 1 * density, 0xCC000000);
        FrameLayout.LayoutParams arabicLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        arabicLp.setMargins(Math.round(10 * density), Math.round(9 * density),
                Math.round(10 * density), Math.round(9 * density));
        arabicStage.addView(arabic, arabicLp);
        body.addView(arabicStage, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.28f));

        TextView meaningLabel = new TextView(this);
        meaningLabel.setText(R.string.daily_ayah_meaning_label);
        meaningLabel.setTextColor(TvUiTokens.TEXT_SECONDARY);
        meaningLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f);
        meaningLabel.setTypeface(getResources().getFont(R.font.inter), Typeface.BOLD);
        meaningLabel.setLetterSpacing(0.12f);
        meaningLabel.setTextColor(0xFFE3C98B);
        meaningLabel.setGravity(Gravity.CENTER);
        meaningLabel.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        meaningLabel.setSingleLine(true);
        LinearLayout meaningDivider = new LinearLayout(this);
        meaningDivider.setOrientation(LinearLayout.HORIZONTAL);
        meaningDivider.setGravity(Gravity.CENTER_VERTICAL);
        View meaningRuleLeft = new View(this);
        meaningRuleLeft.setBackgroundColor(0x88FFFFFF);
        View meaningRuleRight = new View(this);
        meaningRuleRight.setBackgroundColor(0x88FFFFFF);
        meaningRuleLeft.setBackgroundColor(0x66C8A85E);
        meaningRuleRight.setBackgroundColor(0x66C8A85E);
        LinearLayout.LayoutParams ruleLeftLp = new LinearLayout.LayoutParams(0,
                Math.max(1, Math.round(density)), 1f);
        ruleLeftLp.leftMargin = Math.round(34 * density);
        meaningDivider.addView(meaningRuleLeft, ruleLeftLp);
        LinearLayout.LayoutParams meaningTextLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT);
        meaningTextLp.leftMargin = Math.round(10 * density);
        meaningTextLp.rightMargin = Math.round(10 * density);
        meaningDivider.addView(meaningLabel, meaningTextLp);
        LinearLayout.LayoutParams ruleRightLp = new LinearLayout.LayoutParams(0,
                Math.max(1, Math.round(density)), 1f);
        ruleRightLp.rightMargin = Math.round(34 * density);
        meaningDivider.addView(meaningRuleRight, ruleRightLp);
        body.addView(meaningDivider, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.round(16 * density)));

        TextView translation = new TextView(this);
        String translated = ayah.translation(AppLanguage.getLanguage(this));
        translation.setText(translated != null && !translated.trim().isEmpty()
                ? translated.trim() : getString(R.string.daily_ayah_translation_unavailable));
        translation.setTextColor(TvUiTokens.TEXT_PRIMARY);
        translation.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        translation.setAutoSizeTextTypeUniformWithConfiguration(
                9, 12, 1, TypedValue.COMPLEX_UNIT_SP);
        translation.setTypeface(getResources().getFont(R.font.inter), Typeface.NORMAL);
        translation.setTextDirection(View.TEXT_DIRECTION_LTR);
        translation.setGravity(Gravity.CENTER);
        translation.setIncludeFontPadding(false);
        translation.setLineSpacing(0, 0.96f);
        translation.setMaxLines(3);
        translation.setEllipsize(null);
        body.addView(translation, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        panel.addView(body, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        final AlertDialog[] dialogHolder = new AlertDialog[1];

        // Fixed footer: instruction first, then the sole TUTUP capsule.
        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.VERTICAL);
        footer.setGravity(Gravity.CENTER);
        TextView footerHint = new TextView(this);
        footerHint.setText(R.string.daily_ayah_navigation_hint);
        footerHint.setTextColor(TvUiTokens.TEXT_SECONDARY);
        footerHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f);
        footerHint.setTypeface(getResources().getFont(R.font.inter), Typeface.NORMAL);
        footerHint.setGravity(Gravity.CENTER);
        footerHint.setSingleLine(true);
        footer.addView(footerHint, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 0.85f));
        TextView closeAction = new TextView(this);
        closeAction.setText(R.string.daily_ayah_close);
        closeAction.setTextColor(TvUiTokens.TEXT_PRIMARY);
        closeAction.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        closeAction.setLetterSpacing(0.08f);
        closeAction.setTypeface(getResources().getFont(R.font.inter), Typeface.BOLD);
        closeAction.setGravity(Gravity.CENTER);
        closeAction.setFocusable(true);
        closeAction.setClickable(true);
        GradientDrawable closeResting = new GradientDrawable();
        closeResting.setColor(0x334C7185);
        closeResting.setCornerRadius(18 * density);
        closeResting.setStroke(Math.max(1, Math.round(density)), 0x88B8D7E5);
        android.graphics.drawable.Drawable closeFocus = TvFocusIndicator.createRoundedStateBackground(
                density, 18f, 0x334C7185, TvUiTokens.FOCUS_HALO, 0x55DCE5ED, TvUiTokens.FOCUS_BORDER);
        closeAction.setBackground(closeFocus);
        closeAction.setOnClickListener(v -> { SoundEffects.playSelect(); dialogHolder[0].dismiss(); });
        closeAction.setOnFocusChangeListener((v, focused) -> { if (focused) SoundEffects.playNav(); });
        LinearLayout.LayoutParams closeActionLp = new LinearLayout.LayoutParams(Math.round(88 * density), Math.round(26 * density));
        closeActionLp.topMargin = Math.round(2 * density);
        footer.addView(closeAction, closeActionLp);
        panel.addView(footer, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.round(40 * density)));

        AlertDialog dialog = new AlertDialog.Builder(this, R.style.Theme_TvHome_GlassDialog)
                .setView(panel)
                .create();
        dialogHolder[0] = dialog;
        dialog.setCanceledOnTouchOutside(true);
        dialog.setOnDismissListener(d -> restoreFocusTo(originFocus));
        dialog.setOnKeyListener((d, keyCode, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return true;
            if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE) { d.dismiss(); return true; }
            if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) { closeAction.requestFocus(); return true; }
            if (closeAction.hasFocus() && (keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                    || keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || keyCode == KeyEvent.KEYCODE_BUTTON_A)) {
                closeAction.performClick(); return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_LEFT
                    || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) return true;
            return false;
        });
        // Initial focus stays on the panel; only DOWN transfers it to TUTUP.
        panel.setFocusable(true);
        panel.setFocusableInTouchMode(true);
        panel.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return true;
            if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) { closeAction.requestFocus(); return true; }
            if (keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) return true;
            return false;
        });
        closeAction.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return true;
            if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER
                    || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER || keyCode == KeyEvent.KEYCODE_BUTTON_A) {
                closeAction.performClick();
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN
                    || keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) return true;
            return false;
        });
        dialog.show();
        TvDialogStyle.applyCustom(dialog, this, panelWidthDp, panelHeightDp, 0.48f);
        // Restrained premium entrance: animate the complete panel as one surface, never individual text.
        panel.setAlpha(0f);
        panel.setScaleX(0.985f);
        panel.setScaleY(0.985f);
        panel.setPivotX(panel.getWidth() / 2f);
        panel.setPivotY(panel.getHeight() / 2f);
        Backdrop.follow(panel).alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(reducedMotion ? 100 : 200)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.5f))
                .start();
        panel.requestFocus();
        panel.post(() -> {
            if (dialog.isShowing() && !closeAction.hasFocus()) panel.requestFocus();
        });
    }

    private void updateDateAndPeriod() {
        Calendar cal = Calendar.getInstance();
        int hour = cal.get(Calendar.HOUR_OF_DAY);
        String period = AppLanguage.getPeriodString(this, hour);
        int day = cal.get(Calendar.DAY_OF_MONTH);
        int month = cal.get(Calendar.MONTH);
        int year = cal.get(Calendar.YEAR);

        String lang = AppLanguage.getLanguage(this);
        String[] months;        switch (lang) {
            case AppLanguage.LANG_EN:
                months = new String[]{"JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC"};
                break;
            case AppLanguage.LANG_ID:
                months = new String[]{"JAN", "FEB", "MAR", "APR", "MEI", "JUN", "JUL", "AGU", "SEP", "OKT", "NOV", "DES"};
                break;
            case AppLanguage.LANG_MS:
            default:
                months = new String[]{"JAN", "FEB", "MAC", "APR", "MEI", "JUN", "JUL", "OGO", "SEP", "OKT", "NOV", "DIS"};
                break;
        }
        String mStr = (month >= 0 && month < 12) ? months[month] : "";
        String dateStr = day + " " + mStr + " " + year;

        if (ampmView != null) ampmView.setText(period);
        if (dateView != null) dateView.setText(dateStr);
    }

    /** Shows the Wi-Fi network name on the button when we can read it, otherwise the connection type. */
    /** Reads network state independently of the optional top-bar network pill. */
    String getGlobalSettingsNetworkSummary() {
        return getQuickSettingsNetworkSummary();
    }

    private String getQuickSettingsNetworkSummary() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            boolean online = false;
            boolean wifi = false;
            boolean ethernet = false;
            for (Network network : cm != null ? cm.getAllNetworks() : new Network[0]) {
                NetworkCapabilities capabilities = cm.getNetworkCapabilities(network);
                if (capabilities == null
                        || !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                        || capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                    continue;
                }
                online = true;
                wifi |= capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
                ethernet |= capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET);
            }
            if (!online) return getString(R.string.offline);
            if (ethernet) return getString(R.string.ethernet);
            if (wifi) {
                WifiManager manager = (WifiManager) getApplicationContext()
                        .getSystemService(Context.WIFI_SERVICE);
                WifiInfo info = manager != null ? manager.getConnectionInfo() : null;
                String ssid = info != null ? info.getSSID() : null;
                if (ssid != null) {
                    ssid = ssid.replace("\\", "").replace("\"", "").trim();
                    if (!ssid.isEmpty() && !ssid.toLowerCase(Locale.ROOT).contains("unknown")
                            && !ssid.equals("0x")) {
                        return ssid;
                    }
                }
            }
            return getString(R.string.connected);
        } catch (Exception unavailable) {
            return getString(R.string.quick_settings_wifi_summary);
        }
    }

    private void updateWifiLabel() {
        WifiSettingsDialog.onNetworkStateChanged();
        ModernSettingsDialog.refreshNetworkStatus(this);
        if (btnWifi.getVisibility() == View.GONE) return;   // show_network_pill off
        String text = getString(R.string.wifi);
        boolean vpn = false, online = false;
        int icon = R.drawable.ic_wifi;
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            boolean wifi = false, ethernet = false;
            // All networks, not just the active one: with a VPN up the active network is the VPN itself.
            for (Network net : cm != null ? cm.getAllNetworks() : new Network[0]) {
                NetworkCapabilities caps = cm.getNetworkCapabilities(net);
                if (caps == null) continue;
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                    vpn = true;
                    continue;
                }
                if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) continue;
                online = true;
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) ethernet = true;
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) wifi = true;
            }
            if (!online) {
                text = getString(R.string.offline);
                vpn = false;
            } else if (ethernet) {
                text = getString(R.string.ethernet);
                icon = R.drawable.ic_ethernet;
            } else if (wifi) {
                WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
                WifiInfo info = wm != null ? wm.getConnectionInfo() : null;
                String ssid = info != null ? info.getSSID() : null;
                if (ssid != null) {
                    ssid = ssid.replace("\"", "").trim();
                    if (!ssid.isEmpty() && !ssid.contains("unknown") && !ssid.equals("0x")) text = ssid;
                }
            }
        } catch (Exception ignored) {
        }
        btnWifi.setText(text);
        btnWifi.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0);
    }

    /** Shows an Apple TV-style frosted glass Wi-Fi control center popup. */
    private void showWifiPopup() {
        showWifiPopup(null);
    }

    /** Optional parent return keeps nested Quick Settings navigation deterministic. */
    void showWifiPopup(Runnable returnToParent) {
        if (openMenu != null || isFinishing() || isDestroyed()) return;
        SoundEffects.playSelect();
        View originFocus = getCurrentFocus();
        Runnable onReturn = returnToParent != null ? returnToParent : () -> restoreFocusTo(originFocus);
        WifiSettingsDialog.show(this, () -> {
            if (!tryOpen(systemIntent(Settings.ACTION_WIFI_SETTINGS))) {
                WifiSettingsDialog.onExternalSettingsUnavailable();
            }
        }, onReturn);
    }

    /** Restores the exact Home control that launched a modal or popup. */
    private void restoreFocusTo(View origin) {
        if (origin == null) return;
        origin.post(() -> {
            if (!isFinishing() && !isDestroyed() && origin.isAttachedToWindow()
                    && origin.isShown() && origin.isFocusable()) {
                origin.requestFocus();
            }
        });
    }

    /** Shows the User Profile & Child Mode quick dialog (formerly Candy Box). */
    public void showCandyBoxPopup() {
        if (openMenu != null) {
            closeMenu(false);
        }
        SoundEffects.playSelect();
        View originFocus = getCurrentFocus();
        UserSwitchDialog.show(this, () -> restoreFocusTo(originFocus));
    }

    void updateTopBarUserIcon() {
        if (btnCandyBox instanceof TextView) {
            TextView tv = (TextView) btnCandyBox;
            ProfileManager.UserProfile active = ProfileManager.getActiveProfile(this);
            boolean isChild = ChildModeManager.isChildModeEnabled(this);
            int size = Math.round(26 * density);
            android.graphics.drawable.Drawable avDrawable = ProfileManager.getAvatarDrawable(this, active, size, isChild);
            if (avDrawable != null) {
                tv.setCompoundDrawablesWithIntrinsicBounds(avDrawable, null, null, null);
                tv.setCompoundDrawableTintList(null);
            } else {
                tv.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_shield_child, 0, 0, 0);
                tv.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(isChild ? 0xFFF59E0B : 0xFFFFFFFF));
            }
            tv.setContentDescription(getString(R.string.current_user_content_description, active.name, isChild ? getString(R.string.child_mode_suffix) : ""));
        }
    }

    /** Opens the centered V04 Quick Settings modal using the shared G2 dialog/focus contract. */
    private void showQuickControlPopup() {
        showQuickControlPopup(QuickSettingsFocusGraph.INPUT);
    }

    private void showQuickControlPopup(int initialFocus) {
        if (isFinishing() || isDestroyed()) return;
        if (quickSettingsDialog != null && quickSettingsDialog.isShowing()) return;
        if (openMenu != null) closeMenu(false);
        SoundEffects.playSelect();
        android.util.Log.i("TvHome.QuickSettings", "Settings activation: dockMode=" + DockPreferences.load(this).orientation
                + ", capacity=" + DockPreferences.load(this).capacity);

        showQuickSettingsDialog(initialFocus);
    }

    private void showQuickSettingsDialog(int initialFocus) {
        if (isFinishing() || isDestroyed()) return;
        View anchor = findViewById(R.id.btnSettings);
        if (anchor == null) {
            android.util.Log.e("TvHome.QuickSettings", "Cannot open popup: Settings navigation anchor is missing");
            return;
        }
        if (root == null || dockRecycler == null) {
            android.util.Log.e("TvHome.QuickSettings", "Cannot open popup: Home root or Dock host is missing");
            return;
        }

        final AlertDialog[] dialogRef = new AlertDialog[1];
        dialogRef[0] = QuickSettingsDialog.show(this, root, anchor, dockRecycler, new QuickSettingsDialog.Actions() {            @Override public String languageSummary() {
                return AppLanguage.getLanguageBadge(MainActivity.this);
            }
            @Override public String powerTitle() {
                return AppLanguage.strTurnOffTitle(MainActivity.this);
            }
            @Override public String cacheTitle() {
                return AppLanguage.strCleanCacheTitle(MainActivity.this);
            }
            @Override public String wallpaperIntervalSummary() {
                return getWallpaperIntervalSummary();
            }
            @Override public void openInputs() {
                showInputs();
            }
            @Override public void restart() {
                HomeQuickPopups.restart(MainActivity.this);
            }
            @Override public void chooseLanguage() {
                HomeQuickPopups.language(MainActivity.this);
            }
            @Override public void openPowerMenu() {
                HomeQuickPopups.power(MainActivity.this);
            }
            @Override public void cleanCache() {
                HomeQuickPopups.cache(MainActivity.this);
            }
            @Override public void nextPhoto() {
                showNextWallpaperFromSettings();
            }
            @Override public void chooseWallpaperInterval() {
                showWallpaperIntervalDialog(false);
            }
            @Override public void manageWallpaper() {
                HomeQuickPopups.wallpaper(MainActivity.this);
            }
            @Override public void openGlassSettings() {
                showSettingsPopup();
            }
            @Override public void openAndroidSettings() {
                openSystemSettings(systemIntent(Settings.ACTION_SETTINGS));
            }
        }, initialFocus, () -> {
            if (quickSettingsDialog == dialogRef[0]) quickSettingsDialog = null;
            if (!isFinishing() && !isDestroyed() && anchor.isAttachedToWindow()) {
                anchor.requestFocus();
            }
        });
        quickSettingsDialog = dialogRef[0];
        if (quickSettingsDialog == null) {
            android.util.Log.e("TvHome.QuickSettings",
                    "Dialog creation returned null; inspect the preceding geometry/content rejection log");
        } else {
            android.util.Log.i("TvHome.QuickSettings",
                    "Dialog created; isShowing=" + quickSettingsDialog.isShowing()
                            + ", window=" + quickSettingsDialog.getWindow());
        }
    }

    public void showSettingsPopup() {
        if (openMenu != null) {
            closeMenu(false);
        }
        // Every time it is opened it starts at Profile, with the cursor there.
        getSharedPreferences(NavigationState.PREFS, MODE_PRIVATE).edit()
                .putInt(NavigationState.SETTINGS_TAB, NavigationState.TAB_PROFILE).apply();
        ModernSettingsDialog.show(this);
    }

    void showDockOrientationDialog() {
        DockPreferences current = DockPreferences.load(this);
        boolean vertical = current.orientation == DockPreferences.Orientation.VERTICAL;
        SettingsSheet sheet = new SettingsSheet(this, R.drawable.ic_dock, getString(R.string.dock_orientation_title),
                getString(R.string.dock_orientation_sheet_summary));
        sheet.choice("dock.horizontal", 0, getString(R.string.dock_orientation_horizontal),
                getString(R.string.dock_orientation_horizontal_summary), !vertical,
                () -> saveDockPreferences(DockPreferences.Orientation.HORIZONTAL, current.capacity));
        sheet.choice("dock.vertical", 0, getString(R.string.dock_orientation_vertical),
                getString(R.string.dock_orientation_vertical_summary), vertical,
                () -> saveDockPreferences(DockPreferences.Orientation.VERTICAL, current.capacity));
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }

    void showDockCapacityDialog() {
        DockPreferences current = DockPreferences.load(this);
        SettingsSheet sheet = new SettingsSheet(this, R.drawable.ic_grid, getString(R.string.dock_capacity_title),
                getString(R.string.dock_capacity_sheet_summary));
        for (int capacity = 4; capacity <= 6; capacity++) {
            final int chosen = capacity;
            sheet.choice("dock.capacity." + capacity, 0, getString(R.string.app_count_value, capacity), null,
                    current.capacity == capacity, () -> saveDockPreferences(current.orientation, chosen));
        }
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }

    private void saveDockPreferences(DockPreferences.Orientation orientation, int capacity) {
        if (!DockPreferences.save(this, orientation, capacity)) {
            TvFeedback.show(this, R.string.dock_settings_save_failed, Toast.LENGTH_SHORT);
            return;
        }
        applyDockPreferenceChange();
    }

    private void applyDockPreferenceChange() {
        // Changing mode moves the Dock to another parent, which drops its focus on the first header
        // control. Give it back to the same app; the settings window keeps its own focus.
        final boolean appHadFocus = focusedCardFromCurrentFocus() != null;
        classicReturnColumn = RecyclerView.NO_POSITION;
        if (adapter != null) adapter.invalidateDockSnapshot();
        if (dockAdapter != null) dockAdapter.refresh();
        applyDockLayout();
        // The settings surface is modal. Re-layout Home underneath it without stealing focus
        // from the active settings row; the persisted tile identity remains the return target.
        if (gridWrap != null) gridWrap.post(() -> {
            applyDockLayout();
            if (appHadFocus) root.post(this::focusLastTile);
        });
    }

    void showSoundEffectsDialog() {
        String[] keys = {SoundEffects.THEME_PS5, SoundEffects.THEME_PS2, SoundEffects.THEME_SWITCH,
                SoundEffects.THEME_OFF};
        int[] summaries = {R.string.sound_ps5_summary, R.string.sound_ps2_summary, R.string.sound_switch_summary,
                R.string.sound_off_summary};
        String current = SoundEffects.getActiveTheme(this);
        SettingsSheet sheet = new SettingsSheet(this, R.drawable.ic_sound, getString(R.string.interface_sound_title),
                getString(R.string.interface_sound_summary));
        for (int i = 0; i < keys.length; i++) {
            final String key = keys[i];
            String name = SoundEffects.getThemeDisplayName(key, this);
            sheet.choice("sound." + key, 0, name, getString(summaries[i]), key.equalsIgnoreCase(current), () -> {
                SoundEffects.setTheme(this, key);
                if (SoundEffects.THEME_OFF.equalsIgnoreCase(key)) {
                    TvFeedback.show(this, R.string.sound_effects_off, Toast.LENGTH_SHORT);
                } else {
                    TvFeedback.show(this, getString(R.string.sound_effects_selected, name), Toast.LENGTH_SHORT);
                    // Play sample of the selected theme
                    handler.postDelayed(SoundEffects::playSelect, 120);
                }
            });
        }
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }

    /** How loud the navigation sounds are, 10 to 100%; each step plays the chosen pack's volume sound. */
    void showSoundVolumeDialog(Runnable changed) {
        ValuePicker.Spec spec = new ValuePicker.Spec();
        spec.icon = R.drawable.ic_sound;
        spec.title = getString(R.string.sound_volume_title);
        spec.summary = getString(R.string.sound_volume_summary);
        spec.value = Math.max(10, SoundEffects.volume(this));
        spec.min = 10;
        spec.max = 100;
        spec.step = 10;
        spec.quick = new int[]{30, 50, 70, 100};
        spec.label = level -> getString(R.string.sound_volume_value, level);
        spec.action = getString(R.string.save_action);
        ValuePicker.show(this, spec, level -> {
            SoundEffects.setVolume(this, level);
            SoundEffects.playSelect();
            if (changed != null) changed.run();
        });
    }

    void showLanguageDialog() {
        SoundEffects.playSelect();
        String current = AppLanguage.getLanguage(this);
        SettingsSheet sheet = new SettingsSheet(this, R.drawable.ic_language, getString(R.string.app_language_title),
                getString(R.string.app_language_summary));
        sheet.choice("language.id", 0, "Bahasa Indonesia", null, AppLanguage.LANG_ID.equalsIgnoreCase(current),
                () -> applyLanguage(AppLanguage.LANG_ID, current));
        sheet.choice("language.en", 0, "English", null, AppLanguage.LANG_EN.equalsIgnoreCase(current),
                () -> applyLanguage(AppLanguage.LANG_EN, current));
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }

    void applyLanguage(String chosenLang, String currentLang) {
        boolean languageChanged = !chosenLang.equalsIgnoreCase(currentLang);
        if (languageChanged && getIntent() != null) {
            // Reopen Settings after recreation; its selected tab is persisted by B01.
            getIntent().putExtra("open_settings", true);
        }
        AppLanguage.setLanguage(this, chosenLang);
        WeeklyAyah.setEnglish(this, AppLanguage.LANG_EN.equals(chosenLang));
        WeeklyAyah.clearCache(this);
        TvFeedback.show(this, AppLanguage.strLanguageChangedToast(this, chosenLang), Toast.LENGTH_SHORT);
        if (languageChanged && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            recreate();
        }
    }

    void showAzanSettingsDialog() {
        SoundEffects.playSelect();
        Location.Zone chosenPlace = Location.chosen(this);
        String zoneCode = (chosenPlace != null) ? chosenPlace.code : "ID_PGA";
        PrayerTimes.Day today = PrayerTimes.day(this, zoneCode, PrayerTimes.calendar(this));

        SettingsSheet sheet = new SettingsSheet(this, R.drawable.ic_mosque, getString(R.string.azan_settings_row_title),
                getString(R.string.azan_sheet_summary));
        int[] prayers = {0, 2, 3, 4, 5};
        View[] prayerRows = new View[prayers.length];
        Runnable showWhetherPrayersApply = () -> {
            boolean on = Azan.isMasterEnabled(this);
            for (View row : prayerRows) {
                row.setEnabled(on);
                row.setFocusable(on);
                row.setAlpha(on ? 1f : 0.45f);
            }
        };
        sheet.toggle("azan.master", R.drawable.ic_mosque, getString(R.string.azan_master_title),
                getString(R.string.azan_master_summary), Azan.isMasterEnabled(this), on -> {
                    Azan.setMasterEnabled(this, on);
                    Azan.schedule(this, zoneCode);
                    showWhetherPrayersApply.run();
                });
        sheet.row("azan.sound", R.drawable.ic_sound, getString(R.string.azan_sound_title), null,
                () -> Azan.soundLabel(this, Azan.getSoundChoice(this)), this::showAzanSoundDialog);
        sheet.row("azan.test", R.drawable.ic_play, getString(R.string.azan_test_title),
                getString(R.string.azan_test_summary), null, () -> {
                    Intent azanIntent = new Intent(this, AzanActivity.class);
                    azanIntent.putExtra("prayer", 4);
                    azanIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                    startActivity(azanIntent);
                });

        sheet.section(getString(R.string.azan_prayers_section));
        String[] names = AppLanguage.getPrayerNames(this);
        for (int i = 0; i < prayers.length; i++) {
            final int prayer = prayers[i];
            String name = names[prayer];
            if (today != null && prayer < today.minutes.length) {
                int minutes = today.minutes[prayer];
                name += String.format(Locale.ROOT, "  ·  %02d:%02d", minutes / 60, minutes % 60);
            }
            prayerRows[i] = sheet.toggle("azan.prayer." + prayer, 0, name, null, Azan.on(this, prayer), on -> {
                Azan.set(this, prayer, on);
                Azan.schedule(this, zoneCode);
            });
        }
        showWhetherPrayersApply.run();
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }

    private void showAzanSoundDialog() {
        String[] keys = {Azan.SOUND_MAKKAH, Azan.SOUND_MADINAH, Azan.SOUND_CHIME, Azan.SOUND_SILENT};
        String current = Azan.getSoundChoice(this);
        SettingsSheet sheet = new SettingsSheet(this, R.drawable.ic_sound, getString(R.string.azan_sound_title),
                getString(R.string.azan_sound_summary));
        for (String key : keys) {
            String name = Azan.soundLabel(this, key);
            sheet.choice("azan.sound." + key, 0, name, null, key.equalsIgnoreCase(current), () -> {
                Azan.setSoundChoice(this, key);
                boolean recording = !Azan.SOUND_CHIME.equals(key) && !Azan.SOUND_SILENT.equals(key);
                if (!recording || Azan.recording(this, key) != null) {
                    TvFeedback.show(this, getString(R.string.azan_audio_selected, name), Toast.LENGTH_SHORT);
                    return;
                }
                // Chosen, but heard only once it has arrived: say so, and say when it has.
                TvFeedback.show(this, getString(R.string.azan_audio_downloading, name), Toast.LENGTH_SHORT);
                Azan.fetch(this, key, here -> {
                    if (isFinishing() || isDestroyed()) return;
                    TvFeedback.show(this, getString(here ? R.string.azan_audio_ready : R.string.azan_audio_failed, name),
                            Toast.LENGTH_LONG);
                });
            });
        }
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }

    void showRestartDialog() {
        showPowerQuestion(R.drawable.ic_restart, R.string.restart_tv_title, R.string.restart_tv_question,
                R.string.restart_tv_action, () -> handler.postDelayed(() -> TvFeedback.show(this,
                        HomeKeyService.restartTv(this) ? R.string.restart_tv_requested : R.string.restart_tv_failed,
                        Toast.LENGTH_LONG), 300));
    }

    void showTurnOffDialog() {
        if (!DeviceSettingsStatus.isAccessibilityServiceEnabled(this, HomeKeyService.class)) {
            showPowerQuestion(R.drawable.ic_power, R.string.power_tv_title, 0, 0, null);
            return;
        }
        SettingsSheet sheet = new SettingsSheet(this, R.drawable.ic_power, getString(R.string.power_tv_title),
                getString(R.string.power_tv_summary));
        sheet.row("power.sleep", R.drawable.ic_sleep, getString(R.string.power_sleep_title),
                getString(R.string.power_sleep_summary), null, () -> {
                    sheet.dialog.dismiss();
                    if (!HomeKeyService.sleepScreen()) {
                        TvFeedback.show(this, R.string.power_menu_failed, Toast.LENGTH_LONG);
                    }
                });
        sheet.row("power.off", R.drawable.ic_power, getString(R.string.power_tv_action),
                getString(R.string.power_tv_question), null, () -> {
                    sheet.dialog.dismiss();
                    if (!HomeKeyService.turnOffTv(this)) {
                        TvFeedback.show(this, R.string.power_menu_failed, Toast.LENGTH_LONG);
                    }
                });
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }

    /** Android lets only the accessibility service open the power menu. Without it, offer the way to turn it on. */
    private void showPowerQuestion(int icon, int title, int question, int action, Runnable request) {
        if (DeviceSettingsStatus.isAccessibilityServiceEnabled(this, HomeKeyService.class)) {
            SettingsSheet.question(this, icon, getString(title), getString(question), getString(action), request)
                    .show(SettingsSheet.QUESTION_WIDTH_DP);
            return;
        }
        SettingsSheet.question(this, icon, getString(title), getString(R.string.power_service_needed),
                getString(R.string.service_turn_on_action), () -> ModernSettingsDialog.showHomeService(this, null))
                .show(SettingsSheet.QUESTION_WIDTH_DP);
    }

    void showCleanTvCacheDialog() {
        SoundEffects.playSelect();
        String free = android.text.format.Formatter.formatFileSize(this, CacheCleaner.getFreeStorageBytes());
        String total = android.text.format.Formatter.formatFileSize(this, CacheCleaner.getTotalStorageBytes());
        SettingsSheet.question(this, R.drawable.ic_clean, getString(R.string.clear_tv_cache_title),
                getString(R.string.cache_question, free, total), getString(R.string.cache_action), () -> {
            TvFeedback.show(this, R.string.cache_cleaning, Toast.LENGTH_SHORT);
            java.lang.ref.WeakReference<MainActivity> activityRef = new java.lang.ref.WeakReference<>(this);
            CacheCleaner.cleanNow(this, (bytesFreed, percentBefore, percentAfter, systemTrimmed) -> {
                MainActivity activity = activityRef.get();
                if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
                activity.showCacheResult(bytesFreed, percentBefore, percentAfter, systemTrimmed);
            });
        }).show(SettingsSheet.QUESTION_WIDTH_DP);
    }

    void showCacheResult(long bytesFreed, int percentBefore, int percentAfter, boolean systemTrimmed) {
        SoundEffects.playSelect();
        SettingsSheet sheet = new SettingsSheet(this, R.drawable.ic_clean, getString(R.string.cache_result_title), null);
        sheet.facts(getString(R.string.cache_result_title), new String[][]{
                {getString(R.string.cache_freed_label), bytesFreed > 0
                        ? android.text.format.Formatter.formatFileSize(this, bytesFreed)
                        : getString(R.string.cache_nothing_to_free)},
                {getString(R.string.cache_used_label), percentBefore + "% → " + percentAfter + "%"},
                {getString(R.string.cache_system_label), getString(systemTrimmed
                        ? R.string.cache_system_done : R.string.cache_system_not_allowed)}});
        sheet.primary(getString(R.string.close_label), sheet.dialog::dismiss);
        sheet.show(SettingsSheet.QUESTION_WIDTH_DP);
    }

    String getAppVersionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "";
        }
    }

    void showManualUpdateDialog() {
        SoundEffects.playSelect();
        boolean available = AppUpdateManager.UPDATE_CHANNEL_ENABLED;
        SettingsSheet sheet = new SettingsSheet(this, R.drawable.ic_update, getString(R.string.check_updates_title),
                getString(R.string.version_value, getAppVersionName()));
        sheet.note(getString(available ? R.string.ota_manual_update_status : R.string.update_no_release_yet));
        if (available) {
            sheet.cancel(getString(R.string.close_label));
            sheet.primary(getString(R.string.ota_check_now), () -> {
                sheet.dialog.dismiss();
                AppUpdateManager.checkForUpdates(MainActivity.this, true);
            });
        }
        sheet.show(SettingsSheet.QUESTION_WIDTH_DP);
    }

    private void updateNowPlayingUi(NowPlayingManager.MediaInfo info) {
        if (nowPlayingCard == null || cardTitle == null || cardSubtitle == null) return;

        boolean hasActiveMusic = info != null && info.hasMusic();

        if (!hasActiveMusic) {
            hideNowPlayingCard();
            nowPlayingDisabledByUser = false;
            lastPlayedTrackKey = "";
            return;
        }

        String currentTrackKey = info.packageName + ":" + info.title;
        if (!currentTrackKey.equals(lastPlayedTrackKey)) {
            lastPlayedTrackKey = currentTrackKey;
            nowPlayingDisabledByUser = false; // New song started playing -> show
        }

        if (nowPlayingDisabledByUser) {
            hideNowPlayingCard();
            return;
        }

        if (ayahBlock != null) {
            ayahBlock.setVisibility(View.GONE);
        }

        // Active playback from Spotify or YouTube Music
        cardTitle.setText(info.title.isEmpty() ? getString(R.string.now_playing_fallback_title) : info.title);
        cardTitle.setSelected(true);
        cardSubtitle.setText(getString(R.string.now_playing_subtitle, info.appName.isEmpty() ? "SPOTIFY" : info.appName.toUpperCase(Locale.ROOT)));

        if (info.albumArt != null && cardAlbumArt != null) {
            cardAlbumArt.setImageBitmap(info.albumArt);
            cardAlbumArt.setPadding(0, 0, 0, 0);
        } else if (cardAlbumArt != null) {
            try {
                Drawable appIcon = getPackageManager().getApplicationIcon(info.packageName);
                cardAlbumArt.setImageDrawable(appIcon);
                cardAlbumArt.setPadding(6, 6, 6, 6);
            } catch (Exception e) {
                cardAlbumArt.setImageResource(R.drawable.ic_music);
                cardAlbumArt.setPadding(8, 8, 8, 8);
            }
        }

        if (btnInlinePlayPause != null) {
            btnInlinePlayPause.setImageResource(info.isPlaying ? R.drawable.ic_pause : R.drawable.ic_play);
        }

        if (nowPlayingCard.getVisibility() != View.VISIBLE) {
            nowPlayingCard.setVisibility(View.VISIBLE);
            nowPlayingCard.setEnabled(true);
            nowPlayingCard.setAlpha(0f);
            nowPlayingCard.setScaleX(0.9f);
            nowPlayingCard.setScaleY(0.9f);
            nowPlayingCard.animate()
                    .alpha(1f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(220)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator())
                    .withLayer()
                    .start();
            if (weatherAirQualityView != null) {
                weatherAirQualityView.setNextFocusDownId(R.id.cardTrackInfo);
            }
        }
    }

    private void disableNowPlaying() {
        nowPlayingDisabledByUser = true;
        NowPlayingManager.pausePlayback();
        hideNowPlayingCard();
    }

    private void hideNowPlayingCard() {
        if (nowPlayingCard == null) return;
        if (nowPlayingCard.getVisibility() != View.GONE) {
            nowPlayingCard.animate()
                    .alpha(0f)
                    .scaleX(0.9f)
                    .scaleY(0.9f)
                    .setDuration(180)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator())
                    .withLayer()
                    .withEndAction(() -> {
                        nowPlayingCard.setVisibility(View.GONE);
                        nowPlayingCard.setEnabled(false);
                        if (weatherAirQualityView != null) {
                            weatherAirQualityView.setNextFocusDownId(View.NO_ID);
                        }
                        showAyah(WeeklyAyah.stored(MainActivity.this) != null ? WeeklyAyah.stored(MainActivity.this) : WeeklyAyah.last(MainActivity.this));
                    })
                    .start();
        } else {
            nowPlayingCard.setVisibility(View.GONE);
            nowPlayingCard.setEnabled(false);
            if (weatherAirQualityView != null) {
                weatherAirQualityView.setNextFocusDownId(View.NO_ID);
            }
            showAyah(WeeklyAyah.stored(this) != null ? WeeklyAyah.stored(this) : WeeklyAyah.last(this));
        }
    }

    private void showNowPlayingDialog() {
        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        View panel = getLayoutInflater().inflate(R.layout.dialog_media_hub, root, false);
        dialog.setContentView(panel);

        Window w = dialog.getWindow();
        if (w != null) {
            w.setFlags(android.view.WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                    android.view.WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED);
        }

        ImageView btnPopupPrev = panel.findViewById(R.id.btnPopupPrev);
        ImageView btnPlayPause = panel.findViewById(R.id.btnPlayPause);
        ImageView btnPopupNext = panel.findViewById(R.id.btnPopupNext);
        TextView btnOpenApp = panel.findViewById(R.id.btnOpenApp);
        TextView btnCloseDialog = panel.findViewById(R.id.btnCloseDialog);

        updatePopupMediaInfo(panel, dialog);

        if (btnPopupPrev != null) {
            btnPopupPrev.setOnClickListener(v -> {
                SoundEffects.playSelect();
                NowPlayingManager.skipToPrevious();
                handler.postDelayed(() -> {
                    NowPlayingManager.updateCurrentMedia(MainActivity.this);
                    updatePopupMediaInfo(panel, dialog);
                }, 300);
            });
        }

        if (btnPlayPause != null) {
            btnPlayPause.setOnClickListener(v -> {
                SoundEffects.playSelect();
                NowPlayingManager.togglePlayPause();
                handler.postDelayed(() -> {
                    NowPlayingManager.updateCurrentMedia(MainActivity.this);
                    updatePopupMediaInfo(panel, dialog);
                }, 300);
            });
        }

        if (btnPopupNext != null) {
            btnPopupNext.setOnClickListener(v -> {
                SoundEffects.playSelect();
                NowPlayingManager.skipToNext();
                handler.postDelayed(() -> {
                    NowPlayingManager.updateCurrentMedia(MainActivity.this);
                    updatePopupMediaInfo(panel, dialog);
                }, 300);
            });
        }

        if (btnOpenApp != null) {
            btnOpenApp.setOnClickListener(v -> {
                SoundEffects.playSelect();
                dialog.dismiss();
                NowPlayingManager.openMediaApp(MainActivity.this);
            });
        }

        if (btnCloseDialog != null) {
            btnCloseDialog.setOnClickListener(v -> {
                SoundEffects.playSelect();
                dialog.dismiss();
                disableNowPlaying();
            });
        }

        View.OnFocusChangeListener btnFocus = (v, hasFocus) -> {
            if (hasFocus) SoundEffects.playNav();
            // The existing button drawables provide the cyan focus outline; keep geometry unchanged.
        };

        if (btnPopupPrev != null) btnPopupPrev.setOnFocusChangeListener(btnFocus);
        if (btnPlayPause != null) btnPlayPause.setOnFocusChangeListener(btnFocus);
        if (btnPopupNext != null) btnPopupNext.setOnFocusChangeListener(btnFocus);
        if (btnOpenApp != null) btnOpenApp.setOnFocusChangeListener(btnFocus);
        if (btnCloseDialog != null) btnCloseDialog.setOnFocusChangeListener(btnFocus);

        dialog.show();
        TvDialogStyle.applyCustom(dialog, this, 480, 0, 0.65f);
        if (btnPlayPause != null) {
            btnPlayPause.requestFocus();
        }
    }

    private void updatePopupMediaInfo(View panel, Dialog dialog) {
        if (panel == null || (dialog != null && !dialog.isShowing())) return;
        NowPlayingManager.MediaInfo info = NowPlayingManager.getCurrentInfo();
        boolean hasMedia = info != null && info.hasMusic();

        ImageView headerIcon = panel.findViewById(R.id.headerIcon);
        TextView badgeSource = panel.findViewById(R.id.badgeSource);
        ImageView imgAlbumArt = panel.findViewById(R.id.imgAlbumArt);
        TextView txtTrackTitle = panel.findViewById(R.id.txtTrackTitle);
        TextView txtTrackArtist = panel.findViewById(R.id.txtTrackArtist);
        TextView txtPlaybackStatus = panel.findViewById(R.id.txtPlaybackStatus);
        ImageView btnPlayPause = panel.findViewById(R.id.btnPlayPause);
        TextView btnOpenApp = panel.findViewById(R.id.btnOpenApp);

        if (hasMedia) {
            if (txtTrackTitle != null) {
                txtTrackTitle.setText(info.title.isEmpty() ? getString(R.string.now_playing_fallback_title) : info.title);
                txtTrackTitle.setSelected(true);
            }
            if (txtTrackArtist != null) {
                txtTrackArtist.setText(info.artist.isEmpty() ? (info.appName.isEmpty() ? getString(R.string.now_playing_fallback_artist) : info.appName) : info.artist);
            }
            if (txtPlaybackStatus != null) {
                txtPlaybackStatus.setText(info.isPlaying ? R.string.playback_status_playing : R.string.playback_status_paused);
                txtPlaybackStatus.setTextColor(info.isPlaying ? Color.parseColor("#1DB954") : Color.parseColor("#FFC107"));
            }

            if (imgAlbumArt != null) {
                if (info.albumArt != null) {
                    imgAlbumArt.setImageBitmap(info.albumArt);
                    imgAlbumArt.setPadding(0, 0, 0, 0);
                } else if (!info.packageName.isEmpty()) {
                    try {
                        Drawable appIcon = getPackageManager().getApplicationIcon(info.packageName);
                        imgAlbumArt.setImageDrawable(appIcon);
                        imgAlbumArt.setPadding(16, 16, 16, 16);
                    } catch (Exception e) {
                        imgAlbumArt.setImageResource(R.drawable.ic_music);
                        imgAlbumArt.setPadding(18, 18, 18, 18);
                    }
                }
            }

            if (badgeSource != null) {
                badgeSource.setText(info.appName.isEmpty() ? "SPOTIFY" : info.appName.toUpperCase(Locale.ROOT));
                if (info.packageName.contains("spotify")) {
                    badgeSource.setTextColor(Color.parseColor("#1DB954"));
                    if (headerIcon != null) headerIcon.setColorFilter(Color.parseColor("#1DB954"));
                } else {
                    badgeSource.setTextColor(Color.parseColor("#FF0033"));
                    if (headerIcon != null) headerIcon.setColorFilter(Color.parseColor("#FF0033"));
                }
            }

            if (btnPlayPause != null) {
                btnPlayPause.setImageResource(info.isPlaying ? R.drawable.ic_pause : R.drawable.ic_play);
            }

            if (btnOpenApp != null) {
                btnOpenApp.setText(getString(R.string.open_app_action, info.appName.isEmpty() ? getString(R.string.app_name) : info.appName));
            }
        } else {
            if (txtTrackTitle != null) txtTrackTitle.setText(R.string.no_song_playing);
            if (txtTrackArtist != null) txtTrackArtist.setText(R.string.now_playing_help);
            if (txtPlaybackStatus != null) {
                txtPlaybackStatus.setText(R.string.playback_idle);
                txtPlaybackStatus.setTextColor(Color.parseColor("#80FFFFFF"));
            }
            if (btnPlayPause != null) {
                btnPlayPause.setImageResource(R.drawable.ic_play);
            }
        }
    }

    private Dialog qrUploadDialog;
    private WallpaperUploadServer uploadServer;
    private AvatarUploadServer avatarUploadServer;
    private SettingsBackupServer settingsBackupServer;
    private ImageView qrImageView;
    private TextView qrStatusText;
    private TextView qrUrlText;

    /** Keeps retired or unknown wallpaper selections compatible with the current catalog. */
    String getActiveWallpaperCategory() {
        android.content.SharedPreferences prefs = getSharedPreferences("wallpaper_prefs", MODE_PRIVATE);
        String category = prefs.getString("active_category", "Default");
        if (!isSupportedWallpaperCategory(category)) {
            category = "Default";
            prefs.edit().putString("active_category", category).apply();
        }
        return category;
    }

    /**
     * Reconciles durable Custom-wallpaper preferences with the private files that survived
     * process death or an interrupted delete before the collection is rendered.
     */
    private String reconcileActiveWallpaperCategoryForStartup() {
        android.content.SharedPreferences prefs =
                getSharedPreferences("wallpaper_prefs", MODE_PRIVATE);
        String category = getActiveWallpaperCategory();
        if (!"Custom".equalsIgnoreCase(category)) return category;

        File customDir = new File(getFilesDir(), "custom_wallpapers");
        File[] files = customDir.exists()
                ? customDir.listFiles((dir, name) -> UploadFilePolicy.isSafeStoredImageName(name))
                : new File[0];
        // A null listing from an existing directory is an I/O/permission error, not proof that
        // the collection is empty. Preserve the user's saved selection until it can be inspected.
        if (customDir.exists() && files == null) return category;

        if (files == null || files.length == 0) {
            prefs.edit().putString("active_category", "Natural")
                    .putBoolean("custom_single_mode", false)
                    .remove("custom_single_file")
                    .apply();
            return "Natural";
        }

        boolean singleMode = prefs.getBoolean("custom_single_mode", false);
        String singleFile = prefs.getString("custom_single_file", null);
        if (singleMode) {
            File selected = singleFile != null && UploadFilePolicy.isSafeStoredImageName(singleFile)
                    ? new File(customDir, singleFile) : null;
            if (selected == null || !selected.isFile() || selected.length() <= 0) {
                prefs.edit().putBoolean("custom_single_mode", false)
                        .remove("custom_single_file")
                        .apply();
            }
        } else if (singleFile != null) {
            prefs.edit().remove("custom_single_file").apply();
        }
        return category;
    }

    private boolean isSupportedWallpaperCategory(String category) {
        return "Default".equalsIgnoreCase(category)
                || "Natural".equalsIgnoreCase(category)
                || "Skyscraper".equalsIgnoreCase(category)
                || "Space".equalsIgnoreCase(category)
                || "Ocean".equalsIgnoreCase(category)
                || "Minimalist".equalsIgnoreCase(category)
                || "Custom".equalsIgnoreCase(category);
    }

    /** Compact three-action control center used by Quick Control. */
    /** Quick Settings' wallpaper popup: everything about the wallpaper in one place under Settings. */
    void showWallpaperDialog() {
        HomeQuickPopups.wallpaper(this);
    }

    /** Full Appearance > Wallpaper management entry points; they never reopen Quick Control. */
    void showWallpaperCollectionManagementDialog() {
        showWallpaperCollectionDialog(false);
    }

    void showWallpaperIntervalManagementDialog() {
        showWallpaperIntervalDialog(false);
    }

    void showCustomWallpaperManagerManagementDialog() {
        showCustomWallpaperManagerDialog(false);
    }

    void toggleWallpaperShuffleFromSettings() {
        android.content.SharedPreferences prefs = getSharedPreferences("wallpaper_prefs", MODE_PRIVATE);
        boolean enabled = !prefs.getBoolean("shuffle_mode", true);
        prefs.edit().putBoolean("shuffle_mode", enabled).remove("shuffle_cycle")
                .remove("shuffle_position").apply();
        TvFeedback.show(this, enabled ? R.string.wallpaper_shuffle_random : R.string.wallpaper_shuffle_ordered,
                Toast.LENGTH_SHORT);
    }

    void showNextWallpaperFromSettings() {
        if (wallpapers == null || wallpapers.isEmpty()) {
            TvFeedback.show(this, R.string.default_wallpaper_missing, Toast.LENGTH_SHORT);
            return;
        }
        if (wallpapers.size() < 2) {
            String language = AppLanguage.getLanguage(this);
            String message = AppLanguage.LANG_EN.equals(language) ? "Only one wallpaper is available in this collection."
                    : AppLanguage.LANG_ID.equals(language) ? "Koleksi ini hanya memiliki satu wallpaper."
                    : "Koleksi ini hanya mempunyai satu wallpaper.";
            TvFeedback.show(this, message, Toast.LENGTH_SHORT);
            return;
        }
        showNextWallpaper(true);
        if (wallpaperIntervalMs > 0 && wallpapers.size() >= 2) {
            handler.removeCallbacks(wallTick);
            handler.postDelayed(wallTick, wallpaperIntervalMs);
        }
        TvFeedback.show(this, R.string.next_wallpaper_toast, Toast.LENGTH_SHORT);
    }

    private void showWallpaperCollectionDialog() {
        showWallpaperCollectionDialog(true);
    }

    /** What each collection is called in the app's language; the keys are internal. */
    String wallpaperCollectionName(String category) {
        int name = "Natural".equalsIgnoreCase(category) ? R.string.wallpaper_natural
                : "Skyscraper".equalsIgnoreCase(category) ? R.string.wallpaper_skyscraper
                : "Space".equalsIgnoreCase(category) ? R.string.wallpaper_space
                : "Ocean".equalsIgnoreCase(category) ? R.string.wallpaper_ocean
                : "Minimalist".equalsIgnoreCase(category) ? R.string.wallpaper_minimalist
                : "Custom".equalsIgnoreCase(category) ? R.string.wallpaper_manage_title_card
                : R.string.wallpaper_default;
        return getString(name);
    }

    String getWallpaperCollectionSummary() {
        return wallpaperCollectionName(getActiveWallpaperCategory());
    }

    File[] uploadedWallpapers() {
        File[] files = new File(getFilesDir(), "custom_wallpapers")
                .listFiles((dir, name) -> UploadFilePolicy.isSafeStoredImageName(name));
        if (files == null) return new File[0];
        Arrays.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        return files;
    }

    private void showWallpaperCollectionDialog(boolean returnToQuickControl) {
        String current = getActiveWallpaperCategory();
        String[] keys = {"Default", "Natural", "Skyscraper", "Space", "Ocean", "Minimalist"};
        int[] summaries = {R.string.wallpaper_default_summary, R.string.wallpaper_natural_summary,
                R.string.wallpaper_skyscraper_summary, R.string.wallpaper_space_summary,
                R.string.wallpaper_ocean_summary, R.string.wallpaper_minimalist_summary};
        SettingsSheet sheet = new SettingsSheet(this, R.drawable.ic_wallpaper,
                getString(R.string.wallpaper_collection_title), getString(R.string.wallpaper_collection_sheet_summary));
        for (int i = 0; i < keys.length; i++) {
            final String key = keys[i];
            sheet.choice("wallpaper." + key, 0, wallpaperCollectionName(key), getString(summaries[i]),
                    key.equalsIgnoreCase(current), () -> switchWallpaperCategory(key));
        }
        LinearLayout own = sheet.row("wallpaper.own", R.drawable.ic_upload, getString(R.string.wallpaper_manage_title_card),
                getString(R.string.wallpaper_manage_summary_card),
                () -> getString(R.string.photo_count_value, uploadedWallpapers().length), () -> {
                    sheet.dialog.dismiss();
                    showCustomWallpaperManagerDialog(returnToQuickControl);
                });
        if ("Custom".equalsIgnoreCase(current)) sheet.focus(own);
        sheet.section(getString(R.string.wallpaper_display_section));
        sheet.toggle("wallpaper.description", R.drawable.ic_info, getString(R.string.wallpaper_description_title),
                getString(R.string.wallpaper_description_summary), isWallpaperDescEnabled(), this::showWallpaperDescription);
        if (returnToQuickControl) sheet.onBack(this::showWallpaperDialog);
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }

    void showWallpaperDescription(boolean shown) {
        setWallpaperDescEnabled(shown);
        if (heroShelf == null) return;
        if (!shown) {
            heroShelf.animate().cancel();
            heroShelf.setAlpha(0f);
            heroShelf.setVisibility(View.GONE);
        } else if (!isCustomWallpaper()) {
            heroShelf.setVisibility(View.VISIBLE);
            heroShelf.setAlpha(1f);
            if (wallpapers != null && !wallpapers.isEmpty()) {
                int index = getSharedPreferences("wallpaper", MODE_PRIVATE).getInt("index", 0);
                if (index >= 0 && index < wallpapers.size()) setPlace(wallpapers.get(index));
            }
        }
    }

    void showWallpaperIntervalDialog() {
        showWallpaperIntervalDialog(true);
    }

    private void showWallpaperIntervalDialog(boolean returnToQuickControl) {
        SoundEffects.playSelect();
        int current = getWallpaperIntervalMinutes();
        SettingsSheet sheet = new SettingsSheet(this, R.drawable.ic_standby_clock,
                getString(R.string.wallpaper_interval_title), getString(R.string.wallpaper_interval_summary));
        for (int minutes : new int[]{1, 5, 10, 15, 30, 60, 0}) {
            String name = minutes == 0 ? getString(R.string.wallpaper_interval_manual)
                    : minutes == 60 ? getString(R.string.one_hour_label) : getString(R.string.minutes_label, minutes);
            String purpose = minutes == 0 ? getString(R.string.wallpaper_interval_manual_summary) : null;
            sheet.choice("wallpaper.interval." + minutes, 0, name, purpose, minutes == current, () -> {
                applyWallpaperInterval(minutes);
                if (returnToQuickControl) showWallpaperDialog();
            });
        }
        if (returnToQuickControl) sheet.onBack(this::showWallpaperDialog);
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }

    void applyWallpaperInterval(int minutes) {
        getSharedPreferences("wallpaper_prefs", MODE_PRIVATE).edit()
                .putInt("wallpaper_interval_minutes", minutes)
                .apply();
        wallpaperIntervalMs = getWallpaperIntervalMs();
        handler.removeCallbacks(wallTick);
        if (wallpaperIntervalMs > 0 && wallpapers != null && wallpapers.size() >= 2) {
            wallShownAt = android.os.SystemClock.elapsedRealtime();
            handler.postDelayed(wallTick, wallpaperIntervalMs);
        }
        TvFeedback.show(this, minutes == 0 ? getString(R.string.wallpaper_auto_change_off)
                : getString(R.string.wallpaper_auto_change_interval, getWallpaperIntervalSummary()), Toast.LENGTH_SHORT);
    }

    /**
     * The mic capsule: the same voice search the remote's mic button opens, listening through the remote.
     * Each way in is checked before it is used, so a way that lands nowhere (or back on Home) is skipped
     * instead of swallowing the press, and what was opened is written to the log.
     */
    private void triggerGoogleAssistant() {
        SoundEffects.playSelect();
        java.util.List<Intent> ways = new java.util.ArrayList<>();
        // Google TV / Android TV voice search, asked for by voice as Leanback's own mic button does.
        for (String pkg : new String[]{"com.google.android.katniss", "com.google.android.googlequicksearchbox", null}) {
            Intent assist = new Intent(Intent.ACTION_ASSIST);
            assist.putExtra("search_type", 1);                                   // 1: voice, not keyboard
            assist.putExtra("android.intent.extra.ASSIST_INPUT_HINT_KEYBOARD", false);
            if (pkg != null) assist.setPackage(pkg);
            ways.add(assist);
        }
        Intent voiceAssist = new Intent("android.intent.action.VOICE_ASSIST");
        ways.add(voiceAssist);
        Intent speech = new Intent(android.speech.RecognizerIntent.ACTION_WEB_SEARCH);
        speech.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        ways.add(speech);
        ways.add(new Intent(Intent.ACTION_VOICE_COMMAND));
        Intent recognize = new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        recognize.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        ways.add(recognize);
        for (Intent way : ways) {
            android.content.pm.ResolveInfo target = getPackageManager().resolveActivity(way, 0);
            if (target == null || target.activityInfo == null) continue;
            String pkg = target.activityInfo.packageName;
            // Home itself, or the "choose an app" sheet, is not a voice search.
            if (getPackageName().equals(pkg) || "android".equals(pkg)) continue;
            try {
                way.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(way);
                android.util.Log.i("TvHome.Voice", "voice search: " + way.getAction() + " -> " + pkg);
                return;
            } catch (RuntimeException e) {
                android.util.Log.w("TvHome.Voice", "voice search refused: " + way.getAction() + " -> " + pkg, e);
            }
        }
        // Nothing on this TV listens: the system's own search key, if it has one.
        try {
            if (startSearchKey()) return;
        } catch (RuntimeException ignored) { }
        TvFeedback.show(this, R.string.assistant_unavailable, Toast.LENGTH_LONG);
    }

    /** The system search, as the remote's search key would open it. */
    private boolean startSearchKey() {
        return onSearchRequested();
    }

    void styleGlassDialog(AlertDialog dialog) {
        styleGlassDialog(dialog, 520, 0);
    }

    /** Applies the B01 modal contract before the existing typography/focus styling. */
    void styleGlassDialog(AlertDialog dialog, int maxWidthDp, int maxHeightDp) {
        if (dialog == null) return;
        try {
            TvDialogStyle.apply(dialog, this, maxWidthDp, maxHeightDp);
        } catch (RuntimeException e) {
            android.util.Log.w("TvHome.Dialog", "Unable to apply shared modal layout; keeping theme fallback", e);
        }
        try {
            Typeface outfit = getResources().getFont(R.font.inter);
            TextView titleView = dialog.findViewById(android.R.id.title);
            if (titleView != null) {
                titleView.setTypeface(outfit, Typeface.BOLD);
                titleView.setFontVariationSettings("'wght' 700");
                titleView.setTextSize(20f);
                titleView.setTextColor(0xFFFFFFFF);
                titleView.setShadowLayer(4 * density, 0, 1 * density, 0xDD000000);
            }
            TextView msgView = dialog.findViewById(android.R.id.message);
            if (msgView != null) {
                msgView.setTypeface(outfit, Typeface.BOLD);
                msgView.setFontVariationSettings("'wght' 600");
                msgView.setTextSize(15f);
                msgView.setTextColor(0xF0FFFFFF);
                msgView.setLineSpacing(0, 1.35f);
                msgView.setShadowLayer(3 * density, 0, 1 * density, 0xCC000000);
            }
            Button btnPos = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
            if (btnPos != null) {
                btnPos.setTypeface(outfit, Typeface.BOLD);
                btnPos.setFontVariationSettings("'wght' 700");
                btnPos.setTextSize(15f);
                btnPos.setTextColor(0xFFFFFFFF);
            }
            Button btnNeg = dialog.getButton(DialogInterface.BUTTON_NEGATIVE);
            if (btnNeg != null) {
                btnNeg.setTypeface(outfit, Typeface.BOLD);
                btnNeg.setFontVariationSettings("'wght' 650");
                btnNeg.setTextSize(15f);
                btnNeg.setTextColor(0xCCFFFFFF);
            }
            Button btnNeu = dialog.getButton(DialogInterface.BUTTON_NEUTRAL);
            if (btnNeu != null) {
                btnNeu.setTypeface(outfit, Typeface.BOLD);
                btnNeu.setFontVariationSettings("'wght' 650");
                btnNeu.setTextSize(15f);
                btnNeu.setTextColor(0xCCFFFFFF);
            }
            ListView listView = dialog.getListView();
            if (listView != null) {
                listView.setSelector(R.drawable.selector_glass_dialog_list_item_bg);
                listView.setDrawSelectorOnTop(false);
                listView.setOnHierarchyChangeListener(new ViewGroup.OnHierarchyChangeListener() {
                    @Override
                    public void onChildViewAdded(View parent, View child) {
                        if (child instanceof TextView) {
                            TextView tv = (TextView) child;
                            tv.setTypeface(outfit, Typeface.BOLD);
                            tv.setFontVariationSettings("'wght' 650");
                            tv.setTextSize(15.5f);
                            tv.setTextColor(0xFFFFFFFF);
                            tv.setShadowLayer(3 * density, 0, 1 * density, 0xAA000000);
                            tv.setPadding((int) (18 * density), (int) (12 * density), (int) (18 * density), (int) (12 * density));
                        }
                    }

                    @Override
                    public void onChildViewRemoved(View parent, View child) {}
                });
            }
        } catch (Exception ignored) {}
    }



    /**
     * Shared visual contract for app-owned popups opened from the Device Settings tab.
     * Keep the surface opaque and consistent across confirmation, result, list and custom-view dialogs.
     */
    void styleDeviceSettingsPopup(AlertDialog dialog, int maxWidthDp, int maxHeightDp) {
        styleGlassDialog(dialog, maxWidthDp, maxHeightDp);
    }

    /** The five Default pictures, copied from the APK when missing or changed, in their order. */
    private List<File> getBundledDefaultWallpapers() {
        List<File> pictures = new ArrayList<>();
        for (String[] item : WallpaperMetadata.DEFAULTS) {
            File picture = getBundledDefaultWallpaper(item[0], item[1]);
            if (picture != null) pictures.add(picture);
        }
        return pictures;
    }

    private File getBundledDefaultWallpaper(String asset, String name) {
        // The APK asset is the single source of truth. Never reuse an unverified legacy cache.
        File target = new File(getFilesDir(), name);
        try (android.content.res.AssetFileDescriptor fd = getAssets().openFd(asset)) {
            // Already copied from this APK: the same length. Saves rewriting five pictures at every start.
            if (target.isFile() && target.length() == fd.getLength()) return target;
        } catch (Exception compressed) {
            // A compressed asset has no length up front: copy it, as before.
        }
        File staged = new File(getFilesDir(), name + ".tmp");
        File backup = new File(getFilesDir(), name + ".bak");
        try (java.io.InputStream in = getAssets().open(asset);             java.io.FileOutputStream out = new java.io.FileOutputStream(staged, false)) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
            out.flush();
            out.getFD().sync();
            if (!staged.isFile() || staged.length() == 0) {
                staged.delete();
                return null;
            }

            if (backup.exists() && !backup.delete()) {
                staged.delete();
                android.util.Log.e("TvHome", "Cannot clear previous Default wallpaper backup");
                return null;
            }
            boolean hadTarget = target.isFile();
            if (hadTarget && !target.renameTo(backup)) {
                staged.delete();
                android.util.Log.e("TvHome", "Cannot stage existing Default wallpaper for replacement");
                return null;
            }
            if (!staged.renameTo(target)) {
                staged.delete();
                if (hadTarget) backup.renameTo(target);
                android.util.Log.e("TvHome", "Cannot finalize bundled Default wallpaper asset");
                return null;
            }
            if (backup.exists() && !backup.delete()) {
                android.util.Log.w("TvHome", "Could not remove previous Default wallpaper backup");
            }
            return target;
        } catch (Exception e) {
            android.util.Log.e("TvHome", "Bundled Default wallpaper unavailable", e);
            staged.delete();
            // Do not display an unverified cache: it may contain an obsolete wallpaper.
            return null;
        }
    }

    void switchWallpaperCategory(String category) {
        getSharedPreferences("wallpaper_prefs", MODE_PRIVATE).edit().putString("active_category", category).apply();
        String displayLabel = wallpaperCollectionName(category);
        TvFeedback.show(this, getString(R.string.wallpaper_category_selected, displayLabel), Toast.LENGTH_SHORT);
        if ("Default".equalsIgnoreCase(category)) {
            placesMode = false;
            // Keep the existing hero shelf state while the bundled image is re-applied.
            // setPlace() will update it when the metadata changes; hiding it here first
            // can leave the shelf invisible when Default is selected again with the same title.
            List<File> bundled = getBundledDefaultWallpapers();
            if (!bundled.isEmpty()) {
                wallpapers = bundled;
                getSharedPreferences("wallpaper", MODE_PRIVATE).edit().putInt("index", -1).apply();
                showNextWallpaper(true);
            } else {
                // Do not leave the previous category visible or fall back to a stale image.
                root.setBackgroundColor(android.graphics.Color.BLACK);
                if (wallView != null) {
                    wallView.setImageDrawable(null);
                    wallView.setBackgroundColor(android.graphics.Color.BLACK);
                }
                TvFeedback.show(this, R.string.default_wallpaper_missing, Toast.LENGTH_LONG);
            }
            handler.removeCallbacks(wallTick);
            return;
        }
        if ("Minimalist".equalsIgnoreCase(category)) {
            root.setBackgroundColor(android.graphics.Color.BLACK);
            if (wallView != null) {
                wallView.setImageDrawable(null);
                wallView.setBackgroundColor(android.graphics.Color.BLACK);
            }
        }

        if ("Custom".equalsIgnoreCase(category)) {
            placesMode = false;
            if (heroShelf != null) {
                heroShelf.animate().cancel();
                heroShelf.setAlpha(0f);
                heroShelf.setVisibility(View.GONE);
            }
            File customDir = new File(getFilesDir(), "custom_wallpapers");
            File[] files = customDir.listFiles((dir, name) -> UploadFilePolicy.isSafeStoredImageName(name));
            if (files != null && files.length > 0) {
                Arrays.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
                wallpapers = new ArrayList<>(Arrays.asList(files));
                getSharedPreferences("wallpaper", MODE_PRIVATE).edit().putInt("index", -1).apply();
                showNextWallpaper(true);
                startWallpaperRotation();
                return;
            }
        } else {
            placesMode = false;
            if (heroShelf != null) {
                if (isWallpaperDescEnabled()) {
                    heroShelf.setVisibility(View.VISIBLE);
                } else {
                    heroShelf.setVisibility(View.GONE);
                    heroShelf.setAlpha(0f);
                }
            }
        }

        List<File> matching = OnlineWallpapers.listByCategory(this, category);
        if (!matching.isEmpty()) {
            wallpapers = matching;
            showNextWallpaper(true);
            startWallpaperRotation();
        } else {
            TvFeedback.show(this, getString(R.string.wallpaper_download_started, displayLabel), Toast.LENGTH_SHORT);
            new Thread(() -> {
                boolean downloaded;
                try {
                    downloaded = OnlineWallpapers.syncCategory(getApplicationContext(), category);
                } catch (Exception e) {
                    downloaded = false;
                }
                final boolean syncSucceeded = downloaded;
                handler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    List<File> fresh = OnlineWallpapers.listByCategory(MainActivity.this, category);
                    if (!fresh.isEmpty()) {
                        wallpapers = fresh;
                        showNextWallpaper(true);
                        startWallpaperRotation();
                    }
                    if (syncSucceeded && !fresh.isEmpty()) {
                        TvFeedback.show(MainActivity.this,
                                getString(R.string.wallpaper_download_complete, displayLabel, fresh.size()),
                                Toast.LENGTH_LONG);
                    } else {
                        TvFeedback.show(MainActivity.this,
                                getString(R.string.wallpaper_download_failed, displayLabel),
                                Toast.LENGTH_LONG);
                    }
                });
            }, "wall-cat-sync").start();
        }
    }

    void showInfoActionsDialog() {
        SoundEffects.playSelect();
        Location.Zone zone = Location.chosen(this);
        HomeWeather.Line weather = HomeWeather.last(this);
        String weatherNow = weather == null || weather.weather.isEmpty() ? getString(R.string.weather_data_unavailable)
                : weather.weather + (weather.aqi.isEmpty() ? "" : " • " + weather.aqi);
        SettingsSheet sheet = new SettingsSheet(this, R.drawable.ic_info, getString(R.string.info_actions_title_card),
                getString(R.string.info_actions_summary_card));
        sheet.facts(getString(R.string.info_actions_title_card), new String[][]{
                {getString(R.string.info_location_label), zone == null || zone.town == null
                        ? getString(R.string.info_location_missing) : zone.town},
                {getString(R.string.info_weather_label), weatherNow},
                {getString(R.string.info_prayer_label), PrayerTimes.getNextPrayerSummary(this)}});
        LinearLayout first = sheet.row("info.weather", R.drawable.ic_weather_cloud, getString(R.string.info_weather_title),
                getString(R.string.info_weather_summary), null,
                () -> startActivity(new Intent(this, WeatherActivity.class)));
        sheet.row("info.prayer", R.drawable.ic_book, getString(R.string.info_prayer_title),
                getString(R.string.info_prayer_summary), null, this::showPrayerAndAyahDialog);
        sheet.row("info.tips", R.drawable.ic_remote, getString(R.string.info_tips_title),
                getString(R.string.info_tips_summary), null, this::showTvTipsDialog);
        sheet.focus(first);
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }

    private void showTvTipsDialog() {
        SettingsSheet sheet = new SettingsSheet(this, R.drawable.ic_remote, getString(R.string.info_tips_title),
                getString(R.string.info_tips_summary));
        int[][] tips = {{R.string.tip_home_hold, R.string.tip_home_hold_body}, {R.string.tip_home, R.string.tip_home_body},
                {R.string.tip_move, R.string.tip_move_body}, {R.string.tip_settings, R.string.tip_settings_body}};
        for (int[] tip : tips) {
            sheet.facts(getString(tip[0]), new String[][]{{getString(tip[0]), getString(tip[1])}});
        }
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }

    private void showPrayerAndAyahDialog() {
        Location.Zone zone = Location.chosen(this);
        WeeklyAyah.Ayah ayah = WeeklyAyah.last(this);
        SettingsSheet sheet = new SettingsSheet(this, R.drawable.ic_book, getString(R.string.info_prayer_title),
                getString(R.string.info_prayer_summary));
        sheet.facts(getString(R.string.info_prayer_title), new String[][]{
                {getString(R.string.info_location_label), zone == null || zone.town == null
                        ? getString(R.string.info_location_missing) : zone.town},
                {getString(R.string.info_hijri_label), PrayerTimes.getHijriDate(this)},
                {getString(R.string.info_prayer_label), PrayerTimes.getNextPrayerSummary(this)}});
        if (ayah == null || ayah.arabic == null || ayah.arabic.trim().isEmpty()) {
            sheet.note(getString(R.string.no_daily_ayah));
            sheet.show(SettingsSheet.LIST_WIDTH_DP);
            return;
        }
        LinearLayout verse = SettingsRows.buildRow(this, density, getResources().getFont(R.font.inter), null,
                getString(R.string.info_prayer_title), null, null);
        verse.removeAllViews();
        verse.setOrientation(LinearLayout.VERTICAL);
        verse.setClickable(false);
        TextView arabic = new TextView(this);
        arabic.setText(ayah.arabic.trim());
        arabic.setTextColor(TvUiTokens.TEXT_PRIMARY);
        arabic.setTextSize(TypedValue.COMPLEX_UNIT_SP, 25f);
        arabic.setTypeface(getResources().getFont(R.font.amiri_quran));
        arabic.setTextDirection(View.TEXT_DIRECTION_RTL);
        arabic.setGravity(Gravity.RIGHT);
        arabic.setLineSpacing(Math.round(5 * density), 1.12f);
        verse.addView(arabic, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        String translated = ayah.translation(AppLanguage.getLanguage(this));
        for (String words : new String[]{translated == null ? "" : translated.trim(), ayah.reference}) {
            if (words == null || words.isEmpty()) continue;
            TextView line = new TextView(this);
            line.setText(words);
            line.setTextColor(words.equals(ayah.reference) ? TvUiTokens.ACCENT_SECTION : TvUiTokens.TEXT_PRIMARY);
            line.setTextSize(TvUiTokens.SETTINGS_VALUE_SP);
            line.setTypeface(getResources().getFont(R.font.inter));
            line.setLineSpacing(0, 1.2f);
            line.setTextDirection(View.TEXT_DIRECTION_LTR);
            line.setPadding(0, Math.round(10 * density), 0, 0);
            verse.addView(line, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        sheet.view(verse);
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }

    /**
     * Settings → Umum → Cadangan & pulihkan: a QR to a page on the phone that saves this TV's settings as a file
     * and puts a saved file back. Behind the parent PIN once it is no longer the default.
     */
    void showSettingsBackupQrDialog() {
        if (isFinishing() || isDestroyed()) return;
        if (ChildModeManager.isDefaultPin(this)) {
            openSettingsBackupQr();
            return;
        }
        ChildModeManager.promptPin(this, getString(R.string.verify_parent_pin_title),
                getString(R.string.backup_pin_subtitle), new ChildModeManager.PinCallback() {
                    @Override public void onSuccess() { openSettingsBackupQr(); }
                    @Override public void onCancelled() { }
                });
    }

    private void openSettingsBackupQr() {
        if (isFinishing() || isDestroyed()) return;
        if (qrUploadDialog != null && qrUploadDialog.isShowing()) qrUploadDialog.dismiss();
        if (uploadServer != null) { uploadServer.stop(); uploadServer = null; }
        if (avatarUploadServer != null) { avatarUploadServer.stop(); avatarUploadServer = null; }
        if (settingsBackupServer != null) { settingsBackupServer.stop(); settingsBackupServer = null; }
        String ip = LocalNetworkAddress.getActiveLanIpv4(this);
        if (ip == null || "127.0.0.1".equals(ip)) {
            TvFeedback.show(this, R.string.tv_network_required, Toast.LENGTH_LONG);
            return;
        }
        settingsBackupServer = new SettingsBackupServer(this, getAppVersionName(), settings -> runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            if (qrStatusText != null) {
                qrStatusText.setText(R.string.backup_restored_tv);
                qrStatusText.setTextColor(0xFF4ADE80);
            }
            TvFeedback.show(this, R.string.backup_restored_tv, Toast.LENGTH_LONG);
            // Every setting is read again from the restored files: start Dempo Home afresh.
            handler.postDelayed(() -> {
                Intent restart = Intent.makeRestartActivityTask(new android.content.ComponentName(this, MainActivity.class));
                startActivity(restart);
                Runtime.getRuntime().exit(0);
            }, 1800);
        }));
        if (!settingsBackupServer.start()) {
            settingsBackupServer = null;
            TvFeedback.show(this, R.string.local_upload_server_start_failed, Toast.LENGTH_LONG);
            return;
        }
        showPhoneUploadQrDialog(getString(R.string.backup_qr_title), getString(R.string.backup_qr_instructions),
                settingsBackupServer.getUrl());
    }

    /** Starts a short-lived, profile-scoped QR upload session for exactly one avatar photo. */
    void showAvatarUploadQrDialog(String profileId, Runnable onUpdated) {
        if (profileId == null || profileId.trim().isEmpty() || isFinishing() || isDestroyed()) return;
        if (qrUploadDialog != null && qrUploadDialog.isShowing()) qrUploadDialog.dismiss();
        if (uploadServer != null) { uploadServer.stop(); uploadServer = null; }
        if (avatarUploadServer != null) { avatarUploadServer.stop(); avatarUploadServer = null; }

        String ip = AvatarUploadServer.getLocalIpAddress(this);
        if (ip == null || "127.0.0.1".equals(ip)) {
            TvFeedback.show(this, R.string.tv_network_required, Toast.LENGTH_LONG);
            return;
        }

        avatarUploadServer = new AvatarUploadServer(this, profileId, file -> {
            if (isFinishing() || isDestroyed()) return false;
            boolean saved = ProfileManager.replaceCustomAvatar(this, profileId, file);
            if (saved) runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                updateTopBarUserIcon();
                if (onUpdated != null) onUpdated.run();
                if (qrStatusText != null) {
                    qrStatusText.setText(R.string.avatar_photo_updated);
                    qrStatusText.setTextColor(0xFF4ADE80);
                }
                if (qrUrlText != null) qrUrlText.setText(R.string.avatar_photo_saved);
                TvFeedback.show(this, R.string.avatar_photo_replaced, Toast.LENGTH_LONG);
            });
            return saved;
        });

        if (!avatarUploadServer.start()) {
            avatarUploadServer = null;
            TvFeedback.show(this, R.string.avatar_server_start_failed, Toast.LENGTH_LONG);
            return;
        }
        showPhoneUploadQrDialog(getString(R.string.avatar_qr_title),
                getString(R.string.avatar_qr_instructions),
                avatarUploadServer.getUrl());
    }

    void showWallpaperUploadQrDialog() {
        if (qrUploadDialog != null && qrUploadDialog.isShowing()) qrUploadDialog.dismiss();
        if (uploadServer != null) {
            uploadServer.stop();
            uploadServer = null;
        }

        String localIp = WallpaperUploadServer.getLocalIpAddress(this);
        if (localIp == null || "127.0.0.1".equals(localIp)) {
            TvFeedback.show(this, R.string.tv_network_required, Toast.LENGTH_LONG);
            return;
        }
        uploadServer = new WallpaperUploadServer(this, 8080, createUploadListener());
        if (!uploadServer.start()) {
            uploadServer = null;
            TvFeedback.show(this, R.string.local_upload_server_start_failed, Toast.LENGTH_LONG);
            return;
        }
        String uploadUrl = "http://" + uploadServer.getBoundIpAddress() + ":" + uploadServer.getPort() + uploadServer.getWallpaperPath();
        showPhoneUploadQrDialog(getString(R.string.wallpaper_qr_title),
                getString(R.string.wallpaper_qr_instructions),
                uploadUrl);
    }

    void showStandbyUploadQrDialog() {
        if (qrUploadDialog != null && qrUploadDialog.isShowing()) qrUploadDialog.dismiss();
        if (uploadServer != null) {
            uploadServer.stop();
            uploadServer = null;
        }

        String localIp = WallpaperUploadServer.getLocalIpAddress(this);
        if (localIp == null || "127.0.0.1".equals(localIp)) {
            TvFeedback.show(this, R.string.tv_network_required, Toast.LENGTH_LONG);
            return;
        }
        WallpaperUploadServer.UploadListener listener = new WallpaperUploadServer.UploadListener() {
            @Override public void onUploaded(File imageFile) {
                // Wallpaper uploads are intentionally not handled by the StandBy endpoint.
            }
            @Override public void onStandbyUploaded(File imageFile) {
                onStandbyPhotoUploaded(imageFile);
            }
        };
        uploadServer = new WallpaperUploadServer(this, 8080, listener, true);
        if (!uploadServer.start()) {
            uploadServer = null;
            TvFeedback.show(this, R.string.local_upload_server_start_failed, Toast.LENGTH_LONG);
            return;
        }
        String uploadUrl = "http://" + uploadServer.getBoundIpAddress() + ":" + uploadServer.getPort() + uploadServer.getStandbyPath();
        showPhoneUploadQrDialog(getString(R.string.standby_qr_title),
                getString(R.string.standby_qr_instructions),
                uploadUrl);
    }

    void showPhoneUploadQrDialog(String titleText, String subtitleText, String uploadUrl) {
        Bitmap qrBmp = QrBitmapUtil.createQrBitmap(uploadUrl, Math.round(260 * density));
        if (qrBmp == null) {
            if (uploadServer != null) {
                uploadServer.stop();
                uploadServer = null;
            }
            if (avatarUploadServer != null) {
                avatarUploadServer.stop();
                avatarUploadServer = null;
            }
            if (settingsBackupServer != null) {
                settingsBackupServer.stop();
                settingsBackupServer = null;
            }
            TvFeedback.show(this, R.string.qr_create_failed, Toast.LENGTH_LONG);
            return;
        }

        SettingsSheet sheet = new SettingsSheet(this, R.drawable.ic_upload, titleText, null);
        Typeface font = getResources().getFont(R.font.inter);
        LinearLayout columns = new LinearLayout(this);
        columns.setGravity(Gravity.CENTER_VERTICAL);

        qrImageView = new ImageView(this);
        qrImageView.setImageBitmap(qrBmp);
        qrImageView.setBackgroundColor(0xFFFFFFFF);
        int quietZone = Math.round(12 * density);
        qrImageView.setPadding(quietZone, quietZone, quietZone, quietZone);
        int qrSize = Math.round(200 * density);
        LinearLayout.LayoutParams qrLp = new LinearLayout.LayoutParams(qrSize, qrSize);
        qrLp.setMarginEnd(Math.round(24 * density));
        columns.addView(qrImageView, qrLp);

        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        TextView steps = qrLine(font, subtitleText, TvUiTokens.SETTINGS_VALUE_SP, TvUiTokens.TEXT_SECONDARY);
        words.addView(steps);
        qrUrlText = qrLine(font, uploadUrl, TvUiTokens.SETTINGS_VALUE_SP, TvUiTokens.TEXT_PRIMARY);
        qrUrlText.setTypeface(font, Typeface.BOLD);
        words.addView(qrUrlText);
        qrStatusText = qrLine(font, getString(R.string.qr_waiting_for_photo),
                TvUiTokens.SETTINGS_VALUE_SP, TvUiTokens.ACCENT_SECTION);
        words.addView(qrStatusText);
        columns.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        sheet.view(columns);
        sheet.primary(getString(R.string.close_label), sheet.dialog::dismiss);

        qrUploadDialog = sheet.dialog;
        qrUploadDialog.setOnDismissListener(dialog -> {
            wallpaperThumbnailGeneration.incrementAndGet();
            if (uploadServer != null) {
                uploadServer.stop();
                uploadServer = null;
            }
            if (avatarUploadServer != null) {
                avatarUploadServer.stop();
                avatarUploadServer = null;
            }
            if (settingsBackupServer != null) {
                settingsBackupServer.stop();
                settingsBackupServer = null;
            }
            qrUploadDialog = null;
            qrImageView = null;
            qrStatusText = null;
            qrUrlText = null;
        });
        sheet.show(560);
    }

    private TextView qrLine(Typeface font, String text, float size, int color) {
        TextView line = new TextView(this);
        line.setText(text);
        line.setTextSize(size);
        line.setTextColor(color);
        line.setTypeface(font, Typeface.NORMAL);
        line.setLineSpacing(0, 1.25f);
        line.setPadding(0, 0, 0, Math.round(14 * density));
        return line;
    }

    private WallpaperUploadServer.UploadListener createUploadListener() {
        return new WallpaperUploadServer.UploadListener() {
            @Override
            public void onUploaded(File imageFile) {
                onCustomWallpaperUploaded(imageFile);
            }

            @Override
            public void onDeleted(File file) {
                onCustomWallpaperDeleted(file);
            }

            @Override
            public void onSelected(File file) {
                onCustomWallpaperSelected(file);
            }

            @Override
            public void onSlideshowMode() {
                onCustomWallpaperSlideshow();
            }

            @Override
            public void onCleared() {
                onCustomWallpaperCleared();
            }

            @Override
            public void onClearFailed() {
                onCustomWallpaperDeleteFailed();
            }
        };
    }

    private void onStandbyPhotoUploaded(File file) {
        runOnUiThread(() -> {
            if (file == null || !StandbyPhotoStore.getUris(this).contains(Uri.fromFile(file))) {
                if (file != null) file.delete();
                if (qrStatusText != null) qrStatusText.setText(R.string.standby_photo_save_failed);
                return;
            }
            standbyPhotoUriShown = "";
            if (screensaverActive) updateNightstandScreensaver();
            int count = StandbyPhotoStore.getPhotoCount(this);
            if (qrStatusText != null) qrStatusText.setText(getString(R.string.standby_photo_saved_count, count));
            if (qrUrlText != null) qrUrlText.setText(getString(R.string.standby_collection_count, count, StandbyPhotoStore.MAX_PHOTO_COUNT));
        });
    }

    private void onCustomWallpaperUploaded(File file) {
        runOnUiThread(() -> {
            SoundEffects.playSelect();
            TvFeedback.show(this, R.string.wallpaper_uploaded_from_phone, Toast.LENGTH_LONG);

            getSharedPreferences("wallpaper_prefs", MODE_PRIVATE).edit()
                    .putString("active_category", "Custom")
                    .putBoolean("custom_single_mode", false)
                    .remove("custom_single_file")
                    .apply();

            placesMode = false;
            if (heroShelf != null) {
                heroShelf.animate().cancel();
                heroShelf.setAlpha(0f);
                heroShelf.setVisibility(View.GONE);
            }
            File customDir = new File(getFilesDir(), "custom_wallpapers");
            File[] files = customDir.listFiles((dir, name) -> UploadFilePolicy.isSafeStoredImageName(name));
            if (files != null && files.length > 0) {
                Arrays.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
                wallpapers = new ArrayList<>(Arrays.asList(files));
            } else {
                wallpapers = Collections.singletonList(file);
            }

            getSharedPreferences("wallpaper", MODE_PRIVATE).edit().putInt("index", -1).apply();
            showNextWallpaper(true);

            if (qrStatusText != null) {
                qrStatusText.setText(R.string.wallpaper_upload_success);
                qrStatusText.setTextColor(0xFF4ADE80);
            }
            if (qrUrlText != null) {
                qrUrlText.setText(R.string.wallpaper_active_file);
                qrUrlText.setTextColor(0xFF4ADE80);
            }
            queueWallpaperThumbnail(file);

            handler.postDelayed(() -> {
                if (qrUploadDialog != null && qrUploadDialog.isShowing()) {
                    qrUploadDialog.dismiss();
                }
            }, 3000);
        });
    }

    private void onCustomWallpaperSelected(File file) {
        runOnUiThread(() -> {
            SoundEffects.playSelect();
            getSharedPreferences("wallpaper_prefs", MODE_PRIVATE).edit()
                    .putString("active_category", "Custom")
                    .putBoolean("custom_single_mode", true)
                    .putString("custom_single_file", file.getName())
                    .apply();

            placesMode = false;
            if (heroShelf != null) {
                heroShelf.animate().cancel();
                heroShelf.setAlpha(0f);
                heroShelf.setVisibility(View.GONE);
            }
            wallpapers = Collections.singletonList(file);
            getSharedPreferences("wallpaper", MODE_PRIVATE).edit().putInt("index", -1).apply();
            showNextWallpaper(true);
            TvFeedback.show(this, getString(R.string.wallpaper_pinned), Toast.LENGTH_SHORT);
        });
    }

    private void onCustomWallpaperSlideshow() {
        runOnUiThread(() -> {
            SoundEffects.playSelect();
            getSharedPreferences("wallpaper_prefs", MODE_PRIVATE).edit()
                    .putString("active_category", "Custom")
                    .putBoolean("custom_single_mode", false)
                    .remove("custom_single_file")
                    .apply();

            placesMode = false;
            if (heroShelf != null) {
                heroShelf.animate().cancel();
                heroShelf.setAlpha(0f);
                heroShelf.setVisibility(View.GONE);
            }

            File customDir = new File(getFilesDir(), "custom_wallpapers");
            File[] files = customDir.listFiles((dir, name) -> UploadFilePolicy.isSafeStoredImageName(name));
            if (files != null && files.length > 0) {
                Arrays.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
                wallpapers = new ArrayList<>(Arrays.asList(files));
                getSharedPreferences("wallpaper", MODE_PRIVATE).edit().putInt("index", -1).apply();
                showNextWallpaper(true);
                startWallpaperRotation();
                TvFeedback.show(this, getString(R.string.wallpaper_shuffle_enabled, files.length), Toast.LENGTH_SHORT);
            } else {
                switchWallpaperCategory("Natural");
            }
        });
    }

    private void onCustomWallpaperDeleted(File file) {
        runOnUiThread(() -> {
            String singleFile = getSharedPreferences("wallpaper_prefs", MODE_PRIVATE).getString("custom_single_file", null);
            if (singleFile != null && singleFile.equals(file.getName())) {
                getSharedPreferences("wallpaper_prefs", MODE_PRIVATE).edit()
                        .putBoolean("custom_single_mode", false)
                        .remove("custom_single_file")
                        .apply();
            }

            File customDir = new File(getFilesDir(), "custom_wallpapers");
            File[] files = customDir.listFiles((dir, name) -> UploadFilePolicy.isSafeStoredImageName(name));
            String activeCat = getSharedPreferences("wallpaper_prefs", MODE_PRIVATE).getString("active_category", "Natural");

            if ("Custom".equalsIgnoreCase(activeCat)) {
                if (files != null && files.length > 0) {
                    Arrays.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
                    wallpapers = new ArrayList<>(Arrays.asList(files));
                    getSharedPreferences("wallpaper", MODE_PRIVATE).edit().putInt("index", -1).apply();
                    showNextWallpaper(true);
                    TvFeedback.show(this, getString(R.string.wallpaper_deleted_remaining, files.length), Toast.LENGTH_SHORT);
                } else {
                    TvFeedback.show(this, R.string.wallpaper_all_deleted_default, Toast.LENGTH_SHORT);
                    switchWallpaperCategory("Natural");
                }
            } else {
                TvFeedback.show(this, R.string.wallpaper_removed_storage, Toast.LENGTH_SHORT);
            }
        });
    }

    /** Reconcile the active custom-wallpaper view when a bulk delete only partly succeeds. */
    private void onCustomWallpaperDeleteFailed() {
        runOnUiThread(() -> {
            android.content.SharedPreferences prefs = getSharedPreferences("wallpaper_prefs", MODE_PRIVATE);
            prefs.edit().putBoolean("custom_single_mode", false).remove("custom_single_file").apply();

            String activeCat = prefs.getString("active_category", "Natural");
            if ("Custom".equalsIgnoreCase(activeCat)) {
                File customDir = new File(getFilesDir(), "custom_wallpapers");
                File[] remaining = customDir.listFiles(
                        (dir, name) -> UploadFilePolicy.isSafeStoredImageName(name));
                if (remaining == null) {
                    switchWallpaperCategory("Natural");
                } else if (remaining.length == 0) {
                    onCustomWallpaperCleared();
                    return;
                } else {
                    Arrays.sort(remaining, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
                    wallpapers = new ArrayList<>(Arrays.asList(remaining));
                    placesMode = false;
                    if (heroShelf != null) {
                        heroShelf.animate().cancel();
                        heroShelf.setAlpha(0f);
                        heroShelf.setVisibility(View.GONE);
                    }
                    getSharedPreferences("wallpaper", MODE_PRIVATE).edit().putInt("index", -1).apply();
                    showNextWallpaper(true);
                }
            }
            TvFeedback.show(this, R.string.wallpaper_delete_failed, Toast.LENGTH_LONG);
        });
    }

    private void onCustomWallpaperCleared() {
        runOnUiThread(() -> {
            getSharedPreferences("wallpaper_prefs", MODE_PRIVATE).edit()
                    .putBoolean("custom_single_mode", false)
                    .remove("custom_single_file")
                    .apply();

            String activeCat = getSharedPreferences("wallpaper_prefs", MODE_PRIVATE).getString("active_category", "Natural");
            if ("Custom".equalsIgnoreCase(activeCat)) {
                switchWallpaperCategory("Natural");
            }
            TvFeedback.show(this, R.string.wallpaper_all_uploaded_deleted, Toast.LENGTH_SHORT);
        });
    }

    void showCustomWallpaperManagerDialog() {
        showCustomWallpaperManagerDialog(true);
    }

    void showCustomWallpaperManagerDialog(boolean returnToQuickControl) {
        File[] files = uploadedWallpapers();
        android.content.SharedPreferences prefs = getSharedPreferences("wallpaper_prefs", MODE_PRIVATE);
        boolean ownActive = "Custom".equalsIgnoreCase(getActiveWallpaperCategory());
        boolean single = prefs.getBoolean("custom_single_mode", false);
        String singleFile = prefs.getString("custom_single_file", "");

        SettingsSheet sheet = new SettingsSheet(this, R.drawable.ic_upload, getString(R.string.wallpaper_manage_title_card),
                files.length == 0 ? getString(R.string.wallpaper_manage_empty)
                        : getString(R.string.photo_count_value, files.length));
        if (returnToQuickControl) sheet.onBack(this::showWallpaperDialog);
        LinearLayout upload = sheet.row("photos.upload", R.drawable.ic_plus, getString(R.string.wallpaper_upload_title),
                getString(R.string.avatar_upload_qr_summary), null, () -> {
                    sheet.dialog.dismiss();
                    showWallpaperUploadQrDialog();
                });
        sheet.focus(upload);
        if (files.length == 0) {
            sheet.show(SettingsSheet.LIST_WIDTH_DP);
            return;
        }
        sheet.choice("photos.slideshow", R.drawable.ic_play, getString(R.string.wallpaper_slideshow_title),
                getString(R.string.wallpaper_slideshow_summary), ownActive && !single, this::onCustomWallpaperSlideshow);
        sheet.row("photos.delete-all", R.drawable.ic_trash, getString(R.string.standby_clear_title), null, null,
                () -> SettingsSheet.question(this, R.drawable.ic_trash, getString(R.string.delete_all_wallpapers_title),
                        getString(R.string.delete_all_wallpapers_message, files.length),
                        getString(R.string.standby_clear_confirm_action), () -> {
                            sheet.dialog.dismiss();
                            deleteAllUploadedWallpapers(files);
                        }).focusCancel().show(SettingsSheet.QUESTION_WIDTH_DP));

        sheet.section(getString(R.string.wallpaper_photos_section));
        SimpleDateFormat taken = new SimpleDateFormat("d MMM yyyy, HH:mm",
                Locale.forLanguageTag(AppLanguage.getLanguage(this)));
        List<ImageView> previews = new ArrayList<>();
        for (File file : files) {
            boolean pinned = ownActive && single && file.getName().equals(singleFile);
            LinearLayout row = sheet.row("photos.file." + file.getName(), 0, taken.format(new Date(file.lastModified())),
                    android.text.format.Formatter.formatFileSize(this, file.length()),
                    pinned ? () -> getString(R.string.wallpaper_pinned_label) : null, () -> {
                        showSingleCustomActionDialog(file, returnToQuickControl, sheet.dialog);
                    });
            ImageView preview = new ImageView(this);
            preview.setScaleType(ImageView.ScaleType.CENTER_CROP);
            preview.setBackgroundColor(TvUiTokens.SURFACE_IDLE);
            LinearLayout.LayoutParams previewLp = new LinearLayout.LayoutParams(
                    Math.round(72 * density), Math.round(41 * density));
            previewLp.setMarginEnd(Math.round(16 * density));
            row.addView(preview, 0, previewLp);
            previews.add(preview);
        }
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
        loadPhotoPreviews(sheet.dialog, files, previews);
    }

    /** Small copies, decoded away from the main thread; the loop ends with the popup. */
    private void loadPhotoPreviews(Dialog owner, File[] files, List<ImageView> previews) {
        int width = Math.round(72 * density);
        new Thread(() -> {
            for (int i = 0; i < files.length && owner.isShowing(); i++) {
                android.graphics.BitmapFactory.Options options = new android.graphics.BitmapFactory.Options();
                options.inJustDecodeBounds = true;
                android.graphics.BitmapFactory.decodeFile(files[i].getPath(), options);
                if (options.outWidth <= 0) continue;
                options.inSampleSize = Math.max(1, Integer.highestOneBit(options.outWidth / width));
                options.inJustDecodeBounds = false;
                Bitmap small = android.graphics.BitmapFactory.decodeFile(files[i].getPath(), options);
                ImageView preview = previews.get(i);
                if (small != null) handler.post(() -> preview.setImageBitmap(small));
            }
        }, "photo-previews").start();
    }

    private void deleteAllUploadedWallpapers(File[] files) {
        boolean allDeleted = true;
        for (File f : files) {
            if (f.exists() && !f.delete()) allDeleted = false;
        }
        if (allDeleted) onCustomWallpaperCleared();
        else onCustomWallpaperDeleteFailed();
    }

    private void showSingleCustomActionDialog(File file, boolean returnToQuickControl, Dialog photos) {
        SettingsSheet sheet = new SettingsSheet(this, R.drawable.ic_wallpaper, getString(R.string.wallpaper_photo_title),
                getString(R.string.wallpaper_photo_summary));
        sheet.row("photo.pin", R.drawable.ic_check, getString(R.string.wallpaper_pin_title),
                getString(R.string.wallpaper_pin_summary), null, () -> {
                    sheet.dialog.dismiss();
                    photos.dismiss();
                    onCustomWallpaperSelected(file);
                });
        sheet.row("photo.delete", R.drawable.ic_trash, getString(R.string.wallpaper_delete_title), null, null,
                () -> SettingsSheet.question(this, R.drawable.ic_trash, getString(R.string.wallpaper_delete_title),
                        getString(R.string.wallpaper_delete_question), getString(R.string.delete_action), () -> {
                            sheet.dialog.dismiss();
                            photos.dismiss();
                            deleteUploadedWallpaper(file);
                            showCustomWallpaperManagerDialog(returnToQuickControl);
                        }).focusCancel().show(SettingsSheet.QUESTION_WIDTH_DP));
        sheet.row("photo.keep-only", R.drawable.ic_clean, getString(R.string.wallpaper_keep_title),
                getString(R.string.wallpaper_keep_summary), null,
                () -> SettingsSheet.question(this, R.drawable.ic_clean, getString(R.string.wallpaper_keep_title),
                        getString(R.string.wallpaper_keep_question), getString(R.string.delete_action), () -> {
                            sheet.dialog.dismiss();
                            photos.dismiss();
                            keepOnlyUploadedWallpaper(file);
                        }).focusCancel().show(SettingsSheet.QUESTION_WIDTH_DP));
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }

    private void deleteUploadedWallpaper(File file) {
        if (!file.exists() || file.delete()) {
            onCustomWallpaperDeleted(file);
        } else {
            TvFeedback.show(this, R.string.wallpaper_delete_failed, Toast.LENGTH_LONG);
        }
    }

    private void keepOnlyUploadedWallpaper(File file) {
        boolean allDeleted = true;
        for (File f : uploadedWallpapers()) {
            if (!f.getName().equals(file.getName()) && f.exists() && !f.delete()) allDeleted = false;
        }
        onCustomWallpaperSelected(file);
        TvFeedback.show(this, allDeleted
                ? R.string.wallpaper_other_deleted : R.string.wallpaper_delete_failed, Toast.LENGTH_LONG);
    }

    private void showPrayerZoneDialog() {
        startActivity(new Intent(this, LocationActivity.class));
    }

    private void applyStandbyPanelPreferences() {
        if (screensaverView == null) return;
        View content = screensaverView.findViewById(R.id.nightstandContent);
        if (content == null) return;
        android.content.SharedPreferences prefs = getSharedPreferences("standby_prefs", MODE_PRIVATE);
        String widgetLayout = prefs.getString("widget_layout", StandbyWidgetLayoutController.DEFAULT_SHAPE);
        if (content.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) content.getLayoutParams();
            lp.gravity = Gravity.TOP | Gravity.START;
            lp.leftMargin = 0;
            lp.topMargin = 0;
            lp.rightMargin = 0;
            lp.bottomMargin = 0;
            content.setLayoutParams(lp);
        }
        // The layout controller changes only the widget composition. The same live TextViews
        // remain bound to PrayerTimes and WeatherAirQuality; Compact restores the original tree.
        StandbyWidgetLayoutController.apply(this, (LinearLayout) content, density, widgetLayout);
        // Where it was saved, or where its shape belongs (Linear low in the middle, Column at the right).
        if (content.getParent() != null) {
            StandbyWidgetLayoutController.placeSettled(content, prefs, widgetLayout, density);
        }
    }

    void showStandbyPreviewWindow() {
        if (isFinishing() || isDestroyed()) return;
        if (!screensaverActive) showNightstandScreensaver();
        if (screensaverView == null || !(screensaverView.getParent() instanceof ViewGroup)) return;
        StandbyPreviewWindow.show(this, screensaverView, this::dismissScreensaver);
    }

    void showStandbyWidgetEditor() {
        if (isFinishing() || isDestroyed()) return;
        if (!screensaverActive) showNightstandScreensaver();
        if (screensaverView == null) return;
        View content = screensaverView.findViewById(R.id.nightstandContent);
        if (content == null) return;
        StandbyWidgetEditor.show(this, (FrameLayout) screensaverView, content, density,
                () -> applyStandbyPanelPreferences(), this::dismissScreensaver);
    }

    /** Refreshes only the manually opened in-launcher nightstand; Android owns idle transitions. */
    private void refreshManualNightstand() {
        if (screensaverActive && screensaverView != null && !isFinishing() && !isDestroyed()) {
            updateNightstandScreensaver();
        }
    }

    void showNightstandScreensaver() {
        if (screensaverActive || isFinishing() || isDestroyed()) return;
        if (wallpaperFullscreen) {
            setWallpaperFullscreen(false);
        }
        screensaverActive = true;
        if (standbyCoordinator != null) standbyCoordinator.onManualStandbyStarted();
        updateHomeTabIndicator();
        if (screensaverView == null) {
            screensaverView = getLayoutInflater().inflate(R.layout.view_nightstand, root, false);
            screensaverView.setFocusable(true);
            screensaverView.setFocusableInTouchMode(true);
            screensaverView.setOnClickListener(v -> dismissScreensaver());
            screensaverView.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() != KeyEvent.ACTION_DOWN) return true;
                if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT
                        || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
                        || keyCode == KeyEvent.KEYCODE_DPAD_UP
                        || keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                    dismissScreensaver();
                    return true;
                }
                if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE) {
                    dismissScreensaver();
                    return true;
                }
                return false;
            });
            root.addView(screensaverView, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }

        applyStandbyPanelPreferences();
        updateNightstandScreensaver();
        handler.removeCallbacks(standbyPhotoTick);
        handler.postDelayed(standbyPhotoTick, StandbyPhotoStore.ROTATION_INTERVAL_MS);

        screensaverView.setVisibility(View.VISIBLE);
        screensaverView.setAlpha(0f);
        screensaverView.animate().alpha(1f).setDuration(500).start();
        screensaverView.requestFocus();
        android.util.Log.i("TvHome", "Nightstand screensaver activated");
    }

    private void updateNightstandScreensaver() {
        if (screensaverView == null) return;
        updateNightstandPhoto();
        TextView hijri = screensaverView.findViewById(R.id.nightstandHijri);
        if (hijri != null) hijri.setText("🌙 " + PrayerTimes.getHijriDate());

        TextView prayer = screensaverView.findViewById(R.id.nightstandPrayer);
        if (prayer != null) prayer.setText("🕌 " + PrayerTimes.getNextPrayerSummary(this));

        // Preserve the persisted widget position. Refreshing clock/prayer metrics must
        // never force the dashboard back to the origin or interrupt an active editor.

        // iPhone StandBy Wind Down Mode: 10:00 PM (22:00) to 6:00 AM (06:00) -> Red Monochrome
        java.util.Calendar cal = PrayerTimes.calendar(this);
        int hour = cal.get(java.util.Calendar.HOUR_OF_DAY);
        boolean isNightMode = (hour >= 22 || hour < 6);
        StandbyDashboardBinder.updateMetrics(this, screensaverView, isNightMode);

        TextView clock = screensaverView.findViewById(R.id.nightstandClock);
        TextView ampm = screensaverView.findViewById(R.id.nightstandAmPm);
        TextView date = screensaverView.findViewById(R.id.nightstandDate);
        TextView hint = screensaverView.findViewById(R.id.nightstandHint);

        if (isNightMode) {
            int red = 0xFFFF453A;
            if (clock != null) clock.setTextColor(red);
            if (ampm != null) ampm.setTextColor(0xCCFF453A);
            if (date != null) date.setTextColor(0xE6FF453A);
            if (hijri != null) hijri.setTextColor(0xE6FF453A);
            if (prayer != null) {
                prayer.setTextColor(red);
                android.graphics.drawable.GradientDrawable redPill = new android.graphics.drawable.GradientDrawable();
                redPill.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
                redPill.setColor(0x26FF453A);
                redPill.setStroke((int) (1 * density), 0x59FF453A);
                redPill.setCornerRadius(21 * density);
                prayer.setBackground(redPill);
            }
            if (hint != null) hint.setTextColor(0x55FF453A);
        } else {
            if (clock != null) clock.setTextColor(0xFF172334);
            if (ampm != null) ampm.setTextColor(0xCC475569);
            if (date != null) date.setTextColor(0xFF475569);
            if (hijri != null) hijri.setTextColor(TvUiTokens.TEXT_SECONDARY);
            if (prayer != null) {
                prayer.setTextColor(0xFF172334);
                prayer.setBackgroundResource(R.drawable.bg_standby_metric);
            }
            if (hint != null) hint.setTextColor(0x66475569);
        }
        String widgetLayout = getSharedPreferences("standby_prefs", MODE_PRIVATE)
                .getString("widget_layout", StandbyWidgetLayoutController.DEFAULT_SHAPE);
        StandbyWidgetLayoutController.refreshPalette(screensaverView, widgetLayout, density);
    }

    private void updateNightstandPhoto() {
        if (screensaverView == null) return;
        ImageView photo = screensaverView.findViewById(R.id.nightstandPhoto);
        View scrim = screensaverView.findViewById(R.id.nightstandPhotoScrim);
        if (photo == null || scrim == null) return;

        List<Uri> uris = StandbyPhotoStore.getUris(this);
        if (!StandbyPhotoStore.isPhotoMode(this) || uris.isEmpty()) {
            photo.setImageDrawable(null);
            photo.setVisibility(View.GONE);
            scrim.setVisibility(View.GONE);
            standbyPhotoUriShown = "";
            return;
        }

        int index = StandbyPhotoStore.getCurrentPhotoIndex(uris.size());
        if (index < 0 || index >= uris.size()) return;
        Uri uri = uris.get(index);
        photo.setVisibility(View.VISIBLE);
        scrim.setVisibility(View.VISIBLE);
        final String requestedUri = uri.toString();
        boolean imageMissing = photo.getDrawable() == null;
        if (!requestedUri.equals(standbyPhotoUriShown)) {
            standbyPhotoUriShown = requestedUri;
            photo.setImageDrawable(null);
            imageMissing = true;
        }
        if (imageMissing && !requestedUri.equals(standbyPhotoUriLoading)) {
            standbyPhotoUriLoading = requestedUri;
            StandbyPhotoStore.loadBitmapAsync(this, uri, bitmap -> {
                if (requestedUri.equals(standbyPhotoUriLoading)) standbyPhotoUriLoading = "";
                // The editor/preview may be dismissed while decoding. Keep the successfully
                // decoded image on the retained standby view so the next opening is not blank.
                boolean stillCurrent = screensaverView != null
                        && photo.getParent() != null
                        && StandbyPhotoStore.isPhotoMode(this)
                        && requestedUri.equals(standbyPhotoUriShown);
                if (bitmap == null) {
                    if (stillCurrent) {
                        standbyPhotoUriShown = "";
                        photo.setImageDrawable(null);
                        photo.setVisibility(View.GONE);
                        scrim.setVisibility(View.GONE);
                        android.util.Log.w("TvHome.StandBy", "Skipping unreadable StandBy photo: " + uri);
                    }
                    return;
                }
                if (!stillCurrent) {
                    bitmap.recycle();
                    return;
                }
                photo.setImageBitmap(bitmap);
                photo.setVisibility(View.VISIBLE);
                scrim.setVisibility(View.VISIBLE);
            });
        }
    }

    private void dismissScreensaver() {
        if (!screensaverActive || screensaverView == null) return;
        screensaverActive = false;
        if (standbyCoordinator != null) standbyCoordinator.onManualStandbyDismissed();
        updateHomeTabIndicator();
        handler.removeCallbacks(standbyPhotoTick);
        screensaverView.animate().alpha(0f).setDuration(350).withEndAction(() -> {
            if (!screensaverActive && screensaverView != null) {
                screensaverView.setVisibility(View.GONE);
            }
        }).start();
        android.util.Log.i("TvHome", "Nightstand screensaver dismissed");
    }

    /**
     * China-market MIUI TV firmware answers no standard Settings intents at all; open Xiaomi's own
     * settings app (com.xiaomi.mitv.settings) there, so the Settings and Wi-Fi pills keep working.
     * On firmware with a standard settings handler the behaviour is unchanged.
     */
    Intent systemIntent(String standardAction) {
        Intent i = new Intent(standardAction);
        if (i.resolveActivity(getPackageManager()) != null) return i;
        i = new Intent(standardAction).setComponent(new ComponentName(
                "com.xiaomi.mitv.settings", "com.xiaomi.mitv.settings.entry.MainActivity"));
        if (i.resolveActivity(getPackageManager()) != null) return i;
        return new Intent(standardAction);   // nothing found: let open() show the can't-open toast
    }

    /** Hides the Inputs pill when it would have nothing to list: streaming boxes have no HDMI-in, AV or tuner. */
    private void updateInputsButton() {
        boolean any = liveTvIntent() != null || !sourcePanelService.isEmpty();
        TvInputManager tim = (TvInputManager) getSystemService(TV_INPUT_SERVICE);
        if (!any && tim != null) {
            for (TvInputInfo info : tim.getTvInputList()) {
                if (info.isPassthroughInput()) {
                    any = true;
                    break;
                }
            }
        }
        // The header keeps the same shape on every TV: Inputs open from Quick Settings (under Settings) and from
        // the remote's Input key, never from a header pill that would squeeze the navigation.
        hasInputs = any;
        btnInputs.setVisibility(View.GONE);
        View divider = findViewById(R.id.headerInputsDivider);
        if (divider != null) divider.setVisibility(View.GONE);
    }

    /** Whether this TV has HDMI, AV or a tuner to choose from. */
    private boolean hasInputs;

    /** The Live TV app's launch intent: its leanback entry point, or the configured action if it has none. */
    private Intent liveTvIntent() {
        if (liveTvPkg.isEmpty()) return null;
        Intent i = getPackageManager().getLeanbackLaunchIntentForPackage(liveTvPkg);
        if (i != null || liveTvAction.isEmpty()) return i;
        Intent byAction = new Intent(liveTvAction).setPackage(liveTvPkg);
        return getPackageManager().resolveActivity(byAction, 0) != null ? byAction : null;
    }

    /** The TV's own source-selection panel, for TVs that have no TvInputManager (TCL Android TV 9). */
    private void openSourcePanel() {
        Intent i = new Intent(sourcePanelAction);
        ComponentName c = ComponentName.unflattenFromString(sourcePanelService);
        if (c != null) i.setComponent(c);
        try {
            startService(i);
        } catch (Exception e) {
            TvFeedback.show(this, R.string.not_available, Toast.LENGTH_SHORT);
        }
    }

    private void openSystemSettings(Intent intent) {
        SystemSettingsAccess.open(this, intent);
    }

    private void open(Intent i) {
        tryOpen(i);
    }

    private boolean tryOpen(Intent i) {
        SoundEffects.playSelect();
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(i);
            return true;
        } catch (ActivityNotFoundException e) {
            TvFeedback.show(this, R.string.not_available, Toast.LENGTH_SHORT);
            return false;
        }
    }

    /** Switches to a passthrough input (HDMI, AV). The standard way is ACTION_VIEW on its channel URI,
     *  which the Live TV app handles; where nothing takes that, the configured `input_action` is sent
     *  with the same URI instead (XGIMI's HDMI player only answers com.xgimi.action.hdmiPlayer). */
    private void openInput(String inputId) {
        Uri uri = TvContract.buildChannelUriForPassthroughInput(inputId);
        Intent view = new Intent(Intent.ACTION_VIEW).setDataAndType(uri, "vnd.android.cursor.item/channel")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(view);
            return;
        } catch (ActivityNotFoundException e) {
            if (inputAction.isEmpty()) {
                TvFeedback.show(this, R.string.not_available, Toast.LENGTH_SHORT);
                return;
            }
        }
        open(new Intent(inputAction).setDataAndType(uri, "vnd.android.cursor.item/channel"));
    }

    /** The glass menu while one is open (Inputs, or an app's), and what it opened from. */
    View openMenu;
    View menuAnchor;
    Runnable menuReturnAction;
    private final int[] menuAt = new int[2], menuGliderAt = new int[2];

    /**
     * Menu under the Inputs pill: HDMI ports (with connection state), AV and Live TV. It is drawn in
     * Home's own window rather than a popup window of its own: a new window takes about a quarter of
     * a second to reach the screen on this TV, so the selection could not glide out of the pill into
     * it. Here Home's own focus shape glides from the pill to the first row, the way it glides into
     * the dock's tray, and the menu's glass paints it over itself.
     */
    void showInputs() {
        if (openMenu != null) return;
        SoundEffects.playSelect();
        View anchor = btnInputs;
        if (anchor == null || !anchor.isShown() || anchor.getWidth() == 0 || anchor.getHeight() == 0) {
            // Streaming sticks may expose no local TV inputs, so the header Input pill is hidden.
            // Keep the Quick Settings tile and remote shortcut useful by anchoring to Settings.
            View settingsAnchor = findViewById(R.id.btnSettings);
            if (settingsAnchor != null && settingsAnchor.isShown()
                    && settingsAnchor.getWidth() > 0 && settingsAnchor.getHeight() > 0) {
                anchor = settingsAnchor;
            } else {
                anchor = findViewById(R.id.btnHome);
            }
        }
        if (anchor == null || !anchor.isShown()) {
            TvFeedback.show(this, R.string.not_available, Toast.LENGTH_SHORT);
            return;
        }
        // The rows are gathered first, then shown as the home popups are: Quick Settings' glass and cursor.
        LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        AlertDialog[] inputsDialog = new AlertDialog[1];
        Runnable close = () -> {
            if (inputsDialog[0] != null) inputsDialog[0].dismiss();
        };
        TvInputManager tim = (TvInputManager) getSystemService(TV_INPUT_SERVICE);
        boolean sawNonHdmi = false;
        String tunerId = null;
        boolean tunerIsHw = false;
        if (tim != null) {
            List<TvInputInfo> inputs = new ArrayList<>(tim.getTvInputList());
            // HDMI ports first in port order, then AV and the rest.
            Collections.sort(inputs, (a, b) -> {
                boolean ha = a.getType() == TvInputInfo.TYPE_HDMI, hb = b.getType() == TvInputInfo.TYPE_HDMI;
                if (ha != hb) return ha ? -1 : 1;
                return String.valueOf(a.loadLabel(this)).compareToIgnoreCase(String.valueOf(b.loadLabel(this)));
            });
            // Some TVs (Sony) report every HDMI port as connected whether or not anything is plugged in,
            // so drop the HDMI status then. A TV with every port really in use loses it too.
            int hdmiPorts = 0, hdmiConnected = 0;
            for (TvInputInfo info : inputs) {
                if (!info.isPassthroughInput() || info.getType() != TvInputInfo.TYPE_HDMI) continue;
                hdmiPorts++;
                if (tim.getInputState(info.getId()) == TvInputManager.INPUT_STATE_CONNECTED) hdmiConnected++;
            }
            boolean hdmiStateBogus = hdmiPorts > 1 && hdmiConnected == hdmiPorts;
            for (TvInputInfo info : inputs) {
                if (info.getType() == TvInputInfo.TYPE_TUNER
                        && (info.getServiceInfo().applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) != 0) {
                    // Prefer a hardware tuner: the framework names those ".../HW<n>". System apps such as
                    // AirPlay also register software inputs of type TUNER and may sort first (seen on TCL G05).
                    boolean hw = info.getId().matches(".*/HW\\d+$");
                    if (tunerId == null || (hw && !tunerIsHw) || (hw == tunerIsHw && info.getId().compareTo(tunerId) < 0)) {
                        tunerId = info.getId();
                        tunerIsHw = hw;
                    }
                }
                if (!info.isPassthroughInput()) continue;
                CharSequence l = info.loadLabel(this);
                String label = l == null ? info.getId() : l.toString();
                boolean hdmi = info.getType() == TvInputInfo.TYPE_HDMI;
                if (hdmi && !label.toUpperCase(Locale.ROOT).contains("HDMI")) label = "HDMI " + label;
                final String id = info.getId();
                int state = hdmi && hdmiStateBogus ? -1 : tim.getInputState(id);
                if (!hdmi && rows.getChildCount() > 0 && !sawNonHdmi) addSeparator(rows);
                if (!hdmi) sawNonHdmi = true;
                addInputRow(rows, close, hdmi ? R.drawable.ic_hdmi : R.drawable.ic_av, label, state,
                        () -> openInput(id));
            }
        }
        // Use the TV platform's source chooser only when this device actually declares a handler.
        // A Mi TV Stick may not expose TV inputs at all; its HDMI ports belong to the external TV.
        if (rows.getChildCount() == 0 && !sourcePanelService.isEmpty()) {
            addInputRow(rows, close, R.drawable.ic_input, getString(R.string.inputs), -1, this::openSourcePanel);
        }
        if (rows.getChildCount() == 0) {
            Intent systemInputPicker = new Intent("com.android.tv.action.VIEW_INPUTS");
            if (getPackageManager().resolveActivity(systemInputPicker, 0) != null) {
                addInputRow(rows, close, R.drawable.ic_input,
                        getString(R.string.input_system_picker_title), -1,
                        () -> open(systemInputPicker));
            }
        }
        Intent liveTv = liveTvIntent();
        if (liveTv != null && tunerId != null) {
            liveTv = new Intent(Intent.ACTION_VIEW)
                    .setDataAndType(TvContract.buildChannelUriForPassthroughInput(tunerId), "vnd.android.cursor.item/channel")
                    .setPackage(liveTvPkg);
        }
        if (liveTv != null && config.showLiveTv) {
            if (rows.getChildCount() > 0) addSeparator(rows);
            final Intent liveTvIntent = liveTv;
            addInputRow(rows, close, R.drawable.ic_livetv, getString(R.string.live_tv), -1, () -> open(liveTvIntent));
        }
        if (rows.getChildCount() == 0) {
            // The Stick is an HDMI playback source; HDMI 1/2 ports are owned by the external TV.
            // Offer actual TV settings and honest guidance instead of fabricating source entries.
            addInputRow(rows, close, R.drawable.ic_tv_display,
                    getString(R.string.input_hdmi_cec_settings_title), -1,
                    () -> openSystemSettings(systemIntent(Settings.ACTION_SETTINGS)));
            addInputRow(rows, close, R.drawable.ic_input,
                    getString(R.string.input_external_tv_title), -1,
                    () -> TvFeedback.show(this, R.string.input_external_tv_hint, Toast.LENGTH_LONG));
        }

        inputsDialog[0] = showInputsPopup(rows, anchor.getId());
    }

    /** The Inputs rows as capsules under {@code anchorId}, each with its icon and, when known, its state. */
    private AlertDialog showInputsPopup(LinearLayout rows, int anchorId) {
        LinearLayout panel = HomePopupStyle.panel(this, "inputs.popup");
        panel.setMinimumWidth(Math.round(240 * density));
        HomePopupStyle.title(this, panel, R.drawable.ic_input, getString(R.string.inputs));
        List<View> controls = new ArrayList<>();
        boolean gap = false;
        for (int i = 0; i < rows.getChildCount(); i++) {
            View row = rows.getChildAt(i);
            if (!row.isFocusable()) {  // a separator: a little more room before the next group
                gap = true;
                continue;
            }
            Object icon = row.getTag(R.id.icon);
            TextView status = row.findViewById(R.id.status);
            CharSequence state = status != null && status.getVisibility() == View.VISIBLE ? status.getText() : null;
            LinearLayout capsule = HomePopupStyle.capsule(this, "inputs.row." + i, icon instanceof Integer ? (Integer) icon : 0,
                    ((TextView) row.findViewById(R.id.title)).getText(), state);
            capsule.setOnClickListener(v -> {
                SoundEffects.playSelect();
                row.performClick();
            });
            LinearLayout.LayoutParams lp = HomePopupStyle.below(density);
            if (gap) lp.topMargin = Math.round(10 * density);
            gap = false;
            panel.addView(capsule, lp);
            controls.add(capsule);
        }
        return HomePopupStyle.show(this, panel, controls.toArray(new View[0]),
                controls.isEmpty() ? null : controls.get(0), null, anchorId);
    }

    /**
     * Shows a glass menu in Home's own window, under {@code anchor} or, with {@code above}, over it:
     * Home's focus shape glides from the anchor to the first row, the menu's glass paints it over
     * itself, and the glass and rows fade in around it. Up from the first row (Down from the last when
     * the menu is above), or Back, closes it and the shape glides back to the anchor.
     */
    private void showMenu(FrameLayout panel, LinearLayout rows, View anchor, int width, boolean above) {
        menuReturnAction = null;
        GlassDrawable glass = new GlassDrawable(panel, 20 * density, density, glider, 0.5f, true);
        panel.setBackground(glass);
        Backdrop.watch(panel);
        glider.addCompanion(panel);
        anchor.getLocationInWindow(menuAt);
        root.getLocationInWindow(menuGliderAt);

        int safeX = TvResponsiveLayout.safeInsetPx(root.getWidth());
        int safeY = TvResponsiveLayout.safeInsetPx(root.getHeight());
        width = Math.max(1, Math.min(width, root.getWidth() - 2 * safeX));
        int gap = (int) (10 * density);
        int anchorTop = menuAt[1] - menuGliderAt[1];
        panel.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.UNSPECIFIED);
        int contentHeight = Math.max(1, panel.getMeasuredHeight());
        int safeHeight = Math.max(1, root.getHeight() - 2 * safeY);
        int anchorBottom = anchorTop + anchor.getHeight();
        int aboveSpace = Math.max(0, anchorTop - gap - safeY);
        int belowSpace = Math.max(0, root.getHeight() - safeY - anchorBottom - gap);
        boolean placeAbove = TvResponsiveLayout.shouldPlacePopupAbove(
                aboveSpace, belowSpace, contentHeight, safeHeight, above);
        int availableHeight = placeAbove ? aboveSpace : belowSpace;
        int height = Math.max(1, Math.min(contentHeight, availableHeight));
        int left = TvResponsiveLayout.popupLeftPx(
                menuAt[0] - menuGliderAt[0], width, root.getWidth());
        int popupTop = placeAbove ? anchorTop - gap - height : anchorBottom + gap;
        popupTop = Math.max(safeY, Math.min(popupTop, root.getHeight() - safeY - height));
        final boolean opensAbove = placeAbove;
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(width, height);
        lp.leftMargin = left;
        lp.topMargin = popupTop;
        root.addView(panel, lp);
        openMenu = panel;
        menuAnchor = anchor;

        View first = null, last = null;
        for (int i = 0; i < rows.getChildCount(); i++) {
            View row = rows.getChildAt(i);
            if (!row.isFocusable()) continue;
            if (first == null) first = row;
            last = row;
            row.setOnFocusChangeListener((v, has) -> {
                if (has) glideToMenuRow(panel, rows, v);
            });
        }
        final View top = first, bottom = last;
        for (int i = 0; i < rows.getChildCount(); i++) {
            View row = rows.getChildAt(i);
            if (!row.isFocusable()) continue;
            row.setOnKeyListener((v, keyCode, event) -> {
                boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
                switch (keyCode) {
                    case KeyEvent.KEYCODE_DPAD_UP:
                        if (v != top) return false;
                        if (down && !opensAbove) closeMenu(true);
                        return true;
                    case KeyEvent.KEYCODE_DPAD_DOWN:
                        if (v != bottom) return false;
                        if (down && opensAbove) closeMenu(true);
                        return true;
                    case KeyEvent.KEYCODE_DPAD_LEFT:
                    case KeyEvent.KEYCODE_DPAD_RIGHT:
                        return true;
                    case KeyEvent.KEYCODE_BACK:
                        if (down) closeMenu(true);
                        return true;
                    default:
                        return false;
                }
            });
        }

        glass.setAlpha(0);
        rows.setAlpha(0f);
        final float slide = (opensAbove ? 8 : -8) * density;
        rows.setTranslationY(slide);
        android.animation.ValueAnimator in = android.animation.ValueAnimator.ofFloat(0f, 1f);
        in.setDuration(reducedMotion ? 120 : 220);
        in.setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f));
        in.addUpdateListener(an -> {
            float f = (float) an.getAnimatedValue();
            glass.setAlpha(Math.round(255 * f));
            rows.setAlpha(f);
            rows.setTranslationY(slide * (1f - f));
        });
        in.start();
        if (top != null) {
            top.requestFocus();
            panel.post(() -> {
                if (openMenu == panel && top.isAttachedToWindow()) top.requestFocus();
            });
        }
    }

    /**
     * Glides Home's focus shape onto a row of the Inputs menu. From layout positions, not on-screen
     * ones: the rows slide into place as the menu opens, and the shape must land where the row ends
     * up, not where it was when focus arrived. The first row takes focus before the menu has been
     * laid out, so then it waits for the layout.
     */
    private void glideToMenuRow(View panel, View rows, View row) {
        SoundEffects.playNav();
        if (!panel.isLaidOut() || row.getHeight() == 0) {
            panel.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                @Override
                public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                    panel.removeOnLayoutChangeListener(this);
                    // Still inside the layout pass here, where the panel does not count as laid
                    // out yet: glide once the pass is over.
                    panel.post(() -> {
                        if (row.hasFocus()) glideToMenuRow(panel, rows, row);
                    });
                }
            });
            return;
        }
        float l = panel.getLeft() + rows.getLeft() + row.getLeft() - glider.getLeft();
        float t = panel.getTop() + rows.getTop() + row.getTop() - glider.getTop();
        gliderOnPill = true;
        glider.setStyle(Glider.DARK);
        glider.moveTo(l, t, l + row.getWidth(), t + row.getHeight(), 13 * density);
    }

    /** Closes the open menu; with {@code toAnchor}, focus and the selection go back to what it opened from. */
    void closeMenu(boolean toAnchor) {
        View panel = openMenu;
        if (panel == null) return;
        SoundEffects.playNav();
        View returnAnchor = menuAnchor;
        Runnable returnAction = toAnchor ? menuReturnAction : null;
        openMenu = null;
        menuAnchor = null;
        menuReturnAction = null;
        if (toAnchor && returnAnchor != null) returnAnchor.requestFocus();
        panel.animate().alpha(0f).setDuration(reducedMotion ? 80 : 150).withEndAction(() -> {
            glider.removeCompanion(panel);
            root.removeView(panel);
            if (returnAction != null && !isFinishing() && !isDestroyed()) returnAction.run();
        }).start();
    }

    private boolean inMenu(View v) {
        for (View p = v; p != null && openMenu != null; p = p.getParent() instanceof View ? (View) p.getParent() : null) {
            if (p == openMenu) return true;
        }
        return false;
    }

    private PopupWindow glassPopup(View panel, int width) {
        // The same glass as the pills and the tray: what is behind it, softened, with a shining edge.
        panel.setBackground(new GlassDrawable(panel, 20 * density, density, null, 0.5f));
        Backdrop.watch(panel);
        final PopupWindow popup = new PopupWindow(panel, width, ViewGroup.LayoutParams.WRAP_CONTENT, true);
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));   // needed for Back to dismiss
        popup.setOutsideTouchable(true);
        popup.setAnimationStyle(0);
        popup.setElevation(0f);
        popup.setOnDismissListener(() -> {
            if (openPopup == popup) openPopup = null;
        });
        openPopup = popup;
        return popup;
    }

    /** Drop in: fade and unfold from the top edge, hanging under the anchor pill. */
    private void dropIn(PopupWindow popup, View panel, View anchor, int gravity) {
        panel.setAlpha(0f);
        panel.setPivotY(0f);
        panel.setScaleY(0.92f);
        panel.setTranslationY(-8 * density);
        popup.showAsDropDown(anchor, 0, (int) (10 * density), gravity);
        Backdrop.follow(panel).alpha(1f).scaleY(1f).translationY(0f).setDuration(220)                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f)).start();
    }

    private void addSeparator(LinearLayout rows) {
        View line = new View(this);
        line.setBackgroundColor(0x1FFFFFFF);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) density);
        int m = (int) (6 * density), h = (int) (12 * density);
        lp.setMargins(h, m, h, m);
        rows.addView(line, lp);
    }

    private void addInputRow(LinearLayout rows, Runnable close, int iconRes, String title, int state, Runnable action) {
        View row = getLayoutInflater().inflate(R.layout.item_input, rows, false);
        row.setTag(R.id.icon, iconRes);
        ((ImageView) row.findViewById(R.id.icon)).setImageResource(iconRes);
        ((TextView) row.findViewById(R.id.title)).setText(title);
        TextView status = row.findViewById(R.id.status);
        View dot = row.findViewById(R.id.dot);
        // This TV reports "standby" for every port whether or not something is plugged in, so only
        // definite states are shown.
        if (state == TvInputManager.INPUT_STATE_CONNECTED) {
            status.setText(R.string.connected);
            dot.setVisibility(View.VISIBLE);
        } else if (state == TvInputManager.INPUT_STATE_DISCONNECTED) {
            status.setText(R.string.not_connected);
            dot.setVisibility(View.GONE);
        } else {
            status.setVisibility(View.GONE);
            dot.setVisibility(View.GONE);
        }
        row.setOnClickListener(v -> {
            close.run();
            action.run();
        });
        rows.addView(row);
    }

    // ---- module cards ----------------------------------------------------------------------------

    /**
     * Asks about the next card that has no decision for its current signing key. One prompt at a
     * time, only over a laid out grid with window focus (not under a popup or another app), and
     * the next one follows as soon as this one is answered. Nothing is shown until the owner says Show.
     */
    private void showCardPrompt() {
        if (!moduleCards || !tilesReady || promptsPaused || cardPrompt != null || !hasWindowFocus() || isFinishing()) return;
        if (cards.isEmpty() || !CardFeature.working()) return;
        CardFeature.run(() -> {
            showCardPromptNow();
            return null;
        }, null);
    }

    private void showCardPromptNow() {
        final Cards.Card card = Cards.firstPending(cards);
        if (card == null) return;

        View panel = getLayoutInflater().inflate(R.layout.dialog_card_prompt, root, false);
        ((TextView) panel.findViewById(R.id.title)).setText(getString(R.string.card_prompt_title, card.appLabel));
        ((TextView) panel.findViewById(R.id.body)).setText(card.state == Cards.State.RESIGNED
                ? getString(R.string.card_prompt_resigned, card.appLabel)
                : card.state == Cards.State.RELABELLED
                ? getString(R.string.card_prompt_relabelled, card.appLabel)
                : getString(R.string.card_prompt_body, card.appLabel));
        TextView names = panel.findViewById(R.id.names);
        if (Cards.fold(card.label).equals(Cards.fold(card.appLabel))) names.setVisibility(View.GONE);
        else names.setText(getString(R.string.card_prompt_names, card.label, card.appLabel));
        ((TextView) panel.findViewById(R.id.identity)).setText(
                getString(R.string.card_prompt_identity, card.pkg, Cards.shortDigest(card.digest)));
        TextView keep = panel.findViewById(R.id.btnKeep);
        TextView show = panel.findViewById(R.id.btnShow);

        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(panel);
        dialog.setCanceledOnTouchOutside(false);

        // One decision per prompt: the buttons and Back (cancel) all end here.
        final boolean[] decided = {false};
        View.OnClickListener choose = v -> {
            if (decided[0]) return;
            decided[0] = true;
            cardPrompt = null;
            dialog.dismiss();
            decideCard(card, v.getId() == R.id.btnShow);   // guards its own card calls; the tile reload stays outside
            restoreFocus();   // the tiles changed under the prompt; this also chains the next prompt
        };
        keep.setOnClickListener(choose);
        show.setOnClickListener(choose);
        dialog.setOnCancelListener(d -> choose.onClick(keep));
        dialog.setOnDismissListener(d -> {
            if (cardPrompt == dialog) cardPrompt = null;
        });
        // Left and Right move between the two buttons; Up and Down stay put; the ends don't wrap.
        View.OnKeyListener keys = (v, keyCode, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
            if (keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN) return true;
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) return v.getId() == R.id.btnKeep;
            return keyCode == KeyEvent.KEYCODE_DPAD_RIGHT && v.getId() == R.id.btnShow;
        };
        keep.setOnKeyListener(keys);
        show.setOnKeyListener(keys);
        cardPrompt = dialog;
        dialog.show();
        TvDialogStyle.applyCustom(dialog, this, 440, 0, 0.6f);
        keep.requestFocus();
    }

    /** Writes the owner's decision and rebuilds the tiles; focus is left where it is. */
    private void decideCard(Cards.Card card, boolean show) {
        boolean saved = CardFeature.run(() -> Cards.decide(Cards.storeFile(this), card, show), false);
        if (!saved) {
            TvFeedback.show(this, R.string.card_not_saved, Toast.LENGTH_SHORT);
            promptsPaused = true;
        }
        reloadTiles();
    }

    /** Dropdown under the Settings pill (hold OK): every discovered card, its package and key; OK toggles Shown and Hidden. */
    private void showModuleCards() {
        if (cards.isEmpty() || !CardFeature.working()) {
            TvFeedback.show(this, R.string.no_module_cards, Toast.LENGTH_SHORT);
            return;
        }
        CardFeature.run(() -> {
            showModuleCardsNow();
            return null;
        }, null);
    }

    private void showModuleCardsNow() {
        View anchor = findViewById(R.id.btnSettings);
        View panel = getLayoutInflater().inflate(R.layout.popup_cards, root, false);
        LinearLayout rows = panel.findViewById(R.id.rows);
        final PopupWindow popup = glassPopup(panel, (int) (400 * density));
        List<Cards.Card> listed = new ArrayList<>(cards);
        Collections.sort(listed, Cards::byLabel);
        for (Cards.Card card : listed) {
            View row = getLayoutInflater().inflate(R.layout.item_card_row, rows, false);
            row.setTag(card.pkg);
            ((TextView) row.findViewById(R.id.title)).setText(card.label);
            TextView app = row.findViewById(R.id.app);
            if (Cards.fold(card.label).equals(Cards.fold(card.appLabel))) app.setVisibility(View.GONE);
            else app.setText(getString(R.string.card_app_name, card.appLabel));
            ((TextView) row.findViewById(R.id.pkg)).setText(card.pkg);
            ((TextView) row.findViewById(R.id.digest)).setText(Cards.longDigest(card.digest));
            final String pkg = card.pkg;
            row.setOnClickListener(v -> CardFeature.run(() -> {
                // The list stays open; the decision is for the card as it is now, not as it was listed.
                Cards.Card now = cardFor(pkg);
                if (now == null) return null;
                decideCard(now, now.state != Cards.State.SHOWN);
                // Every row, not only this one: a toggle can move another card across the limit of 8.
                updateCardStates(rows);
                return null;
            }, null));
            rows.addView(row);
        }
        updateCardStates(rows);
        // Scroll inside the panel instead of running off the bottom of a 720p screen.
        panel.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        int[] at = new int[2];
        anchor.getLocationInWindow(at);
        int room = root.getHeight() - (at[1] + anchor.getHeight()) - (int) (34 * density);
        popup.setHeight(Math.min(panel.getMeasuredHeight(), Math.max(room, (int) (120 * density))));
        dropIn(popup, panel, anchor, Gravity.END);
        rows.getChildAt(0).requestFocus();
    }

    private Cards.Card cardFor(String pkg) {
        for (Cards.Card c : cards) if (c.pkg.equals(pkg)) return c;
        return null;
    }

    /** Writes the state of every row in the Module cards list from the current card list. */
    private void updateCardStates(LinearLayout rows) {
        List<Cards.Card> drawn = Cards.shown(cards);
        for (int i = 0; i < rows.getChildCount(); i++) {
            View row = rows.getChildAt(i);
            Cards.Card card = row.getTag() instanceof String ? cardFor((String) row.getTag()) : null;
            ((TextView) row.findViewById(R.id.state)).setText(card != null ? stateText(card, drawn.contains(card)) : "");
        }
    }

    /** The row's state: a card the owner set to Shown but which is beyond the eight drawn says so. */
    private String stateText(Cards.Card card, boolean drawn) {
        switch (card.state) {
            case SHOWN:
                return getString(drawn ? R.string.card_state_shown : R.string.card_state_over_limit);
            case HIDDEN:
                return getString(R.string.card_state_hidden);
            case RESIGNED:
                return getString(R.string.card_state_new_key);
            case RELABELLED:
                return getString(R.string.card_state_new_label);
            default:
                return getString(R.string.card_state_new);
        }
    }
}