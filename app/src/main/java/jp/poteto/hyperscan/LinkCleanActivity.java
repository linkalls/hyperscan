package jp.poteto.hyperscan;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Insets;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PersistableBundle;
import android.text.Layout;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public final class LinkCleanActivity extends Activity {
    static final String TRACKING = "remove_tracking", AFFILIATE = "remove_affiliate", AUTO = "auto_clean_qr";
    static final String REVIEW = "jp.poteto.hyperscan.REVIEW_LINK";

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable[] cleanCopyReset = new Runnable[1];
    private final Runnable[] originalCopyReset = new Runnable[1];

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("url-cleaner", MODE_PRIVATE);
    }

    static LinkCleaner.Result clean(Context c, String raw) {
        var settings = prefs(c);
        return LinkCleaner.clean(raw, settings.getBoolean(TRACKING, true), settings.getBoolean(AFFILIATE, true));
    }

    static void review(Activity a, String raw) {
        a.startActivity(new Intent(a, LinkCleanActivity.class).setAction(REVIEW).putExtra(Intent.EXTRA_TEXT, raw));
    }

    @Override protected void attachBaseContext(Context base) {
        if (Build.VERSION.SDK_INT < 33) {
            String tag = base.getSharedPreferences("ui", MODE_PRIVATE).getString("language", "");
            if (tag.equals("ja") || tag.equals("en")) {
                var config = new android.content.res.Configuration(base.getResources().getConfiguration());
                config.setLocale(java.util.Locale.forLanguageTag(tag));
                base = base.createConfigurationContext(config);
            }
        }
        super.attachBaseContext(base);
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        String link = oneUrl(getIntent());
        if (link == null) {
            finish();
            return;
        }

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(UiStyle.BG);
        scroll.setVerticalScrollBarEnabled(false);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(16), dp(20), dp(20));
        box.setClipToPadding(false);
        box.setOnApplyWindowInsetsListener((v, wi) -> {
            Insets safe = wi.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(dp(20) + safe.left, dp(16) + safe.top, dp(20) + safe.right, dp(20) + safe.bottom);
            return wi;
        });
        scroll.addView(box, new ScrollView.LayoutParams(-1, -2));

        LinearLayout topBar = new LinearLayout(this);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        box.addView(topBar, new LinearLayout.LayoutParams(-1, -2));

        ImageButton back = UiStyle.iconButton(this, R.drawable.ic_back, R.string.back, false);
        LinearLayout.LayoutParams backParams = new LinearLayout.LayoutParams(dp(48), dp(48));
        backParams.setMarginEnd(dp(12));
        topBar.addView(back, backParams);
        back.setOnClickListener(v -> {
            UiStyle.hapticTick(v);
            finish();
        });

        TextView heading = UiStyle.text(this, getString(R.string.clean_title), 22, UiStyle.TEXT);
        heading.setTypeface(UiStyle.medium());
        heading.setAccessibilityHeading(true);
        topBar.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));

        TextView subtitle = UiStyle.text(this, getString(R.string.clean_offline), 14, UiStyle.MUTED);
        subtitle.setLineSpacing(0f, 1.3f);
        LinearLayout.LayoutParams subParams = new LinearLayout.LayoutParams(-1, -2);
        subParams.topMargin = dp(12);
        box.addView(subtitle, subParams);

        var result = clean(this, link);
        if (result.changed()) {
            addBadge(box, getString(R.string.clean_removed_count, result.removed()), true);
            card(box, R.string.clean_result, result.cleaned(), R.string.copy_clean, true, cleanCopyReset);
            card(box, R.string.clean_original, link, R.string.copy_original, false, originalCopyReset);
        } else {
            addBadge(box, getString(R.string.clean_unchanged), false);
            card(box, R.string.clean_original, link, R.string.copy_original, true, originalCopyReset);
        }

        Button close = UiStyle.button(this, getString(R.string.close), false, 15);
        LinearLayout.LayoutParams closeParams = new LinearLayout.LayoutParams(-1, -2);
        closeParams.topMargin = dp(16);
        box.addView(close, closeParams);
        close.setOnClickListener(v -> {
            UiStyle.hapticTick(v);
            finish();
        });

        setContentView(scroll);
        UiStyle.applyEdgeToEdge(getWindow());
    }

    @Override protected void onDestroy() {
        if (cleanCopyReset[0] != null) ui.removeCallbacks(cleanCopyReset[0]);
        if (originalCopyReset[0] != null) ui.removeCallbacks(originalCopyReset[0]);
        super.onDestroy();
    }

    private void addBadge(LinearLayout parent, String text, boolean accent) {
        TextView badge = UiStyle.text(this, text, 13, accent ? UiStyle.ACCENT : UiStyle.MUTED);
        badge.setTypeface(UiStyle.medium());
        badge.setPadding(dp(12), dp(7), dp(12), dp(7));
        badge.setBackground(UiStyle.card(this,
                accent ? UiStyle.SURFACE_SELECTED : UiStyle.SURFACE_ELEVATED,
                14,
                accent ? UiStyle.STROKE_SELECTED : UiStyle.STROKE));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.topMargin = dp(14);
        parent.addView(badge, p);
    }

    private static String oneUrl(Intent intent) {
        if (intent == null) return null;
        String action = intent.getAction();
        if (!REVIEW.equals(action)) return null;
        try {
            CharSequence share = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
            if (share == null || share.length() > 8192) return null;
            String s = share.toString().trim();
            return ScanRoutes.classify(s).kind() == ScanRoutes.Kind.WEB ? s : null;
        } catch (RuntimeException invalidIntent) { return null; }
    }

    private void card(LinearLayout parent, int label, String url, int copyAction,
                      boolean primary, Runnable[] resetSlot) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(16), dp(15), dp(16), dp(15));
        c.setBackground(UiStyle.card(this, UiStyle.SURFACE, 24,
                primary ? UiStyle.STROKE_SELECTED : UiStyle.STROKE));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(12);
        parent.addView(c, p);

        TextView heading = UiStyle.text(this, getString(label), 13, primary ? UiStyle.ACCENT : UiStyle.MUTED);
        heading.setTypeface(UiStyle.medium());
        heading.setLetterSpacing(0.03f);
        heading.setAccessibilityHeading(true);
        c.addView(heading, new LinearLayout.LayoutParams(-1, -2));

        TextView value = UiStyle.text(this, url, 14, UiStyle.TEXT);
        value.setTextDirection(View.TEXT_DIRECTION_LTR);
        value.setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE);
        value.setLineSpacing(0f, 1.3f);
        value.setTextIsSelectable(true);
        value.setPadding(dp(12), dp(10), dp(12), dp(10));
        value.setBackground(UiStyle.card(this, UiStyle.SURFACE_WELL, 14, UiStyle.STROKE));
        LinearLayout.LayoutParams urlParams = new LinearLayout.LayoutParams(-1, -2);
        urlParams.topMargin = dp(10);
        c.addView(value, urlParams);

        Button btn = UiStyle.button(this, getString(copyAction), primary, 14);
        UiStyle.setButtonIcon(this, btn, R.drawable.ic_copy, 17);
        LinearLayout.LayoutParams btnParams = new LinearLayout.LayoutParams(-1, -2);
        btnParams.topMargin = dp(12);
        c.addView(btn, btnParams);
        btn.setOnClickListener(v -> {
            copy(this, url);
            UiStyle.flashCopied(this, btn, copyAction, R.drawable.ic_copy, ui, resetSlot);
        });
    }

    static void copy(Activity a, String value) {
        if (value == null || value.isEmpty()) return;
        var clipboard = a.getSystemService(ClipboardManager.class);
        if (clipboard == null) return;
        ClipData clip = ClipData.newPlainText(a.getString(R.string.detected), value);
        if (Build.VERSION.SDK_INT >= 33) {
            PersistableBundle meta = new PersistableBundle();
            meta.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true);
            clip.getDescription().setExtras(meta);
        }
        clipboard.setPrimaryClip(clip);
        if (Build.VERSION.SDK_INT < 33) Toast.makeText(a, R.string.copied, Toast.LENGTH_SHORT).show();
    }

    private int dp(int x) { return UiStyle.dp(this, x); }
}
