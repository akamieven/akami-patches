package app.akami.extension.goodreads;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.os.Build;
import android.util.Log;
import android.util.SparseArray;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.TextView;

import java.io.File;
import java.util.WeakHashMap;

/**
 * Applies the user's chosen font file to every TextView of every activity.
 *
 * It keeps the original weight and italic style of each view, so bold titles stay bold.
 */
final class FontApplier {
    private static final String TAG = "Akami";

    private static final WeakHashMap<Activity, Boolean> HOOKED = new WeakHashMap<>();
    private static final SparseArray<Typeface> STYLED = new SparseArray<>();

    private static Typeface base;
    private static long baseStamp = -1;

    private FontApplier() {
    }

    /** Loads (or reloads when the file changed) the base typeface. Returns false if the font is off or unusable. */
    private static synchronized boolean ensureLoaded(Context context) {
        if (!AkamiPrefs.getBoolean(context, AkamiPrefs.KEY_FONT_ENABLED, false)) {
            return false;
        }
        File file = AkamiPrefs.fontFile(context);
        if (!file.isFile()) {
            return false;
        }
        long stamp = file.lastModified() + file.length();
        if (base == null || stamp != baseStamp) {
            try {
                Typeface loaded = Typeface.createFromFile(file);
                if (loaded == null) {
                    base = null;
                    return false;
                }
                base = loaded;
                baseStamp = stamp;
                STYLED.clear();
            } catch (Throwable t) {
                Log.w(TAG, "Could not load custom font", t);
                base = null;
                return false;
            }
        }
        return base != null;
    }

    private static synchronized Typeface styled(Typeface current) {
        int weight = 400;
        boolean italic = false;
        if (current != null) {
            italic = current.isItalic();
            if (Build.VERSION.SDK_INT >= 28) {
                weight = current.getWeight();
            } else {
                weight = current.isBold() ? 700 : 400;
            }
        }
        int key = weight * 2 + (italic ? 1 : 0);
        Typeface result = STYLED.get(key);
        if (result == null) {
            if (Build.VERSION.SDK_INT >= 28) {
                result = Typeface.create(base, weight, italic);
            } else {
                int style = weight >= 600 ? Typeface.BOLD : Typeface.NORMAL;
                if (italic) {
                    style |= Typeface.ITALIC;
                }
                result = Typeface.create(base, style);
            }
            STYLED.put(key, result);
        }
        return result;
    }

    static void applyTo(Activity activity) {
        try {
            if (!ensureLoaded(activity)) {
                return;
            }
            View decor = activity.getWindow().getDecorView();
            walk(decor);
        } catch (Throwable t) {
            Log.w(TAG, "Applying font failed", t);
        }
    }

    private static void walk(View view) {
        if (view instanceof TextView) {
            TextView textView = (TextView) view;
            Typeface current = textView.getTypeface();
            Typeface target = styled(current);
            if (current != target) {
                textView.setTypeface(target);
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                walk(group.getChildAt(i));
            }
        }
    }

    /** Re-applies the font whenever the activity's layout changes (scrolling lists, new screens, ...). */
    static void attach(final Activity activity) {
        synchronized (HOOKED) {
            if (HOOKED.containsKey(activity)) {
                return;
            }
            HOOKED.put(activity, Boolean.TRUE);
        }
        final View decor = activity.getWindow().getDecorView();
        final Runnable apply = new Runnable() {
            @Override
            public void run() {
                applyTo(activity);
            }
        };
        decor.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
            @Override
            public void onGlobalLayout() {
                decor.removeCallbacks(apply);
                decor.post(apply);
            }
        });
    }

    static void refresh(final Activity activity) {
        activity.getWindow().getDecorView().post(new Runnable() {
            @Override
            public void run() {
                applyTo(activity);
            }
        });
    }
}
