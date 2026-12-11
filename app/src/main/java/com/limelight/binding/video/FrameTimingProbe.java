package com.limelight.binding.video;

import android.util.Log;

/**
 * Lock-light per-frame timing tracker keyed by presentation timestamp.
 *
 * Replaces an unbounded, non-thread-safe LongSparseArray of boxed Longs. Frames dropped by the
 * renderer simply age out of the fixed ring instead of leaking. Also collects per-second
 * histograms (decode time and receive->display latency) that are logged under the
 * "ArtemisPerf" tag when enabled, so before/after builds can be compared from logcat.
 */
final class FrameTimingProbe {
    private static final int SLOTS = 128; // power of two
    private static final String TAG = "ArtemisPerf";

    private final long[] ptsUs = new long[SLOTS];
    private final long[] enqueueNs = new long[SLOTS];
    private final long[] receiveMs = new long[SLOTS];
    private final long[] decodedNs = new long[SLOTS];
    private int writePos;

    // Per-window stats (guarded by this)
    private final Window win = new Window();
    final boolean logEnabled;

    FrameTimingProbe(boolean logEnabled) {
        this.logEnabled = logEnabled;
        java.util.Arrays.fill(ptsUs, Long.MIN_VALUE);
    }

    synchronized void onQueued(long pts, long enqNs, long rxMs) {
        int i = writePos;
        ptsUs[i] = pts;
        enqueueNs[i] = enqNs;
        receiveMs[i] = rxMs;
        decodedNs[i] = 0;
        writePos = (i + 1) & (SLOTS - 1);
    }

    private int find(long pts) {
        // Search backwards from the newest entry; the match is almost always within a few slots.
        int i = (writePos - 1) & (SLOTS - 1);
        for (int n = 0; n < SLOTS; n++) {
            if (ptsUs[i] == pts) return i;
            i = (i - 1) & (SLOTS - 1);
        }
        return -1;
    }

    /** @return decode time in ns, or -1 if unknown. */
    synchronized long onDecoded(long pts, long nowNs) {
        int i = find(pts);
        if (i < 0 || enqueueNs[i] == 0) return -1;
        long d = nowNs - enqueueNs[i];
        decodedNs[i] = nowNs;
        if (logEnabled) win.decode.add(d);
        return d;
    }

    synchronized void onRendered(long pts, long renderNs) {
        if (!logEnabled) return;
        int i = find(pts);
        if (i < 0) return;
        // Clock domains: receiveMs is uptimeMillis, renderNs is System.nanoTime(); both CLOCK_MONOTONIC.
        long rx2disp = renderNs - receiveMs[i] * 1_000_000L;
        if (rx2disp > 0 && rx2disp < 1_000_000_000L) win.rxToDisplay.add(rx2disp);
        if (decodedNs[i] != 0) {
            long dec2disp = renderNs - decodedNs[i];
            if (dec2disp > 0 && dec2disp < 1_000_000_000L) win.decodeToDisplay.add(dec2disp);
        }
        win.rendered++;
    }

    synchronized void onDropped() { if (logEnabled) win.dropped++; }

    synchronized void onLoopIteration() { if (logEnabled) win.loopIters++; }

    synchronized void flushLog(String extra) {
        if (!logEnabled) return;
        Log.i(TAG, "dec=" + win.decode.summary()
                + " rx2disp=" + win.rxToDisplay.summary()
                + " dec2disp=" + win.decodeToDisplay.summary()
                + " rendered=" + win.rendered
                + " dropped=" + win.dropped
                + " loops=" + win.loopIters
                + (extra != null ? " " + extra : ""));
        win.reset();
    }

    private static final class Window {
        final Hist decode = new Hist();
        final Hist rxToDisplay = new Hist();
        final Hist decodeToDisplay = new Hist();
        int rendered, dropped;
        long loopIters;

        void reset() {
            decode.reset(); rxToDisplay.reset(); decodeToDisplay.reset();
            rendered = 0; dropped = 0; loopIters = 0;
        }
    }

    /** Fixed-size sample buffer; computes avg/p95/max over at most 256 samples. */
    private static final class Hist {
        final long[] v = new long[256];
        int n;
        long sum, max;

        void add(long x) {
            if (n < v.length) v[n] = x;
            n++;
            sum += x;
            if (x > max) max = x;
        }

        void reset() { n = 0; sum = 0; max = 0; }

        String summary() {
            if (n == 0) return "-";
            int m = Math.min(n, v.length);
            long[] c = java.util.Arrays.copyOf(v, m);
            java.util.Arrays.sort(c);
            long p95 = c[Math.min(m - 1, (int) (m * 0.95))];
            return String.format(java.util.Locale.US, "%.2f/%.2f/%.2f",
                    sum / (double) n / 1e6, p95 / 1e6, max / 1e6);
        }
    }
}
