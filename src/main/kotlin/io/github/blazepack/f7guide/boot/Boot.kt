package io.github.blazepack.f7guide.boot

import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.context.CommandContext
import com.mojang.brigadier.exceptions.CommandSyntaxException
import net.fabricmc.api.ClientModInitializer
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback
import net.fabricmc.fabric.api.client.command.v2.ClientCommands.argument
import net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import org.slf4j.LoggerFactory
import java.nio.file.Path

/**
 * The loader: Fabric's entry point. It registers every event once and forwards it to the current
 * [GuideModule], which `/f7guide update` can replace while the game runs.
 *
 * This package and the mixins are the only code that cannot be swapped live, so they stay thin.
 */
object Boot : ClientModInitializer {
    const val MOD_ID = "f7guide"
    private const val MODULE_CLASS = "io.github.blazepack.f7guide.GuideModuleImpl"

    val logger = LoggerFactory.getLogger("f7guide-loader")

    /** Version of the guide code running now (changes after a live update). */
    @Volatile
    var version: String = "?"
        private set

    @Volatile
    private var module: GuideModule? = null
    private var liveLoader: ModuleClassLoader? = null

    /** The jar Fabric loaded at startup, or null in a dev run (classes folders). */
    val installedJar: Path? by lazy {
        FabricLoader.getInstance().getModContainer(MOD_ID).orElse(null)
            ?.origin?.let { runCatching { it.paths }.getOrNull() }
            ?.firstOrNull { it.fileName.toString().endsWith(".jar") }
    }

    override fun onInitializeClient() {
        version = FabricLoader.getInstance().getModContainer(MOD_ID).map { it.metadata.version.friendlyString }.orElse("?")
        Updater.cleanUpOldDownloads()
        UiPipelines.init()
        WorldPipelines.init()

        val first = Class.forName(MODULE_CLASS, true, Boot::class.java.classLoader)
            .getDeclaredConstructor().newInstance() as GuideModule
        first.start(version)
        module = first

        ClientReceiveMessageEvents.GAME.register { message, overlay ->
            if (!overlay) forward("chat") { it.onChat(message.string) }
        }
        ClientTickEvents.END_CLIENT_TICK.register { _ -> forward("tick") { it.onClientTick() } }
        ClientPlayConnectionEvents.JOIN.register { _, _, _ ->
            forward("join") { it.onJoin() }
            Updater.checkOnJoin()
        }
        ClientPlayConnectionEvents.DISCONNECT.register { _, _ -> forward("disconnect") { it.onDisconnect() } }
        HudElementRegistry.attachElementBefore(
            VanillaHudElements.SLEEP,
            Identifier.fromNamespaceAndPath(MOD_ID, "guide_hud"),
        ) { graphics, delta -> forward("hud") { it.renderHud(graphics, delta) } }
        LevelRenderEvents.COLLECT_SUBMITS.register { context -> forward("render") { it.renderWorld(context) } }
        registerCommands()

        logger.info("F7 Boss Guide {} loaded", version)
    }

    /** Called by the ping mixin on the network thread. */
    @JvmStatic
    fun onServerPing() = forward("ping") { it.onServerPing() }

    private var lastError = 0L

    /** A bug in the guide code must never crash the game; log it (at most every 10 s) and go on. */
    private inline fun forward(what: String, action: (GuideModule) -> Unit) {
        val m = module ?: return
        try {
            action(m)
        } catch (e: Throwable) {
            if (e is VirtualMachineError) throw e
            val now = System.currentTimeMillis()
            if (now - lastError > 10_000) {
                lastError = now
                logger.error("F7 Guide failed in {}", what, e)
            }
        }
    }

    /**
     * Replaces the running guide code with the one in [jar]. Must run on the client thread.
     * Returns null on success, or why it failed (the old code keeps running then).
     */
    fun swapTo(jar: Path, newVersion: String): String? {
        val old = module ?: return "Guide not running"
        val loader = ModuleClassLoader(jar, Boot::class.java.classLoader)
        val next = try {
            (loader.loadClass(MODULE_CLASS).getDeclaredConstructor().newInstance() as GuideModule).also { it.start(newVersion) }
        } catch (e: Throwable) {
            logger.error("Could not start F7 Guide {} from {}", newVersion, jar, e)
            runCatching { loader.close() }
            return e.toString()
        }

        val state = runCatching { old.exportState() }.getOrElse { emptyMap() }
        runCatching { old.stop() }.onFailure { logger.warn("Old guide did not stop cleanly", it) }
        module = next
        version = newVersion
        runCatching { next.importState(state) }.onFailure { logger.warn("Could not carry state over", it) }

        // Every old class the old module needed is loaded by now; nothing references it any more.
        liveLoader?.let { runCatching { it.close() } }
        liveLoader = loader
        logger.info("F7 Guide swapped to {} from {}", newVersion, jar)
        return null
    }

    /**
     * `/f7guide update` lives here because it has to outlive the code it replaces. Every other
     * `/f7guide ...` is passed to the current module's own command tree, so a live update brings
     * its new commands with it.
     */
    private fun registerCommands() {
        ClientCommandRegistrationCallback.EVENT.register { dispatcher, _ ->
            dispatcher.register(
                literal("f7guide")
                    .executes { passOn(it, "f7guide") }
                    .then(literal("update")
                        .executes { Updater.update(it.source); 1 }
                        .then(literal("check").executes { Updater.check(it.source, quietIfCurrent = false); 1 }))
                    .then(argument("args", StringArgumentType.greedyString())
                        .suggests { ctx, builder ->
                            // The chat box hands over "/f7guide ...", slash included, with positions counted
                            // from the slash. Ask the guide's own tree about "f7guide <rest>" and shift its
                            // suggestions back to where <rest> starts in the chat box.
                            val inner = module?.commands() ?: return@suggests builder.buildFuture()
                            val prefix = "f7guide "
                            val line = prefix + builder.remaining
                            val shift = builder.start - prefix.length
                            inner.getCompletionSuggestions(inner.parse(line, ctx.source), line.length).thenApply { found ->
                                val out = builder.createOffset(builder.start)
                                for (s in found.list) {
                                    val b = builder.createOffset(s.range.start + shift)
                                    b.suggest(s.text, s.tooltip)
                                    out.add(b)
                                }
                                out.build()
                            }
                        }
                        .executes { passOn(it, it.input) })
            )
        }
    }

    private fun passOn(ctx: CommandContext<FabricClientCommandSource>, input: String): Int {
        val inner = module?.commands() ?: return 0
        return try {
            inner.execute(input.removePrefix("/"), ctx.source)
        } catch (e: CommandSyntaxException) {
            ctx.source.sendError(Component.literal(e.message ?: "Bad command"))
            0
        } catch (e: Exception) {
            logger.error("/{} failed", input, e)
            ctx.source.sendError(Component.literal("That command failed: $e"))
            0
        }
    }
}
