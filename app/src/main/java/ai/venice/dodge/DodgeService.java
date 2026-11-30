package ai.venice.dodge;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;

public class DodgeService extends AccessibilityService {

    public static volatile DodgeService INSTANCE;
    private long last = 0;

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        INSTANCE = this;
    }

    @Override
    public void onDestroy() {
        INSTANCE = null;
        super.onDestroy();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) { }

    @Override
    public void onInterrupt() { }

    public void dodge(float dx, float dy) {
        long now = SystemClock.uptimeMillis();
        if (now - last < 280) return;

        float len = (float) Math.hypot(dx, dy);
        if (len < 0.001f) return;
        dx /= len;
        dy /= len;
        last = now;

        float ax = CaptureService.joyX;
        float ay = CaptureService.joyY;
        float d = CaptureService.swipeDist;

        Path p = new Path();
        p.moveTo(ax, ay);
        p.lineTo(ax + dx * d, ay + dy * d);

        GestureDescription g = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(p, 0, 130))
                .build();
        dispatchGesture(g, null, null);
    }
          }
