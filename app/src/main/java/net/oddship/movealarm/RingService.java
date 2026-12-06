package net.oddship.movealarm;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

public final class RingService extends Service {
    static final String CHANNEL = "alarm.ringing";
    private static final int NOTIFICATION_ID = 1;
    static final long RING_LIMIT = 10 * 60 * 1000L;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private long session;
    private Runnable timeout;
    private MediaPlayer player;

    static Intent challenge(Context context, long token) {
        return new Intent(context, ChallengeActivity.class)
                .putExtra(AlarmStore.SESSION, token).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
    }

    static void createChannel(Context context) {
        NotificationChannel channel = new NotificationChannel(CHANNEL, "Ringing alarms",
                NotificationManager.IMPORTANCE_HIGH);
        channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        channel.setSound(null, null);
        context.getSystemService(NotificationManager.class).createNotificationChannel(channel);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        refresh(new AlarmStore(this));
        return START_REDELIVER_INTENT;
    }

    private void refresh(AlarmStore store) {
        AlarmStore.Ringing ringing = store.active();
        if (ringing != null && ringing.ageMillis() >= RING_LIMIT) {
            ringing = store.finish(ringing.token());
        }
        if (ringing == null) {
            stopSelf();
            return;
        }
        long token = ringing.token();
        if (token == session) return;
        session = token;
        createChannel(this);
        PendingIntent open = PendingIntent.getActivity(this, 1, challenge(this, token),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification notification = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_ring)
                .setContentTitle("Time to move")
                .setContentText(ringing.plan().exercise().title + " · Tap to start")
                .setCategory(Notification.CATEGORY_ALARM)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setContentIntent(open)
                .setFullScreenIntent(open, true)
                .build();
        startForeground(NOTIFICATION_ID, notification);
        if (timeout != null) handler.removeCallbacks(timeout);
        long remaining = Math.max(1, RING_LIMIT - ringing.ageMillis());
        timeout = () -> { store.finish(token); refresh(store); };
        handler.postDelayed(timeout, remaining);
        startAudio(ringing.plan().audio(), token);
    }

    private void startAudio(String audioUri, long token) {
        releasePlayer();
        AudioAttributes attributes = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
        player = MediaPlayer.create(this, R.raw.rise, attributes, 0);
        if (player != null) playLoop(player);
        if (audioUri.isEmpty()) return;
        Thread loader = new Thread(() -> {
            MediaPlayer selected = new MediaPlayer();
            try {
                selected.setAudioAttributes(attributes);
                selected.setDataSource(getApplicationContext(), Uri.parse(audioUri));
                selected.prepare();
            } catch (java.io.IOException | RuntimeException unavailable) {
                selected.release();
                return;
            }
            handler.post(() -> {
                if (session != token) { selected.release(); return; }
                selected.setOnErrorListener((failed, what, extra) -> {
                    if (player == failed) startAudio("", token);
                    return true;
                });
                MediaPlayer tone = player;
                try {
                    playLoop(selected);
                    player = selected;
                    if (tone != null) tone.release();
                } catch (RuntimeException error) {
                    selected.release();
                }
            });
        }, "Alarm audio");
        loader.setDaemon(true);
        loader.start();
    }

    private void playLoop(MediaPlayer sound) {
        sound.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK);
        sound.setLooping(true);
        sound.start();
    }

    private void releasePlayer() {
        if (player != null) player.release();
        player = null;
    }

    @Override public void onDestroy() {
        session = 0;
        if (timeout != null) handler.removeCallbacks(timeout);
        releasePlayer();
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
