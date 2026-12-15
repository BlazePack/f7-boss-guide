package io.github.blazepack.f7guide.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReleasesTest {
    private val json = """
        {
          "tag_name": "v0.2.0",
          "prerelease": false,
          "assets": [
            { "name": "f7-boss-guide-0.2.0-sources.jar", "size": 10, "digest": "sha256:AA",
              "browser_download_url": "https://github.com/BlazePack/f7-boss-guide/releases/download/v0.2.0/f7-boss-guide-0.2.0-sources.jar" },
            { "name": "f7-boss-guide-0.2.0.jar", "size": 1234, "digest": "sha256:ABCDEF",
              "browser_download_url": "https://github.com/BlazePack/f7-boss-guide/releases/download/v0.2.0/f7-boss-guide-0.2.0.jar" }
          ]
        }
    """.trimIndent()

    @Test
    fun `parses tag, assets and digest`() {
        val r = Releases.parse(json.reader())
        assertEquals("0.2.0", r.version)
        assertEquals(2, r.assets.size)
        assertEquals("abcdef", r.assets[1].sha256)
        assertEquals(1234, r.assets[1].size)
    }

    @Test
    fun `picks the mod jar, not the sources jar`() {
        val jar = Releases.pickJar(Releases.parse(json.reader()), "26.3")
        assertEquals("f7-boss-guide-0.2.0.jar", jar?.name)
    }

    @Test
    fun `with one jar per Minecraft version, picks the running one`() {
        fun asset(n: String) = ReleaseAsset(n, "https://example.invalid/$n", 1, null)
        val r = Release("v1.0.0", "1.0.0", false, listOf(
            asset("f7-boss-guide-1.0.0+26.2.jar"), asset("f7-boss-guide-1.0.0+26.3.jar"), asset("f7-boss-guide-1.0.0+26.4.jar"),
        ))
        assertEquals("f7-boss-guide-1.0.0+26.3.jar", Releases.pickJar(r, "26.3")?.name)
        assertNull(Releases.pickJar(r, "26.5"))
    }

    @Test
    fun `compares versions number by number`() {
        assertTrue(Releases.isNewer("0.10.0", "0.9.9"))
        assertTrue(Releases.isNewer("v0.0.2", "0.0.1"))
        assertTrue(Releases.isNewer("1.0.0", "1.0.0-beta.2"))
        assertTrue(Releases.isNewer("1.0.1", "1.0"))
        assertFalse(Releases.isNewer("0.0.1", "0.0.1"))
        assertFalse(Releases.isNewer("0.0.1+26.3", "0.0.1"))
        assertFalse(Releases.isNewer("0.1.0", "0.2.0"))
    }
}
