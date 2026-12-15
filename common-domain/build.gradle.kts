import org.gradle.api.tasks.testing.Test

plugins {
    `java-library`
}

val pinningNativeAccessArg = "--enable-native-access=ALL-UNNAMED"

dependencies {
    api(project(":common-contracts"))
    testImplementation(platform("org.junit:junit-bom:5.13.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<Test>().configureEach {
    jvmArgs(pinningNativeAccessArg)
}
