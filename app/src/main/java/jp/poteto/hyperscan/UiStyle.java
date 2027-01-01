package jp.poteto.hyperscan;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Handler;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.Window;
import android.view.WindowInsetsController;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Shared dark forest and lime-sage visual primitives for HyperScan. */
final class UiStyle {
    static final int BG = 0xFF0E1210;
    static final int SURFACE = 0xFF171D1A;
    static final int SURFACE_GLASS = 0xE6161C19;
    static final int SURFACE_ELEVATED = 0xFF212924;
    static final int SURFACE_WELL = 0xFF121714;
    static final int SURFACE_SELECTED = 0xFF2C3B25;
    static final int ACCENT = 0xFFDCF7A6;
    static final int ACCENT_DIM = 0xFF2B3A26;
    static final int ACCENT_INK = 0xFF13200B;
    static final int STROKE = 0x4D6E7D73;
    static final int STROKE_STRONG = 0x73849688;
    static final int STROKE_SELECTED = 0x99A5C778;
    static final int TEXT = 0xFFF4F6F1;
    static final int MUTED = 0xFFB8C4BA;
    static final int HINT = 0xFF8C988F;
    static final int DISABLED = 0xFF7B867E;
    static final int WARN = 0xFFFFCF9C;
    static final int WARN_DIM = 0xFF3A2C1D;
    static final int RIPPLE = 0x40DCF7A6;
    static final int RIPPLE_ON_ACCENT = 0x3313200B;
    static final int HANDLE = 0x66A8B8AC;

    static final DecelerateInterpolator EASE_OUT = new DecelerateInterpolator(1.8f);
    private static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    private UiStyle() {}

    static Typeface medium() { return MEDIUM; }

    static int dp(Context c, float n) {
        return Math.round(n * c.getResources().getDisplayMetrics().density);
    }

    static void applyEdgeToEdge(Window window) {
        if (window == null) return;
        window.setDecorFitsSystemWindows(false);
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);
        WindowInsetsController controller = window.getInsetsController();
        if (controller != null) {
            controller.setSystemBarsAppearance(0,
                    WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
        }
    }

    static TextView text(Context c, CharSequence content, float sizeSp, int color) {
        TextView t = new TextView(c);
        t.setText(content);
        t.setTextSize(sizeSp);
        t.setTextColor(color);
        return t;
    }

    static GradientDrawable pill(Context c, int fill, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(c, radiusDp));
        return d;
    }

    static GradientDrawable card(Context c, int fill, float radiusDp, int strokeColor) {
        GradientDrawable d = pill(c, fill, radiusDp);
        if (strokeColor != 0) d.setStroke(Math.max(1, dp(c, 1)), strokeColor);
        return d;
    }

    static RippleDrawable rippleCard(Context c, int fill, float radiusDp, int strokeColor, int rippleColor) {
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), card(c, fill, radiusDp, strokeColor), null);
    }

    static ImageButton iconButton(Context c, int iconRes, int labelRes, boolean floating) {
        ImageButton b = new ImageButton(c);
        b.setImageResource(iconRes);
        b.setColorFilter(TEXT);
        int pad = dp(c, 12);
        b.setPadding(pad, pad, pad, pad);
        b.setContentDescription(c.getString(labelRes));
        b.setBackground(rippleCard(c, floating ? SURFACE_GLASS : SURFACE_ELEVATED, 24,
                floating ? STROKE_STRONG : STROKE, RIPPLE));
        return b;
    }

    static Button button(Context c, CharSequence label, boolean primary, float textSizeSp) {
        Button b = new Button(c);
        b.setText(label);
        b.setTextSize(textSizeSp);
        b.setAllCaps(false);
        b.setMinHeight(dp(c, primary ? 50 : 48));
        b.setMinWidth(dp(c, 48));
        b.setPadding(dp(c, 14), dp(c, 10), dp(c, 14), dp(c, 10));
        b.setElevation(0f);
        b.setStateListAnimator(null);
        b.setTypeface(MEDIUM);
        b.setGravity(Gravity.CENTER);
        b.setMaxLines(1);
        b.setEllipsize(TextUtils.TruncateAt.END);
        styleButton(c, b, primary);
        return b;
    }

    static void styleButton(Context c, Button b, boolean highlighted) {
        int activeInk = highlighted ? ACCENT_INK : TEXT;
        b.setTextColor(new ColorStateList(
                new int[][]{new int[]{-android.R.attr.state_enabled}, new int[]{}},
                new int[]{DISABLED, activeInk}));
        b.setBackground(rippleCard(c,
                highlighted ? ACCENT : SURFACE_ELEVATED,
                16,
                highlighted ? 0 : STROKE,
                highlighted ? RIPPLE_ON_ACCENT : RIPPLE));
        if (b.getCompoundDrawablesRelative()[0] != null) {
            b.setCompoundDrawableTintList(b.getTextColors());
        }
    }

    static void setButtonIcon(Context c, Button b, int iconRes, int sizeDp) {
        if (iconRes == 0) {
            b.setCompoundDrawablesRelative(null, null, null, null);
            return;
        }
        Drawable raw = c.getDrawable(iconRes);
        if (raw == null) return;
        Drawable d = raw.mutate();
        int px = dp(c, sizeDp);
        d.setBounds(0, 0, px, px);
        b.setCompoundDrawablePadding(dp(c, 8));
        b.setCompoundDrawablesRelative(d, null, null, null);
        b.setCompoundDrawableTintList(b.getTextColors());
    }

    static View grabHandle(Context c) {
        View handle = new View(c);
        handle.setBackground(pill(c, HANDLE, 2));
        handle.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(c, 36), dp(c, 4));
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        lp.bottomMargin = dp(c, 10);
        handle.setLayoutParams(lp);
        return handle;
    }

    static void animateSheetIn(View sheet) {
        sheet.setAlpha(0f);
        sheet.setTranslationY(dp(sheet.getContext(), 28));
        sheet.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(220)
                .setInterpolator(EASE_OUT)
                .start();
    }

    static void hapticConfirm(View view) {
        if (view != null) view.performHapticFeedback(HapticFeedbackConstants.CONFIRM);
    }

    static void hapticTick(View view) {
        if (view != null) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
    }

    static void flashCopied(Context c, Button b, int originalLabelRes, int originalIconRes,
                            Handler ui, Runnable[] slot) {
        hapticTick(b);
        if (slot[0] != null) ui.removeCallbacks(slot[0]);
        b.setText(R.string.copied);
        setButtonIcon(c, b, R.drawable.ic_check, 17);
        Runnable restore = () -> {
            b.setText(originalLabelRes);
            setButtonIcon(c, b, originalIconRes, 17);
            slot[0] = null;
        };
        slot[0] = restore;
        ui.postDelayed(restore, 1600);
    }

    /** Crisp custom pill switch with smooth thumb glide across OEM skins. */
    static final class TogglePill extends View {
        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean checked;
        private float progress;
        private ValueAnimator animator;

        TogglePill(Context c, boolean initial) {
            super(c);
            checked = initial;
            progress = initial ? 1f : 0f;
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(Math.max(1f, dp(c, 1)));
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void setChecked(boolean value, boolean animate) {
            if (checked == value && animator == null) return;
            checked = value;
            if (animator != null) {
                animator.cancel();
                animator = null;
            }
            float target = value ? 1f : 0f;
            if (!animate) {
                progress = target;
                invalidate();
                return;
            }
            animator = ValueAnimator.ofFloat(progress, target);
            animator.setDuration(170);
            animator.setInterpolator(EASE_OUT);
            animator.addUpdateListener(a -> {
                progress = (float) a.getAnimatedValue();
                invalidate();
            });
            animator.start();
        }

        @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            setMeasuredDimension(dp(getContext(), 46), dp(getContext(), 26));
        }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            float r = h * 0.5f;
            float inset = strokePaint.getStrokeWidth() * 0.5f;
            trackPaint.setColor(blend(0xFF2D3831, ACCENT, progress));
            canvas.drawRoundRect(inset, inset, w - inset, h - inset, r, r, trackPaint);
            if (progress < 0.99f) {
                strokePaint.setColor(blend(STROKE_STRONG, 0x00DCF7A6, progress));
                canvas.drawRoundRect(inset, inset, w - inset, h - inset, r, r, strokePaint);
            }
            float thumbR = (h - dp(getContext(), 6)) * 0.5f;
            float cx = r + progress * (w - h);
            thumbPaint.setColor(blend(0xFFD5DFD7, ACCENT_INK, progress));
            canvas.drawCircle(cx, r, thumbR, thumbPaint);
        }

        private static int blend(int from, int to, float t) {
            float inv = 1f - t;
            int a = Math.round(Color.alpha(from) * inv + Color.alpha(to) * t);
            int r = Math.round(Color.red(from) * inv + Color.red(to) * t);
            int g = Math.round(Color.green(from) * inv + Color.green(to) * t);
            int b = Math.round(Color.blue(from) * inv + Color.blue(to) * t);
            return Color.argb(a, r, g, b);
        }
    }
}
