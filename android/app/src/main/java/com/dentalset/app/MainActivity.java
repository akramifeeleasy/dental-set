package com.dentalset.app;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.telephony.SmsManager;
import android.view.KeyEvent;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.ValueCallback;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import java.io.OutputStream;
import java.util.ArrayList;

public class MainActivity extends Activity {

    private static final int REQ_SMS = 1001;
    private static final int REQ_STORAGE = 1002;
    private static final int REQ_PICK_FILE = 2001;
    private static final int REQ_CREATE_FILE = 2002;
    private static final int REQ_PICK_BACKUP = 2003;
    private static final int REQ_MEDIA = 1004;
    private ValueCallback<Uri[]> fileCallback;
    private String pendingExportJson;
    // کلید ساخت و بررسی کد فعال‌سازی (فقط در کد نیتیو؛ داخل فایل‌های HTML نیست)
    private static final String ACTIVATION_SECRET = "Ds4mR8wQ2kP7xN9vT5bJ3fH6cY1zL0Ga";
    private WebView web;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        web = new WebView(this);
        setContentView(web);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(true);
        s.setAllowContentAccess(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return handleScheme(request.getUrl());
            }

            @SuppressWarnings("deprecation")
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return handleScheme(Uri.parse(url));
            }
        });
        // بدون این کلاینت، پنجره‌های alert / confirm / prompt و انتخاب فایل کار نمی‌کنند
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback,
                                             FileChooserParams params) {
                fileCallback = callback;
                try {
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("*/*");
                    i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                            "application/json", "text/plain", "image/*", "application/pdf"});
                    startActivityForResult(i, REQ_PICK_FILE);
                    return true;
                } catch (Exception e) {
                    if (fileCallback != null) { fileCallback.onReceiveValue(null); fileCallback = null; }
                    Toast.makeText(MainActivity.this, "انتخاب فایل ممکن نشد.", Toast.LENGTH_LONG).show();
                    return false;
                }
            }
        });
        web.addJavascriptInterface(new SmsBridge(), "AndroidSms");
        web.loadUrl("file:///android_asset/index.html");

        askSmsPermission();
    }

    /** لینک‌های sms: / tel: / mailto: را به برنامهٔ مناسب گوشی می‌سپارد. */
    private boolean handleScheme(Uri uri) {
        if (uri == null) return false;
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase();
        if (scheme.equals("file") || scheme.equals("about") || scheme.equals("data")) return false;
        if (scheme.equals("http") || scheme.equals("https")) return false;
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, uri));
        } catch (Exception e) {
            Toast.makeText(this, "برنامهٔ مناسب برای این لینک پیدا نشد.", Toast.LENGTH_SHORT).show();
        }
        return true;
    }

    private void askSmsPermission() {
        if (Build.VERSION.SDK_INT >= 23
                && checkSelfPermission(Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.SEND_SMS}, REQ_SMS);
            return;
        }
        askStoragePermission();
    }

    /** در اندروید ۹ و پایین‌تر برای نوشتن پشتیبان در Downloads لازم است */
    private void askStoragePermission() {
        if (Build.VERSION.SDK_INT >= 23 && Build.VERSION.SDK_INT < 29
                && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_STORAGE);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        if (requestCode == REQ_MEDIA) {
            notifyMediaPermission(granted);
            return;
        }
        if (requestCode != REQ_SMS) return;
        if (granted) {
            Toast.makeText(this, "اجازهٔ ارسال پیامک داده شد.", Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(this, "بدون اجازهٔ پیامک، ارسال مستقیم ممکن نیست.", Toast.LENGTH_LONG).show();
        }
        askStoragePermission();
    }

    /* ---------- اجازهٔ خواندن عکس‌ها (برای بازیابی خودکار بعد از نصب دوباره) ---------- */

    private String mediaPermissionName() {
        if (Build.VERSION.SDK_INT >= 33) return "android.permission.READ_MEDIA_IMAGES";
        return Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    private boolean hasMediaPermission() {
        if (Build.VERSION.SDK_INT < 23) return true;
        return checkSelfPermission(mediaPermissionName()) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestMediaPermissionNow() {
        if (hasMediaPermission()) {
            notifyMediaPermission(true);
            return;
        }
        if (Build.VERSION.SDK_INT >= 23) {
            requestPermissions(new String[]{mediaPermissionName()}, REQ_MEDIA);
        }
    }

    private void notifyMediaPermission(final boolean granted) {
        if (web == null) return;
        web.post(new Runnable() {
            @Override
            public void run() {
                try {
                    web.evaluateJavascript("window.__mediaPerm && window.__mediaPerm("
                            + (granted ? "true" : "false") + ")", null);
                } catch (Exception ignored) {
                }
            }
        });
    }

    private static String sha256Hex(String input) throws Exception {
        java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
        byte[] digest = md.digest(input.getBytes("UTF-8"));
        StringBuilder sb = new StringBuilder();
        for (byte b : digest) sb.append(String.format("%02x", b));
        return sb.toString();
    }

    private long lastBackPress = 0;

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_DOWN) {
            handleBack();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    /** اول پنجرهٔ باز را می‌بندد، بعد به تب بیماران برمی‌گردد، بعد خروج دو مرحله‌ای */
    @SuppressLint("NewApi")
    private void handleBack() {
        if (web == null) { maybeExit(); return; }
        web.evaluateJavascript(
                "(function(){" +
                "var m=document.getElementById('modalRoot');" +
                "if(m&&m.className.indexOf('open')!==-1){closeModal();return 'modal';}" +
                "var p=document.querySelector('.panel:not([hidden])');" +
                "if(p&&p.id!=='tab-vehicles'){switchTab('vehicles');return 'tab';}" +
                "return 'root';})()",
                new ValueCallback<String>() {
                    @Override
                    public void onReceiveValue(String value) {
                        if (value != null && (value.contains("modal") || value.contains("tab"))) return;
                        maybeExit();
                    }
                });
    }

    /** انتخاب فایل پشتیبان (بازگردانی) و ذخیرهٔ فایل پشتیبان (دریافت پشتیبان) */
    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_FILE) {
            Uri[] result = null;
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                result = new Uri[]{data.getData()};
            }
            if (fileCallback != null) {
                fileCallback.onReceiveValue(result);
                fileCallback = null;
            }
            return;
        }
        if (requestCode == REQ_PICK_BACKUP) {
            if (resultCode != RESULT_OK || data == null || data.getData() == null) {
                Toast.makeText(this, "انتخاب پشتیبان لغو شد.", Toast.LENGTH_SHORT).show();
                return;
            }
            try {
                java.io.InputStream is = getContentResolver().openInputStream(data.getData());
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while (is != null && (n = is.read(buf)) > 0) bo.write(buf, 0, n);
                if (is != null) is.close();
                String json = bo.toString("UTF-8");
                if (json.trim().isEmpty()) throw new Exception("empty");
                final String payload = json;
                if (web != null) {
                    web.post(new Runnable() {
                        @Override
                        public void run() {
                            web.evaluateJavascript(
                                    "window.__restoreFromNative && window.__restoreFromNative(" +
                                            org.json.JSONObject.quote(payload) + ")", null);
                        }
                    });
                }
            } catch (Exception e) {
                Toast.makeText(this, "فایل پشتیبان خوانده نشد.", Toast.LENGTH_LONG).show();
            }
            return;
        }
        if (requestCode == REQ_CREATE_FILE) {
            String json = pendingExportJson;
            pendingExportJson = null;
            if (resultCode != RESULT_OK || data == null || data.getData() == null) {
                Toast.makeText(this, "ذخیرهٔ پشتیبان لغو شد.", Toast.LENGTH_SHORT).show();
                return;
            }
            try {
                OutputStream os = getContentResolver().openOutputStream(data.getData(), "wt");
                if (os == null) throw new Exception("stream");
                os.write((json == null ? "" : json).getBytes("UTF-8"));
                os.flush();
                os.close();
                Toast.makeText(this, "فایل پشتیبان ذخیره شد.", Toast.LENGTH_LONG).show();
            } catch (Exception e) {
                Toast.makeText(this, "ذخیرهٔ پشتیبان نشد: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        }
    }

    private void maybeExit() {
        long now = System.currentTimeMillis();
        if (now - lastBackPress < 2500) {
            finish();
            return;
        }
        lastBackPress = now;
        if (web != null) {
            web.evaluateJavascript(
                    "(function(){var t=document.getElementById('__exitToast');" +
                    "if(!t){t=document.createElement('div');t.id='__exitToast';" +
                    "t.style.cssText='position:fixed;bottom:24px;left:50%;transform:translateX(-50%);" +
                    "background:rgba(13,27,52,.92);color:#fff;padding:10px 18px;border-radius:10px;" +
                    "font-family:Vazirmatn,sans-serif;font-size:14px;z-index:99999;" +
                    "box-shadow:0 6px 18px rgba(0,0,0,.25);transition:opacity .3s;opacity:0';" +
                    "document.body.appendChild(t);}t.textContent='برای خروج از برنامه، دوباره دکمهٔ برگشت را بزن.';" +
                    "t.style.opacity='1';clearTimeout(t._h);t._h=setTimeout(function(){t.style.opacity='0';},2200);})()",
                    null);
        }
    }

    /** پل جاوااسکریپت برای ارسال پیامک از خط همین گوشی و پشتیبان */
    public class SmsBridge {

        @JavascriptInterface
        public boolean isNative() {
            return true;
        }

        /** بررسی کد فعال‌سازی نسبت به شمارهٔ موبایل (تلفن و کد از سمت JS نرمال‌شده می‌آیند) */
        @JavascriptInterface
        public boolean verifyActivation(String phone, String code) {
            try {
                String core = sha256Hex(ACTIVATION_SECRET + "|" + phone + "|golden-perpetual")
                        .substring(0, 12).toUpperCase();
                return code != null && code.trim().toUpperCase().equals(core);
            } catch (Exception e) {
                return false;
            }
        }

        /* ---------- پشتیبان دستگاه ---------- */

        @JavascriptInterface
        public boolean hasStore() {
            return true;
        }

        @JavascriptInterface
        public boolean saveBackup(String json) {
            if (json == null) return false;
            return AppStore.save(MainActivity.this, json);
        }

        @JavascriptInterface
        public String loadBackup() {
            String s = AppStore.load(MainActivity.this);
            return s == null ? "" : s;
        }

        @JavascriptInterface
        public String backupPath() {
            return AppStore.humanPath();
        }

        /** بازیابی خودکار: "noperm"= اجازهٔ خواندن عکس داده نشده، ""= پشتیبانی نیست، وگرنه خود فایل پشتیبان */
        @JavascriptInterface
        public String autoRestore() {
            if (!hasMediaPermission()) return "noperm";
            String s = AppStore.loadPng(MainActivity.this);
            if (s == null || s.trim().isEmpty()) s = AppStore.load(MainActivity.this);
            return s == null ? "" : s;
        }

        /** درخواست اجازهٔ خواندن عکس‌ها؛ نتیجه به window.__mediaPerm برمی‌گردد */
        @JavascriptInterface
        public void requestMediaPermission() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    requestMediaPermissionNow();
                }
            });
        }

        /** پشتیبان روزانهٔ خودکار در حافظهٔ گوشی (کنار پشتیبان Downloads) */
        @JavascriptInterface
        public boolean saveDailyBackup(String json) {
            if (json == null || json.trim().isEmpty()) return false;
            android.content.SharedPreferences sp = getSharedPreferences("dentalset.backup", MODE_PRIVATE);
            String last = sp.getString("lastPng", "");
            if (last.equals(json)) return true;
            boolean ok = AppStore.savePng(MainActivity.this, json);
            if (ok) sp.edit().putString("lastPng", json).apply();
            return ok;
        }

        /** انتخاب فایل پشتیبان از حافظهٔ گوشی و بازگردانی آن */
        @JavascriptInterface
        public boolean pickBackup() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    try {
                        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                        i.addCategory(Intent.CATEGORY_OPENABLE);
                        i.setType("*/*");
                        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/json", "text/plain"});
                        startActivityForResult(i, REQ_PICK_BACKUP);
                    } catch (Exception e) {
                        Toast.makeText(MainActivity.this, "انتخاب فایل ممکن نشد.", Toast.LENGTH_LONG).show();
                    }
                }
            });
            return true;
        }

        /** عیب‌یابی پشتیبان: آخرین خطای ذخیره/خواندن */
        @JavascriptInterface
        public String backupError() {
            return AppStore.lastError == null ? "" : AppStore.lastError;
        }

        /**
         * ذخیرهٔ فایل پشتیبان با انتخاب مسیر توسط کاربر (مطمئن‌ترین راه؛
         * بعد از حذف و نصب دوباره هم همین فایل قابل بازگردانی است).
         */
        @JavascriptInterface
        public boolean exportBackup(final String json) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    pendingExportJson = json;
                    try {
                        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                        i.addCategory(Intent.CATEGORY_OPENABLE);
                        i.setType("application/json");
                        String date = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                                .format(new java.util.Date());
                        i.putExtra(Intent.EXTRA_TITLE, "dentalset-backup-" + date + ".json");
                        startActivityForResult(i, REQ_CREATE_FILE);
                    } catch (Exception e) {
                        pendingExportJson = null;
                        Toast.makeText(MainActivity.this, "پنجرهٔ ذخیرهٔ فایل باز نشد.", Toast.LENGTH_LONG).show();
                    }
                }
            });
            return true;
        }

        /* ---------- یادآوری خودکار ---------- */

        @JavascriptInterface
        public void scheduleReminders(String payload) {
            Reminders.setPending(MainActivity.this, payload == null ? "" : payload);
        }

        @JavascriptInterface
        public void cancelReminders() {
            Reminders.clear(MainActivity.this);
        }

        @JavascriptInterface
        public String send(String phone, String message) {
            if (checkSelfPermission(Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
                return "permission";
            }
            if (phone == null || phone.trim().length() < 4) return "error";
            try {
                String p = phone.replaceAll("[^0-9+]", "");
                SmsManager sm = SmsManager.getDefault();
                ArrayList<String> parts = sm.divideMessage(message == null ? "" : message);
                sm.sendMultipartTextMessage(p, null, parts, null, null);
                return "ok";
            } catch (Exception e) {
                return "error";
            }
        }

        /**
         * ارسال گروهی: پیام‌رسان پیش‌فرض گوشی را با همهٔ شماره‌ها در یک گفت‌وگو باز می‌کند
         * تا در لیست پیام‌ها یک چت دیده شود (ارسال با خود کاربر انجام می‌شود).
         */
        @JavascriptInterface
        public String openGroup(String phones, String message) {
            if (phones == null || phones.trim().isEmpty()) return "error";
            // هر شماره باید جدا بماند: در URI با «؛» (و در پیام‌رسان سامسونگ با «,») از هم جدا می‌شوند.
            String sep = (Build.MANUFACTURER != null && Build.MANUFACTURER.toLowerCase().contains("samsung")) ? "," : ";";
            StringBuilder sb = new StringBuilder();
            for (String raw : phones.split("[^0-9+]+")) {
                String p = raw.replaceAll("[^0-9+]", "");
                if (p.length() < 4) continue;
                if (sb.length() > 0) sb.append(sep);
                sb.append(p);
            }
            final String list = sb.toString();
            if (list.isEmpty()) return "error";
            final Intent i = new Intent(Intent.ACTION_SENDTO);
            i.setData(Uri.parse("smsto:" + list));
            i.putExtra("sms_body", message == null ? "" : message);
            i.putExtra("exit_on_sent", true);
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    try {
                        startActivity(i);
                    } catch (Exception e) {
                        try {
                            Intent plain = new Intent(Intent.ACTION_SEND);
                            plain.setType("text/plain");
                            plain.putExtra(Intent.EXTRA_TEXT, message == null ? "" : message);
                            startActivity(plain);
                        } catch (Exception e2) {
                            Toast.makeText(MainActivity.this, "پیام‌رسان باز نشد.", Toast.LENGTH_LONG).show();
                        }
                    }
                }
            });
            return "ok";
        }
    }
}
