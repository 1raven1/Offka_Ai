// Root build file: declares plugin versions once, modules apply them without versions.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    // UI screenshot tests (Robolectric + Roborazzi): adds recordRoborazziDebug / verifyRoborazziDebug tasks.
    alias(libs.plugins.roborazzi) apply false
}

tasks.register("clean", Delete::class) {
    group = "offka"
    description = "Remove root build directory."
    delete(rootProject.layout.buildDirectory)
}

tasks.register("printToolchain") {
    group = "offka"
    description = "Print the toolchain Offka_Ai expects (Gradle/JDK/SDK)."
    doLast {
        println("--- Offka_Ai toolchain ---")
        println("Gradle       : ${gradle.gradleVersion}")
        println("JDK          : ${System.getProperty("java.version")} (${System.getProperty("java.vendor")})")
        println("JAVA_HOME    : ${System.getProperty("java.home")}")
        println("GRADLE_USER_HOME: ${System.getenv("GRADLE_USER_HOME") ?: gradle.gradleUserHomeDir}")
        println("Project root : ${project.rootDir}")
    }
}
