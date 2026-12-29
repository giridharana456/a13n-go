plugins {
    kotlin("jvm")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
}

group = "com.saurlax.a13ngo"
version = "dev"

repositories {
    google()
    mavenCentral()
    gradlePluginPortal()
}

sourceSets {
    main {
        kotlin.srcDir("src/jvmMain/kotlin")
    }
}

dependencies {
    implementation(project(":a13n-go-hui"))
    implementation(project(":a13n-go-ui"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
}

compose.desktop {
    application {
        mainClass = "com.saurlax.a13ngo.desktop.MainKt"
        nativeDistributions {
            packageName = "a13n Go"
            packageVersion = "0.1.0"
            macOS {
                bundleID = "com.saurlax.a13ngo.desktop"
                iconFile = project.file("src/main/resources/a13n-go-icon.png")
            }
            windows {
                packageName = "a13n Go"
                menuGroup = "a13n Go"
            }
        }
    }
}

val prepareDesktopRuntime by tasks.registering(Exec::class) {
    val script = rootProject.file("scripts/prepare-desktop-runtime.sh")
    inputs.file(script)
    outputs.file(rootProject.file(".runtime/desktop-venv/bin/python"))
    commandLine(script.absolutePath)
}

tasks.withType<JavaExec>().configureEach {
    if (name == "run") {
        dependsOn(prepareDesktopRuntime)
        environment("A13N_HUI_PYTHON", rootProject.file(".runtime/desktop-venv/bin/python").absolutePath)
    }
}
