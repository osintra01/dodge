package ai.venice.dodge;

import android.app.Activity;
import android.content.Intent;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {

    private static final int REQ_PROJ = 1001;
    private MediaProjectionManager mpm;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        mpm = (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);

        LinearLayout ll = new LinearLayout(this);
        ll.setOrientation(LinearLayout.VERTICAL);
        int p = (int) (16 * getResources().getDisplayMetrics().density);
        ll.setPadding(p, p, p, p);

        TextView t = new TextView(this);
        t.setText("Ordre : 1) superposition  2) accessibilite  3) demarrer\nPuis lance Brawl Stars.");
        ll.addView(t);

        ll.addView(btn("1. Autoriser la superposition", v -> {
            if (!Settings.canDrawOverlays(this)) {
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName())));
            } else {
                toast("Deja autorise");
            }
        }));

        ll.addView(btn("2. Activer l'accessibilite", v ->
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))));

        ll.addView(btn("3. Demarrer", v -> {
            if (DodgeService.INSTANCE == null) { toast("Active d'abord l'accessibilite"); return; }
            if (!Settings.canDrawOverlays(this)) { toast("Autorise la superposition"); return; }
            if (Build.VERSION.SDK_INT >= 33
                    && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != 0) {
                requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 42);
            }
            startActivityForResult(mpm.createScreenCaptureIntent(), REQ_PROJ);
        }));

        ll.addView(btn("Arreter", v -> stopService(new Intent(this, CaptureService.class))));

        setContentView(ll);
    }

    private Button btn(String txt, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(txt);
        b.setOnClickListener(l);
        return b;
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_PROJ && res == RESULT_OK && data != null) {
            Intent i = new Intent(this, CaptureService.class);
            i.putExtra("code", res);
            i.putExtra("data", data);
            startForegroundService(i);
            toast("Bouton flottant actif : ouvre Brawl Stars");
        }
    }
          }
