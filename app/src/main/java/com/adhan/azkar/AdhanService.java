package com.adhan.azkar;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

/** Foreground service that plays the adhan, with a Stop button in the notification. */
public class AdhanService extends Service {
    static final String CH_ADHAN = "adhan_v1";
    static final String CH_INFO = "info_v1";
    private static final int NOTIF_PLAYING = 1;
    private static final int NOTIF_INFO = 2;

    private MediaPlayer player;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private int prayer = -1;
    private boolean test;

    @Override
    public IBinder onBind(Intent intent) { return null; }

    static void channels(Context ctx) {
        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        NotificationChannel a = new NotificationChannel(CH_ADHAN, "الأذان", NotificationManager.IMPORTANCE_HIGH);
        a.setDescription("إشعار وقت الصلاة أثناء تشغيل الأذان");
        a.setSound(null, null);
        a.enableVibration(true);
        a.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(a);
        NotificationChannel b = new NotificationChannel(CH_INFO, "تنبيهات المواقيت", NotificationManager.IMPORTANCE_DEFAULT);
        b.setDescription("تنبيه دخول الوقت والشروق");
        nm.createNotificationChannel(b);
    }

    private static PendingIntent openApp(Context ctx) {
        Intent i = new Intent(ctx, MainActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(ctx, 1, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static String title(int prayer) {
        if (prayer < 0) return "تجربة صوت الأذان";
        if (prayer == 1) return "طلع الشروق";
        return "حان الآن موعد أذان " + Prefs.NAMES[prayer];
    }

    /** Plain notification (no sound playback) — used for sunrise or as a fallback. */
    static void postInfo(Context ctx, int prayer) {
        channels(ctx);
        Prefs p = new Prefs(ctx);
        Notification n = new Notification.Builder(ctx, CH_INFO)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(title(prayer))
                .setContentText(prayer == 1 ? "انتهى وقت الفجر — " + p.city() : "حسب توقيت " + p.city())
                .setContentIntent(openApp(ctx))
                .setAutoCancel(true)
                .build();
        ctx.getSystemService(NotificationManager.class).notify(NOTIF_INFO, n);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        prayer = intent == null ? -1 : intent.getIntExtra("prayer", -1);
        test = intent != null && intent.getBooleanExtra("test", false);
        channels(this);

        Intent stop = new Intent(this, StopReceiver.class);
        PendingIntent stopPi = PendingIntent.getBroadcast(this, 2, stop,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        Notification n = new Notification.Builder(this, CH_ADHAN)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(title(prayer))
                .setContentText("حسب توقيت " + new Prefs(this).city())
                .setContentIntent(openApp(this))
                .setCategory(Notification.CATEGORY_ALARM)
                .setDeleteIntent(stopPi)
                .addAction(new Notification.Action.Builder(null, "إيقاف الأذان", stopPi).build())
                .build();

        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_PLAYING, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        } else {
            startForeground(NOTIF_PLAYING, n);
        }
        play();
        return START_NOT_STICKY;
    }

    private Uri pickSource() {
        Prefs p = new Prefs(this);
        String custom = p.soundUri();
        if (custom != null) return Uri.parse(custom);
        int fajrRes = getResources().getIdentifier("adhan_fajr", "raw", getPackageName());
        if (prayer == 0 && fajrRes != 0) return Uri.parse("android.resource://" + getPackageName() + "/" + fajrRes);
        int res = getResources().getIdentifier("adhan", "raw", getPackageName());
        if (res != 0) return Uri.parse("android.resource://" + getPackageName() + "/" + res);
        Uri alarm = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
        if (alarm == null) alarm = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
        return alarm;
    }

    private void play() {
        release();
        Uri src = pickSource();
        if (src == null) { finish(); return; }
        try {
            player = new MediaPlayer();
            player.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build());
            player.setDataSource(this, src);
            player.setLooping(false);
            player.setOnCompletionListener(mp -> finish());
            player.setOnErrorListener((mp, w, e) -> { finish(); return true; });
            player.prepare();
            player.start();
        } catch (Exception e) {
            // Chosen file may have been deleted — fall back to default alarm tone once
            if (new Prefs(this).soundUri() != null) {
                new Prefs(this).setSound(null, null);
                play();
                return;
            }
            finish();
            return;
        }
        // Safety stop after 7 minutes
        handler.postDelayed(this::finish, 7 * 60 * 1000L);
    }

    private void release() {
        if (player != null) {
            try { player.stop(); } catch (Exception ignored) { }
            player.release();
            player = null;
        }
    }

    private void finish() {
        stopSelf();
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        release();
        stopForeground(STOP_FOREGROUND_REMOVE);
        if (!test && prayer >= 0) postInfo(this, prayer);
        super.onDestroy();
    }
}
