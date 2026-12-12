package io.kskvoicetype.android;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.IBinder;
import android.util.Log;

public final class MicrophoneService extends Service {
    private static final String CHANNEL = "dictation";
    private static final String STOP = "io.kskvoicetype.android.STOP_MICROPHONE_MODE";
    static final String MODE_CHANGED = "io.kskvoicetype.android.MICROPHONE_MODE_CHANGED";
    private static MicrophoneService active;
    private AudioCapture audio;

    static boolean hasPermission(Context context) {
        return context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
    }

    static MicrophoneService active() {
        return active;
    }

    AudioCapture.Session capture(AudioCapture.Listener listener) {
        return audio.start(listener);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || STOP.equals(intent.getAction()) || !hasPermission(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        NotificationManager notifications = getSystemService(NotificationManager.class);
        notifications.createNotificationChannel(new NotificationChannel(
                CHANNEL, "Режим диктовки", NotificationManager.IMPORTANCE_LOW));
        int pendingFlags = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class), pendingFlags);
        PendingIntent stop = PendingIntent.getService(this, 0,
                new Intent(this, MicrophoneService.class).setAction(STOP), pendingFlags);
        Notification notification = new Notification.Builder(this, CHANNEL)
                .setContentTitle("Кнопка диктовки включена")
                .setContentText("Микрофон работает во время удержания кнопки")
                .setSmallIcon(R.drawable.ic_notification_microphone)
                .setContentIntent(open)
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(null, "Выключить", stop).build())
                .build();
        try {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
            if (audio == null) {
                audio = new AudioCapture(this);
                audio.warmUp();
            }
            active = this;
            notifyModeChanged();
            Log.i(AudioCapture.TAG, "mode enabled");
        } catch (SecurityException | IllegalStateException error) {
            Log.w(AudioCapture.TAG, "mode unavailable", error);
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        if (active == this) {
            active = null;
        }
        if (audio != null) {
            audio.close();
        }
        stopForeground(STOP_FOREGROUND_REMOVE);
        notifyModeChanged();
        Log.i(AudioCapture.TAG, "mode disabled");
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void notifyModeChanged() {
        sendBroadcast(new Intent(MODE_CHANGED).setPackage(getPackageName()));
    }
}
