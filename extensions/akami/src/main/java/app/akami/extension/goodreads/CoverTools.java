package app.akami.extension.goodreads;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.Log;
import android.view.View;
import android.widget.ImageView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Full-quality book covers, and saving a cover to the gallery with a long press. */
final class CoverTools {
    private static final String TAG = "Akami";

    /** Amazon-style size suffix just before the extension, e.g. "._SX318_" in "123._SX318_.jpg". */
    private static final Pattern SIZE_SUFFIX = Pattern.compile("(\\._[^./]*_)(\\.[A-Za-z0-9]+)$");
    /** Old Goodreads style: ".../books/1234567m/89.jpg" where the letter is the size. */
    private static final Pattern LETTER_SIZE = Pattern.compile("(/books/\\d+)[sm](/)");

    private CoverTools() {
    }

    /** Returns the URL without any size information, i.e. the original image. */
    static String toOriginal(String url) {
        if (url == null || url.length() == 0) {
            return url;
        }
        String result = url;
        for (int i = 0; i < 4; i++) {
            Matcher suffix = SIZE_SUFFIX.matcher(result);
            if (!suffix.find()) {
                break;
            }
            result = suffix.replaceFirst("$2");
        }
        Matcher letter = LETTER_SIZE.matcher(result);
        if (letter.find()) {
            result = letter.replaceFirst("$1l$2");
        }
        return result;
    }

    /** Called with the URL Goodreads is about to load for the header cover. */
    static String coverUrl(ImageView view, String url) {
        try {
            if (url != null && AkamiPrefs.getBoolean(view.getContext(), AkamiPrefs.KEY_COVER_HD, true)) {
                return toOriginal(url);
            }
        } catch (Throwable t) {
            Log.w(TAG, "coverUrl failed", t);
        }
        return url;
    }

    /** Called when the header cover view is bound: long press saves the full-size cover. */
    static void onBookCover(final ImageView view, final String rawUrl) {
        try {
            if (view == null || rawUrl == null || rawUrl.length() == 0) {
                return;
            }
            if (!AkamiPrefs.getBoolean(view.getContext(), AkamiPrefs.KEY_COVER_SAVE, true)) {
                return;
            }
            view.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    save(v.getContext().getApplicationContext(), rawUrl);
                    return true;
                }
            });
        } catch (Throwable t) {
            Log.w(TAG, "onBookCover failed", t);
        }
    }

    private static void save(final Context context, final String rawUrl) {
        toast(context, "Saving cover...");
        new Thread(new Runnable() {
            @Override
            public void run() {
                String message;
                try {
                    String original = toOriginal(rawUrl);
                    byte[] data = download(original);
                    if (data == null && !original.equals(rawUrl)) {
                        data = download(rawUrl);
                    }
                    if (data == null) {
                        message = "Could not download the cover.";
                    } else {
                        message = store(context, data, extensionOf(original));
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "save cover failed", t);
                    message = "Could not save the cover.";
                }
                toast(context, message);
            }
        }).start();
    }

    private static byte[] download(String address) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(address).openConnection();
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(30000);
            connection.setInstanceFollowRedirects(true);
            connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13)");
            if (connection.getResponseCode() != 200) {
                return null;
            }
            InputStream in = connection.getInputStream();
            try {
                java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                byte[] buffer = new byte[16 * 1024];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    out.write(buffer, 0, read);
                }
                byte[] bytes = out.toByteArray();
                return bytes.length > 0 ? bytes : null;
            } finally {
                in.close();
            }
        } catch (Throwable t) {
            Log.w(TAG, "download failed: " + address, t);
            return null;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static String extensionOf(String address) {
        String lower = address.toLowerCase();
        int query = lower.indexOf('?');
        if (query >= 0) {
            lower = lower.substring(0, query);
        }
        if (lower.endsWith(".png")) {
            return "png";
        }
        if (lower.endsWith(".webp")) {
            return "webp";
        }
        return "jpg";
    }

    private static String mimeOf(String extension) {
        if ("png".equals(extension)) {
            return "image/png";
        }
        if ("webp".equals(extension)) {
            return "image/webp";
        }
        return "image/jpeg";
    }

    /** Writes the image to Pictures/Akami. Returns the message to show. */
    private static String store(Context context, byte[] data, String extension) throws Exception {
        String name = "cover_" + System.currentTimeMillis() + "." + extension;

        if (Build.VERSION.SDK_INT >= 29) {
            ContentResolver resolver = context.getContentResolver();
            ContentValues values = new ContentValues();
            values.put(MediaStore.Images.Media.DISPLAY_NAME, name);
            values.put(MediaStore.Images.Media.MIME_TYPE, mimeOf(extension));
            values.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Akami");
            Uri uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
            if (uri == null) {
                return "Could not save the cover.";
            }
            OutputStream out = resolver.openOutputStream(uri);
            if (out == null) {
                return "Could not save the cover.";
            }
            try {
                out.write(data);
            } finally {
                out.close();
            }
            return "Cover saved to Pictures/Akami";
        }

        File dir = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES);
        if (dir == null) {
            return "Could not save the cover.";
        }
        if (!dir.exists()) {
            dir.mkdirs();
        }
        File file = new File(dir, name);
        FileOutputStream out = new FileOutputStream(file);
        try {
            out.write(data);
        } finally {
            out.close();
        }
        return "Cover saved to " + file.getAbsolutePath();
    }

    private static void toast(final Context context, final String message) {
        new Handler(Looper.getMainLooper()).post(new Runnable() {
            @Override
            public void run() {
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show();
            }
        });
    }
}
