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
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Base64;
import java.util.concurrent.CompletableFuture;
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
    /** How long the mouse stays over the target, then away from it, while the target is not recognised. */
    private static final double HOVER_SECONDS = 2.5;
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
            return pack(robot.createScreenCapture(area), x - area.x, y - area.y);
        } catch (Exception e) {
            System.err.println("[-] Could not capture the click area: " + e.getMessage());
            return null;
        }
    }

    /** A whole screen, for a person to check. Kept in memory only. */
    public record Shot(int left, int top, int width, int height, CompletableFuture<byte[]> png) {}

    /** Takes the screen that holds this point, or the mouse when there is none. */
    public Shot photograph(Integer x, Integer y) {
        if (robot == null) return null;
        try {
            Point at = x != null && y != null ? new Point(x, y) : MouseInfo.getPointerInfo().getLocation();
            Rectangle area = GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice().getDefaultConfiguration().getBounds();
            for (GraphicsDevice d : GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices()) {
                Rectangle bounds = d.getDefaultConfiguration().getBounds();
                if (bounds.contains(at)) area = bounds;
            }
            BufferedImage shot = robot.createScreenCapture(area);
            // Compressing takes longer than capturing: do not make the click wait for it
            return new Shot(area.x, area.y, shot.getWidth(), shot.getHeight(), CompletableFuture.supplyAsync(() -> toPng(shot)));
        } catch (Exception e) {
            System.err.println("[-] Could not capture the screen: " + e.getMessage());
            return null;
        }
    }

    /** Same as remember, on a screen taken earlier. */
    public String remember(Shot shot, int x, int y) {
        try {
            BufferedImage screen = ImageIO.read(new ByteArrayInputStream(shot.png().join()));
            int left = Math.max(0, Math.min(x - shot.left() - WIDTH / 2, shot.width() - WIDTH));
            int top = Math.max(0, Math.min(y - shot.top() - HEIGHT / 2, shot.height() - HEIGHT));
            return pack(screen.getSubimage(left, top, WIDTH, HEIGHT), x - shot.left() - left, y - shot.top() - top);
        } catch (Exception e) {
            System.err.println("[-] Could not use the saved screen: " + e.getMessage());
            return null;
        }
    }

    private static String pack(BufferedImage area, int dx, int dy) {
        if (ImageMatcher.contrast(Grey.of(area)) < ImageMatcher.MIN_CONTRAST) return null;
        return dx + "," + dy + "," + Base64.getEncoder().encodeToString(toPng(area));
    }

    private static byte[] toPng(BufferedImage image) {
        try {
            ByteArrayOutputStream png = new ByteArrayOutputStream();
            ImageIO.write(image, "png", png);
            return png.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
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
        // Buttons change under the mouse. A picture taken by a click shows that, one picked on a saved screen does not
        PointerInfo mouse = MouseInfo.getPointerInfo(); // null when there is no mouse
        Point away = mouse != null ? mouse.getLocation() : new Point(x, y);
        if (away.distance(x, y) < WIDTH) away = new Point(x > screen.x + screen.width / 2 ? x - 2 * WIDTH : x + 2 * WIDTH, y);
        robot.mouseMove(x, y);
        boolean over = true;
        long start = System.nanoTime(), deadline = start + (long) (seconds * 1e9);
        Match previous = null;
        do {
            if (!keepGoing.getAsBoolean()) return null;
            Grey now = Grey.of(robot.createScreenCapture(screen));
            Match m = ImageMatcher.find(now, p.pixels, x - p.dx - screen.x, y - p.dy - screen.y);
            if (m != null && previous != null && Math.abs(m.x() - previous.x()) <= 1 && Math.abs(m.y() - previous.y()) <= 1) {
                return new Point(m.x() + p.dx + screen.x, m.y() + p.dy + screen.y);
            }
            boolean shouldBeOver = (long) ((System.nanoTime() - start) / 1e9 / HOVER_SECONDS) % 2 == 0;
            if (m == null && shouldBeOver != over) {
                over = shouldBeOver;
                robot.mouseMove(over ? x : away.x, over ? y : away.y);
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
