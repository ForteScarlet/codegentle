plugins {
    alias(libs.plugins.kotlinJvm)
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    testImplementation(project(":codegentle-java"))
    testImplementation(project(":codegentle-kotlin"))
    testImplementation(kotlin("test"))
    testImplementation(kotlin("compiler-embeddable", libs.versions.kotlin.get()))
}
