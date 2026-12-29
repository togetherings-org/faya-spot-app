package spot.faya.app;

import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The name to suggest for a file from the box. Android's own guess (URLUtil.guessFileName) misses names with accents,
 * and answers with two names, which Nextcloud sends. No Android in here.
 */
final class FileNames {

    private static final int LONGEST = 120;
    private static final Pattern ENCODED =
            Pattern.compile("filename\\*\\s*=\\s*UTF-8'[^']*'([^;\\s]+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern QUOTED =
            Pattern.compile("filename\\s*=\\s*\"((?:[^\"\\\\]|\\\\.)*)\"", Pattern.CASE_INSENSITIVE);
    private static final Pattern PLAIN = Pattern.compile("filename\\s*=\\s*([^;\"]+)", Pattern.CASE_INSENSITIVE);

    private FileNames() {}

    /**
     * @param given the name the page gave, or null
     * @param disposition the answer's Content-Disposition, or null
     * @param path the address's path, still encoded, or null
     * @return a name without folders, or null when there's none to be had
     */
    static String choose(String given, String disposition, String path) {
        String name = tidy(given);
        if (name == null) {
            name = tidy(fromDisposition(disposition));
        }
        if (name == null && path != null) {
            name = tidy(decode(path.substring(path.lastIndexOf('/') + 1)));
        }
        return name;
    }

    private static String fromDisposition(String disposition) {
        if (disposition == null) {
            return null;
        }
        Matcher encoded = ENCODED.matcher(disposition);
        if (encoded.find()) {
            return decode(encoded.group(1));
        }
        Matcher quoted = QUOTED.matcher(disposition);
        if (quoted.find()) {
            return quoted.group(1).replaceAll("\\\\(.)", "$1");
        }
        Matcher plain = PLAIN.matcher(disposition);
        return plain.find() ? plain.group(1) : null;
    }

    /** %20 and the like. A plus sign stays one: it only means a space in a form's answers. */
    private static String decode(String text) {
        try {
            return URLDecoder.decode(text.replace("+", "%2B"), "UTF-8");
        } catch (IllegalArgumentException | UnsupportedEncodingException e) {
            return text;
        }
    }

    /** Only the last part of a path, and none of the characters that phones don't allow in names. */
    private static String tidy(String name) {
        if (name == null) {
            return null;
        }
        String last = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
        String clean = last.replaceAll("[\\p{Cntrl}:*?\"<>|]", "_").trim().replaceAll("^\\.+", "");
        if (clean.isEmpty()) {
            return null;
        }
        if (clean.length() > LONGEST) {
            int dot = clean.lastIndexOf('.');
            String ending = dot > 0 && clean.length() - dot <= 10 ? clean.substring(dot) : "";
            clean = clean.substring(0, LONGEST - ending.length()) + ending;
        }
        return clean;
    }
}
