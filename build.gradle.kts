import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    kotlin("jvm") version "2.4.20" apply false
    kotlin("plugin.allopen") version "2.4.20" apply false
    kotlin("plugin.serialization") version "2.4.20" apply false
    id("io.quarkus") version "4.0.1" apply false
}

allprojects {
    group = "dev.koshkavach"
    version = "0.1.0"
}

subprojects {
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
