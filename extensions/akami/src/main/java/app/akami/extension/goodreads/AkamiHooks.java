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

    /** Called when the book page binds its cover image (before the size is chosen). */
    public static void onBookCover(ImageView view, String url, String title) {
        CoverTools.onBookCover(view, url, title);
    }

    /** Called with the cover URL right before Goodreads loads it; returns the URL to load. */
    public static String coverUrl(ImageView view, String url) {
        return CoverTools.coverUrl(view, url);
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
