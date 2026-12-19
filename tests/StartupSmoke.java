package jp.poteto.hyperscan;
public final class StartupSmoke {
    private static void expect(boolean a){if(!a)throw new AssertionError("startup trace");}
    public static void main(String... ignored){
        var t=new StartupTrace(210,225,182);
        t.requestAt=239;t.openedAt=280;t.configureAt=297;t.configuredAt=374;
        expect(t.firstAnalysis(410).equals("resumeToAnalysisMs=200 preOpenMs=14 cameraOpenMs=41 surfaceWaitMs=17 configureMs=77 configuredToAnalysisMs=36 tileToAnalysisMs=228"));
        expect(StartupTrace.freshTap(411,410)==-1);
        expect(StartupTrace.freshTap(99,20100)==-1);
        expect(StartupTrace.freshTap(100,20100)==100);
        expect(!new StartupTrace(0,0,-1).firstAnalysis(0).contains("tileToAnalysisMs"));
        System.out.println("Startup trace clock/expired tile checks passed");
    }
}
