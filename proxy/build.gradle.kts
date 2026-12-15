plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

kotlin {
    jvmToolchain(21)
}

application {
    mainClass.set("netbrawl.proxy.MainKt")
}

dependencies {
    testImplementation(kotlin("test-testng"))
    testImplementation(libs.testng)
}

tasks.test {
    useTestNG()
}
