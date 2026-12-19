package jp.poteto.hyperscan;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.PersistableBundle;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public final class LinkCleanActivity extends Activity {
    private static final int SURFACE=0xff1b211e, LINE=0xff414b45, ACCENT=0xffdcf7a6, TEXT=0xfff5f6f1, MUTED=0xffb9c3ba;
    static final String TRACKING="remove_tracking", AFFILIATE="remove_affiliate", AUTO="auto_clean_qr";
    static final String REVIEW="jp.poteto.hyperscan.REVIEW_LINK";
    static SharedPreferences prefs(Context c) {return c.getSharedPreferences("url-cleaner",MODE_PRIVATE);}
    static LinkCleaner.Result clean(Context c,String raw) {
        var settings=prefs(c);
        return LinkCleaner.clean(raw,settings.getBoolean(TRACKING,true),settings.getBoolean(AFFILIATE,true));
    }
    static void review(Activity a,String raw) {
        a.startActivity(new Intent(a,LinkCleanActivity.class).setAction(REVIEW).putExtra(Intent.EXTRA_TEXT,raw));
    }
    @Override protected void attachBaseContext(Context base) {
        if (Build.VERSION.SDK_INT < 33) {
            String tag=base.getSharedPreferences("ui",MODE_PRIVATE).getString("language","");
            if (tag.equals("ja") || tag.equals("en")) {
                var config=new android.content.res.Configuration(base.getResources().getConfiguration());
                config.setLocale(java.util.Locale.forLanguageTag(tag));
                base=base.createConfigurationContext(config);
            }
        }
        super.attachBaseContext(base);
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        ScrollView scroll=new ScrollView(this);
        scroll.setFillViewport(true);scroll.setBackgroundColor(0xff101311);
        LinearLayout box=new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20),dp(19),dp(20),dp(20));
        box.setOnApplyWindowInsetsListener((v,wi)->{
            Insets safe=wi.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            v.setPadding(dp(20)+safe.left,dp(19)+safe.top,dp(20)+safe.right,dp(20)+safe.bottom);
            return wi;
        });
        scroll.addView(box,new ScrollView.LayoutParams(-1,-2));
        title(box,getString(R.string.clean_title),25,TEXT,true);
        title(box,getString(R.string.clean_offline),14,MUTED,false);
        String link=oneUrl(getIntent());
        if(link==null) {
            title(box,getString(R.string.clean_single_link),17,TEXT,false);
        } else {
            var result=clean(this,link);
            if(result.changed()) {
                card(box,R.string.clean_result,result.cleaned(),R.string.copy_clean,true);
                card(box,R.string.clean_original,link,R.string.copy_original,false);
            } else {
                title(box,getString(R.string.clean_unchanged),15,MUTED,false);
                card(box,R.string.clean_original,link,R.string.copy_original,true);
            }
        }
        addButton(box,R.string.close,false,this::finish);
        setContentView(scroll);
    }
    private static String oneUrl(Intent intent) {
        if(intent==null)return null;
        String action=intent.getAction();
        if(!REVIEW.equals(action) && !(Intent.ACTION_SEND.equals(action) && "text/plain".equals(intent.getType())))return null;
        try {
            CharSequence share=intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
            if (share==null || share.length()>8192)return null;
            String s=share.toString().trim();
            return ScanRoutes.classify(s).kind()==ScanRoutes.Kind.WEB?s:null;
        } catch (RuntimeException invalidIntent) {return null;}
    }
    private void card(LinearLayout parent,int label,String url,int copyAction,boolean primary) {
        LinearLayout c=new LinearLayout(this);c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(14),dp(13),dp(14),dp(12));c.setBackground(surface(SURFACE,23,LINE));
        var p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(12);parent.addView(c,p);
        title(c,getString(label),14,ACCENT,true);
        TextView value=title(c,url,15,TEXT,false);
        value.setTextDirection(android.view.View.TEXT_DIRECTION_LTR);
        value.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
        addButton(c,copyAction,primary,()->copy(this,url));
    }
    static void copy(Activity a,String value) {
        if(value==null || value.isEmpty())return;
        var clipboard=a.getSystemService(ClipboardManager.class);
        if(clipboard==null)return;
        ClipData clip=ClipData.newPlainText(a.getString(R.string.detected),value);
        if(Build.VERSION.SDK_INT>=33){
            PersistableBundle meta=new PersistableBundle();
            meta.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE,true);
            clip.getDescription().setExtras(meta);
        }
        clipboard.setPrimaryClip(clip);
        if(Build.VERSION.SDK_INT<33)Toast.makeText(a,R.string.copied,Toast.LENGTH_SHORT).show();
    }
    private TextView title(LinearLayout parent,String label,int size,int color,boolean heading) {
        TextView t=new TextView(this);t.setText(label);t.setTextSize(size);t.setTextColor(color);
        t.setPadding(0,dp(4),0,dp(4));t.setAccessibilityHeading(heading);
        if(heading)t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        parent.addView(t,new LinearLayout.LayoutParams(-1,-2));return t;
    }
    private void addButton(LinearLayout parent,int label,boolean primary,Runnable action) {
        Button b=new Button(this);b.setText(label);b.setAllCaps(false);b.setMinHeight(dp(48));
        b.setTextColor(primary?0xff1b2a10:TEXT);
        b.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x55afc78e),
                surface(primary?ACCENT:0xff28342b,17,primary?ACCENT:LINE),null));
        var p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(8);parent.addView(b,p);b.setOnClickListener(v->action.run());
    }
    private GradientDrawable surface(int color,int radius,int stroke) {
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));d.setStroke(dp(1),stroke);return d;
    }
    private int dp(int x){return Math.round(x*getResources().getDisplayMetrics().density);}
}
