package jp.poteto.hyperscan;

import android.app.Activity;
import com.google.android.gms.common.ConnectionResult;
import com.google.android.gms.common.GoogleApiAvailabilityLight;
import com.google.mlkit.vision.barcode.common.Barcode;
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions;
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning;

final class GoogleScan {
    interface Result { void done(String value,boolean failed); }
    static boolean availableBuild() { return true; }
    static boolean servicesAvailable(Activity activity) {
        return GoogleApiAvailabilityLight.getInstance().isGooglePlayServicesAvailable(activity)
                == ConnectionResult.SUCCESS;
    }
    static void start(Activity activity,Result result) {
        try {
            var options=new GmsBarcodeScannerOptions.Builder()
                    .setBarcodeFormats(Barcode.FORMAT_QR_CODE).enableAutoZoom().build();
            GmsBarcodeScanning.getClient(activity,options).startScan()
                    .addOnCompleteListener(activity.getMainExecutor(),task -> {
                        if (task.isSuccessful() && task.getResult()!=null) {
                            String value=task.getResult().getRawValue();
                            result.done(value,value==null || value.isEmpty());
                        } else result.done(null,!task.isCanceled());
                    });
        } catch (IllegalArgumentException | IllegalStateException | SecurityException e) {
            result.done(null,true);
        }
    }
}
