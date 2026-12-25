package com.gathin.tvhome;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;

import java.io.IOException;
import java.util.function.Supplier;

/**
 * One sound for one card (the azan, its chime, the prayer for breaking the fast, the birthday tune), played on a thread of its own.
 *
 * <p>Opening a recording, and above all letting go of a player that has only just started, waits for the TV's
 * media service, on some TVs for seconds. Done on the main thread, that wait froze the card and Home with it when OK
 * was pressed right after the azan began. Here the card asks and goes on; only this thread waits, and it ends with
 * the sound.
 */
final class CardSound {
    /** Where the recording comes from. */
    interface Source {
        void into(MediaPlayer player) throws IOException;
    }

    /** Longer than this to open or let go is written to azan-log.txt. */
    private static final long SLOW_MS = 400;
    private static final int FADE_STEPS = 10;
    /** Replaced in tests by a player that is slow, as some TVs are. */
    static Supplier<MediaPlayer> players = MediaPlayer::new;

    private final Context app;
    private final String name;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final HandlerThread thread;
    private final Handler sound;
    private volatile boolean silent, closed;
    // Touched on the sound's own thread only.
    private MediaPlayer player;
    private AudioFocusRequest focus;

    /** {@code name} is for the log. */
    CardSound(Context context, String name) {
        app = context.getApplicationContext();
        this.name = name;
        thread = new HandlerThread("card-sound");
        thread.start();
        sound = new Handler(thread.getLooper());
    }

    /**
     * Takes the sound from whatever is playing ({@code gain}, an AudioManager focus gain) and plays {@code source}
     * once. {@code ended} or {@code failed} is heard on the main thread, and neither after {@link #mute} or {@link #close}.
     */
    void play(Source source, int gain, int contentType, Runnable ended, Runnable failed) {
        sound.post(() -> {
            if (closed || silent) return;
            long from = SystemClock.uptimeMillis();
            try {
                AudioAttributes attributes = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(contentType).build();
                focus = new AudioFocusRequest.Builder(gain).setAudioAttributes(attributes)
                        .setOnAudioFocusChangeListener(change -> { }).build();
                app.getSystemService(AudioManager.class).requestAudioFocus(focus);
                player = players.get();
                player.setAudioAttributes(attributes);
                source.into(player);
                player.setOnCompletionListener(p -> tell(ended));
                player.setOnErrorListener((p, what, extra) -> {
                    tell(failed);
                    return true;
                });
                player.prepare();
                // Closed or silenced while it was being opened: never heard.
                if (!closed && !silent) player.start();
            } catch (IOException | RuntimeException e) {
                tell(failed);
            }
            slow("opened", from);
        });
    }

    private void tell(Runnable what) {
        main.post(() -> {
            if (!closed && !silent) what.run();
        });
    }

    /** Silent at once, with the card still open. */
    void mute() {
        silent = true;
        sound.post(() -> {
            try {
                if (player != null) player.setVolume(0f, 0f);
            } catch (RuntimeException gone) {
                // Nothing was playing.
            }
        });
    }

    /** From {@code volume} down to silence over {@code ms}, then lets go. */
    void fadeOut(float volume, long ms) {
        for (int i = 1; i <= FADE_STEPS; i++) {
            float left = volume * (FADE_STEPS - i) / FADE_STEPS;
            sound.postDelayed(() -> {
                try {
                    if (player != null) player.setVolume(left, left);
                } catch (RuntimeException gone) {
                    // Nothing was playing.
                }
            }, ms * i / FADE_STEPS);
        }
        sound.postDelayed(this::close, ms);
    }

    /** Lets go of the player and gives the sound back, without the caller waiting for it. */
    void close() {
        if (closed) return;
        closed = true;
        sound.post(() -> {
            long from = SystemClock.uptimeMillis();
            try {
                if (player != null) player.release();
            } catch (RuntimeException gone) {
                // Let go already.
            }
            player = null;
            if (focus != null) app.getSystemService(AudioManager.class).abandonAudioFocusRequest(focus);
            focus = null;
            slow("let go", from);
            thread.quitSafely();
        });
    }

    Looper looper() {
        return thread.getLooper();
    }

    private void slow(String what, long from) {
        long took = SystemClock.uptimeMillis() - from;
        if (took >= SLOW_MS) Azan.note(app, name + " sound " + what + " in " + took + " ms");
    }
}
