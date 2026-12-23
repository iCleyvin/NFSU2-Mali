package com.nfsu2.androidevolved;

import android.system.Os;
import android.system.OsConstants;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * How busy the busiest thread of this app is, in per cent of one core. A game held back by one thread shows a low CPU
 * share on eight cores: this is the number that tells. All threads are looked at every {@link #ALL_EVERY} readings, the
 * busiest few of them in between, so that measuring costs next to nothing.
 */
final class MeterThreads {
    static final int ALL_EVERY = 5, FEW = 4;

    private static final class Seen { long ticks, at; float share = -1; }

    private final File tasks;
    private final float ticksPerMs;
    private final Map<String, Seen> seen = new HashMap<>();
    private List<String> busiest = new ArrayList<>();
    private int round;
    private final byte[] text = new byte[512];

    MeterThreads() {
        this(new File("/proc/self/task"), Os.sysconf(OsConstants._SC_CLK_TCK) / 1000f);
    }

    MeterThreads(File tasks, float ticksPerMs) {
        this.tasks = tasks;
        this.ticksPerMs = ticksPerMs;
    }

    /** -1 until there are two readings of a thread, or if the system does not tell. */
    float next(long nowMs) {
        boolean all = round < 2 || round % ALL_EVERY == 0; // the first two say which are the busiest
        round++;
        String[] ids = all ? tasks.list() : null;
        List<String> look = ids == null ? busiest : Arrays.asList(ids);
        if (ids != null) seen.keySet().retainAll(look); // threads that ended
        float most = -1;
        List<String> known = new ArrayList<>();
        for (String id : look) {
            long ticks = ticks(id);
            if (ticks < 0) continue;
            Seen s = seen.get(id);
            if (s == null) seen.put(id, s = new Seen());
            else if (nowMs > s.at) {
                s.share = Math.min(100, 100f * (ticks - s.ticks) / ticksPerMs / (nowMs - s.at));
                most = Math.max(most, s.share);
            }
            s.ticks = ticks;
            s.at = nowMs;
            known.add(id);
        }
        if (all) {
            known.sort((a, b) -> Float.compare(seen.get(b).share, seen.get(a).share));
            busiest = new ArrayList<>(known.subList(0, Math.min(FEW, known.size())));
        }
        return most;
    }

    private long ticks(String id) {
        try (FileInputStream in = new FileInputStream(new File(tasks, id + "/stat"))) {
            return ticks(text, in.read(text));
        } catch (IOException ended) {
            return -1; // the thread ended between the list and here: nothing to say of it
        }
    }

    /** utime + stime of a /proc stat line. The name, in brackets, may hold spaces and brackets of its own. */
    static long ticks(byte[] line, int length) {
        int at = length - 1;
        while (at >= 0 && line[at] != ')') at--;
        if (at < 0) return -1;
        long sum = 0, number = 0;
        int field = 2; // the name was the second
        for (at += 2; at < length; at++) {
            byte c = line[at];
            if (c != ' ') {
                if (c >= '0' && c <= '9') number = number * 10 + c - '0';
                continue;
            }
            field++;
            if (field == 14 || field == 15) sum += number;
            if (field == 15) return sum;
            number = 0;
        }
        return -1;
    }
}
