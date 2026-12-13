package com.adhan.azkar;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class AdhanReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent intent) {
        int prayer = intent.getIntExtra("prayer", -1);
        long time = intent.getLongExtra("time", 0);
        // Ignore stale alarms (e.g. phone was off at prayer time)
        boolean fresh = time == 0 || Math.abs(System.currentTimeMillis() - time) < 10 * 60 * 1000L;
        if (fresh && prayer == 1) {
            AdhanService.postInfo(ctx, prayer); // sunrise: reminder only, no adhan
        } else if (fresh && prayer >= 0) {
            Intent s = new Intent(ctx, AdhanService.class);
            s.putExtra("prayer", prayer);
            try {
                ctx.startForegroundService(s);
            } catch (Exception e) {
                AdhanService.postInfo(ctx, prayer);
            }
        }
        AlarmScheduler.scheduleNext(ctx);
    }
}
