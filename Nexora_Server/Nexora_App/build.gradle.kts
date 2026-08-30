plugins {
    id("org.springframework.boot")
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
    // Core
    implementation(project(":Nexora_Core"))
    
    // Core Modules
    implementation(project(":modules:Nexora_Tenant"))
    implementation(project(":modules:Nexora_Organization"))
    implementation(project(":modules:Nexora_IAM"))
    implementation(project(":modules:Nexora_System"))
    implementation(project(":modules:Nexora_Audit"))
    
    // Business Modules
    implementation(project(":modules:Nexora_Project"))
    implementation(project(":modules:Nexora_Requirement"))
    implementation(project(":modules:Nexora_Task"))
    implementation(project(":modules:Nexora_Issue"))
    implementation(project(":modules:Nexora_TestCase"))
    implementation(project(":modules:Nexora_Server"))
    implementation(project(":modules:Nexora_Resource"))
    implementation(project(":modules:Nexora_Monitor"))
    implementation(project(":modules:Nexora_Log"))
    implementation(project(":modules:Nexora_CICD"))
    implementation(project(":modules:Nexora_Deployment"))
    implementation(project(":modules:Nexora_Artifact"))
    implementation(project(":modules:Nexora_Database"))
    implementation(project(":modules:Nexora_Report"))
    implementation(project(":modules:Nexora_Storage"))
    implementation(project(":modules:Nexora_Notification"))
    implementation(project(":modules:Nexora_Billing"))
    implementation(project(":modules:Nexora_AI"))
    
    // Plugin
    implementation(project(":plugins:Nexora_Plugin_API"))
    
    // Spring Boot DevTools
    developmentOnly("org.springframework.boot:spring-boot-devtools")
}

tasks.bootJar {
    archiveFileName.set("nexora-server.jar")
}
