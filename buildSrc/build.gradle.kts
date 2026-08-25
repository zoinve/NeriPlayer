plugins {
    kotlin("jvm") version "2.2.0"
}

repositories {
    mavenCentral()
}

// 新版本 JDK（如 25）下 Gradle 默认 compileJava 目标会高于 Kotlin 支持上限，
// 显式对齐两者，避免 Inconsistent JVM Target Compatibility
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
}
