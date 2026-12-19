package jp.poteto.hyperscan;

import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;
import android.os.SystemClock;
import android.service.quicksettings.TileService;

public final class ScanTile extends TileService {
    static final String TAP_TIME="jp.poteto.hyperscan.tile_tap_elapsed";
    @Override public void onClick() {
        super.onClick();
        long tap=SystemClock.elapsedRealtime();
        if (isLocked()) unlockAndRun(() -> openScanner(tap));
        else openScanner(tap);
    }
    private void openScanner(long tap) {
        Intent target = new Intent(this, ScanActivity.class)
                .putExtra(TAP_TIME,tap)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, target,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        } else startActivityAndCollapse(target);
    }
}
