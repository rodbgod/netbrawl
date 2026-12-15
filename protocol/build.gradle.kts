plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    testImplementation(kotlin("test-testng"))
    testImplementation(libs.testng)
}

tasks.test {
    useTestNG()
}
