package io.github.blazepack.f7guide.boot

import java.net.URL
import java.net.URLClassLoader
import java.nio.file.Path
import java.util.Collections
import java.util.Enumeration

/**
 * Loads the guide's code from a newer jar, child first: classes in the mod's packages (except the
 * loader's own `boot` and `mixin` packages) and the jar's resources come from [jar]; everything
 * else (Minecraft, Fabric API, Kotlin, Gson) comes from the game's class loader.
 *
 * Minecraft 26.x is not obfuscated, so the new jar's references to Minecraft classes resolve as is.
 */
class ModuleClassLoader(jar: Path, parent: ClassLoader) :
    URLClassLoader("f7guide-live", arrayOf(jar.toUri().toURL()), parent) {

    companion object {
        private const val ROOT = "io.github.blazepack.f7guide."

        fun isModuleClass(name: String): Boolean =
            name.startsWith(ROOT) && !name.startsWith(ROOT + "boot.") && !name.startsWith(ROOT + "mixin.")
    }

    override fun loadClass(name: String, resolve: Boolean): Class<*> {
        if (!isModuleClass(name)) return super.loadClass(name, resolve)
        synchronized(getClassLoadingLock(name)) {
            val c = findLoadedClass(name) ?: findClass(name)
            if (resolve) resolveClass(c)
            return c
        }
    }

    override fun getResource(name: String): URL? = findResource(name) ?: parent.getResource(name)

    override fun getResources(name: String): Enumeration<URL> {
        val own = Collections.list(findResources(name))
        val rest = Collections.list(parent.getResources(name))
        return Collections.enumeration(own + rest)
    }
}
