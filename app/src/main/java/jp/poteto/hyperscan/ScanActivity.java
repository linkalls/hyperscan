package jp.poteto.hyperscan;

import android.Manifest;
import android.app.Activity;
import android.app.Dialog;
import android.app.AlertDialog;
import android.app.LocaleManager;
import android.app.StatusBarManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Icon;
import android.hardware.camera2.*;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.net.Uri;
import android.os.*;
import android.util.Size;
import android.util.Range;
import android.view.*;
import android.widget.*;

import java.util.Arrays;

public final class ScanActivity extends Activity implements SurfaceHolder.Callback {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private HandlerThread worker;
    private SurfaceView preview;
    private TextView hint, output, resultType, resultDetail, statusCaption;
    private ImageView resultIcon;
    private View scannerActions;
    private Finder finder;
    private Button action, torchButton, copyButton, cleanButton;
    private String selectedWebUrl;
    private ImageButton optionsButton;
    private boolean googleRunning;
    private volatile boolean sheetOpen;
    private Dialog settingsSheet;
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
    private static final int BACK=0xff101311, SHEET=0xff1b211e, LINE=0xff414b45,
        ACCENT=0xffdcf7a6, TEXT=0xfff5f6f1, MUTED=0xffb9c3ba, WARN=0xffffcf9c;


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

    private void showLanguage(LinearLayout body) {
        var prefs = getSharedPreferences("ui", MODE_PRIVATE);
        LocaleManager manager = Build.VERSION.SDK_INT >= 33 ? getSystemService(LocaleManager.class) : null;
        String tag;
        if (manager != null) {
            LocaleList locales = manager.getApplicationLocales();
            tag = locales.isEmpty() ? "" : locales.get(0).getLanguage();
        } else {
            tag = prefs.getString("language", "");
        }
        sheetHeader(body,R.string.language,R.string.language_hint,true);
        String[] tags={"","ja","en"};
        String[] names={getString(R.string.system_language),"日本語","English"};
        for(int i=0;i<tags.length;i++){
            String selected=tags[i];
            boolean current=tag.equals(selected);
            View row=sheetRow(body,names[i],null,0,current,()->{
                closeOptions();
                if(current)return;
                if(manager!=null)manager.setApplicationLocales(LocaleList.forLanguageTags(selected));
                else{
                    prefs.edit().putString("language",selected).apply();
                    recreate();
                }
            });
            if(current)row.setStateDescription(getString(R.string.selected));
        }
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        readTileTap(getIntent());
        initialPermissionAsked = state != null && state.getBoolean("asked");
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        buildUi();
    }

    private void buildUi() {
        panel = new FrameLayout(this);
        panel.setBackgroundColor(BACK);
        panel.setClipChildren(true);
        preview = new SurfaceView(this);
        panel.addView(preview, new FrameLayout.LayoutParams(-1, -1));
        preview.getHolder().addCallback(this);
        finder=new Finder();
        panel.addView(finder, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout chrome = new LinearLayout(this);
        chrome.setOrientation(LinearLayout.VERTICAL);
        chrome.setPadding(dp(20), dp(24), dp(20), dp(20));
        chrome.setClipToPadding(false);
        if (Build.VERSION.SDK_INT >= 30) {
            chrome.setOnApplyWindowInsetsListener((view, wi) -> {
                Insets inset = wi.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                view.setPadding(dp(20)+inset.left, dp(20)+inset.top,
                        dp(20)+inset.right, dp(16)+inset.bottom);
                return wi;
            });
        }
        panel.addView(chrome, new FrameLayout.LayoutParams(-1,-1));
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        chrome.addView(top,new LinearLayout.LayoutParams(-1,-2));

        LinearLayout title=new LinearLayout(this);
        title.setOrientation(LinearLayout.VERTICAL);
        title.setPadding(dp(13),dp(6),dp(13),dp(6));
        title.setBackground(card(0xf019201c,21,0x5559655d));
        FrameLayout titleSlot=new FrameLayout(this);
        top.addView(titleSlot,new LinearLayout.LayoutParams(0,-2,1));
        titleSlot.addView(title,new FrameLayout.LayoutParams(-2,-2,Gravity.START|Gravity.CENTER_VERTICAL));
        TextView name=text("HyperScan",17,TEXT);
        name.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        name.setMaxLines(1);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        name.setAccessibilityHeading(true);
        title.addView(name);
        TextView badge=text(getString(R.string.local),11,ACCENT);
        badge.setMaxLines(1); badge.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.addView(badge);

        optionsButton=iconButton(R.drawable.ic_options,R.string.options);
        top.addView(optionsButton,new LinearLayout.LayoutParams(dp(48),dp(48)));
        optionsButton.setOnClickListener(v -> showOptions());

        ImageButton close=iconButton(R.drawable.ic_close,R.string.close);
        LinearLayout.LayoutParams closeParams=new LinearLayout.LayoutParams(dp(48),dp(48));
        closeParams.setMarginStart(dp(6));top.addView(close,closeParams);
        close.setOnClickListener(v -> finish());

        chrome.addView(new View(this),new LinearLayout.LayoutParams(1,0,1));
        // Keep large-font results scrollable while keeping the main action in reach.
        ScrollView bottom=new ScrollView(this) {
            @Override protected void onMeasure(int w,int h) {
                int cap=Math.max(dp(125),Math.round(panel.getHeight()*.62f));
                if(panel.getHeight()>0){
                    if(MeasureSpec.getMode(h)!=MeasureSpec.UNSPECIFIED)cap=Math.min(cap,MeasureSpec.getSize(h));
                    h=MeasureSpec.makeMeasureSpec(cap,MeasureSpec.AT_MOST);
                }
                super.onMeasure(w,h);
            }
        };
        bottom.setFillViewport(false); bottom.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        bottom.setVerticalScrollBarEnabled(false);
        chrome.addView(bottom,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout controlStack=new LinearLayout(this);
        controlStack.setOrientation(LinearLayout.VERTICAL);
        bottom.addView(controlStack,new ScrollView.LayoutParams(-1,-2));

        LinearLayout dock=new LinearLayout(this);
        dock.setGravity(Gravity.CENTER_HORIZONTAL);
        dock.setOrientation(LinearLayout.VERTICAL);
        dock.setPadding(dp(14),dp(12),dp(14),dp(8));
        dock.setBackground(card(0xf51b211e,28,0x6659655d));
        scannerActions=dock;
        controlStack.addView(dock,new LinearLayout.LayoutParams(-1,-2));

        hint=text(getString(R.string.align),16,TEXT);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(dp(4),dp(2),dp(4),dp(1));
        hint.setMinHeight(dp(26));
        hint.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        hint.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        dock.addView(hint,new LinearLayout.LayoutParams(-1,-2));
        statusCaption=text(getString(R.string.scan_subtitle),12,MUTED);
        statusCaption.setGravity(Gravity.CENTER);
        dock.addView(statusCaption,new LinearLayout.LayoutParams(-1,-2));

        torchButton=button(getString(R.string.light),false,14);
        torchButton.setEnabled(false);
        setButtonIcon(torchButton,R.drawable.ic_flash);
        torchButton.setGravity(Gravity.CENTER);
        torchButton.setCompoundDrawablePadding(dp(8));
        torchButton.setPadding(dp(15),dp(5),dp(15),dp(5));
        LinearLayout.LayoutParams torchParams=new LinearLayout.LayoutParams(-2,-2);
        torchParams.topMargin=dp(8);dock.addView(torchButton,torchParams);
        torchButton.setOnClickListener(v -> toggleTorch());

        resultCard=new LinearLayout(this);
        resultCard.setOrientation(LinearLayout.VERTICAL);
        resultCard.setPadding(dp(18),dp(15),dp(18),dp(13));
        resultCard.setBackground(card(SHEET,29,LINE));
        resultCard.setVisibility(View.GONE);
        controlStack.addView(resultCard,new LinearLayout.LayoutParams(-1,-2));

        LinearLayout labelRow=new LinearLayout(this);
        labelRow.setGravity(Gravity.CENTER_VERTICAL);
        resultCard.addView(labelRow,new LinearLayout.LayoutParams(-1,-2));
        resultIcon=new ImageView(this);resultIcon.setColorFilter(ACCENT);
        resultIcon.setBackground(pill(0xff35432e,14));
        resultIcon.setPadding(dp(9),dp(9),dp(9),dp(9));
        resultIcon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams markParams=new LinearLayout.LayoutParams(dp(38),dp(38));
        markParams.setMarginEnd(dp(9));labelRow.addView(resultIcon,markParams);
        resultType=text("",13,ACCENT);
        resultType.setAccessibilityHeading(true);
        resultType.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        labelRow.addView(resultType,new LinearLayout.LayoutParams(0,-2,1));

        output=text("",23,TEXT);
        output.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        output.setMaxLines(3);
        output.setEllipsize(android.text.TextUtils.TruncateAt.END);
        output.setAccessibilityHeading(true);
        output.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        LinearLayout.LayoutParams outputParams=new LinearLayout.LayoutParams(-1,-2);
        outputParams.topMargin=dp(9); resultCard.addView(output,outputParams);
        resultDetail=text("",13,MUTED);
        resultDetail.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        LinearLayout.LayoutParams detailsParams=new LinearLayout.LayoutParams(-1,-2);
        detailsParams.topMargin=dp(4); detailsParams.bottomMargin=dp(10);
        resultCard.addView(resultDetail,detailsParams);

        action=button("",true,15);
        resultCard.addView(action,new LinearLayout.LayoutParams(-1,-2));
        action.setOnClickListener(v -> {
            if (route!=null && route.kind()==ScanRoutes.Kind.TEXT) showText();
            else openResult();
        });
        cleanButton=button(getString(R.string.clean_title),false,14);
        LinearLayout.LayoutParams cleanParams=new LinearLayout.LayoutParams(-1,-2);
        cleanParams.topMargin=dp(7);resultCard.addView(cleanButton,cleanParams);
        cleanButton.setVisibility(View.GONE);
        cleanButton.setOnClickListener(v->{
            if(route!=null && route.kind()==ScanRoutes.Kind.WEB) LinkCleanActivity.review(this,route.target());
        });

        LinearLayout secondary=new LinearLayout(this);
        LinearLayout.LayoutParams secondaryParams=new LinearLayout.LayoutParams(-1,-2);
        secondaryParams.topMargin=dp(7);resultCard.addView(secondary,secondaryParams);
        copyButton=button(getString(R.string.copy_result),false,14);
        LinearLayout.LayoutParams copyParams=new LinearLayout.LayoutParams(0,-2,1);
        copyParams.setMarginEnd(dp(6));
        secondary.addView(copyButton,copyParams);
        copyButton.setOnClickListener(v -> copyResult());
        Button retry=button(getString(R.string.again),false,14);
        LinearLayout.LayoutParams retryParams=new LinearLayout.LayoutParams(0,-2,1);
        secondary.addView(retry,retryParams);
        retry.setOnClickListener(v -> resetScan());

        top.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->finder.fit(b,bottom.getTop()));
        bottom.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->finder.fit(top.getBottom(),t));
        setContentView(panel);
    }

    private ImageButton iconButton(int icon,int label) {
        ImageButton b=new ImageButton(this);
        b.setImageResource(icon);b.setColorFilter(TEXT);
        b.setPadding(dp(12),dp(12),dp(12),dp(12));
        b.setContentDescription(getString(label));
        b.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x55c5e9a4),card(0xf51b211e,24,LINE),null));
        return b;
    }

    private void setButtonIcon(Button b,int icon) {
        android.graphics.drawable.Drawable d=getDrawable(icon).mutate();
        d.setBounds(0,0,dp(18),dp(18));
        b.setCompoundDrawablesRelative(d,null,null,null);
        b.setCompoundDrawableTintList(b.getTextColors());
    }

    private void showOptions() {
        if (settingsSheet!=null || isFinishing())return;
        Dialog dialog=new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        settingsSheet=dialog;
        FrameLayout insetBox=new FrameLayout(this);
        insetBox.setClipToPadding(false);
        insetBox.setPadding(dp(10),0,dp(10),dp(10));
        insetBox.setOnApplyWindowInsetsListener((v,wi)->{
            Insets safe=wi.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(dp(10)+safe.left,0,dp(10)+safe.right,dp(10)+safe.bottom);
            return wi;
        });
        ScrollView viewport=new ScrollView(this) {
            @Override protected void onMeasure(int w,int h) {
                int limit=Math.round(getResources().getDisplayMetrics().heightPixels*.82f);
                if(MeasureSpec.getMode(h)!=MeasureSpec.UNSPECIFIED)limit=Math.min(limit,MeasureSpec.getSize(h));
                super.onMeasure(w,MeasureSpec.makeMeasureSpec(limit,MeasureSpec.AT_MOST));
            }
        };
        viewport.setBackground(card(SHEET,31,LINE));
        viewport.setClipToOutline(true);
        viewport.setVerticalScrollBarEnabled(false);
        FrameLayout.LayoutParams viewportParams=new FrameLayout.LayoutParams(-1,-2,Gravity.CENTER_HORIZONTAL|Gravity.BOTTOM);
        insetBox.addView(viewport,viewportParams);

        LinearLayout body=new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(15),dp(13),dp(15),dp(15));
        viewport.addView(body,new ScrollView.LayoutParams(-1,-2));
        renderSettings(body);
        dialog.setContentView(insetBox);
        dialog.setCanceledOnTouchOutside(true);
        dialog.setOnDismissListener(d->{
            settingsSheet=null; sheetOpen=false;
            if(route!=null && route.kind()==ScanRoutes.Kind.WEB)show(route);
        });
        Window win=dialog.getWindow();
        if(win!=null) {
            win.setBackgroundDrawableResource(android.R.color.transparent);
            win.setGravity(Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
            win.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND|WindowManager.LayoutParams.FLAG_SECURE);
            win.setDimAmount(.54f);
        }
        sheetOpen=true;
        dialog.show();
        if(win!=null) {
            int width=Math.min(getResources().getDisplayMetrics().widthPixels,dp(560));
            win.setLayout(width,-2);
        }
        insetBox.requestApplyInsets();
    }

    private void renderSettings(LinearLayout body) {
        body.removeAllViews();
        sheetHeader(body,R.string.options,R.string.options_hint,false);
        sheetRow(body,getString(R.string.language),getString(R.string.language_row),R.drawable.ic_language,false,
                ()->{body.removeAllViews();showLanguage(body);});
        sheetRow(body,getString(R.string.add_tile),getString(R.string.tile_row),R.drawable.ic_tile,false,
                ()->{closeOptions();requestTile();});
        sheetRow(body,getString(R.string.clean_title),getString(R.string.clean_settings_row),R.drawable.ic_link,false,
                ()->showCleanerSettings(body));
        if (GoogleScan.availableBuild() && route==null && !googleRunning) {
            sheetRow(body,getString(R.string.google_compare),getString(R.string.google_row),R.drawable.ic_scan,false,
                    ()->{closeOptions();launchGoogleScan();});
        }
    }

    private void showCleanerSettings(LinearLayout body) {
        body.removeAllViews();
        sheetHeader(body,R.string.clean_title,R.string.clean_settings_hint,true);
        var prefs=LinkCleanActivity.prefs(this);
        cleanerSetting(body,R.string.clean_trackers,LinkCleanActivity.TRACKING,prefs.getBoolean(LinkCleanActivity.TRACKING,true));
        cleanerSetting(body,R.string.clean_affiliates,LinkCleanActivity.AFFILIATE,prefs.getBoolean(LinkCleanActivity.AFFILIATE,true));
        cleanerSetting(body,R.string.clean_auto,LinkCleanActivity.AUTO,prefs.getBoolean(LinkCleanActivity.AUTO,false));
    }

    private void cleanerSetting(LinearLayout body,int label,String key,boolean value) {
        var row=sheetRow(body,getString(label),getString(value?R.string.option_on:R.string.option_off),0,value,()->{
            LinkCleanActivity.prefs(this).edit().putBoolean(key,!value).apply();
            showCleanerSettings(body);
        });
        row.setStateDescription(getString(value?R.string.option_on:R.string.option_off));
    }

    private void sheetHeader(LinearLayout body,int title,int subtitle,boolean back) {
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);
        body.addView(row,new LinearLayout.LayoutParams(-1,-2));
        if(back) {
            ImageButton b=iconButton(R.drawable.ic_back,R.string.back);
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(dp(48),dp(48));p.setMarginEnd(dp(7));
            row.addView(b,p);b.setOnClickListener(v->renderSettings(body));
        }
        TextView heading=text(getString(title),23,TEXT);heading.setAccessibilityHeading(true);
        heading.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        heading.setPadding(dp(5),dp(6),dp(4),dp(6));
        row.addView(heading,new LinearLayout.LayoutParams(0,-2,1));
        ImageButton dismiss=iconButton(R.drawable.ic_close,R.string.close);
        row.addView(dismiss,new LinearLayout.LayoutParams(dp(48),dp(48)));dismiss.setOnClickListener(v->closeOptions());
        TextView explainer=text(getString(subtitle),13,MUTED);
        explainer.setPadding(dp(5),0,dp(5),dp(9));
        body.addView(explainer,new LinearLayout.LayoutParams(-1,-2));
    }

    private View sheetRow(LinearLayout body,String title,String subtitle,int icon,boolean selected,Runnable click) {
        LinearLayout row=new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(59));
        row.setPadding(dp(13),dp(9),dp(12),dp(9));
        row.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x48a7c68b),
            card(selected?0xff384729:0xff27312a,20,selected?0xff64754f:0xff3c4a40),null));
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);
        params.topMargin=dp(6);body.addView(row,params);
        if(icon!=0){
            ImageView mark=new ImageView(this);mark.setImageResource(icon);mark.setColorFilter(selected?ACCENT:TEXT);
            mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(dp(23),dp(23));p.setMarginEnd(dp(12));row.addView(mark,p);
        }
        LinearLayout words=new LinearLayout(this);words.setOrientation(LinearLayout.VERTICAL);
        row.addView(words,new LinearLayout.LayoutParams(0,-2,1));
        TextView primary=text(title,16,selected?ACCENT:TEXT);primary.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        words.addView(primary);
        if(subtitle!=null){TextView secondary=text(subtitle,12,MUTED);words.addView(secondary);}
        if(icon!=0||selected){
            ImageView arrow=new ImageView(this);arrow.setImageResource(selected?R.drawable.ic_check:R.drawable.ic_next);
            arrow.setColorFilter(selected?ACCENT:MUTED);
            arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(dp(19),dp(19));p.setMarginStart(dp(8));row.addView(arrow,p);
        }
        row.setContentDescription(subtitle==null?title:title+"\n"+subtitle);
        primary.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        words.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        row.setFocusable(true);
        row.setOnClickListener(v->click.run());
        return row;
    }

    private void closeOptions() {
        if(settingsSheet!=null)settingsSheet.dismiss();
    }

    private void showText() {
        if(route==null || route.kind()!=ScanRoutes.Kind.TEXT || route.label().isEmpty())return;
        new AlertDialog.Builder(this).setTitle(R.string.kind_text).setMessage(route.label())
            .setNegativeButton(R.string.close,null).setPositiveButton(R.string.copy_result,(dialog,which)->copyResult())
            .show();
    }

    private void copyResult() {
        if(route==null)return;
        LinkCleanActivity.copy(this,route.kind()==ScanRoutes.Kind.WEB?selectedWebUrl:route.copyValue());
    }

    private TextView text(String content, int size, int color) {
        TextView t=new TextView(this);
        t.setText(content); t.setTextColor(color); t.setTextSize(size);
        return t;
    }

    private GradientDrawable card(int fill,int radius,int line) {
        GradientDrawable d=pill(fill,radius);
        d.setStroke(dp(1),line);
        return d;
    }

    private Button button(String label,boolean filled,int textSize) {
        Button b=new Button(this);
        b.setText(label);b.setTextSize(textSize);b.setAllCaps(false);
        b.setMinHeight(dp(48));b.setMinWidth(dp(48));
        b.setPadding(dp(5),dp(5),dp(5),dp(5));
        b.setElevation(0f);
        b.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        styleButton(b,filled);
        return b;
    }
    private void styleButton(Button b,boolean highlighted) {
        int white=highlighted?0xff1b2a10:TEXT;
        b.setTextColor(new android.content.res.ColorStateList(new int[][]{
                new int[]{-android.R.attr.state_enabled},new int[]{}
        },new int[]{0xffa2aba3,white}));
        b.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x55afc78e),
                card(highlighted?ACCENT:0xf328322a,17,highlighted?ACCENT:LINE),null));
        if(b.getCompoundDrawablesRelative()[0]!=null)b.setCompoundDrawableTintList(b.getTextColors());
    }

    private GradientDrawable pill(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }
    private int dp(float n) { return Math.round(n * getResources().getDisplayMetrics().density); }

    private final class Finder extends View {
        final Paint shade=new Paint(Paint.ANTI_ALIAS_FLAG), stroke=new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path mask=new Path(),corners=new Path();
        int headerBottom,controlsTop; boolean result;
        Finder(){
            super(ScanActivity.this);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            shade.setColor(0x940e1410);
            stroke.setStyle(Paint.Style.STROKE);stroke.setStrokeWidth(dp(2.8f));
            stroke.setStrokeCap(Paint.Cap.ROUND);stroke.setColor(ACCENT);
        }
        void result(boolean yes){result=yes;invalidate();}
        void fit(int header,int controls) {
            if(headerBottom==header&&controlsTop==controls)return;
            headerBottom=header;controlsTop=controls;
            rebuild();invalidate();
        }
        @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
            super.onSizeChanged(w,h,oldW,oldH);rebuild();
        }
        void rebuild(){
            int w=getWidth(),h=getHeight();
            if(w<1||h<1)return;
            float lo=headerBottom+dp(12),hi=(controlsTop>lo?controlsTop:h*.82f)-dp(12);
            float available=Math.max(0,hi-lo);
            float half=Math.min(Math.min(w*.35f,dp(162)),available*.43f);
            float x=w*.5f,y=(lo+hi)*.5f;
            float radius=Math.min(half*.30f,dp(21)),leg=Math.min(half*.56f,dp(37));
            mask.reset();mask.setFillType(Path.FillType.EVEN_ODD);
            mask.addRect(0,0,w,h,Path.Direction.CW);
            if(half>dp(10))mask.addRoundRect(x-half,y-half,x+half,y+half,radius,radius,Path.Direction.CW);
            corners.reset();
            if(half<=dp(10))return;
            for(int sx=-1;sx<=1;sx+=2)for(int sy=-1;sy<=1;sy+=2){
                float px=x+sx*half,py=y+sy*half;
                corners.moveTo(px-sx*leg,py);
                corners.lineTo(px-sx*radius,py);
                corners.quadTo(px,py,px,py-sy*radius);
                corners.lineTo(px,py-sy*leg);
            }
        }
        @Override protected void onDraw(Canvas c){
            if(result){c.drawColor(0xcc101611);return;}
            c.drawPath(mask,shade);
            c.drawPath(corners,stroke);
        }
    }

    @Override public void onSaveInstanceState(Bundle out) {
        out.putBoolean("asked", initialPermissionAsked);
        super.onSaveInstanceState(out);
    }
    @Override public void onResume() {
        super.onResume();
        resumed=true;
        resumedAt=SystemClock.elapsedRealtime();
        if (googleRunning) return;
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            hint.setText(R.string.permit);
            statusCaption.setVisibility(View.GONE);
            hint.setOnClickListener(v -> permitCamera());
            if (!initialPermissionAsked) permitCamera();
        } else {
            hint.setOnClickListener(null);
            if (route == null) maybeStart();
        }
    }
    private void permitCamera() {
        initialPermissionAsked = true;
        requestPermissions(new String[]{Manifest.permission.CAMERA}, 1);
    }
    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(code, permissions, grants);
        if (code == 1 && grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED) {
            hint.setOnClickListener(null);
            maybeStart();
        }
    }
    @Override public void onPause() {
        resumed = false;
        if (pendingGoogle!=null) finishGoogle(null,0);
        stopCamera();
        super.onPause();
    }
    @Override public void surfaceCreated(SurfaceHolder holder) { maybeStart(); }
    @Override public void surfaceChanged(SurfaceHolder holder,int format,int w,int h) {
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
        long now=SystemClock.elapsedRealtime();
        tileTapAt=StartupTrace.freshTap(intent==null?-1:intent.getLongExtra(ScanTile.TAP_TIME, -1),now);
    }

    private void maybeStart() {
        if (!resumed || route != null || googleRunning ||
                checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return;
        if (camera != null) { maybeCreatePreview(generation); return; }
        if (opening) return;
        opening = true;
        resultPending = false;
        final int stamp = ++generation;
        final StartupTrace trace=new StartupTrace(resumedAt,SystemClock.elapsedRealtime(),tileTapAt);
        startup=trace;
        tileTapAt=-1;
        hint.setText(R.string.starting);
        statusCaption.setVisibility(View.GONE);
        hint.setOnClickListener(null);
        try {
            CameraManager manager = getSystemService(CameraManager.class);
            // The same foreground Activity normally reuses the selected rear-camera mode.
            if (size == null) chooseCamera(manager);
            preview.getHolder().setFixedSize(size.getWidth(), size.getHeight());
            adjustPreview();
            trace.requestAt=SystemClock.elapsedRealtime();
            // Open first: the HAL can open while the app sets up ImageReader
            // and while SurfaceView negotiates its actual output size.
            manager.openCamera(cameraId,new CameraDevice.StateCallback() {
                @Override public void onClosed(CameraDevice device) {
                    cameraConnections=Math.max(0,cameraConnections-1);
                    startGoogleWhenIdle();
                }
                @Override public void onOpened(CameraDevice device) {
                    if (stamp != generation || !resumed) { device.close(); return; }
                    opening=false;
                    trace.openedAt=SystemClock.elapsedRealtime();
                    camera=device;
                    maybeCreatePreview(stamp);
                }
                @Override public void onDisconnected(CameraDevice device) { device.close(); if (stamp == generation) error(); }
                @Override public void onError(CameraDevice device,int code) { device.close(); if (stamp == generation) error(); }
            },ui);
            cameraConnections++;
            worker = new HandlerThread("HyperScan decode", android.os.Process.THREAD_PRIORITY_DISPLAY);
            worker.start();
            Handler analysisHandler=new Handler(worker.getLooper());
            final Decoder decoder=new Decoder(stamp,trace);
            analysisHandler.post(decoder::warmReader);
            imageReader = ImageReader.newInstance(size.getWidth(), size.getHeight(), ImageFormat.YUV_420_888, 3);
            imageReader.setOnImageAvailableListener(decoder,analysisHandler);
            startupTimeout=() -> { if(stamp==generation&&session==null) error(); };
            ui.postDelayed(startupTimeout,5000);
            // Camera state callbacks use the UI queue and cannot interleave
            // into setup above. Surface callbacks may arrive in either order.
        } catch (CameraAccessException | SecurityException | IllegalArgumentException | IllegalStateException e) { error(); }
    }
    private void maybeCreatePreview(int stamp) {
        if (stamp!=generation||!resumed||camera==null||imageReader==null||sessionRequested||size==null) return;
        SurfaceHolder holder=preview.getHolder();
        Rect surfaceFrame=holder.getSurfaceFrame();
        if (!holder.getSurface().isValid() || surfaceFrame.width()!=size.getWidth() ||
            surfaceFrame.height()!=size.getHeight()) return;
        sessionRequested=true;
        if(startup!=null)startup.configureAt=SystemClock.elapsedRealtime();
        createPreview(stamp);
    }
    private void chooseCamera(CameraManager manager) throws CameraAccessException {
        size=null;
        for (String id : manager.getCameraIdList()) {
            CameraCharacteristics c = manager.getCameraCharacteristics(id);
            if (!Integer.valueOf(CameraCharacteristics.LENS_FACING_BACK).equals(c.get(CameraCharacteristics.LENS_FACING))) continue;
            StreamConfigurationMap map = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            if (map == null) continue;
            Size[] yuv=map.getOutputSizes(ImageFormat.YUV_420_888);
            Size[] surfaces=map.getOutputSizes(SurfaceHolder.class);
            if (yuv==null || surfaces==null) continue;
            size= Arrays.stream(yuv).filter(v -> Arrays.asList(surfaces).contains(v))
                    .filter(v -> v.getWidth() <= 1920 && v.getHeight() <= 1080)
                    .min(java.util.Comparator.comparingLong(v -> Math.abs((long)v.getWidth()*v.getHeight()-921600))).orElse(null);
            if (size == null) continue;
            cameraId=id;
            scanFps=null;
            Range<Integer>[] fps=c.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES);
            if (fps!=null) for (var value : fps)
                if (value.getLower()==15 && value.getUpper()==30) { scanFps=value; break; }
            hasFlash=Boolean.TRUE.equals(c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE));
            int[] af=c.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES);
            supportsContinuousFocus=af!=null && Arrays.stream(af).anyMatch(mode -> mode==CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
            if (c.get(CameraCharacteristics.SENSOR_ORIENTATION) != null) sensorOrientation=c.get(CameraCharacteristics.SENSOR_ORIENTATION);
            break;
        }
        if (size==null) throw new IllegalArgumentException("No compatible rear camera");
    }

    private int sensorOrientation=90;
    private void adjustPreview() {
        if (size==null || preview.getWidth()==0 || preview.getHeight()==0) return;
        int display = getDisplay()==null ? Surface.ROTATION_0 : getDisplay().getRotation();
        int relative = (sensorOrientation - display*90 + 360)%360;
        float bw = (relative % 180 == 0 ? size.getWidth() : size.getHeight());
        float bh = (relative % 180 == 0 ? size.getHeight() : size.getWidth());
        float sx=preview.getWidth()/bw, sy=preview.getHeight()/bh, scale=Math.max(sx,sy);
        preview.setScaleX(scale/sx);
        preview.setScaleY(scale/sy);
    }

    private void createPreview(int stamp) {
        try {
            Surface surface=preview.getHolder().getSurface();
            Surface analysis=imageReader.getSurface();
            request=camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
            request.addTarget(surface);
            request.addTarget(analysis);
            // Give standard auto-exposure room to lengthen the exposure in low light.
            // Don't request the OEM boost mode: the YUV ImageReader isn't an eligible output.
            if (scanFps!=null) request.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE,scanFps);
            if (supportsContinuousFocus) request.set(CaptureRequest.CONTROL_AF_MODE,CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
            camera.createCaptureSession(Arrays.asList(surface,analysis),new CameraCaptureSession.StateCallback() {
                @Override public void onConfigured(CameraCaptureSession value) {
                    if (stamp != generation) { value.close(); return; }
                    session=value;
                    clearStartupTimeout();
                    if(startup!=null)startup.configuredAt=SystemClock.elapsedRealtime();
                    submitPreview();
                }
                @Override public void onConfigureFailed(CameraCaptureSession value) {
                    if (stamp==generation) error();
                }
            },ui);
        } catch (CameraAccessException | IllegalArgumentException | IllegalStateException e) { if (stamp==generation) error(); }
    }
    private void submitPreview() {
        if (session==null) return;
        try {
            request.set(CaptureRequest.FLASH_MODE, torch ? CaptureRequest.FLASH_MODE_TORCH : CaptureRequest.FLASH_MODE_OFF);
            session.setRepeatingRequest(request.build(),null,ui);
            hint.setText(R.string.align);
            statusCaption.setVisibility(View.VISIBLE);
            torchButton.setEnabled(hasFlash);
        } catch (CameraAccessException | IllegalStateException | IllegalArgumentException e) { error(); }
    }

    private void toggleTorch() {
        if (session==null || !hasFlash) return;
        torch=!torch;
        torchButton.setText(torch ? R.string.light_off : R.string.light);
        styleButton(torchButton,torch);
        torchButton.setSelected(torch);
        submitPreview();
    }

    private void error() {
        stopCamera();
        size=null;
        cameraId=null;
        hint.setText(R.string.camera_error);
        statusCaption.setVisibility(View.GONE);
        hint.setOnClickListener(v -> maybeStart());
    }

    private void clearStartupTimeout() {
        if(startupTimeout!=null){ui.removeCallbacks(startupTimeout);startupTimeout=null;}
    }
    private void stopCamera() {
        generation++;
        clearStartupTimeout();
        opening=false;
        sessionRequested=false;
        startup=null;
        torch=false;
        torchButton.setText(R.string.light);
        torchButton.setEnabled(false);
        styleButton(torchButton,false);
        torchButton.setSelected(false);
        if (session!=null) { session.close(); session=null; }
        if (camera!=null) { camera.close(); camera=null; }
        ImageReader oldReader=imageReader;
        HandlerThread oldWorker=worker;
        imageReader=null; worker=null; request=null;
        if (oldWorker!=null) {
            new Handler(oldWorker.getLooper()).post(() -> { if (oldReader!=null) oldReader.close(); oldWorker.quitSafely(); });
        } else if (oldReader!=null) oldReader.close();
    }

    private final class Decoder implements ImageReader.OnImageAvailableListener {
        QrDecode decode;
        final int stamp;
        final StartupTrace trace;
        long firstFrame = -1;
        boolean startupReported;
        Decoder(int stamp, StartupTrace trace) { this.stamp=stamp;this.trace=trace; }
        void warmReader() { if(stamp==generation&&decode==null) decode=new QrDecode(); }
        @Override public void onImageAvailable(ImageReader src) {
            try (Image img=src.acquireLatestImage()) {
                long now=SystemClock.elapsedRealtime();
                if (img==null || stamp!=generation || resultPending || sheetOpen) return;
                if (firstFrame < 0) {
                    firstFrame = now;
                    android.util.Log.d("HyperScanPerf", trace.firstAnalysis(now)
                            + " size=" + img.getWidth() + "x" + img.getHeight());
                }
                if (decode==null) decode=new QrDecode();
                long decodeStart=SystemClock.elapsedRealtimeNanos();
                Image.Plane y=img.getPlanes()[0];
                String value=decode.read(y.getBuffer(),img.getWidth(),img.getHeight(),y.getRowStride(),y.getPixelStride());
                if (value!=null && stamp==generation) {
                    resultPending=true;
                    decode.resetCadence();
                    ScanRoutes.Route found=ScanRoutes.classify(value);
                    final long decodeUs=(SystemClock.elapsedRealtimeNanos()-decodeStart)/1000;
                    final String decodePath=decode.path();
                    final long qrMs=SystemClock.elapsedRealtime()-firstFrame;
                    final boolean initial = !startupReported;
                    startupReported = true;
                    ui.post(() -> {
                        if (stamp == generation && resumed && sheetOpen) { resultPending=false; return; }
                        if (stamp == generation && resumed) {
                            if (initial) android.util.Log.d("HyperScanPerf", "qrFromAnalysisMs=" + qrMs
                                    + " successfulDecodeUs=" + decodeUs + " path=" + decodePath);
                            show(found);
                        }
                    });
                }
            } catch (IllegalStateException ignored) { /* camera reader was just closed */ }
        }
    }

    private void launchGoogleScan() {
        if (!resumed || googleRunning || route!=null) return;
        if (!GoogleScan.servicesAvailable(this)) {
            Toast.makeText(this,R.string.google_unavailable,Toast.LENGTH_LONG).show();
            return;
        }
        googleRunning=true;
        googleTapAt=SystemClock.elapsedRealtime();
        stopCamera();
        pendingGoogle=() -> GoogleScan.start(this,(value,failed)->finishGoogle(value,
                failed ? R.string.google_failed : 0));
        Runnable waiting=pendingGoogle;
        startGoogleWhenIdle();
        ui.postDelayed(() -> {
            if (pendingGoogle==waiting) finishGoogle(null,R.string.google_failed);
        },3000);
    }

    private void startGoogleWhenIdle() {
        if (!resumed || cameraConnections!=0 || pendingGoogle==null) return;
        Runnable start=pendingGoogle;
        pendingGoogle=null;
        start.run();
    }

    private void finishGoogle(String value,int message) {
        pendingGoogle=null;
        googleRunning=false;
        if (isDestroyed() || isFinishing()) return;
        if (value!=null && !value.isEmpty()) {
            android.util.Log.d("HyperScanPerf", "googleTapToResultMs="+(SystemClock.elapsedRealtime()-googleTapAt));
            show(ScanRoutes.classify(value));
            return;
        }
        if (message!=0) Toast.makeText(this,message,Toast.LENGTH_LONG).show();
        maybeStart();
        if (checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED) {
            hint.setText(R.string.permit);
            statusCaption.setVisibility(View.GONE);
            hint.setOnClickListener(v -> permitCamera());
        }
    }

    private void show(ScanRoutes.Route result) {
        route=result;
        selectedWebUrl=null;
        cleanButton.setVisibility(View.GONE);
        action.setVisibility(View.VISIBLE);
        resultDetail.setVisibility(View.VISIBLE);
        resultDetail.setTextColor(MUTED);
        resultType.setTextColor(ACCENT);
        resultIcon.setColorFilter(ACCENT);
        int icon=R.drawable.ic_text;
        switch (result.kind()) {
            case FIDO -> {
                icon=R.drawable.ic_key;
                resultType.setText(R.string.kind_passkey);
                output.setText(R.string.passkey);
                resultDetail.setText(R.string.passkey_explain);
                action.setText(R.string.open_passkey);
            }
            case INVALID_FIDO -> {
                icon=R.drawable.ic_key;
                resultIcon.setColorFilter(WARN);
                resultType.setText(R.string.kind_passkey);
                resultType.setTextColor(WARN);
                output.setText(R.string.passkey_unknown);
                resultDetail.setText(R.string.invalid_passkey);
                action.setVisibility(View.GONE);
            }
            case WEB -> {
                icon=R.drawable.ic_link;
                resultType.setText(R.string.kind_web);
                output.setText(result.label());
                var cleaned=LinkCleanActivity.clean(this,result.target());
                boolean auto=cleaned.changed()&&LinkCleanActivity.prefs(this).getBoolean(LinkCleanActivity.AUTO,false);
                selectedWebUrl=auto?cleaned.cleaned():result.target();
                resultDetail.setText(auto?R.string.clean_applied:R.string.web_explain);
                if(cleaned.changed()) cleanButton.setVisibility(View.VISIBLE);
                action.setText(R.string.open_link);
            }
            case TEXT -> {
                resultType.setText(R.string.kind_text);
                output.setText(result.label().isEmpty()?getString(R.string.no_text):result.label());
                resultDetail.setVisibility(View.GONE);
                action.setText(R.string.view_text);
                if(result.label().isEmpty())action.setVisibility(View.GONE);
            }
        }
        copyButton.setVisibility(result.copyValue().isEmpty()?View.GONE:View.VISIBLE);
        resultIcon.setImageResource(icon);
        hint.setVisibility(View.GONE);
        scannerActions.setVisibility(View.GONE);
        resultCard.setVisibility(View.VISIBLE);
        finder.result(true);
    }
    private void resetScan() {
        route=null;selectedWebUrl=null;resultPending=false; output.setText("");resultDetail.setText("");
        resultCard.setVisibility(View.GONE);
        scannerActions.setVisibility(View.VISIBLE);
        hint.setVisibility(View.VISIBLE);
        finder.result(false);
        if(camera!=null&&session!=null){
            hint.setText(R.string.align);
            statusCaption.setVisibility(View.VISIBLE);
        }
        else maybeStart();
    }
    private void resultError(int message) {
        resultDetail.setText(message);
        resultDetail.setTextColor(WARN);
        resultDetail.setVisibility(View.VISIBLE);
    }
    private void openResult() {
        if (route==null || route.target().isEmpty()) return;
        Intent view = new Intent(Intent.ACTION_VIEW, Uri.parse(route.kind()==ScanRoutes.Kind.WEB?selectedWebUrl:route.target()));
        if (route.kind()==ScanRoutes.Kind.WEB) view.addCategory(Intent.CATEGORY_BROWSABLE);
        try {
            Intent launch=view;
            if (route.kind()==ScanRoutes.Kind.FIDO) {
                if (view.resolveActivity(getPackageManager())==null) {
                    resultError(R.string.no_auth);
                    return;
                }
                launch=Intent.createChooser(view,getString(R.string.auth_chooser));
            }
            startActivity(launch);
            resetScan();
        } catch (ActivityNotFoundException | SecurityException e) {
            resultError(route.kind()==ScanRoutes.Kind.FIDO ? R.string.no_auth : R.string.no_browser);
        }
    }
    private void requestTile() {
        if (Build.VERSION.SDK_INT < 33) { tileNotice(R.string.tile_manual); return; }
        StatusBarManager manager = getSystemService(StatusBarManager.class);
        if (manager==null) { tileNotice(R.string.tile_manual); return; }
        try {
            manager.requestAddTileService(new ComponentName(this,ScanTile.class), GoogleScan.availableBuild() ? "HyperScan Google Preview" : "HyperScan",
                    Icon.createWithResource(this,R.drawable.ic_scan), getMainExecutor(),
                    result -> tileNotice(result==StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ||
                            result==StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED
                            ? R.string.tile_added : R.string.tile_manual));
        } catch (IllegalArgumentException | IllegalStateException | SecurityException e) { tileNotice(R.string.tile_manual); }
    }
    private void tileNotice(int message) {
        Toast.makeText(this,message,Toast.LENGTH_LONG).show();
    }

}
