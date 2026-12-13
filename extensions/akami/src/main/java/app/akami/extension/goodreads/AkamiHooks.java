package app.akami.extension.goodreads;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.ImageView;

/** Entry points called from the patched Goodreads code. */
public final class AkamiHooks {
    private static final String TAG = "Akami";
    private static boolean registered;

    private AkamiHooks() {
    }

    /** Called at the start of MyApplication.attachBaseContext. */
    public static void onAppAttach(Context context) {
        try {
            if (registered || !(context instanceof Application)) {
                return;
            }
            registered = true;
            ((Application) context).registerActivityLifecycleCallbacks(new Lifecycle());
        } catch (Throwable t) {
            Log.w(TAG, "onAppAttach failed", t);
        }
    }

    /** Called with the view returned by Goodreads' Settings fragment. */
    public static void onSettingsView(View root) {
        try {
            SettingsEntry.install(root);
        } catch (Throwable t) {
            Log.w(TAG, "onSettingsView failed", t);
        }
    }

    /** Called with the cover URL of a book's page; returns the URL that should be loaded. */
    public static String coverUrl(ImageView cover, String url) {
        try {
            return CoverTools.coverUrl(cover, url);
        } catch (Throwable t) {
            Log.w(TAG, "coverUrl failed", t);
            return url;
        }
    }

    /** Called after the cover of a book's page was set up. */
    public static void onBookCover(ImageView cover, String url, String title) {
        try {
            CoverTools.onBookCover(cover, url, title);
        } catch (Throwable t) {
            Log.w(TAG, "onBookCover failed", t);
        }
    }

    private static final class Lifecycle implements Application.ActivityLifecycleCallbacks {
        @Override
        public void onActivityCreated(Activity activity, Bundle savedInstanceState) {
            FontApplier.attach(activity);
        }

        @Override
        public void onActivityStarted(Activity activity) {
        }

        @Override
        public void onActivityResumed(Activity activity) {
            FontApplier.refresh(activity);
        }

        @Override
        public void onActivityPaused(Activity activity) {
        }

        @Override
        public void onActivityStopped(Activity activity) {
        }

        @Override
        public void onActivitySaveInstanceState(Activity activity, Bundle outState) {
        }

        @Override
        public void onActivityDestroyed(Activity activity) {
        }
    }
}
