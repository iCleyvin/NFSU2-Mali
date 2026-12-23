package com.nfsu2.androidevolved;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.format.DateFormat;
import android.util.DisplayMetrics;
import android.view.View;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** What the designs of the performance meter share: the values, the graph of the last seconds, the colours and our
 *  mark. They are drawn again with every new reading, once per second, and take no touches. */
public abstract class MeterView extends View {
    public static final String OFF = "off", SMALL = "small", LINE = "line", BOX = "box";
    /** Its sizes: the usual one, and larger ones for a television or a small screen far from the eyes. */
    public static final String[] SIZES = { "normal", "large", "largest" };
    private static final float LARGEST = 1.75f;
    /** The box never takes more than half the width of the screen: on a small one, as a game console's gamepad, the larger
     *  sizes grow less. */
    private static final float WIDEST = 0.5f;

    static final int BACKGROUND = 0xD90A1220, BLUE = 0xFF2E9BFF, TEXT = 0xFFF2F6FA, DIM = 0xFF8FA3BA;
    /** What needs a look: what holds the game back, a stutter, too little memory, a phone that slows down for its heat. */
    static final int ALERT = 0xFFFFB02E, HOT = 0xFFFF5A4F;
    private static final int SECONDS = 40; // of the graph and of the average
    private static final float MARK_GAP = 80; // degrees open on the right of the C

    static final class Value {
        final String name, value;
        final int color, valueColor;
        Value(String name, int color, String value) { this(name, color, value, TEXT); }
        Value(String name, int color, String value, int valueColor) {
            this.name = name;
            this.color = color;
            this.value = value;
            this.valueColor = valueColor;
        }
    }

    protected final float dp;
    private MeterReading last;
    private final float[] history = new float[SECONDS];
    private final boolean[] stutters = new boolean[SECONDS];
    private int count, next;
    private final Paint letters = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path graph = new Path();
    private final RectF arc = new RectF();

    MeterView(Context context, float scale) {
        super(context);
        dp = context.getResources().getDisplayMetrics().density * scale;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeJoin(Paint.Join.ROUND);
        line.setStrokeCap(Paint.Cap.ROUND);
    }

    static float scale(Context context, String size) {
        DisplayMetrics screen = context.getResources().getDisplayMetrics();
        return scale(size, Math.max(screen.widthPixels, screen.heightPixels) / screen.density);
    }

    /** The sizes in even steps up to the largest that fits; {@code width}: the screen's, held sideways, in dp. */
    static float scale(String size, float width) {
        float largest = Math.min(LARGEST, WIDEST * width / MeterBox.WIDTH_DP);
        if (largest <= 1) return largest;
        return 1 + (largest - 1) * Math.max(0, Arrays.asList(SIZES).indexOf(size)) / (SIZES.length - 1);
    }

    /** {@code size}: one of SIZES; null or an unknown one is the usual size. */
    static MeterView create(Context context, String design, String size) {
        float scale = scale(context, size);
        switch (design) {
            case LINE: return new MeterLine(context, scale);
            case BOX: return new MeterBox(context, scale);
            default: return new MeterSmall(context, scale);
        }
    }

    /** False for OFF and for what is not a design. */
    static boolean isDesign(String design) {
        return SMALL.equals(design) || LINE.equals(design) || BOX.equals(design);
    }

    final void show(MeterReading reading) {
        last = reading;
        history[next] = reading.fps;
        stutters[next] = reading.stuttered();
        next = (next + 1) % SECONDS;
        count = Math.min(count + 1, SECONDS);
        invalidate();
    }

    @Override
    protected final void onDraw(Canvas canvas) {
        if (last == null) return;
        int saved = canvas.save(); // a design may move the canvas
        drawMeter(canvas);
        canvas.restoreToCount(saved);
    }

    protected abstract void drawMeter(Canvas canvas);

    protected final String fps() {
        return String.format(Locale.US, last.fps >= 100 ? "%.0f" : "%.1f", last.fps);
    }

    protected final String wholeFps() {
        return Integer.toString(Math.round(last.fps));
    }

    /** A game that stands still is in red. */
    protected final int fpsColor() {
        return last.frozen() ? HOT : TEXT;
    }

    /** No wider than four digits, however long it was. */
    static String frame(float ms) {
        return ms < 9999.5f ? Integer.toString(Math.round(ms)) : Math.round(ms / 1000) + "s";
    }

    protected final String time() {
        return DateFormat.getTimeFormat(getContext()).format(new Date());
    }

    /** The most useful first: a narrow screen leaves out the last ones. What this phone does not tell is not shown. */
    protected final List<Value> values() {
        MeterReading.Limit limit = last.limit();
        List<Value> all = new ArrayList<>();
        if (last.low >= 0) all.add(new Value("1%", 0xFFE6EDF5, Integer.toString(Math.round(last.low))));
        all.add(new Value("MS", 0xFF9AA7B8, frame(last.worstMs), last.frozen() ? HOT : last.stuttered() ? ALERT : TEXT));
        if (last.gpu >= 0) all.add(new Value("GPU", 0xFF4FC3F7, last.frozen() ? "–" : Math.round(last.gpu) + "%", limit == MeterReading.Limit.GPU ? ALERT : TEXT));
        all.add(new Value("CPU", 0xFFFFD54F, Math.round(last.cpu) + "%"));
        if (last.thread >= 0) all.add(new Value(getContext().getString(R.string.meter_thread), 0xFFFFD54F, Math.round(last.thread) + "%",
            limit == MeterReading.Limit.THREAD ? ALERT : TEXT));
        if (last.ram > 0) all.add(new Value("RAM", 0xFFCE93D8, String.format(Locale.US, "%.1fG", last.ram), last.ramShort ? HOT : TEXT));
        if (last.battery > 0) all.add(new Value("BAT", 0xFFFF8A65, Math.round(last.battery) + "°", last.hot ? HOT : TEXT));
        if (last.watts >= 0) all.add(new Value("W", 0xFF81C784, (last.charging ? "+" : "") + String.format(Locale.US, "%.1f", last.watts)));
        if (last.driver != null) all.add(new Value("DRV", DIM, last.driver));
        return all;
    }

    protected final String averageFps() {
        return String.format(Locale.US, "%.1f", average());
    }

    private float average() {
        float sum = 0;
        for (int i = 0; i < count; i++) sum += history[i];
        return sum / count;
    }

    protected final void drawGraph(Canvas canvas, float left, float top, float right, float bottom) {
        if (count < 2) return;
        float highest = 30;
        for (int i = 0; i < count; i++) highest = Math.max(highest, history[i]);
        graph.reset();
        float step = (right - left) / (SECONDS - 1);
        for (int i = 0; i < count; i++) {
            float x = right - (count - 1 - i) * step;
            float y = bottom - (bottom - top) * history[(next - count + i + SECONDS) % SECONDS] / highest;
            if (i == 0) graph.moveTo(x, y); else graph.lineTo(x, y);
        }
        line.setColor(BLUE);
        line.setStrokeWidth(1.4f * dp);
        canvas.drawPath(graph, line);
        letters.setColor(ALERT); // a dot below each second that stuttered
        for (int i = 0; i < count; i++)
            if (stutters[(next - count + i + SECONDS) % SECONDS]) canvas.drawCircle(right - (count - 1 - i) * step, bottom, 1.3f * dp, letters);
    }

    /** Our mark, as wide as it is high: a C with a blue dot in the middle. */
    protected final void drawMark(Canvas canvas, float left, float top, float size) {
        float stroke = size * 0.22f, radius = (size - stroke) / 2, x = left + size / 2, y = top + size / 2;
        line.setColor(TEXT);
        line.setStrokeWidth(stroke);
        arc.set(x - radius, y - radius, x + radius, y + radius);
        canvas.drawArc(arc, MARK_GAP / 2, 360 - MARK_GAP, false, line);
        letters.setColor(BLUE);
        canvas.drawCircle(x, y, size * 0.16f, letters);
    }

    /** Draws a text (its size in sp) and returns its width. */
    protected final float drawText(Canvas canvas, String s, float x, float baseline, float size, int color, Typeface face) {
        float width = widthOf(s, size, face);
        letters.setColor(color);
        canvas.drawText(s, x, baseline, letters);
        return width;
    }

    protected final float widthOf(String s, float size, Typeface face) {
        letters.setTextSize(size * dp); // not the phone's text size: it would not fit its place
        letters.setTypeface(face);
        return letters.measureText(s);
    }
}
