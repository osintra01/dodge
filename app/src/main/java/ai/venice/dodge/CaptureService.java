package ai.venice.dodge;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.nio.ByteBuffer;

public class CaptureService extends Service {

    private static final int STEP = 6;
    private static final int DIFF = 34;
    private static final int MIN_HITS = 26;
    private static final float ROI = 0.32f;
    private static final float JOY_X = 0.16f, JOY_Y = 0.86f;

    public static volatile float joyX, joyY, swipeDist;

    private MediaProjection proj;
    private VirtualDisplay vd;
    private ImageReader reader;
    private HandlerThread ht;
    private Handler h;
    private int[] prev;
    private long lastFrame;
    private WindowManager wm;
    private View overlay;

    @Override
    public void onCreate() {
        super.onCreate();
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel(
                    "dodge", "Dodge", NotificationManager.IMPORTANCE_LOW));
        }
        Notification n = (Build.VERSION.SDK_INT >= 26)
                ? new Notification.Builder(this, "dodge").setContentTitle("Dodge actif")
                    .setSmallIcon(android.R.drawable.ic_menu_compass).build()
                : new Notification.Builder(this).setContentTitle("Dodge actif").build();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        } else {
            startForeground(1, n);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) return START_NOT_STICKY;

        int code = intent.getIntExtra("code", 0);
        Intent data = intent.getParcelableExtra("data");
        MediaProjectionManager mpm =
                (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
        proj = mpm.getMediaProjection(code, data);
        if (proj == null) { stopSelf(); return START_NOT_STICKY; }

        DisplayMetrics dm = getResources().getDisplayMetrics();
        int w = dm.widthPixels, hh = dm.heightPixels, dpi = dm.densityDpi;
        joyX = w * JOY_X;
        joyY = hh * JOY_Y;
        swipeDist = Math.min(w, hh) * 0.18f;

        ht = new HandlerThread("cap");
        ht.start();
        h = new Handler(ht.getLooper());

        reader = ImageReader.newInstance(w, hh, PixelFormat.RGBA_8888, 2);
        reader.setOnImageAvailableListener(ir -> {
            Image img = null;
            try { img = ir.acquireLatestImage(); } catch (Exception ignored) { }
            if (img == null) return;
            try { process(img); } catch (Throwable ignored) { } finally { img.close(); }
        }, h);

        vd = proj.createVirtualDisplay("cap", w, hh, dpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader.getSurface(), null, h);

        proj.registerCallback(new MediaProjection.Callback() {
            @Override public void onStop() { stopSelf(); }
        }, h);

        addOverlay();
        return START_STICKY;
    }

    private void process(Image img) {
        long now = SystemClock.uptimeMillis();
        if (now - lastFrame < 33) return;
        lastFrame = now;

        int w = img.getWidth(), hh = img.getHeight();
        int cx = w / 2, cy = (int) (hh * 0.60f);
        int half = (int) (Math.min(w, hh) * ROI);
        int x0 = Math.max(0, cx - half), x1 = Math.min(w, cx + half);
        int y0 = Math.max(0, cy - half), y1 = Math.min(hh, cy + half);

        int gw = (x1 - x0) / STEP, gh = (y1 - y0) / STEP;
        if (gw < 6 || gh < 6) return;
        int n = gw * gh;
        if (prev == null || prev.length != n) prev = new int[n];

        Image.Plane pl = img.getPlanes()[0];
        ByteBuffer b = pl.getBuffer();
        int rs = pl.getRowStride(), ps = pl.getPixelStride(), cap = b.capacity();

        int cgx = gw / 2, cgy = gh / 2;
        int minR = Math.min(gw, gh) / 6;
        int hits = 0, sx = 0, sy = 0;

        for (int gy = 0; gy < gh; gy++) {
            int y = y0 + gy * STEP;
            for (int gx = 0; gx < gw; gx++) {
                int i = gy * gw + gx;
                int idx = y * rs + (x0 + gx * STEP) * ps;
                if (idx + 2 >= cap) { prev[i] = 0; continue; }
                int bb = b.get(idx) & 0xFF;
                int gg = b.get(idx + 1) & 0xFF;
                int rr = b.get(idx + 2) & 0xFF;
                int lum = (rr * 77 + gg * 151 + bb * 28) >> 8;
                int d = Math.abs(lum - prev[i]);
                prev[i] = lum;
                if (d < DIFF) continue;
                int dxg = gx - cgx, dyg = gy - cgy;
                if (dxg * dxg + dyg * dyg < minR * minR) continue;
                hits++; sx += gx; sy += gy;
            }
        }

        if (hits >= MIN_HITS && DodgeService.INSTANCE != null) {
            float mx = sx / (float) hits, my = sy / (float) hits;
            DodgeService.INSTANCE.dodge(cgx - mx, cgy - my);
        }
    }

    private void addOverlay() {
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        LinearLayout ll = new LinearLayout(this);
        ll.setBackgroundColor(0xAA000000);
        TextView t = new TextView(this);
        t.setText(" DODGE ");
        t.setTextColor(0xFF00FF88);
        ll.addView(t);
        Button x = new Button(this);
        x.setText("X");
        x.setOnClickListener(v -> stopSelf());
        ll.addView(x);

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.END;
        lp.y = 140;
        wm.addView(ll, lp);
        overlay = ll;
    }

    @Override
    public void onDestroy() {
        try { if (overlay != null) wm.removeView(overlay); } catch (Exception ignored) { }
        try { if (vd != null) vd.release(); } catch (Exception ignored) { }
        try { if (reader != null) reader.close(); } catch (Exception ignored) { }
        try { if (proj != null) proj.stop(); } catch (Exception ignored) { }
        try { if (ht != null) ht.quitSafely(); } catch (Exception ignored) { }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent i) { return null; }
                                  }
