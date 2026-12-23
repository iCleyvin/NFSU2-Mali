package com.nfsu2.androidevolved;

import android.app.Activity;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Process;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.PopupWindow;

import java.util.Collections;
import java.util.List;

/**
 * The performance meter over a game: a small window of its own that takes no touches. The game's activity makes it with the
 * player's choices, shows it when it has the focus and hides it when it leaves the front; hidden, nothing of it runs. What it
 * asks the system is asked on a thread of its own, so the game's never wait for it. The same file in every port but its
 * package.
 */
public final class MeterOverlay {
    /** The game's side: fps, worst frame in ms, GPU % (-1: unknown), the number of the reading and, if it is known, the fps
     *  of the slowest 1 %. Null while there is none. Called on the meter's thread. */
    public interface Game { float[] reading(); }

    /** The touch buttons on the screen now, {left, top, right, bottom}: the meter keeps clear of them. */
    public interface Buttons { List<float[]> shown(); }

    private static final long LOOK_MS = 250;

    private final Activity activity;
    private final Game game;
    private final MeterView meter;
    private final MeterPlacement place;
    private final String design, size, driver;
    private final PopupWindow window;
    private final Handler main;
    private Buttons buttons = Collections::emptyList;
    private HandlerThread thread;
    private int x, y;

    /** Null when the player has the meter off. {@code place}, {@code spot}, {@code size} and {@code driver} may be null. */
    public static MeterOverlay create(Activity activity, String design, String place, String spot, String size, String driver, Game game) {
        if (!MeterView.isDesign(design)) return null;
        return new MeterOverlay(activity, design, MeterPlacement.of(design, place, spot), size, driver, game);
    }

    private MeterOverlay(Activity activity, String design, MeterPlacement place, String size, String driver, Game game) {
        this.activity = activity;
        this.design = design;
        this.place = place;
        this.size = size;
        this.driver = driver;
        this.game = game;
        main = new Handler(activity.getMainLooper());
        meter = MeterView.create(activity, design, size);
        if (meter instanceof MeterLine) ((MeterLine) meter).putAtBottom(place.atBottom());
        window = new PopupWindow(meter, place.line ? ViewGroup.LayoutParams.MATCH_PARENT : ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT);
        window.setTouchable(false);
        window.setClippingEnabled(false);
    }

    public MeterOverlay keepClearOf(Buttons buttons) {
        this.buttons = buttons;
        return this;
    }

    /** The height of the line when it is at that edge, for the touch buttons to leave it free; otherwise 0. */
    public int lineAtTheTop() { return place.line && place.atTopEdge() ? MeterLine.heightIn(activity, size) : 0; }

    public int lineAtTheBottom() { return place.line && place.atBottomEdge() ? MeterLine.heightIn(activity, size) : 0; }

    /** From onWindowFocusChanged(true): before that the activity has no window to put it on. */
    public void show() {
        if (window.isShowing() || activity.isFinishing()) return;
        corner();
        window.showAtLocation(activity.getWindow().getDecorView(), Gravity.TOP | Gravity.LEFT, x, y);
        log();
        thread = new HandlerThread("meter", Process.THREAD_PRIORITY_BACKGROUND);
        thread.start();
        new Look(new Handler(thread.getLooper()), thread).run.run();
    }

    /** From onPause. */
    public void hide() {
        if (thread != null) thread.quit();
        thread = null;
        main.removeCallbacksAndMessages(null);
        if (window.isShowing()) window.dismiss();
    }

    /** The looking of one time on screen: it ends with its thread. */
    private final class Look {
        private final MeterReading.Source source = new MeterReading.Source(activity, driver);
        final Runnable run;

        Look(Handler handler, HandlerThread mine) {
            run = new Runnable() {
                @Override public void run() {
                    if (Thread.currentThread() == mine) {
                        MeterReading reading = source.next(game.reading());
                        if (reading != null) main.post(() -> { if (thread == mine) say(reading); });
                    }
                    handler.postDelayed(this, LOOK_MS);
                }
            };
        }
    }

    private void say(MeterReading reading) {
        int oldX = x, oldY = y;
        corner(); // the screen may have turned, or a touch button come out
        if (oldX != x || oldY != y) {
            window.update(x, y, -1, -1);
            log();
        }
        meter.show(reading);
    }

    private void corner() {
        View screen = activity.getWindow().getDecorView();
        meter.measure(View.MeasureSpec.makeMeasureSpec(screen.getWidth(), place.line ? View.MeasureSpec.EXACTLY : View.MeasureSpec.AT_MOST),
            View.MeasureSpec.UNSPECIFIED);
        float[] at = place.where(screen, meter.getMeasuredWidth(), meter.getMeasuredHeight(), buttons.shown());
        x = Math.round(at[0]);
        y = Math.round(at[1]);
    }

    private void log() {
        View screen = activity.getWindow().getDecorView();
        Log.i("Meter", "meter: " + design + " at place " + place.name + " " + place.spot() + ", " + meter.getMeasuredWidth() + "x"
            + meter.getMeasuredHeight() + " at " + x + "," + y + " on " + screen.getWidth() + "x" + screen.getHeight());
    }
}
