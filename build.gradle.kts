plugins {
    java
}

group = "io.github.pdrgl777"
version = "0.7.0"

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://repo.opencollab.dev/main/")
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:26.3.build.263-stable")

    // Só pra compilar a ponte dos fantasmas do Bedrock (GeyserGhosts). Em tempo de execução as classes
    // vêm do plugin Geyser-Spigot; sem ele o plugin funciona normal, só usa pontinhos no Bedrock.
    compileOnly("org.geysermc.geyser:core:2.12.1-SNAPSHOT") { isTransitive = false }
    compileOnly("org.geysermc.geyser:api:2.12.1-SNAPSHOT") { isTransitive = false }
    compileOnly("org.geysermc.api:base-api:1.0.3") { isTransitive = false }
    compileOnly("org.geysermc.cumulus:cumulus:1.1.2") { isTransitive = false }
    compileOnly("org.geysermc.event:events:1.1-SNAPSHOT") { isTransitive = false }
    compileOnly("org.cloudburstmc.protocol:bedrock-codec:3.0.0.Beta15-SNAPSHOT") { isTransitive = false }
    compileOnly("org.cloudburstmc.protocol:common:3.0.0.Beta15-SNAPSHOT") { isTransitive = false }
    compileOnly("org.cloudburstmc.math:api:2.0") { isTransitive = false }
    compileOnly("org.cloudburstmc:nbt:3.1.0.Final") { isTransitive = false }

    testImplementation("io.papermc.paper:paper-api:26.3.build.263-stable")
    testImplementation(platform("org.junit:junit-bom:5.13.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(25)
}

tasks.processResources {
    val props = mapOf("version" to project.version)
    inputs.properties(props)
    filesMatching("plugin.yml") {
        expand(props)
    }
}
