package com.kizox.recorder;

import android.app.*;
import android.content.*;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.MediaRecorder;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.IBinder;
import android.os.ParcelFileDescriptor;
import android.util.DisplayMetrics;
import android.view.WindowManager;
import android.provider.MediaStore;
import android.content.ContentValues;
import android.net.Uri;
import java.io.FileDescriptor;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class RecordingService extends Service {
    public static final String ACTION_START = "com.kizox.recorder.START";
    public static final String ACTION_STOP = "com.kizox.recorder.STOP";
    public static final String EXTRA_RESULT_CODE = "resultCode";
    public static final String EXTRA_DATA = "data";
    private static final String CHANNEL = "kizox_recording";
    private MediaProjection projection;
    private VirtualDisplay virtualDisplay;
    private MediaRecorder recorder;
    private Uri outputUri;
    private boolean recording = false;

    @Override public void onCreate() { super.onCreate(); createChannel(); }
    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) { stopRecording(); return START_NOT_STICKY; }
        if (intent != null && ACTION_START.equals(intent.getAction())) {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(77, notification("Préparation de l'enregistrement…"),
                        android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
            } else {
                startForeground(77, notification("Préparation de l'enregistrement…"));
            }
            int code = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED);
            Intent data = getIntentExtra(intent, EXTRA_DATA);
            if (data == null || code != Activity.RESULT_OK) { stopSelf(); return START_NOT_STICKY; }
            try { beginRecording(code, data); }
            catch (Exception e) { cleanup(false); stopForeground(true); stopSelf(); }
        }
        return START_NOT_STICKY;
    }

    private Intent getIntentExtra(Intent source, String key) {
        if (Build.VERSION.SDK_INT >= 33) return source.getParcelableExtra(key, Intent.class);
        return source.getParcelableExtra(key);
    }

    private void beginRecording(int resultCode, Intent data) throws Exception {
        MediaProjectionManager manager = (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
        projection = manager.getMediaProjection(resultCode, data);
        if (projection == null) throw new IllegalStateException("Projection unavailable");
        projection.registerCallback(new MediaProjection.Callback() {
            @Override public void onStop() { stopRecording(); }
        }, null);
        DisplayMetrics metrics = new DisplayMetrics();
        WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        wm.getDefaultDisplay().getRealMetrics(metrics);
        int width = metrics.widthPixels;
        int height = metrics.heightPixels;
        int density = metrics.densityDpi;
        // Scale down while keeping the aspect ratio (max 1920x1080 / 1080x1920).
        int longSide = Math.max(width, height), shortSide = Math.min(width, height);
        float scale = Math.min(1f, Math.min(1920f / longSide, 1080f / shortSide));
        width = Math.round(width * scale);
        height = Math.round(height * scale);
        // Even dimensions for H.264.
        width &= ~1; height &= ~1;

        String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        ContentValues values = new ContentValues();
        values.put(MediaStore.Video.Media.DISPLAY_NAME, "Kizox_" + stamp + ".mp4");
        values.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
        if (Build.VERSION.SDK_INT >= 29) values.put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/KizoxRecorder");
        outputUri = getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values);
        if (outputUri == null) throw new IllegalStateException("Could not create video file");
        ParcelFileDescriptor pfd = getContentResolver().openFileDescriptor(outputUri, "w");
        if (pfd == null) throw new IllegalStateException("Could not open video file");
        FileDescriptor fd = pfd.getFileDescriptor();

        if (Build.VERSION.SDK_INT >= 31) recorder = new MediaRecorder(this); else recorder = new MediaRecorder();
        recorder.setVideoSource(MediaRecorder.VideoSource.SURFACE);
        recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
        recorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264);
        recorder.setVideoSize(width, height);
        recorder.setVideoFrameRate(30);
        recorder.setVideoEncodingBitRate(6_000_000);
        recorder.setOutputFile(fd);
        recorder.prepare();
        virtualDisplay = projection.createVirtualDisplay("KizoxRecorder", width, height, density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, recorder.getSurface(), null, null);
        recorder.start();
        recording = true;
        updateNotification("Enregistrement en cours — KIZOX RECORDER");
        // Keep the descriptor alive for the duration of recording.
        descriptor = pfd;
    }
    private ParcelFileDescriptor descriptor;

    private void stopRecording() {
        if (!recording) { cleanup(false); stopForeground(true); stopSelf(); return; }
        recording = false;
        boolean saved = false;
        try { recorder.stop(); saved = true; } catch (Exception ignored) {}
        cleanup(saved);
        stopForeground(true);
        stopSelf();
    }

    private void cleanup(boolean saved) {
        try { if (virtualDisplay != null) virtualDisplay.release(); } catch (Exception ignored) {}
        virtualDisplay = null;
        try { if (recorder != null) recorder.reset(); } catch (Exception ignored) {}
        try { if (recorder != null) recorder.release(); } catch (Exception ignored) {}
        recorder = null;
        try { if (projection != null) projection.stop(); } catch (Exception ignored) {}
        projection = null;
        try { if (descriptor != null) descriptor.close(); } catch (Exception ignored) {}
        descriptor = null;
        if (outputUri != null && !saved) {
            try { getContentResolver().delete(outputUri, null, null); } catch (Exception ignored) {}
        }
        outputUri = null;
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(CHANNEL, "Kizox Recorder", NotificationManager.IMPORTANCE_LOW);
            getSystemService(NotificationManager.class).createNotificationChannel(channel);
        }
    }
    private Notification notification(String text) {
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
        return b.setContentTitle("KIZOX RECORDER").setContentText(text).setSmallIcon(android.R.drawable.presence_video_online).setOngoing(true).build();
    }
    private void updateNotification(String text) {
        getSystemService(NotificationManager.class).notify(77, notification(text));
    }
    @Override public void onDestroy() { if (recording) stopRecording(); else cleanup(false); super.onDestroy(); }
    @Override public IBinder onBind(Intent intent) { return null; }
}
