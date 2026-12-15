package io.github.blazepack.f7guide.core

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.Reader

/**
 * One file attached to a GitHub release. [url] is the public download link, [apiUrl] the API link
 * (works with a token on a private repo). [sha256] is lowercase hex, or null if GitHub gave no digest.
 */
data class ReleaseAsset(val name: String, val url: String, val size: Long, val sha256: String?, val apiUrl: String = "")

data class Release(val tag: String, val version: String, val prerelease: Boolean, val assets: List<ReleaseAsset>)

/**
 * Reading GitHub's "latest release" answer and deciding whether it is newer than what is running.
 * Kept free of Minecraft and networking so it can be unit tested.
 */
object Releases {
    fun parse(reader: Reader): Release {
        val root = JsonParser.parseReader(reader).asJsonObject
        val tag = root.get("tag_name")?.asString ?: error("release has no tag_name")
        val assets = root.getAsJsonArray("assets")?.map { el ->
            val a = el.asJsonObject
            ReleaseAsset(
                name = a.string("name") ?: "",
                url = a.string("browser_download_url") ?: "",
                size = a.get("size")?.takeUnless { it.isJsonNull }?.asLong ?: -1,
                sha256 = a.string("digest")?.takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")?.lowercase(),
                apiUrl = a.string("url")?.takeIf { it.startsWith("https://api.github.com/") } ?: "",
            )
        } ?: emptyList()
        return Release(tag, tag.removePrefix("v"), root.get("prerelease")?.asBoolean ?: false, assets)
    }

    private fun JsonObject.string(key: String): String? = get(key)?.takeUnless { it.isJsonNull }?.asString

    /**
     * Compares versions like 0.2.0, 0.10.1 or 1.0.0-beta.2 number by number.
     * A version with a suffix (1.0.0-beta) is older than the same version without one (1.0.0).
     * Anything after '+' (build metadata such as +26.3) is ignored.
     */
    fun compare(a: String, b: String): Int {
        val (aNums, aPre) = split(a)
        val (bNums, bPre) = split(b)
        for (i in 0 until maxOf(aNums.size, bNums.size)) {
            val c = (aNums.getOrElse(i) { 0 }).compareTo(bNums.getOrElse(i) { 0 })
            if (c != 0) return c
        }
        return when {
            aPre == bPre -> 0
            aPre == null -> 1
            bPre == null -> -1
            else -> aPre.compareTo(bPre)
        }
    }

    fun isNewer(candidate: String, current: String): Boolean = compare(candidate, current) > 0

    private fun split(v: String): Pair<List<Int>, String?> {
        val core = v.trim().removePrefix("v").substringBefore('+')
        val pre = core.substringAfter('-', "").ifEmpty { null }
        val nums = core.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        return nums to pre
    }

    /**
     * The mod jar to download from a release. Skips sources jars. When a release carries one jar per
     * Minecraft version, the one whose name contains [mcVersion] wins.
     */
    fun pickJar(release: Release, mcVersion: String): ReleaseAsset? {
        val jars = release.assets.filter {
            it.name.endsWith(".jar") && !it.name.endsWith("-sources.jar") && it.url.startsWith("https://")
        }
        if (jars.size <= 1) return jars.firstOrNull()
        // Several jars and none for this Minecraft version: better to download nothing than the wrong one.
        return jars.firstOrNull { it.name.contains(mcVersion) }
    }
}
