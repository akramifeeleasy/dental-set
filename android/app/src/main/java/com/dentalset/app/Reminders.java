package com.dentalset.app;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.telephony.SmsManager;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * ارسال خودکار پیامک یادآوری نوبت.
 * صفحهٔ وب فهرست یادآوری‌ها را با فرمت خط‌های جدا از هم می‌فرستد و این کلاس
 * آن‌ها را نگه می‌دارد، زنگ هشدار می‌گذارد و در زمان سررسید پیامک را می‌فرستد —
 * حتی اگر برنامه باز نباشد.
 */
public final class Reminders {

    static final String PREFS = "dentalset.reminders";
    static final String KEY_PENDING = "pending";
    static final String KEY_SENT = "sent";
    private static final int REQ = 4242;
    private static final char FS = '\u001f';
    private static final char NL = '\u001e';

    private Reminders() {}

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static PendingIntent pendingIntent(Context c) {
        Intent i = new Intent(c, ReminderReceiver.class);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(c, REQ, i, flags);
    }

    /** جایگزینی فهرست یادآوری‌ها. قالب هر خط: شناسه \u001f زمان(ms) \u001f شماره \u001f متن */
    public static void setPending(Context c, String payload) {
        Set<String> sent = new HashSet<String>(prefs(c).getStringSet(KEY_SENT, new HashSet<String>()));
        StringBuilder keep = new StringBuilder();
        if (payload != null) {
            String[] lines = payload.split("\n");
            for (String line : lines) {
                String raw = line.trim();
                if (raw.isEmpty()) continue;
                String[] p = raw.split("\u001f", -1);
                if (p.length < 4) continue;
                if (sent.contains(p[0])) continue; // قبلاً برای همین سررسید فرستاده شده
                keep.append(p[0]).append(FS).append(p[1]).append(FS).append(p[2]).append(FS)
                        .append(p[3]).append('\n');
            }
        }
        prefs(c).edit().putString(KEY_PENDING, keep.toString()).apply();
        scheduleNext(c);
    }

    public static void clear(Context c) {
        prefs(c).edit().putString(KEY_PENDING, "").apply();
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am != null) am.cancel(pendingIntent(c));
    }

    /** نزدیک‌ترین زمان سررسید را زنگ می‌زند. */
    public static void scheduleNext(Context c) {
        String[] lines = prefs(c).getString(KEY_PENDING, "").split("\n");
        long now = System.currentTimeMillis();
        long next = Long.MAX_VALUE;
        int count = 0;
        for (String line : lines) {
            if (line.trim().isEmpty()) continue;
            String[] p = line.split("\u001f", -1);
            if (p.length < 4) continue;
            count++;
            long at;
            try {
                at = Long.parseLong(p[1].trim());
            } catch (Exception e) {
                continue;
            }
            if (at <= now) {
                next = now + 2000;
                break;
            }
            if (at < next) next = at;
        }
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        PendingIntent pi = pendingIntent(c);
        if (count == 0) {
            am.cancel(pi);
            return;
        }
        if (next == Long.MAX_VALUE) next = now + 60000;
        if (Build.VERSION.SDK_INT >= 23) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pi);
        } else {
            am.set(AlarmManager.RTC_WAKEUP, next, pi);
        }
    }

    /** در زمان زنگ: پیامک‌های سررسیدشده را می‌فرستد و بقیه را دوباره زمان‌بندی می‌کند. */
    public static void fire(Context c) {
        SharedPreferences sp = prefs(c);
        String payload = sp.getString(KEY_PENDING, "");
        long now = System.currentTimeMillis();
        Set<String> sent = new HashSet<String>(sp.getStringSet(KEY_SENT, new HashSet<String>()));
        List<String> keep = new ArrayList<String>();
        int sentNow = 0;

        for (String line : payload.split("\n")) {
            if (line.trim().isEmpty()) continue;
            String[] p = line.split("\u001f", -1);
            if (p.length < 4) continue;
            long at;
            try {
                at = Long.parseLong(p[1].trim());
            } catch (Exception e) {
                continue;
            }
            if (at <= now + 60000) {
                String text = p[3].replace(NL, '\n');
                if (sendSms(p[2], text)) {
                    sent.add(p[0]);
                    sentNow++;
                } else {
                    keep.add(line); // بدون مجوز یا خطا؛ بعداً تلاش می‌شود
                }
            } else {
                keep.add(line);
            }
        }

        if (sent.size() > 400) sent = new HashSet<String>(); // جلوگیری از بزرگ‌شدن بی‌رویه
        StringBuilder sb = new StringBuilder();
        for (String k : keep) sb.append(k).append('\n');
        sp.edit().putString(KEY_PENDING, sb.toString()).putStringSet(KEY_SENT, sent).apply();
        scheduleNext(c);
        if (sentNow > 0) {
            android.widget.Toast.makeText(c, "یادآوری خودکار ارسال شد: " + sentNow + " پیامک",
                    android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    private static boolean sendSms(String phone, String text) {
        if (phone == null || phone.trim().length() < 4) return false;
        try {
            String p = phone.replaceAll("[^0-9+]", "");
            SmsManager sm = SmsManager.getDefault();
            ArrayList<String> parts = sm.divideMessage(text == null ? "" : text);
            sm.sendMultipartTextMessage(p, null, parts, null, null);
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
