package app.akami.extension.goodreads;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/** The "Akami's settings" screen. Every Akami feature gets its own switch here. */
public class AkamiSettingsActivity extends Activity {
    private static final int REQUEST_FONT = 4711;
    private static final int REQUEST_FOLDER = 4712;

    private int bg;
    private int fg;
    private int sub;
    private int card;
    private int accent;

    private TextView fontStatus;
    private TextView folderStatus;
    private Switch fontSwitch;
    private boolean updatingSwitch;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        boolean night = (getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        bg = night ? 0xFF181513 : 0xFFFBF8F2;
        fg = night ? 0xFFF2EDE4 : 0xFF2B2118;
        sub = night ? 0xFFB8AEA0 : 0xFF6D6254;
        card = night ? 0xFF2A2420 : 0xFFF3EEE4;
        accent = night ? 0xFFE0B97A : 0xFF8A5A1C;

        setTitle("Akami's settings");
        getWindow().getDecorView().setBackgroundColor(bg);

        final LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        final int pad = dp(16);
        root.setPadding(pad, pad, pad, pad);

        TextView header = text("Akami's settings", 26, fg, true);
        header.setPadding(0, dp(8), 0, dp(4));
        root.addView(header);
        root.addView(text("Changes made to Goodreads by Akami's patches.", 14, sub, false));

        // ------------------------------------------------------------ font
        root.addView(sectionTitle("Font"));

        LinearLayout fontCard = card();
        fontSwitch = new Switch(this);
        fontCard.addView(switchRow(
                "Use custom font",
                "Applies your font file to all text in the app.",
                fontSwitch));
        fontSwitch.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton button, boolean checked) {
                if (updatingSwitch) {
                    return;
                }
                if (checked && !AkamiPrefs.fontFile(AkamiSettingsActivity.this).isFile()) {
                    setFontSwitch(false);
                    toast("Choose a font file first.");
                    return;
                }
                AkamiPrefs.setBoolean(AkamiSettingsActivity.this, AkamiPrefs.KEY_FONT_ENABLED, checked);
                if (checked) {
                    FontApplier.refresh(AkamiSettingsActivity.this);
                } else {
                    toast("Restart the app to go back to the original font.");
                }
                updateFontStatus();
            }
        });

        fontCard.addView(divider());
        fontCard.addView(actionRow("Choose font file", "TTF or OTF, from any app or folder.", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickFont();
            }
        }));
        fontCard.addView(divider());
        fontCard.addView(actionRow("Remove custom font", "Deletes the stored copy of the font.", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                removeFont();
            }
        }));
        root.addView(fontCard);

        fontStatus = text("", 13, sub, false);
        fontStatus.setPadding(dp(4), dp(8), dp(4), 0);
        root.addView(fontStatus);

        // ------------------------------------------------------------ covers
        root.addView(sectionTitle("Book covers"));

        LinearLayout coverCard = card();
        coverCard.addView(prefSwitchRow(
                "Full-quality covers",
                "Loads the original cover on a book's page instead of the small version.",
                AkamiPrefs.KEY_COVER_HD));
        coverCard.addView(divider());
        coverCard.addView(prefSwitchRow(
                "Download button",
                "Shows a download button on the cover. Long-pressing the cover saves it too.",
                AkamiPrefs.KEY_COVER_SAVE));
        coverCard.addView(divider());
        coverCard.addView(prefSwitchRow(
                "Quick actions button",
                "A button on the cover to copy or share the book's title, search it on the web, or find its quotes.",
                AkamiPrefs.KEY_COVER_MENU));
        coverCard.addView(divider());
        coverCard.addView(actionRow("Save folder", "Choose where downloaded covers are saved.", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickFolder();
            }
        }));
        coverCard.addView(divider());
        coverCard.addView(actionRow("Use default folder", "Pictures/Akami.", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                AkamiPrefs.setString(AkamiSettingsActivity.this, AkamiPrefs.KEY_COVER_DIR_URI, null);
                AkamiPrefs.setString(AkamiSettingsActivity.this, AkamiPrefs.KEY_COVER_DIR_NAME, null);
                updateFolderStatus();
                toast("Covers will be saved to Pictures/Akami.");
            }
        }));
        root.addView(coverCard);

        folderStatus = text("", 13, sub, false);
        folderStatus.setPadding(dp(4), dp(8), dp(4), 0);
        root.addView(folderStatus);

        TextView hint = text("Open the book page again after changing these.", 13, sub, false);
        hint.setPadding(dp(4), dp(8), dp(4), 0);
        root.addView(hint);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        scroll.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            @SuppressWarnings("deprecation")
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                root.setPadding(
                        pad + insets.getSystemWindowInsetLeft(),
                        pad + insets.getSystemWindowInsetTop(),
                        pad + insets.getSystemWindowInsetRight(),
                        pad + insets.getSystemWindowInsetBottom());
                return insets;
            }
        });
        setContentView(scroll);

        setFontSwitch(AkamiPrefs.getBoolean(this, AkamiPrefs.KEY_FONT_ENABLED, false)
                && AkamiPrefs.fontFile(this).isFile());
        updateFontStatus();
        updateFolderStatus();
    }

    // ---------------------------------------------------------------- font

    private void pickFont() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "font/ttf", "font/otf", "font/sfnt",
                "application/x-font-ttf", "application/x-font-otf", "application/x-font-opentype",
                "application/octet-stream"});
        try {
            startActivityForResult(intent, REQUEST_FONT);
        } catch (Throwable t) {
            toast("No file picker is available on this device.");
        }
    }

    private void pickFolder() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        try {
            startActivityForResult(intent, REQUEST_FOLDER);
        } catch (Throwable t) {
            toast("No folder picker is available on this device.");
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        final Uri uri = data.getData();

        if (requestCode == REQUEST_FOLDER) {
            saveFolder(uri, data.getFlags());
            return;
        }
        if (requestCode != REQUEST_FONT) {
            return;
        }
        final Context context = getApplicationContext();
        new Thread(new Runnable() {
            @Override
            public void run() {
                final String error = importFont(context, uri);
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (error != null) {
                            toast(error);
                        } else {
                            setFontSwitch(true);
                            FontApplier.refresh(AkamiSettingsActivity.this);
                            toast("Font applied.");
                        }
                        updateFontStatus();
                    }
                });
            }
        }).start();
    }

    private void saveFolder(Uri uri, int flags) {
        try {
            int grant = flags & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            getContentResolver().takePersistableUriPermission(uri,
                    grant != 0 ? grant : (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION));
        } catch (Throwable t) {
            toast("Could not keep access to that folder.");
            return;
        }
        AkamiPrefs.setString(this, AkamiPrefs.KEY_COVER_DIR_URI, uri.toString());
        AkamiPrefs.setString(this, AkamiPrefs.KEY_COVER_DIR_NAME, folderName(uri));
        updateFolderStatus();
        toast("Save folder set.");
    }

    private String folderName(Uri tree) {
        Cursor cursor = null;
        try {
            Uri document = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree));
            cursor = getContentResolver().query(document,
                    new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                String name = cursor.getString(0);
                if (name != null && name.length() > 0) {
                    return name;
                }
            }
        } catch (Throwable ignored) {
            // Fall through to the document id.
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        try {
            String id = DocumentsContract.getTreeDocumentId(tree);
            int colon = id.indexOf(':');
            return colon >= 0 && colon < id.length() - 1 ? id.substring(colon + 1) : id;
        } catch (Throwable t) {
            return "your folder";
        }
    }

    /** Copies the picked file into the app's storage. Returns an error message, or null on success. */
    private String importFont(Context context, Uri uri) {
        File target = AkamiPrefs.fontFile(context);
        File temp = new File(target.getParentFile(), "akami_font.tmp");
        try {
            InputStream in = getContentResolver().openInputStream(uri);
            if (in == null) {
                return "Could not open that file.";
            }
            try {
                OutputStream out = new FileOutputStream(temp);
                try {
                    byte[] buffer = new byte[16 * 1024];
                    int read;
                    while ((read = in.read(buffer)) != -1) {
                        out.write(buffer, 0, read);
                    }
                } finally {
                    out.close();
                }
            } finally {
                in.close();
            }

            Typeface test = Typeface.createFromFile(temp);
            if (test == null || test == Typeface.DEFAULT) {
                temp.delete();
                return "That file is not a valid font.";
            }

            if (target.exists()) {
                target.delete();
            }
            if (!temp.renameTo(target)) {
                temp.delete();
                return "Could not save the font.";
            }
            AkamiPrefs.setString(context, AkamiPrefs.KEY_FONT_NAME, displayName(uri));
            AkamiPrefs.setBoolean(context, AkamiPrefs.KEY_FONT_ENABLED, true);
            return null;
        } catch (Throwable t) {
            temp.delete();
            return "That file is not a valid font.";
        }
    }

    private String displayName(Uri uri) {
        Cursor cursor = null;
        try {
            cursor = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                String name = cursor.getString(0);
                if (name != null && name.length() > 0) {
                    return name;
                }
            }
        } catch (Throwable ignored) {
            // Fall through to the generic name.
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        return "Custom font";
    }

    private void removeFont() {
        File file = AkamiPrefs.fontFile(this);
        if (file.exists()) {
            file.delete();
        }
        AkamiPrefs.setBoolean(this, AkamiPrefs.KEY_FONT_ENABLED, false);
        AkamiPrefs.setString(this, AkamiPrefs.KEY_FONT_NAME, null);
        setFontSwitch(false);
        updateFontStatus();
        toast("Font removed. Restart the app to go back to the original font.");
    }

    private void updateFontStatus() {
        boolean has = AkamiPrefs.fontFile(this).isFile();
        String name = AkamiPrefs.getString(this, AkamiPrefs.KEY_FONT_NAME, null);
        if (!has) {
            fontStatus.setText("No font selected. Goodreads uses its own fonts.");
        } else {
            fontStatus.setText("Selected font: " + (name == null ? "Custom font" : name));
        }
    }

    private void updateFolderStatus() {
        String uri = AkamiPrefs.getString(this, AkamiPrefs.KEY_COVER_DIR_URI, null);
        String name = AkamiPrefs.getString(this, AkamiPrefs.KEY_COVER_DIR_NAME, null);
        if (uri == null || uri.length() == 0) {
            folderStatus.setText("Covers are saved to Pictures/Akami.");
        } else {
            folderStatus.setText("Covers are saved to: " + (name == null ? "your folder" : name));
        }
    }

    private void setFontSwitch(boolean checked) {
        updatingSwitch = true;
        fontSwitch.setChecked(checked);
        updatingSwitch = false;
    }

    // ---------------------------------------------------------------- UI helpers

    private TextView text(String value, int sp, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(sp);
        view.setTextColor(color);
        if (bold) {
            view.setTypeface(Typeface.DEFAULT_BOLD);
        }
        return view;
    }

    private View sectionTitle(String title) {
        TextView view = text(title, 14, accent, true);
        view.setPadding(dp(4), dp(24), 0, dp(8));
        return view;
    }

    private LinearLayout card() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(card);
        shape.setCornerRadius(dp(20));
        layout.setBackground(shape);
        return layout;
    }

    private View divider() {
        View view = new View(this);
        view.setBackgroundColor(bg);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        params.setMargins(dp(16), 0, dp(16), 0);
        view.setLayoutParams(params);
        return view;
    }

    private View switchRow(String title, String subtitle, Switch toggle) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(18), dp(14), dp(14), dp(14));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(text(title, 16, fg, true));
        texts.addView(text(subtitle, 13, sub, false));
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(toggle);
        return row;
    }

    /** A row with a switch that is saved straight into the preference with the given key (on by default). */
    private View prefSwitchRow(String title, String subtitle, final String key) {
        Switch toggle = new Switch(this);
        toggle.setChecked(AkamiPrefs.getBoolean(this, key, true));
        toggle.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton button, boolean checked) {
                AkamiPrefs.setBoolean(AkamiSettingsActivity.this, key, checked);
            }
        });
        return switchRow(title, subtitle, toggle);
    }

    private View actionRow(String title, String subtitle, View.OnClickListener listener) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(18), dp(14), dp(14), dp(14));
        row.addView(text(title, 16, fg, true));
        row.addView(text(subtitle, 13, sub, false));
        row.setClickable(true);
        row.setOnClickListener(listener);
        return row;
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
