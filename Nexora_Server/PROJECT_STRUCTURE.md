# Nexora 项目结构说明

## 概览

Nexora 采用 **Modular Monolith + DDD Modules + Plugin Architecture** 架构模式，使用 Spring Modulith 进行模块化管理。

## 目录结构

```
Nexora_Server/
├── Nexora_App/              # 应用启动模块
│   ├── src/main/kotlin/
│   │   └── com/nexora/
│   │       ├── NexoraApplication.kt    # 主启动类
│   │       └── controller/
│   │           └── HealthController.kt  # 健康检查
│   ├── src/main/resources/
│   │   ├── application.yml             # 主配置文件
│   │   └── application-dev.yml         # 开发环境配置
│   └── src/test/kotlin/
│       └── com/nexora/
│           └── ModulithTest.kt         # 模块验证测试
│
├── Nexora_Core/             # 核心基础设施模块
│   ├── src/main/kotlin/
│   │   └── com/nexora/core/
│   │       ├── package-info.java       # 模块定义
│   │       └── common/
│   │           ├── response/           # 统一响应封装
│   │           │   ├── Result.kt
│   │           │   └── PageResult.kt
│   │           └── exception/          # 统一异常处理
│   │               ├── NexoraException.kt
│   │               └── GlobalExceptionHandler.kt
│   └── src/test/kotlin/
│       └── com/nexora/core/
│           └── architecture/
│               └── ModuleArchitectureTest.kt  # 架构测试
│
├── modules/                 # 业务模块目录
│   ├── Nexora_Tenant/       # 租户管理 (Core Module)
│   ├── Nexora_Organization/ # 组织人员 (Core Module)
│   ├── Nexora_IAM/          # 身份与访问管理 (Core Module)
│   ├── Nexora_System/       # 系统管理 (Core Module)
│   ├── Nexora_Audit/        # 审计日志 (Core Module)
│   ├── Nexora_Project/      # 项目管理 (Business Module)
│   ├── Nexora_Requirement/  # 需求管理 (Business Module)
│   ├── Nexora_Task/         # 任务管理 (Business Module)
│   ├── Nexora_Issue/        # 问题管理 (Business Module)
│   ├── Nexora_TestCase/     # 测试用例 (Business Module)
│   ├── Nexora_Server/       # 服务器管理 (Business Module)
│   ├── Nexora_Resource/     # 资源管理 (Business Module)
│   ├── Nexora_Monitor/      # 监控 (Business Module)
│   ├── Nexora_Log/          # 日志 (Business Module)
│   ├── Nexora_CICD/         # CI/CD (Business Module)
│   ├── Nexora_Deployment/   # 部署管理 (Business Module)
│   ├── Nexora_Artifact/     # 制品管理 (Business Module)
│   ├── Nexora_Database/     # 数据库管理 (Business Module)
│   ├── Nexora_Report/       # 报表 (Business Module)
│   ├── Nexora_Storage/      # 对象存储 (Business Module)
│   ├── Nexora_Notification/ # 通知 (Business Module)
│   ├── Nexora_Billing/      # 计费 (Business Module)
│   └── Nexora_AI/           # AI (Business Module)
│
├── plugins/                 # 插件模块目录
│   └── Nexora_Plugin_API/   # 插件 API
│
├── gradle/                  # Gradle 配置
│   └── wrapper/
│       ├── gradle-wrapper.jar
│       └── gradle-wrapper.properties
│
├── build.gradle.kts         # 父模块构建配置（依赖管理）
├── settings.gradle.kts      # 项目设置（模块声明）
├── gradle.properties        # Gradle 属性配置
├── gradlew.bat              # Windows Gradle 包装器
├── docker-compose.yml       # 本地开发环境
├── .gitignore               # Git 忽略配置
├── README.md                # 项目说明
├── QUICK_START.md           # 快速启动指南
└── PROJECT_STRUCTURE.md     # 本文件
```

## 模块说明

### Nexora_App（应用启动模块）

- **职责**: 应用程序入口，整合所有模块
- **依赖**: 依赖所有业务模块和插件模块
- **输出**: 可执行 JAR 文件 `nexora-server.jar`

### Nexora_Core（核心基础设施）

- **职责**: 提供基础设施能力
  - 统一响应封装（Result、PageResult）
  - 统一异常处理（GlobalExceptionHandler）
  - TraceId 管理
  - 审计基础能力
  - 权限基础能力
  - Feature Flag
  - Module Registry

- **特性**: Shared Module，可被所有业务模块依赖

### 业务模块（modules/*）

每个业务模块遵循标准目录结构：

```
Nexora_<ModuleName>/
├── src/main/kotlin/com/nexora/<modulename>/
│   ├── package-info.java    # Spring Modulith 模块定义
│   ├── api/                 # 公开 API / Facade
│   ├── application/         # 应用服务层
│   │   ├── command/         # 命令处理
│   │   └── query/           # 查询处理
│   ├── domain/              # 领域层
│   │   ├── model/           # 领域模型
│   │   ├── repository/      # 仓储接口
│   │   ├── service/         # 领域服务
│   │   └── event/           # 领域事件
│   ├── adapter/             # 适配器层
│   │   ├── input/
│   │   │   └── web/         # REST Controller
│   │   └── output/
│   │       ├── persistence/ # 数据库适配器
│   │       └── external/    # 外部系统适配器
│   └── infrastructure/      # 基础设施
└── build.gradle.kts
```

#### Core Modules（核心模块）

1. **Nexora_Tenant**: 租户管理
2. **Nexora_Organization**: 组织人员管理
3. **Nexora_IAM**: 身份与访问管理
4. **Nexora_System**: 系统管理
5. **Nexora_Audit**: 审计日志

#### Business Modules（业务模块）

6. **Nexora_Project**: 项目管理
7. **Nexora_Requirement**: 需求管理
8. **Nexora_Task**: 任务管理
9. **Nexora_Issue**: 问题管理
10. **Nexora_TestCase**: 测试用例管理
11. **Nexora_Server**: 服务器管理
12. **Nexora_Resource**: 资源发现与管理
13. **Nexora_Monitor**: 监控
14. **Nexora_Log**: 日志
15. **Nexora_CICD**: CI/CD
16. **Nexora_Deployment**: 部署管理
17. **Nexora_Artifact**: 制品管理
18. **Nexora_Database**: 数据库管理
19. **Nexora_Report**: 报表
20. **Nexora_Storage**: 对象存储
21. **Nexora_Notification**: 通知
22. **Nexora_Billing**: 计费
23. **Nexora_AI**: AI

### 插件模块（plugins/*）

- **Nexora_Plugin_API**: 插件系统 API
  - 基于 PF4J
  - 适用于支付、短信、AI Provider 等需要运行时扩展的能力

## 技术栈

### 后端核心

- **JDK**: 21
- **Kotlin**: 2.0.21
- **Spring Boot**: 4.0 (暂用 3.4.0)
- **Spring Framework**: 7.0 (随 Boot 4.0)
- **Gradle**: 8.11.1

### 框架与库

- **Spring Modulith**: 1.3.0 - 模块化管理
- **MyBatis-Flex**: 1.10.3 - 数据访问
- **Sa-Token**: 1.39.0 - 认证授权
- **Nacos**: 2023.0.1.2 - 配置中心
- **PF4J**: 3.12.0 - 插件系统

### 数据库与缓存

- **PostgreSQL**: 16
- **Redis**: 7

### 测试

- **JUnit**: 5
- **Kotest**: 5.9.1
- **MockK**: 1.13.12
- **Testcontainers**: 1.20.2
- **ArchUnit**: 1.3.0
- **Spring Modulith Test**: 1.3.0

## 模块化原则

### 模块边界规则

1. **一个业务只属于一个模块**
2. **模块间通信方式**:
   - Public API / Facade
   - Domain Event
   - Infrastructure Adapter

3. **禁止事项**:
   - ❌ 跨模块 Mapper 调用
   - ❌ 跨模块 Entity 引用
   - ❌ 跨模块直接数据库修改
   - ❌ Controller 调 Controller
   - ❌ Service 链式依赖地狱

### Spring Modulith 验证

通过 Spring Modulith 自动验证：

```bash
# 运行模块验证测试
.\gradlew.bat test --tests "*ModulithTest"

# 运行架构测试
.\gradlew.bat test --tests "*ArchitectureTest"
```

## 构建系统

### 父模块（build.gradle.kts）

- 统一版本管理
- 统一依赖声明
- 统一编译配置
- 统一测试配置

### 子模块（modules/*/build.gradle.kts）

- 继承父模块配置
- 声明模块特定依赖
- 依赖 Nexora_Core

### Gradle 属性（gradle.properties）

```properties
org.gradle.jvmargs=-Xmx2048m -XX:MaxMetaspaceSize=512m
org.gradle.caching=true
org.gradle.parallel=true
kotlin.code.style=official
```

## 配置文件

### application.yml

主配置文件，包含：
- 数据源配置
- Redis 配置
- Nacos 配置
- MyBatis-Flex 配置
- Sa-Token 配置
- OpenAPI 配置
- 分组配置（core、project、devops、observability、data、platform）

### application-dev.yml

开发环境配置，覆盖主配置的部分参数

## Docker Compose

本地开发环境包含：
- PostgreSQL 16
- Redis 7
- Nacos 2.4.3

启动命令：

```bash
docker-compose up -d
```

## API 文档

启动后访问：
- Swagger UI: http://localhost:8054/api/swagger-ui.html
- API Docs: http://localhost:8054/api/docs

API 分组：
- core: 核心模块
- project: 项目管理
- devops: DevOps
- observability: 可观测性
- data: 数据平台
- platform: 平台服务

## 监控端点

- Health: http://localhost:8054/actuator/health
- Metrics: http://localhost:8054/actuator/metrics
- Modulith: http://localhost:8054/actuator/modulith

## 下一步

1. 开发各个模块的领域模型和数据库设计
2. 实现核心模块（Tenant、Organization、IAM、System、Audit）
3. 实现业务模块
4. 编写单元测试和集成测试
5. 编写 E2E 测试
6. 完善文档

## 参考文档

- [README.md](./README.md) - 项目说明
- [QUICK_START.md](./QUICK_START.md) - 快速启动指南
- [AGENTS.md](../AGENTS.md) - 开发规则
- [开发计划文档](../企业研发与运维一体化SaaS_项目开发计划与工程实施文档_v1.0.md) - 详细开发计划
