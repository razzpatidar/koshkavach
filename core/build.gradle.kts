plugins {
    kotlin("jvm")
    kotlin("plugin.serialization")
}

val quarkusPlatformGroupId = project.property("quarkusPlatformGroupId") as String
val quarkusPlatformArtifactId = project.property("quarkusPlatformArtifactId") as String
val quarkusPlatformVersion = project.property("quarkusPlatformVersion") as String

dependencies {
    implementation(enforcedPlatform("$quarkusPlatformGroupId:$quarkusPlatformArtifactId:$quarkusPlatformVersion"))
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json")
    implementation("org.apache.commons:commons-csv:1.14.1")

    testImplementation(kotlin("test"))
}

// A separate uninstrumented JVM gives comparisons with the original baseline equal conditions.
tasks.register<Test>("benchmark") {
    testClassesDirs = sourceSets["test"].output.classesDirs
    classpath = sourceSets["test"].runtimeClasspath
    filter { includeTestsMatching("*PerformanceTest") }
    extensions.configure<JacocoTaskExtension> { isEnabled = false }
    outputs.upToDateWhen { false }
}
