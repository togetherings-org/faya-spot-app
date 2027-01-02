package spot.faya.app;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** What the app knows about a Faya Spot: its addresses, and how to tell that something is one. No Android in here. */
final class Box {

    /**
     * The addresses to try, best first. faya.spot is the box's own name, which only the box's Wi-Fi answers with the
     * box. The number is for phones that look names up somewhere else. faya.local is for a box that is plugged in to
     * a home or school network.
     */
    static final List<String> ADDRESSES =
            Collections.unmodifiableList(Arrays.asList("faya.spot", "10.10.10.10", "faya.local"));

    /** Every name a box answers to. Keep it the same as res/xml/network_security_config.xml. */
    static final List<String> HOSTS = Collections.unmodifiableList(
            Arrays.asList("faya.spot", "www.faya.spot", "box.lan", "faya.local", "10.10.10.10"));

    /** IIAB's menu, which every box has. The public page at faya.spot looks for a box the same way. */
    static final String CHECK_PATH = "/home/menu.json";

    /**
     * The app's privacy policy, which is online and not on the box. It starts with http:// like every link to faya.spot:
     * a browser that remembered https:// for that name couldn't open a box (faya-spot's docs/help-page.md).
     */
    static final String PRIVACY_POLICY = "http://faya.spot/site/app/privacy/";

    /** A box's name on someone's own network, such as a school's. */
    private static final String LOCAL_NAME = "faya.local";

    private static final String CHECK_WORD = "menu_items";

    private Box() {}

    static String homePage(String address) {
        return "http://" + address + "/home/";
    }

    /**
     * Whether a browser that uses the box's Wi-Fi would get the box, and not the internet, for faya.spot. A box that
     * only answers to faya.local is plugged in to someone's own network, where faya.spot is the public site.
     */
    static boolean hidesPublicSite(String address) {
        return address != null && !address.equals(LOCAL_NAME);
    }

    static String checkPage(String address) {
        return "http://" + address + CHECK_PATH;
    }

    /** A page that isn't a box's (a hotel's sign-in page, the public faya.spot) has no menu, or answers differently. */
    static boolean isMenu(int status, String body) {
        return status == 200 && body != null && body.contains(CHECK_WORD);
    }

    /** Whether a link stays in the app. Any port is the box's: Kolibri's lessons come from one of their own. */
    static boolean isBoxPage(String scheme, String host) {
        return "http".equalsIgnoreCase(scheme) && host != null && HOSTS.contains(host.toLowerCase(Locale.ROOT));
    }

    /** Links the app hands to the phone: web pages on the internet, email addresses, and phone numbers. */
    static boolean isOutsideLink(String scheme) {
        if (scheme == null) {
            return false;
        }
        switch (scheme.toLowerCase(Locale.ROOT)) {
            case "http":
            case "https":
            case "mailto":
            case "tel":
                return true;
            default:
                return false;
        }
    }
}
