package com.gathin.tvhome;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/**
 * Where is this TV? Indonesian regions appear on the left, with their cities on the right. Choosing a
 * city updates prayer times and weather. Back leaves the current selection unchanged.
 */
public class LocationActivity extends Activity {
    private float density;
    private Typeface outfit;
    private LinearLayout states, zones;
    private ScrollView zoneScroll;
    private TextView hint;
    private String current;

    @Override
    protected void attachBaseContext(android.content.Context newBase) {
        super.attachBaseContext(LocaleContext.wrap(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        density = getResources().getDisplayMetrics().density;
        outfit = getResources().getFont(R.font.inter);
        Location.Zone now = Location.chosen(this);
        if (now == null) now = Location.byCode(getIntent().getStringExtra("zone"));
        current = now == null ? null : now.code;

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(64), dp(40), dp(64), dp(28));
        page.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{TvUiTokens.SHELL, TvUiTokens.DOCK_SURFACE}));
        String lang = AppLanguage.getLanguage(this);
        String title = AppLanguage.strLocation(this);
        String subtitle;
        String hintText;
        switch (lang) {
            case AppLanguage.LANG_EN:
                subtitle = "Where is this TV? Prayer times follow your zone, and the weather follows its main town.";
                hintText = "OK: choose  ·  Back: leave it as it is";
                break;
            case AppLanguage.LANG_ID:
            default:
                subtitle = getString(R.string.location_setup_subtitle);
                hintText = getString(R.string.location_setup_hint);
                break;
        }

        page.addView(text(title, 34, 0xFFFFFFFF, 500));
        TextView sub = text(subtitle, 15, 0xA6FFFFFF, 400);
        sub.setPadding(0, dp(4), 0, dp(20));
        page.addView(sub);

        LinearLayout columns = new LinearLayout(this);
        columns.setOrientation(LinearLayout.HORIZONTAL);
        ScrollView stateScroll = new ScrollView(this);
        stateScroll.setVerticalScrollBarEnabled(false);
        states = new LinearLayout(this);
        states.setOrientation(LinearLayout.VERTICAL);
        stateScroll.addView(states);
        columns.addView(stateScroll, new LinearLayout.LayoutParams(dp(250), ViewGroup.LayoutParams.MATCH_PARENT));
        zoneScroll = new ScrollView(this);
        zoneScroll.setVerticalScrollBarEnabled(false);
        zones = new LinearLayout(this);
        zones.setOrientation(LinearLayout.VERTICAL);
        zoneScroll.addView(zones);
        LinearLayout.LayoutParams zlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        zlp.leftMargin = dp(24);
        columns.addView(zoneScroll, zlp);
        page.addView(columns, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        addSearch(page, columns);

        hint = text(hintText, 13, 0x80FFFFFF, 400);
        hint.setPadding(0, dp(14), 0, 0);
        page.addView(hint);
        setContentView(page);
        SoundEffects.watch(this);

        View focus = null;
        String nowState = now == null ? null : now.state;
        for (String s : Location.states()) {
            TextView row = text(s, 18, 0xFFFFFFFF, 500);
            row.setPadding(dp(18), dp(10), dp(18), dp(10));
            row.setFocusable(true);
            row.setClickable(true);
            row.setId(View.generateViewId());
            row.setTextColor(new ColorStateList(new int[][]{{android.R.attr.state_focused}, {android.R.attr.state_selected}, {}},
                    new int[]{TvUiTokens.TEXT_PRIMARY, TvUiTokens.TEXT_PRIMARY, TvUiTokens.TEXT_SECONDARY}));
            row.setBackground(pill());
            row.setOnFocusChangeListener((v, has) -> {
                if (!has) return;
                for (int i = 0; i < states.getChildCount(); i++) states.getChildAt(i).setSelected(states.getChildAt(i) == v);
                showZones(s, v);
            });
            row.setOnClickListener(v -> {
                if (zones.getChildCount() > 0) zones.getChildAt(0).requestFocus();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(4);
            states.addView(row, lp);
            if (focus == null || s.equals(nowState)) focus = row;
        }
        if (focus != null) focus.requestFocus();
    }

    /** Fills the right column with {@code state}'s zones; Right from the state lands on the current zone, else the first. */
    private void showZones(String state, View stateRow) {
        zones.removeAllViews();
        zoneScroll.scrollTo(0, 0);
        List<Location.Zone> list = Location.inState(state);
        View land = null;
        for (Location.Zone z : list) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(18), dp(10), dp(18), dp(10));
            row.setFocusable(true);
            row.setClickable(true);
            row.setId(View.generateViewId());
            row.setBackground(card());
            LinearLayout top = new LinearLayout(this);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);
            TextView town = text(z.town, 18, 0xFFFFFFFF, 500);
            top.addView(town, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            boolean isNow = z.code.equals(current);
            String nowPrefix = AppLanguage.strNowBadge(this);
            TextView code = text(isNow ? nowPrefix + "  ·  " + z.code : z.code, 13, isNow ? 0xFF30D158 : 0x99FFFFFF, 600);
            top.addView(code);
            row.addView(top);
            TextView districts = text(z.districts, 13, 0x99FFFFFF, 400);
            districts.setSingleLine(true);
            districts.setEllipsize(TextUtils.TruncateAt.END);
            districts.setPadding(0, dp(3), 0, 0);
            row.addView(districts);
            row.setNextFocusLeftId(stateRow.getId());
            row.setOnClickListener(v -> apply(z, z.code));
            row.setOnKeyListener((v, keyCode, e) -> e.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_RIGHT);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(6);
            zones.addView(row, lp);
            if (land == null || isNow) land = row;
        }
        if (land != null) stateRow.setNextFocusRightId(land.getId());
    }

    /**
     * Makes {@code z} the TV's place: prayer times ({@code prayerZone}: a listed city's timetable, or
     * {@link Location#CUSTOM} for one calculated at the place's own coordinates), weather, air quality, the
     * call to prayer and the home screen's location capsule.
     */
    private void apply(Location.Zone z, String prayerZone) {
        Location.choose(this, z);
        Location.publish(this, z.code, z.town, z.state, z.lat, z.lon);
        PrayerTimes.setZone(this, prayerZone, z.town, z.lat, z.lon);
        if ("ID_PGA".equals(z.code)) {
            // Pagar Alam has no verified local air-quality ground station; keep its own coordinates.
            AppLocationManager.setCustomLocation(this, "ID_PGA", z.town, "Indonesia",
                    "Kota Pagar Alam, Sumatera Selatan", z.lat, z.lon);
        } else {
            AppLocationManager.Station matched = AppLocationManager.findNearestStation(z.lat, z.lon);
            if (matched != null && !Location.CUSTOM.equals(z.code)) {
                AppLocationManager.setStation(this, matched);
            } else {
                AppLocationManager.setCustomLocation(this, "CUSTOM", z.town, z.state, z.town, z.lat, z.lon);
            }
        }
        HomeWeather.forget(this);
        Azan.schedule(this, prayerZone);
        setResult(RESULT_OK);
        finish();
    }

    // ---- Search: a kelurahan, a desa or a kecamatan by name -----------------------------------------

    /** Built under the title: typing a name and pressing OK (or the keyboard's search key) looks it up. */
    private void addSearch(LinearLayout page, View columns) {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        android.widget.EditText box = new android.widget.EditText(this);
        box.setSingleLine(true);
        box.setHint(R.string.location_search_hint);
        box.setHintTextColor(0x80FFFFFF);
        box.setTextColor(0xFFFFFFFF);
        box.setTextSize(17);
        box.setTypeface(outfit);
        box.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        box.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        box.setPadding(dp(18), 0, dp(18), 0);
        box.setBackground(card());
        box.setId(View.generateViewId());
        bar.addView(box, new LinearLayout.LayoutParams(0, dp(48), 1f));
        TextView go = text(getString(R.string.location_search_action), 16, 0xFFFFFFFF, 600);
        go.setGravity(Gravity.CENTER);
        go.setFocusable(true);
        go.setClickable(true);
        go.setBackground(card()); // the same capsule as the search box beside it
        go.setPadding(dp(22), 0, dp(22), 0);
        LinearLayout.LayoutParams goLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48));
        goLp.leftMargin = dp(10);
        bar.addView(go, goLp);
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        barLp.bottomMargin = dp(14);
        page.addView(bar, page.indexOfChild(columns), barLp);

        ScrollView found = new ScrollView(this);
        found.setVerticalScrollBarEnabled(false);
        found.setVisibility(View.GONE);
        LinearLayout results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        found.addView(results);
        page.addView(found, page.indexOfChild(columns) + 1,
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        searchResults = found;
        searchColumns = columns;
        searchBox = box;

        Runnable search = () -> {
            String words = box.getText().toString().trim();
            if (words.length() < 3) {
                showStatus(results, getString(R.string.location_search_short));
                return;
            }
            showStatus(results, getString(R.string.location_search_busy));
            new Thread(() -> {
                List<Location.Zone> places = PlaceSearch.find(words, AppLanguage.getLanguage(this));
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (places == null) showStatus(results, getString(R.string.location_search_offline));
                    else if (places.isEmpty()) showStatus(results, getString(R.string.location_search_none));
                    else showPlaces(results, places);
                });
            }, "place-search").start();
        };
        go.setOnClickListener(v -> search.run());
        box.setOnEditorActionListener((v, action, event) -> {
            search.run();
            return true;
        });
    }

    private ScrollView searchResults;
    private View searchColumns;
    private android.widget.EditText searchBox;

    private void showStatus(LinearLayout results, String words) {
        searchColumns.setVisibility(View.GONE);
        searchResults.setVisibility(View.VISIBLE);
        results.removeAllViews();
        TextView line = text(words, 16, 0xB3FFFFFF, 500);
        line.setPadding(dp(18), dp(12), dp(18), dp(12));
        results.addView(line);
    }

    private void showPlaces(LinearLayout results, List<Location.Zone> places) {
        results.removeAllViews();
        View first = null;
        for (Location.Zone z : places) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(18), dp(10), dp(18), dp(10));
            row.setFocusable(true);
            row.setClickable(true);
            row.setBackground(card());
            row.addView(text(z.town, 18, 0xFFFFFFFF, 500));
            TextView where = text(z.districts, 13, 0x99FFFFFF, 400);
            where.setSingleLine(true);
            where.setEllipsize(TextUtils.TruncateAt.END);
            where.setPadding(0, dp(3), 0, 0);
            row.addView(where);
            row.setOnClickListener(v -> {
                // The altitude is looked up once, then the place is applied.
                new Thread(() -> {
                    Integer metres = PlaceSearch.altitude(z.lat, z.lon);
                    Location.Zone chosen = Location.custom(z.town, z.state, z.districts, z.lat, z.lon, metres);
                    // Inside Kota Pagar Alam the verified Kemenag timetable stays; elsewhere times are worked out
                    // for the place itself.
                    String prayer = z.districts.contains("Pagar Alam") ? "ID_PGA" : Location.CUSTOM;
                    runOnUiThread(() -> {
                        if (!isFinishing() && !isDestroyed()) apply(chosen, prayer);
                    });
                }, "place-altitude").start();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(6);
            results.addView(row, lp);
            if (first == null) first = row;
        }
        TextView credit = text(getString(R.string.location_search_credit), 12, 0x80FFFFFF, 400);
        credit.setPadding(dp(18), dp(6), dp(18), 0);
        results.addView(credit);
        if (first != null) first.requestFocus();
    }

    @Override
    public void onBackPressed() {
        // Back from the results goes back to the lists, not out of the screen.
        if (searchResults != null && searchResults.getVisibility() == View.VISIBLE) {
            searchResults.setVisibility(View.GONE);
            searchColumns.setVisibility(View.VISIBLE);
            if (searchBox != null) searchBox.requestFocus();
            return;
        }
        super.onBackPressed();
    }

    /** A state: cyan focus outline; persistent selected state uses a quiet silver fill. */
    private StateListDrawable pill() {
        GradientDrawable on = new GradientDrawable();
        on.setColor(TvUiTokens.SURFACE_FOCUSED);
        on.setCornerRadius(dp(22));
        on.setStroke(dp(2), TvUiTokens.SETTINGS_CURSOR);
        GradientDrawable sel = new GradientDrawable();
        sel.setColor(TvUiTokens.SURFACE_SELECTED);
        sel.setCornerRadius(dp(22));
        sel.setStroke(dp(1), TvUiTokens.NAV_SELECTION_BORDER);
        GradientDrawable pressed = new GradientDrawable();
        pressed.setColor(TvUiTokens.SURFACE_SELECTED);
        pressed.setCornerRadius(dp(22));
        pressed.setStroke(dp(1), TvUiTokens.SETTINGS_CURSOR);
        GradientDrawable disabled = new GradientDrawable();
        disabled.setColor(TvUiTokens.DISABLED_SURFACE);
        disabled.setCornerRadius(dp(22));
        disabled.setStroke(dp(1), TvUiTokens.DISABLED_BORDER);
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{-android.R.attr.state_enabled}, disabled);
        s.addState(new int[]{android.R.attr.state_pressed}, pressed);
        s.addState(new int[]{android.R.attr.state_focused}, on);
        s.addState(new int[]{android.R.attr.state_selected}, sel);
        s.addState(new int[]{}, new GradientDrawable());
        return s;
    }

    /** A zone: glass, with distinct disabled, pressed and cyan-focused states. */
    private StateListDrawable card() {
        GradientDrawable on = new GradientDrawable();
        on.setColor(TvUiTokens.FOCUS_HALO);
        on.setCornerRadius(dp(14));
        on.setStroke(dp(2), TvUiTokens.SETTINGS_CURSOR);
        GradientDrawable pressed = new GradientDrawable();
        pressed.setColor(TvUiTokens.SURFACE_SELECTED);
        pressed.setCornerRadius(dp(14));
        pressed.setStroke(dp(1), TvUiTokens.SETTINGS_CURSOR);
        GradientDrawable off = new GradientDrawable();
        off.setColor(0x223F4B56);
        off.setCornerRadius(dp(14));
        off.setStroke(dp(1), 0x55DCE5ED);
        GradientDrawable disabled = new GradientDrawable();
        disabled.setColor(TvUiTokens.DISABLED_SURFACE);
        disabled.setCornerRadius(dp(14));
        disabled.setStroke(dp(1), TvUiTokens.DISABLED_BORDER);
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{-android.R.attr.state_enabled}, disabled);
        s.addState(new int[]{android.R.attr.state_pressed}, pressed);
        s.addState(new int[]{android.R.attr.state_focused}, on);
        s.addState(new int[]{}, off);
        return s;
    }

    private TextView text(String s, float sp, int color, int weight) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(outfit);
        t.setFontVariationSettings("'wght' " + weight);
        return t;
    }

    private int dp(float v) {
        return Math.round(v * density);
    }
}
