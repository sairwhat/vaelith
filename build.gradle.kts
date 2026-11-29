plugins {
    java
}

group = "io.github.sairwhat"
version = "0.1.0-SNAPSHOT"

repositories {
    maven("https://repo.papermc.io/repository/maven-public/") {
        name = "papermc"
    }
    mavenCentral()
}

dependencies {
    compileOnly(libs.paper.api)
}

dependencyLocking {
    lockAllConfigurations()
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(21))
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(21)
    options.encoding = "UTF-8"
}

val pluginVersion = project.version.toString()

tasks.processResources {
    filteringCharset = "UTF-8"
    filesMatching("plugin.yml") {
        expand("version" to pluginVersion)
    }
}
