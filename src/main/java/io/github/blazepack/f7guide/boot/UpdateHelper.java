package io.github.blazepack.f7guide.boot;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.util.Optional;

/**
 * Runs as its own small Java process after Minecraft exits (started by {@link Updater}) to put a
 * downloaded update into the mods folder. Minecraft holds its jars open while running, and Windows
 * refuses to delete open files, so this can't be done from inside the game.
 *
 * Uses nothing but the JDK: it runs from a copy of this one class file.
 *
 * Steps: wait for the game to exit; copy the new jar next to the old one as *.part (Fabric ignores
 * files that don't end in .jar); delete the old jar; rename *.part to the final name. If the old
 * jar can't be deleted, the *.part file is removed again, so the mods folder never ends up with two
 * copies of the mod (Fabric would refuse to start).
 *
 * Args: gamePid oldJar newJar
 */
public final class UpdateHelper {
    private UpdateHelper() {}

    public static void main(String[] args) throws Exception {
        long pid = Long.parseLong(args[0]);
        Path oldJar = Path.of(args[1]);
        Path newJar = Path.of(args[2]);
        log("installing " + newJar + " in place of " + oldJar);

        Optional<ProcessHandle> game = ProcessHandle.of(pid);
        if (game.isPresent()) {
            try {
                game.get().onExit().get(10, java.util.concurrent.TimeUnit.MINUTES);
            } catch (Exception e) {
                log("game did not exit within 10 minutes, giving up");
                return;
            }
        }

        Path mods = oldJar.getParent();
        Path target = mods.resolve(newJar.getFileName().toString());
        Path part = mods.resolve(newJar.getFileName().toString() + ".part");

        for (int attempt = 1; attempt <= 60; attempt++) {
            try {
                Files.copy(newJar, part, StandardCopyOption.REPLACE_EXISTING);
                Files.deleteIfExists(oldJar);
                Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
                log("done: " + target);
                return;
            } catch (Exception e) {
                if (attempt == 1 || attempt % 10 == 0) log("attempt " + attempt + " failed: " + e);
                try {
                    // The old jar is still there: don't leave a second copy behind between attempts.
                    if (Files.exists(oldJar)) Files.deleteIfExists(part);
                } catch (Exception ignored) {
                }
                Thread.sleep(500);
            }
        }
        log("gave up; the old version stays installed. Run /f7guide update again next time.");
    }

    private static void log(String msg) {
        System.out.println(LocalDateTime.now() + " " + msg);
    }
}
