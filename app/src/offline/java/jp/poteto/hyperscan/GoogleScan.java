package jp.poteto.hyperscan;

import android.app.Activity;

final class GoogleScan {
    interface Result { void done(String value,boolean failed); }
    static boolean availableBuild() { return false; }
    static boolean servicesAvailable(Activity activity) { return false; }
    static void start(Activity activity,Result result) { result.done(null,true); }
}
