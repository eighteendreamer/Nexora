# Nexora 前后端联调报告（首次）

> **日期**：2026-09-22
> **范围**：M00–M07 全部已交付模块的**首次端到端验证**
> **背景**：此前八个模块的交付都只跑了单元测试、集成测试与静态检查，
> **没有做过一次真实的端到端调用**。本报告是第一次。
> **环境**：本机 PostgreSQL 18.6（127.0.0.1:5432/nexora）+ Redis（6379），
> 复用用户既有环境，未新起任何容器。

---

## 一、结论摘要

| # | 检查项 | 结果 |
|---|---|---|
| 1 | 后端可启动、连库、跑迁移 | ✅ 通过 |
| 2 | 引导初始化（权限点 / 角色模板 / 菜单） | ✅ 通过 |
| 3 | 未登录访问受保护接口返回 401 | ✅ 通过 |
| 4 | 登录接口本身可用、错误凭据返回规范错误 | ✅ 通过 |
| 5 | 前端 dev server 可启动、代理转发到后端 | ✅ 通过 |
| 6 | **创建首个用户的途径** | ❌ **不存在** |
| 7 | 后端端口绑定 | ⚠️ 需显式指定，原因待查 |

**最严重的发现是第 6 项**：产品自身没有任何途径创建首个用户，
也没有文档描述这一步。**一套全新部署的系统无法通过产品自己的接口初始化。**

---

## 二、逐项记录

### 1. 后端启动 ✅

```
JAVA_HOME=E:/Jdk/jdk21 mvn -B -pl Nexora_App spring-boot:run \
  -Dspring-boot.run.arguments="--server.port=8086"
```

- Flyway 从 V300 一路迁到 V600+，**无失败**
- `Started NexoraApplication in 5.702 seconds`
- `GET /actuator/health` → `{"status":"UP"}`

### 2. 引导初始化 ✅

启动日志确认：

```
BuiltInRoleProvisioner - 内置角色已建立：tenantId=0 code=PLATFORM_ADMIN 权限点数=72
BuiltInRoleProvisioner - 内置角色已建立：tenantId=0 code=TENANT_ADMIN 权限点数=64
BuiltInRoleProvisioner - 内置角色已建立：tenantId=0 code=ORG_ADMIN 权限点数=17
IamBootstrapInitializer - IAM 初始化完成：权限点 72 个，内置角色模板 7 个
SystemBootstrapInitializer - System 初始化完成：系统参数 2 项，功能开关 5 项，
                              内置字典 2 个，默认主题 已建立，模块注册 25 个，菜单 8 条
```

**注意 `PLATFORM_ADMIN` 权限点数 = 72，与 IAM 注册的权限点总数一致** ——
说明 M06/M07 新增的 `project:` 与 `requirement:` 权限点确实被平台管理员持有
（这正是之前几轮补 `IamPermissionCatalog` 的效果）。

### 3. 鉴权拦截 ✅

```
GET /api/v1/projects          → 401  （未登录）
```

### 4. 登录接口 ✅

真实路径是 **`/api/v1/iam/auth/login`**（不是 `/api/v1/auth/login`）。
错误凭据返回规范的 Nexora 响应体：

```json
{"code":"IAM_INVALID_CREDENTIALS","message":"登录名或密码错误","data":null,"traceId":"..."}
```

> 附带观察：访问**不存在的路径**（如 `/api/v1/auth/login`）时，未登录会返回 401 而非 404。
> 这是「不泄露哪些路径存在」的合理取舍，不算缺陷。

### 5. 前端与代理 ✅

- `npm run dev` → Vite 就绪，`GET /` → 200
- 前端用 **Vite proxy** 把 `/api` 转发到 `127.0.0.1:8086`
  （`vite.config.ts` 注释写明「避免跨域与额外的 CORS 配置」）
- **经代理调用登录接口，返回的是后端的规范响应** → 代理链路正常

> **CORS 无需配置**：开发期走代理，同源。
> 生产部署时若前后端不同源，需要额外处理（反向代理或 CORS），
> 属部署事项，不是当前缺陷。

### 6. ❌ 创建首个用户的途径不存在（**最重要的发现**）

排查过程：

| 查了什么 | 结果 |
|---|---|
| `POST /api/v1/iam/users` | 需要 `iam:user:manage`，即**必须先有一个已登录用户** |
| `POST /api/v1/tenants` | 需要 `ownerUserId`，且受平台权限保护 —— 同样需要先有用户 |
| 是否有自助注册接口 | `AuthController` 只有 login / logout / me / password，**没有注册** |
| 迁移脚本里是否有种子数据 | **没有**任何租户或用户的 INSERT |
| `IamBootstrapInitializer` | 只建权限点与角色模板，**不建用户** |
| 文档里是否描述了初始化步骤 | **未找到**任何「首个管理员 / 初始化」说明 |
| 集成测试怎么建用户 | **直接落仓储**（`AuthenticatedApiIntegrationTest` 的夹具）—— 绕开了 API |

**结论**：一套全新部署的系统，**无法通过产品自己的接口创建第一个用户**。
必须由运维手工执行 SQL 或一次性脚本，**而这一步没有任何文档描述**。

**影响**：
- 新环境交付时，接手的人会卡在「怎么登进去」
- 集成测试用仓储绕开 API，因此**这条路径从未被任何测试覆盖**
- 与 `OPEN-DECISIONS.md` 的 O-1（登录期租户解析契约）相关：
  即便有了用户，登录还需要知道租户标识

**建议**（需项目方定）：
1. 提供**平台管理员引导**：首次启动时若用户表为空，创建一个管理员，
   初始密码走环境变量或一次性输出到日志（**不得硬编码**）
2. 或在实施文档里补一节「初始化部署」，写明手工步骤
3. 无论哪种，**都要让集成测试走一次真实登录**（目前夹具绕开了 API）

### 7. ⚠️ 端口绑定异常（原因未查明）

不显式指定端口时，Tomcat 绑定到了 **62478** 并因该端口被占用而启动失败；
显式传 `--server.port=8086` 后正常。

- 配置本身是 `port: ${NEXORA_SERVER_PORT:8086}`，**默认值正确**
- 已排查：`SERVER_PORT` 环境变量**未设置**；`resources` 下无随机端口配置
- **未查明来源**。62478 与 WorkBuddy 的 MCP 代理端口 62474 接近，疑似环境注入，但无证据

**处理**：显式指定端口即可绕过，不阻塞。记为待查。

---

## 三、本次联调的额外收获

**「契约写对」与「系统能用」是两回事。** 前八轮的 657 个后端测试 + 86 个前端测试全绿，
但它们**都没有回答「一个新环境能不能跑起来并被使用」**。
第 6 项发现正是这类问题：它不影响任何测试，却直接决定系统能否交付。

---

## 四、复现步骤

```bash
# 后端（显式指定端口）
cd backend
JAVA_HOME=E:/Jdk/jdk21 mvn -B -pl Nexora_App spring-boot:run \
  -Dspring-boot.run.arguments="--server.port=8086"

# 前端
cd frontend && npm run dev

# 验证
curl http://127.0.0.1:8086/actuator/health
curl -o /dev/null -w "%{http_code}\n" http://127.0.0.1:8086/api/v1/projects        # 401
curl -X POST -H "Content-Type: application/json" \
  -d '{"username":"x","password":"x"}' \
  http://127.0.0.1:8086/api/v1/iam/auth/login                                       # IAM_INVALID_CREDENTIALS
```

> **本机注意**：5173 被**另一个项目**（`earthquake-rescue-frontend`）的 dev server
> 占用了 IPv4，Nexora 的 Vite 落在 IPv6。因此 `curl 127.0.0.1:5173` 打到的是别的项目，
> 需用 `curl "[::1]:5173"`。**这是我本机的端口冲突，不是项目缺陷。**
