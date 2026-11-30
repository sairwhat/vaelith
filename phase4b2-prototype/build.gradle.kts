plugins {
    java
}

group = "io.github.sairwhat.vaelith.prototype"
version = "0.1.0"

repositories {
    maven("https://repo.papermc.io/repository/maven-public/")
    mavenCentral()
}

val mainSourceSet = sourceSets.getByName("main")
val proxySourceSet = sourceSets.create("proxy") {
    compileClasspath += mainSourceSet.output
    runtimeClasspath += output + compileClasspath
}
val backendSourceSet = sourceSets.create("backend") {
    compileClasspath += mainSourceSet.output
    runtimeClasspath += output + compileClasspath
}

dependencies {
    add("proxyCompileOnly", "com.velocitypowered:velocity-api:4.3.1")
    add("proxyAnnotationProcessor", "com.velocitypowered:velocity-api:4.3.1")
    add("backendCompileOnly", "io.papermc.paper:paper-api:1.21.11-R0.1-20260511.115010-91")
    testImplementation("org.junit.jupiter:junit-jupiter:5.13.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.13.4")
}

configurations.matching {
    it.name == "proxyCompileClasspath" || it.name == "proxyAnnotationProcessor"
}.configureEach {
    attributes.attribute(
        org.gradle.api.attributes.java.TargetJvmVersion.TARGET_JVM_VERSION_ATTRIBUTE,
        25
    )
    resolutionStrategy.eachDependency {
        if (requested.group == "com.velocitypowered" && requested.name == "velocity-brigadier") {
            useVersion("1.0.0-20261110.144108-12")
            because("Pin Velocity 4.3.1's transitive snapshot dependency to its published immutable build")
        }
    }
}

dependencyLocking {
    lockAllConfigurations()
    // Paper's timestamped immutable snapshot is canonicalized to the mutable
    // -SNAPSHOT base version in Gradle lock state. Pin its exact coordinate above.
    ignoredDependencies.add("io.papermc.paper:paper-api")
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(21))
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(21)
    options.encoding = "UTF-8"
}

tasks.named<JavaCompile>("compileProxyJava") {
    javaCompiler.set(javaToolchains.compilerFor {
        languageVersion.set(JavaLanguageVersion.of(25))
    })
    options.release.set(25)
    options.compilerArgs.add("-Xlint:deprecation")
}

tasks.test {
    useJUnitPlatform()
}

tasks.register<Jar>("proxyJar") {
    dependsOn(tasks.named("proxyClasses"))
    archiveClassifier.set("proxy")
    from(mainSourceSet.output, proxySourceSet.output)
}

tasks.register<Jar>("backendJar") {
    dependsOn(tasks.named("backendClasses"))
    archiveClassifier.set("backend")
    from(mainSourceSet.output, backendSourceSet.output)
}

tasks.named("check") {
    dependsOn(tasks.named("proxyClasses"), tasks.named("backendClasses"))
}
