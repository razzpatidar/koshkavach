plugins {
    kotlin("jvm")
    kotlin("plugin.serialization")
}

val quarkusPlatformGroupId: String by project
val quarkusPlatformArtifactId: String by project
val quarkusPlatformVersion: String by project

dependencies {
    implementation(enforcedPlatform("$quarkusPlatformGroupId:$quarkusPlatformArtifactId:$quarkusPlatformVersion"))
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json")
    implementation("org.apache.commons:commons-csv:1.14.1")

    testImplementation(kotlin("test"))
}
