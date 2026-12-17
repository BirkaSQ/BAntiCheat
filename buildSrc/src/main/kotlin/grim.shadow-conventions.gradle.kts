import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar
import versioning.BuildConfig

plugins {
    id("com.gradleup.shadow")
}

tasks.named<ShadowJar>("shadowJar") {
    minimize {
        // adventure's DataComponentValueConverter gson provider is only referenced via
        // ServiceLoader, so minimize() strips it and adventure's static init then throws
        // (ServiceConfigurationError) on enable. Keep the gson serializer's classes.
        exclude(dependency("net.kyori:adventure-text-serializer-gson:.*"))
        // slf4j-jdk14's provider is reached only through ServiceLoader, so minimize()
        // drops it and the shaded slf4j goes back to printing that it found no providers.
        exclude(dependency("org.slf4j:slf4j-jdk14:.*"))
    }
    archiveFileName = "${rootProject.name}-${project.name}-${rootProject.version}.jar"
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE

    if (BuildConfig.relocate) {
        if (BuildConfig.shadePE) {
            relocate("io.github.retrooper.packetevents", "ru.BirkaSQ.shaded.io.github.retrooper.packetevents")
            relocate("com.github.retrooper.packetevents", "ru.BirkaSQ.shaded.com.github.retrooper.packetevents")
            relocate("net.kyori", "ru.BirkaSQ.shaded.kyori") // use PE's built-in adventure instead when not shading PE
        }
        relocate("club.minnced", "ru.BirkaSQ.shaded.discord-webhooks")
        relocate("org.slf4j", "ru.BirkaSQ.shaded.slf4j") // Required by HikariCP; slf4j-jdk14 ships beside it as the provider
        relocate("github.scarsz.configuralize", "ru.BirkaSQ.shaded.configuralize")
        relocate("com.github.puregero", "ru.BirkaSQ.shaded.com.github.puregero")
        relocate("com.google.code.gson", "ru.BirkaSQ.shaded.gson")
        relocate("alexh", "ru.BirkaSQ.shaded.maps")
        relocate("it.unimi.dsi.fastutil", "ru.BirkaSQ.shaded.fastutil")
        relocate("okhttp3", "ru.BirkaSQ.shaded.okhttp3")
        relocate("okio", "ru.BirkaSQ.shaded.okio")
        relocate("org.yaml.snakeyaml", "ru.BirkaSQ.shaded.snakeyaml")
        relocate("org.json", "ru.BirkaSQ.shaded.json")
        relocate("org.intellij", "ru.BirkaSQ.shaded.intellij")
        relocate("org.jetbrains", "ru.BirkaSQ.shaded.jetbrains")
        relocate("org.incendo", "ru.BirkaSQ.shaded.incendo")
        relocate("io.leangen.geantyref", "ru.BirkaSQ.shaded.geantyref") // Required by cloud
        relocate("com.zaxxer", "ru.BirkaSQ.shaded.zaxxer") // Database history
    }
    mergeServiceFiles()
}

tasks.named("assemble") {
    dependsOn(tasks.named("shadowJar"))
}
