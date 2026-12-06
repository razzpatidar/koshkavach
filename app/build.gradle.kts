plugins {
    kotlin("jvm")
    kotlin("plugin.allopen")
    kotlin("plugin.serialization")
    id("io.quarkus")
}

val quarkusPlatformGroupId = project.property("quarkusPlatformGroupId") as String
val quarkusPlatformArtifactId = project.property("quarkusPlatformArtifactId") as String
val quarkusPlatformVersion = project.property("quarkusPlatformVersion") as String

dependencies {
    implementation(project(":core"))
    implementation(platform("software.amazon.awssdk:bom:2.54.19"))
    implementation("software.amazon.awssdk:dynamodb")
    implementation("software.amazon.awssdk:s3")
    implementation("software.amazon.awssdk:sns")
    implementation("software.amazon.awssdk:url-connection-client")
    testImplementation("software.amazon.awssdk:sqs")
    testImplementation("software.amazon.awssdk:cloudformation")
    implementation(enforcedPlatform("$quarkusPlatformGroupId:$quarkusPlatformArtifactId:$quarkusPlatformVersion"))
    implementation("io.quarkus:quarkus-kotlin")
    implementation("io.quarkus:quarkus-rest")
    implementation("io.quarkus:quarkus-rest-kotlin-serialization")
    implementation("io.quarkus:quarkus-scheduler")

    testImplementation(kotlin("test"))
    testImplementation("io.quarkus:quarkus-junit")
    testImplementation("io.rest-assured:rest-assured")
}

allOpen {
    annotation("jakarta.ws.rs.Path")
    annotation("jakarta.ws.rs.ext.Provider")
    annotation("jakarta.enterprise.context.ApplicationScoped")
    annotation("jakarta.inject.Singleton")
    annotation("io.quarkus.test.junit.QuarkusTest")
}

tasks.withType<Test> {
    systemProperty("java.util.logging.manager", "org.jboss.logmanager.LogManager")
}

// Explicit integration target: never silently skips when the emulator is unavailable.
tasks.named<Test>("test") { exclude("**/AwsIntegrationTest.class") }
tasks.register<Test>("localstackTest") {
    dependsOn("quarkusBuild")
    testClassesDirs = sourceSets["test"].output.classesDirs
    classpath = sourceSets["test"].runtimeClasspath
    filter { includeTestsMatching("*AwsIntegrationTest") }
    systemProperty("kavach.test.endpoint", providers.gradleProperty("localstackEndpoint").orElse("http://127.0.0.1:4566").get())
    systemProperty("kavach.project.root", rootProject.projectDir.absolutePath)
    outputs.upToDateWhen { false }
}

tasks.register<Test>("faultTest") {
    testClassesDirs = sourceSets["test"].output.classesDirs
    classpath = sourceSets["test"].runtimeClasspath
    filter { includeTestsMatching("*AwsFailureTest") }
    outputs.upToDateWhen { false }
}

tasks.named<JacocoReport>("jacocoTestReport") {
    dependsOn(tasks.named("localstackTest"))
    executionData.setFrom(layout.buildDirectory.file("jacoco/test.exec"), layout.buildDirectory.file("jacoco/localstackTest.exec"))
}
