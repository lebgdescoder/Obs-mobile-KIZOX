package com.kizox.recorder;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Bundle;
import android.Manifest;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {
    private static final int REQUEST_CAPTURE = 501;
    private static final int REQUEST_NOTIFICATIONS = 502;
    private MediaProjectionManager projectionManager;
    private TextView status;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        projectionManager = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
        buildScreen();
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQUEST_NOTIFICATIONS);
        }
    }

    private void buildScreen() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = (int) (24 * getResources().getDisplayMetrics().density);
        root.setPadding(pad, pad * 2, pad, pad);
        root.setBackgroundColor(Color.rgb(8, 13, 24));

        TextView logo = new TextView(this);
        logo.setText("KIZOX\nRECORDER");
        logo.setTextColor(Color.WHITE);
        logo.setTextSize(30);
        logo.setGravity(Gravity.CENTER);
        logo.setTypeface(null, 1);
        root.addView(logo, new LinearLayout.LayoutParams(-1, -2));

        TextView subtitle = new TextView(this);
        subtitle.setText("ENREGISTRE TON GAMEPLAY");
        subtitle.setTextColor(Color.rgb(105, 180, 255));
        subtitle.setTextSize(14);
        subtitle.setGravity(Gravity.CENTER);
        root.addView(subtitle, new LinearLayout.LayoutParams(-1, -2));

        status = new TextView(this);
        status.setText("Prêt à enregistrer\nLa vidéo sera sauvegardée dans Films / KizoxRecorder.");
        status.setTextColor(Color.LTGRAY);
        status.setTextSize(15);
        status.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2);
        sp.setMargins(0, 24, 0, 24);
        root.addView(status, sp);

        Button start = new Button(this);
        start.setText("●  DÉMARRER REC");
        start.setTextSize(17);
        root.addView(start, new LinearLayout.LayoutParams(-1, -2));
        start.setOnClickListener(v -> startCapture());

        Button stop = new Button(this);
        stop.setText("■  ARRÊTER");
        stop.setTextSize(16);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
        bp.setMargins(0, 16, 0, 0);
        root.addView(stop, bp);
        stop.setOnClickListener(v -> {
            Intent i = new Intent(this, RecordingService.class);
            i.setAction(RecordingService.ACTION_STOP);
            startService(i);
            status.setText("Arrêt demandé. Vérifie le dossier Films / KizoxRecorder.");
        });

        TextView note = new TextView(this);
        note.setText("720p • 30 FPS • MP4\nAndroid demandera l'autorisation de capturer l'écran.");
        note.setTextColor(Color.GRAY);
        note.setTextSize(12);
        note.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(-1, -2);
        np.setMargins(0, 32, 0, 0);
        root.addView(note, np);
        setContentView(root);
    }

    private void startCapture() {
        if (projectionManager == null) {
            Toast.makeText(this, "Capture d'écran non disponible sur cet appareil.", Toast.LENGTH_LONG).show();
            return;
        }
        startActivityForResult(projectionManager.createScreenCaptureIntent(), REQUEST_CAPTURE);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_CAPTURE) {
            if (resultCode == RESULT_OK && data != null) {
                Intent service = new Intent(this, RecordingService.class);
                service.setAction(RecordingService.ACTION_START);
                service.putExtra(RecordingService.EXTRA_RESULT_CODE, resultCode);
                service.putExtra(RecordingService.EXTRA_DATA, data);
                if (Build.VERSION.SDK_INT >= 26) startForegroundService(service); else startService(service);
                status.setText("Enregistrement en cours…\nGarde la notification active pendant la capture.");
            } else {
                status.setText("Autorisation refusée. Aucun enregistrement lancé.");
            }
        }
    }
}
