-- ═══════════════════════════════════════════════════════════════════════════
-- Nexora_Notification　M20　核心表（V2000）
--
-- ⚠️ schema 归属：`platform` —— 依据 `V1__init_schemas.sql` 的注释原文：
--    「通知、对象存储、计费、AI、插件（M19-M23）」。
--    **读注释，不猜。**
--
-- ⚠️ 本文件的约束是 `02-domain-model.md` §三 两条状态机的**直接落点**：
--    §3.3 的「非法转换清单」逐条对应下面的 CHECK。
--
-- ⚠️⚠️ **本文件（以及任何迁移文件）里<u>不得出现</u>「美元符紧跟左花括号」这两个连续字符** ——
--    **Flyway 会把它当成自己的占位符**，解析阶段直接失败：
--    `FlywayException: No value provided for placeholder`。
--    ⚠️ 而那个错误**只在真实库上跑 Flyway 时才出现** —— 用 psql 手工执行 DDL 永远发现不了
--    （psql 不认识 Flyway 的占位符）。需要表达它时用正则转义写法（见下面的 ck_..._body_rendered）。
-- ═══════════════════════════════════════════════════════════════════════════

-- ── 1. 模板 ────────────────────────────────────────────────────────────────
CREATE TABLE platform.notification_template (
    id          bigserial    PRIMARY KEY,
    tenant_id   bigint       NOT NULL,
    code        varchar(96)  NOT NULL,
    title       varchar(256) NOT NULL,
    -- ⚠️ 正文只做**变量替换**（01 D104），**不做模板语言** ——
    --    因此这里不需要「模板引擎」相关的列
    body        text         NOT NULL,
    enabled     boolean      NOT NULL DEFAULT true,
    version     bigint       NOT NULL DEFAULT 0,
    created_at  timestamptz  NOT NULL DEFAULT now(),
    created_by  varchar(64),
    updated_at  timestamptz  NOT NULL DEFAULT now(),
    updated_by  varchar(64),

    CONSTRAINT uk_notification_template_code UNIQUE (tenant_id, code),
    -- 复合外键的目标（M10 建立、M11/M19 沿用的约定）：将来加子表的唯一途径
    CONSTRAINT uk_notification_template_tenant_id UNIQUE (tenant_id, id),

    CONSTRAINT ck_notification_template_tenant_positive CHECK (tenant_id > 0),
    -- ⚠️ 模板码形如 `task.assigned`：至少两段（模块.事件）
    CONSTRAINT ck_notification_template_code_format
        CHECK (code ~ '^[a-z][a-z0-9-]*(\.[a-z][a-z0-9-]*)+$'),
    CONSTRAINT ck_notification_template_title_not_blank CHECK (length(btrim(title)) > 0),
    CONSTRAINT ck_notification_template_body_not_blank CHECK (length(btrim(body)) > 0),
    CONSTRAINT ck_notification_template_body_length CHECK (length(body) <= 8000)
);

COMMENT ON TABLE platform.notification_template IS
    '通知模板。⚠️ body 只做变量替换，不做模板语言（01 D104）';

-- ── 2. 工作流（事件 → 模板 → 渠道）────────────────────────────────────────
CREATE TABLE platform.notification_workflow (
    id            bigserial    PRIMARY KEY,
    tenant_id     bigint       NOT NULL,
    event_code    varchar(96)  NOT NULL,
    template_code varchar(96)  NOT NULL,
    -- ⚠️ 渠道列表用数组而不是子表：它是**一个整体**（要么全用要么全改），
    --    没有「单独改一个渠道」的语义
    channels      varchar(16)[] NOT NULL,
    enabled       boolean      NOT NULL DEFAULT true,
    version       bigint       NOT NULL DEFAULT 0,
    created_at    timestamptz  NOT NULL DEFAULT now(),
    created_by    varchar(64),
    updated_at    timestamptz  NOT NULL DEFAULT now(),
    updated_by    varchar(64),

    CONSTRAINT uk_notification_workflow_event UNIQUE (tenant_id, event_code),
    CONSTRAINT uk_notification_workflow_tenant_id UNIQUE (tenant_id, id),

    CONSTRAINT ck_notification_workflow_tenant_positive CHECK (tenant_id > 0),
    CONSTRAINT ck_notification_workflow_event_format
        CHECK (event_code ~ '^[a-z][a-z0-9-]*(\.[a-z][a-z0-9-]*)+$'),
    -- ⚠️ 至少一个渠道，且每个取值都在四个之内
    CONSTRAINT ck_notification_workflow_channels_not_empty
        CHECK (array_length(channels, 1) >= 1),
    CONSTRAINT ck_notification_workflow_channels_valid
        CHECK (channels <@ ARRAY['EMAIL', 'SMS', 'IN_APP', 'WEBHOOK']::varchar(16)[])
);

COMMENT ON TABLE platform.notification_workflow IS
    '通知工作流：事件 → 模板 → 渠道列表。⚠️ 不做可视化编排（00-scope D4）';

-- ── 3. Provider ────────────────────────────────────────────────────────────
CREATE TABLE platform.notification_provider (
    id          bigserial    PRIMARY KEY,
    tenant_id   bigint       NOT NULL,
    channel     varchar(16)  NOT NULL,
    code        varchar(64)  NOT NULL,
    -- ⚠️⚠️ **这里没有、也不得有凭据列**（02 §四 第 4 条）。
    --    只存「凭据的引用」（密钥管理里的键名）与**非敏感**配置（如 SMTP 主机与端口）。
    --    守卫测试用**反射扫字段名**守住这一点（02 §七 第 5 条）。
    --
    -- ⚠️ **2026-10-09 补 `credential_ref` 列**：`04-api-contract` §3.3 把 `credentialRef`
    --    作为**与 `config` 并列的一等字段**（请求体里两者平级）。原 DDL 只有 `config`，
    --    会导致「键名塞进 jsonb 的某个保留键」这种**隐式约定** —— 显式的列更好。
    --    ⚠️ 它存的是**键名**（如 `notification/smtp/main`），**不是凭据本身**。
    --    ⚠️ 改的是**尚未在任何真实库应用过**的迁移（`03` §七：验证是在临时库做的），
    --       因此可以改；改后**重跑了那组「真插一条」用例**（`MEMORY.md` 3.1）。
    credential_ref varchar(256),
    config      jsonb        NOT NULL DEFAULT '{}'::jsonb,
    enabled     boolean      NOT NULL DEFAULT true,
    version     bigint       NOT NULL DEFAULT 0,
    created_at  timestamptz  NOT NULL DEFAULT now(),
    created_by  varchar(64),
    updated_at  timestamptz  NOT NULL DEFAULT now(),
    updated_by  varchar(64),

    CONSTRAINT uk_notification_provider_code UNIQUE (tenant_id, channel, code),
    CONSTRAINT uk_notification_provider_tenant_id UNIQUE (tenant_id, id),

    CONSTRAINT ck_notification_provider_tenant_positive CHECK (tenant_id > 0),
    CONSTRAINT ck_notification_provider_channel
        CHECK (channel IN ('EMAIL', 'SMS', 'IN_APP', 'WEBHOOK')),
    -- ⚠️ config 必须是**对象**（不是数组/标量）—— 否则前端读不出键值对
    CONSTRAINT ck_notification_provider_config_object
        CHECK (jsonb_typeof(config) = 'object'),
    -- ⚠️ 显式拒绝「看起来像凭据」的键 —— 这是**兜底**，真正的守卫在 Java 侧
    CONSTRAINT ck_notification_provider_config_no_secret
        CHECK (NOT (config ?| ARRAY['password', 'secret', 'apiKey', 'api_key', 'token'])),
    -- ⚠️ `credential_ref` 要么为 NULL（不需要凭据的渠道，如 IN_APP），
    --    要么是**非空白的键名** —— 空串会让「没配」与「配了个空的」无法区分
    CONSTRAINT ck_notification_provider_credential_ref_shape
        CHECK (credential_ref IS NULL OR length(btrim(credential_ref)) > 0)
);

COMMENT ON TABLE platform.notification_provider IS
    '投递 Provider 配置。⚠️ 不得存凭据 —— 只存凭据的引用（02 §四 第 4 条）';

-- ── 4. 用户偏好 ────────────────────────────────────────────────────────────
CREATE TABLE platform.notification_preference (
    id          bigserial    PRIMARY KEY,
    tenant_id   bigint       NOT NULL,
    -- ⚠️ 按**用户**而不是按租户（00-scope D5）：
    --    「要不要给我发邮件」是个人的事，租户级会让「A 关掉了」变成「全租户收不到」
    user_id     bigint       NOT NULL,
    channel     varchar(16)  NOT NULL,
    -- 分类：用模板码的第一段（如 task / requirement / system）
    category    varchar(32)  NOT NULL,
    enabled     boolean      NOT NULL DEFAULT true,
    version     bigint       NOT NULL DEFAULT 0,
    created_at  timestamptz  NOT NULL DEFAULT now(),
    created_by  varchar(64),
    updated_at  timestamptz  NOT NULL DEFAULT now(),
    updated_by  varchar(64),

    CONSTRAINT uk_notification_preference UNIQUE (tenant_id, user_id, channel, category),

    CONSTRAINT ck_notification_preference_tenant_positive CHECK (tenant_id > 0),
    CONSTRAINT ck_notification_preference_user_positive CHECK (user_id > 0),
    CONSTRAINT ck_notification_preference_channel
        CHECK (channel IN ('EMAIL', 'SMS', 'IN_APP', 'WEBHOOK')),
    CONSTRAINT ck_notification_preference_category_format
        CHECK (category ~ '^[a-z][a-z0-9-]*$')
);

-- ── 5. 通知（一条通知要发）────────────────────────────────────────────────
CREATE TABLE platform.notification (
    id               bigserial    PRIMARY KEY,
    tenant_id        bigint       NOT NULL,
    -- ⚠️ 收件人是**账号 id**，不是邮箱/手机号（02 §2.2）：
    --    邮箱会变，快照会让历史通知指向已属于别人的旧地址
    recipient_user_id bigint      NOT NULL,
    template_code    varchar(96)  NOT NULL,
    -- ⚠️ 渲染后的**快照**（02 §2.3）：模板会被编辑，「昨天那条长什么样」必须可复现
    title            varchar(256) NOT NULL,
    body             text         NOT NULL,
    status           varchar(16)  NOT NULL,
    -- ⚠️ 被偏好拦掉的渠道数（02 §3.4）：让界面能说清「你关掉了邮件，所以只发了站内信」
    suppressed_count int          NOT NULL DEFAULT 0,
    -- ⚠️ 2026-10-09 补：In-App 收件箱需要**已读/未读**（写 04-api-contract 时才发现 02 漏了它）。
    --    ⚠️ 放在本表而不是另建一张表：本表**本来就是「某个人的一条通知」**
    --    （`recipient_user_id` 在这），已读是它的属性，不是另一件事。
    read_at          timestamptz,
    version          bigint       NOT NULL DEFAULT 0,
    created_at       timestamptz  NOT NULL DEFAULT now(),
    created_by       varchar(64),
    updated_at       timestamptz  NOT NULL DEFAULT now(),
    updated_by       varchar(64),

    CONSTRAINT uk_notification_tenant_id UNIQUE (tenant_id, id),

    CONSTRAINT ck_notification_tenant_positive CHECK (tenant_id > 0),
    CONSTRAINT ck_notification_recipient_positive CHECK (recipient_user_id > 0),
    CONSTRAINT ck_notification_status
        CHECK (status IN ('PENDING', 'DELIVERING', 'DELIVERED', 'PARTIAL', 'FAILED')),
    CONSTRAINT ck_notification_title_not_blank CHECK (length(btrim(title)) > 0),
    CONSTRAINT ck_notification_body_not_blank CHECK (length(btrim(body)) > 0),
    CONSTRAINT ck_notification_body_length CHECK (length(body) <= 4000),
    -- ⚠️ 渲染后的正文**不得残留占位符**（02 §2.4 第 4 条）：
    --    渲染器保留它（不报错），但聚合必须拦住 —— 否则用户会收到**带占位符的残句**
    -- ⚠️ 用正则 `\$\{` 而不是字面量：**Flyway 会把字面量当成自己的占位符**（见文件头）。
    --    正则里 `\$` 是字面美元符、`\{` 是字面左花括号 —— 语义与 position(...) = 0 等价。
    CONSTRAINT ck_notification_body_rendered CHECK (body !~ '\$\{'),
    CONSTRAINT ck_notification_suppressed_non_negative CHECK (suppressed_count >= 0)
);

COMMENT ON TABLE platform.notification IS
    '通知。⚠️ title/body 是渲染后的快照，且不得残留未替换的占位符（02 §2.3/§2.4）';

-- ── 6. 投递（一条通知在某个渠道上的一次投递）──────────────────────────────
CREATE TABLE platform.notification_delivery (
    id             bigserial    PRIMARY KEY,
    tenant_id      bigint       NOT NULL,
    notification_id bigint      NOT NULL,
    channel        varchar(16)  NOT NULL,
    provider_code  varchar(64),
    status         varchar(16)  NOT NULL,
    attempt_count  int          NOT NULL DEFAULT 0,
    max_attempts   int          NOT NULL DEFAULT 3,
    -- 供应商返回的响应码与**已脱敏**的消息（02 §四 第 5 条）
    outcome_code   varchar(64),
    outcome_message varchar(512),
    delivered_at   timestamptz,
    created_at     timestamptz  NOT NULL DEFAULT now(),
    updated_at     timestamptz  NOT NULL DEFAULT now(),

    -- ⚠️ 复合外键：投递必须属于同一租户的通知（跨租户的投递在库层就不可能存在）
    CONSTRAINT fk_notification_delivery_notification
        FOREIGN KEY (tenant_id, notification_id)
        REFERENCES platform.notification (tenant_id, id) ON DELETE CASCADE,

    CONSTRAINT ck_notification_delivery_tenant_positive CHECK (tenant_id > 0),
    CONSTRAINT ck_notification_delivery_channel
        CHECK (channel IN ('EMAIL', 'SMS', 'IN_APP', 'WEBHOOK')),

    -- ── 状态机（02 §3.2/§3.3 的落点）──────────────────────────────────────
    -- ⚠️ 每条约束**只管一个维度**（MEMORY.md 3.6）：状态取值非法时，
    --    下面几条用 `status <> 'X'` 写，对非法值恒为 TRUE —— **不会同时命中**，
    --    因此 PG 报哪一条是确定的
    CONSTRAINT ck_notification_delivery_status
        CHECK (status IN ('PENDING', 'SENDING', 'DELIVERED', 'FAILED')),
    CONSTRAINT ck_notification_delivery_attempts
        CHECK (attempt_count >= 0 AND max_attempts > 0 AND attempt_count <= max_attempts),
    -- ⚠️ `DELIVERED` ⟹ 有投递时刻（没时刻的「已送达」是编的）
    CONSTRAINT ck_notification_delivery_delivered_shape
        CHECK (status <> 'DELIVERED' OR delivered_at IS NOT NULL),
    -- ⚠️ `SENDING` ⟹ 至少尝试过 1 次（「正在发」却没试过 = 状态被凭空改了）
    CONSTRAINT ck_notification_delivery_sending_shape
        CHECK (status <> 'SENDING' OR attempt_count >= 1),
    -- ⚠️ `FAILED` ⟹ **已用尽尝试次数**（02 §3.3：`FAILED → PENDING` 不允许，
    --    因此 FAILED 必须意味着「不再重试」，而不是「这次失败了」）
    CONSTRAINT ck_notification_delivery_failed_shape
        CHECK (status <> 'FAILED' OR attempt_count >= max_attempts),
    -- ⚠️ 非终态不得有投递时刻（否则「已送达」与「待投递」会同时成立）
    CONSTRAINT ck_notification_delivery_not_delivered_shape
        CHECK (status = 'DELIVERED' OR delivered_at IS NULL)
);

COMMENT ON TABLE platform.notification_delivery IS
    '投递记录（Delivery Log + Retry）。⚠️ 状态机见 02-domain-model §3.2/§3.3';

-- ── 索引（按查询形状建，不是按列建）──────────────────────────────────────
-- ① 定时任务扫描待投递（01 D108）：`WHERE status='PENDING' ORDER BY id`
CREATE INDEX idx_notification_delivery_pending
    ON platform.notification_delivery (status, id) WHERE status IN ('PENDING', 'SENDING');
-- ② 收件箱：某租户某用户的通知，按时间倒序
CREATE INDEX idx_notification_inbox
    ON platform.notification (tenant_id, recipient_user_id, id DESC);
-- ③ 按状态筛选（列表页）
CREATE INDEX idx_notification_status ON platform.notification (tenant_id, status, id DESC);
-- ④ **未读计数**（顶栏红点）：只扫未读行 —— 已读的行会持续增长，全表索引会越来越慢
CREATE INDEX idx_notification_unread
    ON platform.notification (tenant_id, recipient_user_id) WHERE read_at IS NULL;
