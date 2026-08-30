# Nexora 专属开发规则

> 适用范围：本仓库所有 Codex / AGENTS 兼容 AI 编程任务。
> 本规则以《企业研发与运维一体化 SaaS_项目开发计划与工程实施文档 v1.0》为项目事实来源。

## 信源优先级

1. 当前仓库中的现有代码、配置、测试、脚本
2. 本项目开发计划与工程实施文档
3. 官方文档与官方示例
4. 必要时的联网检索，一手来源优先

任何 API、框架机制、命令、配置项、依赖行为，都必须先查证后使用，禁止凭记忆补全。

## 项目定位

- 这是企业研发与运维一体化 SaaS，不是普通 CRUD 系统。
- 架构基线是 `Modular Monolith + DDD Modules + Plugin Architecture`。
- 第一阶段不拆微服务；真正需要运行时扩展的能力才使用 PF4J。
- 核心目标是：模块边界清晰、契约清晰、可测试、可验证、可关闭、可扩展。

## 命名规则

- 模块对外名称统一使用 `Nexora_<模块名称>`。
- 适用范围包括：模块标题、文档标题、菜单标题、页面标题、测试计划标题、进度记录中的模块名。
- 新增模块、页面、接口说明时，必须先对齐这一命名方式，禁止同一模块出现多套名称。

## 提交规范

- 使用规范化提交信息，格式为：`【type(scope)】中文summary`
- `scope` 优先使用模块名或子系统名，尽量对齐 `Nexora_<模块名称>`。
- 推荐 `type`：
  - `feat` 新功能
  - `fix` 修复缺陷
  - `refactor` 重构但不改变外部行为
  - `test` 测试相关
  - `docs` 文档相关
  - `chore` 构建、配置、杂项维护
  - `perf` 性能优化
  - `build` 构建系统或依赖变更
  - `ci` CI 配置变更
- 每个 commit 只表达一个逻辑变更，不混杂无关修改。
- summary 要简短、明确、可读，写“做了什么”，必要时在 body 写“为什么改”和验证结果。
- 功能或模块测试通过后再 commit，不允许用未验证的中间态充当完成态。

## 技术栈约束

### 后端

- JDK 21
- Kotlin
- Spring Boot 4
- Spring Framework 7
- Gradle Kotlin DSL
- Spring Modulith
- PF4J
- MyBatis-Flex
- PostgreSQL
- Redis
- Sa-Token
- Nacos 3
- Jakarta Validation
- Jackson
- OpenAPI
- WebSocket / SSE

### 前端

- React
- TypeScript
- Vite
- React Router
- TanStack Query
- Zustand
- Tailwind CSS
- shadcn/ui
- Radix UI
- React Hook Form
- Zod
- ECharts
- Monaco Editor
- Xterm.js
- Lucide

## 模块边界规则

- 模块分为 Core Modules、Business Modules、Plugin Modules。
- 模块只通过 `Public API / Facade`、`Domain Event`、`Infrastructure Adapter` 通信。
- 禁止跨模块：
  - Mapper 调用
  - Entity 引用
  - 直接数据库修改
  - Controller 调 Controller
  - Service 链式依赖地狱
- 一个业务只能属于一个模块。
- 每个模块必须自持领域模型、数据库、API、权限、测试与文档。

## 编码纪律

- 先设计，后编码。新增模块先补齐设计文档，再动手写实现。
- 先读后写。修改任何文件前，必须先看该文件及其相关上下文。
- 新代码必须贴近现有代码风格，优先遵守仓库既有约定。
- 不做无关重构，不顺手改格式，不污染 diff。
- DTO / API / 事件 / 配置 / schema 一旦改动，必须同步更新所有消费方。
- 不直接暴露 Entity 给前端。
- 不把 Common / Utils 变成业务垃圾桶。
- 配置项默认应设计为可运行时调整，不把可管理参数硬编码进代码。
- 同一规则、状态机、事件流、权限判定、配置读取逻辑只能有一个可信实现，禁止复制粘贴出第二套链路。

## 安全与数据规则

- 所有 Secrets 禁止明文进入代码、日志、审计、示例和提交记录。
- SSH 凭据、数据库密码、API Token、AI Key 等必须走统一密钥管理。
- 默认不信任外部输入，必须做校验、限制与转义。
- 高危操作必须二次确认并留审计痕迹。
- 第一阶段数据库查询默认只读，禁止随意开放写操作。

## 配置与租户规则

- 所有可配置项都应支持动态调节，优先走数据库配置、配置中心或管理后台，而不是写死在代码常量里。
- 只要配置会影响租户业务行为，就必须支持按租户维度生效，不能默认做成全局共享配置。
- 租户的系统设置必须归属于该租户自身，保存、读取、缓存、变更都要带租户上下文。
- 全局配置只允许用于平台级基础能力，例如启动参数、基础设施连接、密钥托管、非租户化的运维参数。
- 任何“看起来像系统设置”的业务配置，都先判断是否应下沉为 `tenant_id` 维度的数据，而不是全局参数。

## 日志与错误处理

- 任何核心路径都必须保留可检索日志或明确错误返回。
- 禁止吞错、静默降级和无上下文报错。
- 错误信息必须说明操作、输入和上下文。
- 服务器命令、外部进程、Agent 调用必须有超时、输出限制和危险命令拦截。

## 验证规则

- 声称完成前，必须实际运行编译、测试、lint 或手动验证。
- 不能用“应该可以”代替验证结果。
- 失败要如实报告，带上真实输出。
- 优先使用现有项目的测试体系：Unit、Integration、Architecture Test、E2E。
- 涉及模块边界的改动，必须补 Spring Modulith / ArchUnit 类验证。
- 每个功能或模块在完成且测试通过后，都必须立即提交 Git commit，commit 信息应说明本次完成内容与原因。
- 交付时必须说明：修改了哪些文件、实际运行了哪些命令、测试结果、未执行的验证项及原因、兼容性或配置注意事项；若已提交，报告 commit id。

## 开发顺序

建议顺序：

1. 基础工程
2. Tenant
3. Organization
4. IAM
5. System
6. Audit
7. Project
8. Requirement
9. Task / Issue / TestCase
10. Server / Agent / Resource
11. Monitor / Log
12. CI/CD / Artifact / Deployment
13. Database / Report / Storage / Notification
14. AI / Plugin / Billing

不要按功能清单顺序随意开工。

## 已知踩坑速查

- 不要写 `Controller -> Service -> Mapper` 的无设计堆代码。
- 不要把所有模块都做成 PF4J 插件。
- 不要把 Redis 当主数据库。
- 不要让 Agent 承担业务规则。
- 不要让 Runner 和主控进程混跑。
- 不要把数据库查询默认做成可写。
- 不要把高危服务器操作做成无审批一键执行。

## 模块开发交付物

任何模块开始编码前，优先补齐：

- `01-module-design.md`
- `02-domain-model.md`
- `03-database-design.md`
- `04-api-contract.md`
- `05-permission-matrix.md`
- `06-event-contract.md`
- `07-ui-pages.md`
- `08-reference-projects.md`
- `09-test-plan.md`

任何模块或功能完成后，必须同步更新项目开发进度文档，至少记录：

- 当前完成的模块 / 功能名称
- 已实现的功能点
- 前后端是否已联调通过
- 已完成的测试与验证结果

若仓库尚未建立独立的进度文档，则先更新项目开发计划与工程实施文档作为临时进度记录；后续若新增专门的进度文档，以专门文档为准。

模块完成时，至少应具备：

- 后端 API
- 前端页面
- 权限
- 数据库迁移
- 单元测试
- 集成测试
- Architecture Test
- API 文档
- 审计
- 日志
- 错误处理
- UI 一致性
- 无非法模块依赖

## 备注

本仓库当前以设计文档为主，若后续补齐代码、Gradle、Vite、CI 配置，应以实际工程文件重新确认构建、测试与 lint 命令，禁止提前臆造。
