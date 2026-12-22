package com.lincstoel.sablesailing.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lincstoel.sablesailing.client.PictureReview.Result;
import com.lincstoel.sablesailing.client.PictureReview.Verdict;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PictureReviewTest {
    @TempDir
    Path folder;

    private static BufferedImage filled(int width, int height, int rgb) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                image.setRGB(x, y, rgb);
            }
        }
        return image;
    }

    /** A screenshot's size, plain grey, with a block of red at the top left the given number of pixels wide. */
    private Path screenshot(String name, int redWidth) throws IOException {
        BufferedImage image = filled(1280, 720, 0x808080);
        for (int y = 0; y < 100; y++) {
            for (int x = 0; x < redWidth; x++) {
                image.setRGB(x, y, 0xFF0000);
            }
        }
        Path file = folder.resolve("screenshots").resolve(name + ".png");
        Files.createDirectories(file.getParent());
        ImageIO.write(image, "png", file.toFile());
        return file;
    }

    @Test
    void shrinkingAveragesThePixelsEachCovers() {
        BufferedImage image = filled(1280, 720, 0x000000);
        // Half of the top-left 2x2 block white: its one pixel once shrunk is half way, rounded to a step.
        image.setRGB(0, 0, 0xFFFFFF);
        image.setRGB(1, 0, 0xFFFFFF);
        BufferedImage small = PictureReview.shrink(image);
        assertEquals(PictureReview.WIDTH, small.getWidth());
        assertEquals(PictureReview.HEIGHT, small.getHeight());
        assertEquals(0x808080, small.getRGB(0, 0) & 0xFFFFFF);
        assertEquals(0x000000, small.getRGB(1, 0) & 0xFFFFFF);
    }

    @Test
    void aSmallDriftInColourIsNoChange() {
        BufferedImage before = filled(64, 36, 0x406080);
        BufferedImage after = filled(64, 36, 0x406080 + 0x101010);
        assertEquals(0, PictureReview.compare(before, after).changed());
    }

    @Test
    void theShareOfPixelsThatMovedIsCounted() {
        BufferedImage before = filled(10, 10, 0x000000);
        BufferedImage after = filled(10, 10, 0x000000);
        for (int x = 0; x < 10; x++) {
            after.setRGB(x, 0, 0xFFFFFF);
        }
        PictureReview.Comparison comparison = PictureReview.compare(before, after);
        assertEquals(0.1, comparison.changed(), 1e-9);
        assertEquals(0xFF2020, comparison.marked().getRGB(3, 0) & 0xFFFFFF);
    }

    @Test
    void picturesOfAnotherSizeHaveChangedEntirely() {
        assertEquals(1, PictureReview.compare(filled(10, 10, 0), filled(20, 10, 0)).changed());
    }

    @Test
    void reviewSortsPicturesAndListsWhatToApprove() throws IOException {
        Path approved = folder.resolve("approved");
        Path out = folder.resolve("review");
        // Approve a first run, as approvePonders would.
        Map<String, Path> first = new LinkedHashMap<>();
        first.put("scene/0_25", screenshot("a", 100));
        first.put("scene/1_25", screenshot("b", 100));
        first.put("old/0_25", screenshot("c", 100));
        PictureReview.review(first, approved, out);
        try (var files = Files.walk(out.resolve("approve"))) {
            for (Path file : files.filter(Files::isRegularFile).filter(f -> f.toString().endsWith(".png")).toList()) {
                Path to = approved.resolve(out.resolve("approve").relativize(file));
                Files.createDirectories(to.getParent());
                Files.copy(file, to);
            }
        }

        Map<String, Path> second = new LinkedHashMap<>();
        second.put("scene/0_25", screenshot("a2", 100));
        second.put("scene/1_25", screenshot("b2", 600));
        second.put("scene/2_25", screenshot("d", 100));
        List<Result> results = PictureReview.review(second, approved, out);

        Map<String, Verdict> verdicts = results.stream().collect(Collectors.toMap(Result::name, Result::verdict));
        assertEquals(Map.of("scene/0_25", Verdict.SAME, "scene/1_25", Verdict.CHANGED, "scene/2_25", Verdict.NEW,
                "old/0_25", Verdict.GONE), verdicts);
        // Changed ones come first, the same ones last.
        assertEquals(Verdict.CHANGED, results.getFirst().verdict());
        assertEquals(Verdict.SAME, results.getLast().verdict());

        assertTrue(Files.exists(out.resolve("approve/scene/1_25.png")));
        assertTrue(Files.exists(out.resolve("approve/scene/2_25.png")));
        assertFalse(Files.exists(out.resolve("approve/scene/0_25.png")));
        assertEquals(List.of("old/0_25"), Files.readAllLines(out.resolve("approve/remove.txt")));
        assertTrue(Files.exists(out.resolve("diff/scene/1_25.png")));
        String page = Files.readString(out.resolve("index.html"));
        assertTrue(page.contains("scene/1_25"));
        assertTrue(page.contains("3 to look at"));
    }
}
