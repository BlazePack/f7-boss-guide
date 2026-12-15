package io.github.blazepack.f7guide.boot

import com.google.gson.JsonParser
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat
import java.util.zip.ZipFile

/**
 * Decides whether a new jar can be swapped in live: only if the loader part (this package, the
 * mixins, the mixin config, nested jars, shaders and fabric.mod.json apart from its version) is byte for
 * byte the same as in the jar the game started with. Those parts are already wired into Minecraft
 * and Fabric and can't be replaced until the next launch.
 */
object ShellCheck {
    private val prefixes = listOf(
        "io/github/blazepack/f7guide/boot/",
        "io/github/blazepack/f7guide/mixin/",
        "META-INF/jars/",
        // Shaders are loaded with the game's resources at startup.
        "assets/f7guide/shaders/",
    )
    private val files = setOf("f7guide.mixins.json")

    /** Null if the loader is unchanged, otherwise a short description of what changed. */
    fun differences(running: Path, candidate: Path): String? {
        val a = fingerprint(running)
        val b = fingerprint(candidate)
        if (a == b) return null
        val changed = (a.keys + b.keys).filter { a[it] != b[it] }.sorted()
        return changed.take(3).joinToString { it.substringAfterLast('/') } + if (changed.size > 3) ", …" else ""
    }

    private fun fingerprint(jar: Path): Map<String, String> = ZipFile(jar.toFile()).use { zip ->
        val out = sortedMapOf<String, String>()
        for (entry in zip.entries()) {
            if (entry.isDirectory) continue
            val name = entry.name
            val bytes = when {
                name == "fabric.mod.json" -> zip.getInputStream(entry).reader().use { r ->
                    val json = JsonParser.parseReader(r).asJsonObject
                    json.remove("version")
                    json.toString().toByteArray()
                }
                name in files || prefixes.any { name.startsWith(it) } -> zip.getInputStream(entry).use { it.readAllBytes() }
                else -> continue
            }
            out[name] = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))
        }
        out
    }
}
