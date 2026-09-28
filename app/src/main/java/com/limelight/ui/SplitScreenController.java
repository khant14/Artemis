package com.limelight.ui;

import android.app.Activity;
import android.graphics.Rect;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;

import androidx.core.content.ContextCompat;
import androidx.core.util.Consumer;
import androidx.window.java.layout.WindowInfoTrackerCallbackAdapter;
import androidx.window.layout.DisplayFeature;
import androidx.window.layout.FoldingFeature;
import androidx.window.layout.WindowInfoTracker;
import androidx.window.layout.WindowLayoutInfo;

import com.limelight.LimeLog;

/**
 * Foldable split screen: the stream occupies the top part of the window and the on-screen
 * controls (virtual gamepad / keyboard) are confined to the bottom part.
 *
 * ALWAYS   - split the window in half whenever streaming
 * TABLETOP - split at the hinge while a foldable is half-opened with a horizontal fold
 *            (e.g. Galaxy Z Fold "Flex mode"), full screen otherwise
 */
public class SplitScreenController implements Consumer<WindowLayoutInfo> {
    public enum Mode { OFF, ALWAYS, TABLETOP }

    public interface Listener {
        // area is null when the split is removed
        void onControlsAreaChanged(FrameLayout area, int width, int height);
    }

    private final Activity activity;
    private final FrameLayout root;
    private final View stream;
    private final Mode mode;
    private final Listener listener;
    private final FrameLayout controlsArea;
    private final FrameLayout.LayoutParams originalStreamParams;

    private WindowInfoTrackerCallbackAdapter tracker;
    private int appliedTop = -1, appliedBottom = -1, appliedWidth = -1;
    private Rect hingeBounds;

    public SplitScreenController(Activity activity, FrameLayout root, View stream, Mode mode, Listener listener) {
        this.activity = activity;
        this.root = root;
        this.stream = stream;
        this.mode = mode;
        this.listener = listener;

        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) stream.getLayoutParams();
        originalStreamParams = new FrameLayout.LayoutParams(lp);

        controlsArea = new FrameLayout(activity);
        controlsArea.setVisibility(View.GONE);
        root.addView(controlsArea, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, 0, Gravity.BOTTOM));

        // Re-evaluate on fold/unfold and rotation
        root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, orr, ob) -> {
            if (r - l != orr - ol || b - t != ob - ot) {
                v.post(this::update);
            }
        });
    }

    public boolean isActive() {
        return appliedTop > 0;
    }

    public FrameLayout getControlsArea() {
        return isActive() ? controlsArea : null;
    }

    public int getControlsWidth() {
        return appliedWidth;
    }

    public int getControlsHeight() {
        return appliedBottom;
    }

    public void start() {
        if (mode == Mode.TABLETOP) {
            tracker = new WindowInfoTrackerCallbackAdapter(WindowInfoTracker.getOrCreate(activity));
            tracker.addWindowLayoutInfoListener(activity, ContextCompat.getMainExecutor(activity), this);
        }
        root.post(this::update);
    }

    public void stop() {
        if (tracker != null) {
            tracker.removeWindowLayoutInfoListener(this);
            tracker = null;
        }
    }

    @Override
    public void accept(WindowLayoutInfo info) {
        hingeBounds = null;
        for (DisplayFeature feature : info.getDisplayFeatures()) {
            if (feature instanceof FoldingFeature) {
                FoldingFeature fold = (FoldingFeature) feature;
                if (fold.getState() == FoldingFeature.State.HALF_OPENED &&
                        fold.getOrientation() == FoldingFeature.Orientation.HORIZONTAL) {
                    hingeBounds = fold.getBounds();
                }
            }
        }
        update();
    }

    private void update() {
        int width = root.getWidth();
        int height = root.getHeight();
        if (width <= 0 || height <= 0) {
            return;
        }

        if (mode == Mode.ALWAYS) {
            apply(width, height / 2, height - height / 2);
        }
        else if (mode == Mode.TABLETOP && hingeBounds != null) {
            // Feature bounds are in window coordinates
            int[] loc = new int[2];
            root.getLocationInWindow(loc);
            int top = hingeBounds.top - loc[1];
            int bottom = height - (hingeBounds.bottom - loc[1]);
            if (top > 0 && bottom > 0) {
                apply(width, top, bottom);
            }
            else {
                unsplit();
            }
        }
        else {
            unsplit();
        }
    }

    private void apply(int width, int top, int bottom) {
        if (top == appliedTop && bottom == appliedBottom && width == appliedWidth) {
            return;
        }
        appliedTop = top;
        appliedBottom = bottom;
        appliedWidth = width;
        LimeLog.info("Split screen: stream " + width + "x" + top + ", controls " + width + "x" + bottom);

        FrameLayout.LayoutParams sp = (FrameLayout.LayoutParams) stream.getLayoutParams();
        sp.height = top;
        sp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        stream.setLayoutParams(sp);

        FrameLayout.LayoutParams cp = (FrameLayout.LayoutParams) controlsArea.getLayoutParams();
        cp.height = bottom;
        controlsArea.setLayoutParams(cp);
        controlsArea.setVisibility(View.VISIBLE);
        controlsArea.bringToFront();

        listener.onControlsAreaChanged(controlsArea, width, bottom);
    }

    private void unsplit() {
        if (appliedTop < 0) {
            return;
        }
        appliedTop = appliedBottom = appliedWidth = -1;
        LimeLog.info("Split screen: off");

        stream.setLayoutParams(new FrameLayout.LayoutParams(originalStreamParams));
        controlsArea.setVisibility(View.GONE);

        listener.onControlsAreaChanged(null, 0, 0);
    }
}
