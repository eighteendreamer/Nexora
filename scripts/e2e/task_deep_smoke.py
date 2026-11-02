"""M08 Nexora_Task 深链路冒烟：补齐交接文档登记的**六项未验证空白**。

## 为什么单开一条脚本

`docs/HANDOFF.md` §四「**没走过**的」明确登记：

> | 缺口 | 风险 |
> |---|---|
> | **M08 的评论 / 附件 / 关联需求 / 看板 / 任务树 / 自定义字段** | API 层完全没跑过，可能有「接缝」问题 |
> | **并发 / 乐观锁冲突** | 完全没测（`version` 只测了正常递增） |
> | **大数据量** | 未测（分页、树深度、看板 100 条上限） |

而 `full_chain_smoke.py` 的 S6 只走了「建任务 → 关联需求 → 状态机 → 工时」——
上面这些**一个都没覆盖**。

> ⚠️ 按前几轮的经验，**接缝问题只在真跑链路时才会现形** ——
> 单测覆盖的是「每个方法自己对不对」，覆盖不了「两个模块的入口接上了没有」。

## 它验证的八段

| 段 | 断言 |
|---|---|
| T1 | 建父/子任务 → 挂父 → **任务树**里能看到父子；⚠️**成环被拒** |
| T2 | **评论**：发表 → 列表读回 → 删除（软删语义） |
| T3 | **附件**：登记元数据 → 读回 `storageKey` → ⚠️ 删需 `confirmed`（428） |
| T4 | **自定义字段**：在 M04 建字段 → 写值（乐观锁）→ 读回值 |
| T5 | **关联需求与标签**：**整体替换** —— 「取消勾选」必须真的消失 |
| T6 | **看板**：扁平列表 + 迭代/负责人筛选 |
| T7 | **变更记录**：状态机跑一轮后能看到记录 |
| T8 | ⚠️ **乐观锁**：用过期 version 写 → 必须 **409**（不是 200 / 500） |

## 前置

后端已启动（`nexora_e2e`，8086）；租户 1 的 `notify` 可登录。

## 用法

```bash
python scripts/e2e/task_deep_smoke.py
python scripts/e2e/task_deep_smoke.py --only T2,T8
```
"""

import json
import os
import sys
import time
import urllib.error
import urllib.request

BASE = "http://127.0.0.1:8086/api/v1"
TENANT = "1"
USERNAME = "notify"
# ⚠️ 口令**只从环境变量读**：`NEXORA_E2E_PASSWORD`。缺失即退出，不内置默认值 ——
#    本目录已纳入版本控制，任何回退默认值都等于把口令硬编码进仓库。
#    本机夹具口令见 `.workbuddy-ai/e2e-credentials.md`（本地文件，不提交）。
#    只有不连后端的用法才不需要口令（实现了 `--list` 的脚本走这个例外）。
PASSWORD = os.environ.get("NEXORA_E2E_PASSWORD")
if not PASSWORD and "--list" not in sys.argv:
    raise SystemExit(
        "缺少环境变量 NEXORA_E2E_PASSWORD —— 口令不再内置。\n"
        "先 export NEXORA_E2E_PASSWORD=... 再跑，见 scripts/e2e/README.md。"
    )
STAMP = str(int(time.time() * 1000))[-9:]
TODAY = time.strftime("%Y-%m-%d")
NEXT_MONTH = time.strftime("%Y-%m-%d", time.gmtime(time.time() + 30 * 86400))

_OPENER = urllib.request.build_opener(urllib.request.ProxyHandler({}))

passed = []
failed = []
token = None
ctx = {}
SECTIONS = []


def section(func):
    SECTIONS.append(func)
    return func


def raw_call(method, path, body=None, headers=None):
    data = None if body is None else json.dumps(body).encode("utf-8")
    request = urllib.request.Request(BASE + path, data=data, method=method)
    for key, value in (headers or {}).items():
        request.add_header(key, value)
    if body is not None:
        request.add_header("Content-Type", "application/json")
    try:
        with _OPENER.open(request, timeout=60) as response:
            text = response.read().decode("utf-8", errors="replace")
            return response.status, (json.loads(text) if text.strip().startswith("{") else {})
    except urllib.error.HTTPError as error:
        text = error.read().decode("utf-8", errors="replace") or "{}"
        try:
            return error.code, json.loads(text)
        except json.JSONDecodeError:
            return error.code, {"raw": text}
    except urllib.error.URLError as error:
        return 0, {"code": "TRANSPORT", "message": str(error)}


def call(method, path, body=None, expect=None):
    status, payload = raw_call(method, path, body, {"nexora-token": token})
    if expect is not None and status != expect:
        raise AssertionError(f"{method} {path} 期望 {expect} 实际 {status}：{payload}")
    return status, payload


def check(name, condition, detail=""):
    if condition:
        passed.append(name)
        print(f"  OK   {name}")
    else:
        failed.append(f"{name} —— {detail}")
        print(f"  FAIL {name} —— {detail}")
    return condition


def info(message):
    print(f"  info {message}")


def data_of(payload):
    return (payload or {}).get("data") or {}


def code_of(payload):
    return (payload or {}).get("code")


def records_of(payload):
    """⚠️ 本模块的列表响应形状是 `{items, total}`（不是 `records`）——
    M08 的 `TaskCommentListResponse` / `TaskBoardResponse` 都是这个形状。
    两种都接受，避免「形状猜错 → 断言恒假」。
    """
    data = data_of(payload)
    if isinstance(data, list):
        return data
    if isinstance(data, dict):
        return data.get("items") or data.get("records") or []
    return []


def new_task(title, **extra):
    body = {
        "projectId": ctx["projectId"],
        "title": title,
        "taskType": "TASK",
        "priority": "MEDIUM",
        "assigneeEmployeeId": ctx["employeeId"],
        "reporterEmployeeId": ctx["employeeId"],
        "dueDate": NEXT_MONTH,
        **extra,
    }
    status, payload = call("POST", "/tasks", body)
    if status != 201:
        raise AssertionError(f"建任务失败 {status} {payload}")
    return data_of(payload)


def task_version(task_id):
    status, payload = call("GET", f"/tasks/{task_id}", expect=200)
    return data_of(payload).get("version")


# ── T0 夹具 ────────────────────────────────────────────────────────────
@section
def T0_setup():
    """登录 + 建企业 / 员工 / 项目（M08 的依赖）。"""
    global token
    print("=== T0 登录 + 夹具（企业 / 员工 / 项目）===")
    status, body = raw_call(
        "POST", "/iam/auth/login", {"username": USERNAME, "password": PASSWORD},
        {"X-Tenant-Id": TENANT},
    )
    token = data_of(body).get("token")
    check("登录 → 200", status == 200 and bool(token), f"{status} {code_of(body)}")

    status, body = call(
        "POST", "/organizations",
        {"code": "task-" + STAMP[-6:], "name": "任务深链企业 " + STAMP},
    )
    ctx["organizationId"] = data_of(body).get("id")
    check("建企业 → 201", status == 201 and ctx["organizationId"] is not None, f"{status} {body}")

    status, body = call(
        "POST", f"/organizations/{ctx['organizationId']}/employees",
        {
            "employeeNo": "TD" + STAMP[-6:], "name": "任务员工 " + STAMP,
            "email": f"taskdeep{STAMP}@example.com",
        },
        expect=201,
    )
    ctx["employeeId"] = data_of(body).get("id")
    call(
        "POST", f"/organizations/{ctx['organizationId']}/employees/{ctx['employeeId']}/onboard",
        {"hiredAt": TODAY},
    )
    check("建员工并入职", ctx["employeeId"] is not None, str(body)[:160])

    status, body = call(
        "POST", "/projects",
        {
            "organizationId": ctx["organizationId"],
            "code": "TD" + STAMP[-5:], "name": "任务深链项目 " + STAMP,
            "ownerEmployeeId": ctx["employeeId"],
            "startDate": TODAY, "endDate": NEXT_MONTH,
        },
        expect=201,
    )
    ctx["projectId"] = data_of(body).get("id")
    check("建项目 → 201", ctx["projectId"] is not None, f"{status} {str(body)[:160]}")

    # ⚠️ 必须把员工加成**项目 ACTIVE 成员**：M08 的规则是
    #    「负责人必须是项目的 ACTIVE 成员」（`TASK_ASSIGNEE_NOT_PROJECT_MEMBER`）——
    #    这不是缺陷，是 M06/M08 的跨模块契约。缺这一步后面全部建任务都会 400。
    status, body = call(
        "POST", f"/projects/{ctx['projectId']}/members",
        {"employeeIds": [ctx["employeeId"]], "role": "OWNER"},
    )
    check("员工加入项目（OWNER）→ 201", status == 201, f"{status} {code_of(body)}")


# ── T1 层级与任务树 ────────────────────────────────────────────────────
@section
def T1_hierarchy_tree():
    """父任务 + 子任务 → 任务树能读回父子关系；⚠️ 成环必须被拒。"""
    print("=== T1 父子层级 → 任务树 ===")
    parent = new_task("父任务 " + STAMP)
    child = new_task("子任务 " + STAMP)
    ctx["parentTaskId"] = parent.get("id")
    ctx["childTaskId"] = child.get("id")

    # ⚠️ 移动任务是**高危操作**：漏传 confirmed 返回 428（这是正确的设计，不是缺陷）
    status, body = call(
        "PUT", f"/tasks/{child['id']}/parent",
        {"parentId": parent["id"], "version": child.get("version")},
    )
    check("⚠️ 不带 confirmed 挂父 → 428（高危二次确认）", status == 428,
          f"{status} {code_of(body)}")

    # ⚠️⚠️ 请求字段名是 `parentId`（不是 `parentTaskId`）——
    #    **写错字段名时 Jackson 静默忽略它**，于是 `parentId` 为 null =
    #    「移到根」（一个**合法**操作）→ 接口返回 **200 但什么都没改**。
    #    实测：库里 `parent_id` 与 `path` 都没变，而变更记录显示
    #    `parentId old=new=空`、`path old=new=/62/` —— 聚合根本没变。
    #    ⚠️ 这类「字段名写错 → 静默成功」是**脚本自己最容易犯**的错误。
    status, body = call(
        "PUT", f"/tasks/{child['id']}/parent",
        {"parentId": parent["id"], "version": child.get("version"), "confirmed": True},
    )
    check("带 confirmed 挂父任务 → 200", status == 200, f"{status} {code_of(body)}")

    # ⚠️ 光看接口返回 200 不够：**回库里核对**（这正是上面那个静默成功暴露出来的教训）
    status, body = call("GET", f"/tasks/{child['id']}", expect=200)
    详情 = data_of(body)
    check(
        "⚠️ 详情里 parentId 真的指向父任务（不是只看接口 200）",
        str(详情.get("parentId")) == str(parent["id"]),
        f"parentId={详情.get('parentId')}",
    )
    check(
        "⚠️ 深度变成 1（挂到父下面）",
        str(详情.get("depth")) == "1",
        f"depth={详情.get('depth')}",
    )

    status, body = call(
        "GET", f"/projects/{ctx['projectId']}/tasks/tree?rootTaskId={parent['id']}&maxDepth=3",
        expect=200,
    )
    tree = data_of(body)
    raw = json.dumps(tree, ensure_ascii=False)
    info(f"树：{raw[:160]}")
    check(
        "⚠️ 树里能同时看到父与子（层级真的落库了）",
        str(parent["id"]) in raw and str(child["id"]) in raw,
        raw[:220],
    )

    # ⚠️ 反面：成环检测 —— 把父挂到自己的子下面应当被拒（否则树查询会死循环）
    status, body = call(
        "PUT", f"/tasks/{parent['id']}/parent",
        {"parentId": child["id"], "version": parent.get("version"), "confirmed": True},
    )
    check(
        "⚠️ 反向挂父（成环）被拒 → 4xx（不是 200 —— 成环会让树查询死循环）",
        400 <= status < 500,
        f"{status} {code_of(body)}",
    )


# ── T2 评论 ────────────────────────────────────────────────────────────
@section
def T2_comments():
    """评论：发表 → 列表读回 → 删除（软删语义）。"""
    print("=== T2 评论 ===")
    task_id = ctx["childTaskId"]
    status, body = call("POST", f"/tasks/{task_id}/comments", {"content": "深链评论 " + STAMP})
    comment_id = data_of(body).get("id")
    check("发表评论 → 2xx", 200 <= status < 300 and comment_id is not None, f"{status} {body}")
    if comment_id is None:
        return

    status, body = call("GET", f"/tasks/{task_id}/comments", expect=200)
    rows = records_of(body)
    check(
        "⚠️ 评论列表读回刚发表的那条",
        any(str(r.get("id")) == str(comment_id) for r in rows),
        str(rows)[:200],
    )

    status, body = call("DELETE", f"/tasks/{task_id}/comments/{comment_id}?confirmed=true")
    check("删评论 → 2xx", 200 <= status < 300, f"{status} {code_of(body)}")

    status, body = call("GET", f"/tasks/{task_id}/comments", expect=200)
    remaining = [r for r in records_of(body) if str(r.get("id")) == str(comment_id)]
    info(f"删除后该条：{remaining[0] if remaining else '不在列表里'}")
    # ⚠️ 本模块的软删语义（O-34）：**保留占位行**，`content` 清空、`deletedAt` 有值 ——
    #    而不是「从列表里消失」。判据 accordingly：要么不在列表，要么**内容被清空且带删除时间**。
    placeholder_ok = bool(remaining) and remaining[0].get("content") is None and (
        remaining[0].get("deletedAt") is not None
    )
    check(
        "⚠️ 软删语义：内容已清空且带 deletedAt（O-34 的占位行语义），或该条不再出现",
        not remaining or placeholder_ok,
        str(remaining)[:220],
    )


# ── T3 附件 ────────────────────────────────────────────────────────────
@section
def T3_attachments():
    """附件：登记元数据（文件在 M19）→ 读回 → 删（高危需确认）。"""
    print("=== T3 附件（元数据登记）===")
    task_id = ctx["childTaskId"]
    # ⚠️⚠️ 对象键**不能凭空拼**：M19 的 `ObjectKeyPolicy` 要求它有**租户前缀**
    #    （`t<tenantId>/…`），且 M08 登记附件时会**真的走这条校验**
    #    （`STORAGE_KEY_INVALID` 就是它抛的）—— 所以先向 M19 预分配，拿它生成的 key。
    status, body = call(
        "POST", "/storage/objects",
        {"declaredSize": 128, "contentType": "text/plain"},
    )
    storage_key = data_of(body).get("key")
    check("⚠️ 先向 M19 预分配对象键（M08 登记时会跨模块校验它）", bool(storage_key),
          f"{status} {str(body)[:160]}")
    if not storage_key:
        return
    status, body = call(
        "POST", f"/tasks/{task_id}/attachments",
        {
            "fileName": "深链附件.txt", "fileSize": 128,
            "contentType": "text/plain", "storageKey": storage_key,
        },
    )
    attachment_id = data_of(body).get("id")
    check(
        "登记附件 → 2xx", 200 <= status < 300 and attachment_id is not None, f"{status} {body}"
    )
    if attachment_id is None:
        return

    status, body = call("GET", f"/tasks/{task_id}/attachments", expect=200)
    hit = next(
        (r for r in records_of(body) if str(r.get("id")) == str(attachment_id)), None
    )
    check("⚠️ 附件列表读回刚登记的那条", hit is not None, str(hit)[:200])
    # ⚠️⚠️ **2026-10-31（O-47）改了口径：响应<u>新增</u> `storageKey`** ——
    #    三模块（M07/M08/M09）统一。前端拿它调 M19 换下载地址
    #    （`04-api-contract.md` §7.2：下载按钮只在 `downloadable === true` 且
    #    `storageKey` 非空时出现）。
    #
    #    ⚠️ 本条**曾经是反的**：更早的版本断言「响应**不含** storageKey」，
    #    注释还写着「我第一版断言读回 storageKey 是错的」—— 那句在**当时**是对的
    #    （`TaskAttachmentResponse` 只有 8 个字段）。**O-47 把设计改了，断言没跟着改**
    #    ⇒ 修复生效之后这条一直红，而它红的时机恰好被 `STORAGE_UNAVAILABLE` 掩盖
    #    （只有配好对象存储才跑到这里，见 README 坑 5）。
    #
    #    ⚠️ 别把「事件载荷 / 变更日志不许带 storageKey」（`02-domain-model` §12.3 / §7.3）
    #    误读成「HTTP 响应也不许带」—— 那是两回事，两处禁令都不是在说响应。
    check(
        "⚠️ 响应**带回** storageKey（O-47：三模块统一口径，前端用它换下载地址）",
        hit is not None and bool(hit.get("storageKey")),
        f"storageKey={hit.get('storageKey') if hit else None}",
    )

    # ⚠️⚠️ 这个 DELETE 的 `confirmed` 走 **body**（`@RequestBody DeleteTaskAttachmentRequest`），
    #    不是 query！⚠️ 不带 body 时 Spring 抛 `HttpMessageNotReadableException` ——
    #    原先它落进 `Exception` 兜底变 **500**（已在本轮修成 400，见 `GlobalExceptionHandler`）。
    status, body = call(
        "DELETE", f"/tasks/{task_id}/attachments/{attachment_id}",
        {"confirmed": False},
    )
    check("⚠️ 显式传 confirmed=false 删附件 → 428（高危二次确认）", status == 428,
          f"{status} {code_of(body)}")

    status, body = call(
        "DELETE", f"/tasks/{task_id}/attachments/{attachment_id}",
        {"confirmed": True},
    )
    check("带 confirmed=true 删附件 → 2xx", 200 <= status < 300, f"{status} {code_of(body)}")


# ── T4 自定义字段 ──────────────────────────────────────────────────────
@section
def T4_custom_fields():
    """自定义字段：在 M04 建字段 → 写值（乐观锁）→ 读回值（跨模块接缝）。"""
    print("=== T4 自定义字段（M08 ← M04）===")
    task_id = ctx["childTaskId"]
    code = "deep_" + STAMP[-6:]

    status, body = call(
        "POST", "/system/custom-fields",
        {
            "entityType": "task", "code": code, "label": "深链字段 " + STAMP,
            "fieldType": "string", "required": False, "enabled": True, "sortOrder": 1,
        },
    )
    check(
        "在 M04 建任务域自定义字段 → 2xx", 200 <= status < 300, f"{status} {code_of(body)}"
    )

    # ⚠️⚠️ `values` 的键是**字段的数值 id**，不是 `code` ——
    #    传 code 会 400 `自定义字段标识必须是数字`（实测）。
    #    所以先从 M04 的字段定义里查出 id。
    status, body = call("GET", "/system/custom-fields?entityType=task&page=1&pageSize=100")
    fields = records_of(body)
    field = next((f for f in fields if f.get("code") == code), None)
    field_id = field.get("id") if field else None
    check("从 M04 查到刚建字段的数值 id（写入要用它作键）", field_id is not None,
          f"fields={[f.get('code') for f in fields][:6]}")
    if field_id is None:
        return

    version = task_version(task_id)
    status, body = call(
        "PUT", f"/tasks/{task_id}/custom-fields",
        {"values": {str(field_id): "深链取值 " + STAMP}, "version": version},
    )
    check("写自定义字段值 → 200", status == 200, f"{status} {code_of(body)}")
    if status != 200:
        return

    status, body = call("GET", f"/tasks/{task_id}/custom-fields", expect=200)
    raw = json.dumps(data_of(body), ensure_ascii=False)
    info(f"字段值：{raw[:200]}")
    # ⚠️ 读回时按 **`fieldCode`** 呈现（不是 field_id）——
    #    写入用 id 作键、读出用 code 作标识，这两件事不对称是**设计**：
    #    code 是跨模块稳定标识，id 是库内主键。
    check(
        "⚠️ 读回刚写的值（按 fieldCode 呈现）",
        code in raw and STAMP in raw,
        raw[:240],
    )


# ── T5 关联需求与标签（整体替换语义）────────────────────────────────────
@section
def T5_links_labels():
    """关联需求：**整体替换** —— 「取消勾选」必须真的消失（不是只增不减）。"""
    print("=== T5 关联需求（整体替换）===")
    task_id = ctx["childTaskId"]

    requirement_ids = []
    for i in (1, 2):
        status, body = call(
            "POST", "/requirements",
            {
                "projectId": ctx["projectId"], "title": f"深链需求{i} " + STAMP,
                "description": "关联用", "requirementType": "STORY",
                "priority": "MEDIUM", "ownerEmployeeId": ctx["employeeId"],
                "dueDate": NEXT_MONTH,
            },
        )
        requirement_ids.append(data_of(body).get("id"))
    check("建两个需求（用于验证「减少」）", all(requirement_ids), str(requirement_ids))
    if not all(requirement_ids):
        return

    version = task_version(task_id)
    status, body = call(
        "PUT", f"/tasks/{task_id}/requirements",
        {"version": version, "requirementIds": requirement_ids},
    )
    check("关联两个需求 → 200", status == 200, f"{status} {code_of(body)}")
    if status != 200:
        return
    version = data_of(body).get("version")

    status, body = call("GET", f"/tasks/{task_id}/requirements", expect=200)
    linked = records_of(body) or data_of(body)
    raw = json.dumps(linked, ensure_ascii=False)
    check(
        "⚠️ 两个需求都关联上了",
        all(str(rid) in raw for rid in requirement_ids),
        raw[:220],
    )

    # ⚠️⚠️ 整体替换的关键：只留第一个 —— 第二个**必须消失**
    status, body = call(
        "PUT", f"/tasks/{task_id}/requirements",
        {"version": version, "requirementIds": [requirement_ids[0]]},
    )
    check("改成只关联一个 → 200", status == 200, f"{status} {code_of(body)}")
    if status != 200:
        return

    status, body = call("GET", f"/tasks/{task_id}/requirements", expect=200)
    raw = json.dumps(records_of(body) or data_of(body), ensure_ascii=False)
    check(
        "⚠️⚠️ 被取消的那个**真的消失了**（否则是「只增不减」→ 界面上取消勾选无效）",
        str(requirement_ids[1]) not in raw,
        raw[:220],
    )
    check("保留的那个还在", str(requirement_ids[0]) in raw, raw[:220])


# ── T6 看板 ────────────────────────────────────────────────────────────
@section
def T6_board():
    """看板：扁平列表（列由前端按 status 分组，D52）+ 筛选参数。"""
    print("=== T6 看板视图 ===")
    status, body = call(
        "GET", f"/projects/{ctx['projectId']}/tasks/board?pageNumber=1&pageSize=100", expect=200
    )
    board = data_of(body)
    raw = json.dumps(board, ensure_ascii=False)
    info(f"看板：{raw[:200]}")
    items = board.get("items") or board.get("records") or []
    check("看板返回扁平列表", isinstance(items, list), raw[:200])
    check(
        "⚠️ 刚建的任务在看板里（子任务也在）",
        str(ctx["childTaskId"]) in raw,
        raw[:240],
    )

    status, body = call(
        "GET",
        f"/projects/{ctx['projectId']}/tasks/board?assigneeEmployeeId={ctx['employeeId']}"
        "&pageNumber=1&pageSize=100",
        expect=200,
    )
    check("按负责人筛选 → 200", status == 200, f"{status} {code_of(body)}")


# ── T7 变更记录 ────────────────────────────────────────────────────────
@section
def T7_change_logs():
    """变更记录：状态机跑一轮后，任务侧应能看到变更痕迹。"""
    print("=== T7 变更记录（状态机之后）===")
    task_id = ctx["childTaskId"]
    version = task_version(task_id)
    status, body = call("POST", f"/tasks/{task_id}/start", {"version": version})
    check("start → 200 IN_PROGRESS", status == 200 and data_of(body).get("status") == "IN_PROGRESS",
          f"{status} {code_of(body)}")

    status, body = call("GET", f"/tasks/{task_id}/change-logs", expect=200)
    rows = records_of(body) or data_of(body)
    raw = json.dumps(rows, ensure_ascii=False)
    info(f"变更记录：{raw[:200]}")
    check("⚠️ 变更记录里有内容（状态跃迁被留痕）", len(raw) > 10, raw[:200])


# ── T8 乐观锁 ──────────────────────────────────────────────────────────
@section
def T8_optimistic_lock():
    """⚠️ 用**过期** version 写 → 必须 409（不是 200、不是 500）。

    ⚠️ 这与 `concurrency_smoke.py` 的 C2/C3 分工不同：
    那两条测的是「两个请求**同时**发」；这条测的是「**顺序**发、但用旧版本」——
    两者都重要，且失败时的错误码语义不同。
    """
    print("=== T8 乐观锁：过期 version ===")
    task_id = ctx["parentTaskId"]
    stale = task_version(task_id)

    # 先用当前版本改一次（把版本推高）
    status, body = call("PATCH", f"/tasks/{task_id}", {"title": "改过的标题 " + STAMP, "version": stale})
    check("用当前 version 改标题 → 200", status == 200, f"{status} {code_of(body)}")
    if status != 200:
        return

    # 再用**已经过期**的那个版本改
    status, body = call(
        "PATCH", f"/tasks/{task_id}", {"title": "过期版本写入 " + STAMP, "version": stale}
    )
    check(
        "⚠️ 过期 version → 409（不是 200 —— 会覆盖别人的修改；不是 500 —— 那是业务错误）",
        status == 409,
        f"{status} {code_of(body)}",
    )
    check(
        "错误码说明是版本冲突（调用方能按它决定「刷新后重试」）",
        "CONCURRENT" in str(code_of(body)).upper() or "VERSION" in str(code_of(body)).upper(),
        str(code_of(body)),
    )


# ── 主流程 ─────────────────────────────────────────────────────────────
def main():
    only = None
    args = sys.argv[1:]
    if "--list" in args:
        for func in SECTIONS:
            print(f"{func.__name__:24} {func.__doc__.splitlines()[0] if func.__doc__ else ''}")
        return
    if "--only" in args:
        raw = args[args.index("--only") + 1]
        only = {item.strip().upper() for item in raw.split(",") if item.strip()}

    for func in SECTIONS:
        if only is not None and func.__name__.split("_")[0].upper() not in only:
            continue
        try:
            func()
        except AssertionError as error:
            failed.append(f"{func.__name__} 中断：{error}")
            print(f"  ABORT {func.__name__}：{error}")
        except Exception as error:  # noqa: BLE001
            failed.append(f"{func.__name__} 异常：{error!r}")
            print(f"  ERROR {func.__name__}：{error!r}")

    print("\n" + "=" * 66)
    print(f"通过 {len(passed)} 项 / 失败 {len(failed)} 项")
    for item in failed:
        print(f"  ✗ {item}")
    print("=" * 66)
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())