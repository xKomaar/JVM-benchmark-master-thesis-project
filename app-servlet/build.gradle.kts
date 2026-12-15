import org.gradle.api.tasks.SourceSetContainer
import org.gradle.api.tasks.testing.Test
import org.springframework.boot.gradle.tasks.run.BootRun

plugins {
    id("org.springframework.boot")
    id("io.spring.dependency-management")
    id("org.graalvm.buildtools.native")
}

val pinningNativeAccessArg = "--enable-native-access=ALL-UNNAMED"

dependencies {
    testImplementation(platform("org.testcontainers:testcontainers-bom:1.20.6"))

    implementation(project(":common-contracts"))
    implementation(project(":common-domain"))
    implementation(project(":common-scenarios"))

    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("org.springframework.boot:spring-boot-starter-jdbc")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    runtimeOnly("org.postgresql:postgresql")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testImplementation(project(":db-migrations"))
    testImplementation(project(":upstream-mock"))
    testImplementation("org.testcontainers:junit-jupiter")
    testImplementation("org.testcontainers:postgresql")
}

tasks.withType<Test>().configureEach {
    jvmArgs(pinningNativeAccessArg)
}

tasks.named("processTestAot") {
    // Current dev-profile integration tests rely on dynamic Testcontainers ports.
    // Disabling test AOT keeps the normal test task stable for benchmark readiness checks.
    enabled = false
}

val bootRunTask = tasks.named<BootRun>("bootRun")
val mainRuntimeClasspath = the<SourceSetContainer>()["main"].runtimeClasspath

tasks.register<BootRun>("bootRunPinning") {
    group = "application"
    description = "Runs app-servlet with virtual,pinning profiles and native access enabled."
    mainClass.set(bootRunTask.flatMap { it.mainClass })
    classpath = mainRuntimeClasspath
    args("--spring.profiles.active=virtual,pinning")
    jvmArgs(pinningNativeAccessArg)
}

tasks.register<BootRun>("bootRunPinningJfr") {
    group = "application"
    description = "Runs app-servlet pinning experiment with JFR and native access enabled."
    mainClass.set(bootRunTask.flatMap { it.mainClass })
    classpath = mainRuntimeClasspath
    args("--spring.profiles.active=virtual,pinning")
    jvmArgs(
        pinningNativeAccessArg,
        "-XX:StartFlightRecording=filename=build/pinning.jfr,settings=profile,dumponexit=true"
    )
}

springBoot {
    mainClass.set("thesisbench.servlet.ServletApplication")
}
