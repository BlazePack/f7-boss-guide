package io.github.blazepack.f7guide.boot

import com.google.gson.GsonBuilder
import io.github.blazepack.f7guide.core.Release
import io.github.blazepack.f7guide.core.ReleaseAsset
import io.github.blazepack.f7guide.core.Releases
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.time.Duration
import java.util.HexFormat
import java.util.concurrent.atomic.AtomicBoolean

/**
 * `/f7guide update`: downloads the newest release from GitHub, swaps the guide code in while the
 * game runs, and puts the new jar into the mods folder once the game closes, so the next launch
 * starts on it too.
 *
 * The updater itself is part of the loader, together with the release parsing it uses from core
 * ([Releases]): changes to those apply after a restart.
 *
 * If the release changed the loader itself (this package, the mixins or fabric.mod.json), Java
 * cannot swap it live; then the jar is only installed on close and the player is told to restart.
 */
object Updater {
    /** Saved to config/f7guide-update.json. */
    class Settings {
        /** GitHub repository releases are read from. */
        var repo: String = "BlazePack/f7-boss-guide"

        /** Only needed while the repository is private: a fine-grained token with read access to its contents. */
        var githubToken: String? = null

        /** Say in chat when a newer version is out (checked once per game launch). */
        var checkOnJoin: Boolean = true
    }

    private const val API = "https://api.github.com"
    private val gson = GsonBuilder().setPrettyPrinting().create()
    private val settingsPath: Path = FabricLoader.getInstance().configDir.resolve("f7guide-update.json")
    val downloadDir: Path = FabricLoader.getInstance().gameDir.resolve("f7guide").resolve("updates")

    private val http: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(10))
        .followRedirects(HttpClient.Redirect.NEVER) // followed by hand so the token never leaves api.github.com
        .build()

    private val busy = AtomicBoolean(false)
    private var checkedOnJoin = false

    /** Jar to copy into mods/ when the game closes. */
    @Volatile
    private var pendingInstall: Path? = null
    private var exitHookAdded = false

    private val mcVersion: String by lazy {
        FabricLoader.getInstance().getModContainer("minecraft").map { it.metadata.version.friendlyString }.orElse("")
    }

    private fun settings(): Settings {
        try {
            if (Files.exists(settingsPath)) {
                return gson.fromJson(Files.readString(settingsPath), Settings::class.java) ?: Settings()
            }
            val defaults = Settings()
            Files.createDirectories(settingsPath.parent)
            Files.writeString(settingsPath, gson.toJson(defaults))
            return defaults
        } catch (e: Exception) {
            Boot.logger.warn("Could not read {}", settingsPath, e)
            return Settings()
        }
    }

    // ---------------------------------------------------------------- commands

    fun check(source: FabricClientCommandSource?, quietIfCurrent: Boolean) {
        if (!busy.compareAndSet(false, true)) return say(source, "§eAlready checking for an update.")
        Thread.ofVirtual().name("f7guide-update-check").start {
            try {
                val release = latestRelease(settings())
                when {
                    !Releases.isNewer(release.version, Boot.version) ->
                        if (!quietIfCurrent) say(source, "You're on the newest version (${Boot.version}).")
                    else -> say(source, "§aF7 Guide ${release.version} is out§r (you have ${Boot.version}). Run §e/f7guide update§r to switch to it now, no restart needed.")
                }
            } catch (e: UpdateException) {
                if (!quietIfCurrent) say(source, "§c${e.message}")
            } catch (e: Exception) {
                Boot.logger.warn("Update check failed", e)
                if (!quietIfCurrent) say(source, "§cUpdate check failed: $e")
            } finally {
                busy.set(false)
            }
        }
    }

    fun checkOnJoin() {
        if (checkedOnJoin) return
        checkedOnJoin = true
        if (settings().checkOnJoin) check(null, quietIfCurrent = true)
    }

    fun update(source: FabricClientCommandSource) {
        if (!busy.compareAndSet(false, true)) return say(source, "§eAn update is already running.")
        say(source, "Checking for a newer version…")
        Thread.ofVirtual().name("f7guide-update").start {
            try {
                runUpdate(source)
            } catch (e: UpdateException) {
                say(source, "§c${e.message}")
            } catch (e: Exception) {
                Boot.logger.error("Update failed", e)
                say(source, "§cUpdate failed: $e. Your current version keeps running.")
            } finally {
                busy.set(false)
            }
        }
    }

    private fun runUpdate(source: FabricClientCommandSource) {
        val settings = settings()
        val release = latestRelease(settings)
        if (!Releases.isNewer(release.version, Boot.version)) {
            return say(source, "You're on the newest version (${Boot.version}).")
        }
        val asset = Releases.pickJar(release, mcVersion)
            ?: throw UpdateException("Release ${release.tag} has no jar for Minecraft $mcVersion.")

        say(source, "Downloading ${asset.name}…")
        val jar = download(asset, settings)

        val installed = Boot.installedJar
        val loaderChange = installed?.let { ShellCheck.differences(it, jar) }

        if (installed != null) stageInstall(jar)

        if (loaderChange != null) {
            Boot.logger.info("Update {} changes the loader ({}), restart needed", release.version, loaderChange)
            return say(source, "§eDownloaded ${release.version}, but this update changes the part of the mod that " +
                "can't be swapped while the game runs ($loaderChange). It's installed for you when you close the game; " +
                "restart to use it.")
        }

        Minecraft.getInstance().execute {
            val error = Boot.swapTo(jar, release.version)
            if (error != null) {
                say(source, "§cCould not switch live: $error. It will still be installed when you close the game.")
            } else {
                say(source, "§aUpdated to ${release.version}§r, live." +
                    if (installed != null) " The new jar replaces the old one in your mods folder when you close the game."
                    else " (Dev run: the mods folder is left alone.)")
            }
        }
    }

    // ---------------------------------------------------------------- GitHub

    class UpdateException(message: String) : Exception(message)

    private fun latestRelease(settings: Settings): Release {
        val request = HttpRequest.newBuilder(URI.create("$API/repos/${settings.repo}/releases/latest"))
            .timeout(Duration.ofSeconds(20))
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "f7-boss-guide-updater")
            .apply { settings.githubToken?.takeIf { it.isNotBlank() }?.let { header("Authorization", "Bearer $it") } }
            .build()
        val response = http.send(request, HttpResponse.BodyHandlers.ofString())
        when (response.statusCode()) {
            200 -> return Releases.parse(response.body().reader())
            404 -> throw UpdateException(
                if (settings.githubToken.isNullOrBlank()) {
                    "No release found. While the GitHub repo is private, put a token in config/f7guide-update.json (see the README)."
                } else {
                    "No release found on ${settings.repo}."
                },
            )
            401, 403 -> throw UpdateException("GitHub refused the request (${response.statusCode()}). Check githubToken in config/f7guide-update.json.")
            else -> throw UpdateException("GitHub answered ${response.statusCode()}.")
        }
    }

    private fun download(asset: ReleaseAsset, settings: Settings): Path {
        Files.createDirectories(downloadDir)
        val name = asset.name.replace(Regex("""[^A-Za-z0-9._+-]"""), "_")
        val target = downloadDir.resolve(name)
        val part = downloadDir.resolve("$name.part")

        val token = settings.githubToken?.takeIf { it.isNotBlank() }
        // With a token (private repo) the file comes through the API; otherwise from the public download link.
        var uri = URI.create(if (token != null && asset.apiUrl.isNotEmpty()) asset.apiUrl else asset.url)
        var response: HttpResponse<java.io.InputStream>? = null
        for (hop in 0..5) {
            val request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofMinutes(2))
                .header("Accept", "application/octet-stream")
                .header("User-Agent", "f7-boss-guide-updater")
                .apply { if (token != null && uri.host == "api.github.com") header("Authorization", "Bearer $token") }
                .build()
            val r = http.send(request, HttpResponse.BodyHandlers.ofInputStream())
            if (r.statusCode() in 300..399) {
                r.body().close()
                val location = r.headers().firstValue("Location").orElseThrow { UpdateException("Redirect without a location") }
                uri = uri.resolve(location)
                continue
            }
            response = r
            break
        }
        val r = response ?: throw UpdateException("Too many redirects downloading ${asset.name}.")
        if (r.statusCode() != 200) {
            r.body().close()
            throw UpdateException("Download failed: GitHub answered ${r.statusCode()}.")
        }

        val sha = MessageDigest.getInstance("SHA-256")
        var size = 0L
        r.body().use { input ->
            Files.newOutputStream(part).use { out ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    sha.update(buf, 0, n)
                    out.write(buf, 0, n)
                    size += n
                }
            }
        }
        val hex = HexFormat.of().formatHex(sha.digest())
        if (asset.size >= 0 && size != asset.size) {
            Files.deleteIfExists(part)
            throw UpdateException("Download was cut short ($size of ${asset.size} bytes). Try again.")
        }
        if (asset.sha256 != null && asset.sha256 != hex) {
            Files.deleteIfExists(part)
            throw UpdateException("Downloaded file doesn't match GitHub's checksum. Not installed.")
        }
        Files.move(part, target, StandardCopyOption.REPLACE_EXISTING)
        Boot.logger.info("Downloaded {} ({} bytes, sha256 {})", target, size, hex)
        return target
    }

    // ---------------------------------------------------------------- install on exit

    /**
     * Minecraft keeps the running jar open (Windows won't let it be deleted), so the swap in the
     * mods folder happens after the game exits: a tiny helper process ([UpdateHelper]) waits for
     * the game to close, deletes the old jar and moves the new one in.
     */
    private fun stageInstall(jar: Path) {
        pendingInstall = jar
        synchronized(this) {
            if (exitHookAdded) return
            exitHookAdded = true
        }
        val helperDir = downloadDir.resolve("helper")
        val classFile = "io/github/blazepack/f7guide/boot/UpdateHelper.class"
        val bytes = Boot::class.java.classLoader.getResourceAsStream(classFile)?.use { it.readAllBytes() }
            ?: return Boot.logger.error("UpdateHelper.class missing; the new jar won't be installed automatically")
        val out = helperDir.resolve(classFile)
        Files.createDirectories(out.parent)
        Files.write(out, bytes)

        Runtime.getRuntime().addShutdownHook(Thread({
            val newJar = pendingInstall ?: return@Thread
            val oldJar = Boot.installedJar ?: return@Thread
            try {
                val java = ProcessHandle.current().info().command().orElse(null)
                    ?: Path.of(System.getProperty("java.home"), "bin", if (File.separatorChar == '\\') "java.exe" else "java").toString()
                ProcessBuilder(
                    java, "-cp", helperDir.toString(), "io.github.blazepack.f7guide.boot.UpdateHelper",
                    ProcessHandle.current().pid().toString(), oldJar.toString(), newJar.toString(),
                )
                    .redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.appendTo(downloadDir.resolve("install.log").toFile()))
                    .start()
            } catch (e: Exception) {
                System.err.println("[f7guide] could not start the update installer: $e")
            }
        }, "f7guide-install-update"))
    }

    /** At startup nothing from earlier downloads is in use any more. */
    fun cleanUpOldDownloads() {
        try {
            if (!Files.isDirectory(downloadDir)) return
            Files.list(downloadDir).use { files ->
                files.filter { it.fileName.toString().let { n -> n.endsWith(".jar") || n.endsWith(".part") } }
                    .forEach { runCatching { Files.delete(it) } }
            }
        } catch (e: Exception) {
            Boot.logger.debug("Cleanup of {} failed", downloadDir, e)
        }
    }

    private fun say(source: FabricClientCommandSource?, text: String) {
        val mc = Minecraft.getInstance()
        mc.execute {
            val msg = Component.literal("§6[F7 Guide] §r$text")
            if (source != null) source.sendFeedback(msg) else mc.player?.displayClientMessage(msg, false)
        }
    }
}
