package spot.faya.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.w3c.dom.NodeList;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

import javax.xml.parsers.DocumentBuilderFactory;

public class BoxTest {

    @Test
    public void aMenuIsABoxs() {
        assertTrue(Box.isMenu(200, "{\"menu_items_1\": [\"en-kolibri\"]}"));
        assertFalse(Box.isMenu(404, "{\"menu_items_1\": []}"));
        assertFalse("the public page at faya.spot", Box.isMenu(200, "<!DOCTYPE html><html lang=\"en\">"));
        assertFalse(Box.isMenu(200, null));
    }

    @Test
    public void pagesOnTheBoxStayInTheApp() {
        assertTrue(Box.isBoxPage("http", "faya.spot"));
        assertTrue(Box.isBoxPage("HTTP", "Faya.Spot"));
        assertTrue(Box.isBoxPage("http", "10.10.10.10"));
        assertTrue(Box.isBoxPage("http", "faya.local"));
    }

    @Test
    public void everythingElseLeavesTheApp() {
        assertFalse("the box has no HTTPS", Box.isBoxPage("https", "faya.spot"));
        assertFalse(Box.isBoxPage("http", "faya.games"));
        assertFalse(Box.isBoxPage("http", "faya.spot.example.com"));
        assertFalse(Box.isBoxPage("http", "notfaya.spot"));
        assertFalse(Box.isBoxPage("http", null));
        assertFalse(Box.isBoxPage(null, "faya.spot"));
        assertFalse(Box.isBoxPage("file", "faya.spot"));
    }

    @Test
    public void onlyKnownKindsOfLinksAreHandedOver() {
        assertTrue(Box.isOutsideLink("https"));
        assertTrue(Box.isOutsideLink("mailto"));
        assertFalse("handled by itself, and never inside another one", Box.isOutsideLink("intent"));
        assertFalse(Box.isOutsideLink("file"));
        assertFalse(Box.isOutsideLink("content"));
        assertFalse(Box.isOutsideLink("javascript"));
        assertFalse(Box.isOutsideLink(null));
    }

    @Test
    public void onABoxsWifiThePolicyIsOutOfReach() {
        assertTrue(Box.hidesPublicSite("faya.spot"));
        assertTrue(Box.hidesPublicSite("10.10.10.10"));
        assertFalse("on someone's own network, faya.spot is the public site", Box.hidesPublicSite("faya.local"));
        assertFalse(Box.hidesPublicSite(null));
    }

    @Test
    public void everyAddressItTriesIsABoxs() {
        assertTrue(Box.HOSTS.containsAll(Box.ADDRESSES));
    }

    /** Android refuses plain HTTP for any name that isn't in the settings file. */
    @Test
    public void plainHttpIsAllowedForTheSameNames() throws Exception {
        NodeList domains = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(new File("src/main/res/xml/network_security_config.xml")).getElementsByTagName("domain");
        List<String> names = new ArrayList<>();
        for (int i = 0; i < domains.getLength(); i++) {
            names.add(domains.item(i).getTextContent().trim());
        }
        assertEquals(new TreeSet<>(Box.HOSTS), new TreeSet<>(names));
    }
}
