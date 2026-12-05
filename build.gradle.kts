plugins {
    java
}

group = "dev.mimic"
version = "1.2.0"

repositories {
    mavenCentral()
    maven("https://repo.purpurmc.org/snapshots")              // Purpur API
    maven("https://repo.papermc.io/repository/maven-public/") // Paper (транзитивно)
    maven("https://maven.maxhenkel.de/repository/public")     // Simple Voice Chat API
    maven("https://repo.codemc.org/repository/maven-public/") // SkinsRestorer API
}

dependencies {
    // Последняя сборка Purpur API для 26.3
    compileOnly("org.purpurmc.purpur:purpur-api:26.3.build.+")
    compileOnly("de.maxhenkel.voicechat:voicechat-api:2.5.0")
    compileOnly("net.skinsrestorer:skinsrestorer-api:15.12.6")
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
}

tasks.withType<JavaCompile> {
    options.encoding = "UTF-8"
    options.release.set(25)
}

tasks.processResources {
    filesMatching("plugin.yml") {
        expand("version" to project.version)
    }
}
