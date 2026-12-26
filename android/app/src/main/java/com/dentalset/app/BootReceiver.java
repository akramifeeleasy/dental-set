package com.dentalset.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** بعد از روشن‌شدن گوشی، زنگ یادآوری‌ها دوباره تنظیم می‌شود. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        try {
            Reminders.scheduleNext(context);
        } catch (Exception ignored) {
        }
    }
}
