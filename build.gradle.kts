import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    kotlin("jvm") version "2.5.0" apply false
    kotlin("plugin.allopen") version "2.5.0" apply false
    kotlin("plugin.serialization") version "2.5.0" apply false
    id("io.quarkus") version "4.0.2.1" apply false
}

allprojects {
    group = "dev.koshkavach"
    version = "0.1.0"
}

subprojects {
    apply(plugin = "jacoco")
    extensions.configure<JacocoPluginExtension> { toolVersion = "0.8.14" }
    tasks.withType<JacocoReport>().configureEach {
        dependsOn(tasks.named("test"))
        reports { xml.required.set(true); html.required.set(true) }
    }

    repositories {
        mavenCentral()
    }

    plugins.withId("org.jetbrains.kotlin.jvm") {
        extensions.configure<KotlinJvmProjectExtension> {
            jvmToolchain(25)
        }
        tasks.withType<KotlinCompile>().configureEach {
            compilerOptions {
                jvmTarget.set(JvmTarget.JVM_25)
                javaParameters.set(true)
                allWarningsAsErrors.set(true)
            }
        }
        tasks.withType<Test>().configureEach {
            useJUnitPlatform()
        }
    }
}

tasks.register("run") {
    dependsOn(":app:quarkusDev")
}

tasks.register("packageApp") {
    dependsOn(":app:quarkusBuild")
}

// A complete fast-jar distribution, bound to one exact artifact by the assurance harness.
tasks.register<Zip>("assuranceBundle") {
    dependsOn(":app:quarkusBuild")
    from(project(":app").layout.buildDirectory.dir("quarkus-app"))
    destinationDirectory.set(layout.buildDirectory.dir("distributions"))
    archiveFileName.set("koshkavach.zip")
}
