package jp.poteto.hyperscan;

public final class LinkCleanerSmoke {
    private static int n;
    private static void same(String raw) {check(raw,raw,true,true,0);}
    private static void clean(String raw,String expected,int count){check(raw,expected,true,true,count);}
    private static void check(String raw,String expected,boolean tracking,boolean affiliate,int count) {
        n++;
        var result=LinkCleaner.clean(raw,tracking,affiliate);
        if(!java.util.Objects.equals(result.original(),raw)||!java.util.Objects.equals(result.cleaned(),expected)
                || result.removed()!=count || result.changed()!=(count>0))throw new AssertionError("Link cleaner case "+n);
    }
    public static void main(String[] args) {
        clean("https://www.amazon.co.jp/dp/B012345678?tag=example-22&linkCode=ll1",
              "https://www.amazon.co.jp/dp/B012345678",2);
        clean("https://www.amazon.co.jp/dp/B012345678?tag=x&th=1&psc=1&tag=y#reviews",
              "https://www.amazon.co.jp/dp/B012345678?th=1&psc=1#reviews",2);
        clean("https://example.org/a?keep=%2F&UTM_Source=x&x=1&gclid=y&x=2&fbclid=z#anchor",
              "https://example.org/a?keep=%2F&x=1&x=2#anchor",3);
        clean("https://example.org/a?%75tm_source=x&item=2","https://example.org/a?item=2",1);
        clean("https://www.instagram.com/p/x?igsh=y","https://www.instagram.com/p/x",1);
        same("https://example.org/a?igsh=y");
        same("https://www.amazon.co.jp.example.org/dp/A?tag=x");
        same("https://www.amazon.co.jp/unknown?tag=x");
        same("https://www.amazon.co.jp/login?utm_source=x");
        same("https://example.org/%6Cogin?utm_source=x");
        same("https://example.org/payment?utm_source=x");
        same("https://example.org/a?utm_source=x&X-Amz-Credential=y");
        same("https://example.org/object?utm_source=x&X-Goog-Signature=z");
        same("https://example.org/a?utm_source=x&%73ig=y");
        same("https://example.org/a?utm_source=x&access_token=y");
        same("https://example.org/a?utm_source=x&redirect_uri=y");
        same("https://example.org/a?utm_source=x#access_token=y");
        same("https://example.org/a?utm_source=x&x=1;key=y");
        same("https://example.org/a?utm_source=x&&x=1");
        same("https://hb.afl.rakuten.co.jp/hgc/?utm_source=x");
        same("https://link.a8.net/a?utm_source=x");
        same("https://af.moshimo.com/af/c/click?a_id=1&utm_source=x");
        same("https://amzn.to/a?utm_source=x");
        same("https://bit.ly/a?utm_source=x");
        same("https://example.org:1234/a?utm_source=x");
        same("https://example.org@elsewhere.org/a?utm_source=x");
        same("https://127.0.0.1/a?utm_source=x");
        same("https://server.local/a?utm_source=x");
        same("FIDO:/1234");
        same("intent://thing?utm_source=x");
        same("https://e.jp/a?utm_source=%zz");
        same("https://example.org/a?utm_source=x&item="+"x".repeat(8192));
        same(null);
        check("https://amazon.co.jp/dp/A?tag=x&utm_source=y","https://amazon.co.jp/dp/A?tag=x",true,false,1);
        check("https://amazon.co.jp/dp/A?tag=x&utm_source=y","https://amazon.co.jp/dp/A?utm_source=y",false,true,1);
        check("https://amazon.co.jp/dp/A?tag=x&utm_source=y","https://amazon.co.jp/dp/A?tag=x&utm_source=y",false,false,0);
        System.out.println(n+" link cleaner cases passed (no network)");
    }
}
