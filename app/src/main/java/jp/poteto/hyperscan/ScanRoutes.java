package jp.poteto.hyperscan;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.regex.Pattern;

final class ScanRoutes {
    enum Kind { FIDO, INVALID_FIDO, WEB, TEXT }
    record Route(Kind kind, String target, String label) {
        String copyValue() {
            return switch (kind) {
                case WEB -> target;
                case TEXT -> label;
                case FIDO, INVALID_FIDO -> "";
            };
        }
    }
    private static final Pattern FIDO = Pattern.compile("^fido:/[0-9]{1,2048}$", Pattern.CASE_INSENSITIVE);
    static Route classify(String value) {
        String clean = value == null ? "" : value.trim();
        if (clean.regionMatches(true, 0, "fido:", 0, 5)) {
            return FIDO.matcher(clean).matches()
                    ? new Route(Kind.FIDO, "fido:" + clean.substring(5), "")
                    : new Route(Kind.INVALID_FIDO, "", "");
        }
        try {
            URI u = new URI(clean);
            String scheme = u.getScheme();
            if (scheme != null) {
                String lower = scheme.toLowerCase(Locale.ROOT);
                if ((lower.equals("http") || lower.equals("https")) && u.getHost() != null
                        && u.getRawUserInfo() == null && clean.length() <= 8192) {
                    return new Route(Kind.WEB, lower + clean.substring(scheme.length()), u.getHost());
                }
            }
        } catch (URISyntaxException ignored) {}
        return new Route(Kind.TEXT, "", clean);
    }
}
