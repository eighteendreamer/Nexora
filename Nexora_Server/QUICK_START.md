# Nexora 快速启动指南

## 第一步：启动基础设施

使用 Docker Compose 启动 PostgreSQL、Redis 和 Nacos：

```bash
docker-compose up -d
```

验证服务状态：

```bash
docker-compose ps
```

所有服务应显示为 `Up` 状态。

## 第二步：编译项目

```bash
# Windows
.\gradlew.bat build -x test

# Linux/macOS
./gradlew build -x test
```

## 第三步：运行应用

```bash
# Windows
.\gradlew.bat :Nexora_App:bootRun

# Linux/macOS
./gradlew :Nexora_App:bootRun
```

## 第四步：验证

### 健康检查

访问: http://localhost:8080/api/health

预期响应：

```json
{
  "code": "SUCCESS",
  "message": "success",
  "data": {
    "status": "UP",
    "timestamp": "2026-08-30T...",
    "version": "1.0.0-SNAPSHOT"
  }
}
```

### API 文档

访问: http://localhost:8080/api/swagger-ui.html

### 监控端点

- Health: http://localhost:8080/actuator/health
- Metrics: http://localhost:8080/actuator/metrics
- Modulith: http://localhost:8080/actuator/modulith

## 常用命令

### 编译

```bash
# 完整编译（包含测试）
.\gradlew.bat build

# 跳过测试编译
.\gradlew.bat build -x test

# 清理构建
.\gradlew.bat clean
```

### 测试

```bash
# 运行所有测试
.\gradlew.bat test

# 运行模块验证测试
.\gradlew.bat test --tests "*ModulithTest"

# 运行架构测试
.\gradlew.bat test --tests "*ArchitectureTest"
```

### 运行

```bash
# 启动应用
.\gradlew.bat :Nexora_App:bootRun

# 指定配置文件
.\gradlew.bat :Nexora_App:bootRun --args='--spring.profiles.active=dev'
```

### 打包

```bash
# 生成可执行 JAR
.\gradlew.bat :Nexora_App:bootJar

# 输出位置
# Nexora_App\build\libs\nexora-server.jar
```

## 基础设施管理

### PostgreSQL

连接信息：
- Host: localhost:5432
- Database: nexora_dev
- Username: nexora_dev
- Password: nexora_dev_password

### Redis

连接信息：
- Host: localhost:6379
- Database: 0

### Nacos

控制台：
- URL: http://localhost:8848/nacos
- Username: nacos
- Password: nacos

### 停止所有服务

```bash
docker-compose down
```

### 删除数据（慎用）

```bash
docker-compose down -v
```

## 开发建议

### IDE 配置

推荐使用 IntelliJ IDEA：

1. 安装 Kotlin 插件
2. 安装 Spring Boot 插件
3. 设置 JDK 21
4. 启用 Annotation Processing
5. 导入 Gradle 项目

### 代码格式化

项目使用 Kotlin 官方代码风格：

```properties
kotlin.code.style=official
```

### Git 提交规范

```
【type(scope)】中文summary

type:
- feat: 新功能
- fix: 修复
- refactor: 重构
- test: 测试
- docs: 文档
- chore: 杂项

scope: 模块名称

示例:
【feat(tenant)】新增租户创建功能
【fix(iam)】修复权限验证逻辑
```

## 下一步

1. 阅读 [开发计划文档](../企业研发与运维一体化SaaS_项目开发计划与工程实施文档_v1.0.md)
2. 查看 [开发规则](../AGENTS.md)
3. 开始开发第一个模块（建议从 Tenant 开始）

## 故障排查

### 端口占用

如果 8080 端口已被占用：

```yaml
# application.yml 或 application-dev.yml
server:
  port: 8081  # 修改为其他端口
```

### 数据库连接失败

检查 Docker 容器状态：

```bash
docker-compose ps
docker-compose logs postgres
```

### Gradle 构建失败

清理并重新构建：

```bash
.\gradlew.bat clean build --refresh-dependencies
```

### 内存不足

修改 `gradle.properties`：

```properties
org.gradle.jvmargs=-Xmx4096m -XX:MaxMetaspaceSize=1024m
```

## 技术支持

遇到问题请查看：
- [项目 README](./README.md)
- [开发规则](../AGENTS.md)
- [开发计划文档](../企业研发与运维一体化SaaS_项目开发计划与工程实施文档_v1.0.md)
