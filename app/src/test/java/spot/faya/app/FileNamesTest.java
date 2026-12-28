package spot.faya.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class FileNamesTest {

    @Test
    public void thePagesOwnNameComesFirst() {
        assertEquals("joined.pdf", FileNames.choose("joined.pdf", "attachment; filename=\"other.pdf\"", "/a/b.pdf"));
    }

    @Test
    public void readsTheAnswersName() {
        assertEquals("My book.epub", FileNames.choose(null, "attachment; filename=\"My book.epub\"", "/download/5"));
        assertEquals("book.epub", FileNames.choose(null, "attachment; filename=book.epub; size=5", "/x"));
        assertEquals("say \"hi\".txt".replace('"', '_'),
                FileNames.choose(null, "attachment; filename=\"say \\\"hi\\\".txt\"", "/x"));
    }

    @Test
    public void namesWithAccentsComeWhole() {
        // Nextcloud sends both.
        assertEquals("leçon 1.pdf", FileNames.choose(null,
                "attachment; filename*=UTF-8''le%C3%A7on%201.pdf; filename=\"lecon 1.pdf\"", "/x"));
    }

    @Test
    public void otherwiseTheAddressHasIt() {
        assertEquals("maths+1 b.pdf", FileNames.choose("", null, "/files/maths+1%20b.pdf"));
        assertEquals("100%.pdf", FileNames.choose(null, null, "/files/100%.pdf"));
        assertNull(FileNames.choose(null, null, "/files/"));
        assertNull(FileNames.choose(null, "inline", null));
    }

    @Test
    public void namesCantPointSomewhereElse() {
        assertEquals("passwd", FileNames.choose("../../etc/passwd", null, null));
        assertEquals("b.txt", FileNames.choose("C:\\a\\b.txt", null, null));
        assertEquals("hidden", FileNames.choose(".hidden", null, null));
        assertNull(FileNames.choose("..", null, null));
        assertEquals("a_b.txt", FileNames.choose("a\nb.txt", null, null));
    }

    @Test
    public void longNamesKeepTheirEnding() {
        StringBuilder name = new StringBuilder();
        for (int i = 0; i < 40; i++) {
            name.append("long name ");
        }
        String kept = FileNames.choose(name + ".pdf", null, null);
        assertEquals(120, kept.length());
        assertTrue(kept.endsWith(".pdf"));
    }
}
