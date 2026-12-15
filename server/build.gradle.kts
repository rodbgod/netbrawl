plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    application
}

kotlin {
    jvmToolchain(21)
}

application {
    mainClass.set("netbrawl.server.MainKt")
}

dependencies {
    api(project(":protocol"))
    implementation(libs.ktor.server.core)
    implementation(libs.ktor.server.netty) {
        // ALPN is built into JDK 9+; the Java 8 API jar is dual licensed with EPL-1.0.
        exclude(group = "org.eclipse.jetty.alpn")
    }
    implementation(libs.ktor.server.content.negotiation)
    implementation(libs.ktor.serialization.kotlinx.json)
    runtimeOnly(libs.slf4j.simple)
    testImplementation(kotlin("test-testng"))
    testImplementation(libs.testng)
    testImplementation(libs.ktor.server.test.host) {
        // Pulls in JNA (Apache-2.0 or LGPL-2.1) and byte-buddy; the tests do not need coroutine debugging.
        exclude(group = "org.jetbrains.kotlinx", module = "kotlinx-coroutines-debug")
        // The tests run on TestNG; drop the JUnit 5 (EPL-2.0) support the test host ships with.
        exclude(group = "org.junit")
        exclude(group = "org.junit.jupiter")
        exclude(group = "org.junit.platform")
    }
}

tasks.test {
    useTestNG()
}
