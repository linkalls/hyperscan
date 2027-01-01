package jp.poteto.hyperscan;

import android.Manifest;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.app.LocaleManager;
import android.app.StatusBarManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.Icon;
import android.hardware.camera2.*;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.net.Uri;
import android.os.*;
import android.text.TextUtils;
import android.util.Range;
import android.util.Size;
import android.view.*;
import android.widget.*;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import java.util.Arrays;

public final class ScanActivity extends Activity implements SurfaceHolder.Callback {
    private static final int PAGE_ROOT = 0, PAGE_LANG = 1, PAGE_CLEAN = 2;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable[] copyReset = new Runnable[1];
    private HandlerThread worker;
    private SurfaceView preview;
    private TextView hint, output, resultType, resultDetail, statusCaption;
    private ImageView resultIcon;
    private View scannerActions;
    private Finder finder;
    private Button action, torchButton, dockActionButton, copyButton, cleanButton;
    private String selectedWebUrl;
    private ImageButton optionsButton;
    private boolean googleRunning;
    private volatile boolean sheetOpen;
    private Dialog settingsSheet, textSheet;
    private int sheetPage = PAGE_ROOT;
    private Runnable pendingGoogle;
    private long googleTapAt;
    private int cameraConnections;
    private LinearLayout resultCard;
    private FrameLayout panel;
    private CameraDevice camera;
    private CameraCaptureSession session;
    private CaptureRequest.Builder request;
    private ImageReader imageReader;
    private boolean resumed, opening, torch, hasFlash, supportsContinuousFocus, initialPermissionAsked;
    private volatile boolean resultPending;
    private volatile int generation;
    private Size size;
    private String cameraId;
    private Range<Integer> scanFps;
    private ScanRoutes.Route route;
    private long resumedAt, tileTapAt = -1;
    private StartupTrace startup;
    private boolean sessionRequested;
    private Runnable startupTimeout;
    private OnBackInvokedCallback resultBackCallback;
    private boolean resultBackRegistered;

    @Override protected void attachBaseContext(android.content.Context base) {
        // Android 13+ applies LocaleManager automatically, including localized system settings.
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

    private String currentLanguageTag() {
        LocaleManager manager = Build.VERSION.SDK_INT >= 33 ? getSystemService(LocaleManager.class) : null;
        if (manager != null) {
            LocaleList locales = manager.getApplicationLocales();
            return locales.isEmpty() ? "" : locales.get(0).getLanguage();
        }
        return getSharedPreferences("ui", MODE_PRIVATE).getString("language", "");
    }

    private String currentLanguageLabel() {
        String tag = currentLanguageTag();
        if ("ja".equals(tag)) return "日本語";
        if ("en".equals(tag)) return "English";
        return getString(R.string.system_language);
    }

    private void showLanguage(LinearLayout body) {
        sheetPage = PAGE_LANG;
        var prefs = getSharedPreferences("ui", MODE_PRIVATE);
        LocaleManager manager = Build.VERSION.SDK_INT >= 33 ? getSystemService(LocaleManager.class) : null;
        String tag = currentLanguageTag();
        sheetHeader(body, R.string.language, R.string.language_hint, true);
        String[] tags = {"", "ja", "en"};
        String[] names = {getString(R.string.system_language), "日本語", "English"};
        for (int i = 0; i < tags.length; i++) {
            String selected = tags[i];
            boolean current = tag.equals(selected);
            View row = sheetRow(body, names[i], null, 0, current, () -> {
                UiStyle.hapticTick(body);
                closeOptions();
                if (current) return;
                if (manager != null) manager.setApplicationLocales(LocaleList.forLanguageTags(selected));
                else {
                    prefs.edit().putString("language", selected).apply();
                    recreate();
                }
            });
            if (current) row.setStateDescription(getString(R.string.selected));
        }
        animateSheetSwap(body);
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        readTileTap(getIntent());
        initialPermissionAsked = state != null && state.getBoolean("asked");
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        buildUi();
        UiStyle.applyEdgeToEdge(getWindow());
        if (Build.VERSION.SDK_INT >= 33) {
            resultBackCallback = () -> {
                if (route != null) resetScan();
            };
        }
    }

    @Override protected void onDestroy() {
        clearCopyReset();
        unregisterResultBack();
        if (settingsSheet != null) {
            settingsSheet.dismiss();
            settingsSheet = null;
        }
        if (textSheet != null) {
            textSheet.dismiss();
            textSheet = null;
        }
        super.onDestroy();
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        if (route != null) {
            resetScan();
            return;
        }
        super.onBackPressed();
    }

    private void syncResultBack() {
        if (Build.VERSION.SDK_INT < 33 || resultBackCallback == null) return;
        boolean want = route != null;
        if (want && !resultBackRegistered) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, resultBackCallback);
            resultBackRegistered = true;
        } else if (!want && resultBackRegistered) {
            unregisterResultBack();
        }
    }

    private void unregisterResultBack() {
        if (Build.VERSION.SDK_INT >= 33 && resultBackRegistered && resultBackCallback != null) {
            getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(resultBackCallback);
            resultBackRegistered = false;
        }
    }

    private void buildUi() {
        panel = new FrameLayout(this);
        panel.setBackgroundColor(UiStyle.BG);
        panel.setClipChildren(true);
        preview = new SurfaceView(this);
        panel.addView(preview, new FrameLayout.LayoutParams(-1, -1));
        preview.getHolder().addCallback(this);
        finder = new Finder();
        panel.addView(finder, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout chrome = new LinearLayout(this);
        chrome.setOrientation(LinearLayout.VERTICAL);
        chrome.setPadding(dp(20), dp(16), dp(20), dp(16));
        chrome.setClipToPadding(false);
        chrome.setOnApplyWindowInsetsListener((view, wi) -> {
            Insets inset = wi.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            view.setPadding(dp(20) + inset.left, dp(16) + inset.top,
                    dp(20) + inset.right, dp(16) + inset.bottom);
            return wi;
        });
        panel.addView(chrome, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        chrome.addView(top, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout title = new LinearLayout(this);
        title.setOrientation(LinearLayout.VERTICAL);
        title.setPadding(dp(14), dp(7), dp(14), dp(7));
        title.setBackground(UiStyle.card(this, UiStyle.SURFACE_GLASS, 22, UiStyle.STROKE_STRONG));
        FrameLayout titleSlot = new FrameLayout(this);
        top.addView(titleSlot, new LinearLayout.LayoutParams(0, -2, 1));
        titleSlot.addView(title, new FrameLayout.LayoutParams(-2, -2, Gravity.START | Gravity.CENTER_VERTICAL));

        TextView name = UiStyle.text(this, "HyperScan", 16, UiStyle.TEXT);
        name.setTypeface(UiStyle.medium());
        name.setMaxLines(1);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setAccessibilityHeading(true);
        title.addView(name);

        LinearLayout badgeRow = new LinearLayout(this);
        badgeRow.setGravity(Gravity.CENTER_VERTICAL);
        View dot = new View(this);
        dot.setBackground(UiStyle.pill(this, UiStyle.ACCENT, 3));
        dot.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams(dp(6), dp(6));
        dotParams.setMarginEnd(dp(6));
        badgeRow.addView(dot, dotParams);
        TextView badge = UiStyle.text(this, getString(R.string.local), 11, UiStyle.ACCENT);
        badge.setMaxLines(1);
        badge.setEllipsize(TextUtils.TruncateAt.END);
        badgeRow.addView(badge);
        LinearLayout.LayoutParams badgeParams = new LinearLayout.LayoutParams(-2, -2);
        badgeParams.topMargin = dp(1);
        title.addView(badgeRow, badgeParams);

        optionsButton = UiStyle.iconButton(this, R.drawable.ic_options, R.string.options, true);
        top.addView(optionsButton, new LinearLayout.LayoutParams(dp(48), dp(48)));
        optionsButton.setOnClickListener(v -> {
            UiStyle.hapticTick(v);
            showOptions();
        });

        ImageButton close = UiStyle.iconButton(this, R.drawable.ic_close, R.string.close, true);
        LinearLayout.LayoutParams closeParams = new LinearLayout.LayoutParams(dp(48), dp(48));
        closeParams.setMarginStart(dp(8));
        top.addView(close, closeParams);
        close.setOnClickListener(v -> finish());

        chrome.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1));

        // Keep large-font results scrollable while keeping the main action in reach.
        ScrollView bottom = new ScrollView(this) {
            @Override protected void onMeasure(int w, int h) {
                int cap = Math.max(dp(125), Math.round(panel.getHeight() * .64f));
                if (panel.getHeight() > 0) {
                    if (MeasureSpec.getMode(h) != MeasureSpec.UNSPECIFIED) cap = Math.min(cap, MeasureSpec.getSize(h));
                    h = MeasureSpec.makeMeasureSpec(cap, MeasureSpec.AT_MOST);
                }
                super.onMeasure(w, h);
            }
        };
        bottom.setFillViewport(false);
        bottom.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        bottom.setVerticalScrollBarEnabled(false);
        chrome.addView(bottom, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout controlStack = new LinearLayout(this);
        controlStack.setOrientation(LinearLayout.VERTICAL);
        bottom.addView(controlStack, new ScrollView.LayoutParams(-1, -2));

        LinearLayout dock = new LinearLayout(this);
        dock.setGravity(Gravity.CENTER_HORIZONTAL);
        dock.setOrientation(LinearLayout.VERTICAL);
        dock.setPadding(dp(16), dp(14), dp(16), dp(14));
        dock.setBackground(UiStyle.card(this, UiStyle.SURFACE_GLASS, 26, UiStyle.STROKE_STRONG));
        scannerActions = dock;
        controlStack.addView(dock, new LinearLayout.LayoutParams(-1, -2));

        hint = UiStyle.text(this, getString(R.string.align), 16, UiStyle.TEXT);
        hint.setGravity(Gravity.CENTER);
        hint.setTypeface(UiStyle.medium());
        hint.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        dock.addView(hint, new LinearLayout.LayoutParams(-1, -2));

        statusCaption = UiStyle.text(this, getString(R.string.scan_subtitle), 13, UiStyle.MUTED);
        statusCaption.setGravity(Gravity.CENTER);
        statusCaption.setLineSpacing(0f, 1.2f);
        LinearLayout.LayoutParams captionParams = new LinearLayout.LayoutParams(-1, -2);
        captionParams.topMargin = dp(3);
        dock.addView(statusCaption, captionParams);

        dockActionButton = UiStyle.button(this, "", true, 14);
        dockActionButton.setVisibility(View.GONE);
        LinearLayout.LayoutParams dockActionParams = new LinearLayout.LayoutParams(-1, -2);
        dockActionParams.topMargin = dp(12);
        dock.addView(dockActionButton, dockActionParams);

        torchButton = UiStyle.button(this, getString(R.string.light), false, 14);
        torchButton.setVisibility(View.GONE);
        torchButton.setEnabled(false);
        UiStyle.setButtonIcon(this, torchButton, R.drawable.ic_flash, 17);
        torchButton.setPadding(dp(18), dp(8), dp(18), dp(8));
        LinearLayout.LayoutParams torchParams = new LinearLayout.LayoutParams(-2, -2);
        torchParams.topMargin = dp(10);
        dock.addView(torchButton, torchParams);
        torchButton.setOnClickListener(v -> toggleTorch());

        resultCard = new LinearLayout(this);
        resultCard.setOrientation(LinearLayout.VERTICAL);
        resultCard.setPadding(dp(18), dp(16), dp(18), dp(16));
        resultCard.setBackground(UiStyle.card(this, UiStyle.SURFACE, 28, UiStyle.STROKE));
        resultCard.setVisibility(View.GONE);
        controlStack.addView(resultCard, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout labelRow = new LinearLayout(this);
        labelRow.setGravity(Gravity.CENTER_VERTICAL);
        resultCard.addView(labelRow, new LinearLayout.LayoutParams(-1, -2));
        resultIcon = new ImageView(this);
        resultIcon.setColorFilter(UiStyle.ACCENT);
        resultIcon.setBackground(UiStyle.pill(this, UiStyle.ACCENT_DIM, 13));
        resultIcon.setPadding(dp(10), dp(10), dp(10), dp(10));
        resultIcon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams markParams = new LinearLayout.LayoutParams(dp(40), dp(40));
        markParams.setMarginEnd(dp(11));
        labelRow.addView(resultIcon, markParams);

        resultType = UiStyle.text(this, "", 12, UiStyle.ACCENT);
        resultType.setAccessibilityHeading(true);
        resultType.setTypeface(UiStyle.medium());
        resultType.setLetterSpacing(0.06f);
        labelRow.addView(resultType, new LinearLayout.LayoutParams(0, -2, 1));

        output = UiStyle.text(this, "", 21, UiStyle.TEXT);
        output.setTypeface(UiStyle.medium());
        output.setMaxLines(3);
        output.setEllipsize(TextUtils.TruncateAt.END);
        output.setLineSpacing(0f, 1.15f);
        output.setAccessibilityHeading(true);
        output.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        LinearLayout.LayoutParams outputParams = new LinearLayout.LayoutParams(-1, -2);
        outputParams.topMargin = dp(12);
        resultCard.addView(output, outputParams);

        resultDetail = UiStyle.text(this, "", 13, UiStyle.MUTED);
        resultDetail.setLineSpacing(0f, 1.25f);
        resultDetail.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        LinearLayout.LayoutParams detailsParams = new LinearLayout.LayoutParams(-1, -2);
        detailsParams.topMargin = dp(5);
        resultCard.addView(resultDetail, detailsParams);

        action = UiStyle.button(this, "", true, 15);
        LinearLayout.LayoutParams actionParams = new LinearLayout.LayoutParams(-1, -2);
        actionParams.topMargin = dp(14);
        resultCard.addView(action, actionParams);
        action.setOnClickListener(v -> {
            UiStyle.hapticTick(v);
            if (route != null && route.kind() == ScanRoutes.Kind.TEXT) showText();
            else openResult();
        });

        cleanButton = UiStyle.button(this, getString(R.string.clean_title), false, 14);
        cleanButton.setTextColor(UiStyle.ACCENT);
        cleanButton.setBackground(UiStyle.rippleCard(
                this, UiStyle.SURFACE_SELECTED, 16, UiStyle.STROKE_SELECTED, UiStyle.RIPPLE));
        UiStyle.setButtonIcon(this, cleanButton, R.drawable.ic_link, 16);
        LinearLayout.LayoutParams cleanParams = new LinearLayout.LayoutParams(-1, -2);
        cleanParams.topMargin = dp(8);
        resultCard.addView(cleanButton, cleanParams);
        cleanButton.setVisibility(View.GONE);
        cleanButton.setOnClickListener(v -> {
            UiStyle.hapticTick(v);
            if (route != null && route.kind() == ScanRoutes.Kind.WEB) LinkCleanActivity.review(this, route.target());
        });

        LinearLayout secondary = new LinearLayout(this);
        LinearLayout.LayoutParams secondaryParams = new LinearLayout.LayoutParams(-1, -2);
        secondaryParams.topMargin = dp(8);
        resultCard.addView(secondary, secondaryParams);

        copyButton = UiStyle.button(this, getString(R.string.copy_result), false, 14);
        UiStyle.setButtonIcon(this, copyButton, R.drawable.ic_copy, 17);
        LinearLayout.LayoutParams copyParams = new LinearLayout.LayoutParams(0, -2, 1);
        copyParams.setMarginEnd(dp(8));
        secondary.addView(copyButton, copyParams);
        copyButton.setOnClickListener(v -> copyResult());

        Button retry = UiStyle.button(this, getString(R.string.again), false, 14);
        retry.setPadding(dp(10), dp(10), dp(10), dp(10));
        LinearLayout.LayoutParams retryParams = new LinearLayout.LayoutParams(0, -2, 1);
        secondary.addView(retry, retryParams);
        retry.setOnClickListener(v -> {
            UiStyle.hapticTick(v);
            resetScan();
        });

        top.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> finder.fit(b, bottom.getTop()));
        bottom.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> finder.fit(top.getBottom(), t));
        setContentView(panel);
    }

    private void showOptions() {
        if (settingsSheet != null || isFinishing()) return;
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        settingsSheet = dialog;
        sheetPage = PAGE_ROOT;

        FrameLayout insetBox = new FrameLayout(this);
        insetBox.setClipToPadding(false);
        insetBox.setPadding(dp(12), 0, dp(12), dp(12));
        insetBox.setOnApplyWindowInsetsListener((v, wi) -> {
            Insets safe = wi.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(dp(12) + safe.left, 0, dp(12) + safe.right, dp(12) + safe.bottom);
            return wi;
        });

        ScrollView viewport = new ScrollView(this) {
            @Override protected void onMeasure(int w, int h) {
                int limit = Math.round(getResources().getDisplayMetrics().heightPixels * .82f);
                if (MeasureSpec.getMode(h) != MeasureSpec.UNSPECIFIED) limit = Math.min(limit, MeasureSpec.getSize(h));
                super.onMeasure(w, MeasureSpec.makeMeasureSpec(limit, MeasureSpec.AT_MOST));
            }
        };
        viewport.setBackground(UiStyle.card(this, UiStyle.SURFACE, 30, UiStyle.STROKE));
        viewport.setClipToOutline(true);
        viewport.setVerticalScrollBarEnabled(false);
        FrameLayout.LayoutParams viewportParams = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
        insetBox.addView(viewport, viewportParams);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(16), dp(10), dp(16), dp(18));
        viewport.addView(body, new ScrollView.LayoutParams(-1, -2));

        renderSettings(body, false);
        dialog.setContentView(insetBox);
        dialog.setCanceledOnTouchOutside(true);
        dialog.setOnKeyListener((d, keyCode, event) -> {
            if (keyCode == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP && sheetPage != PAGE_ROOT) {
                renderSettings(body, true);
                return true;
            }
            return false;
        });
        if (Build.VERSION.SDK_INT >= 33) {
            dialog.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, () -> {
                        if (sheetPage != PAGE_ROOT) renderSettings(body, true);
                        else closeOptions();
                    });
        }
        dialog.setOnDismissListener(d -> {
            settingsSheet = null;
            sheetOpen = false;
            sheetPage = PAGE_ROOT;
            if (route != null && route.kind() == ScanRoutes.Kind.WEB) show(route, false);
        });
        Window win = dialog.getWindow();
        if (win != null) {
            win.setBackgroundDrawableResource(android.R.color.transparent);
            win.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            win.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND | WindowManager.LayoutParams.FLAG_SECURE);
            win.setDimAmount(.58f);
        }
        sheetOpen = true;
        dialog.show();
        if (win != null) {
            int width = Math.min(getResources().getDisplayMetrics().widthPixels, dp(560));
            win.setLayout(width, -2);
        }
        insetBox.requestApplyInsets();
        UiStyle.animateSheetIn(viewport);
    }

    private void renderSettings(LinearLayout body, boolean animate) {
        sheetPage = PAGE_ROOT;
        body.removeAllViews();
        sheetHeader(body, R.string.options, R.string.options_hint, false);
        sheetRow(body, getString(R.string.language), currentLanguageLabel(), R.drawable.ic_language, false,
                () -> {
                    UiStyle.hapticTick(body);
                    body.removeAllViews();
                    showLanguage(body);
                });
        sheetRow(body, getString(R.string.add_tile), getString(R.string.tile_row), R.drawable.ic_tile, false,
                () -> {
                    UiStyle.hapticTick(body);
                    closeOptions();
                    requestTile();
                });
        boolean autoClean = LinkCleanActivity.prefs(this).getBoolean(LinkCleanActivity.AUTO, false);
        String cleanSummary = getString(autoClean ? R.string.clean_summary_auto : R.string.clean_summary_manual);
        sheetRow(body, getString(R.string.clean_title), cleanSummary, R.drawable.ic_link, false,
                () -> {
                    UiStyle.hapticTick(body);
                    showCleanerSettings(body);
                });
        if (GoogleScan.availableBuild() && route == null && !googleRunning) {
            sheetRow(body, getString(R.string.google_compare), getString(R.string.google_row), R.drawable.ic_scan, false,
                    () -> {
                        UiStyle.hapticTick(body);
                        closeOptions();
                        launchGoogleScan();
                    });
        }
        if (animate) animateSheetSwap(body);
    }

    private void showCleanerSettings(LinearLayout body) {
        sheetPage = PAGE_CLEAN;
        body.removeAllViews();
        sheetHeader(body, R.string.clean_title, R.string.clean_settings_hint, true);
        var prefs = LinkCleanActivity.prefs(this);
        cleanerSetting(body, R.string.clean_trackers, R.string.clean_trackers_hint,
                LinkCleanActivity.TRACKING, prefs.getBoolean(LinkCleanActivity.TRACKING, true));
        cleanerSetting(body, R.string.clean_affiliates, R.string.clean_affiliates_hint,
                LinkCleanActivity.AFFILIATE, prefs.getBoolean(LinkCleanActivity.AFFILIATE, true));
        cleanerSetting(body, R.string.clean_auto, R.string.clean_auto_hint,
                LinkCleanActivity.AUTO, prefs.getBoolean(LinkCleanActivity.AUTO, false));
        animateSheetSwap(body);
    }

    private void cleanerSetting(LinearLayout body, int labelRes, int hintRes, String key, boolean initial) {
        final boolean[] state = {initial};
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(64));
        row.setPadding(dp(14), dp(11), dp(14), dp(11));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(8);
        body.addView(row, params);

        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams wordsParams = new LinearLayout.LayoutParams(0, -2, 1);
        wordsParams.setMarginEnd(dp(12));
        row.addView(words, wordsParams);

        String titleStr = getString(labelRes);
        String hintStr = getString(hintRes);
        TextView primary = UiStyle.text(this, titleStr, 15, initial ? UiStyle.ACCENT : UiStyle.TEXT);
        primary.setTypeface(UiStyle.medium());
        words.addView(primary);

        TextView secondary = UiStyle.text(this, hintStr, 12, UiStyle.MUTED);
        secondary.setLineSpacing(0f, 1.2f);
        LinearLayout.LayoutParams secParams = new LinearLayout.LayoutParams(-1, -2);
        secParams.topMargin = dp(2);
        words.addView(secondary, secParams);

        UiStyle.TogglePill toggle = new UiStyle.TogglePill(this, initial);
        row.addView(toggle, new LinearLayout.LayoutParams(-2, -2));

        Runnable applyVisual = () -> {
            boolean on = state[0];
            row.setBackground(UiStyle.rippleCard(
                    this,
                    on ? UiStyle.SURFACE_SELECTED : UiStyle.SURFACE_ELEVATED,
                    20,
                    on ? UiStyle.STROKE_SELECTED : UiStyle.STROKE,
                    UiStyle.RIPPLE));
            primary.setTextColor(on ? UiStyle.ACCENT : UiStyle.TEXT);
            row.setStateDescription(getString(on ? R.string.option_on : R.string.option_off));
        };
        applyVisual.run();

        row.setContentDescription(titleStr + "\n" + hintStr);
        words.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        row.setFocusable(true);
        row.setOnClickListener(v -> {
            boolean next = !state[0];
            state[0] = next;
            LinkCleanActivity.prefs(this).edit().putBoolean(key, next).apply();
            UiStyle.hapticTick(v);
            toggle.setChecked(next, true);
            applyVisual.run();
        });
    }

    private void sheetHeader(LinearLayout body, int title, int subtitle, boolean back) {
        body.addView(UiStyle.grabHandle(this));
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        body.addView(row, new LinearLayout.LayoutParams(-1, -2));
        if (back) {
            ImageButton b = UiStyle.iconButton(this, R.drawable.ic_back, R.string.back, false);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(48), dp(48));
            p.setMarginEnd(dp(10));
            row.addView(b, p);
            b.setOnClickListener(v -> {
                UiStyle.hapticTick(v);
                renderSettings(body, true);
            });
        }
        TextView heading = UiStyle.text(this, getString(title), 21, UiStyle.TEXT);
        heading.setAccessibilityHeading(true);
        heading.setTypeface(UiStyle.medium());
        heading.setPadding(dp(4), dp(6), dp(4), dp(6));
        row.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));
        ImageButton dismiss = UiStyle.iconButton(this, R.drawable.ic_close, R.string.close, false);
        row.addView(dismiss, new LinearLayout.LayoutParams(dp(48), dp(48)));
        dismiss.setOnClickListener(v -> closeOptions());
        if (subtitle != 0) {
            TextView explainer = UiStyle.text(this, getString(subtitle), 13, UiStyle.MUTED);
            explainer.setLineSpacing(0f, 1.25f);
            explainer.setPadding(dp(4), dp(4), dp(4), dp(8));
            body.addView(explainer, new LinearLayout.LayoutParams(-1, -2));
        }
    }

    private View sheetRow(LinearLayout body, String title, String subtitle, int icon, boolean selected, Runnable click) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(60));
        row.setPadding(dp(14), dp(10), dp(14), dp(10));
        row.setBackground(UiStyle.rippleCard(
                this,
                selected ? UiStyle.SURFACE_SELECTED : UiStyle.SURFACE_ELEVATED,
                20,
                selected ? UiStyle.STROKE_SELECTED : UiStyle.STROKE,
                UiStyle.RIPPLE));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(8);
        body.addView(row, params);
        if (icon != 0) {
            ImageView mark = new ImageView(this);
            mark.setImageResource(icon);
            mark.setColorFilter(selected ? UiStyle.ACCENT : UiStyle.TEXT);
            mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(22), dp(22));
            p.setMarginEnd(dp(13));
            row.addView(mark, p);
        }
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        row.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
        TextView primary = UiStyle.text(this, title, 15, selected ? UiStyle.ACCENT : UiStyle.TEXT);
        primary.setTypeface(UiStyle.medium());
        words.addView(primary);
        if (subtitle != null) {
            TextView secondary = UiStyle.text(this, subtitle, 12, UiStyle.MUTED);
            LinearLayout.LayoutParams secParams = new LinearLayout.LayoutParams(-1, -2);
            secParams.topMargin = dp(2);
            words.addView(secondary, secParams);
        }
        if (icon != 0 || selected) {
            ImageView arrow = new ImageView(this);
            arrow.setImageResource(selected ? R.drawable.ic_check : R.drawable.ic_next);
            arrow.setColorFilter(selected ? UiStyle.ACCENT : UiStyle.HINT);
            arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(18), dp(18));
            p.setMarginStart(dp(8));
            row.addView(arrow, p);
        }
        row.setContentDescription(subtitle == null ? title : title + "\n" + subtitle);
        words.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        row.setFocusable(true);
        row.setOnClickListener(v -> click.run());
        return row;
    }

    private void animateSheetSwap(View body) {
        body.setAlpha(0.35f);
        body.animate().alpha(1f).setDuration(140).setInterpolator(UiStyle.EASE_OUT).start();
    }

    private void closeOptions() {
        if (settingsSheet != null) settingsSheet.dismiss();
    }

    private void showText() {
        if (route == null || route.kind() != ScanRoutes.Kind.TEXT || route.label().isEmpty()
                || textSheet != null || isFinishing()) return;
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        textSheet = dialog;

        FrameLayout insetBox = new FrameLayout(this);
        insetBox.setClipToPadding(false);
        insetBox.setPadding(dp(12), 0, dp(12), dp(12));
        insetBox.setOnApplyWindowInsetsListener((v, wi) -> {
            Insets safe = wi.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(dp(12) + safe.left, 0, dp(12) + safe.right, dp(12) + safe.bottom);
            return wi;
        });

        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(UiStyle.card(this, UiStyle.SURFACE, 30, UiStyle.STROKE));
        sheet.setPadding(dp(16), dp(10), dp(16), dp(16));
        sheet.setClipToOutline(true);
        insetBox.addView(sheet, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM));

        sheet.addView(UiStyle.grabHandle(this));

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        sheet.addView(header, new LinearLayout.LayoutParams(-1, -2));

        TextView heading = UiStyle.text(this, getString(R.string.kind_text), 19, UiStyle.TEXT);
        heading.setTypeface(UiStyle.medium());
        heading.setAccessibilityHeading(true);
        heading.setPadding(dp(4), dp(6), dp(4), dp(6));
        header.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));

        ImageButton dismiss = UiStyle.iconButton(this, R.drawable.ic_close, R.string.close, false);
        header.addView(dismiss, new LinearLayout.LayoutParams(dp(48), dp(48)));
        dismiss.setOnClickListener(v -> dialog.dismiss());

        ScrollView scroller = new ScrollView(this) {
            @Override protected void onMeasure(int w, int h) {
                int limit = Math.round(getResources().getDisplayMetrics().heightPixels * .52f);
                if (MeasureSpec.getMode(h) != MeasureSpec.UNSPECIFIED) limit = Math.min(limit, MeasureSpec.getSize(h));
                super.onMeasure(w, MeasureSpec.makeMeasureSpec(limit, MeasureSpec.AT_MOST));
            }
        };
        scroller.setBackground(UiStyle.card(this, UiStyle.SURFACE_WELL, 18, UiStyle.STROKE));
        scroller.setClipToOutline(true);
        LinearLayout.LayoutParams scrollParams = new LinearLayout.LayoutParams(-1, -2);
        scrollParams.topMargin = dp(10);
        sheet.addView(scroller, scrollParams);

        TextView content = UiStyle.text(this, route.label(), 15, UiStyle.TEXT);
        content.setPadding(dp(14), dp(14), dp(14), dp(14));
        content.setLineSpacing(0f, 1.35f);
        content.setTextIsSelectable(true);
        scroller.addView(content, new ScrollView.LayoutParams(-1, -2));

        final Runnable[] sheetCopyReset = new Runnable[1];
        Button copyBtn = UiStyle.button(this, getString(R.string.copy_text), true, 15);
        UiStyle.setButtonIcon(this, copyBtn, R.drawable.ic_copy, 17);
        LinearLayout.LayoutParams copyParams = new LinearLayout.LayoutParams(-1, -2);
        copyParams.topMargin = dp(12);
        sheet.addView(copyBtn, copyParams);
        copyBtn.setOnClickListener(v -> {
            LinkCleanActivity.copy(this, route.copyValue());
            UiStyle.flashCopied(this, copyBtn, R.string.copy_text, R.drawable.ic_copy, ui, sheetCopyReset);
        });

        dialog.setContentView(insetBox);
        dialog.setCanceledOnTouchOutside(true);
        dialog.setOnDismissListener(d -> {
            if (sheetCopyReset[0] != null) {
                ui.removeCallbacks(sheetCopyReset[0]);
                sheetCopyReset[0] = null;
            }
            textSheet = null;
        });
        Window win = dialog.getWindow();
        if (win != null) {
            win.setBackgroundDrawableResource(android.R.color.transparent);
            win.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            win.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND | WindowManager.LayoutParams.FLAG_SECURE);
            win.setDimAmount(.58f);
        }
        dialog.show();
        if (win != null) {
            int width = Math.min(getResources().getDisplayMetrics().widthPixels, dp(560));
            win.setLayout(width, -2);
        }
        insetBox.requestApplyInsets();
        UiStyle.animateSheetIn(sheet);
    }

    private void copyResult() {
        if (route == null) return;
        String value = route.kind() == ScanRoutes.Kind.WEB ? selectedWebUrl : route.copyValue();
        if (value == null || value.isEmpty()) return;
        LinkCleanActivity.copy(this, value);
        UiStyle.flashCopied(this, copyButton, R.string.copy_result, R.drawable.ic_copy, ui, copyReset);
    }

    private void clearCopyReset() {
        if (copyReset[0] != null) {
            ui.removeCallbacks(copyReset[0]);
            copyReset[0] = null;
        }
        if (copyButton != null) {
            copyButton.setText(R.string.copy_result);
            UiStyle.setButtonIcon(this, copyButton, R.drawable.ic_copy, 17);
        }
    }

    private int dp(float n) { return UiStyle.dp(this, n); }

    private final class Finder extends View {
        final Paint shade = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint guide = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint topScrim = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint bottomScrim = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path mask = new Path(), corners = new Path();
        final RectF frameRect = new RectF();
        int headerBottom, controlsTop;
        float frameRadius;
        boolean result;
        float dimFactor;
        ValueAnimator dimAnimator;

        Finder() {
            super(ScanActivity.this);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            shade.setColor(0x8A0B0F0D);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(dp(3f));
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setColor(UiStyle.ACCENT);
            guide.setStyle(Paint.Style.STROKE);
            guide.setStrokeWidth(Math.max(1f, dp(1)));
            guide.setColor(0x26DCF7A6);
        }

        void result(boolean yes, boolean animate) {
            if (result == yes && dimAnimator == null) return;
            result = yes;
            if (dimAnimator != null) {
                dimAnimator.cancel();
                dimAnimator = null;
            }
            float target = yes ? 1f : 0f;
            if (!animate) {
                dimFactor = target;
                invalidate();
                return;
            }
            dimAnimator = ValueAnimator.ofFloat(dimFactor, target);
            dimAnimator.setDuration(200);
            dimAnimator.setInterpolator(UiStyle.EASE_OUT);
            dimAnimator.addUpdateListener(a -> {
                dimFactor = (float) a.getAnimatedValue();
                invalidate();
            });
            dimAnimator.start();
        }

        @Override protected void onDetachedFromWindow() {
            if (dimAnimator != null) {
                dimAnimator.cancel();
                dimAnimator = null;
            }
            super.onDetachedFromWindow();
        }

        void fit(int header, int controls) {
            if (headerBottom == header && controlsTop == controls) return;
            headerBottom = header;
            controlsTop = controls;
            rebuild();
            invalidate();
        }

        @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            super.onSizeChanged(w, h, oldW, oldH);
            topScrim.setShader(new LinearGradient(0, 0, 0, dp(120),
                    0xB80B0F0D, 0x000B0F0D, Shader.TileMode.CLAMP));
            bottomScrim.setShader(new LinearGradient(0, h - dp(180), 0, h,
                    0x000B0F0D, 0xCC0B0F0D, Shader.TileMode.CLAMP));
            rebuild();
        }

        void rebuild() {
            int w = getWidth(), h = getHeight();
            if (w < 1 || h < 1) return;
            float lo = headerBottom + dp(14), hi = (controlsTop > lo ? controlsTop : h * .82f) - dp(14);
            float available = Math.max(0, hi - lo);
            float half = Math.min(Math.min(w * .36f, dp(160)), available * .43f);
            float x = w * .5f, y = (lo + hi) * .5f;
            float radius = Math.min(half * .28f, dp(22)), leg = Math.min(half * .54f, dp(36));
            frameRadius = radius;
            frameRect.set(x - half, y - half, x + half, y + half);
            mask.reset();
            mask.setFillType(Path.FillType.EVEN_ODD);
            mask.addRect(0, 0, w, h, Path.Direction.CW);
            if (half > dp(10)) mask.addRoundRect(frameRect, radius, radius, Path.Direction.CW);
            corners.reset();
            if (half <= dp(10)) return;
            for (int sx = -1; sx <= 1; sx += 2) {
                for (int sy = -1; sy <= 1; sy += 2) {
                    float px = x + sx * half, py = y + sy * half;
                    corners.moveTo(px - sx * leg, py);
                    corners.lineTo(px - sx * radius, py);
                    corners.quadTo(px, py, px, py - sy * radius);
                    corners.lineTo(px, py - sy * leg);
                }
            }
        }

        @Override protected void onDraw(Canvas c) {
            if (dimFactor < 0.99f) {
                c.drawPath(mask, shade);
                c.drawRect(0, 0, getWidth(), dp(120), topScrim);
                c.drawRect(0, getHeight() - dp(180), getWidth(), getHeight(), bottomScrim);
                float cornerAlpha = 1f - dimFactor;
                guide.setAlpha(Math.round(0x26 * cornerAlpha));
                stroke.setAlpha(Math.round(0xFF * cornerAlpha));
                if (!frameRect.isEmpty()) {
                    c.drawRoundRect(frameRect, frameRadius, frameRadius, guide);
                    c.drawPath(corners, stroke);
                }
            }
            if (dimFactor > 0.01f) {
                c.drawColor(Color.argb(Math.round(0xD4 * dimFactor), 0x0B, 0x0F, 0x0D));
            }
        }
    }

    @Override public void onSaveInstanceState(Bundle out) {
        out.putBoolean("asked", initialPermissionAsked);
        super.onSaveInstanceState(out);
    }

    @Override public void onResume() {
        super.onResume();
        resumed = true;
        resumedAt = SystemClock.elapsedRealtime();
        if (googleRunning) return;
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            showPermissionPrompt();
            if (!initialPermissionAsked) permitCamera();
        } else {
            hideDockAction();
            if (route == null) maybeStart();
        }
    }

    private void showPermissionPrompt() {
        hint.setText(R.string.allow_camera);
        statusCaption.setText(R.string.permit_explain);
        statusCaption.setVisibility(View.VISIBLE);
        torchButton.setVisibility(View.GONE);
        dockActionButton.setText(R.string.allow_camera);
        dockActionButton.setVisibility(View.VISIBLE);
        dockActionButton.setOnClickListener(v -> {
            UiStyle.hapticTick(v);
            permitCamera();
        });
    }

    private void hideDockAction() {
        dockActionButton.setVisibility(View.GONE);
        dockActionButton.setOnClickListener(null);
    }

    private void permitCamera() {
        initialPermissionAsked = true;
        requestPermissions(new String[]{Manifest.permission.CAMERA}, 1);
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(code, permissions, grants);
        if (code == 1 && grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED) {
            hideDockAction();
            maybeStart();
        }
    }

    @Override public void onPause() {
        resumed = false;
        if (pendingGoogle != null) finishGoogle(null, 0);
        stopCamera();
        super.onPause();
    }

    @Override public void surfaceCreated(SurfaceHolder holder) { maybeStart(); }

    @Override public void surfaceChanged(SurfaceHolder holder, int format, int w, int h) {
        adjustPreview();
        maybeStart();
    }

    @Override public void surfaceDestroyed(SurfaceHolder holder) { stopCamera(); }

    @Override public void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        // Only for timing; does not authorize camera access.
        readTileTap(intent);
        resetScan();
    }

    private void readTileTap(Intent intent) {
        long now = SystemClock.elapsedRealtime();
        tileTapAt = StartupTrace.freshTap(intent == null ? -1 : intent.getLongExtra(ScanTile.TAP_TIME, -1), now);
    }

    private void maybeStart() {
        if (!resumed || route != null || googleRunning ||
                checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return;
        if (camera != null) { maybeCreatePreview(generation); return; }
        if (opening) return;
        opening = true;
        resultPending = false;
        final int stamp = ++generation;
        final StartupTrace trace = new StartupTrace(resumedAt, SystemClock.elapsedRealtime(), tileTapAt);
        startup = trace;
        tileTapAt = -1;
        hint.setText(R.string.starting);
        statusCaption.setVisibility(View.GONE);
        hideDockAction();
        torchButton.setVisibility(View.GONE);
        try {
            CameraManager manager = getSystemService(CameraManager.class);
            // The same foreground Activity normally reuses the selected rear-camera mode.
            if (size == null) chooseCamera(manager);
            preview.getHolder().setFixedSize(size.getWidth(), size.getHeight());
            adjustPreview();
            trace.requestAt = SystemClock.elapsedRealtime();
            // Open first: the HAL can open while the app sets up ImageReader
            // and while SurfaceView negotiates its actual output size.
            manager.openCamera(cameraId, new CameraDevice.StateCallback() {
                @Override public void onClosed(CameraDevice device) {
                    cameraConnections = Math.max(0, cameraConnections - 1);
                    startGoogleWhenIdle();
                }

                @Override public void onOpened(CameraDevice device) {
                    if (stamp != generation || !resumed) { device.close(); return; }
                    opening = false;
                    trace.openedAt = SystemClock.elapsedRealtime();
                    camera = device;
                    maybeCreatePreview(stamp);
                }

                @Override public void onDisconnected(CameraDevice device) { device.close(); if (stamp == generation) error(); }

                @Override public void onError(CameraDevice device, int code) { device.close(); if (stamp == generation) error(); }
            }, ui);
            cameraConnections++;
            worker = new HandlerThread("HyperScan decode", android.os.Process.THREAD_PRIORITY_DISPLAY);
            worker.start();
            Handler analysisHandler = new Handler(worker.getLooper());
            final Decoder decoder = new Decoder(stamp, trace);
            analysisHandler.post(decoder::warmReader);
            imageReader = ImageReader.newInstance(size.getWidth(), size.getHeight(), ImageFormat.YUV_420_888, 3);
            imageReader.setOnImageAvailableListener(decoder, analysisHandler);
            startupTimeout = () -> { if (stamp == generation && session == null) error(); };
            ui.postDelayed(startupTimeout, 5000);
            // Camera state callbacks use the UI queue and cannot interleave
            // into setup above. Surface callbacks may arrive in either order.
        } catch (CameraAccessException | SecurityException | IllegalArgumentException | IllegalStateException e) { error(); }
    }

    private void maybeCreatePreview(int stamp) {
        if (stamp != generation || !resumed || camera == null || imageReader == null || sessionRequested || size == null) return;
        SurfaceHolder holder = preview.getHolder();
        Rect surfaceFrame = holder.getSurfaceFrame();
        if (!holder.getSurface().isValid() || surfaceFrame.width() != size.getWidth() ||
                surfaceFrame.height() != size.getHeight()) return;
        sessionRequested = true;
        if (startup != null) startup.configureAt = SystemClock.elapsedRealtime();
        createPreview(stamp);
    }

    private void chooseCamera(CameraManager manager) throws CameraAccessException {
        size = null;
        for (String id : manager.getCameraIdList()) {
            CameraCharacteristics c = manager.getCameraCharacteristics(id);
            if (!Integer.valueOf(CameraCharacteristics.LENS_FACING_BACK).equals(c.get(CameraCharacteristics.LENS_FACING))) continue;
            StreamConfigurationMap map = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            if (map == null) continue;
            Size[] yuv = map.getOutputSizes(ImageFormat.YUV_420_888);
            Size[] surfaces = map.getOutputSizes(SurfaceHolder.class);
            if (yuv == null || surfaces == null) continue;
            size = Arrays.stream(yuv).filter(v -> Arrays.asList(surfaces).contains(v))
                    .filter(v -> v.getWidth() <= 1920 && v.getHeight() <= 1080)
                    .min(java.util.Comparator.comparingLong(v -> Math.abs((long) v.getWidth() * v.getHeight() - 921600))).orElse(null);
            if (size == null) continue;
            cameraId = id;
            scanFps = null;
            Range<Integer>[] fps = c.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES);
            if (fps != null) for (var value : fps)
                if (value.getLower() == 15 && value.getUpper() == 30) { scanFps = value; break; }
            hasFlash = Boolean.TRUE.equals(c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE));
            int[] af = c.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES);
            supportsContinuousFocus = af != null && Arrays.stream(af).anyMatch(mode -> mode == CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
            if (c.get(CameraCharacteristics.SENSOR_ORIENTATION) != null) sensorOrientation = c.get(CameraCharacteristics.SENSOR_ORIENTATION);
            break;
        }
        if (size == null) throw new IllegalArgumentException("No compatible rear camera");
    }

    private int sensorOrientation = 90;

    private void adjustPreview() {
        if (size == null || preview.getWidth() == 0 || preview.getHeight() == 0) return;
        int display = getDisplay() == null ? Surface.ROTATION_0 : getDisplay().getRotation();
        int relative = (sensorOrientation - display * 90 + 360) % 360;
        float bw = (relative % 180 == 0 ? size.getWidth() : size.getHeight());
        float bh = (relative % 180 == 0 ? size.getHeight() : size.getWidth());
        float sx = preview.getWidth() / bw, sy = preview.getHeight() / bh, scale = Math.max(sx, sy);
        preview.setScaleX(scale / sx);
        preview.setScaleY(scale / sy);
    }

    private void createPreview(int stamp) {
        try {
            Surface surface = preview.getHolder().getSurface();
            Surface analysis = imageReader.getSurface();
            request = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
            request.addTarget(surface);
            request.addTarget(analysis);
            // Give standard auto-exposure room to lengthen the exposure in low light.
            // Don't request the OEM boost mode: the YUV ImageReader isn't an eligible output.
            if (scanFps != null) request.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, scanFps);
            if (supportsContinuousFocus) request.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
            camera.createCaptureSession(Arrays.asList(surface, analysis), new CameraCaptureSession.StateCallback() {
                @Override public void onConfigured(CameraCaptureSession value) {
                    if (stamp != generation) { value.close(); return; }
                    session = value;
                    clearStartupTimeout();
                    if (startup != null) startup.configuredAt = SystemClock.elapsedRealtime();
                    submitPreview();
                }

                @Override public void onConfigureFailed(CameraCaptureSession value) {
                    if (stamp == generation) error();
                }
            }, ui);
        } catch (CameraAccessException | IllegalArgumentException | IllegalStateException e) { if (stamp == generation) error(); }
    }

    private void submitPreview() {
        if (session == null) return;
        try {
            request.set(CaptureRequest.FLASH_MODE, torch ? CaptureRequest.FLASH_MODE_TORCH : CaptureRequest.FLASH_MODE_OFF);
            session.setRepeatingRequest(request.build(), null, ui);
            hint.setText(R.string.align);
            statusCaption.setText(R.string.scan_subtitle);
            statusCaption.setVisibility(View.VISIBLE);
            hideDockAction();
            torchButton.setEnabled(hasFlash);
            torchButton.setVisibility(hasFlash ? View.VISIBLE : View.GONE);
        } catch (CameraAccessException | IllegalStateException | IllegalArgumentException e) { error(); }
    }

    private void toggleTorch() {
        if (session == null || !hasFlash) return;
        torch = !torch;
        UiStyle.hapticTick(torchButton);
        torchButton.setText(torch ? R.string.light_off : R.string.light);
        UiStyle.styleButton(this, torchButton, torch);
        torchButton.setSelected(torch);
        submitPreview();
    }

    private void error() {
        stopCamera();
        size = null;
        cameraId = null;
        hint.setText(R.string.camera_error_title);
        statusCaption.setText(R.string.camera_error_explain);
        statusCaption.setVisibility(View.VISIBLE);
        torchButton.setVisibility(View.GONE);
        dockActionButton.setText(R.string.retry_camera);
        dockActionButton.setVisibility(View.VISIBLE);
        dockActionButton.setOnClickListener(v -> {
            UiStyle.hapticTick(v);
            maybeStart();
        });
    }

    private void clearStartupTimeout() {
        if (startupTimeout != null) { ui.removeCallbacks(startupTimeout); startupTimeout = null; }
    }

    private void stopCamera() {
        generation++;
        clearStartupTimeout();
        opening = false;
        sessionRequested = false;
        startup = null;
        torch = false;
        torchButton.setText(R.string.light);
        torchButton.setEnabled(false);
        torchButton.setVisibility(View.GONE);
        UiStyle.styleButton(this, torchButton, false);
        torchButton.setSelected(false);
        if (session != null) { session.close(); session = null; }
        if (camera != null) { camera.close(); camera = null; }
        ImageReader oldReader = imageReader;
        HandlerThread oldWorker = worker;
        imageReader = null; worker = null; request = null;
        if (oldWorker != null) {
            new Handler(oldWorker.getLooper()).post(() -> { if (oldReader != null) oldReader.close(); oldWorker.quitSafely(); });
        } else if (oldReader != null) oldReader.close();
    }

    private final class Decoder implements ImageReader.OnImageAvailableListener {
        QrDecode decode;
        final int stamp;
        final StartupTrace trace;
        long firstFrame = -1;
        boolean startupReported;

        Decoder(int stamp, StartupTrace trace) { this.stamp = stamp; this.trace = trace; }

        void warmReader() { if (stamp == generation && decode == null) decode = new QrDecode(); }

        @Override public void onImageAvailable(ImageReader src) {
            try (Image img = src.acquireLatestImage()) {
                long now = SystemClock.elapsedRealtime();
                if (img == null || stamp != generation || resultPending || sheetOpen) return;
                if (firstFrame < 0) {
                    firstFrame = now;
                    android.util.Log.d("HyperScanPerf", trace.firstAnalysis(now)
                            + " size=" + img.getWidth() + "x" + img.getHeight());
                }
                if (decode == null) decode = new QrDecode();
                long decodeStart = SystemClock.elapsedRealtimeNanos();
                Image.Plane y = img.getPlanes()[0];
                String value = decode.read(y.getBuffer(), img.getWidth(), img.getHeight(), y.getRowStride(), y.getPixelStride());
                if (value != null && stamp == generation) {
                    resultPending = true;
                    decode.resetCadence();
                    ScanRoutes.Route found = ScanRoutes.classify(value);
                    final long decodeUs = (SystemClock.elapsedRealtimeNanos() - decodeStart) / 1000;
                    final String decodePath = decode.path();
                    final long qrMs = SystemClock.elapsedRealtime() - firstFrame;
                    final boolean initial = !startupReported;
                    startupReported = true;
                    ui.post(() -> {
                        if (stamp == generation && resumed && sheetOpen) { resultPending = false; return; }
                        if (stamp == generation && resumed) {
                            if (initial) android.util.Log.d("HyperScanPerf", "qrFromAnalysisMs=" + qrMs
                                    + " successfulDecodeUs=" + decodeUs + " path=" + decodePath);
                            show(found, true);
                        }
                    });
                }
            } catch (IllegalStateException ignored) { /* camera reader was just closed */ }
        }
    }

    private void launchGoogleScan() {
        if (!resumed || googleRunning || route != null) return;
        if (!GoogleScan.servicesAvailable(this)) {
            Toast.makeText(this, R.string.google_unavailable, Toast.LENGTH_LONG).show();
            return;
        }
        googleRunning = true;
        googleTapAt = SystemClock.elapsedRealtime();
        stopCamera();
        pendingGoogle = () -> GoogleScan.start(this, (value, failed) -> finishGoogle(value,
                failed ? R.string.google_failed : 0));
        Runnable waiting = pendingGoogle;
        startGoogleWhenIdle();
        ui.postDelayed(() -> {
            if (pendingGoogle == waiting) finishGoogle(null, R.string.google_failed);
        }, 3000);
    }

    private void startGoogleWhenIdle() {
        if (!resumed || cameraConnections != 0 || pendingGoogle == null) return;
        Runnable start = pendingGoogle;
        pendingGoogle = null;
        start.run();
    }

    private void finishGoogle(String value, int message) {
        pendingGoogle = null;
        googleRunning = false;
        if (isDestroyed() || isFinishing()) return;
        if (value != null && !value.isEmpty()) {
            android.util.Log.d("HyperScanPerf", "googleTapToResultMs=" + (SystemClock.elapsedRealtime() - googleTapAt));
            show(ScanRoutes.classify(value), true);
            return;
        }
        if (message != 0) Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        maybeStart();
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            showPermissionPrompt();
        }
    }

    private void show(ScanRoutes.Route result, boolean animate) {
        boolean freshReveal = route == null;
        route = result;
        selectedWebUrl = null;
        clearCopyReset();
        cleanButton.setVisibility(View.GONE);
        action.setVisibility(View.VISIBLE);
        resultDetail.setVisibility(View.VISIBLE);
        resultDetail.setTextColor(UiStyle.MUTED);
        resultType.setTextColor(UiStyle.ACCENT);
        resultIcon.setColorFilter(UiStyle.ACCENT);
        resultIcon.setBackground(UiStyle.pill(this, UiStyle.ACCENT_DIM, 13));
        int icon = R.drawable.ic_text;
        int actionIcon = R.drawable.ic_text;
        switch (result.kind()) {
            case FIDO -> {
                icon = R.drawable.ic_key;
                actionIcon = R.drawable.ic_key;
                resultType.setText(R.string.kind_passkey);
                output.setText(R.string.passkey);
                resultDetail.setText(R.string.passkey_explain);
                action.setText(R.string.open_passkey);
            }
            case INVALID_FIDO -> {
                icon = R.drawable.ic_key;
                actionIcon = 0;
                resultIcon.setColorFilter(UiStyle.WARN);
                resultIcon.setBackground(UiStyle.pill(this, UiStyle.WARN_DIM, 13));
                resultType.setText(R.string.kind_passkey);
                resultType.setTextColor(UiStyle.WARN);
                output.setText(R.string.passkey_unknown);
                resultDetail.setText(R.string.invalid_passkey);
                action.setVisibility(View.GONE);
            }
            case WEB -> {
                icon = R.drawable.ic_link;
                actionIcon = R.drawable.ic_link;
                resultType.setText(R.string.kind_web);
                output.setText(result.label());
                var cleaned = LinkCleanActivity.clean(this, result.target());
                boolean auto = cleaned.changed() && LinkCleanActivity.prefs(this).getBoolean(LinkCleanActivity.AUTO, false);
                selectedWebUrl = auto ? cleaned.cleaned() : result.target();
                resultDetail.setText(auto ? R.string.clean_applied : R.string.web_explain);
                if (cleaned.changed()) {
                    cleanButton.setText(getString(R.string.clean_action_count, cleaned.removed()));
                    cleanButton.setVisibility(View.VISIBLE);
                }
                action.setText(R.string.open_link);
            }
            case TEXT -> {
                resultType.setText(R.string.kind_text);
                output.setText(result.label().isEmpty() ? getString(R.string.no_text) : result.label());
                resultDetail.setVisibility(View.GONE);
                action.setText(R.string.view_text);
                if (result.label().isEmpty()) {
                    action.setVisibility(View.GONE);
                    actionIcon = 0;
                }
            }
        }
        UiStyle.setButtonIcon(this, action, actionIcon, 17);
        copyButton.setVisibility(result.copyValue().isEmpty() ? View.GONE : View.VISIBLE);
        resultIcon.setImageResource(icon);
        scannerActions.setVisibility(View.GONE);
        resultCard.setVisibility(View.VISIBLE);
        syncResultBack();
        if (animate && freshReveal) {
            UiStyle.hapticConfirm(panel);
            finder.result(true, true);
            UiStyle.animateSheetIn(resultCard);
        } else {
            finder.result(true, false);
        }
    }

    private void resetScan() {
        route = null;
        selectedWebUrl = null;
        resultPending = false;
        clearCopyReset();
        output.setText("");
        resultDetail.setText("");
        resultCard.animate().cancel();
        resultCard.setVisibility(View.GONE);
        scannerActions.setVisibility(View.VISIBLE);
        scannerActions.setAlpha(0f);
        scannerActions.setTranslationY(dp(12));
        scannerActions.animate().alpha(1f).translationY(0f).setDuration(170).setInterpolator(UiStyle.EASE_OUT).start();
        finder.result(false, true);
        syncResultBack();
        if (camera != null && session != null) {
            hint.setText(R.string.align);
            statusCaption.setText(R.string.scan_subtitle);
            statusCaption.setVisibility(View.VISIBLE);
            hideDockAction();
            torchButton.setVisibility(hasFlash ? View.VISIBLE : View.GONE);
        } else {
            maybeStart();
        }
    }

    private void resultError(int message) {
        resultDetail.setText(message);
        resultDetail.setTextColor(UiStyle.WARN);
        resultDetail.setVisibility(View.VISIBLE);
    }

    private void openResult() {
        if (route == null || route.target().isEmpty()) return;
        Intent view = new Intent(Intent.ACTION_VIEW, Uri.parse(route.kind() == ScanRoutes.Kind.WEB ? selectedWebUrl : route.target()));
        if (route.kind() == ScanRoutes.Kind.WEB) view.addCategory(Intent.CATEGORY_BROWSABLE);
        try {
            Intent launch = view;
            if (route.kind() == ScanRoutes.Kind.FIDO) {
                if (view.resolveActivity(getPackageManager()) == null) {
                    resultError(R.string.no_auth);
                    return;
                }
                launch = Intent.createChooser(view, getString(R.string.auth_chooser));
            }
            startActivity(launch);
            resetScan();
        } catch (ActivityNotFoundException | SecurityException e) {
            resultError(route.kind() == ScanRoutes.Kind.FIDO ? R.string.no_auth : R.string.no_browser);
        }
    }

    private void requestTile() {
        if (Build.VERSION.SDK_INT < 33) { tileNotice(R.string.tile_manual); return; }
        StatusBarManager manager = getSystemService(StatusBarManager.class);
        if (manager == null) { tileNotice(R.string.tile_manual); return; }
        try {
            manager.requestAddTileService(new ComponentName(this, ScanTile.class), GoogleScan.availableBuild() ? "HyperScan Google Preview" : "HyperScan",
                    Icon.createWithResource(this, R.drawable.ic_scan), getMainExecutor(),
                    result -> tileNotice(result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ||
                            result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED
                            ? R.string.tile_added : R.string.tile_manual));
        } catch (IllegalArgumentException | IllegalStateException | SecurityException e) { tileNotice(R.string.tile_manual); }
    }

    private void tileNotice(int message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }
}
