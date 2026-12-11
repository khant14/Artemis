package com.limelight.binding.video;

import android.annotation.TargetApi;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Process;
import android.view.Choreographer;

/**
 * Follows the display's vsync timeline (Android 13+) so decoded frames can be given one
 * display refresh each. Reads the expected presentation time and buffer deadline that
 * SurfaceFlinger predicts for the next frame, on a small dedicated looper thread.
 */
@TargetApi(33)
final class VsyncTracker implements Choreographer.VsyncCallback {
    private final HandlerThread thread = new HandlerThread("Video - Vsync", Process.THREAD_PRIORITY_URGENT_DISPLAY);
    private volatile boolean running = true;

    // Latest prediction: present time and queue deadline of the preferred timeline, and the period
    private volatile long presentNs, deadlineNs, periodNs;

    VsyncTracker() {
        thread.start();
        new Handler(thread.getLooper()).post(() -> Choreographer.getInstance().postVsyncCallback(this));
    }

    @Override
    public void onVsync(Choreographer.FrameData data) {
        if (!running) return;
        Choreographer.FrameTimeline[] tl = data.getFrameTimelines();
        Choreographer.FrameTimeline pref = data.getPreferredFrameTimeline();
        if (tl.length > 1) {
            long p = tl[1].getExpectedPresentationTimeNanos() - tl[0].getExpectedPresentationTimeNanos();
            if (p > 4_000_000 && p < 50_000_000) periodNs = p;
        }
        deadlineNs = pref.getDeadlineNanos();
        presentNs = pref.getExpectedPresentationTimeNanos();
        Choreographer.getInstance().postVsyncCallback(this);
    }

    boolean ready() { return periodNs > 0 && presentNs > 0; }
    long periodNs() { return periodNs; }

    /**
     * Expected presentation time of the earliest refresh whose queue deadline is still at
     * least marginNs after nowNs.
     */
    long earliestPresentNs(long nowNs, long marginNs) {
        long per = periodNs, d0 = deadlineNs, p0 = presentNs;
        long k = Math.floorDiv(nowNs + marginNs - d0 + per - 1, per);
        return p0 + k * per;
    }

    void stop() {
        running = false;
        thread.quitSafely();
    }
}
