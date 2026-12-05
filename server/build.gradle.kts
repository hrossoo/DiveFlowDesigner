import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// The online side of DiveFlowDesigner: accounts, saved jumps, publishing and collections.
// A small web service with one SQLite file. Run it with `./gradlew :server:run`.
plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.serialization")
    application
}

val ktor = "3.1.3"

dependencies {
    implementation(project(":engine"))
    implementation("io.ktor:ktor-server-core:$ktor")
    implementation("io.ktor:ktor-server-netty:$ktor")
    implementation("io.ktor:ktor-server-content-negotiation:$ktor")
    implementation("io.ktor:ktor-serialization-kotlinx-json:$ktor")
    implementation("io.ktor:ktor-server-status-pages:$ktor")
    implementation("io.ktor:ktor-server-rate-limit:$ktor")
    implementation("io.ktor:ktor-server-forwarded-header:$ktor")
    implementation("org.xerial:sqlite-jdbc:3.46.1.3")
    implementation("com.auth0:java-jwt:4.4.0")
    implementation("com.auth0:jwks-rsa:0.22.1")
    implementation("org.slf4j:slf4j-simple:2.0.13")

    testImplementation("io.ktor:ktor-server-test-host:$ktor")
    testImplementation(kotlin("test"))
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

application {
    mainClass.set("com.rosso.formationlab.server.MainKt")
}

tasks.test {
    useJUnitPlatform()
}
