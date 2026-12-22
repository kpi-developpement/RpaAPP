package com.nexus.RPA.service;

import com.nexus.RPA.service.ImageMatcher.Grey;
import com.nexus.RPA.service.ImageMatcher.Match;
import org.junit.jupiter.api.Test;

import java.awt.*;
import java.awt.image.BufferedImage;

import static org.junit.jupiter.api.Assertions.*;

class ImageMatcherTest {

    /** A form with one labelled button per name, 90 px apart. */
    private static BufferedImage page(int left, int top, String... buttons) {
        BufferedImage img = new BufferedImage(1920, 1080, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 1920, 1080);
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
        for (int i = 0; i < buttons.length; i++) {
            int y = top + i * 90;
            g.setColor(new Color(0, 95, 180));
            g.fillRect(left, y, 110, 32);
            g.setColor(Color.WHITE);
            g.drawString(buttons[i], left + 12, y + 21);
        }
        g.dispose();
        return img;
    }

    private static Grey around(BufferedImage page, int left, int top) {
        return Grey.of(page.getSubimage(left - 25, top - 16, 160, 64));
    }

    private static void assertAt(Match m, int x, int y) {
        assertNotNull(m);
        assertEquals(x, m.x());
        assertEquals(y, m.y());
    }

    @Test
    void followsAButtonThatMoved() {
        Grey button = around(page(1000, 600, "Suivant"), 1000, 600);
        for (int[] d : new int[][]{{0, 0}, {3, -2}, {37, -75}, {-701, 311}}) {
            Grey now = Grey.of(page(1000 + d[0], 600 + d[1], "Suivant"));
            assertAt(ImageMatcher.find(now, button, 975, 584), 975 + d[0], 584 + d[1]);
        }
    }

    @Test
    void findsNothingBeforeThePageIsReady() {
        BufferedImage ready = page(1000, 600, "Suivant");
        Grey button = around(ready, 1000, 600);
        assertNull(ImageMatcher.find(Grey.of(page(0, 0)), button, 975, 584));

        // dimmed behind a loading screen: same drawing, less contrast
        Graphics2D g = ready.createGraphics();
        g.setColor(new Color(255, 255, 255, 150));
        g.fillRect(0, 0, 1920, 1080);
        assertNull(ImageMatcher.find(Grey.of(ready), button, 975, 584));
    }

    @Test
    void picksTheRightLabelThenTheNearestOfIdenticalOnes() {
        Grey download = around(page(400, 200, "Telecharger"), 400, 200);
        assertAt(ImageMatcher.find(Grey.of(page(400, 200, "Annuler", "Telecharger", "Enregistrer")), download, 375, 184), 375, 274);
        assertAt(ImageMatcher.find(Grey.of(page(400, 200, "Telecharger", "Telecharger", "Telecharger")), download, 380, 360), 375, 364);
    }

    @Test
    void aPlainAreaCannotBeRecognised() {
        assertTrue(ImageMatcher.contrast(Grey.of(page(0, 0).getSubimage(0, 0, 160, 64))) < ImageMatcher.MIN_CONTRAST);
    }

    /** Grey boxes that differ only by a small label, like the filters of a dashboard. */
    private static BufferedImage filters(int top, String... labels) {
        BufferedImage img = page(0, 0);
        Graphics2D g = img.createGraphics();
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        g.setColor(Color.BLACK);
        for (int i = 0; i < labels.length; i++) {
            int y = top + i * 58;
            g.drawRect(1088, y, 162, 48);
            g.drawRect(1092, y + 22, 154, 18);
            g.drawString(labels[i], 1140, y + 15);
            g.drawString("(Tout)", 1097, y + 36);
        }
        g.dispose();
        return img;
    }

    @Test
    void doesNotTakeAnotherBoxWhenTheRightOneIsNotDisplayed() {
        Grey groupe = Grey.of(filters(100, "Commune", "Groupe OI", "Zone").getSubimage(1090, 156, 160, 64));
        assertAt(ImageMatcher.find(Grey.of(filters(42, "Commune", "Groupe OI", "Zone")), groupe, 1090, 156), 1090, 98);
        assertNull(ImageMatcher.find(Grey.of(filters(300, "Commune", "Zone", "Date")), groupe, 1090, 156));
    }

    @Test
    void acceptsATextCaretWhereTheFieldWasExpected() {
        BufferedImage now = filters(100, "Commune", "Groupe OI", "Zone");
        Grey field = Grey.of(now.getSubimage(1090, 156, 160, 64));
        for (int y = 182; y < 196; y++) now.setRGB(1200, y, 0);
        assertAt(ImageMatcher.find(Grey.of(now), field, 1090, 156), 1090, 156);
    }
}
