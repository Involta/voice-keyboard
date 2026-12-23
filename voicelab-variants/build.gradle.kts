// Варианты для барабана (регистр, термины, личные исправления), сборка текста диктовки,
// личные hotwords, отложенная вставка. Чистый Kotlin/JVM; тесты — `gradlew :voicelab-variants:test`.
plugins {
    id("org.jetbrains.kotlin.jvm")
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
