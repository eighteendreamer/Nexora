plugins {
    id("org.springframework.boot") apply false
    id("io.spring.dependency-management")
    kotlin("jvm")
    kotlin("plugin.spring")
}

dependencyManagement {
    imports {
        mavenBom(org.springframework.boot.gradle.plugin.SpringBootPlugin.BOM_COORDINATES)
    }
}

dependencies {
    api(project(":Nexora_Core"))
    
    // PF4J
    api("org.pf4j:pf4j:3.12.0")
    api("org.pf4j:pf4j-spring:0.9.0")
}
