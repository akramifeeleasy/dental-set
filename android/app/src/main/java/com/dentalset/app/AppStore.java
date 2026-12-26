package com.dentalset.app;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * ذخیرهٔ خودکار پشتیبان روی حافظهٔ گوشی (پوشهٔ Downloads).
 * این مسیر «تلاش اول» است؛ مسیر مطمئنِ بازگردانی بعد از نصب دوباره، فایل پشتیبانی است
 * که کاربر با دکمهٔ «دریافت پشتیبان» ذخیره می‌کند.
 */
public final class AppStore {

    public static final String FILE_NAME = "dentalset-backup.json";
    private static final String MIME = "application/json";
    private static final String SUBDIR = "DentalSet";

    /** آخرین خطا برای نمایش در برنامه (عیب‌یابی) */
    public static String lastError = "";

    private AppStore() {}

    private static File legacyDir() {
        File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), SUBDIR);
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    private static File legacyFile() {
        return new File(legacyDir(), FILE_NAME);
    }

    /* ---------- MediaStore ---------- */

    private static Uri findMediaUri(Context ctx) {
        ContentResolver cr = ctx.getContentResolver();
        Uri collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI;
        String[] proj = new String[]{MediaStore.Downloads._ID};
        Cursor c = null;
        try {
            // فقط با نام جست‌وجو می‌کنیم؛ مسیر روی گوشی‌های مختلف متفاوت گزارش می‌شود
            c = cr.query(collection, proj, MediaStore.Downloads.DISPLAY_NAME + "=?",
                    new String[]{FILE_NAME}, MediaStore.Downloads.DATE_MODIFIED + " DESC");
            if (c != null && c.moveToFirst()) {
                return Uri.withAppendedPath(collection, String.valueOf(c.getLong(0)));
            }
        } catch (Exception e) {
            lastError = "query: " + e;
        } finally {
            if (c != null) c.close();
        }
        return null;
    }

    private static boolean saveMedia(Context ctx, byte[] bytes) {
        ContentResolver cr = ctx.getContentResolver();
        try {
            Uri uri = findMediaUri(ctx);
            if (uri == null) {
                ContentValues v = new ContentValues();
                v.put(MediaStore.Downloads.DISPLAY_NAME, FILE_NAME);
                v.put(MediaStore.Downloads.MIME_TYPE, MIME);
                v.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + SUBDIR);
                if (Build.VERSION.SDK_INT >= 29) v.put(MediaStore.Downloads.IS_PENDING, 1);
                uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                if (uri == null) {
                    lastError = "insert: uri=null";
                    return false;
                }
                OutputStream os = cr.openOutputStream(uri, "wt");
                if (os == null) {
                    lastError = "insert: stream=null";
                    return false;
                }
                os.write(bytes);
                os.flush();
                os.close();
                if (Build.VERSION.SDK_INT >= 29) {
                    ContentValues done = new ContentValues();
                    done.put(MediaStore.Downloads.IS_PENDING, 0);
                    cr.update(uri, done, null, null);
                }
                return true;
            }
            OutputStream os = cr.openOutputStream(uri, "wt");
            if (os == null) {
                lastError = "update: stream=null";
                return false;
            }
            os.write(bytes);
            os.flush();
            os.close();
            return true;
        } catch (Exception e) {
            lastError = "media: " + e;
            return false;
        }
    }

    private static String loadMedia(Context ctx) {
        try {
            Uri uri = findMediaUri(ctx);
            if (uri == null) {
                lastError = "load: not found";
                return null;
            }
            InputStream is = ctx.getContentResolver().openInputStream(uri);
            if (is == null) return null;
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) > 0) bo.write(buf, 0, n);
            is.close();
            return bo.toString("UTF-8");
        } catch (Exception e) {
            lastError = "load: " + e;
            return null;
        }
    }

    /* ---------- مسیر مستقیم فایل ---------- */

    private static boolean saveFile(byte[] bytes) {
        try {
            FileOutputStream fo = new FileOutputStream(legacyFile());
            fo.write(bytes);
            fo.flush();
            fo.close();
            return true;
        } catch (Exception e) {
            if (lastError.isEmpty()) lastError = "file: " + e;
            return false;
        }
    }

    private static String loadFile() {
        try {
            File f = legacyFile();
            if (!f.exists()) return null;
            FileInputStream fi = new FileInputStream(f);
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = fi.read(buf)) > 0) bo.write(buf, 0, n);
            fi.close();
            return bo.toString("UTF-8");
        } catch (Exception e) {
            if (lastError.isEmpty()) lastError = "read: " + e;
            return null;
        }
    }

    /* ---------- API ---------- */

    public static boolean save(Context ctx, String text) {
        lastError = "";
        byte[] bytes;
        try {
            bytes = text.getBytes("UTF-8");
        } catch (Exception e) {
            lastError = "utf8: " + e;
            return false;
        }
        boolean okMedia = false, okFile = false;
        if (Build.VERSION.SDK_INT >= 29) okMedia = saveMedia(ctx, bytes);
        okFile = saveFile(bytes);
        if (!okMedia && !okFile) okFile = saveMedia(ctx, bytes);
        return okMedia || okFile;
    }

    public static String load(Context ctx) {
        String s = null;
        if (Build.VERSION.SDK_INT >= 29) s = loadMedia(ctx);
        if (s == null) s = loadFile();
        return s;
    }

    public static String humanPath() {
        return "Downloads/" + SUBDIR + "/" + FILE_NAME;
    }

    /* ---------- پشتیبان تصویری (برای بازیابی خودکار بعد از نصب دوباره) ----------
       فایل‌های Downloads بعد از نصب دوباره برای برنامهٔ تازه قابل خواندن نیستند،
       ولی خواندن «عکس‌ها» با یک اجازهٔ سادهٔ سیستم ممکن است. بنابراین داده را به شکل
       یک عکس ۱×۱ پیکسلی نگه می‌داریم که دادهٔ پشتیبان به انتهایش چسبیده است
       (در گالری فقط یک عکس کوچک دیده می‌شود و داده‌اش سالم می‌ماند).
    */
    public static final String PNG_NAME = "dentalset-backup.png";
    private static final String PNG_TAG = "--DENTALSET-BACKUP--";
    private static final String PNG_1PX =
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8AAAwAB/AF+rgAAAABJRU5ErkJggg==";

    private static Uri findPng(Context ctx) {
        if (Build.VERSION.SDK_INT < 29) return null;
        Cursor c = null;
        try {
            c = ctx.getContentResolver().query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    new String[]{MediaStore.Images.Media._ID},
                    MediaStore.Images.Media.DISPLAY_NAME + "=?",
                    new String[]{PNG_NAME},
                    MediaStore.Images.Media.DATE_MODIFIED + " DESC");
            if (c != null && c.moveToFirst()) {
                return Uri.withAppendedPath(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        String.valueOf(c.getLong(0)));
            }
        } catch (Exception e) {
            lastError += " png-find:" + e;
        } finally {
            if (c != null) c.close();
        }
        return null;
    }

    public static boolean savePng(Context ctx, String json) {
        if (Build.VERSION.SDK_INT < 29) return false;
        try {
            byte[] png = android.util.Base64.decode(PNG_1PX, android.util.Base64.DEFAULT);
            byte[] tail = ("\n" + PNG_TAG + "\n" + json).getBytes("UTF-8");
            byte[] all = new byte[png.length + tail.length];
            System.arraycopy(png, 0, all, 0, png.length);
            System.arraycopy(tail, 0, all, png.length, tail.length);

            ContentResolver cr = ctx.getContentResolver();
            Uri uri = findPng(ctx);
            if (uri == null) {
                ContentValues v = new ContentValues();
                v.put(MediaStore.Images.Media.DISPLAY_NAME, PNG_NAME);
                v.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
                v.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/" + SUBDIR);
                v.put(MediaStore.Images.Media.IS_PENDING, 1);
                uri = cr.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
                if (uri == null) {
                    lastError += " png-insert:null";
                    return false;
                }
                OutputStream os = cr.openOutputStream(uri, "wt");
                if (os == null) return false;
                os.write(all);
                os.flush();
                os.close();
                ContentValues done = new ContentValues();
                done.put(MediaStore.Images.Media.IS_PENDING, 0);
                cr.update(uri, done, null, null);
                return true;
            }
            OutputStream os = cr.openOutputStream(uri, "wt");
            if (os == null) return false;
            os.write(all);
            os.flush();
            os.close();
            return true;
        } catch (Exception e) {
            lastError += " png-save:" + e;
            return false;
        }
    }

    public static String loadPng(Context ctx) {
        if (Build.VERSION.SDK_INT < 29) return null;
        try {
            Uri uri = findPng(ctx);
            if (uri == null) return null;
            InputStream is = ctx.getContentResolver().openInputStream(uri);
            if (is == null) return null;
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) > 0) bo.write(buf, 0, n);
            is.close();
            String s = bo.toString("UTF-8");
            int i = s.indexOf(PNG_TAG);
            if (i < 0) return null;
            String json = s.substring(i + PNG_TAG.length()).trim();
            return json.isEmpty() ? null : json;
        } catch (Exception e) {
            lastError += " png-load:" + e;
            return null;
        }
    }
}
