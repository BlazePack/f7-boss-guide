import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("net.fabricmc.fabric-loom")
    kotlin("jvm")
}

group = property("maven_group") as String
version = property("mod_version") as String

base {
    archivesName.set(property("archives_base_name") as String)
}

repositories {
    mavenCentral()
    maven("https://pkgs.dev.azure.com/djtheredstoner/DevAuth/_packaging/public/maven/v1")
}

dependencies {
    minecraft("com.mojang:minecraft:${property("minecraft_version")}")
    implementation("net.fabricmc:fabric-loader:${property("loader_version")}")
    implementation("net.fabricmc:fabric-language-kotlin:${property("fabric_kotlin_version")}")
    implementation("net.fabricmc.fabric-api:fabric-api:${property("fabric_api_version")}")

    // Log in with your real account in the dev client (see README).
    runtimeOnly("me.djtheredstoner:DevAuth-fabric:${property("devauth_version")}")

    implementation(project(":core"))
}

// core is packed into the mod jar as plain classes (not a nested jar) so /f7guide update can load
// a newer copy of it live, from the downloaded jar (see boot/ModuleClassLoader.kt).
evaluationDependsOn(":core")

loom {
    runConfigs.named("client") {
        generateRunConfig.set(true)
        jvmArguments.addAll("-Ddevauth.enabled=true", "-Ddevauth.account=main")
    }
    runConfigs.named("server") {
        generateRunConfig.set(false)
    }
}

tasks {
    jar {
        from(project(":core").the<SourceSetContainer>()["main"].output)
    }

    processResources {
        inputs.properties(project.properties.filterValues { it is String })
        filesMatching("fabric.mod.json") {
            expand(project.properties)
        }
    }

    compileKotlin {
        compilerOptions {
            jvmTarget = JvmTarget.JVM_25
        }
    }

    compileJava {
        sourceCompatibility = "25"
        targetCompatibility = "25"
        options.encoding = "UTF-8"
    }
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
    }
    withSourcesJar()
}
