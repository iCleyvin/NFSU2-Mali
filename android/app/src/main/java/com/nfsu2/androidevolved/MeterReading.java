package com.nfsu2.androidevolved;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Build;
import android.os.PowerManager;
import android.os.Process;
import android.os.SystemClock;
import android.system.Os;
import android.system.OsConstants;

import java.io.FileInputStream;
import java.io.IOException;

/** One second of play for the performance meter, with what Android lets every app know: the temperature and the power are
 *  the battery's, and the processor's share and the memory are this app's. */
public final class MeterReading {
    /** Android gives battery currents in µA, but some phones in mA. A phone that plays uses more than 10 mA: a smaller number
     *  means mA. While it charges that cannot be told, since a full battery takes next to nothing. */
    private static final int SMALLEST_MICROAMPS = 10000;
    /** From here on, a thread or the GPU has no time left: it is what holds the game back. */
    private static final float FULL = 90;
    /** A frame this many times longer than the others of its second is a stutter the player sees. */
    private static final float STUTTER = 2.5f;

    /** What holds the game back: nothing that can be told, the GPU, or one thread of the processor. */
    enum Limit { NONE, GPU, THREAD }

    final float fps, worstMs, cpu, battery, watts;
    /** The fps of the slowest 1 % of the last frames; -1: this game does not tell. */
    final float low;
    /** -1: this GPU does not tell. */
    final float gpu;
    /** The busiest thread, in per cent of one core; -1: not known (yet). */
    final float thread;
    /** Memory in use by the game, GB; -1: not known. */
    final float ram;
    final boolean charging;
    /** Android is slowing the phone down because of its temperature. */
    final boolean hot;
    /** Android is about to close apps for want of memory. */
    final boolean ramShort;
    /** The name of a custom GPU driver, or null. */
    final String driver;

    private MeterReading(float[] game, float cpu, float thread, float ram, boolean ramShort, boolean hot, Intent status, float amps, String driver) {
        fps = game[0];
        worstMs = game[1];
        gpu = game[2];
        low = game.length > 4 ? game[4] : -1;
        this.cpu = cpu;
        this.thread = thread;
        this.ram = ram;
        this.ramShort = ramShort;
        this.hot = hot;
        battery = status == null ? 0 : status.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f;
        charging = isPlugged(status);
        float volts = status == null ? 0 : status.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) / 1000f;
        watts = amps < 0 || volts <= 0 ? -1 : amps * volts;
        this.driver = driver;
    }

    /** Made-up readings, to show the meter on the screen where it is placed (MeterPlacementActivity). */
    static MeterReading sample(float fps) {
        return new MeterReading(fps);
    }

    private MeterReading(float fps) {
        this.fps = fps;
        worstMs = 21;
        low = 49;
        gpu = 64;
        cpu = 31;
        thread = 72;
        ram = 2.1f;
        battery = 34.5f;
        watts = 3.8f;
        charging = hot = ramShort = false;
        driver = null;
    }

    Limit limit() {
        return limit(frozen() ? -1 : gpu, thread);
    }

    /** The picture stands still: {@code worstMs} is for how long. What the GPU did is not known then. */
    boolean frozen() {
        return fps == 0 && worstMs >= Pulse.SILENT_MS;
    }

    static Limit limit(float gpu, float thread) {
        if (gpu >= FULL && gpu >= thread) return Limit.GPU;
        return thread >= FULL ? Limit.THREAD : Limit.NONE;
    }

    boolean stuttered() {
        return stuttered(fps, worstMs);
    }

    static boolean stuttered(float fps, float worstMs) {
        return fps > 0 && worstMs > STUTTER * 1000 / fps;
    }

    static long pages(byte[] line, int length) {
        long number = 0;
        boolean second = false;
        for (int i = 0; i < length; i++) {
            if (line[i] == ' ') {
                if (second) break;
                second = true;
            } else if (second) number = number * 10 + line[i] - '0';
        }
        return number;
    }

    private static boolean isPlugged(Intent status) {
        return status != null && status.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
    }

    /** The game tells of itself once a second, and a frozen game tells nothing: its last words are then not what happens. */
    static final class Pulse {
        static final long SILENT_MS = 2500;
        private static final long AGAIN_MS = 1000;
        private float number;
        private float[] last;
        private long newAt, saidAt;

        /** What there is to show now: the game's new reading, no frames at all once it is silent, or null for nothing new. */
        float[] next(float[] game, long now) {
            if (game != null && game[3] != number) {
                number = game[3];
                last = game;
                newAt = saidAt = now;
                return game;
            }
            if (last == null || now - newAt < SILENT_MS || now - saidAt < AGAIN_MS) return null;
            saidAt = now;
            float[] still = last.clone();
            still[0] = 0;
            still[1] = now - newAt;
            return still;
        }
    }

    /** Turns the game's readings into complete ones. Asks the system, so not on the thread that draws or takes the touches
     *  (MeterOverlay has one of its own for it). */
    static final class Source {
        private static final IntentFilter BATTERY = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        /** What changes slowly is asked for every so many readings. */
        private static final int SLOW_EVERY = 5;

        private final Context context;
        private final BatteryManager batteryManager;
        private final ActivityManager activityManager;
        private final PowerManager powerManager;
        private final ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
        private final MeterThreads threads = new MeterThreads();
        private final float pageGb = Os.sysconf(OsConstants._SC_PAGESIZE) / (1024f * 1024 * 1024);
        private final byte[] text = new byte[256];
        private final String driver;
        private final Pulse pulse = new Pulse();
        private boolean inMilliamps, hot;
        private int round;
        private Intent status;
        private long cpuTime = Process.getElapsedCpuTime(), time = SystemClock.elapsedRealtime();

        Source(Context context, String driver) {
            this.context = context;
            this.driver = driver;
            batteryManager = context.getSystemService(BatteryManager.class);
            activityManager = context.getSystemService(ActivityManager.class);
            powerManager = context.getSystemService(PowerManager.class);
        }

        /** {@code game}: fps, worst frame in ms, GPU % (-1: unknown), the number of the reading and, if the game tells it, the
         *  fps of its slowest 1 %. Returns null if there is nothing new to show. */
        MeterReading next(float[] told) {
            float[] game = pulse.next(told, SystemClock.elapsedRealtime());
            if (game == null) return null;
            if (round++ % SLOW_EVERY == 0) {
                status = context.registerReceiver(null, BATTERY);
                activityManager.getMemoryInfo(memory);
                hot = Build.VERSION.SDK_INT >= 29 && powerManager.getCurrentThermalStatus() >= PowerManager.THERMAL_STATUS_MODERATE;
            }
            return new MeterReading(game, cpu(), threads.next(SystemClock.elapsedRealtime()), ram(), memory.lowMemory, hot,
                status, amps(isPlugged(status)), driver);
        }

        private float cpu() {
            long cpuNow = Process.getElapsedCpuTime(), now = SystemClock.elapsedRealtime();
            float share = 100f * (cpuNow - cpuTime) / Math.max(1, now - time) / Runtime.getRuntime().availableProcessors();
            cpuTime = cpuNow;
            time = now;
            return Math.min(100, share);
        }

        /** The second number of statm: the pages of this app that are in memory now. */
        private float ram() {
            try (FileInputStream in = new FileInputStream("/proc/self/statm")) {
                return pages(text, in.read(text)) * pageGb;
            } catch (IOException notTold) {
                return -1; // the meter then leaves it out
            }
        }

        /** Phones do not agree on its sign either. -1: this phone does not tell. */
        private float amps(boolean charging) {
            int current = batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
            if (current == Integer.MIN_VALUE) return -1;
            float size = Math.abs((float) current);
            if (!charging && size > 0) inMilliamps = size < SMALLEST_MICROAMPS;
            return size / (inMilliamps ? 1e3f : 1e6f);
        }
    }
}
