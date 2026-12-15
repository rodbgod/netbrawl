plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

kotlin {
    jvmToolchain(21)
}

application {
    mainClass.set("netbrawl.bot.MainKt")
}

dependencies {
    implementation(project(":protocol"))
    testImplementation(kotlin("test-testng"))
    testImplementation(libs.testng)
    testImplementation(project(":server"))
    testImplementation(project(":proxy"))
}

tasks.test {
    useTestNG()
}
