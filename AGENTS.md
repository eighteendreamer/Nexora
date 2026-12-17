# Nexora 仓库开发规则

Nexora 是企业研发与运维一体化 SaaS，采用模块化单体、DDD 和插件架构，第一阶段不拆微服务。

## 任务范围与依据

- 问答、审查、方案默认只读。实现任务以用户要求的结果为验收目标。复杂或高风险改动先说明影响和验证计划。
- 改前查看 `git status --short`、目标文件及相关调用方和测试。遵循邻近代码和 [.editorconfig](.editorconfig)，保留用户已有改动，不做无关重构或批量格式化。
- 可自主实施、本地验证、修复并复验。遇阻先排查，在任务范围内换方法，继续不受阻的部分。改变交付目标、破坏性操作或变更外部环境须有明确授权，不得绕过权限、审批或测试。
- API、命令、配置和依赖行为先查仓库代码、测试、脚本及锁文件。设计意图查模块文档和[项目实施文档](企业研发与运维一体化SaaS_项目开发计划与工程实施文档_v1.0.md)。不确定时查对应版本官方文档与一手资料。冲突时说明差异，禁止凭记忆补全。

## 模块边界规则

1. 一个业务只归一个模块，模块自持领域模型、表与迁移、API、权限、测试和文档。跨模块只走公开的 `api` 包（Public API / Facade）、Domain Event 或 Infrastructure Adapter。禁止跨模块调用 Mapper、引用 Entity、直接改表、Controller 互调、串联内部 Service 或形成循环依赖。
2. 同一规则、状态机、事件流、权限判定、配置读取逻辑只能有一个可信实现。Controller 处理输入，应用层编排，领域层执行业务规则，适配器对接外部系统。禁止 Controller 直连 Mapper，`Nexora_Core` 不得依赖业务模块。
3. 核心与业务模块在 `backend/modules/`，启动聚合与架构测试在 `backend/Nexora_App/`。插件模块 `backend/plugins/Nexora_Plugin_API/` 在 v1 只做登记、扩展点和启停治理，禁止引入 PF4J 或装载外部代码。运维 Agent 不承载业务规则，Runner 与主控分进程运行。

## 实现与契约

- 沿用 [README 第二节](README.md) 的技术栈，版本以 [Maven 配置](backend/pom.xml)、[前端清单](frontend/package.json)及锁文件为准。PostgreSQL 为主库，Redis 不作主库。按模块版本段新增 Flyway 迁移，检查重号，不改已应用的迁移。
- DTO、API、事件、配置或 schema 变更须同步所有消费方、测试和契约文档，说明兼容性与迁移方式。对外返回 DTO 或快照，禁止直接暴露 Entity。
- React / TypeScript 页面复用 `frontend/src/components/ui/` 和 [API 客户端](frontend/src/lib/api-client.ts)。单对象查询允许无结果时，在模块 `api.ts` 将缺席的 `data` 转为 `null`。通过[模块注册表](frontend/src/app/module-registry.ts)协调菜单、Tab 与路由，验证模块关闭后入口和直接访问行为。后端独立鉴权。

## 租户、配置与安全

- 租户业务从可信的 `TenantContext` 获取租户，缺失时拒绝操作，不能仅凭请求参数授权。查询、写入、缓存键与失效、异步处理均须隔离租户。改动这些路径时补跨租户隔离测试。
- 可管理参数通过数据库、配置中心或后台动态调整，禁止硬编码。影响租户行为的设置按 `tenant_id` 保存、读取、缓存和变更。仅启动、基础设施、密钥托管等平台参数可全局共享。
- 凭据、密码、Token 和 API Key 走统一密钥管理。明文不得进入代码、示例、日志、审计、测试输出或提交记录。校验并限制外部输入，按场景参数化或转义。
- 高危操作须二次确认并审计，高危服务器操作还需审批。服务器命令、外部进程和 Agent 调用须设超时、限制输出、拦截危险命令。第一阶段 `Nexora_Database` 用户 SQL 查询默认只读。
- 核心路径须有可检索日志或明确错误返回，包含操作、脱敏输入摘要及 `traceId` 等上下文。禁止吞错、静默降级或向用户泄露内部细节。

## 开发顺序

按 [README 第八节](README.md) 的依赖顺序推进。新模块先核对[路线图](docs/ROADMAP.md)第二、五节和实际进度。模块对外名称统一为 `Nexora_<模块名称>`，涵盖文档、菜单、页面、接口说明、测试计划和进度记录。

## 模块开发交付物

- 新模块先在 `docs/modules/Nexora_<模块名称>/` 按[完整示例](docs/modules/Nexora_Log/)补齐 `00-scope.md` 和 `01-module-design.md` 至 `09-test-plan.md`，再编码。既有模块只更新受影响的文档。
- 模块验收覆盖后端 API 与文档、前端页面与 UI 一致性、权限、迁移、审计、日志、错误处理、模块启停、单元测试、集成测试和架构测试。按路线图第五节核对真实联调和交付记录。
- 功能或模块完成时同步更新 [docs/PROGRESS.md](docs/PROGRESS.md)，记录模块名、实现内容、前后端联调状态、验证结果及缺口。纯文档维护无需新增功能进度。

## 验证规则

按改动选择能证明结果的检查，修复缺陷时补回归测试。命令以 [CI](.github/workflows/ci.yml) 为准。Windows PowerShell 将 `./mvnw` 换为 `.\mvnw.cmd`，用引号包住含点号的完整 `-D` 参数。

| 改动 | 工作目录 | 验证 |
| --- | --- | --- |
| 纯文档或规则 | 仓库根目录 | `git diff --check`，核对引用路径、命令和配置 |
| 后端逻辑 | `backend/`，JDK 21 | `./mvnw -B test` 含 Checkstyle，默认排除集成测试 |
| 模块边界或依赖 | `backend/` | 补 Spring Modulith 或 ArchUnit 验证，运行 `./mvnw -B test -Dgroups=architecture` |
| 持久化、迁移或集成行为 | `backend/` | `./mvnw -B test -Dgroups=integration -Dnexora.test.excludedGroups=`，需 Docker，日志集成测试还需 Loki |
| 前端 | `frontend/`，CI 用 Node 22 | 首次安装用 `npm ci`，按需运行 `npm run lint`、`npm run format:check`、`npm run typecheck`、`npm run test`、`npm run build` |

- 集成命令末尾的空赋值用于清除父 POM 的默认排除项。核对本次 Surefire 报告或测试输出，**零用例、全跳过、仅编译均不能算测试通过**。
- 交互改动检查主流程、加载、空态和失败状态。真实联调按 [E2E 说明](scripts/e2e/README.md) 从仓库根目录执行，先确认后端连接专用 `nexora_e2e` 库。写入脚本不得指向开发库或生产库。Mock 和单测不能代替联调。

## 提交与交付

- 每个功能或模块完成且相关验证通过后立即本地提交。先用 `git diff --cached` 核对内容，只提交本次改动，一个提交只表达一个逻辑变更。验证失败或无法隔离用户改动时不提交，说明原因。未经授权不推送、不改写历史。
- 格式为 `【type(scope)】中文摘要`，scope 优先用模块名或子系统名。推荐 `feat`、`fix`、`refactor`、`test`、`docs`、`chore`、`perf`、`build`、`ci`。示例 `【test(Nexora_IAM)】补充跨租户权限测试`。必要时在正文说明原因。
- 交付时列出修改文件、实际运行的命令与结果、未验证项及原因、兼容性或配置注意事项和 commit ID（如有）。失败附脱敏后的关键原始输出。
