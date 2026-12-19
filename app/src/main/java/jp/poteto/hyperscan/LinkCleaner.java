package jp.poteto.hyperscan;

import java.net.URI;
import java.net.URLDecoder;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;

/** Pure, local edits only. Unknown or sensitive-looking routes stay untouched. */
final class LinkCleaner {
    record Result(String original, String cleaned, int removed) {
        boolean changed() { return removed > 0; }
    }
    private static final Set<String> AMAZON=Set.of(
            "amazon.co.jp","www.amazon.co.jp","amazon.com","www.amazon.com");
    private static final Set<String> SHORT=Set.of("amzn.to","a.co","bit.ly","t.co","tinyurl.com","lnkd.in",
            "a8.net","link.a8.net","af.moshimo.com","hb.afl.rakuten.co.jp");
    private static final Set<String> EXTRA_TRACKERS=Set.of("gclid","dclid","fbclid","msclkid");
    private static final Set<String> GUARDED=Set.of("signature","sig","token","access_token","refresh_token",
            "id_token","auth_token","auth","session","sessionid","session_id","code","state","nonce","hmac",
            "hash","checksum","policy","key","key-pair-id","expires","expiration","jwt","otp","password",
            "redirect","redirect_uri","return_url","return_to","callback","samlrequest","samlresponse");
    private static final Set<String> GUARDED_PATH=Set.of("login","log-in","signin","sign-in","oauth","oauth2",
            "authorize","auth","sso","saml","checkout","payment","payments","pay","reset","unsubscribe",
            "invoice","verify","magic-link","password","register","registeraccount");

    static Result clean(String original,boolean trackers,boolean affiliate) {
        Result same=new Result(original,original,0);
        if(original==null || original.length()>8192 || (!trackers&&!affiliate))return same;
        try {
            URI u=new URI(original);
            String scheme=u.getScheme(),host=u.getHost(),query=u.getRawQuery();
            if(scheme==null || (!scheme.equalsIgnoreCase("https") && !scheme.equalsIgnoreCase("http"))
                    || host==null || u.getRawUserInfo()!=null || query==null || query.isEmpty()
                    || query.indexOf(';')>=0 || (u.getPort()!=-1 && u.getPort()!=443 && u.getPort()!=80))return same;
            host=host.toLowerCase(Locale.ROOT);
            if(!host.contains(".") || host.endsWith(".") || host.endsWith(".localhost") || host.endsWith(".local")
                    || host.endsWith(".internal") || host.matches("[0-9.]+") || SHORT.contains(host)
                    || host.endsWith(".a8.net") || host.endsWith(".moshimo.com") || host.endsWith(".afl.rakuten.co.jp"))return same;
            String path=u.getPath().toLowerCase(Locale.ROOT);
            for(String segment:path.split("/")) if(GUARDED_PATH.contains(segment))return same;
            String fragment=u.getRawFragment();
            if(fragment!=null && (fragment.indexOf('=')>=0 || fragment.startsWith("/")))return same;

            // Query order, escaping and untouched parameters are preserved byte-for-byte.
            String[] parts=query.split("&",-1);
            String[] keys=new String[parts.length];
            for(int i=0;i<parts.length;i++) {
                String part=parts[i];
                if(part.isEmpty())return same; // Ambiguous separator conventions.
                int equal=part.indexOf('=');
                String key=URLDecoder.decode(equal<0?part:part.substring(0,equal), StandardCharsets.UTF_8).toLowerCase(Locale.ROOT);
                if(key.isEmpty() || GUARDED.contains(key) || key.startsWith("x-amz-") || key.startsWith("x-goog-")
                        || key.contains("signature") || key.endsWith("_token") || key.endsWith("-token"))return same;
                keys[i]=key;
            }
            boolean amazon=AMAZON.contains(host) && (path.startsWith("/dp/") || path.startsWith("/gp/product/")
                    || path.contains("/dp/") || path.equals("/s") || path.equals("/s/"));
            boolean instagram=host.equals("instagram.com") || host.equals("www.instagram.com");
            int removed=0;
            StringBuilder kept=new StringBuilder(query.length());
            for(int i=0;i<parts.length;i++) {
                String k=keys[i];
                if((trackers&&(k.startsWith("utm_")||EXTRA_TRACKERS.contains(k)||(instagram&&k.equals("igsh"))))
                        || (affiliate&&amazon&&(k.equals("tag")||k.equals("linkcode")))) {
                    removed++;
                } else {
                    if(kept.length()>0)kept.append('&');
                    kept.append(parts[i]);
                }
            }
            if(removed==0)return same;
            int sep=original.indexOf('?');
            int hash=original.indexOf('#',sep);
            String rebuilt=original.substring(0,sep)+(kept.length()==0?"":"?"+kept)
                    +(hash<0?"":original.substring(hash));
            return new Result(original,rebuilt,removed);
        } catch (URISyntaxException | IllegalArgumentException ignored) { return same; }
    }
}
