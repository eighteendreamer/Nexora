plugins {
    id("org.jetbrains.kotlin.jvm")
    id("java-library")
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}

dependencies {
    api("org.springframework:spring-context:7.0.0")
    api("org.springframework:spring-web:7.0.0")
}
