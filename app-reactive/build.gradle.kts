plugins {
    id("org.springframework.boot")
    id("io.spring.dependency-management")
    id("org.graalvm.buildtools.native")
}

dependencies {
    testImplementation(platform("org.testcontainers:testcontainers-bom:1.20.6"))

    implementation(project(":common-contracts"))
    implementation(project(":common-domain"))
    implementation(project(":common-scenarios"))

    implementation("org.springframework.boot:spring-boot-starter-webflux")
    implementation("org.springframework.boot:spring-boot-webclient")
    implementation("org.springframework.boot:spring-boot-starter-data-r2dbc")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    runtimeOnly("io.r2dbc:r2dbc-pool")
    runtimeOnly("org.postgresql:r2dbc-postgresql")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-webtestclient")
    testImplementation(project(":db-migrations"))
    testImplementation(project(":upstream-mock"))
    testImplementation("org.testcontainers:junit-jupiter")
    testImplementation("org.testcontainers:postgresql")
}

tasks.named("processTestAot") {
    // Current dev-profile integration tests rely on dynamic Testcontainers ports.
    // Disabling test AOT keeps the normal test task stable for benchmark readiness checks.
    enabled = false
}

springBoot {
    mainClass.set("thesisbench.reactive.ReactiveApplication")
}
