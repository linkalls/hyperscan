package jp.poteto.hyperscan;

public final class ClipboardSmoke {
    private static int checks;
    private static void check(String input,String expected) {
        String actual=ScanRoutes.classify(input).copyValue();
        if(!actual.equals(expected))throw new AssertionError("Wrong clipboard action for case "+checks);
        checks++;
    }
    public static void main(String[] args) {
        check("https://example.org/one?a=1#two","https://example.org/one?a=1#two");
        check("HTTPS://example.org/path","https://example.org/path");
        check("日本語のメモ\n次の行","日本語のメモ\n次の行");
        check("WIFI:T:WPA;S:Example;P:dummy;;","WIFI:T:WPA;S:Example;P:dummy;;");
        check("FIDO:/1234","");
        check("fIdO:/1234","");
        check("  FIDO:/abc  ","");
        check("FIDO://1234","");
        check("","");
        check(null,"");
        System.out.println(checks+" clipboard policy cases passed");
    }
}
