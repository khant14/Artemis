package com.limelight.utils;

import android.os.SystemClock;
import android.util.Log;
import android.view.InputEvent;

/**
 * Perf-test builds only: measures how long input events wait between the kernel timestamp and
 * the moment the app handles them (UI-thread dispatch delay). Logged once a second as ArtemisPerf.
 */
public final class InputLatencyProbe {
    private static final boolean ENABLED = com.limelight.BuildConfig.PERF_PROBE;
    private static long windowStart, sumUs, maxUs;
    private static int count;

    public static void onEvent(InputEvent event) {
        if (!ENABLED || event == null) return;
        long nowNs = SystemClock.uptimeMillis() * 1000L; // eventTime is ms resolution
        long delayUs = nowNs - event.getEventTime() * 1000L;
        if (delayUs < 0 || delayUs > 1_000_000) return;
        synchronized (InputLatencyProbe.class) {
            sumUs += delayUs;
            count++;
            if (delayUs > maxUs) maxUs = delayUs;
            long now = SystemClock.uptimeMillis();
            if (windowStart == 0) windowStart = now;
            if (now - windowStart >= 1000) {
                Log.i("ArtemisPerf", String.format(java.util.Locale.US, "input events=%d dispatchDelay avg=%.1fms max=%.1fms",
                        count, sumUs / 1000.0 / count, maxUs / 1000.0));
                windowStart = now; sumUs = 0; maxUs = 0; count = 0;
            }
        }
    }
}
