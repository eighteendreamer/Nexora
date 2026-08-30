# Nexora 故障排查指南

## IntelliJ IDEA 启动问题

### 问题 1：找不到主类 `com.nexora.NexoraApplicationKt`

**错误信息：**
```
错误: 找不到或无法加载主类 com.nexora.NexoraApplicationKt
原因: java.lang.ClassNotFoundException: com.nexora.NexoraApplicationKt
```

**原因：**
IntelliJ IDEA 没有正确识别 Kotlin 主类。

**解决方案：**

#### 方案 1：重新导入 Gradle 项目（推荐）

1. 打开 IntelliJ IDEA
2. 点击菜单：`File` → `Invalidate Caches...` → `Invalidate and Restart`
3. 重启后，点击右侧 Gradle 面板的刷新按钮 🔄
4. 等待 Gradle 同步完成
5. 右键点击 `NexoraApplication.kt` → `Run 'NexoraApplication'`

#### 方案 2：手动配置运行配置

1. 点击右上角的 `Run/Debug Configurations` 下拉菜单
2. 点击 `Edit Configurations...`
3. 点击 `+` → `Spring Boot`
4. 配置如下：
   - **Name**: `NexoraApplication`
   - **Main class**: `com.nexora.NexoraApplication`
   - **Module**: `Nexora_Server.Nexora_App.main`
   - **Active profiles**: `dev`
   - **Working directory**: `$MODULE_WORKING_DIR$`
   - **Use classpath of module**: `Nexora_Server.Nexora_App.main`
5. 点击 `Apply` → `OK`
6. 点击运行按钮 ▶️

#### 方案 3：使用 Gradle 运行（最可靠）

在 IntelliJ IDEA 的 Terminal 或外部终端运行：

```bash
# Windows
.\gradlew.bat :Nexora_App:bootRun

# Linux/macOS
./gradlew :Nexora_App:bootRun
```

### 问题 2：Kotlin 插件未启用

**症状：**
- Kotlin 文件显示为文本文件
- 没有代码高亮
- 没有代码补全

**解决方案：**

1. 打开 `Settings/Preferences` (Ctrl+Alt+S / Cmd+,)
2. 导航到 `Plugins`
3. 搜索 `Kotlin`
4. 确保 `Kotlin` 插件已安装并启用
5. 重启 IDE

### 问题 3：JDK 配置错误

**症状：**
- 编译失败
- 提示 JDK 版本不匹配

**解决方案：**

1. 打开 `Project Structure` (Ctrl+Alt+Shift+S / Cmd+;)
2. 检查 `Project Settings` → `Project`:
   - **SDK**: 选择 JDK 21
   - **Language level**: 21 - Record patterns, pattern matching for switch
3. 检查 `Project Settings` → `Modules`:
   - 选中每个模块
   - **Language level**: 应该继承自 Project 或设置为 21
4. 检查 `Platform Settings` → `SDKs`:
   - 确保有 JDK 21
   - 如果没有，点击 `+` → `Add JDK...` → 选择 JDK 21 安装路径
5. 点击 `Apply` → `OK`

### 问题 4：Gradle 构建失败

**错误信息：**
```
Could not resolve all files for configuration...
```

**解决方案：**

```bash
# 清理并重新构建
.\gradlew.bat clean build --refresh-dependencies

# 删除 .gradle 缓存（如果上面不行）
Remove-Item -Recurse -Force .gradle
.\gradlew.bat build
```

## 运行时问题

### 问题 5：日志框架冲突

**错误信息：**
```
LoggerFactory is not a Logback LoggerContext but Logback is on the classpath.
Either remove Logback or the competing implementation 
(class org.slf4j.reload4j.Reload4jLoggerFactory)
```

**原因：**
某些依赖（如 MyBatis-Flex、Nacos、pf4j-spring）传递引入了 reload4j 或 slf4j-log4j12，与 Spring Boot 默认的 Logback 冲突。

**解决方案：**

已在项目中配置全局排除规则，如果仍有问题：

1. 查看完整的依赖树：
   ```bash
   .\gradlew.bat :Nexora_App:dependencies --configuration runtimeClasspath > dependencies.txt
   ```

2. 搜索冲突的依赖：
   ```bash
   .\gradlew.bat :Nexora_App:dependencies --configuration runtimeClasspath | Select-String -Pattern "reload4j|slf4j-log4j12"
   ```

3. 在对应模块的 `build.gradle.kts` 中排除：
   ```kotlin
   api("com.example:some-library:1.0.0") {
       exclude(group = "org.slf4j", module = "slf4j-reload4j")
       exclude(group = "org.slf4j", module = "slf4j-log4j12")
   }
   ```

### 问题 6：端口被占用

**错误信息：**
```
Web server failed to start. Port 8080 was already in use.
```

**解决方案 A：修改端口**

编辑 `application-dev.yml`：

```yaml
server:
  port: 8081  # 改为其他端口
```

**解决方案 B：释放端口**

```powershell
# 查找占用 8080 端口的进程
netstat -ano | findstr :8080

# 杀死进程（替换 <PID> 为实际进程 ID）
taskkill /PID <PID> /F
```

### 问题 7：数据库连接失败

**错误信息：**
```
Connection refused: localhost:5432
```

**解决方案：**

1. 启动 Docker Compose：
   ```bash
   docker-compose up -d
   ```

2. 检查容器状态：
   ```bash
   docker-compose ps
   ```

3. 查看日志：
   ```bash
   docker-compose logs postgres
   ```

4. 如果容器未运行，重新启动：
   ```bash
   docker-compose down
   docker-compose up -d
   ```

### 问题 8：Redis 连接失败

**错误信息：**
```
Unable to connect to Redis
```

**解决方案：**

```bash
# 检查 Redis 容器
docker-compose ps redis

# 重启 Redis
docker-compose restart redis

# 查看日志
docker-compose logs redis
```

### 问题 9：Nacos 配置导入错误

**错误信息：**
```
No spring.config.import property has been defined
Add a spring.config.import=nacos: property to your configuration.
```

**原因：**
Spring Cloud Alibaba 2023 版本要求必须显式声明 `spring.config.import` 属性。

**解决方案：**

项目默认已禁用 Nacos，如果需要启用：

**方法 1：本地开发（不使用 Nacos）**

配置已默认禁用，无需修改。

**方法 2：启用 Nacos**

1. 确保 Nacos 服务运行：
   ```bash
   docker-compose up -d nacos
   ```

2. 修改 `application-dev.yml`：
   ```yaml
   spring:
     config:
       import: optional:nacos:application-dev.yml
     cloud:
       nacos:
         config:
           enabled: true
           server-addr: localhost:8848
         discovery:
           enabled: true
           server-addr: localhost:8848
   ```

3. 或使用 nacos profile：
   ```bash
   # 启动时添加 nacos profile
   --spring.profiles.active=dev,nacos
   ```

### 问题 10：Nacos 连接失败

**错误信息：**
```
Nacos config server is not running
```

**解决方案：**

1. 检查 Nacos 容器：
   ```bash
   docker-compose ps nacos
   ```

2. 访问 Nacos 控制台：http://localhost:8848/nacos
   - 用户名：nacos
   - 密码：nacos

3. 如果无法访问，重启：
   ```bash
   docker-compose restart nacos
   docker-compose logs nacos
   ```

## 编译问题

### 问题 11：Kotlin 编译失败

**错误信息：**
```
Execution failed for task ':Nexora_Core:compileKotlin'
```

**解决方案：**

1. 清理构建：
   ```bash
   .\gradlew.bat clean
   ```

2. 刷新依赖：
   ```bash
   .\gradlew.bat build --refresh-dependencies
   ```

3. 检查 Gradle 缓存：
   ```bash
   # 删除 build 目录
   Get-ChildItem -Recurse -Directory -Filter "build" | Remove-Item -Recurse -Force
   
   # 重新构建
   .\gradlew.bat build
   ```

### 问题 12：依赖下载失败

**错误信息：**
```
Could not download ...
```

**解决方案：**

1. 配置国内镜像（如果需要）：

编辑 `build.gradle.kts`：

```kotlin
allprojects {
    repositories {
        mavenLocal()
        maven { url = uri("https://maven.aliyun.com/repository/public") }
        maven { url = uri("https://maven.aliyun.com/repository/spring") }
        mavenCentral()
        maven { url = uri("https://repo.spring.io/milestone") }
    }
}
```

2. 重新下载：
   ```bash
   .\gradlew.bat build --refresh-dependencies
   ```

## 测试问题

### 问题 13：测试失败

**解决方案：**

```bash
# 跳过测试构建
.\gradlew.bat build -x test

# 只运行特定测试
.\gradlew.bat test --tests "*ModulithTest"

# 查看测试报告
# 位置：build/reports/tests/test/index.html
```

## IntelliJ IDEA 配置建议

### 推荐设置

1. **Gradle 配置**
   - `Settings` → `Build, Execution, Deployment` → `Build Tools` → `Gradle`
   - **Build and run using**: `IntelliJ IDEA`（更快）
   - **Run tests using**: `IntelliJ IDEA`（更快）
   - **Gradle JVM**: 选择 JDK 21

2. **Kotlin 编译器**
   - `Settings` → `Build, Execution, Deployment` → `Compiler` → `Kotlin Compiler`
   - **Target JVM version**: 21
   - **Language version**: 2.0
   - **API version**: 2.0

3. **编码设置**
   - `Settings` → `Editor` → `File Encodings`
   - **Global Encoding**: UTF-8
   - **Project Encoding**: UTF-8
   - **Default encoding for properties files**: UTF-8

4. **自动导入**
   - `Settings` → `Editor` → `General` → `Auto Import`
   - ☑️ **Add unambiguous imports on the fly**
   - ☑️ **Optimize imports on the fly**

### 有用的快捷键

- **运行**: Shift+F10 (Windows) / Ctrl+R (macOS)
- **调试**: Shift+F9 (Windows) / Ctrl+D (macOS)
- **停止**: Ctrl+F2 (Windows) / Cmd+F2 (macOS)
- **刷新 Gradle**: Ctrl+Shift+O 或点击 Gradle 面板的刷新按钮
- **重新编译**: Ctrl+Shift+F9 (Windows) / Cmd+Shift+F9 (macOS)

## 常用命令速查

```bash
# 编译
.\gradlew.bat build

# 跳过测试编译
.\gradlew.bat build -x test

# 清理
.\gradlew.bat clean

# 运行
.\gradlew.bat :Nexora_App:bootRun

# 运行测试
.\gradlew.bat test

# 生成 JAR
.\gradlew.bat :Nexora_App:bootJar

# 刷新依赖
.\gradlew.bat build --refresh-dependencies

# 查看依赖树
.\gradlew.bat :Nexora_App:dependencies

# 查看任务列表
.\gradlew.bat tasks
```

## Docker 命令速查

```bash
# 启动所有服务
docker-compose up -d

# 停止所有服务
docker-compose down

# 查看状态
docker-compose ps

# 查看日志
docker-compose logs -f

# 重启服务
docker-compose restart

# 删除所有数据（慎用）
docker-compose down -v
```

## 验证环境

运行以下命令验证环境是否正确配置：

```bash
# 检查 Java 版本
java -version
# 应显示：java version "21.x.x"

# 检查 Gradle 版本
.\gradlew.bat --version
# 应显示：Gradle 8.11.1

# 检查 Docker
docker --version
docker-compose --version

# 检查容器状态
docker-compose ps
# 所有服务应显示 Up
```

## 获取帮助

如果以上方法都无法解决问题：

1. 查看完整的错误堆栈
2. 检查日志文件：`logs/` 目录
3. 运行诊断命令：
   ```bash
   .\gradlew.bat build --stacktrace --info
   ```
4. 参考文档：
   - [README.md](./README.md)
   - [QUICK_START.md](./QUICK_START.md)
   - [PROJECT_STRUCTURE.md](./PROJECT_STRUCTURE.md)
