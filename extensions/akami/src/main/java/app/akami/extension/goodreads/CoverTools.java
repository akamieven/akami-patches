package app.akami.extension.goodreads;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.Log;
import android.view.Gravity;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.ViewParent;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.PopupMenu;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Full-quality book covers, a download button and quick actions on the cover, rounded corners. */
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

    /** Called when the header cover view is bound: rounds it and adds the buttons. */
    static void onBookCover(final ImageView view, final String rawUrl, final String title) {
        try {
            if (view == null) {
                return;
            }
            Context context = view.getContext();
            applyRounding(view, context);

            if (rawUrl == null || rawUrl.length() == 0) {
                return;
            }
            boolean wantDownload = AkamiPrefs.getBoolean(context, AkamiPrefs.KEY_COVER_SAVE, true);
            boolean wantMenu = AkamiPrefs.getBoolean(context, AkamiPrefs.KEY_COVER_MENU, true);
            ViewParent parent = view.getParent();

            if (parent instanceof FrameLayout) {
                FrameLayout frame = (FrameLayout) parent;
                syncButton(frame, context, true, wantDownload, rawUrl, title);
                syncButton(frame, context, false, wantMenu, rawUrl, title);
            } else if (wantDownload) {
                // Unknown layout: keep a long press as a fallback.
                view.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override
                    public boolean onLongClick(View v) {
                        save(v.getContext().getApplicationContext(), rawUrl);
                        return true;
                    }
                });
            }
        } catch (Throwable t) {
            Log.w(TAG, "onBookCover failed", t);
        }
    }

    // ---------------------------------------------------------------- rounded corners

    private static void applyRounding(ImageView view, Context context) {
        if (!AkamiPrefs.getBoolean(context, AkamiPrefs.KEY_COVER_ROUND, true)) {
            view.setClipToOutline(false);
            view.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
            return;
        }
        String size = AkamiPrefs.getString(context, AkamiPrefs.KEY_COVER_RADIUS, "medium");
        int dp = "small".equals(size) ? 6 : "large".equals(size) ? 20 : 12;
        final float radius = dp * context.getResources().getDisplayMetrics().density;
        view.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline outline) {
                outline.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius);
            }
        });
        view.setClipToOutline(true);
    }

    // ---------------------------------------------------------------- buttons

    /** Adds, updates or removes one of the two round buttons that sit on top of the cover. */
    private static void syncButton(FrameLayout frame, Context context, boolean download,
                                   boolean wanted, String url, String title) {
        IconButton existing = null;
        for (int i = 0; i < frame.getChildCount(); i++) {
            View child = frame.getChildAt(i);
            if (child instanceof IconButton && ((IconButton) child).download == download) {
                existing = (IconButton) child;
                break;
            }
        }
        if (!wanted) {
            if (existing != null) {
                frame.removeView(existing);
            }
            return;
        }
        if (existing == null) {
            existing = new IconButton(context, download);
            int size = dp(context, 40);
            int margin = dp(context, 8);
            FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(size, size);
            params.gravity = Gravity.BOTTOM | (download ? Gravity.END : Gravity.START);
            params.setMargins(margin, margin, margin, margin);
            frame.addView(existing, params);
        }
        existing.url = url;
        existing.title = title;
        existing.bringToFront();
    }

    private static void showMenu(final View anchor, final String title) {
        final Context context = anchor.getContext();
        final boolean hasTitle = title != null && title.trim().length() > 0 && !"null".equals(title);
        PopupMenu menu = new PopupMenu(context, anchor);
        menu.getMenu().add(0, 1, 0, "Copy title").setEnabled(hasTitle);
        menu.getMenu().add(0, 2, 1, "Share title").setEnabled(hasTitle);
        menu.getMenu().add(0, 3, 2, "Search the web").setEnabled(hasTitle);
        menu.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
            @Override
            public boolean onMenuItemClick(MenuItem item) {
                try {
                    if (item.getItemId() == 1) {
                        ClipboardManager clipboard =
                                (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
                        clipboard.setPrimaryClip(ClipData.newPlainText("title", title));
                        toast(context.getApplicationContext(), "Title copied");
                    } else if (item.getItemId() == 2) {
                        Intent send = new Intent(Intent.ACTION_SEND);
                        send.setType("text/plain");
                        send.putExtra(Intent.EXTRA_TEXT, title);
                        launch(context, Intent.createChooser(send, null));
                    } else if (item.getItemId() == 3) {
                        Uri uri = Uri.parse("https://www.google.com/search?q=" + Uri.encode(title + " book"));
                        launch(context, new Intent(Intent.ACTION_VIEW, uri));
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "menu action failed", t);
                }
                return true;
            }
        });
        menu.show();
    }

    private static void launch(Context context, Intent intent) {
        if (!(context instanceof Activity)) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        context.startActivity(intent);
    }

    private static int dp(Context context, int value) {
        return (int) (value * context.getResources().getDisplayMetrics().density + 0.5f);
    }

    /** A round, semi-transparent button drawn in code: a download arrow, or three dots. */
    private static final class IconButton extends View {
        final boolean download;
        String url;
        String title;
        private final Paint background = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);

        IconButton(Context context, boolean download) {
            super(context);
            this.download = download;
            background.setColor(0xB3000000);
            stroke.setColor(0xFFFFFFFF);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setStrokeJoin(Paint.Join.ROUND);
            stroke.setStrokeWidth(dp(context, 2));
            setClickable(true);
            setContentDescription(download ? "Download cover" : "More actions");
            setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    IconButton self = (IconButton) v;
                    if (self.download) {
                        if (self.url != null) {
                            save(v.getContext().getApplicationContext(), self.url);
                        }
                    } else {
                        showMenu(v, self.title);
                    }
                }
            });
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            canvas.drawCircle(w / 2f, h / 2f, Math.min(w, h) / 2f, background);
            if (download) {
                canvas.drawLine(w * 0.5f, h * 0.27f, w * 0.5f, h * 0.62f, stroke);
                Path head = new Path();
                head.moveTo(w * 0.36f, h * 0.49f);
                head.lineTo(w * 0.5f, h * 0.63f);
                head.lineTo(w * 0.64f, h * 0.49f);
                canvas.drawPath(head, stroke);
                canvas.drawLine(w * 0.31f, h * 0.75f, w * 0.69f, h * 0.75f, stroke);
            } else {
                Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
                dot.setColor(0xFFFFFFFF);
                float r = w * 0.065f;
                canvas.drawCircle(w * 0.5f, h * 0.30f, r, dot);
                canvas.drawCircle(w * 0.5f, h * 0.50f, r, dot);
                canvas.drawCircle(w * 0.5f, h * 0.70f, r, dot);
            }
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
