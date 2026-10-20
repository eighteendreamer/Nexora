# Nexora_Report（M18）　05　权限矩阵

> 权威来源：`§61（报表权限三层）` + `IamPermissionCatalog` 的**实测内容**。
> ⚠️ 本模块是 M03 的**第 9 次**注册。

---

## 一、4 个权限点（`report:` 前缀）

| 点 | 高危 | 危险面 | 为什么高危 |
|---|---|---|---|
| `report:view` | 否 | 看数据集（**含 SQL 正文**）/ 图表 / 看板定义、限额 | 只读定义，不含数据 |
| `report:manage` | ✅ | 建改删数据集 / 图表 / 看板 | ⚠️ **改 SQL = 改取什么数**；改图表 = 改**给谁看什么口径** |
| `report:run` | ✅ | 执行取数（渲染 / 校验） | ⚠️ **把库里的数据搬出来** —— 与 M17 的 `database:query:execute` 是**两个**危险面（一个说「能查这个连接」，一个说「能把结果做成报表给人看」） |
| `report:export` | ✅ | 导出 CSV | ⚠️ **数据外带**（离开平台、可转发）—— 与「在页面上看」不是同一件事 |

### 1.1 ⚠️ 为什么 `run` 与 `view` 分开

`report:view` 能看到 **SQL 正文**（`04` §2.1 #3 的详情回显）——
但这**不等于**能执行它。分开的两个现实场景：

| 角色 | view | run | 结果 |
|---|---|---|---|
| 报表设计者 | ✅ | ✅ | 能改能看 |
| 审计 / 管理者 | ✅ | ❌ | 能审「这条 SQL 查了什么」，但自己不能把数据拉走 |

⚠️ 合并这两个点，第二种角色就无法表达 —— 而「能审不能取」正是合规场景要的。

### 1.2 ⚠️ 为什么 `export` 与 `run` 分开

`run` 的结果**留在页面里**（受登录态与前端约束）；`export` 的结果**是一个文件**
（可以转发、可以离线留存）。两者的危险面不同（`MEMORY.md` 4.5 同族判据）。

---

## 二、M03 的**四处**注册（第 9 次）

| # | 位置 | 内容 | 漏掉的后果 |
|---|---|---|---|
| 1 | `PERMISSION_POINTS` | 4 个点（`view` 非高危，其余 3 个高危） | ⚠️ **高危不弹二次确认** |
| 2 | `TENANT_COMMON_CROSS` | 加前缀 `"report:"` | ⚠️ **租户所有者/管理员全 403，且无从排查**（不报错） |
| 3 | `TENANT_MEMBER` | **只加 `"report:view"`** | 给前缀 = 普通成员默认能**改 SQL + 拉数据 + 导出** |
| 4 | 排除清单（`IamPermissionCatalogTest`） | 加 `code.startsWith("report:")` | 不列**不报错**，只是企业级角色（HR/行政）会拿到报表权限 |

⚠️ **这是第 9 次**（M11/M12/M19/M13/M17/M14/M15/M16 之后）。
⚠️ **第 4 处**是唯一「漏了不报错、也没有现象」的一处 —— 它靠测试兜住，`09` 有专门用例。

---

## 三、端点 ↔ 权限点（**20 条全覆盖**）

| 端点 | 权限 |
|---|---|
| `GET /report/datasets`、`GET /report/datasets/{id}` | `report:view` |
| `POST/PATCH/DELETE /report/datasets…` | `report:manage` |
| `POST /report/datasets/{id}/validate` | **`report:run`** |
| `GET /report/charts`、`GET /report/charts/{id}` | `report:view` |
| `POST/PATCH/DELETE /report/charts…` | `report:manage` |
| `GET /report/charts/{id}/data` | **`report:run`** |
| `GET /report/charts/{id}/export.csv` | **`report:export`** |
| `GET /report/dashboards`、`GET /report/dashboards/{id}` | `report:view` |
| `POST/PATCH/DELETE /report/dashboards…` | `report:manage` |
| `GET /report/dashboards/{id}/data` | **`report:run`** |
| `GET /report/limits` | `report:view` |

⚠️ **没有一条端点无权限点**（`09` 有一条反射守卫逐条核对 `@RequiresPermission` 的存在）。

---

## 四、三层权限的落点（§61）

```text
report:view / report:manage / report:run      ← 本模块（第 1 层）
        ↓ 数据集属于本租户（第 2 层，仓储的 tenant_id 条件）
DatabaseQueryFacade.execute(tenantId, …)      ← M17（第 3 层：连接归属 + 只读 + 限额）
```

⚠️⚠️ **本模块不缓存、不代理第 3 层**：`report:run` 的持有者若**没有**
`database:query:execute`，M17 会返回 `403` —— 本模块**原样透出**。
⚠️ 因此「有报表权限就能查任意库」**不成立**（§61 的要求）。

---

## 五、`TENANT_MEMBER` 拿到什么

| 点 | 给？ | 理由 |
|---|---|---|
| `report:view` | ✅ | 看报表是**团队协作的基本信息**（谁做的看板、用的什么口径） |
| `report:manage` | ❌ | 改 SQL = 改全组看到的数 |
| `report:run` | ❌ | 会把库数据搬出来（成员没有 `database:query:execute`，给了也只会 403 —— `MEMORY.md` 4.9：**不给会 403 的按钮**） |
| `report:export` | ❌ | 数据外带 |

⚠️ 因此成员的报表页是**只读的**：能看定义、看图表配置，但**渲染按钮不渲染**
（`07` §六）。⚠️ 这是**有意**的降级，不是遗漏 —— `09` §八 登记。

---

## 六、下一步

`06-event-contract.md`：0 事件 / 0 通知 / 5 审计动作（含「导出必须留痕」的理由）。
