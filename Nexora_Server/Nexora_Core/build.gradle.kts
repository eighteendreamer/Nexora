plugins {
    id("org.springframework.boot") apply false
    id("io.spring.dependency-management")
    kotlin("jvm")
    kotlin("plugin.spring")
}

dependencyManagement {
    imports {
        mavenBom(org.springframework.boot.gradle.plugin.SpringBootPlugin.BOM_COORDINATES)
        mavenBom("org.springframework.cloud:spring-cloud-dependencies:${property("springCloudVersion")}")
        mavenBom("com.alibaba.cloud:spring-cloud-alibaba-dependencies:${property("springCloudAlibabaVersion")}")
    }
}

dependencies {
    // Spring Boot
    api("org.springframework.boot:spring-boot-starter-web")
    api("org.springframework.boot:spring-boot-starter-validation")
    api("org.springframework.boot:spring-boot-starter-data-redis")
    api("org.springframework.boot:spring-boot-starter-actuator")
    
    // Spring Modulith
    api("org.springframework.modulith:spring-modulith-starter-core:${property("springModulithVersion")}")
    api("org.springframework.modulith:spring-modulith-events-api:${property("springModulithVersion")}")
    
    // MyBatis-Flex（排除冲突的日志依赖）
    api("com.mybatis-flex:mybatis-flex-spring-boot3-starter:${property("mybatisFlexVersion")}") {
        exclude(group = "org.slf4j", module = "slf4j-reload4j")
        exclude(group = "org.slf4j", module = "slf4j-log4j12")
        exclude(group = "log4j", module = "log4j")
        exclude(group = "ch.qos.reload4j", module = "reload4j")
    }
    
    // Database
    api("org.postgresql:postgresql")
    api("com.zaxxer:HikariCP")
    
    // Redis
    api("org.springframework.data:spring-data-redis")
    api("io.lettuce:lettuce-core")
    
    // Sa-Token
    api("cn.dev33:sa-token-spring-boot3-starter:${property("saTokenVersion")}")
    api("cn.dev33:sa-token-redis-jackson:${property("saTokenVersion")}")
    
    // Nacos
    api("com.alibaba.cloud:spring-cloud-starter-alibaba-nacos-config") {
        exclude(group = "org.slf4j", module = "slf4j-reload4j")
        exclude(group = "org.slf4j", module = "slf4j-log4j12")
        exclude(group = "log4j", module = "log4j")
        exclude(group = "ch.qos.reload4j", module = "reload4j")
    }
    api("com.alibaba.cloud:spring-cloud-starter-alibaba-nacos-discovery") {
        exclude(group = "org.slf4j", module = "slf4j-reload4j")
        exclude(group = "org.slf4j", module = "slf4j-log4j12")
        exclude(group = "log4j", module = "log4j")
        exclude(group = "ch.qos.reload4j", module = "reload4j")
    }
    
    // OpenAPI
    api("org.springdoc:springdoc-openapi-starter-webmvc-ui:2.6.0")
    
    // Utilities
    api("org.apache.commons:commons-lang3:3.17.0")
    api("org.apache.commons:commons-collections4:4.4")
    api("com.google.guava:guava:33.3.1-jre")
    
    // Test
    testImplementation("org.springframework.modulith:spring-modulith-starter-test:${property("springModulithVersion")}")
    testImplementation("org.testcontainers:testcontainers:${property("testcontainersVersion")}")
    testImplementation("org.testcontainers:postgresql:${property("testcontainersVersion")}")
    testImplementation("org.testcontainers:junit-jupiter:${property("testcontainersVersion")}")
    testImplementation("com.tngtech.archunit:archunit-junit5:${property("archunitVersion")}")
}
