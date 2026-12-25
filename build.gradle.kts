plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.androidx.room) apply false
    alias(libs.plugins.google.services) apply false
    alias(libs.plugins.firebase.crashlytics) apply false
    alias(libs.plugins.detekt) apply false
    alias(libs.plugins.spotless)
}

spotless {
    kotlin {
        target("app/src/**/*.kt")
        targetExclude("**/build/**/*.kt")
        ktlint(libs.versions.ktlint.get())
            .setEditorConfigPath(rootProject.file(".editorconfig"))
            .editorConfigOverride(
                mapOf(
                    "ktlint_standard_package-name" to "disabled",
                    "ktlint_standard_filename" to "disabled",
                    "ktlint_standard_backing-property-naming" to "disabled"
                )
            )
    }
    kotlinGradle {
        target("*.gradle.kts", "app/*.gradle.kts")
        ktlint(libs.versions.ktlint.get())
            .setEditorConfigPath(rootProject.file(".editorconfig"))
    }
}

val checkArchitectureGates = tasks.register<Exec>("checkArchitectureGates") {
    group = "verification"
    description = "Enforces structural and safety architecture invariants."
    workingDir = rootDir
    commandLine("bash", "scripts/check_architecture_gates.sh")
}

subprojects {
    tasks.matching { it.name == "check" }.configureEach {
        dependsOn(checkArchitectureGates)
        dependsOn(rootProject.tasks.named("spotlessCheck"))
    }
}
