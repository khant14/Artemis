package com.limelight.utils;

import android.annotation.TargetApi;
import android.content.Context;
import android.os.Build;
import android.os.PerformanceHintManager;

import com.limelight.LimeLog;

// Android Dynamic Performance Framework (ADPF) session for the streaming decode/render threads.
// Reports per-frame decode latency against the frame interval so the power HAL keeps CPU clocks
// up for these threads. Well supported on Snapdragon/Samsung; a no-op where the HAL lacks ADPF.
@TargetApi(Build.VERSION_CODES.S)
public class PerfHintSession {
    private final PerformanceHintManager.Session session;
    private PerfHintSession(PerformanceHintManager.Session session) {
        this.session = session;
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
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                // Latency matters more than power for these threads
                s.setPreferPowerEfficiency(false);
            }
            LimeLog.info("ADPF session created for " + tids.length + " threads, target " + targetNs / 1000 + " us");
            return new PerfHintSession(s);
        } catch (Exception e) {
            LimeLog.warning("ADPF session failed: " + e);
            return null;
        }
    }

    public void report(long actualNs) {
        try {
            session.reportActualWorkDuration(Math.max(actualNs, 1));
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
