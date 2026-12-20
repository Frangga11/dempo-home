package com.gathin.tvhome;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** The prayer timetable popup on Home: today's times and the azan controls. Home owns the open-menu slot. */
final class PrayerPopup {
    private final MainActivity home;
    private final float density;
    /** What opened the popup; given focus again after an Activity or the azan that covered it has gone. */
    private View prayerPopupReturnAnchor;
    private boolean prayerPopupRestoreFocusPending;

    PrayerPopup(MainActivity home) {
        this.home = home;
        this.density = home.getResources().getDisplayMetrics().density;
    }

    /** The popup never stays above another Activity; only what opened it is remembered. */
    void onHomePaused() {
        if (home.openMenu != null && prayerPopupReturnAnchor != null) {
            prayerPopupRestoreFocusPending = true;
        }
    }

    void onHomeResumed() {
        if (prayerPopupRestoreFocusPending) {
            final View returnAnchor = prayerPopupReturnAnchor;
            prayerPopupRestoreFocusPending = false;
            prayerPopupReturnAnchor = null;
            if (returnAnchor != null) {
                home.root.post(() -> {
                    if (home.activityResumed && home.openMenu == null && !home.isFinishing() && !home.isDestroyed()
                            && returnAnchor.isShown() && returnAnchor.isFocusable()) {
                        if (!returnAnchor.requestFocus()) {
                            android.util.Log.w("TvHome.PrayerPopup",
                                    "Prayer popup return anchor rejected focus restoration");
                        }
                    } else if (home.activityResumed && home.openMenu == null) {
                        android.util.Log.w("TvHome.PrayerPopup",
                                "Prayer popup return anchor is no longer focusable");
                    }
                });
            }
        }
    }

    /** Shows an Apple TV-style frosted glass prayer timetable popup. */
    void showPrayerPopup() {
        if (home.openMenu != null || home.root == null || home.root.getWidth() <= 0 || home.root.getHeight() <= 0) return;
        SoundEffects.playSelect();

        View anchor = home.findViewById(R.id.prayerTable);
        if (anchor == null || !anchor.isShown()) {
            anchor = home.prayerTimesView != null ? home.prayerTimesView : home.findViewById(R.id.leftBlock);
        }
        if (anchor == null || !anchor.isShown()) anchor = home.root;
        // Closing gives the focus back to the control that was pressed.
        View opener = home.getCurrentFocus();
        if (opener != null && opener.isShown()) anchor = opener;

        // Width contract: two 115dp timetable capsules + one 6dp center gap
        // define the 236dp inner content width. The 12dp panel insets on both sides
        // make the popup exactly 260dp wide. Every outer capsule fills that same 236dp.
        int safeX = TvResponsiveLayout.safeInsetPx(home.root.getWidth());
        int safeY = TvResponsiveLayout.safeInsetPx(home.root.getHeight());
        int safeWidth = Math.max(1, home.root.getWidth() - 2 * safeX);
        int safeHeight = Math.max(1, home.root.getHeight() - 2 * safeY);
        final int panelPaddingPx = Math.round(12 * density);
        final int scheduleGapPx = Math.round(6 * density);
        final int scheduleCapsuleWidthPx = Math.round(115 * density);
        final int innerCapsuleWidthPx = 2 * scheduleCapsuleWidthPx + scheduleGapPx;
        final int targetPopupWidthPx = innerCapsuleWidthPx + 2 * panelPaddingPx;
        int width = Math.min(targetPopupWidthPx, safeWidth);

        // Compact right-side panel. The title/location header is informational, not a DPAD stop.
        FrameLayout panel = new FrameLayout(home);
        panel.setClipChildren(true);
        panel.setClipToPadding(true);
        panel.setElevation(12 * density);
        // Quick Settings' glass, as every popup opened from the home screen.
        panel.setBackground(UniversalGlassMaterial.panel(home, panel, density, TvUiTokens.POPUP_RADIUS_DP,
                TvUiTokens.POPUP_SURFACE, TvUiTokens.BORDER));
        panel.setPadding((int) (12 * density), (int) (4 * density),
                (int) (12 * density), (int) (4 * density));

        LinearLayout rows = new LinearLayout(home);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setGravity(Gravity.TOP);
        panel.addView(rows, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        ArrayList<View> focusOrder = new ArrayList<>();
        Runnable[] masterRefresh = new Runnable[1];

        LinearLayout header = new LinearLayout(home);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding((int) (4 * density), 0, (int) (2 * density), 0);
        TextView title = createPrayerPopupText("WAKTU SHOLAT", 13f,
                TvUiTokens.TEXT_PRIMARY, true);
        header.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        View titleDivider = new View(home);
        titleDivider.setBackgroundColor(0x66FFFFFF);
        LinearLayout.LayoutParams titleDividerLp = new LinearLayout.LayoutParams(
                Math.max(1, (int) density), (int) (18 * density));
        titleDividerLp.setMargins((int) (4 * density), 0, (int) (5 * density), 0);
        header.addView(titleDivider, titleDividerLp);

        LinearLayout locationStack = new LinearLayout(home);
        locationStack.setOrientation(LinearLayout.VERTICAL);
        locationStack.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout locationLine = new LinearLayout(home);
        locationLine.setOrientation(LinearLayout.HORIZONTAL);
        locationLine.setGravity(Gravity.CENTER_VERTICAL);
        ImageView locationIcon = new ImageView(home);
        locationIcon.setImageResource(R.drawable.ic_header_location);
        locationIcon.setColorFilter(TvUiTokens.TEXT_SECONDARY);
        locationLine.addView(locationIcon, new LinearLayout.LayoutParams(
                (int) (11 * density), (int) (11 * density)));
        TextView zone = createPrayerPopupText(PrayerTimes.getShortZoneName(home), 11f,
                TvUiTokens.TEXT_SECONDARY, true);
        LinearLayout.LayoutParams zoneLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, (int) (13 * density));
        zoneLp.leftMargin = (int) (4 * density);
        locationLine.addView(zone, zoneLp);
        locationStack.addView(locationLine, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, (int) (13 * density)));

        LinearLayout altitudeLine = new LinearLayout(home);
        altitudeLine.setOrientation(LinearLayout.HORIZONTAL);
        altitudeLine.setGravity(Gravity.CENTER_VERTICAL);
        ImageView mountainIcon = new ImageView(home);
        mountainIcon.setImageResource(R.drawable.ic_header_mountain);
        mountainIcon.setColorFilter(TvUiTokens.TEXT_SECONDARY);
        altitudeLine.addView(mountainIcon, new LinearLayout.LayoutParams(
                (int) (11 * density), (int) (10 * density)));
        // Only for a place whose height is on record, as on the Home header: not every town is at 800 m.
        Integer metres = Location.chosen(home).altitudeMeters;
        boolean knownAltitude = metres != null && metres > 0;
        altitudeLine.setVisibility(knownAltitude ? View.VISIBLE : View.GONE);
        TextView altitude = createPrayerPopupText(
                knownAltitude ? home.getString(R.string.location_altitude_format, metres) : "", 9f,
                TvUiTokens.TEXT_SECONDARY, false);
        LinearLayout.LayoutParams altitudeLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, (int) (12 * density));
        altitudeLp.leftMargin = (int) (4 * density);
        altitudeLine.addView(altitude, altitudeLp);
        locationStack.addView(altitudeLine, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, (int) (12 * density)));
        header.addView(locationStack, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        rows.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, (int) (26 * density)));
        addPrayerPopupSpacing(rows);
        java.util.List<PrayerTimes.ScheduleItem> schedule = PrayerTimes.getFullSchedule(home);
        PrayerTimes.ScheduleItem nextPrayer = null;
        for (PrayerTimes.ScheduleItem item : schedule) {
            if (item.isNext) { nextPrayer = item; break; }
        }

        LinearLayout nextCard = new LinearLayout(home);
        nextCard.setOrientation(LinearLayout.VERTICAL);
        nextCard.setGravity(Gravity.CENTER_VERTICAL);
        nextCard.setPadding((int) (9 * density), (int) (3 * density),
                (int) (9 * density), (int) (3 * density));
        nextCard.setBackground(prayerPopupCardBackground(false));
        nextCard.addView(createPrayerPopupText("Waktu Sholat Berikutnya", 9f,
                TvUiTokens.TEXT_SECONDARY, false));
        nextCard.addView(createPrayerPopupText(
                nextPrayer != null ? nextPrayer.name : "Jadwal diperbarui", 15f,
                TvUiTokens.TEXT_PRIMARY, true));
        nextCard.addView(createPrayerPopupText(
                nextPrayer != null ? prayerPopup24Hour(nextPrayer.timeFormatted) : "--:--", 14f,
                TvUiTokens.ISLAMIC_GOLD, true));
        rows.addView(nextCard, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, (int) (54 * density)));
        addPrayerPopupSpacing(rows);
        LinearLayout scheduleHeading = new LinearLayout(home);
        scheduleHeading.setGravity(Gravity.CENTER_VERTICAL);
        scheduleHeading.setPadding((int) (4 * density), 0, 0, 0);
        scheduleHeading.addView(createPrayerPopupText(
                "JADWAL HARI INI", 10.5f, TvUiTokens.TEXT_PRIMARY, true));
        LinearLayout.LayoutParams headingLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, (int) (16 * density));
        headingLp.topMargin = (int) (2 * density);
        headingLp.bottomMargin = (int) (2 * density);
        rows.addView(scheduleHeading, headingLp);

        // Each prayer's capsule is also its own azan switch: OK turns that prayer's call on or off.
        // Sunrise (Terbit) has no call to prayer, so it stays a time to read.
        ArrayList<View> prayerSwitches = new ArrayList<>();
        // Two columns read top to bottom: Subuh, Terbit, Dzuhur on the left; Ashar, Maghrib, Isya on the right.
        int rowsOfTimes = (schedule.size() + 1) / 2;
        for (int pair = 0; pair < rowsOfTimes; pair++) {
            LinearLayout gridRow = new LinearLayout(home);
            gridRow.setOrientation(LinearLayout.HORIZONTAL);
            gridRow.setGravity(Gravity.CENTER_VERTICAL | Gravity.CENTER_HORIZONTAL);
            for (int column = 0; column < 2 && pair + column * rowsOfTimes < schedule.size(); column++) {
                final int prayerIndex = pair + column * rowsOfTimes;
                final PrayerTimes.ScheduleItem item = schedule.get(prayerIndex);
                LinearLayout card = new LinearLayout(home);
                card.setOrientation(LinearLayout.HORIZONTAL);
                card.setGravity(Gravity.CENTER_VERTICAL);
                card.setPadding((int) (6 * density), 0,
                        (int) (6 * density), 0);
                card.setBackground(prayerPopupCardBackground(item.isNext));
                LinearLayout words = new LinearLayout(home);
                words.setOrientation(LinearLayout.VERTICAL);
                words.setGravity(Gravity.CENTER_VERTICAL);
                words.addView(createPrayerPopupText(item.name, 10f,
                        item.isNext ? TvUiTokens.ISLAMIC_GOLD : TvUiTokens.TEXT_PRIMARY, true));
                words.addView(createPrayerPopupText(prayerPopup24Hour(item.timeFormatted), 12f,
                        item.isNext ? TvUiTokens.ISLAMIC_GOLD : TvUiTokens.TEXT_PRIMARY, true));
                card.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
                if (prayerIndex == 1) {
                    card.setFocusable(false);
                } else {
                    FrameLayout mini = new FrameLayout(home);
                    View track = new View(home);
                    View knob = new View(home);
                    mini.addView(track, new FrameLayout.LayoutParams((int) (24 * density), (int) (13 * density),
                            Gravity.CENTER));
                    FrameLayout.LayoutParams knobLp = new FrameLayout.LayoutParams((int) (9 * density),
                            (int) (9 * density), Gravity.CENTER_VERTICAL | Gravity.LEFT);
                    knobLp.leftMargin = (int) (2 * density);
                    mini.addView(knob, knobLp);
                    card.addView(mini, new LinearLayout.LayoutParams((int) (26 * density), (int) (15 * density)));
                    Runnable paint = () -> {
                        boolean on = Azan.on(home, prayerIndex);
                        updateMiniSwitch(track, knob, on);
                        card.setAlpha(Azan.isMasterEnabled(home) ? 1f : 0.55f);
                        card.setContentDescription(item.name + ", azan " + (on ? "aktif" : "nonaktif"));
                    };
                    paint.run();
                    card.setTag(paint);
                    card.setOnClickListener(v -> {
                        boolean on = !Azan.on(home, prayerIndex);
                        Azan.set(home, prayerIndex, on);
                        if (on && !Azan.isMasterEnabled(home)) {
                            // Turning one prayer on turns the call to prayer on.
                            Azan.setMasterEnabled(home, true);
                            if (masterRefresh[0] != null) masterRefresh[0].run();
                        }
                        Azan.schedule(home, PrayerTimes.getActiveZone(home));
                        SoundEffects.playToggle(on);
                        paint.run();
                    });
                    prayerSwitches.add(card);
                }
                // Each timetable capsule is fixed at 115dp. Two 3dp inner-side
                // margins create the exact 6dp center gap without changing capsule width.
                LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                        scheduleCapsuleWidthPx, Math.round(29 * density));
                if (column == 0) cardLp.rightMargin = Math.round(3 * density);
                else cardLp.leftMargin = Math.round(3 * density);
                gridRow.addView(card, cardLp);
            }
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, (int) (31 * density));
            if (pair > 0) rowLp.topMargin = Math.round(2 * density);
            rows.addView(gridRow, rowLp);
        }
        focusOrder.addAll(prayerSwitches);
        addPrayerPopupSpacing(rows);
        String[] soundKeys = {Azan.SOUND_MAKKAH, Azan.SOUND_MADINAH,
                Azan.SOUND_KLCC, Azan.SOUND_CHIME, Azan.SOUND_SILENT};
        String[] soundLabels = {"Makkah", "Madinah", "KLCC", "Chime", "Senyap"};

        LinearLayout masterRow = createPrayerPopupControlRow(
                "Azan", "Notifikasi azan", "");
        masterRow.setBackground(prayerPopupCardBackground(false));
        masterRow.getChildAt(1).setVisibility(View.GONE);
        FrameLayout masterSwitch = new FrameLayout(home);
        masterSwitch.setFocusable(false);
        masterSwitch.setClickable(false);
        View switchTrack = new View(home);
        View switchKnob = new View(home);
        // The same small switch as each prayer's, at the same right edge as Ashar's and Isya's, so the three
        // rows of switches line up as one column.
        masterSwitch.addView(switchTrack, new FrameLayout.LayoutParams(
                (int) (24 * density), (int) (13 * density), Gravity.CENTER));
        FrameLayout.LayoutParams switchKnobLp = new FrameLayout.LayoutParams(
                (int) (9 * density), (int) (9 * density),
                Gravity.CENTER_VERTICAL | Gravity.LEFT);
        switchKnobLp.leftMargin = (int) (2 * density);
        masterSwitch.addView(switchKnob, switchKnobLp);
        masterRow.setPadding(masterRow.getPaddingLeft(), 0, (int) (6 * density), 0);
        boolean initialAzanEnabled = Azan.isMasterEnabled(home);
        updateMiniSwitch(switchTrack, switchKnob, initialAzanEnabled);
        masterRow.addView(masterSwitch, new LinearLayout.LayoutParams(
                (int) (26 * density), (int) (15 * density)));
        masterRow.setContentDescription(initialAzanEnabled
                ? "Azan, aktif" : "Azan, nonaktif");
        masterRefresh[0] = () -> {
            boolean enabled = Azan.isMasterEnabled(home);
            updateMiniSwitch(switchTrack, switchKnob, enabled);
            masterRow.setContentDescription(enabled ? "Azan, aktif" : "Azan, nonaktif");
            for (View card : prayerSwitches) if (card.getTag() instanceof Runnable) ((Runnable) card.getTag()).run();
        };
        masterRow.setOnClickListener(v -> {
            boolean enabled = !Azan.isMasterEnabled(home);
            Azan.setMasterEnabled(home, enabled);
            Azan.schedule(home, PrayerTimes.getActiveZone(home));
            masterRefresh[0].run();
            SoundEffects.playToggle(enabled);
        });
        rows.addView(masterRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, (int) (30 * density)));
        addPrayerPopupSpacing(rows);
        focusOrder.add(masterRow);

        LinearLayout soundRow = createPrayerPopupControlRow(
                "Suara Azan", "Pilih suara muazin",
                prayerPopupSoundLabel(Azan.getSoundChoice(home), soundKeys, soundLabels) + "  ›");
        TextView soundValue = (TextView) soundRow.getChildAt(1);
        soundRow.setBackground(prayerPopupCardBackground(false));
        soundRow.setOnClickListener(v -> {
            String current = Azan.getSoundChoice(home);
            int currentIndex = 0;
            for (int i = 0; i < soundKeys.length; i++) {
                if (soundKeys[i].equals(current)) { currentIndex = i; break; }
            }
            String next = soundKeys[(currentIndex + 1) % soundKeys.length];
            Azan.setSoundChoice(home, next);
            SoundEffects.playSelect();
            soundValue.setText(prayerPopupSoundLabel(next, soundKeys, soundLabels) + "  ›");
            // Fetched in the background; the test below waits for it if it is not here yet.
            Azan.fetch(home, next);
        });
        LinearLayout.LayoutParams soundLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, (int) (28 * density));
        soundLp.topMargin = 0;
        rows.addView(soundRow, soundLp);
        addPrayerPopupSpacing(rows);
        focusOrder.add(soundRow);

        LinearLayout testRow = createPrayerPopupControlRow(
                "Tes Suara Azan", "Dengarkan contoh suara azan", "▶  UJI");
        testRow.setBackground(prayerPopupCardBackground(false));
        ((TextView) testRow.getChildAt(1)).setTextSize(10f);
        testRow.setOnClickListener(v -> {
            SoundEffects.playSelect();
            String choice = Azan.getSoundChoice(home);
            boolean recording = !Azan.SOUND_CHIME.equals(choice) && !Azan.SOUND_SILENT.equals(choice);
            if (recording && Azan.recording(home, choice) == null) {
                // Not here yet: fetched first, then heard; said plainly if it cannot be had.
                String name = Azan.soundLabel(home, choice);
                TvFeedback.show(home, home.getString(R.string.azan_audio_downloading, name), Toast.LENGTH_SHORT);
                Azan.fetch(home, choice, here -> {
                    if (home.isFinishing() || home.isDestroyed()) return;
                    if (here) startAzanTest();
                    else TvFeedback.show(home, home.getString(R.string.azan_audio_failed, name), Toast.LENGTH_LONG);
                });
                return;
            }
            startAzanTest();
        });
        LinearLayout.LayoutParams testLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, (int) (28 * density));
        testLp.topMargin = 0;
        rows.addView(testRow, testLp);
        addPrayerPopupSpacing(rows);
        focusOrder.add(testRow);

        LinearLayout footer = new LinearLayout(home);
        footer.setGravity(Gravity.CENTER);
        footer.addView(createPrayerPopupText(
                "OK Pilih . BACK Kembali.", 8f, TvUiTokens.TEXT_SECONDARY, false));
        LinearLayout.LayoutParams footerLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, (int) (12 * density));
        footerLp.topMargin = 0;
        rows.addView(footer, footerLp);

        // Reserve the lane between Wi-Fi and the Dock before measuring the popup.
        int[] rootScreen = new int[2];
        int[] wifiScreen = new int[2];
        int[] dockScreen = new int[2];
        home.root.getLocationOnScreen(rootScreen);
        View wifiAnchor = home.findViewById(R.id.btnWifi);
        int desiredTop = safeY;
        if (wifiAnchor != null && wifiAnchor.isShown() && wifiAnchor.getHeight() > 0) {
            wifiAnchor.getLocationOnScreen(wifiScreen);
            desiredTop = wifiScreen[1] + wifiAnchor.getHeight() - rootScreen[1] + Math.round(10 * density); // fixed 10dp top clearance
        }
        int dockTop = home.root.getHeight() - safeY;
        if (home.dockRecycler != null && home.dockRecycler.isShown() && home.dockRecycler.getHeight() > 0) {
            home.dockRecycler.getLocationOnScreen(dockScreen);
            dockTop = dockScreen[1] - rootScreen[1];
        }
        // Hard clearance contract: retain exactly 10dp below Wi-Fi and above Dock.
        int bottomLimit = Math.max(desiredTop + 1, dockTop - Math.round(10 * density));
        int maxContentHeight = Math.max(1, Math.min(safeHeight - Math.round(12 * density), bottomLimit - desiredTop));
        panel.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int naturalContentHeight = panel.getMeasuredHeight();
        int unscaledContentHeight = naturalContentHeight;
        if (naturalContentHeight > maxContentHeight) {
            // Scale the popup's vertical rhythm and typography together; keep every control visible.
            float contentScale = Math.min(1f,
                    Math.max(0.68f, (maxContentHeight - Math.round(2 * density))
                            / (float) naturalContentHeight));
            scalePrayerPopupVerticalLayout(rows, contentScale);
            panel.setPadding((int) (12 * density),
                    Math.round(4 * density * contentScale),
                    (int) (12 * density),
                    Math.round(4 * density * contentScale));
            panel.measure(
                    View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            naturalContentHeight = panel.getMeasuredHeight();
            if (naturalContentHeight > maxContentHeight) {
                float correction = Math.max(0.68f,
                        (maxContentHeight - Math.round(2 * density))
                                / (float) naturalContentHeight);
                scalePrayerPopupVerticalLayout(rows, correction);
                panel.measure(
                        View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
                naturalContentHeight = panel.getMeasuredHeight();
            }
        }
        int height = Math.max(1, Math.min(naturalContentHeight, maxContentHeight));
        if (naturalContentHeight > maxContentHeight) {
            android.util.Log.e("TvHome.PrayerPopup",
                    "Content exceeds Wi-Fi-to-Dock lane after compact reflow: required="
                            + Math.round(naturalContentHeight / density) + "dp, available="
                            + Math.round(maxContentHeight / density) + "dp");
        } else {
            android.util.Log.i("TvHome.PrayerPopup",
                    "Content fits Wi-Fi-to-Dock lane: required="
                            + Math.round(naturalContentHeight / density) + "dp, available="
                            + Math.round(maxContentHeight / density) + "dp, original="
                            + Math.round(unscaledContentHeight / density) + "dp");
        }
        showPrayerPopupOverlay(panel, rows, anchor, width, height, focusOrder, safeX, safeY);
    }

    private String prayerPopup24Hour(String value) {
        if (value == null || value.trim().isEmpty()) return "--:--";
        try {
            java.text.SimpleDateFormat input = new java.text.SimpleDateFormat("h:mm a", Locale.US);
            input.setLenient(false);
            Date parsed = input.parse(value.trim());
            return parsed == null ? value : new java.text.SimpleDateFormat("HH:mm", Locale.US).format(parsed);
        } catch (Exception ignored) {
            return value;
        }
    }

    private TextView createPrayerPopupText(String text, float sizeSp, int color, boolean bold) {
        TextView view = new TextView(home);
        view.setText(text);
        view.setIncludeFontPadding(false);
        view.setLineSpacing(0f, 1f);
        view.setTextSize(sizeSp);
        view.setTextColor(color);
        view.setTypeface(home.getResources().getFont(R.font.inter), bold ? Typeface.BOLD : Typeface.NORMAL);
        view.setFontVariationSettings(bold ? "'wght' 650" : "'wght' 500");
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setShadowLayer(2 * density, 0, 1 * density, 0x99000000);
        return view;
    }

    private LinearLayout createPrayerPopupControlRow(String title, String description, String value) {
        LinearLayout row = new LinearLayout(home);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding((int) (9 * density), 0, (int) (9 * density), 0);
        row.setFocusable(true);
        row.setClickable(true);

        LinearLayout copy = new LinearLayout(home);
        copy.setOrientation(LinearLayout.VERTICAL);
        copy.setGravity(Gravity.CENTER_VERTICAL);
        TextView label = createPrayerPopupText(title, 11f, TvUiTokens.TEXT_PRIMARY, true);
        TextView detail = createPrayerPopupText(description, 8f, TvUiTokens.TEXT_SECONDARY, false);
        detail.setSingleLine(true);
        detail.setEllipsize(TextUtils.TruncateAt.END);
        copy.addView(label, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        copy.addView(detail, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(copy, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        TextView state = createPrayerPopupText(value, 10f, TvUiTokens.TEXT_PRIMARY, true);
        state.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        state.setMaxLines(1);
        state.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(state, new LinearLayout.LayoutParams(
                (int) (96 * density), ViewGroup.LayoutParams.MATCH_PARENT));
        return row;
    }

    /** The call to prayer for Maghrib, as it would come: the card and the chosen sound. */
    private void startAzanTest() {
        // When the card closes, the cursor comes back to the prayer timetable on Home.
        View timetable = home.findViewById(R.id.prayerHeader);
        View back = timetable != null && timetable.isFocusable() ? timetable : prayerPopupReturnAnchor;
        home.closeMenu(false);
        prayerPopupReturnAnchor = back;
        prayerPopupRestoreFocusPending = back != null;
        Intent azanIntent = new Intent(home, AzanActivity.class);
        azanIntent.putExtra("prayer", 4);
        azanIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        home.startActivity(azanIntent);
    }

    private void updateMiniSwitch(View track, View knob, boolean enabled) {
        GradientDrawable trackShape = new GradientDrawable();
        trackShape.setCornerRadius(999 * density);
        trackShape.setColor(enabled ? 0xFF269B68 : 0xFF69727D);
        trackShape.setStroke(Math.max(1, (int) density), enabled ? 0xCC70D99A : 0x889AA3AD);
        track.setBackground(trackShape);
        GradientDrawable knobShape = new GradientDrawable();
        knobShape.setShape(GradientDrawable.OVAL);
        knobShape.setColor(Color.WHITE);
        knob.setBackground(knobShape);
        knob.setTranslationX(enabled ? 11 * density : 0f);
    }

    private void updatePrayerPopupSwitch(View track, View knob, boolean enabled) {
        GradientDrawable trackShape = new GradientDrawable();
        trackShape.setShape(GradientDrawable.RECTANGLE);
        trackShape.setCornerRadius(999 * density);
        trackShape.setColor(enabled ? 0xFF269B68 : 0xFF69727D);
        trackShape.setStroke(Math.max(1, (int) density),
                enabled ? 0xCC70D99A : 0x889AA3AD);
        track.setBackground(trackShape);

        GradientDrawable knobShape = new GradientDrawable();
        knobShape.setShape(GradientDrawable.OVAL);
        knobShape.setColor(Color.WHITE);
        knobShape.setStroke(Math.max(1, (int) density), 0x66FFFFFF);
        knob.setBackground(knobShape);
        knob.setTranslationX(enabled ? 16 * density : 0f);
    }

    private void scalePrayerPopupVerticalLayout(View view, float scale) {
        if (view instanceof TextView) {
            TextView text = (TextView) view;
            float minimum = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 8f,
                    home.getResources().getDisplayMetrics());
            text.setTextSize(TypedValue.COMPLEX_UNIT_PX,
                    Math.max(minimum, text.getTextSize() * scale));
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                scalePrayerPopupVerticalLayout(group.getChildAt(i), scale);
            }
        }
        ViewGroup.LayoutParams params = view.getLayoutParams();
        if (params != null) {
            if (params.height > 0) params.height = Math.max(1, Math.round(params.height * scale));
            if (params instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) params;
                margins.topMargin = Math.round(margins.topMargin * scale);
                margins.bottomMargin = Math.round(margins.bottomMargin * scale);
            }
            view.setLayoutParams(params);
        }
        view.setPadding(view.getPaddingLeft(),
                Math.round(view.getPaddingTop() * scale),
                view.getPaddingRight(),
                Math.round(view.getPaddingBottom() * scale));
    }

    private void addPrayerPopupSpacing(LinearLayout rows) {
        View spacer = new View(home);
        spacer.setBackgroundColor(Color.TRANSPARENT);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, (int) density));
        lp.setMargins((int) (7 * density), 0,
                (int) (7 * density), (int) density);
        rows.addView(spacer, lp);
    }

    private String prayerPopupSoundLabel(String key, String[] keys, String[] labels) {
        for (int i = 0; i < keys.length; i++) {
            if (keys[i].equals(key)) return labels[i];
        }
        return labels[0];
    }

    private android.graphics.drawable.Drawable prayerPopupCardBackground(boolean selected) {
        // Quick Settings' capsule glass; the next prayer keeps its gold edge.
        return UniversalGlassMaterial.controlIdle(home, density, 10f, 0x662D3741,
                selected ? TvUiTokens.ISLAMIC_GOLD : 0x559EABB8);
    }

    private View findPrayerPopupDirectionalFocus(View current, List<View> focusables, int direction) {
        int[] from = new int[2];
        current.getLocationOnScreen(from);
        float cx = from[0] + current.getWidth() / 2f;
        float cy = from[1] + current.getHeight() / 2f;
        View best = null;
        double bestScore = Double.MAX_VALUE;
        for (View candidate : focusables) {
            if (candidate == current || !candidate.isShown() || !candidate.isEnabled()) continue;
            int[] to = new int[2];
            candidate.getLocationOnScreen(to);
            float dx = to[0] + candidate.getWidth() / 2f - cx;
            float dy = to[1] + candidate.getHeight() / 2f - cy;
            boolean horizontal = direction == KeyEvent.KEYCODE_DPAD_LEFT
                    || direction == KeyEvent.KEYCODE_DPAD_RIGHT;
            boolean inDirection = horizontal
                    ? (direction == KeyEvent.KEYCODE_DPAD_LEFT ? dx < -1 : dx > 1)
                    : (direction == KeyEvent.KEYCODE_DPAD_UP ? dy < -1 : dy > 1);
            if (!inDirection) continue;
            double primary = horizontal ? Math.abs(dx) : Math.abs(dy);
            double cross = horizontal ? Math.abs(dy) : Math.abs(dx);
            // Reject diagonal shortcuts across rows/sections; preserve the visual row/column lane.
            double crossLimit = horizontal
                    ? Math.max(current.getHeight(), candidate.getHeight()) * 0.75d
                    : Math.max(current.getWidth(), candidate.getWidth()) * 0.65d;
            if (cross > crossLimit) continue;
            double score = primary + cross * 1.8;
            if (score < bestScore) {
                bestScore = score;
                best = candidate;
            }
        }
        return best;
    }

    private void showPrayerPopupOverlay(FrameLayout panel, LinearLayout rows, View anchor,
                                        int width, int height, ArrayList<View> focusOrder,
                                        int safeX, int safeY) {
        home.menuReturnAction = null;
        // Glass background is applied before measurement so its insets cannot change the measured frame.
        Backdrop.watch(panel);
        home.glider.addCompanion(panel);

        // Horizontal placement follows the exact right edge of the Home prayer timetable.
        // Wi-Fi is only the vertical anchor; the Dock supplies a hard lower boundary.
        View prayerScheduleAnchor = home.findViewById(R.id.prayerTable);
        View topReference = home.findViewById(R.id.btnWifi);
        int rootOnScreen[] = new int[2];
        int scheduleOnScreen[] = new int[2];
        int topReferenceOnScreen[] = new int[2];
        home.root.getLocationOnScreen(rootOnScreen);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                width, height, Gravity.TOP | Gravity.RIGHT);

        if (prayerScheduleAnchor != null && prayerScheduleAnchor.isShown()
                && prayerScheduleAnchor.getWidth() > 0) {
            prayerScheduleAnchor.getLocationOnScreen(scheduleOnScreen);
            int scheduleRightInRoot = scheduleOnScreen[0] + prayerScheduleAnchor.getWidth() - rootOnScreen[0];
            lp.rightMargin = Math.max(0, home.root.getWidth() - scheduleRightInRoot);
        } else {
            lp.rightMargin = safeX + (int) (14 * density);
        }

        int referenceTop = safeY;
        if (topReference != null && topReference.isShown() && topReference.getHeight() > 0) {
            topReference.getLocationOnScreen(topReferenceOnScreen);
            referenceTop = topReferenceOnScreen[1] + topReference.getHeight()
                    - rootOnScreen[1] + Math.round(10 * density);
        }
        int dockTopInRoot = home.root.getHeight() - safeY;
        if (home.dockRecycler != null && home.dockRecycler.isShown() && home.dockRecycler.getHeight() > 0) {
            int[] dockPosition = new int[2];
            home.dockRecycler.getLocationOnScreen(dockPosition);
            dockTopInRoot = dockPosition[1] - rootOnScreen[1];
        }
        int bottomLimit = Math.max(referenceTop + 1, dockTopInRoot - Math.round(10 * density));
        int maxHeightBeforeDock = Math.max(1, bottomLimit - referenceTop);
        lp.height = Math.min(height, maxHeightBeforeDock);
        lp.topMargin = Math.max(safeY, referenceTop);
        home.root.addView(panel, lp);
        home.openMenu = panel;
        home.menuAnchor = anchor;
        prayerPopupReturnAnchor = anchor;
        prayerPopupRestoreFocusPending = false;

        // Popup owns focus while open. Only explicitly registered, visible controls are candidates;
        // the Home header and Dock are never included in the directional graph.
        // Quick Settings' moving glass cursor, inside this panel.
        Glider cursor = QuickSettingsDialog.installGliderIn(home, panel, new View[0], density);
        for (View target : focusOrder) {
            target.setFocusable(true);
            target.setFocusableInTouchMode(true);
            QuickSettingsDialog.addGliderControl(home, cursor, target, density, 10f);
            target.setOnFocusChangeListener((v, hasFocus) -> {
                if (!hasFocus || !v.isShown()) return;
                SoundEffects.playNav();
                QuickSettingsDialog.moveDialogGliderTo(v, cursor, density, 10f);
            });
            target.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() != KeyEvent.ACTION_DOWN) {
                    switch (keyCode) {
                        case KeyEvent.KEYCODE_DPAD_UP:
                        case KeyEvent.KEYCODE_DPAD_DOWN:
                        case KeyEvent.KEYCODE_DPAD_LEFT:
                        case KeyEvent.KEYCODE_DPAD_RIGHT:
                        case KeyEvent.KEYCODE_DPAD_CENTER:
                        case KeyEvent.KEYCODE_ENTER:
                        case KeyEvent.KEYCODE_NUMPAD_ENTER:
                        case KeyEvent.KEYCODE_BACK:
                        case KeyEvent.KEYCODE_ESCAPE:
                            return true;
                        default:
                            return false;
                    }
                }
                switch (keyCode) {
                    case KeyEvent.KEYCODE_DPAD_UP:
                    case KeyEvent.KEYCODE_DPAD_DOWN:
                    case KeyEvent.KEYCODE_DPAD_LEFT:
                    case KeyEvent.KEYCODE_DPAD_RIGHT: {
                        View next = findPrayerPopupDirectionalFocus(v, focusOrder, keyCode);
                        if (next != null && next != v) next.requestFocus();
                        return true;
                    }
                    case KeyEvent.KEYCODE_DPAD_CENTER:
                    case KeyEvent.KEYCODE_ENTER:
                    case KeyEvent.KEYCODE_NUMPAD_ENTER:
                        v.performClick();
                        return true;
                    case KeyEvent.KEYCODE_BACK:
                    case KeyEvent.KEYCODE_ESCAPE:
                        prayerPopupReturnAnchor = null;
                        prayerPopupRestoreFocusPending = false;
                        home.closeMenu(true);
                        return true;
                    default:
                        return false;
                }
            });
        }

        panel.setAlpha(0f);
        panel.setTranslationX(8 * density);
        Backdrop.follow(panel).alpha(1f).translationX(0f)
                .setDuration(home.reducedMotion ? 120 : 190)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.5f))
                .start();

        if (!focusOrder.isEmpty()) {
            waitForFirstMove(panel, focusOrder.get(0));
        }
    }

    /**
     * Opens without a cursor: the popup is there to be read. It holds the focus itself, so the remote
     * stays inside it, and the first move down or sideways brings the cursor to the azan switch.
     */
    private void waitForFirstMove(FrameLayout panel, View first) {
        panel.setDescendantFocusability(ViewGroup.FOCUS_BEFORE_DESCENDANTS);
        panel.setDefaultFocusHighlightEnabled(false);
        panel.setFocusable(true);
        panel.setFocusableInTouchMode(true);
        panel.setOnKeyListener((v, keyCode, event) -> {
            switch (keyCode) {
                case KeyEvent.KEYCODE_DPAD_DOWN:
                case KeyEvent.KEYCODE_DPAD_LEFT:
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (event.getAction() == KeyEvent.ACTION_DOWN) first.requestFocus();
                    return true;
                case KeyEvent.KEYCODE_DPAD_UP:
                case KeyEvent.KEYCODE_DPAD_CENTER:
                case KeyEvent.KEYCODE_ENTER:
                case KeyEvent.KEYCODE_NUMPAD_ENTER:
                    return true;
                default:
                    return false;
            }
        });
        panel.requestFocus();
    }
}
