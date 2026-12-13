plugins {
    kotlin("jvm") version "2.3.0"
}

group = "app.pcx"
version = "1.0.0"

repositories {
    mavenCentral()
}

dependencies {
    // patcher API + dexlib2 + kotlin runtime, as used by the CLI that will load the .mpp
    compileOnly(files("E:/morphe-work/tools/morphe-cli/morphe-desktop-2.3.0.jar"))
}

kotlin {
    jvmToolchain(21)
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

tasks.withType<JavaCompile> { options.release.set(17) }

tasks.jar {
    archiveBaseName.set("pcx-patches")
    archiveExtension.set("mpp")
    manifest {
        attributes(
            "Name" to "PC Express patches",
            "Description" to "Hide sponsored listings, remove barcode scanning from search, hide home promos, dark mode, outside reviews, zero sugar tag and more for PC Express.",
            "Version" to project.version.toString(),
            "Timestamp" to System.currentTimeMillis().toString(),
            "Source" to "local",
            "Author" to "local",
            "Contact" to "local",
            "Website" to "local",
            "License" to "GPLv3",
            "Patcher-Version" to "1.13.0",
        )
    }
}
