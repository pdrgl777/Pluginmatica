// Extensão do Geyser (vai em plugins/Geyser-Spigot/extensions). Registra a entidade dos blocos
// fantasmas e leva junto o pacote de textura gerado por tools/gen_bedrock_ghosts.py.
plugins {
    java
}

group = rootProject.group
version = rootProject.version

repositories {
    mavenCentral()
    maven("https://repo.opencollab.dev/main/")
}

dependencies {
    compileOnly("org.geysermc.geyser:api:2.12.1-SNAPSHOT") { isTransitive = false }
    compileOnly("org.geysermc.api:base-api:1.0.3") { isTransitive = false }
    compileOnly("org.geysermc.event:events:1.1-SNAPSHOT") { isTransitive = false }
    compileOnly("org.geysermc.cumulus:cumulus:1.1.2") { isTransitive = false }
    compileOnly("org.checkerframework:checker-qual:3.19.0")
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(21) // o Geyser roda em Java 21+
}

// O pacote vira um .mcpack (zip) dentro do jar; a extensão copia ele pra pasta dela ao iniciar.
val ghostPack by tasks.registering(Zip::class) {
    from("src/main/pack")
    archiveFileName.set("pluginmatica_ghosts.mcpack")
    destinationDirectory.set(layout.buildDirectory.dir("pack"))
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}

tasks.processResources {
    val props = mapOf("version" to project.version)
    inputs.properties(props)
    filesMatching("extension.yml") {
        expand(props)
    }
    from(ghostPack)
}

tasks.jar {
    archiveFileName.set("Pluginmatica-Geyser-${project.version}.jar")
}
