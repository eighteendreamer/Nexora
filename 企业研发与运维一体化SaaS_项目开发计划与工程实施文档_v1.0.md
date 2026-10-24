# 企业研发与运维一体化 SaaS
## 项目开发计划与工程实施文档 v1.0

> 文档状态：开发基线  
> 日期：2026-08-30  
> 目标：让开发团队可以按照本文件直接拆任务、建模块、设计数据库、开发前后端、联调、测试和验收。  
> 核心原则：先定义边界与契约，再编码；禁止“Controller → Service → Mapper”式无设计堆代码。

---

# 1. 项目目标

本系统是一套面向企业内部研发团队的 SaaS 平台，统一管理：

1. 项目管理
2. 企业组织与人员
3. 权限与租户
4. 服务器管理
5. 服务器资源发现与可视化管理
6. 服务器流量/性能监控
7. 日志与告警
8. AI 运维分析
9. CI/CD
10. 制品与安装包分发
11. 对象存储
12. 数据库连接与只读查询
13. 自定义数据报表
14. 企业内部需求发布
15. 测试用例管理
16. 邮件、短信、支付
17. 系统自定义
18. 审计与安全

系统最终形成：

需求 → 项目 → 任务/Issue → 测试用例 → Git → CI → 制品 → 部署 → 服务器 → Docker/Nginx/数据库 → 监控/日志 → AI 分析 → 问题/需求

---

# 2. 已确认技术栈

## 2.1 后端

- JDK 21
- Java
- Spring Boot 4
- Spring Framework 7
- Maven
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
- WebSocket
- SSE

## 2.2 前端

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

## 2.3 基础设施

- Docker
- Docker Compose
- Nginx
- PostgreSQL
- Redis
- Elasticsearch 9
- S3 Compatible Storage
- Harbor

## 2.4 可观测性

- OpenTelemetry
- OTel Collector
- Prometheus
- Grafana
- Loki
- Tempo
- Alertmanager
- Node Exporter
- cAdvisor

## 2.5 测试

- JUnit 5
- Mockito
- AssertJ
- Testcontainers
- ArchUnit
- Spring Modulith Test
- Vitest
- React Testing Library
- Playwright

---

# 3. 总体工程架构

采用：

> Modular Monolith + Domain-driven Modules + Plugin Architecture

而不是第一天就拆微服务。

## 3.1 三层模块体系

### Core Modules

- tenant
- organization
- iam
- system
- audit

### Business Modules

- project
- requirement
- task
- issue
- testcase
- server
- resource
- monitor
- log
- cicd
- deployment
- artifact
- database
- report
- storage
- notification
- billing
- ai

### Plugin Modules

- plugin-api
- provider plugins
- integration plugins

---

# 4. 模块化原则

## 4.1 一个模块必须拥有自己的领域边界

例如 server 模块负责：

- Server
- Credential
- Connection
- ServerGroup

resource 模块负责：

- Application
- Container
- NginxSite
- Process
- Port
- DatabaseResource

server 模块不得直接修改 resource 表。

## 4.2 模块之间只允许三种通信

1. Public API / Facade
2. Domain Event
3. Infrastructure Adapter

禁止：

- 跨模块 Mapper 调用
- 跨模块 Entity 引用
- 跨模块直接修改数据库
- Controller 调 Controller
- Service 链式调用形成依赖地狱

## 4.3 热插拔

业务模块：

- 支持 enabled/disabled
- 前端菜单动态注册
- 权限动态注册
- 模块状态可配置

真正的运行时插件：

- 使用 PF4J
- 适用于支付、短信、AI Provider、存储 Provider、Git Provider、测试系统 Provider 等

不要把所有核心业务模块都做成 PF4J Plugin。

---

# 5. 仓库结构

```text
project-platform/
├── backend/
│   ├── platform-app/
│   ├── platform-core/
│   ├── modules/
│   │   ├── tenant/
│   │   ├── organization/
│   │   ├── iam/
│   │   ├── system/
│   │   ├── audit/
│   │   ├── project/
│   │   ├── requirement/
│   │   ├── task/
│   │   ├── issue/
│   │   ├── testcase/
│   │   ├── server/
│   │   ├── resource/
│   │   ├── monitor/
│   │   ├── log/
│   │   ├── cicd/
│   │   ├── deployment/
│   │   ├── artifact/
│   │   ├── database/
│   │   ├── report/
│   │   ├── storage/
│   │   ├── notification/
│   │   ├── billing/
│   │   └── ai/
│   └── plugins/
│       ├── plugin-api/
│       └── plugins/
├── frontend/
├── agent/
├── deploy/
├── docs/
└── scripts/
```

---

# 6. 单模块标准目录

每个后端模块统一：

```text
module/
├── api/
├── application/
│   ├── command/
│   └── query/
├── domain/
│   ├── model/
│   ├── repository/
│   ├── service/
│   └── event/
├── adapter/
│   ├── input/
│   │   └── web/
│   └── output/
│       ├── persistence/
│       └── external/
├── infrastructure/
└── ModuleConfiguration.java
```

前端：

```text
modules/project/
├── api.ts
├── types.ts
├── routes.tsx
├── permissions.ts
├── pages/
├── components/
└── hooks/
```

---

# 7. UI 设计基线

主题：

```ts
primaryColor: '#111827'
primaryColorHover: '#000000'
textColorBase: '#1F2937'
textColor2: '#6B7280'
borderColor: '#E5E7EB'
```

UI 风格：

- 企业级
- 极简
- 高密度但不拥挤
- 黑/白/灰为主体
- 状态色仅用于成功、警告、错误、信息
- 默认使用 shadcn/ui
- 禁止每个模块自行创造 Button/Dialog/Table/Select
- 不使用大量渐变
- 不使用无意义的大阴影
- 不使用五颜六色 Dashboard

---

# 8. 模块开发统一交付物

任何模块开始编码前，必须完成：

```text
01-module-design.md
02-domain-model.md
03-database-design.md
04-api-contract.md
05-permission-matrix.md
06-event-contract.md
07-ui-pages.md
08-reference-projects.md
09-test-plan.md
```

模块完成必须具备：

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
- UI 统一
- 无非法模块依赖

---

# 9. 模块开发计划总表

| 编号 | 模块 | 优先级 | 主要业务 | 参考项目 |
|---|---|---:|---|---|
| M00 | 基础工程 | P0 | 工程骨架、模块体系、异常、日志 | Spring Modulith |
| M01 | 租户 | P0 | SaaS Tenant、隔离 | Keycloak/Casbin 思路 |
| M02 | 组织人员 | P0 | 企业、部门、团队、人员 | Keycloak |
| M03 | IAM | P0 | 用户、角色、权限、数据权限 | Sa-Token/Casbin |
| M04 | 系统 | P0 | 模块、菜单、字典、自定义字段 | Appsmith/ToolJet 思路 |
| M05 | 审计 | P0 | 操作、登录、安全、命令审计 | 1Panel/Harbor |
| M06 | 项目 | P1 | 项目、成员、迭代、看板 | Plane |
| M07 | 需求 | P1 | 内部需求发布、评审、流转 | Plane |
| M08 | Task/Issue | P1 | 任务、Bug、评论、标签 | Plane |
| M09 | TestCase | P1 | 测试套件、用例、步骤、版本 | QA Studio |
| M10 | Server | P1 | 服务器、SSH、凭据、分组 | 1Panel/Coolify/Spug |
| M11 | Resource | P1 | Docker/Nginx/进程/项目发现 | 1Panel/Coolify |
| M12 | Monitor | P2 | CPU、内存、磁盘、网络、流量 | Prometheus/Grafana |
| M13 | Log | P2 | 日志采集、检索、告警 | Loki/Elasticsearch |
| M14 | CI/CD | P2 | Pipeline、Runner、Job、日志 | Woodpecker |
| M15 | Deployment | P2 | 发布、回滚、健康检查 | Coolify |
| M16 | Artifact | P2 | 制品、版本、仓库、分发 | Harbor |
| M17 | Database | P2 | DB 连接、Schema、只读查询 | Appsmith/ToolJet |
| M18 | Report | P2 | Dataset、图表、报表、Dashboard | Appsmith/ToolJet/Metabase |
| M19 | Storage | P2 | Bucket、Object、上传下载 | S3/MinIO |
| M20 | Notification | P2 | Email/SMS/站内/Provider | Novu |
| M21 | Billing | P3 | 产品、套餐、订阅、支付 | Stripe/Provider Adapter |
| M22 | AI | P3 | AI Gateway、监控分析、SQL、报告 | 自研 |
| M23 | Plugin | P3 | Provider、扩展、安装卸载 | PF4J |

---

# 10. M00 基础工程

## 业务

- Spring Boot 4 工程
- Maven 多模块
- Spring Modulith
- Nacos
- Redis
- PostgreSQL
- MyBatis-Flex
- 统一异常
- 统一响应
- TraceId
- OpenAPI
- 审计基础能力
- 权限基础能力
- Feature Flag
- Module Registry

## 技术

- Java
- JDK 21
- Spring Boot 4
- Spring Modulith
- Maven
- MyBatis-Flex

## 验收

- 所有模块能独立编译
- 模块依赖检查通过
- Spring Modulith verify 通过
- CI 可执行 test/build
- 本地 Docker Compose 一键启动基础设施

---

# 11. M01 Tenant

## 业务

- 租户创建
- 租户禁用
- 租户切换
- 租户配置
- 租户管理员
- 租户资源隔离
- 租户数据范围
- 租户级 Feature Flag

## 核心表

```text
tenant
tenant_member
tenant_setting
tenant_feature
```

## 技术

- PostgreSQL
- Redis
- Sa-Token

## 关键原则

所有业务表默认具备：

```text
tenant_id
```

租户上下文由安全上下文统一获取。

---

# 12. M02 Organization

## 业务

- 企业信息
- 部门树
- 团队
- 岗位
- 员工
- 员工部门关系
- 员工团队关系
- 员工状态
- 邀请加入企业
- 离职/禁用

## 核心表

```text
organization
department
team
employee
employee_department
employee_team
position
```

## 参考

Keycloak 的组织/用户/角色边界设计。

---

# 13. M03 IAM

## 业务

- 登录
- 登出
- Session
- 用户
- 角色
- 权限
- 菜单权限
- API 权限
- 按钮权限
- 数据权限
- 角色继承
- 项目级权限
- 服务器级权限
- 高危操作权限

## 权限模型

```text
Tenant
  ↓
Organization
  ↓
Role
  ↓
Permission
  ↓
Resource
  ↓
Action
  ↓
Data Scope
```

## 权限命名

```text
project:view
project:create
project:update
project:delete
server:view
server:terminal
server:restart
deployment:deploy
deployment:rollback
database:query
```

## 参考

- Sa-Token
- Casbin

---

# 14. M04 System

## 业务

- 菜单管理
- 模块管理
- Feature Flag
- 系统参数
- 字典
- 自定义字段
- 自定义状态
- 自定义标签
- 系统主题
- 文件配置
- 国际化配置

## Custom Field

```text
custom_field_definition
custom_field_value
```

支持：

- string
- text
- number
- decimal
- boolean
- date
- datetime
- select
- multi_select
- user
- department
- project
- server

---

# 15. M05 Audit

## 业务

- 登录日志
- 登录失败
- 操作日志
- 权限拒绝
- API 调用
- 高危操作
- SSH 命令
- 部署操作
- 文件操作
- 数据库查询

## 高危操作

必须二次确认：

- 删除服务器
- 重启服务器
- 删除容器
- 停止项目
- 回滚部署
- 删除制品
- 执行数据库查询

---

# 16. M06 Project

## 业务

- 创建项目
- 项目归档
- 项目成员
- 项目角色
- 项目状态
- 项目标签
- 项目视图
- 项目看板
- Sprint/Cycle
- Milestone
- 项目时间线
- 项目文档入口
- 项目统计

## 核心实体

```text
project
project_member
project_role
project_label
project_cycle
project_milestone
project_view
```

## 前端页面

```text
/projects
/projects/:id/overview
/projects/:id/board
/projects/:id/issues
/projects/:id/cycles
/projects/:id/members
/projects/:id/settings
```

## 参考

Plane。

重点研究：

- Project
- Workspace
- Issue
- Cycle
- Module
- View
- Roadmap

不要直接复制代码。

---

# 17. M07 Requirement

## 业务

这是“企业内部需求发布”模块。

- 新建需求
- 需求模板
- 需求提交
- 需求评审
- 需求驳回
- 需求确认
- 需求拆解
- 需求优先级
- 需求负责人
- 需求截止时间
- 需求关联项目
- 需求关联任务
- 需求关联测试用例
- 需求变更记录
- 需求评论
- 附件

## 状态

```text
DRAFT
SUBMITTED
REVIEWING
REJECTED
APPROVED
IN_PROGRESS
DONE
CANCELLED
```

## 核心关系

```text
Requirement
 ├── Project
 ├── Task
 ├── Issue
 └── TestCase
```

---

# 18. M08 Task / Issue

## Task

- 创建
- 分配
- 优先级
- 状态
- 截止日期
- 标签
- 评论
- 附件
- 子任务
- 工时
- 关联需求

## Issue

- Bug
- Incident
- Improvement
- Technical Debt

## 状态机

```text
TODO
IN_PROGRESS
REVIEW
DONE
CANCELLED
```

Bug 可增加：

```text
REOPENED
VERIFIED
```

## 参考

Plane。

---

# 19. M09 TestCase

> 当前只做测试用例管理，不实现测试执行。

## 业务

- 测试项目
- 测试套件
- 测试目录树
- 测试用例
- 前置条件
- 测试步骤
- 预期结果
- 优先级
- 标签
- 用例状态
- 用例版本
- 附件
- 需求关联
- Issue 关联
- 项目关联

## 核心表

```text
test_project
test_suite
test_case
test_case_step
test_case_version
test_case_tag
test_case_link
test_case_attachment
```

## 不实现

- Test Runner
- 自动化测试执行
- 测试环境管理
- 性能测试
- E2E 执行
- 测试结果采集

## 外部测试项目接入预留

定义：

```java
public interface TestProvider {
    void createRun(...);
    void getRun(...);
    void cancelRun(...);
}
```

第一阶段只定义接口，不实现。

## 参考

QA Studio。

---

# 20. M10 Server

## 业务

- 添加服务器
- SSH Key
- 密码凭据
- Server Group
- Environment
- Tag
- 在线状态
- SSH 测试
- CPU
- Memory
- Disk
- Network
- OS
- Kernel
- IP
- Hostname
- 端口
- 在线终端
- 文件管理
- 命令执行
- 服务器删除

## Server Agent

建议最终采用 Go Agent。

原因：

- 单文件部署
- 低资源占用
- Linux 兼容性好
- 系统调用能力强
- Docker/Nginx/Process 探测方便

Agent 只负责采集与执行，不包含业务规则。

## 参考

1Panel、Coolify、Spug。

---

# 21. M11 Resource

这是系统最重要的差异化模块之一。

## 目标

自动发现服务器中：

- Docker Container
- Docker Compose
- Image
- Volume
- Network
- Nginx Site
- Process
- Port
- Database
- Application

## Discovery

Agent 执行：

```text
docker ps
docker compose ls
docker images
docker volume ls
docker network ls
nginx -T
systemctl list-units
ss -lntp
ps aux
```

## Resource Resolver

自动建立：

```text
Project
  ↓
Application
  ↓
Container
  ↓
Port
  ↓
Nginx
  ↓
Domain
```

## 操作

- Start
- Stop
- Restart
- Remove
- Clean
- Logs
- Terminal
- Inspect
- Rebuild
- Deploy

## 参考

1Panel + Coolify。

---

# 22. M12 Monitor

## 业务

服务器监控：

- CPU
- Load
- Memory
- Swap
- Disk
- IO
- Network
- Traffic In
- Traffic Out
- Packet
- TCP
- Process

应用监控：

- HTTP
- TCP
- Port
- Response Time
- Error Rate
- Availability

容器监控：

- CPU
- Memory
- Network
- IO
- Restart Count

## 技术

- Prometheus
- Node Exporter
- cAdvisor
- ECharts
- Alertmanager

> ⚠️ **第一阶段口径回写（2026-10-12；权威在 `docs/modules/Nexora_Monitor/00-scope.md` 的 D2 / D5）**：
> - **不引入** Prometheus / Node Exporter / Alertmanager ——
>   分层保留（§59）与多档展示（§42）由 **PostgreSQL + 应用层**承担，
>   理由逐条见 M12 `00-scope` §3.2（上表是**技术清单**，不是**第一阶段取舍**）；
> - ✅ **引入 cAdvisor**（容器监控 5 项的唯一来源，2026-10-12 拍板）：
>   它是**每台目标机部署一次**的常驻容器；M12 以「**实时抓取**」读它（不落库、不存历史），
>   实现与限制见 M12 `00-scope` §9.4 / §9.5。

## 页面

```text
/monitor
/monitor/servers/:id
/monitor/applications/:id
/monitor/alerts
/monitor/rules
```

---

# 23. M13 Log

## 业务

- 日志源
- 日志采集
- 日志搜索
- 日志过滤
- 时间范围
- 关键字
- JSON 日志解析
- 日志规则
- 日志告警
- 日志上下文
- 日志关联部署

## 技术

第一阶段：

```text
Loki
```

结构化搜索量很大时：

```text
Elasticsearch 9
```

## 关联

```text
Log
 ↓
Deployment
 ↓
Application
 ↓
Server
 ↓
Project
```

---

# 24. M14 CI/CD

## 业务

- Git Provider
- Repository
- Pipeline
- Workflow
- Stage
- Job
- Runner
- Trigger
- Variable
- Secret
- Build
- Test
- Package
- Publish
- Deploy
- Log
- Retry
- Cancel

## Pipeline 示例

```yaml
stages:
  - checkout
  - install
  - test
  - build
  - package
  - publish
  - deploy
```

## Trigger

- Push
- Tag
- Pull Request
- Manual
- Schedule
- Webhook

## 参考

Woodpecker CI。

重点参考：

- Pipeline
- Workflow
- Step
- Agent/Runner
- Plugin
- YAML Workflow

---

# 25. M15 Deployment

## 业务

- Deployment
- Target
- Environment
- Version
- Release
- Health Check
- Rollback
- Deployment History

## 发布策略

第一阶段：

- Stop & Replace
- Rolling

后续：

- Blue/Green
- Canary

## 发布流程

```text
Pipeline
 ↓
Artifact
 ↓
Target
 ↓
PreCheck
 ↓
Backup
 ↓
Deploy
 ↓
HealthCheck
 ↓
Success / Rollback
```

## 参考

Coolify。

---

# 26. M16 Artifact

## 业务

- Artifact
- Version
- Repository
- Build
- Upload
- Download
- Distribution
- Retention
- Release

## 支持

- Docker Image
- JAR
- ZIP
- TAR
- Binary
- APK
- DEB
- RPM

## Harbor

Docker/OCI 相关能力优先使用 Harbor，而不是自己重新实现 Registry。

参考：

- Project
- Repository
- Tag
- Artifact
- Scan
- Audit
- API

---

# 27. M17 Database

## 目标

连接服务器中某个项目数据库。

## 业务

- Connection
- Credential
- Database
- Schema
- Table
- Column
- Query
- Query History

## 第一阶段

只允许：

```text
SELECT
WITH
EXPLAIN
```

禁止：

```text
INSERT
UPDATE
DELETE
DROP
ALTER
TRUNCATE
CREATE
GRANT
REVOKE
```

## 安全链路

```text
SQL
 ↓
SQL Parser
 ↓
Permission
 ↓
Read Only
 ↓
Timeout
 ↓
Limit
 ↓
Execute
```

---

# 28. M18 Report

这是“针对服务器内部某个项目数据库查询数据生成报表”。

## 业务

- DataSource
- Dataset
- Query
- Filter
- Dimension
- Metric
- Chart
- Dashboard
- Report
- Export

## 图表

- Table
- Line
- Bar
- Area
- Pie
- Funnel
- KPI
- Ranking

## 查询

```text
DataSource
 ↓
Dataset
 ↓
Query
 ↓
Transform
 ↓
Chart
 ↓
Dashboard
```

## 参考

Appsmith、ToolJet、Metabase。

不要直接照搬低代码 Builder；只参考：

- 数据源模型
- Query 模型
- Table/Chart 交互
- 权限
- Dashboard

---

# 29. M19 Storage

## 业务

- Bucket
- Object
- Folder
- Upload
- Multipart Upload
- Download
- Presigned URL
- Permission
- Lifecycle
- Provider

## Provider

```text
S3
MinIO
OSS
COS
R2
```

统一：

```java
public interface StorageProvider {
    // ...
}
```

---

# 30. M20 Notification

## 业务

- Email
- SMS
- In-App
- Webhook
- Template
- Workflow
- Provider
- Retry
- Delivery Log
- User Preference

## Provider Adapter

```text
EmailProvider
SmsProvider
WebhookProvider
```

## 参考

Novu。

参考其多渠道通知、Workflow、Provider、Notification Center 的产品设计。

---

# 31. M21 Billing

如果本系统最终需要 SaaS 商业化：

## 业务

- Product
- Plan
- Subscription
- Invoice
- Payment
- Refund
- Usage
- Coupon

## Provider

```text
Stripe
支付宝
微信支付
PayPal
```

统一：

```java
public interface PaymentProvider {
    // ...
}
```

支付模块必须和订单/业务模块解耦。

---

# 32. M22 AI

AI 不是独立聊天窗口，而是平台能力。

## AI Gateway

```text
AiGateway
 ├── OpenAI Provider
 ├── Anthropic Provider
 ├── Gemini Provider
 ├── Local Model
 └── Custom Provider
```

## AI Ops

输入：

- Metric
- Log
- Deployment
- Server
- Git
- Database

输出：

- Anomaly
- Root Cause
- Recommendation
- Risk
- Suggested Action

## AI SQL

用户：

> 查询过去 7 天订单量

系统：

```text
自然语言
 ↓
Schema Context
 ↓
SQL Generation
 ↓
SQL Validation
 ↓
ReadOnly
 ↓
Execute
 ↓
Result
 ↓
Chart
```

## AI Report

自然语言生成：

- Dataset
- Dimension
- Metric
- Chart
- Dashboard

所有 AI 生成 SQL 必须经过安全校验。

---

# 33. M23 Plugin

## 适合插件化的对象

- Payment Provider
- SMS Provider
- Email Provider
- Storage Provider
- AI Provider
- Git Provider
- Test Provider
- Database Driver
- Notification Provider

## PF4J 设计

```text
plugin-api
    ↓
ExtensionPoint
    ↓
Plugin
    ↓
Provider
```

插件必须具备：

- id
- name
- version
- author
- apiVersion
- dependencies
- permissions

插件安装：

```text
Upload
 ↓
Verify Signature
 ↓
Validate Metadata
 ↓
Install
 ↓
Load
 ↓
Enable
```

---

# 34. 前端页面规划

## 工作台

- Dashboard
- Project Overview
- Server Overview
- Deployment
- Alerts
- Todo
- Recent Activity

## 企业

- Organization
- Department
- Team
- Employee

## 项目

- Project List
- Project Overview
- Board
- Task
- Issue
- Requirement
- Cycle
- Milestone
- Members
- Settings

## 测试

- Test Projects
- Suites
- Test Cases
- Test Case Editor
- Traceability

## 运维

- Servers
- Server Detail
- Terminal
- Files
- Docker
- Nginx
- Processes
- Applications
- Resources

## CI/CD

- Pipelines
- Pipeline Detail
- Workflow Editor
- Runs
- Logs
- Runners
- Variables
- Secrets
- Repositories

> ⚠️ **M14 补充（2026-10-13）**：`Repositories` 为本段**第 9 项**——M14 写 `07-ui-pages.md` 时发现：
> 原 8 项里**没有「仓库」**，而 M14 的端点 1–5（仓库列表/建/改/删/轮换 webhook token）与权限点
> `ci:repository:manage` **必须**有页面落点，否则「第一个仓库建不出来」→ pipeline 无从创建
> （详见 M14 `07-ui-pages.md` §一）。
> 路由：`/ci/repositories`。M14 页面合计 **8 页**：Pipelines（`/ci`）、Pipeline Detail + Workflow Editor
> （`/ci/pipelines/:id`，并页）、Runs（`/ci/runs`）、Logs（`/ci/runs/:id`）、Runners（`/ci/runners`）、
> Variables（`/ci/variables`）、Secrets（`/ci/secrets`）、Repositories（`/ci/repositories`）。

## 部署

- Releases
- Release Detail
- Targets
- Environments

> ⚠️ **M15 补充（2026-10-17）**：本段为**新增** —— §34 原文只有「工作台」里的一个
> `Deployment` 卡片，**没有部署段**，而 §25 给了 8 项业务（Deployment / Target /
> Environment / Version / Release / Health Check / Rollback / Deployment History）。
> 与 M14「CI/CD 段缺 Repositories」同型但更彻底（M14 是少 1 项，M15 是一项都没有）。
> 路由：`/deploy`（发布）、`/deploy/releases/:id`（发布详情 = 下钻）、`/deploy/targets`（部署目标）、
> `/deploy/environments`（环境）。M15 页面合计 **4 页**，侧栏 **3 项**
> （详见 M15 `07-ui-pages.md` §一/§二）。

## 制品

- Artifacts
- Artifact Detail
- Repositories

> ⚠️ **M16 补充（2026-10-19）**：本段为**新增** —— §34 原文只有 CI/CD 段里的一句
> 「Git → Build → Artifact → Deploy」，**没有制品页面**（详见 `Nexora_Artifact/00-scope.md` §八）。
> 路由：`/artifacts`（制品列表 + 登记）、`/artifacts/:id`（详情：下载 / 复制引用 / 核对字节 / 删除）、
> `/artifacts/repositories`（仓库：类型 / 保留期 / 清理过期）。
> ⚠️ **Docker/OCI 不自建 registry**（§26 的硬约束）：镜像只登记**坐标**，拉取与扫描用 Harbor。

## 监控

- Overview
- Server Metrics
- Network
- Traffic
- Applications
- Containers
- Alerts
- Rules

## 日志

- Search
- Sources
- Rules

> ⚠️ **M13 补充（2026-10-12）**：本段为 **M13 Log 首次定义** —— §34 原先**没有日志段**
> （缺口由 M13 `00-scope` §1.4 逐行核出；**用户已确认 3 页**）。
> 路由：`/logs`（日志检索）/ `/logs/sources`（日志源）/ `/logs/rules`（日志规则）。
> ⚠️ CI/CD 段里那个 `Logs` 是 **pipeline 运行日志（归 M14）**，与 M13 **不是一回事**。

## 数据

- Database Connections
- Schema
- Query
- Query History
- Dataset
- Report
- Dashboard

## 计费

- Billing
- Catalog
- Invoices

> ⚠️ **M21 补充（2026-10-20）**：本段为 **M21 Billing 首次定义** —— §34 原先**没有计费段**
> （缺口由 M21 `00-scope` §六 逐行核出；**第三次同型缺口**，前两次是 M13 日志、M16 制品）。
> 路由：`/billing`（计费概览）/ `/billing/catalog`（商品与套餐）/ `/billing/invoices`（账单与支付）。
> ⚠️ 本平台 **v1 不接真实支付渠道**（只有 `MANUAL` 线下确认）—— 见 `Nexora_Billing/00-scope.md` §三。

## 智能

- AI Overview
- AI Ops
- AI SQL

> ⚠️ **M22 补充（2026-10-20）**：本段为 **M22 AI 首次定义** —— §34 原先**没有智能段**
> （缺口由 M22 `00-scope.md` §六 逐行核出；**第四次同型缺口**，前三次是 M13 日志、M16 制品、M21 计费）。
> 路由：`/ai`（概览：Provider 状态 + 调用记录 + 用量）/ `/ai/ops`（运维分析）/ `/ai/sql`（自然语言 → SQL 提案）。
> ⚠️ **AI Report 没有独立页面**：它是 M18 新建数据集对话框上的一个「AI 起草」按钮
> （草稿不落库，只预填 M18 的表单）—— 见 `Nexora_AI/00-scope.md` §3.4。
> ⚠️ §32 的第一句是「**AI 不是独立聊天窗口，而是平台能力**」→ 本模块**没有**会话/聊天页。

## 插件

- Plugins
- Extension Points

> ⚠️ **M23 补充（2026-10-20）**：本段为 **M23 Plugin 首次定义** —— §34 原先**没有插件段**
> （缺口由 M23 `00-scope.md` §六 逐行核出；**第五次同型缺口**，前四次是 M13 日志、M16 制品、M21 计费、M22 AI）。
> 路由：`/plugins`（插件登记）/ `/plugins/extension-points`（扩展点目录）。
> ⚠️ **v1 不装载插件代码**（`Nexora_Plugin/01-module-design.md` D2301）：JDK 21 已移除 SecurityManager（JEP 411），
> 同 JVM 装载外部 jar 等于把服务器交给它。→ v1 只有「登记 + 校验 + 治理意义上的启停」，**没有上传/装载**。
> ⚠️ 插件的 `permissions` 是**声明式**的（用于审核），**不是**运行时边界。

## 系统

- Users
- Roles
- Permissions
- Modules
- Menus
- Settings
- Custom Fields
- Audit
- Notifications
- Plugins

---

# 35. 页面组件统一规则

优先使用 shadcn/ui：

- Button
- Input
- Select
- Combobox
- Dialog
- Drawer
- Sheet
- Popover
- Command
- Tabs
- Card
- Table
- Badge
- Alert
- Tooltip
- Breadcrumb
- Pagination
- Calendar
- Form

复杂组件：

- ECharts
- Monaco
- Xterm.js
- React Flow（Pipeline 编排时引入）

---

# 36. 数据库总体分区

不建议第一天把所有表塞进 public。

建议 PostgreSQL Schema：

```text
core
project
devops
infra
observability
data
platform
audit
```

例如：

```text
core.tenant
core.organization
core.user

project.project
project.task
project.issue

devops.pipeline
devops.deployment
devops.artifact

infra.server
infra.resource
infra.database

observability.alert
observability.metric

data.dataset
data.report

platform.notification
platform.storage
```

是否最终物理拆 Schema，由实际迁移成本决定；逻辑模块边界必须先建立。

---

# 37. Redis 使用边界

Redis 只负责：

- Session
- Cache
- Distributed Lock
- Rate Limit
- Temporary State
- Job State
- Pub/Sub
- SSE/WebSocket 临时状态

禁止把 Redis 当主数据库。

---

# 38. Elasticsearch 使用边界

优先用于：

- 日志
- 全文搜索
- 大规模审计检索
- 高维事件搜索

业务主数据仍然：

> PostgreSQL

> ⚠️ **第一阶段口径回写（M13，2026-10-12；权威在 `docs/modules/Nexora_Log/00-scope.md` 的 D1）**：
> 「日志优先用 ES」是**量级触发后的选项**，不是第一阶段取舍 ——
> **第一阶段日志走 Loki**（§23 原文：Loki → 结构化搜索量很大时再考虑 Elasticsearch 9）。
> 本节的各场景在本平台当前阶段的归属：**日志 = Loki（M13）**；大规模审计检索 = **M05 的 PG 分区表**（已在用）；
> 全文搜索 / 高维事件搜索 = **未上线**（等量级触发后单独评估）。⚠️ **两处口径必须写在一处** ——
> 否则下一个人会照本节直接上 ES（这正是 `00-scope` §1.2 登记的回写原因）。

---

# 39. Nacos 使用边界

Nacos 负责：

- Service Discovery
- Configuration
- Environment Config

第一阶段模块化单体中不要为了“看起来微服务化”而大量注册内部模块。

---

# 40. Agent 架构

```text
Control Plane
     ↓
Agent Gateway
     ↓
Server Agent
     ↓
Linux
```

Agent API：

```text
GET /system
GET /metrics
GET /processes
GET /docker
GET /nginx
POST /command
POST /resource/action
```

所有命令必须：

- 权限验证
- 审计
- 超时
- 输出限制
- 危险命令拦截

---

# 41. 服务器资源识别算法

第一阶段使用规则：

```text
Container
 ├── labels
 ├── image
 ├── compose project
 ├── ports
 └── mounts

Nginx
 ├── server_name
 ├── proxy_pass
 └── upstream

Process
 ├── pid
 ├── command
 └── port
```

Resolver 根据：

```text
domain
port
container
compose
nginx
process
database
```

建立 ResourceRelation。

后续再加入 AI Resolver。

---

# 42. 流量监控

采集：

- RX bytes
- TX bytes
- Packets
- TCP connections
- HTTP requests
- Response time
- HTTP status
- Container network
- Application traffic

展示：

```text
实时
5m
15m
1h
6h
24h
7d
30d
```

---

# 43. AI 流量分析

AI 不直接读取原始高频指标。

先做：

```text
Metric Aggregator
 ↓
Feature Extraction
 ↓
Anomaly Detection
 ↓
AI Context
 ↓
LLM
```

AI 输入：

```text
过去 24h 流量
历史基线
异常时间点
部署记录
日志
服务器负载
```

输出：

```text
异常等级
异常原因
相关部署
相关服务
建议处理
```

---

# 44. API 规范

统一：

```text
/api/v1/{module}/...
```

例如：

```text
GET    /api/v1/projects
POST   /api/v1/projects
GET    /api/v1/projects/{id}
PATCH  /api/v1/projects/{id}
DELETE /api/v1/projects/{id}
```

所有 API：

- DTO 与 Domain Model 分离
- 不直接暴露 Entity
- OpenAPI
- Validation
- Permission
- Audit
- TraceId

---

# 45. API 返回规范

```json
{
  "code": "SUCCESS",
  "message": "success",
  "data": {},
  "traceId": "..."
}
```

分页：

```json
{
  "records": [],
  "page": 1,
  "pageSize": 20,
  "total": 100
}
```

---

# 46. 开发阶段

## Phase 0：工程基座

目标：

- Repository
- Maven
- Spring Boot
- Java
- Modulith
- PostgreSQL
- Redis
- Nacos
- React
- shadcn/ui
- CI

交付：

> 可以登录系统，并显示动态菜单。

---

## Phase 1：企业与项目

模块：

- Tenant
- Organization
- IAM
- System
- Audit
- Project
- Requirement
- Task
- Issue
- TestCase

交付：

> 可以完整管理一个研发项目。

---

## Phase 2：服务器与资源

模块：

- Server
- Agent
- Resource

交付：

> 添加服务器 → 自动发现 Docker/Nginx/Process → 可视化操作。

---

## Phase 3：CI/CD

模块：

- Git
- Pipeline
- Runner
- Artifact
- Deployment

交付：

> Git → Build → Artifact → Deploy → HealthCheck。

---

## Phase 4：监控

模块：

- Monitor
- Log
- Alert

交付：

> 服务器和项目运行状态可视化。

---

## Phase 5：数据平台

模块：

- Database
- Report
- Storage
- Notification

交付：

> 查询项目数据库 → Dataset → Chart → Report。

---

## Phase 6：AI

模块：

- AI Gateway
- AI Ops
- AI SQL
- AI Report

交付：

> AI 成为平台的分析和辅助操作能力。

---

# 47. 建议开发顺序

不能按照“功能列表顺序”开发。

正确顺序：

```text
基础工程
 ↓
Tenant
 ↓
Organization
 ↓
IAM
 ↓
System
 ↓
Audit
 ↓
Project
 ↓
Requirement
 ↓
Task
 ↓
Issue
 ↓
TestCase
 ↓
Server
 ↓
Agent
 ↓
Resource
 ↓
Monitor
 ↓
Log
 ↓
CI
 ↓
Artifact
 ↓
Deployment
 ↓
Database
 ↓
Report
 ↓
Storage
 ↓
Notification
 ↓
AI
 ↓
Plugin
```

---

# 48. 每个阶段都必须完成的工程任务

不能只开发业务。

每阶段固定执行：

```text
Domain Design
 ↓
Database Design
 ↓
API Design
 ↓
Permission Design
 ↓
UI Design
 ↓
Implementation
 ↓
Unit Test
 ↓
Integration Test
 ↓
Architecture Test
 ↓
E2E
 ↓
Documentation
```

---

# 49. 测试策略

## Unit

测试：

- Domain
- Policy
- State Machine
- Permission
- Parser
- Resolver

## Integration

测试：

- PostgreSQL
- Redis
- Elasticsearch
- Nacos
- External Provider

使用 Testcontainers。

## Architecture

每次 PR 检查：

- 模块依赖
- 禁止循环依赖
- 禁止跨模块 Mapper
- 禁止跨模块 Entity
- API 可见性

## E2E

核心流程：

```text
登录
→ 创建企业
→ 创建项目
→ 创建需求
→ 创建任务
→ 创建测试用例
→ 添加服务器
→ 发现资源
→ 创建 Pipeline
→ 构建
→ 发布
→ 查看日志
→ 查看监控
```

---

# 50. CI 质量门禁

PR 必须：

```text
Lint
 ↓
Compile
 ↓
Unit Test
 ↓
Architecture Test
 ↓
Integration Test
 ↓
Frontend Test
 ↓
E2E Smoke
 ↓
Build
```

任一失败：

> 禁止合并。

---

# 51. “禁止屎山”工程规则

## 禁止

- Controller 超过 300 行
- Service 超过 500 行
- Mapper 写业务逻辑
- Common 无限增长
- Utils 无限增长
- Controller 调 Controller
- 跨模块 Mapper
- 跨模块 Entity
- 跨模块直接 SQL
- Service A → Service B → Service C → Service D
- 一个 Service 负责多个领域
- 一个 DTO 被所有模块复用
- 静态全局状态
- `catch Exception` 后 return null

## 推荐

使用：

- Application Service
- Domain Service
- Facade
- Domain Event
- Query Service
- Command Handler
- Adapter
- Provider

---

# 52. Definition of Done

一个模块只有全部满足以下条件才算完成：

```text
□ Domain Model
□ Database Migration
□ Repository
□ Application Service
□ API
□ Permission
□ Audit
□ Frontend Page
□ shadcn/ui
□ Loading/Error/Empty State
□ Unit Test
□ Integration Test
□ Architecture Test
□ E2E
□ OpenAPI
□ Module Documentation
□ Reference Project
□ License Review
□ No Illegal Dependency
```

---

# 53. 开源项目参考规则

开发前必须记录：

```text
项目：
模块：
参考项目：
GitHub：
License：

参考：
1. Domain
2. UI
3. API
4. Workflow
5. Data Model

不采用：
1.
2.
3.

原因：
```

参考项目只用于：

- 产品交互
- 领域建模
- 数据结构
- API 思路
- 架构思路
- 状态机
- UI 信息架构

禁止无授权复制代码。

---

# 54. 主要开源参考项目

## Plane

用途：

- Project
- Issue
- Cycle
- Roadmap
- Project View

GitHub：
https://github.com/makeplane/plane

License：AGPL-3.0

---

## 1Panel

用途：

- Server
- Docker
- Application
- Nginx
- Resource
- File
- Monitoring
- Server UI

GitHub：
https://github.com/1Panel-dev/1Panel

License：GPL-3.0

注意：主要做产品和交互参考，不直接复制核心代码进入闭源 SaaS。

---

## Coolify

用途：

- Server
- Application
- Database
- Deployment
- SSH
- Resource
- Environment

GitHub：
https://github.com/coollabsio/coolify

License：Apache-2.0（**M15 补充，2026-10-17** —— 一手核验仓库 `LICENSE` 正文：
`Apache License / Version 2.0`，版权行 `Copyright [2025] [Andras Bacsai]`；
⚠️ §53 的「禁止无授权复制代码」**不因 License 宽松而放宽**，详见 M15 `08-reference-projects.md` §1.1）

---

## Spug

用途：

- Host
- Terminal
- Batch Command
- Application Release
- Monitoring
- Alert
- Pipeline

GitHub：
https://github.com/openspug/spug

License：AGPL-3.0

---

## Woodpecker

用途：

- Pipeline
- Workflow
- Step
- Agent
- Runner
- CI Plugin

GitHub：
https://github.com/woodpecker-ci/woodpecker

License：Apache-2.0

> ⚠️ **M14 补充（2026-10-13）**：本段原先**缺 License 字段**——现由 M14 一手核验后补上：
> `main` 分支 `LICENSE` 正文第 1–2 行（`Apache License / Version 2.0, January 2004`，
> 附录版权行 `Copyright 2018 Drone.IO Inc.` / `Copyright 2020 Woodpecker Authors`）
> + `README.md` 的 License 段逐字「Woodpecker is Apache 2.0 licensed.」——**双来源互相印证**。
> ⚠️ 与 M14 `00-scope` 的原预判（AGPL-3.0）**相反**——「License 必须一手核验」的又一例。
> ⚠️ 另注：其 `docs/` 目录为 **CC-BY-SA-4.0**（README 逐字：「Everything in `docs/` is licensed
> under the Creative Commons Attribution-ShareAlike 4.0 International Public License.」）——
> 参考时**不抄其文档正文**。
> ⚠️ §54 里另有 **Coolify / QA Studio** 两条同样缺 License 字段（分别属将来模块——部署 / 测试管理），
> 到那时照同一手法（一手核验）补，勿从别处转抄。

---

## Harbor

用途：

- OCI Registry
- Artifact
- Repository
- Tag
- Scan
- Audit
- API

GitHub：
https://github.com/goharbor/harbor

License：Apache-2.0

---

## QA Studio

用途：

- Test Project
- Test Suite
- Test Case
- Traceability
- Test Case UI

GitHub：
https://github.com/QAStudio-Dev/studio

License：AGPL-3.0

> ⚠️ **补充（2026-10-25）**：本段原先**缺 License 字段**（§54 里 Coolify / Woodpecker / Loki
> 等均已补齐，只剩它和 ToolJet 两条）——现按同一手法补上：
> **一手核验**（不是从别处转抄）——仓库根 `LICENSE` 正文第 1–2 行逐字
> `GNU AFFERO GENERAL PUBLIC LICENSE / Version 3, 19 November 2007`（34,523 字节），
> 与 GitHub License API 的 `spdx_id = AGPL-3.0`、`path = LICENSE` **双来源互相印证**。
> ⚠️ **AGPL-3.0 是「传染性 + 网络条款」许可**：照 §53「**禁止无授权复制代码**」，
> M09 只用它做**产品交互与领域建模**参考（`Nexora_TestCase/08-reference-projects.md` 已逐条写明
> 「只参考设计思想不受约束 —— 版权保护表达，不保护思想」），**不抄任何代码**。

---

## Appsmith

用途：

- Database Query
- Data Source
- Dashboard
- Internal Tool
- Table
- Chart

GitHub：
https://github.com/appsmithorg/appsmith

License：Apache-2.0

> ⚠️ **补充（2026-10-25）**：本段 License 字段原先**已有**，但**未注明核验来源**。
> 现补一手核验：仓库 `release` 分支 `LICENSE` 正文第 1–2 行逐字
> `Apache License / Version 2.0, January 2004`。（GitHub License API 当时被限流，
> 故以 `raw.githubusercontent.com` 的正文为准 —— ⚠️ **限流不是「查不到」，换一手正文即可**。）

---

## ToolJet

用途：

- Data Source
- Query
- Dashboard
- Table
- Chart
- Permission
- Internal Tool

GitHub：
https://github.com/ToolJet/ToolJet

License：AGPL-3.0

注意：当前社区版为 AGPL-3.0，主要参考产品和架构，不直接复制代码。

> ⚠️ **补充（2026-10-25）**：原文本只把 License 写在「注意：」那一行里，
> **没有规范的 `License：` 字段**（同 QA Studio）——现补上：
> 仓库根 `LICENSE` 正文第 1–2 行逐字 `GNU AFFERO GENERAL PUBLIC LICENSE / Version 3, 19 November 2007`
> （34,503 字节）+ GitHub License API `spdx_id = AGPL-3.0`
> + `README.md` 的 License 段逐字「ToolJet © 2023, ToolJet Solutions Inc - Released under the
> GNU Affero General Public License v3.0.」——**三处互相印证**。
> ⚠️ **已实测它<u>不是</u> open-core 多许可**：探测 `ee/LICENSE` / `server/ee/LICENSE` /
> `LICENSE.EE` **全部 404** ⇒ 写「社区版 AGPL」时**不要说成「另有商业授权目录」**。

---

## Novu

用途：

- Notification
- Email
- SMS
- Workflow
- Provider
- Notification Center

GitHub：
https://github.com/novuhq/novu

License：MIT（**open-core**）—— 仓库根为 `LICENSE-MIT`；
`enterprise/packages` 走 `LICENSE-ENTERPRISE` / `EE-PACKAGES-LICENSE`（**Novu Proprietary Software License**）。
⚠️ GitHub 的 SPDX 标识为 `NOASSERTION`（双许可导致无法识别单一许可）。
⚠️ 无论许可如何，**一律不复制其代码**（§53）。

---

## Spring Modulith

用途：

- Module Boundary
- Module Verification
- Module Test
- Module Documentation
- Event-driven Module Interaction

GitHub：
https://github.com/spring-projects/spring-modulith

License：Apache-2.0

---

## PF4J

用途：

- Runtime Plugin
- Extension Point
- Plugin Lifecycle
- Provider Extension

GitHub：
https://github.com/pf4j/pf4j

License：Apache-2.0

---

## Grafana Loki（**M13 补充，2026-10-12**）

用途：

- Log（日志的**存储与查询 API**——M13 第一阶段的存储，**只做网络调用**）

GitHub：
https://github.com/grafana/loki

License：AGPL-3.0（**一手核实**：`v3.7.8` 的 `LICENSE` 正文第 1–2 行）

注意：只参考 **HTTP API 能力**与「**标签即索引**」的设计取舍；
**不抄代码、不引 SDK**；平台与它是**网络边界**的两侧（原样镜像运行 + 自写 HTTP 调用）。
详见 `docs/modules/Nexora_Log/08-reference-projects.md` §四。

---

## Grafana 的 Explore（**M13 补充，2026-10-12**）

用途：

- Log UI（「时间轴 + 流选择 + 行展开 + 上下文 + 实时跟随」的**交互参考**）

GitHub：
https://github.com/grafana/grafana

License：AGPL-3.0（**一手核实**：`v12.2.0` 的 `LICENSE` 正文第 1–2 行）

注意：**不引入 Grafana**（页面是平台自己的——M13 D2）——只参考**交互信息架构**；
⚠️ **不暴露查询语言编辑器**（本平台**相反**：前端永远传不了 LogQL——M13 D106）。
详见 `docs/modules/Nexora_Log/08-reference-projects.md` §五。

---

# 55. 关键技术选择说明

## 为什么 Spring Modulith

因为本系统第一阶段是模块化单体，需要：

- 模块边界
- 依赖验证
- 模块测试
- 模块文档
- 事件

而不是单纯靠开发人员自觉。

## 为什么 PF4J

因为：

> “模块化”和“运行时插件”是两个问题。

Spring Modulith：

> 管核心业务模块。

PF4J：

> 管真正可安装/卸载的扩展。

---

# 56. 数据隔离策略

SaaS 默认：

```text
tenant_id
```

所有业务数据必须带 tenant_id。

高敏感数据：

- SSH Credential
- Database Password
- Payment Secret
- API Token
- AI Key

禁止明文存储。

使用：

```text
KMS / Application Encryption Key
```

至少：

```text
AES-256-GCM
```

---

# 57. Secrets

Secrets 不允许：

- 返回前端
- 写普通日志
- 写审计明文
- 放 Git
- 放数据库明文

CI/CD Secret：

```text
pipeline_secret
```

服务器：

```text
server_credential
```

数据库：

```text
database_credential
```

统一 Secret Service 管理。

---

# 58. 高危命令策略

服务器 Agent 必须维护：

```text
CommandPolicy
```

危险命令：

```text
rm -rf /
mkfs
dd
shutdown
reboot
iptables flush
docker system prune
DROP DATABASE
TRUNCATE
```

默认：

> Deny / Confirm

---

# 59. 监控数据生命周期

默认：

```text
Raw Metric:
7 days

5m Aggregate:
30 days

1h Aggregate:
180 days

1d Aggregate:
2 years
```

最终可由租户自定义。

---

# 60. 日志生命周期

默认：

```text
Hot:
7 days

Warm:
30 days

Archive:
180 days
```

支持对象存储归档。

---

# 61. 报表权限

报表权限必须分三层：

```text
Report
 ↓
Dataset
 ↓
DataSource
```

用户有 Report 权限，不代表可以直接访问 DataSource。

---

# 62. 数据库查询限制

默认：

```text
Max Rows = 10,000
Timeout = 10s
Max Result Size = 20MB
```

管理员可调整。

---

# 63. CI Runner 安全

Runner 不允许直接运行在主控服务 JVM 内。

推荐：

```text
Control Plane
 ↓
Runner
 ↓
Docker Sandbox
 ↓
Build
```

每个 Job：

- 独立 Workspace
- 独立 Container
- CPU 限制
- Memory 限制
- Timeout
- Network Policy

---

# 64. 部署安全

生产部署必须：

```text
Permission
 ↓
Approval
 ↓
PreCheck
 ↓
Backup
 ↓
Deploy
 ↓
HealthCheck
 ↓
Audit
```

生产环境不能默认：

> 一键无审批发布。

---

# 65. 未来拆微服务的边界

第一阶段不拆。

未来优先拆：

```text
Agent Gateway
CI Runner
AI Service
Log Query
Monitor Ingest
Notification Worker
```

不优先拆：

```text
Project
Task
Issue
TestCase
Organization
IAM
```

因为这些模块事务关系紧密。

---

# 66. 第一版 MVP

第一版不要做全部。

建议 MVP：

```text
Tenant
Organization
IAM
System
Audit

Project
Requirement
Task
Issue
TestCase

Server
Agent
Resource

Pipeline
Artifact
Deployment

Monitor
Log
```

第一版核心验收：

> 一个企业可以从“需求”一路走到“部署服务器”，并在平台看到部署后的资源、日志和监控。

---

# 67. V1.1

加入：

```text
Database
Report
Storage
Notification
```

核心验收：

> 能查询服务器内部项目数据库，并通过 Dataset + Chart + Dashboard 形成报表。

---

# 68. V1.2

加入：

```text
AI Ops
AI SQL
AI Report
Plugin
Billing
```

---

# 69. 开发团队角色建议

如果 4~6 人：

### 后端 2 人

A：

- Core
- IAM
- Project
- TestCase

B：

- Server
- Resource
- CI/CD
- Deployment

### 前端 1~2 人

A：

- Core
- Project
- Test

B：

- Server
- DevOps
- Monitor

### DevOps 1 人

- Agent
- Docker
- Prometheus
- Loki
- Harbor
- Runner

### 架构/Tech Lead

- Domain Boundary
- API Contract
- Architecture Test
- Code Review
- Security

---

# 70. 每个 Sprint 的开发方式

不要：

> “这个星期把服务器模块做完。”

而应该：

### Sprint Task

```text
SERVER-001
Server Domain Model

SERVER-002
Server DB Migration

SERVER-003
Server Create API

SERVER-004
Server List API

SERVER-005
Server Detail UI

SERVER-006
Server Permission

SERVER-007
Server Audit

SERVER-008
Server Integration Test

SERVER-009
Server E2E
```

每个任务可以独立 Review。

---

# 71. PR 模板

每个 PR 必须说明：

```text
## What

## Why

## Module

## Domain Changes

## Database Changes

## API Changes

## Permission Changes

## UI Changes

## Tests

## Architecture Impact

## Reference Project

## License Review

## Risk

## Rollback
```

---

# 72. 最终工程原则

1. 先设计，后编码。
2. 一个业务只属于一个模块。
3. 模块之间只通过公开 API / Event / Adapter 通信。
4. Entity 不跨模块。
5. Mapper 不跨模块。
6. Common 不存业务。
7. Service 不做万能 Service。
8. Controller 不写业务。
9. AI 不能绕过安全策略。
10. Agent 不负责业务逻辑。
11. Runner 不和主控进程混跑。
12. 数据库查询默认只读。
13. 高危服务器操作必须审计。
14. 所有 Secrets 加密。
15. 所有模块必须有测试。
16. 所有模块必须有参考项目。
17. 所有开源项目必须做 License Review。
18. 所有模块必须能独立关闭。
19. 真正需要动态扩展的能力才使用 PF4J。
20. 第一阶段不为了微服务而微服务。

---

# 73. 开发启动 Checklist

```text
□ 创建 Git Repository
□ 创建 Maven 多模块项目
□ 配置 JDK 21
□ 配置 Spring Boot 4
□ 配置 Spring Modulith
□ 配置 MyBatis-Flex
□ 配置 PostgreSQL
□ 配置 Redis
□ 配置 Nacos 3
□ 配置 Sa-Token
□ 配置 OpenAPI
□ 配置统一异常
□ 配置统一响应
□ 配置 TraceId
□ 配置 Audit
□ 配置 ArchUnit
□ 配置 Modulith Test
☑ 配置 Testcontainers

□ 创建 React
□ 创建 TypeScript
□ 创建 Vite
□ 创建 Tailwind
□ 初始化 shadcn/ui
□ 创建 Router
□ 创建 TanStack Query
□ 创建 Zustand
☑ 创建权限路由
☑ 创建 Module Registry
□ 创建 Layout
□ 创建 Sidebar
☑ 创建 DataTable
☑ 创建统一 Form
☑ 创建统一 Dialog
☑ 创建统一 Empty/Error/Loading

□ 创建 Docker Compose
□ PostgreSQL
□ Redis
□ Nacos
□ Elasticsearch
□ MinIO
□ Prometheus
□ Loki
□ Grafana
```

---

# 74. 第一条真正应该开发的代码

不是：

```text
ProjectController
ProjectService
ProjectMapper
```

而是：

```text
Architecture
 ↓
Module
 ↓
Domain
 ↓
Database
 ↓
API Contract
 ↓
Permission
 ↓
UI Contract
 ↓
Test
 ↓
Implementation
```

例如 Project：

```text
docs/modules/project/
├── module-design.md
├── domain-model.md
├── database.md
├── api.md
├── permissions.md
├── events.md
├── ui.md
├── reference.md
└── test-plan.md
```

然后才开始：

```text
backend/modules/project/
frontend/src/modules/project/
```

---

# 75. 结论

本项目不是普通 CRUD SaaS。

它本质上是：

> **企业研发管理 + DevOps + Server Control Plane + Observability + Data Platform + AI Ops**

因此工程上必须先建立：

```text
模块边界
+
领域模型
+
权限模型
+
基础设施边界
+
Agent 边界
+
Provider 边界
+
插件边界
+
测试边界
```

然后再逐模块开发。

最终目标不是“功能多”，而是：

> **每个模块独立、边界清晰、可测试、可替换、可关闭、可扩展，并且未来可以把高负载模块逐步拆成独立服务。**
