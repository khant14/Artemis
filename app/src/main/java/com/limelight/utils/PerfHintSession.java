package com.limelight.utils;

import android.annotation.TargetApi;
import android.content.Context;
import android.os.Build;
import android.os.PerformanceHintManager;
import android.os.SystemClock;

import com.limelight.LimeLog;

// Android Dynamic Performance Framework (ADPF) session for the streaming decode/render threads.
// Reports per-frame decode latency against the frame interval so the power HAL keeps CPU clocks
// up for these threads, and sends an explicit load-up hint when a frame uses more than half of
// its budget. Well supported on Snapdragon/Samsung; a no-op where the HAL lacks ADPF.
@TargetApi(Build.VERSION_CODES.S)
public class PerfHintSession {
    private static final long LOAD_UP_HINT_INTERVAL_MS = 100;

    private final PerformanceHintManager.Session session;
    private final long targetNs;
    private long lastLoadUpMs;

    private PerfHintSession(PerformanceHintManager.Session session, long targetNs) {
        this.session = session;
        this.targetNs = targetNs;
    }

    public static PerfHintSession create(Context context, int[] tids, long targetNs) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || tids.length == 0) {
            return null;
        }
        try {
            PerformanceHintManager phm = context.getSystemService(PerformanceHintManager.class);
            if (phm == null || phm.getPreferredUpdateRateNanos() < 0) {
                LimeLog.info("ADPF not supported on this device");
                return null;
            }
            PerformanceHintManager.Session s = phm.createHintSession(tids, targetNs);
            if (s == null) {
                LimeLog.info("ADPF session could not be created");
                return null;
            }
            LimeLog.info("ADPF session created for " + tids.length + " threads, target " + targetNs / 1000 + " us");
            return new PerfHintSession(s, targetNs);
        } catch (Exception e) {
            LimeLog.warning("ADPF session failed: " + e);
            return null;
        }
    }

    public void report(long actualNs) {
        try {
            session.reportActualWorkDuration(Math.max(actualNs, 1));
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && actualNs > targetNs / 2) {
                long now = SystemClock.uptimeMillis();
                if (now - lastLoadUpMs > LOAD_UP_HINT_INTERVAL_MS) {
                    session.sendHint(PerformanceHintManager.Session.CPU_LOAD_UP);
                    lastLoadUpMs = now;
                }
            }
        } catch (Exception ignored) {
        }
    }

    public void close() {
        try {
            session.close();
        } catch (Exception ignored) {
        }
    }
}
