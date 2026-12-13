package app.akami.extension.goodreads;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Adds the "Akami's settings" row to the top of Goodreads' Settings screen. */
final class SettingsEntry {
    private static final String WRAPPER_TAG = "akami_settings_wrapper";

    private SettingsEntry() {
    }

    static void install(View root) {
        ScrollView scroll = findScrollView(root);
        if (scroll == null || scroll.getChildCount() != 1) {
            return;
        }
        View original = scroll.getChildAt(0);
        if (WRAPPER_TAG.equals(original.getTag())) {
            return;
        }

        Context context = scroll.getContext();
        scroll.removeView(original);

        LinearLayout wrapper = new LinearLayout(context);
        wrapper.setOrientation(LinearLayout.VERTICAL);
        wrapper.setTag(WRAPPER_TAG);

        wrapper.addView(buildRow(context), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        wrapper.addView(original, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        scroll.addView(wrapper, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private static ScrollView findScrollView(View view) {
        if (view instanceof ScrollView) {
            return (ScrollView) view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                ScrollView found = findScrollView(group.getChildAt(i));
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static View buildRow(Context context) {
        boolean night = (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        int cardColor = night ? 0xFF2A2420 : 0xFFF3EEE4;
        int titleColor = night ? 0xFFF2EDE4 : 0xFF2B2118;
        int subColor = night ? 0xFFB8AEA0 : 0xFF6D6254;

        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(context, 18), dp(context, 14), dp(context, 14), dp(context, 14));

        GradientDrawable background = new GradientDrawable();
        background.setColor(cardColor);
        background.setCornerRadius(dp(context, 18));
        row.setBackground(background);

        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(LinearLayout.VERTICAL);

        TextView title = new TextView(context);
        title.setText("Akami's settings");
        title.setTextColor(titleColor);
        title.setTextSize(16);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        texts.addView(title);

        TextView subtitle = new TextView(context);
        subtitle.setText("Font, book covers and more");
        subtitle.setTextColor(subColor);
        subtitle.setTextSize(13);
        texts.addView(subtitle);

        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView chevron = new TextView(context);
        chevron.setText("\u203A");
        chevron.setTextColor(subColor);
        chevron.setTextSize(26);
        row.addView(chevron);

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        int margin = dp(context, 16);
        params.setMargins(margin, margin, margin, 0);
        row.setLayoutParams(params);

        row.setClickable(true);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Context c = v.getContext();
                Intent intent = new Intent(c, AkamiSettingsActivity.class);
                if (!(unwrap(c) instanceof Activity)) {
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                }
                c.startActivity(intent);
            }
        });
        return row;
    }

    private static Context unwrap(Context context) {
        while (context instanceof ContextWrapper && !(context instanceof Activity)) {
            context = ((ContextWrapper) context).getBaseContext();
        }
        return context;
    }

    private static int dp(Context context, int value) {
        return (int) (value * context.getResources().getDisplayMetrics().density + 0.5f);
    }
}
