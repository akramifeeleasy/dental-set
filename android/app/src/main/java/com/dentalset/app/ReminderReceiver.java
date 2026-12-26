package com.dentalset.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** زنگ سررسید: پیامک یادآوری را می‌فرستد. */
public class ReminderReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        try {
            Reminders.fire(context);
        } catch (Exception ignored) {
        }
    }
}
