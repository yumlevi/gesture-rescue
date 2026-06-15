package dev.codex.gesturerescue;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;

public class RescueAccessibilityService extends AccessibilityService {
    private static final int ACTION_NONE = 0;
    private static final int ACTION_BACK = 1;
    private static final int ACTION_HOME = 2;
    private static final int ACTION_RECENTS = 3;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private WindowManager windowManager;
    private DisplayManager displayManager;
    private View leftEdge;
    private View rightEdge;
    private View bottomEdge;
    private View bottomLeftCorner;
    private int touchSlop;
    private final DisplayManager.DisplayListener displayListener = new DisplayManager.DisplayListener() {
        @Override
        public void onDisplayAdded(int displayId) {
            reinstallGestureZonesSoon();
        }

        @Override
        public void onDisplayRemoved(int displayId) {
            reinstallGestureZonesSoon();
        }

        @Override
        public void onDisplayChanged(int displayId) {
            reinstallGestureZonesSoon();
        }
    };

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        AccessibilityServiceInfo info = getServiceInfo();
        if (info != null) {
            info.eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                    | AccessibilityEvent.TYPE_WINDOWS_CHANGED;
            info.feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC;
            info.flags = AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS;
            setServiceInfo(info);
        }

        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        displayManager = (DisplayManager) getSystemService(DISPLAY_SERVICE);
        if (displayManager != null) {
            displayManager.registerDisplayListener(displayListener, handler);
        }
        touchSlop = ViewConfiguration.get(this).getScaledTouchSlop();
        installGestureZones();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        reinstallGestureZonesSoon();
    }

    @Override
    public void onDestroy() {
        if (displayManager != null) {
            displayManager.unregisterDisplayListener(displayListener);
        }
        removeGestureZones();
        super.onDestroy();
    }

    private void reinstallGestureZonesSoon() {
        handler.removeCallbacksAndMessages(null);
        handler.postDelayed(this::installGestureZones, 250);
    }

    private void installGestureZones() {
        if (windowManager == null) {
            return;
        }
        removeGestureZones();

        Configuration configuration = getResources().getConfiguration();
        boolean landscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE;
        boolean wideDisplay = configuration.smallestScreenWidthDp >= 600;
        int displayWidth = getResources().getDisplayMetrics().widthPixels;
        int displayHeight = getResources().getDisplayMetrics().heightPixels;
        int edgeWidth = dp(landscape || wideDisplay ? 14 : 18);
        int bottomHeight = dp(landscape ? 20 : 28);
        int cornerWidth = dp(wideDisplay ? 120 : 96);
        int cornerHeight = dp(landscape ? 40 : 52);
        int resizeExclusionWidth = Math.max(displayWidth / 4, dp(wideDisplay ? 160 : 120));
        int resizeExclusionHeight = dp(landscape ? 84 : 96);
        int bottomGestureWidth = Math.max(1, displayWidth - resizeExclusionWidth);
        int rightGestureHeight = Math.max(1, displayHeight - resizeExclusionHeight);

        leftEdge = zoneView(new EdgeSwipeListener(true));
        rightEdge = zoneView(new EdgeSwipeListener(false));
        bottomEdge = zoneView(new BottomSwipeListener());
        bottomLeftCorner = zoneView(new BottomSwipeListener());

        windowManager.addView(leftEdge, params(edgeWidth, WindowManager.LayoutParams.MATCH_PARENT,
                Gravity.START | Gravity.TOP));
        windowManager.addView(rightEdge, params(edgeWidth, rightGestureHeight,
                Gravity.END | Gravity.TOP));
        windowManager.addView(bottomEdge, params(bottomGestureWidth, bottomHeight,
                Gravity.BOTTOM | Gravity.START));
        windowManager.addView(bottomLeftCorner, params(cornerWidth, cornerHeight,
                Gravity.BOTTOM | Gravity.START));
    }

    private void removeGestureZones() {
        removeView(leftEdge);
        removeView(rightEdge);
        removeView(bottomEdge);
        removeView(bottomLeftCorner);
        leftEdge = null;
        rightEdge = null;
        bottomEdge = null;
        bottomLeftCorner = null;
    }

    private void removeView(View view) {
        if (view == null || windowManager == null) {
            return;
        }
        try {
            windowManager.removeViewImmediate(view);
        } catch (IllegalArgumentException ignored) {
        }
    }

    private View zoneView(View.OnTouchListener listener) {
        View view = new View(this);
        view.setBackgroundColor(Color.TRANSPARENT);
        view.setOnTouchListener(listener);
        view.setHapticFeedbackEnabled(false);
        return view;
    }

    private WindowManager.LayoutParams params(int width, int height, int gravity) {
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                width,
                height,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        params.gravity = gravity;
        params.setTitle("Gesture Rescue");
        return params;
    }

    private void perform(int action) {
        switch (action) {
            case ACTION_BACK:
                performGlobalAction(GLOBAL_ACTION_BACK);
                break;
            case ACTION_HOME:
                performGlobalAction(GLOBAL_ACTION_HOME);
                break;
            case ACTION_RECENTS:
                performGlobalAction(GLOBAL_ACTION_RECENTS);
                break;
            default:
                break;
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private final class EdgeSwipeListener implements View.OnTouchListener {
        private final boolean leftSide;
        private float downX;
        private float downY;
        private boolean consumed;

        EdgeSwipeListener(boolean leftSide) {
            this.leftSide = leftSide;
        }

        @Override
        public boolean onTouch(View view, MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = event.getX();
                    downY = event.getY();
                    consumed = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    maybeBack(event);
                    return true;
                case MotionEvent.ACTION_UP:
                    maybeBack(event);
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    return true;
                default:
                    return true;
            }
        }

        private void maybeBack(MotionEvent event) {
            if (consumed) {
                return;
            }
            float dx = event.getX() - downX;
            float dy = Math.abs(event.getY() - downY);
            boolean inward = leftSide ? dx > dp(24) : dx < -dp(24);
            if (inward && Math.abs(dx) > touchSlop * 2 && dy < Math.abs(dx) * 0.8f) {
                consumed = true;
                perform(ACTION_BACK);
            }
        }
    }

    private final class BottomSwipeListener implements View.OnTouchListener {
        private final int homeAction;
        private final int recentsAction;
        private float downX;
        private float downY;
        private long downTime;
        private boolean consumed;

        BottomSwipeListener() {
            this(ACTION_HOME, ACTION_RECENTS);
        }

        BottomSwipeListener(int homeAction, int recentsAction) {
            this.homeAction = homeAction;
            this.recentsAction = recentsAction;
        }

        @Override
        public boolean onTouch(View view, MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = event.getX();
                    downY = event.getY();
                    downTime = event.getEventTime();
                    consumed = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    maybeRecents(event, false);
                    return true;
                case MotionEvent.ACTION_UP:
                    if (!maybeRecents(event, true)) {
                        maybeHome(event);
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    return true;
                default:
                    return true;
            }
        }

        private boolean maybeRecents(MotionEvent event, boolean released) {
            if (consumed) {
                return true;
            }
            float dy = downY - event.getY();
            long elapsed = event.getEventTime() - downTime;
            if (dy > dp(46) && (elapsed > 420 || (released && elapsed > 260))) {
                consumed = true;
                perform(recentsAction);
                return true;
            }
            return false;
        }

        private void maybeHome(MotionEvent event) {
            if (consumed) {
                return;
            }
            float dy = downY - event.getY();
            float dx = Math.abs(event.getX() - downX);
            if (dy > dp(24) && dy > dx * 1.2f) {
                consumed = true;
                perform(homeAction);
            }
        }
    }
}
