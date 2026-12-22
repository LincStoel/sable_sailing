package com.lincstoel.sablesailing.client;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import javax.imageio.ImageIO;

/**
 * Compares pictures the harness took with the ones a person has looked at and approved, and writes a page to review
 * the differences on. Approved pictures are kept small, at {@link #WIDTH} by {@link #HEIGHT}, so that they don't
 * weigh much in the repository and the smallest flickers average out.
 *
 * <p>The review folder gets {@code index.html}, {@code taken/} with every picture at the approved size, {@code diff/}
 * with what changed marked in red, and {@code approve/} with only the pictures that are new or changed, plus
 * {@code remove.txt} listing approved pictures no longer taken. {@code ./gradlew approvePonders} applies those.
 */
final class PictureReview {
    static final int WIDTH = 640;
    static final int HEIGHT = 360;
    /**
     * How far a pixel's colour may move, in any channel out of 255, before it counts as changed. Water, lava and fire
     * animate by the clock rather than by the scene, so their pixels drift a little between runs.
     */
    static final int PIXEL_TOLERANCE = 48;
    /** How much of a picture may change before it is no longer the same, as a share of its pixels. */
    static final double CHANGED_TOLERANCE = 0.001;
    /** What colours are rounded to in a shrunk picture: see {@link #shrink}. */
    static final int COLOUR_STEP = 8;

    enum Verdict {
        CHANGED("changed"), NEW("new, not approved yet"), GONE("approved, but no longer taken"), SAME("same");

        final String label;

        Verdict(String label) {
            this.label = label;
        }
    }

    /** What became of one picture: {@code changed} is the share of its pixels that moved, when there was one before. */
    record Result(String name, Verdict verdict, double changed) {
    }

    private PictureReview() {
    }

    /**
     * Reviews pictures, given by name, such as {@code statue_posing/2_60}, and the full-size file each was saved to.
     * The approved copy of each is {@code <approved>/<name>.png}.
     */
    static List<Result> review(Map<String, Path> taken, Path approved, Path out) {
        try {
            deleteRecursively(out);
            List<Result> results = new ArrayList<>();
            for (Map.Entry<String, Path> picture : taken.entrySet()) {
                String name = picture.getKey();
                BufferedImage now = shrink(read(picture.getValue()));
                write(now, out.resolve("taken").resolve(name + ".png"));
                Path before = approved.resolve(name + ".png");
                if (!Files.exists(before)) {
                    results.add(new Result(name, Verdict.NEW, 1));
                    write(now, out.resolve("approve").resolve(name + ".png"));
                    continue;
                }
                BufferedImage then = read(before);
                Comparison comparison = compare(then, now);
                write(comparison.marked, out.resolve("diff").resolve(name + ".png"));
                boolean same = comparison.changed <= CHANGED_TOLERANCE;
                results.add(new Result(name, same ? Verdict.SAME : Verdict.CHANGED, comparison.changed));
                if (!same) {
                    write(now, out.resolve("approve").resolve(name + ".png"));
                }
            }
            List<String> gone = new ArrayList<>();
            for (String name : approvedNames(approved)) {
                if (!taken.containsKey(name)) {
                    results.add(new Result(name, Verdict.GONE, 1));
                    gone.add(name);
                }
            }
            Files.createDirectories(out.resolve("approve"));
            Files.write(out.resolve("approve/remove.txt"), gone, StandardCharsets.UTF_8);
            results.sort(Comparator.comparing(Result::verdict).thenComparing(Result::name));
            Files.writeString(out.resolve("index.html"), page(results, taken, approved), StandardCharsets.UTF_8);
            return results;
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }

    record Comparison(double changed, BufferedImage marked) {
    }

    /**
     * The share of pixels that moved by more than {@link #PIXEL_TOLERANCE}, and the new picture, faded to grey, with
     * those pixels in red. Pictures of different sizes have changed entirely.
     */
    static Comparison compare(BufferedImage before, BufferedImage after) {
        int width = after.getWidth();
        int height = after.getHeight();
        BufferedImage marked = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        boolean sameSize = before.getWidth() == width && before.getHeight() == height;
        int changed = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int now = after.getRGB(x, y);
                boolean moved = !sameSize || difference(before.getRGB(x, y), now) > PIXEL_TOLERANCE;
                if (moved) {
                    changed++;
                    marked.setRGB(x, y, 0xFF2020);
                } else {
                    int grey = (((now >> 16) & 0xFF) + ((now >> 8) & 0xFF) + (now & 0xFF)) / 3;
                    int faded = 40 + grey * 2 / 5;
                    marked.setRGB(x, y, faded << 16 | faded << 8 | faded);
                }
            }
        }
        return new Comparison((double) changed / (width * height), marked);
    }

    private static int difference(int a, int b) {
        int red = Math.abs(((a >> 16) & 0xFF) - ((b >> 16) & 0xFF));
        int green = Math.abs(((a >> 8) & 0xFF) - ((b >> 8) & 0xFF));
        int blue = Math.abs((a & 0xFF) - (b & 0xFF));
        return Math.max(red, Math.max(green, blue));
    }

    /**
     * The picture at the approved size, each new pixel the average of the ones it covers, its colour rounded to a
     * multiple of {@link #COLOUR_STEP}. That moves no colour by more than half a step, but leaves out the faint noise
     * Minecraft dithers its sky with, which otherwise more than doubles the size the picture saves at.
     */
    static BufferedImage shrink(BufferedImage image) {
        int sourceWidth = image.getWidth();
        int sourceHeight = image.getHeight();
        BufferedImage small = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < HEIGHT; y++) {
            int top = y * sourceHeight / HEIGHT;
            int bottom = Math.max(top + 1, (y + 1) * sourceHeight / HEIGHT);
            for (int x = 0; x < WIDTH; x++) {
                int left = x * sourceWidth / WIDTH;
                int right = Math.max(left + 1, (x + 1) * sourceWidth / WIDTH);
                long red = 0;
                long green = 0;
                long blue = 0;
                for (int sy = top; sy < bottom; sy++) {
                    for (int sx = left; sx < right; sx++) {
                        int rgb = image.getRGB(sx, sy);
                        red += (rgb >> 16) & 0xFF;
                        green += (rgb >> 8) & 0xFF;
                        blue += rgb & 0xFF;
                    }
                }
                int count = (bottom - top) * (right - left);
                small.setRGB(x, y, rounded(red / count) << 16 | rounded(green / count) << 8 | rounded(blue / count));
            }
        }
        return small;
    }

    private static int rounded(long channel) {
        return (int) Math.min(255, (channel + COLOUR_STEP / 2) / COLOUR_STEP * COLOUR_STEP);
    }

    private static Set<String> approvedNames(Path approved) throws IOException {
        Set<String> names = new TreeSet<>();
        if (Files.isDirectory(approved)) {
            try (Stream<Path> files = Files.walk(approved)) {
                files.filter(file -> file.toString().endsWith(".png")).forEach(file -> {
                    String name = approved.relativize(file).toString().replace('\\', '/');
                    names.add(name.substring(0, name.length() - ".png".length()));
                });
            }
        }
        return names;
    }

    private static String page(List<Result> results, Map<String, Path> taken, Path approved) {
        StringBuilder html = new StringBuilder();
        long needLooking = results.stream().filter(result -> result.verdict != Verdict.SAME).count();
        html.append("""
                <!DOCTYPE html>
                <html lang="en"><head><meta charset="utf-8"><title>Ponder review</title>
                <style>
                body { font: 14px system-ui, sans-serif; background: #1d1f23; color: #e6e6e6; margin: 24px; }
                h1 { font-size: 20px; margin: 0 0 4px; }
                p.summary { color: #a8adb7; margin: 0 0 20px; }
                code { background: #2c2f36; padding: 1px 5px; border-radius: 3px; }
                section { margin-bottom: 28px; }
                h2 { font-size: 16px; border-bottom: 1px solid #3a3e46; padding-bottom: 4px; }
                .picture { margin: 0 0 22px; }
                .picture h3 { font-size: 14px; font-weight: 600; margin: 0 0 6px; }
                .picture h3 span { font-weight: normal; color: #a8adb7; }
                .row { display: flex; gap: 10px; flex-wrap: wrap; }
                figure { margin: 0; }
                figcaption { font-size: 12px; color: #a8adb7; margin-bottom: 3px; }
                img { width: 427px; display: block; border: 1px solid #3a3e46; image-rendering: auto; }
                .changed h2 { color: #ff7b72; } .new h2 { color: #e3b341; } .gone h2 { color: #d2a8ff; }
                .same h2 { color: #7ee787; }
                details summary { cursor: pointer; color: #a8adb7; }
                </style></head><body>
                <h1>Ponder review</h1>
                """);
        html.append("<p class=\"summary\">").append(results.size()).append(" pictures, ").append(needLooking)
                .append(" to look at. If they look right, run <code>./gradlew approvePonders</code>.</p>\n");
        for (Verdict verdict : Verdict.values()) {
            List<Result> these = results.stream().filter(result -> result.verdict == verdict).toList();
            if (these.isEmpty()) {
                continue;
            }
            String kind = verdict.name().toLowerCase(Locale.ROOT);
            html.append("<section class=\"").append(kind).append("\"><h2>").append(capitalised(verdict.label))
                    .append(" (").append(these.size()).append(")</h2>\n");
            if (verdict == Verdict.SAME) {
                html.append("<details><summary>Show them</summary>\n");
            }
            for (Result result : these) {
                html.append("<div class=\"picture\"><h3>").append(escape(result.name));
                if (verdict == Verdict.CHANGED || verdict == Verdict.SAME) {
                    html.append(" <span>").append(String.format(Locale.ROOT, "%.2f%%", result.changed * 100))
                            .append(" of it changed</span>");
                }
                html.append("</h3><div class=\"row\">");
                if (verdict != Verdict.NEW) {
                    figure(html, "Approved", approved.resolve(result.name + ".png").toUri().toString(), null);
                }
                if (verdict != Verdict.GONE) {
                    figure(html, "Now (click for full size)", "taken/" + result.name + ".png",
                            taken.get(result.name).toUri().toString());
                }
                if (verdict == Verdict.CHANGED || verdict == Verdict.SAME) {
                    figure(html, "What changed", "diff/" + result.name + ".png", null);
                }
                html.append("</div></div>\n");
            }
            if (verdict == Verdict.SAME) {
                html.append("</details>\n");
            }
            html.append("</section>\n");
        }
        return html.append("</body></html>\n").toString();
    }

    private static void figure(StringBuilder html, String caption, String source, String link) {
        html.append("<figure><figcaption>").append(caption).append("</figcaption>");
        if (link != null) {
            html.append("<a href=\"").append(escape(link)).append("\">");
        }
        html.append("<img loading=\"lazy\" src=\"").append(escape(source)).append("\" alt=\"").append(caption)
                .append("\">");
        if (link != null) {
            html.append("</a>");
        }
        html.append("</figure>");
    }

    private static String capitalised(String text) {
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private static BufferedImage read(Path file) throws IOException {
        BufferedImage image = ImageIO.read(file.toFile());
        if (image == null) {
            throw new IOException("Not a picture: " + file);
        }
        return image;
    }

    private static void write(BufferedImage image, Path file) throws IOException {
        Files.createDirectories(file.getParent());
        ImageIO.write(image, "png", file.toFile());
    }

    private static void deleteRecursively(Path folder) throws IOException {
        if (!Files.exists(folder)) {
            return;
        }
        try (Stream<Path> files = Files.walk(folder)) {
            for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(file);
            }
        }
    }
}
