package jp.poteto.hyperscan;

/** Millisecond diagnostics only. The clock is SystemClock.elapsedRealtime on Android. */
final class StartupTrace {
    private final long resumeAt, prepAt, tileAt;
    volatile long requestAt = -1, openedAt = -1, configureAt = -1, configuredAt = -1;

    StartupTrace(long resumeAt,long prepAt,long tileAt){
        this.resumeAt=resumeAt; this.prepAt=prepAt; this.tileAt=freshTap(tileAt,prepAt);
    }
    static long freshTap(long tileAt,long now) { return tileAt>=0&&tileAt<=now&&now-tileAt<=20_000?tileAt:-1; }

    private static long delta(long start,long end) { return start>=0&&start<=end?end-start:-1; }

    String firstAnalysis(long now){
        String tap=tileAt<0?"":" tileToAnalysisMs="+delta(tileAt,now);
        return "resumeToAnalysisMs="+delta(resumeAt,now)
                +" preOpenMs="+delta(prepAt,requestAt)
                +" cameraOpenMs="+delta(requestAt,openedAt)
                +" surfaceWaitMs="+delta(openedAt,configureAt)
                +" configureMs="+delta(configureAt,configuredAt)
                +" configuredToAnalysisMs="+delta(configuredAt,now)
                +tap;
    }
}
