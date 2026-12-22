package com.lincstoel.sablesailing.client;

import com.lincstoel.sablesailing.SableSailing;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.server.level.ServerLevel;

/**
 * Steps for the client harness to take one after another, a client tick at a time: actions, waits, checks and
 * screenshots. What each check found is written to {@code harness/results.txt} in the game directory, one line each,
 * starting PASS, FAIL or SHOT, and the game is closed when the steps run out.
 */
final class HarnessScript {
    /** A step is done when it returns true; until then it is run again each tick, up to its limit. */
    private record Step(String name, BooleanSupplier run, int limit) {
    }

    private final List<Step> steps = new ArrayList<>();
    private final List<String> results = new ArrayList<>();
    private int index;
    private int ticks;
    private boolean finished;

    HarnessScript then(String name, Runnable action) {
        steps.add(new Step(name, () -> {
            action.run();
            return true;
        }, 1));
        return this;
    }

    HarnessScript waitUntil(String name, BooleanSupplier condition, int limit) {
        steps.add(new Step(name, condition, limit));
        return this;
    }

    HarnessScript waitTicks(int count) {
        int[] left = {count};
        steps.add(new Step("wait " + count, () -> --left[0] <= 0, count + 1));
        return this;
    }

    /** Runs something on the server thread, and waits for it to finish. */
    HarnessScript onServer(String name, Consumer<ServerLevel> action) {
        CompletableFuture<?>[] running = {null};
        steps.add(new Step(name, () -> {
            if (running[0] == null) {
                var server = Minecraft.getInstance().getSingleplayerServer();
                running[0] = server.submit(() -> action.accept(server.overworld()));
            }
            if (running[0].isDone()) {
                running[0].join();
                return true;
            }
            return false;
        }, 200));
        return this;
    }

    /** Saves what was last drawn, after letting a few frames show the latest changes. */
    HarnessScript screenshot(String name) {
        waitTicks(6);
        return then("screenshot " + name, () -> {
            Minecraft minecraft = Minecraft.getInstance();
            Screenshot.grab(minecraft.gameDirectory, name + ".png", minecraft.getMainRenderTarget(), message -> {
            });
            results.add("SHOT screenshots/" + name + ".png");
        });
    }

    /** Adds steps to come straight after the one running now, for those that can only be known once it runs. */
    void insertNext(Consumer<HarnessScript> adder) {
        List<Step> later = new ArrayList<>(steps.subList(index + 1, steps.size()));
        steps.subList(index + 1, steps.size()).clear();
        adder.accept(this);
        steps.addAll(later);
    }

    HarnessScript check(String name, BooleanSupplier condition) {
        return then(name, () -> check(name, condition.getAsBoolean(), ""));
    }

    void check(String name, boolean passed, String detail) {
        String line = (passed ? "PASS " : "FAIL ") + name + (detail.isEmpty() ? "" : ": " + detail);
        results.add(line);
        SableSailing.LOGGER.info("[harness] {}", line);
    }

    void tick() {
        if (finished) {
            return;
        }
        if (index >= steps.size()) {
            finish();
            return;
        }
        Step step = steps.get(index);
        try {
            if (step.run.getAsBoolean()) {
                next();
            } else if (++ticks > step.limit) {
                check(step.name, false, "still waiting after " + step.limit + " ticks");
                next();
            }
        } catch (Throwable error) {
            SableSailing.LOGGER.error("[harness] {} failed", step.name, error);
            check(step.name, false, error.toString());
            next();
        }
    }

    private void next() {
        index++;
        ticks = 0;
    }

    /** Writes the results and closes the game, giving the screenshots a moment to be written first. */
    private void finish() {
        finished = true;
        write(results);
        Minecraft.getInstance().stop();
    }

    static void write(List<String> lines) {
        try {
            Path file = Minecraft.getInstance().gameDirectory.toPath().resolve("harness/results.txt");
            Files.createDirectories(file.getParent());
            Files.write(file, lines, StandardCharsets.UTF_8);
        } catch (IOException error) {
            SableSailing.LOGGER.error("[harness] Couldn't write the results", error);
        }
    }

    List<String> results() {
        return results;
    }
}
