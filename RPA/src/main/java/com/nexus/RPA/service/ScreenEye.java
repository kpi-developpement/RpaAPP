package com.nexus.RPA.service;

import com.nexus.RPA.service.ImageMatcher.Grey;
import com.nexus.RPA.service.ImageMatcher.Match;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Base64;
import java.util.function.BooleanSupplier;

/**
 * Lets the robot look at the screen: remembers what surrounds a click, then waits until
 * it is displayed. Pictures are kept small so they hold as little client data as possible.
 *
 * Stored form: "dx,dy,base64 png", where (dx, dy) is the click inside the picture.
 */
@Component
public class ScreenEye {

    static final int WIDTH = 160, HEIGHT = 64;
    private static final int VIEW_WIDTH = 480, VIEW_HEIGHT = 240;
    private static final int KEPT_FAILURES = 10;

    private Robot robot;

    public ScreenEye() {
        try {
            if (!GraphicsEnvironment.isHeadless()) robot = new Robot();
        } catch (Exception e) {
            System.err.println("Screen capture is not available: " + e.getMessage());
        }
    }

    private static Rectangle allScreens() {
        Rectangle all = new Rectangle();
        for (GraphicsDevice d : GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices()) {
            all = all.union(d.getDefaultConfiguration().getBounds());
        }
        return all;
    }

    /** @return the picture around a point, or null when there is nothing recognisable there */
    public String remember(int x, int y) {
        if (robot == null) return null;
        try {
            Rectangle area = new Rectangle(x - WIDTH / 2, y - HEIGHT / 2, WIDTH, HEIGHT);
            Rectangle screen = allScreens();
            area.x = Math.max(screen.x, Math.min(area.x, screen.x + screen.width - WIDTH));
            area.y = Math.max(screen.y, Math.min(area.y, screen.y + screen.height - HEIGHT));
            BufferedImage shot = robot.createScreenCapture(area);
            if (ImageMatcher.contrast(Grey.of(shot)) < ImageMatcher.MIN_CONTRAST) return null;
            ByteArrayOutputStream png = new ByteArrayOutputStream();
            ImageIO.write(shot, "png", png);
            return (x - area.x) + "," + (y - area.y) + "," + Base64.getEncoder().encodeToString(png.toByteArray());
        } catch (Exception e) {
            System.err.println("[-] Could not capture the click area: " + e.getMessage());
            return null;
        }
    }

    /** A wider look around a point, for a person to check. Never stored. */
    public String view(int x, int y) {
        if (robot == null) return null;
        try {
            Rectangle area = new Rectangle(x - VIEW_WIDTH / 2, y - VIEW_HEIGHT / 2, VIEW_WIDTH, VIEW_HEIGHT).intersection(allScreens());
            if (area.isEmpty()) return null;
            ByteArrayOutputStream jpg = new ByteArrayOutputStream();
            ImageIO.write(robot.createScreenCapture(area), "jpg", jpg);
            return (x - area.x) + "," + (y - area.y) + "," + Base64.getEncoder().encodeToString(jpg.toByteArray());
        } catch (Exception e) {
            return null;
        }
    }

    /** Is the picture anywhere on the screen now? */
    public boolean isDisplayed(String image, int x, int y) {
        if (robot == null) return false;
        Picture p = Picture.parse(image);
        Rectangle screen = allScreens();
        return ImageMatcher.find(Grey.of(robot.createScreenCapture(screen)), p.pixels, x - p.dx - screen.x, y - p.dy - screen.y) != null;
    }

    /** Same, with the mouse already over the target as it will be during a run. */
    public String rememberUnderMouse(int x, int y) {
        if (robot == null) return null;
        robot.mouseMove(x, y);
        robot.delay(250);
        return remember(x, y);
    }

    /** Does this place still look like the picture? */
    public boolean looksLike(String image, int x, int y) {
        if (robot == null) return false;
        Picture p = Picture.parse(image);
        Rectangle screen = allScreens();
        Grey now = Grey.of(robot.createScreenCapture(screen));
        return ImageMatcher.findNear(now, p.pixels, x - p.dx - screen.x, y - p.dy - screen.y) != null;
    }

    /**
     * Waits until the picture is displayed and has stopped moving.
     *
     * @return where to click, or null when it did not show up in time or the run was stopped
     */
    public Point waitFor(String image, int x, int y, double seconds, BooleanSupplier keepGoing) {
        if (robot == null) return null;
        Picture p = Picture.parse(image);
        Rectangle screen = allScreens();
        robot.mouseMove(x, y); // buttons change under the mouse, as they did when the picture was taken
        long deadline = System.nanoTime() + (long) (seconds * 1e9);
        Match previous = null;
        do {
            if (!keepGoing.getAsBoolean()) return null;
            Grey now = Grey.of(robot.createScreenCapture(screen));
            Match m = ImageMatcher.find(now, p.pixels, x - p.dx - screen.x, y - p.dy - screen.y);
            if (m != null && previous != null && Math.abs(m.x() - previous.x()) <= 1 && Math.abs(m.y() - previous.y()) <= 1) {
                return new Point(m.x() + p.dx + screen.x, m.y() + p.dy + screen.y);
            }
            previous = m;
            robot.delay(m != null ? 150 : 250);
        } while (System.nanoTime() < deadline);
        return null;
    }

    /** Keeps the screen as it was when a run stopped. Stays on this PC. */
    public String saveFailure() {
        if (robot == null) return null;
        try {
            File dir = new File(System.getProperty("user.home"), "Nexus_Errors");
            dir.mkdirs();
            String name = "stop_" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")) + ".png";
            File file = new File(dir, name);
            ImageIO.write(robot.createScreenCapture(allScreens()), "png", file);
            File[] old = dir.listFiles((d, n) -> n.matches("stop_[0-9_-]+\\.png"));
            if (old != null) {
                Arrays.sort(old);
                for (int i = 0; i < old.length - KEPT_FAILURES; i++) old[i].delete();
            }
            return file.getAbsolutePath();
        } catch (Exception e) {
            return null;
        }
    }

    private record Picture(int dx, int dy, Grey pixels) {
        static Picture parse(String stored) {
            try {
                String[] parts = stored.split(",", 3);
                BufferedImage img = ImageIO.read(new ByteArrayInputStream(Base64.getDecoder().decode(parts[2])));
                return new Picture(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Grey.of(img));
            } catch (Exception e) {
                throw new IllegalStateException("its picture is damaged, pick it again with Sniper");
            }
        }
    }
}
