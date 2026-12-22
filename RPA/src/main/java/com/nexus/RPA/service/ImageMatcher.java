package com.nexus.RPA.service;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;

/**
 * Finds a small picture inside a screenshot (normalized cross-correlation on grey levels).
 * A coarse pass on a 4x smaller screen picks candidates, each one is then checked at full size.
 */
final class ImageMatcher {

    /** 1.0 = identical. Another label in the same kind of button stays below this. */
    static final double MIN_SCORE = 0.85;
    /** Below this contrast the picture is a plain area: it would match anywhere. */
    static final double MIN_CONTRAST = 6;

    private static final int SCALE = 4;
    private static final double COARSE_MIN = 0.5;
    private static final int MAX_CANDIDATES = 60;
    private static final int NEAR = 8;
    private static final int TILE_W = 32, TILE_H = 16;
    private static final double MIN_TILE_SCORE = 0.6;

    /** Top-left corner of the picture in the screenshot. */
    record Match(int x, int y, double score) {}

    static final class Grey {
        final int w, h;
        final float[] px;

        Grey(int w, int h) {
            this.w = w;
            this.h = h;
            this.px = new float[w * h];
        }

        static Grey of(BufferedImage img) {
            Grey g = new Grey(img.getWidth(), img.getHeight());
            int[] rgb = img.getRGB(0, 0, g.w, g.h, null, 0, g.w);
            for (int i = 0; i < rgb.length; i++) {
                int c = rgb[i];
                g.px[i] = 0.299f * ((c >> 16) & 255) + 0.587f * ((c >> 8) & 255) + 0.114f * (c & 255);
            }
            return g;
        }

        Grey cut(int x, int y, int width, int height) {
            Grey c = new Grey(width, height);
            for (int row = 0; row < height; row++) System.arraycopy(px, (y + row) * w + x, c.px, row * width, width);
            return c;
        }

        /** Averages blocks of SCALE x SCALE pixels, starting at (ox, oy). */
        Grey shrink(int ox, int oy) {
            Grey s = new Grey((w - ox) / SCALE, (h - oy) / SCALE);
            for (int y = 0; y < s.h; y++) {
                for (int x = 0; x < s.w; x++) {
                    float sum = 0;
                    for (int dy = 0; dy < SCALE; dy++) {
                        int row = (oy + y * SCALE + dy) * w + ox + x * SCALE;
                        for (int dx = 0; dx < SCALE; dx++) sum += px[row + dx];
                    }
                    s.px[y * s.w + x] = sum / (SCALE * SCALE);
                }
            }
            return s;
        }
    }

    /** A picture with its mean removed, ready to be compared. */
    private static final class Pattern {
        final int w, h;
        final float[] centred;
        final double mean, norm;

        Pattern(Grey g) {
            w = g.w;
            h = g.h;
            double sum = 0;
            for (float v : g.px) sum += v;
            mean = sum / g.px.length;
            centred = new float[g.px.length];
            double sq = 0;
            for (int i = 0; i < centred.length; i++) {
                centred[i] = (float) (g.px[i] - mean);
                sq += centred[i] * centred[i];
            }
            norm = Math.sqrt(sq);
        }

        double contrast() {
            return norm / Math.sqrt(centred.length);
        }

        double scoreAt(Grey s, int x, int y) {
            double sum = 0, sq = 0, cross = 0;
            for (int row = 0; row < h; row++) {
                int si = (y + row) * s.w + x, pi = row * w;
                float a = 0, b = 0, c = 0;
                for (int col = 0; col < w; col++) {
                    float v = s.px[si + col];
                    a += v;
                    b += v * v;
                    c += v * centred[pi + col];
                }
                sum += a;
                sq += b;
                cross += c;
            }
            int n = w * h;
            double norm2 = Math.sqrt(Math.max(0, sq - sum * sum / n));
            if (norm2 < 1e-3 || norm < 1e-3) return 0;
            // The score ignores brightness, so a page dimmed while it loads would pass: check it apart
            double ratio = norm2 / norm;
            if (ratio < 0.65 || ratio > 1.55 || Math.abs(sum / n - mean) > 45) return 0;
            return cross / (norm * norm2);
        }
    }

    static double contrast(Grey picture) {
        return new Pattern(picture).contrast();
    }

    /** Is the picture where it was, give or take a few pixels? */
    static Match findNear(Grey screen, Grey picture, int x, int y) {
        return best(screen, new Pattern(picture), x, y, NEAR);
    }

    /**
     * @param x expected left edge, used first and to choose between identical places
     * @return null when the picture is not on the screen
     */
    static Match find(Grey screen, Grey picture, int x, int y) {
        Pattern full = new Pattern(picture);
        Match near = best(screen, full, x, y, NEAR);
        if (near != null && isSame(screen, picture, near)) return near;

        Grey small = screen.shrink(0, 0);
        List<Match> candidates = new ArrayList<>();
        // The picture rarely starts on a block edge: try it shifted by half a block too
        for (int oy = 0; oy < SCALE; oy += 2) {
            for (int ox = 0; ox < SCALE; ox += 2) {
                Pattern coarse = new Pattern(picture.shrink(ox, oy));
                int fx = ox, fy = oy;
                candidates.addAll(IntStream.rangeClosed(0, small.h - coarse.h).parallel().boxed().flatMap(cy -> {
                    List<Match> row = new ArrayList<>();
                    for (int cx = 0; cx <= small.w - coarse.w; cx++) {
                        double score = coarse.scoreAt(small, cx, cy);
                        if (score >= COARSE_MIN) row.add(new Match(cx * SCALE - fx, cy * SCALE - fy, score));
                    }
                    return row.stream();
                }).toList());
            }
        }

        List<Match> found = new ArrayList<>();
        candidates.sort(Comparator.comparingDouble(Match::score).reversed());
        List<Match> kept = new ArrayList<>();
        for (Match c : candidates) {
            if (kept.size() == MAX_CANDIDATES) break;
            if (kept.stream().anyMatch(k -> Math.abs(k.x - c.x) <= SCALE && Math.abs(k.y - c.y) <= SCALE)) continue;
            kept.add(c);
        }
        kept.parallelStream().map(c -> best(screen, full, c.x, c.y, SCALE + 1)).filter(m -> m != null && isSame(screen, picture, m)).forEachOrdered(found::add);

        double top = found.stream().mapToDouble(Match::score).max().orElse(0);
        // Nothing better elsewhere: a blinking caret or another value in the box is fine where it was expected
        if (found.isEmpty()) return near;
        return found.stream()
                .filter(m -> m.score >= top - 0.02)
                .min(Comparator.comparingDouble(m -> Math.hypot(m.x - x, m.y - y)))
                .orElse(null);
    }

    private static Match best(Grey screen, Pattern p, int x, int y, int radius) {
        Match best = null;
        for (int ty = Math.max(0, y - radius); ty <= Math.min(screen.h - p.h, y + radius); ty++) {
            for (int tx = Math.max(0, x - radius); tx <= Math.min(screen.w - p.w, x + radius); tx++) {
                double score = p.scoreAt(screen, tx, ty);
                if (best == null || score > best.score) best = new Match(tx, ty, score);
            }
        }
        return best != null && best.score >= MIN_SCORE ? best : null;
    }

    /**
     * Two list boxes can differ only by a short label, which hardly changes the overall score.
     * Compares the picture tile by tile and returns the worst one.
     */
    static double worstTile(Grey screen, Grey picture, int x, int y) {
        double worst = 1;
        for (int ty = 0; ty + TILE_H <= picture.h; ty += TILE_H) {
            for (int tx = 0; tx + TILE_W <= picture.w; tx += TILE_W) {
                Grey tile = picture.cut(tx, ty, TILE_W, TILE_H), there = screen.cut(x + tx, y + ty, TILE_W, TILE_H);
                boolean plain = contrast(tile) < MIN_CONTRAST, plainThere = contrast(there) < MIN_CONTRAST;
                if (plain && plainThere) continue;
                worst = Math.min(worst, plain != plainThere ? 0 : new Pattern(tile).scoreAt(there, 0, 0));
            }
        }
        return worst;
    }

    private static boolean isSame(Grey screen, Grey picture, Match m) {
        return worstTile(screen, picture, m.x, m.y) >= MIN_TILE_SCORE;
    }

    private ImageMatcher() {}
}
