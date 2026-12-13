package app.akami.extension.goodreads;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.util.Log;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.RelativeLayout;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.ref.WeakReference;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.Locale;
import java.util.WeakHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tools for the cover on a book's page: full-quality cover, a download button,
 * a quick actions button and saving the cover with a long press.
 */
final class CoverTools {
    private static final String TAG = "Akami";
    private static final String BUTTONS_TAG = "akami_cover_buttons";
    private static final int MAX_COVER_BYTES = 30 * 1024 * 1024;

    // "._SY475_.jpg" style size tokens, and the "/books/123s/" style letter sizes.
    private static final Pattern SIZE_SUFFIX = Pattern.compile("(\\._[^./]*_)(\\.[A-Za-z0-9]+)$");
    private static final Pattern LETTER_SIZE = Pattern.compile("(/books/\\d+)[sm](/)");

    private static final WeakHashMap<ImageView, WeakReference<Placement>> PLACEMENTS = new WeakHashMap<>();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private CoverTools() {
    }

    // ------------------------------------------------------------------ URLs

    static String toOriginal(String url) {
        if (url == null || url.length() == 0) {
            return url;
        }
        String result = url;
        for (int i = 0; i < 4; i++) {
            Matcher matcher = SIZE_SUFFIX.matcher(result);
            if (!matcher.find()) {
                break;
            }
            result = matcher.replaceFirst("$2");
        }
        Matcher letter = LETTER_SIZE.matcher(result);
        if (letter.find()) {
            result = letter.replaceFirst("$1l$2");
        }
        return result;
    }

    static String coverUrl(ImageView cover, String url) {
        if (url == null || cover == null) {
            return url;
        }
        if (AkamiPrefs.getBoolean(cover.getContext(), AkamiPrefs.KEY_COVER_HD, true)) {
            return toOriginal(url);
        }
        return url;
    }

    // ------------------------------------------------------------------ cover setup

    static void onBookCover(final ImageView cover, final String url, final String rawTitle) {
        if (cover == null) {
            return;
        }
        final Context context = cover.getContext();
        final boolean hasUrl = url != null && url.length() > 0;
        final String title = cleanTitle(rawTitle);
        final boolean download = hasUrl && AkamiPrefs.getBoolean(context, AkamiPrefs.KEY_COVER_SAVE, true);
        final boolean actions = title != null && AkamiPrefs.getBoolean(context, AkamiPrefs.KEY_COVER_MENU, true);

        removeButtons(cover);

        // Long-pressing the cover saves it. This always works, whatever the layout looks like.
        if (download) {
            cover.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    startSave(v.getContext(), url, title);
                    return true;
                }
            });
        }

        if (!download && !actions) {
            return;
        }
        if (!(cover.getParent() instanceof ViewGroup)) {
            return;
        }
        ViewGroup parent = (ViewGroup) cover.getParent();

        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setTag(BUTTONS_TAG);

        if (download) {
            IconButton button = new IconButton(context, IconButton.DOWNLOAD, "Download cover");
            button.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    startSave(v.getContext(), url, title);
                }
            });
            box.addView(button, new LinearLayout.LayoutParams(dp(context, 40), dp(context, 40)));
        }
        if (actions) {
            IconButton button = new IconButton(context, IconButton.MENU, "Cover options");
            button.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    showMenu(v, title);
                }
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(context, 40), dp(context, 40));
            if (box.getChildCount() > 0) {
                params.leftMargin = dp(context, 8);
            }
            box.addView(button, params);
        }

        ViewGroup.LayoutParams params = buildParams(parent, cover);
        if (params == null) {
            // Unknown layout type: the long press above still works.
            return;
        }
        parent.addView(box, params);

        Placement placement = new Placement(cover, box, parent);
        synchronized (PLACEMENTS) {
            PLACEMENTS.put(cover, new WeakReference<Placement>(placement));
        }
        placement.attach();
    }

    private static String cleanTitle(String title) {
        if (title == null) {
            return null;
        }
        String trimmed = title.trim();
        if (trimmed.length() == 0 || "null".equals(trimmed)) {
            return null;
        }
        return trimmed;
    }

    private static void removeButtons(ImageView cover) {
        Placement old = null;
        synchronized (PLACEMENTS) {
            WeakReference<Placement> reference = PLACEMENTS.remove(cover);
            if (reference != null) {
                old = reference.get();
            }
        }
        if (old != null) {
            old.detach();
        }
        if (cover.getParent() instanceof ViewGroup) {
            ViewGroup parent = (ViewGroup) cover.getParent();
            for (int i = parent.getChildCount() - 1; i >= 0; i--) {
                View child = parent.getChildAt(i);
                if (BUTTONS_TAG.equals(child.getTag())) {
                    parent.removeViewAt(i);
                }
            }
        }
    }

    /**
     * Layout parameters that pin the buttons to the cover's top-left corner. The exact
     * position is set afterwards by {@link Placement}, using margins. This handles
     * the ConstraintLayout the book page uses, as well as FrameLayout and RelativeLayout.
     */
    private static ViewGroup.LayoutParams buildParams(ViewGroup parent, View cover) {
        try {
            if (cover.getId() == View.NO_ID) {
                cover.setId(View.generateViewId());
            }
            int coverId = cover.getId();

            Class<?> layoutClass = parent.getClass();
            while (layoutClass != null
                    && !"androidx.constraintlayout.widget.ConstraintLayout".equals(layoutClass.getName())) {
                layoutClass = layoutClass.getSuperclass();
            }
            if (layoutClass != null) {
                Class<?> paramsClass = Class.forName(
                        "androidx.constraintlayout.widget.ConstraintLayout$LayoutParams",
                        true, layoutClass.getClassLoader());
                Object params = paramsClass.getConstructor(int.class, int.class).newInstance(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                paramsClass.getField("leftToLeft").setInt(params, coverId);
                paramsClass.getField("topToTop").setInt(params, coverId);
                return (ViewGroup.LayoutParams) params;
            }
            if (parent instanceof FrameLayout) {
                return new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                        Gravity.TOP | Gravity.LEFT);
            }
            if (parent instanceof RelativeLayout) {
                RelativeLayout.LayoutParams params = new RelativeLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                params.addRule(RelativeLayout.ALIGN_LEFT, coverId);
                params.addRule(RelativeLayout.ALIGN_TOP, coverId);
                return params;
            }
        } catch (Throwable t) {
            Log.w(TAG, "Could not build button layout params", t);
        }
        return null;
    }

    /** Keeps the buttons on the bottom corner of the cover picture as it loads and changes size. */
    private static final class Placement implements View.OnLayoutChangeListener, Runnable {
        private final ImageView cover;
        private final View box;
        private final ViewGroup parent;
        private int lastLeft = -1;
        private int lastTop = -1;

        Placement(ImageView cover, View box, ViewGroup parent) {
            this.cover = cover;
            this.box = box;
            this.parent = parent;
        }

        void attach() {
            cover.addOnLayoutChangeListener(this);
            run();
            // The cover loads asynchronously, so check a few more times.
            cover.postDelayed(this, 400);
            cover.postDelayed(this, 1200);
            cover.postDelayed(this, 3000);
        }

        void detach() {
            cover.removeOnLayoutChangeListener(this);
            cover.removeCallbacks(this);
        }

        @Override
        public void onLayoutChange(View v, int left, int top, int right, int bottom,
                                   int oldLeft, int oldTop, int oldRight, int oldBottom) {
            run();
        }

        @Override
        public void run() {
            try {
                if (box.getParent() != parent || cover.getWidth() == 0) {
                    return;
                }
                box.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
                int boxWidth = box.getMeasuredWidth();
                int boxHeight = box.getMeasuredHeight();
                int margin = dp(cover.getContext(), 8);

                RectF shown = shownImage(cover);
                int left;
                int top;
                if (shown != null) {
                    left = Math.round(shown.right) - boxWidth - margin;
                    top = Math.round(shown.bottom) - boxHeight - margin;
                } else {
                    left = cover.getWidth() - boxWidth - margin;
                    top = cover.getHeight() - boxHeight - margin;
                }
                left = Math.max(0, left);
                top = Math.max(0, top);

                // FrameLayout positions are relative to the parent, the others to the cover.
                if (parent instanceof FrameLayout && !isConstraint(parent)) {
                    left += cover.getLeft();
                    top += cover.getTop();
                }
                if (left == lastLeft && top == lastTop) {
                    return;
                }
                lastLeft = left;
                lastTop = top;

                ViewGroup.LayoutParams params = box.getLayoutParams();
                if (params instanceof ViewGroup.MarginLayoutParams) {
                    ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) params;
                    margins.leftMargin = left;
                    margins.topMargin = top;
                    box.setLayoutParams(margins);
                }
            } catch (Throwable t) {
                Log.w(TAG, "Placing cover buttons failed", t);
            }
        }
    }

    private static boolean isConstraint(ViewGroup parent) {
        Class<?> c = parent.getClass();
        while (c != null) {
            if ("androidx.constraintlayout.widget.ConstraintLayout".equals(c.getName())) {
                return true;
            }
            c = c.getSuperclass();
        }
        return false;
    }

    /** Where the picture is drawn inside the ImageView (assumes the default center-fit scaling). */
    private static RectF shownImage(ImageView view) {
        Drawable drawable = view.getDrawable();
        if (drawable == null) {
            return null;
        }
        int dw = drawable.getIntrinsicWidth();
        int dh = drawable.getIntrinsicHeight();
        if (dw <= 0 || dh <= 0) {
            return null;
        }
        float vw = view.getWidth() - view.getPaddingLeft() - view.getPaddingRight();
        float vh = view.getHeight() - view.getPaddingTop() - view.getPaddingBottom();
        if (vw <= 0 || vh <= 0) {
            return null;
        }
        float scale = Math.min(vw / dw, vh / dh);
        float w = dw * scale;
        float h = dh * scale;
        float left = view.getPaddingLeft() + (vw - w) / 2f;
        float top = view.getPaddingTop() + (vh - h) / 2f;
        return new RectF(left, top, left + w, top + h);
    }

    // ------------------------------------------------------------------ buttons

    /** A round button with an icon drawn in code, so no resources are needed. */
    private static final class IconButton extends View {
        static final int DOWNLOAD = 0;
        static final int MENU = 1;

        private final int kind;
        private final Paint background = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);

        IconButton(Context context, int kind, String description) {
            super(context);
            this.kind = kind;
            float density = context.getResources().getDisplayMetrics().density;

            background.setColor(0xB3000000);
            background.setStyle(Paint.Style.FILL);

            stroke.setColor(0xFFFFFFFF);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(2f * density);
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setStrokeJoin(Paint.Join.ROUND);

            fill.setColor(0xFFFFFFFF);
            fill.setStyle(Paint.Style.FILL);

            setContentDescription(description);
            setClickable(true);
            setFocusable(true);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            canvas.drawCircle(w / 2f, h / 2f, Math.min(w, h) / 2f, background);

            if (kind == DOWNLOAD) {
                canvas.drawLine(w * 0.5f, h * 0.27f, w * 0.5f, h * 0.60f, stroke);
                canvas.drawLine(w * 0.5f, h * 0.60f, w * 0.37f, h * 0.47f, stroke);
                canvas.drawLine(w * 0.5f, h * 0.60f, w * 0.63f, h * 0.47f, stroke);
                canvas.drawLine(w * 0.31f, h * 0.73f, w * 0.69f, h * 0.73f, stroke);
            } else {
                float r = 2.2f * getResources().getDisplayMetrics().density;
                canvas.drawCircle(w * 0.5f, h * 0.30f, r, fill);
                canvas.drawCircle(w * 0.5f, h * 0.50f, r, fill);
                canvas.drawCircle(w * 0.5f, h * 0.70f, r, fill);
            }
        }
    }

    // ------------------------------------------------------------------ quick actions

    private static void showMenu(View anchor, final String title) {
        final Context context = anchor.getContext();
        PopupMenu popup = new PopupMenu(context, anchor);
        Menu menu = popup.getMenu();
        menu.add(0, 1, 0, "Copy title");
        menu.add(0, 2, 1, "Share title");
        menu.add(0, 3, 2, "Search the web");
        menu.add(0, 4, 3, "Quotes on goodreads.com");
        menu.add(0, 5, 4, "Open on goodreads.com");
        popup.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
            @Override
            public boolean onMenuItemClick(MenuItem item) {
                try {
                    switch (item.getItemId()) {
                        case 1:
                            ClipboardManager clipboard =
                                    (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
                            if (clipboard != null) {
                                clipboard.setPrimaryClip(ClipData.newPlainText("Book title", title));
                                toast(context, "Title copied.");
                            }
                            return true;
                        case 2:
                            Intent send = new Intent(Intent.ACTION_SEND);
                            send.setType("text/plain");
                            send.putExtra(Intent.EXTRA_TEXT, title);
                            launch(context, Intent.createChooser(send, "Share title"));
                            return true;
                        case 3:
                            openWeb(context, "https://www.google.com/search?q=" + encode(title + " book"));
                            return true;
                        case 4:
                            openWeb(context, "https://www.goodreads.com/quotes/search?q=" + encode(title));
                            return true;
                        case 5:
                            openWeb(context, "https://www.goodreads.com/search?q=" + encode(title));
                            return true;
                        default:
                            return false;
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "Quick action failed", t);
                    return false;
                }
            }
        });
        popup.show();
    }

    private static String encode(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8");
        } catch (Throwable t) {
            return value;
        }
    }

    /** Opens a web page in the browser. A browser selector is used so Goodreads does not take the link back. */
    private static void openWeb(Context context, String url) {
        try {
            Intent intent = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER);
            intent.setData(Uri.parse(url));
            launch(context, intent);
        } catch (Throwable t) {
            launch(context, new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        }
    }

    private static void launch(Context context, Intent intent) {
        try {
            if (!(unwrap(context) instanceof Activity)) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            }
            context.startActivity(intent);
        } catch (Throwable t) {
            Log.w(TAG, "Could not launch intent", t);
            toast(context, "Nothing on this device can open that.");
        }
    }

    private static Context unwrap(Context context) {
        while (context instanceof ContextWrapper && !(context instanceof Activity)) {
            context = ((ContextWrapper) context).getBaseContext();
        }
        return context;
    }

    // ------------------------------------------------------------------ saving

    private static void startSave(Context context, final String url, final String title) {
        final Context app = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        toast(app, "Saving cover...");
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    String original = toOriginal(url);
                    byte[] data;
                    String usedUrl = original;
                    try {
                        data = download(original);
                    } catch (IOException first) {
                        if (original.equals(url)) {
                            throw first;
                        }
                        usedUrl = url;
                        data = download(url);
                    }
                    String extension = extensionOf(usedUrl);
                    String label = store(app, data, fileName(title, extension), mimeOf(extension));
                    toast(app, "Cover saved to " + label);
                } catch (SaveException e) {
                    Log.w(TAG, "Saving cover failed", e);
                    toast(app, e.getMessage());
                } catch (Throwable t) {
                    Log.w(TAG, "Saving cover failed", t);
                    toast(app, "Could not download the cover.");
                }
            }
        }).start();
    }

    private static byte[] download(String address) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        try {
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(30000);
            connection.setInstanceFollowRedirects(true);
            connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) AppleWebKit/537.36");
            int code = connection.getResponseCode();
            if (code != HttpURLConnection.HTTP_OK) {
                throw new IOException("HTTP " + code);
            }
            InputStream in = connection.getInputStream();
            try {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[16 * 1024];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    out.write(buffer, 0, read);
                    if (out.size() > MAX_COVER_BYTES) {
                        throw new IOException("Cover is too large");
                    }
                }
                if (out.size() == 0) {
                    throw new IOException("Empty cover");
                }
                return out.toByteArray();
            } finally {
                in.close();
            }
        } finally {
            connection.disconnect();
        }
    }

    private static String extensionOf(String address) {
        String path = address;
        int cut = path.indexOf('?');
        if (cut >= 0) {
            path = path.substring(0, cut);
        }
        int dot = path.lastIndexOf('.');
        if (dot >= 0 && dot > path.lastIndexOf('/')) {
            String extension = path.substring(dot + 1).toLowerCase(Locale.ROOT);
            if (extension.equals("jpg") || extension.equals("jpeg") || extension.equals("png")
                    || extension.equals("webp") || extension.equals("gif")) {
                return extension;
            }
        }
        return "jpg";
    }

    private static String mimeOf(String extension) {
        if (extension.equals("png")) {
            return "image/png";
        }
        if (extension.equals("webp")) {
            return "image/webp";
        }
        if (extension.equals("gif")) {
            return "image/gif";
        }
        return "image/jpeg";
    }

    private static String fileName(String title, String extension) {
        String base = title == null ? "Goodreads cover" : title.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", " ").trim();
        if (base.length() > 80) {
            base = base.substring(0, 80).trim();
        }
        if (base.length() == 0) {
            base = "Goodreads cover";
        }
        return base + " cover." + extension;
    }

    private static final class SaveException extends Exception {
        SaveException(String message) {
            super(message);
        }
    }

    /** Saves the cover in the folder the user chose, or in Pictures/Akami. Returns where it was saved. */
    private static String store(Context context, byte[] data, String name, String mime) throws SaveException {
        String tree = AkamiPrefs.getString(context, AkamiPrefs.KEY_COVER_DIR_URI, null);
        if (tree != null && tree.length() > 0) {
            try {
                Uri treeUri = Uri.parse(tree);
                Uri parent = DocumentsContract.buildDocumentUriUsingTree(
                        treeUri, DocumentsContract.getTreeDocumentId(treeUri));
                Uri document = DocumentsContract.createDocument(context.getContentResolver(), parent, mime, name);
                if (document == null) {
                    throw new IOException("Could not create the file");
                }
                OutputStream out = context.getContentResolver().openOutputStream(document);
                if (out == null) {
                    throw new IOException("Could not open the file");
                }
                try {
                    out.write(data);
                } finally {
                    out.close();
                }
                String label = AkamiPrefs.getString(context, AkamiPrefs.KEY_COVER_DIR_NAME, null);
                return label == null || label.length() == 0 ? "your folder" : label;
            } catch (Throwable t) {
                Log.w(TAG, "Saving to the chosen folder failed", t);
                throw new SaveException("Could not save to your folder. Choose it again in Akami's settings.");
            }
        }

        if (Build.VERSION.SDK_INT < 29) {
            throw new SaveException("Choose a save folder in Akami's settings first.");
        }
        try {
            ContentResolver resolver = context.getContentResolver();
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            values.put(MediaStore.MediaColumns.MIME_TYPE, mime);
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/Akami");
            values.put(MediaStore.MediaColumns.IS_PENDING, 1);
            Uri item = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
            if (item == null) {
                throw new IOException("Could not create the file");
            }
            OutputStream out = resolver.openOutputStream(item);
            if (out == null) {
                throw new IOException("Could not open the file");
            }
            try {
                out.write(data);
            } finally {
                out.close();
            }
            ContentValues done = new ContentValues();
            done.put(MediaStore.MediaColumns.IS_PENDING, 0);
            resolver.update(item, done, null, null);
            return "Pictures/Akami";
        } catch (Throwable t) {
            Log.w(TAG, "Saving to Pictures failed", t);
            throw new SaveException("Could not save the cover.");
        }
    }

    // ------------------------------------------------------------------ helpers

    static void toast(final Context context, final String message) {
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                try {
                    Toast.makeText(context, message, Toast.LENGTH_SHORT).show();
                } catch (Throwable ignored) {
                    // The UI may be gone.
                }
            }
        });
    }

    private static int dp(Context context, int value) {
        return (int) (value * context.getResources().getDisplayMetrics().density + 0.5f);
    }
}
