package io.github.blazepack.f7guide.gear

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.mojang.serialization.JsonOps
import io.github.blazepack.f7guide.Config
import io.github.blazepack.f7guide.F7GuideMod
import io.github.blazepack.f7guide.core.gear.ItemRecord
import io.github.blazepack.f7guide.core.gear.PlayerLoadout
import io.github.blazepack.f7guide.core.gear.ProfileParser
import io.github.blazepack.f7guide.core.gear.Stats
import net.minecraft.nbt.NbtAccounter
import net.minecraft.nbt.NbtIo
import net.minecraft.nbt.NbtOps
import java.io.ByteArrayInputStream
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.Base64
import java.util.UUID
import java.util.concurrent.CompletableFuture

/**
 * Reads your whole SkyBlock profile from the Hypixel API, the way profile viewers do: every
 * container (wardrobe, ender chest, backpacks, accessory bag...), pets, Catacombs and Magical Power.
 *
 * Hypixel's API policy doesn't let public mods ask players for keys, so released builds will call
 * the mod's own proxy at `apiUrl` (it holds the production key). Until that exists, the developer
 * can test with their own development key in config/f7guide.json (`apiKey`); players are never
 * asked for one.
 * Read-only: one GET request, nothing is sent to the Minecraft server.
 */
object ProfileApi {
    enum class State { IDLE, LOADING, OK, ERROR }

    @Volatile var state = State.IDLE
        private set
    /** What to tell the player: profile name on success, the problem otherwise. */
    @Volatile var message: String = "Not loaded yet"
        private set
    @Volatile var loadedAt: Long = 0
        private set

    private val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()

    /** Something to fetch with: a key, or a proxy that doesn't need one. */
    fun configured(): Boolean = !base().contains("api.hypixel.net") || !F7GuideMod.config.apiKey.isNullOrBlank()

    /**
     * A dev key (developer testing) goes straight to Hypixel. Without one, always the proxy, even
     * if an older config still says api.hypixel.net (that used to be the default).
     */
    private fun base(): String {
        val c = F7GuideMod.config
        val custom = c.apiUrl.takeIf { it.isNotBlank() && !it.contains("api.hypixel.net") && it != Config.PROXY_URL }
        val url = custom ?: if (!c.apiKey.isNullOrBlank()) Config.HYPIXEL_URL else Config.PROXY_URL
        return url.trimEnd('/') + "/"
    }

    /** Fetch unless a fetch is running or the last good one is younger than [maxAgeMs]. */
    fun refresh(maxAgeMs: Long = 60_000, tell: Boolean = false, uuid: UUID? = F7GuideMod.mc.player?.uuid) {
        if (state == State.LOADING) return
        if (state == State.OK && System.currentTimeMillis() - loadedAt < maxAgeMs) return
        if (!configured()) {
            state = State.ERROR
            message = "Profile API isn't set up"
            if (tell) say(message, false)
            return
        }
        if (uuid == null) return
        state = State.LOADING
        message = "Loading profile..."
        val c = F7GuideMod.config
        val base = base()
        val direct = base.contains("api.hypixel.net")
        val key = c.apiKey?.trim()

        CompletableFuture.supplyAsync {
            val result: Result = try {
                val resp = if (direct) send(base + "skyblock/profiles?uuid=" + uuid.toString().replace("-", ""), mapOf("API-Key" to (key ?: "")))
                else viaProxy(base)
                when (resp.statusCode()) {
                    200 -> parse(JsonParser.parseString(resp.body()).asJsonObject, uuid)
                    403 -> Result.Fail(if (direct) "API key rejected. Dev keys expire after 3 days." else "The server refused the request")
                    429 -> Result.Fail("Too many requests, try again in a minute.")
                    else -> Result.Fail(cause(resp.body()) ?: "API answered ${resp.statusCode()}")
                }
            } catch (e: Exception) {
                F7GuideMod.logger.warn("Profile API read failed", e)
                Result.Fail("Couldn't read the profile (${e.message ?: e.javaClass.simpleName})")
            }
            result
        }.thenAccept { result -> F7GuideMod.mc.execute { apply(result); if (tell) say(message, state == State.OK) } }
    }

    private fun send(url: String, headers: Map<String, String>): HttpResponse<String> {
        val b = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(20)).header("User-Agent", "f7guide")
        headers.forEach { (k, v) -> if (v.isNotEmpty()) b.header(k, v) }
        return http.send(b.GET().build(), HttpResponse.BodyHandlers.ofString())
    }

    // Proxy login: a token from last time, else prove who we are the way joining a server does.
    @Volatile private var token: String? = null
    @Volatile private var tokenUntil = 0L

    private fun viaProxy(base: String): HttpResponse<String> {
        val url = base + "v1/profiles"
        val t = token
        if (t != null && System.currentTimeMillis() < tokenUntil - 60_000) {
            val r = send(url, mapOf("x-f7-token" to t))
            if (r.statusCode() != 401) return r
        }
        // Mojang joinServer with a random server id: the proxy then asks Mojang's hasJoined to
        // confirm it's really this player. The session token itself never leaves the game.
        val mc = F7GuideMod.mc
        val user = mc.user
        val serverId = UUID.randomUUID().toString().replace("-", "")
        mc.services().sessionService().joinServer(user.profileId, user.accessToken, serverId)
        val r = send(url, mapOf("x-f7-username" to user.name, "x-f7-serverid" to serverId))
        r.headers().firstValue("x-f7-token").ifPresent { tok ->
            token = tok
            tokenUntil = r.headers().firstValue("x-f7-expires").map { it.toLongOrNull() }.orElse(null)
                ?: (System.currentTimeMillis() + 55 * 60_000)
        }
        return r
    }

    private fun cause(body: String): String? = try {
        JsonParser.parseString(body).asJsonObject.get("cause")?.asString
    } catch (_: Exception) { null }

    private sealed class Result {
        class Fail(val why: String) : Result()
        class Ok(
            val profile: String,
            val byLabel: Map<String, List<ItemRecord>>,
            val stats: Map<String, Int>,
            val inventoryApi: Boolean,
            val loadouts: List<PlayerLoadout>,
        ) : Result()
    }

    /** Runs off the client thread: decoding a big profile takes a moment. */
    private fun parse(response: JsonObject, uuid: UUID): Result {
        val member = ProfileParser.selectedMember(response, uuid.toString())
            ?: return Result.Fail("No SkyBlock profile found for you")
        val byLabel = linkedMapOf<String, MutableList<ItemRecord>>()
        for ((label, data) in ProfileParser.containerData(member)) {
            val decoded = decode(data) ?: continue
            byLabel.getOrPut(label) { mutableListOf() } += ProfileParser.items(decoded, label)
        }
        val lo = ProfileParser.loadouts(member, ::decode)
        if (lo.items.isNotEmpty()) byLabel.getOrPut("Wardrobe") { mutableListOf() } += lo.items
        val pets = ProfileParser.pets(member)
        if (pets.isNotEmpty()) byLabel["Pets"] = pets.toMutableList()
        val stats = buildMap {
            ProfileParser.catacombsLevel(member)?.let { put(Stats.CATACOMBS, it) }
            ProfileParser.magicalPower(member)?.let { put(Stats.MAGICAL_POWER, it) }
        }
        F7GuideMod.logger.info("Profile API: containers {}, loadouts {}", byLabel.mapValues { it.value.size }, lo.loadouts.map { it.name })
        return Result.Ok(ProfileParser.profileName(response) ?: "profile", byLabel, stats, ProfileParser.inventoryApiOn(member), lo.loadouts)
    }

    /** base64 -> gzipped NBT -> JSON with the root list "i". */
    private fun decode(data: String): JsonObject? = try {
        val bytes = Base64.getDecoder().decode(data)
        val tag = NbtIo.readCompressed(ByteArrayInputStream(bytes), NbtAccounter.unlimitedHeap())
        NbtOps.INSTANCE.convertTo(JsonOps.INSTANCE, tag) as? JsonObject
    } catch (e: Exception) {
        F7GuideMod.logger.warn("Could not decode an item container from the API", e)
        null
    }

    private fun say(text: String, ok: Boolean) {
        F7GuideMod.mc.player?.sendSystemMessage(net.minecraft.network.chat.Component.literal("§6[F7 Guide] " + (if (ok) "§a" else "§c") + text))
    }

    private fun apply(r: Result) {
        when (r) {
            is Result.Fail -> {
                state = State.ERROR
                message = r.why
            }
            is Result.Ok -> {
                ItemScanner.putApi(r.byLabel, r.stats, r.loadouts)
                state = State.OK
                loadedAt = System.currentTimeMillis()
                message = if (r.inventoryApi) "Loaded ${r.profile}"
                else "Loaded ${r.profile}, but its Inventory API is off (SkyBlock Menu > Settings > API Settings)"
            }
        }
    }
}
