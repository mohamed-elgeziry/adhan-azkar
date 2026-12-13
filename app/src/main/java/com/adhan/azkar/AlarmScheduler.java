package com.adhan.azkar;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.util.Calendar;

/** Keeps exactly one alarm set: the next enabled prayer. Re-armed every time it fires. */
public final class AlarmScheduler {

    public static boolean canExact(Context ctx) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        return Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms();
    }

    public static void scheduleNext(Context ctx) {
        try {
            Prefs p = new Prefs(ctx);
            long now = System.currentTimeMillis();
            Calendar c = Calendar.getInstance();
            for (int day = 0; day < 3; day++) {
                long[] t = p.timesFor(c);
                for (int i = 0; i < 6; i++) {
                    if (p.enabled(i) && t[i] > now + 3000) {
                        set(ctx, i, t[i]);
                        return;
                    }
                }
                c.add(Calendar.DATE, 1);
            }
            cancel(ctx);
        } catch (Exception ignored) {
        }
    }

    private static PendingIntent pi(Context ctx, int prayer, long time) {
        Intent i = new Intent(ctx, AdhanReceiver.class);
        i.putExtra("prayer", prayer);
        i.putExtra("time", time);
        return PendingIntent.getBroadcast(ctx, 100, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static void set(Context ctx, int prayer, long time) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        PendingIntent op = pi(ctx, prayer, time);
        if (canExact(ctx)) {
            PendingIntent show = PendingIntent.getActivity(ctx, 0,
                    new Intent(ctx, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
            am.setAlarmClock(new AlarmManager.AlarmClockInfo(time, show), op);
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, op);
        }
    }

    private static void cancel(Context ctx) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        am.cancel(pi(ctx, 0, 0));
    }
}
