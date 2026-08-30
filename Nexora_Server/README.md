# Nexora_Server

企业研发与运维一体化 SaaS 平台 - 后端服务

## 架构设计

- **架构模式**: Modular Monolith + DDD Modules + Plugin Architecture
- **模块化**: Spring Modulith
- **插件系统**: PF4J
- **数据库**: PostgreSQL
- **缓存**: Redis
- **配置中心**: Nacos 3

## 技术栈

- JDK 21
- Kotlin 2.0
- Spring Boot 4.0
- Spring Framework 7.0
- Gradle 8.11
- MyBatis-Flex
- Sa-Token

## 项目结构

```
Nexora_Server/
├── Nexora_App/              # 应用启动模块
├── Nexora_Core/             # 核心基础设施
├── modules/                 # 业务模块
│   ├── Nexora_Tenant/       # 租户管理 (Core)
│   ├── Nexora_Organization/ # 组织人员 (Core)
│   ├── Nexora_IAM/          # 身份与访问管理 (Core)
│   ├── Nexora_System/       # 系统管理 (Core)
│   ├── Nexora_Audit/        # 审计日志 (Core)
│   ├── Nexora_Project/      # 项目管理 (Business)
│   ├── Nexora_Requirement/  # 需求管理 (Business)
│   ├── Nexora_Task/         # 任务管理 (Business)
│   ├── Nexora_Issue/        # 问题管理 (Business)
│   ├── Nexora_TestCase/     # 测试用例 (Business)
│   ├── Nexora_Server/       # 服务器管理 (Business)
│   ├── Nexora_Resource/     # 资源管理 (Business)
│   ├── Nexora_Monitor/      # 监控 (Business)
│   ├── Nexora_Log/          # 日志 (Business)
│   ├── Nexora_CICD/         # CI/CD (Business)
│   ├── Nexora_Deployment/   # 部署管理 (Business)
│   ├── Nexora_Artifact/     # 制品管理 (Business)
│   ├── Nexora_Database/     # 数据库管理 (Business)
│   ├── Nexora_Report/       # 报表 (Business)
│   ├── Nexora_Storage/      # 对象存储 (Business)
│   ├── Nexora_Notification/ # 通知 (Business)
│   ├── Nexora_Billing/      # 计费 (Business)
│   └── Nexora_AI/           # AI (Business)
└── plugins/                 # 插件模块
    └── Nexora_Plugin_API/   # 插件API

```

## 模块化原则

### 模块边界

- 每个模块拥有独立的领域边界
- 模块间只通过 Public API / Facade、Domain Event、Infrastructure Adapter 通信
- 禁止跨模块 Mapper 调用、Entity 引用、直接数据库修改

### 模块分类

1. **Core Modules**: 核心基础模块（tenant, organization, iam, system, audit）
2. **Business Modules**: 业务功能模块（project, server, cicd 等）
3. **Plugin Modules**: 运行时可插拔模块（支付、短信、AI Provider 等）

## 快速开始

### 前置条件

- JDK 21+
- PostgreSQL 14+
- Redis 7+
- Nacos 3.0+

### 构建项目

```bash
# 编译
./gradlew build

# 跳过测试编译
./gradlew build -x test

# 运行
./gradlew :Nexora_App:bootRun
```

### 模块验证

```bash
# 运行 Spring Modulith 验证
./gradlew test --tests "*ModulithTest"

# 运行架构测试
./gradlew test --tests "*ArchitectureTest"
```

## 开发规范

请参考 [AGENTS.md](../AGENTS.md) 和 [项目开发计划与工程实施文档](../企业研发与运维一体化SaaS_项目开发计划与工程实施文档_v1.0.md)

### 核心原则

1. 先设计，后编码
2. 一个业务只属于一个模块
3. 模块之间只通过公开 API / Event / Adapter 通信
4. Entity 不跨模块
5. Mapper 不跨模块
6. 所有 Secrets 加密
7. 所有模块必须有测试
8. 真正需要动态扩展的能力才使用 PF4J

### 提交规范

```
【type(scope)】中文summary

示例:
【feat(tenant)】新增租户创建功能
【fix(iam)】修复权限验证逻辑
【refactor(project)】重构项目查询服务
```

## API 文档

启动后访问: http://localhost:8080/api/swagger-ui.html

## 监控端点

- Health: http://localhost:8080/actuator/health
- Metrics: http://localhost:8080/actuator/metrics
- Modulith: http://localhost:8080/actuator/modulith

## License

Copyright © 2026 Nexora
