\set ON_ERROR_STOP on
DROP SCHEMA IF EXISTS plgprobe CASCADE;
CREATE SCHEMA plgprobe;
SET search_path = plgprobe, public;

-- 探针：M23 的 8 条库层闸门 + 反向用例
-- ⚠️ 本文件是 V2300__plugin_core.sql 的**副本**（platform. → plgprobe.）。
--    改 DDL 后必须重新生成，否则「探针绿」证明的是旧 DDL。
-- 用法：docker exec -i bigdata-major psql -U postgres -d nexora_e2e -f - < scripts/e2e/m23_probe.sql
CREATE TABLE plgprobe.result (
    seq     SERIAL PRIMARY KEY,
    expect  TEXT NOT NULL,
    actual  TEXT NOT NULL,
    detail  TEXT
);

CREATE OR REPLACE FUNCTION plgprobe.try(label TEXT, expect TEXT, stmt TEXT) RETURNS void AS $$
BEGIN
    BEGIN
        EXECUTE stmt;
        INSERT INTO plgprobe.result (expect, actual, detail) VALUES (expect, 'ok', label);
    EXCEPTION WHEN others THEN
        INSERT INTO plgprobe.result (expect, actual, detail) VALUES (expect, 'err', label || ' :: ' || SQLERRM);
    END;
END;
$$ LANGUAGE plpgsql;

-- =============================================================
-- Nexora_Plugin（M23）核心表
-- 依据：docs/modules/Nexora_Plugin/02-domain-model.md + 03-database-design.md
-- 版本段：2300–2399（M22 占 2200–2299）
-- Schema：platform（V1__init_schemas.sql 注释：「通知、对象存储、计费、AI、插件（M19-M23）」）
--
-- ⚠️ 2 张表 / 8 条库层闸门（每条都在 03 的「真插一条」里验过）
-- ⚠️ 本模块**不存 jar 字节**、**不存签名**：v1 不做运行时装载（01 D2301）
-- =============================================================

-- ─────────────────────────────────────────────────────────────
-- 1. 扩展点目录（7 个内置，只读）
-- ⚠️ §33 的 9 类里 SMS / Email 并入 notification.provider
--    （M20 的 NotificationChannel 实测已含 EMAIL 与 SMS —— 01 D2303）
-- ─────────────────────────────────────────────────────────────
CREATE TABLE plgprobe.plugin_extension_point (
    code        VARCHAR(64)  PRIMARY KEY,
    name        VARCHAR(100) NOT NULL,
    description VARCHAR(500) NOT NULL,
    builtin     BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),

    -- 闸门 ①：code 形状（payment.provider 形态）
    CONSTRAINT ck_plugin_ext_code CHECK (code ~ '^[a-z][a-z0-9-]*\.[a-z][a-z0-9-]*$')
);

INSERT INTO plgprobe.plugin_extension_point (code, name, description) VALUES
    ('payment.provider',      '支付渠道',   '创建支付/退款时调用的外部渠道（M21 的 PaymentProvider 端口）'),
    ('notification.provider', '通知渠道',   '发送邮件/短信/IM 的渠道（M20 的 ChannelTransport；§33 的 SMS/Email 两类并入此处）'),
    ('storage.provider',      '对象存储',   '制品与附件的字节存储（M19，AWS SDK v2 / S3 兼容）'),
    ('ai.provider',           'AI 模型',    '模型调用（M22 的 ChatCompletionPort；v1 只有 OpenAI 兼容）'),
    ('git.provider',          'Git 托管',   '代码仓库托管平台（CI/CD 拉取源码时使用）'),
    ('test.provider',         '测试执行',   '外部测试系统/执行器（M09 的用例可外派执行）'),
    ('database.driver',       '数据库驱动', '外部数据源的连接驱动（M17 的连接类型）');

-- ─────────────────────────────────────────────────────────────
-- 2. 插件登记（平台级：tenant_id 恒 0）
-- ⚠️ permissions 是**声明式**的，不是运行时边界（01 D2304）
-- ⚠️ plugin_version = 插件自己的版本；lock_version = 乐观锁（两个都叫 version 会混）
-- ─────────────────────────────────────────────────────────────
CREATE TABLE plgprobe.plugin_registration (
    id                    BIGSERIAL     PRIMARY KEY,
    tenant_id             BIGINT        NOT NULL DEFAULT 0,
    plugin_id             VARCHAR(64)   NOT NULL,
    name                  VARCHAR(100)  NOT NULL,
    plugin_version        VARCHAR(32)   NOT NULL,
    author                VARCHAR(100)  NOT NULL,
    api_version           VARCHAR(8)    NOT NULL,
    dependencies          JSONB         NOT NULL DEFAULT '[]'::jsonb,
    permissions           JSONB         NOT NULL DEFAULT '[]'::jsonb,
    extension_point_code  VARCHAR(64)   NOT NULL,
    implementation_class  VARCHAR(255)  NOT NULL,
    enabled               BOOLEAN       NOT NULL DEFAULT FALSE,
    validated_at          TIMESTAMPTZ,
    validation_message    VARCHAR(500),
    lock_version          BIGINT        NOT NULL DEFAULT 0,
    created_at            TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at            TIMESTAMPTZ   NOT NULL DEFAULT now(),

    CONSTRAINT uk_plugin_registration_id UNIQUE (plugin_id),
    -- 闸门 ②：plugin_id 形状（与领域层 PluginId 同源）
    CONSTRAINT ck_plugin_registration_pid
        CHECK (plugin_id ~ '^[a-z][a-z0-9-]{1,63}$'),
    -- 闸门 ③：版本形状（半语义化，不解析大小）
    CONSTRAINT ck_plugin_registration_ver
        CHECK (plugin_version ~ '^[0-9]+(\.[0-9]+){0,3}([-+][A-Za-z0-9.]+)?$'),
    -- 闸门 ④：apiVersion 白名单（v1 只有 "1"；加版本要改 01 D2309 + 本行）
    CONSTRAINT ck_plugin_registration_api CHECK (api_version IN ('1')),
    -- 闸门 ⑤：实现类是全限定名（不含 $ 内部类：v1 只登记顶层类）
    CONSTRAINT ck_plugin_registration_impl
        CHECK (implementation_class ~ '^[a-zA-Z_][a-zA-Z0-9_]*(\.[a-zA-Z_][a-zA-Z0-9_]*)+$'),
    -- 闸门 ⑥：两个 jsonb 必须是数组（空数组可以，null 不行）
    CONSTRAINT ck_plugin_registration_deps CHECK (jsonb_typeof(dependencies) = 'array'),
    CONSTRAINT ck_plugin_registration_perms CHECK (jsonb_typeof(permissions) = 'array'),
    -- 闸门 ⑦：校验通过才允许 enabled（⚠️ 与 02 §5.1 的 428 同源：库层是最后一道）
    CONSTRAINT ck_plugin_registration_enabled
        CHECK (NOT enabled OR validated_at IS NOT NULL),
    -- 闸门 ⑧：平台级
    CONSTRAINT ck_plugin_registration_platform CHECK (tenant_id = 0),
    -- 扩展点必须存在（⚠️ 这一条用外键，不是 CHECK —— 库层能表达的就别放领域层）
    CONSTRAINT fk_plugin_registration_ext
        FOREIGN KEY (extension_point_code) REFERENCES plgprobe.plugin_extension_point (code)
);

CREATE INDEX idx_plugin_registration_ext
    ON plgprobe.plugin_registration (extension_point_code);

-- ═══ ① 种子与扩展点 code 形状 ═══
-- ⚠️ 这一条不用 try()：try() 的入参是 $$...$$，而 DO 块内部也要 $...$ → 嵌套会截断引号
INSERT INTO plgprobe.result (expect, actual, detail)
SELECT 'ok', CASE WHEN count(*) = 7 THEN 'ok' ELSE 'err' END, 'E01 7 个内置扩展点已种入'
FROM plgprobe.plugin_extension_point;
SELECT plgprobe.try('E02 非法扩展点 code（无点号）被拒', 'err',
  $$INSERT INTO plgprobe.plugin_extension_point (code, name, description) VALUES ('paymentprovider','x','y')$$);

-- ═══ ② plugin_id 形状与唯一 ═══
SELECT plgprobe.try('P01 合法登记插入成功', 'ok',
  $$INSERT INTO plgprobe.plugin_registration
      (plugin_id, name, plugin_version, author, api_version, extension_point_code, implementation_class)
    VALUES ('stripe-adapter','Stripe 适配器','1.2.0','nexora','1','payment.provider',
            'com.nexora.plugin.stripe.StripeAdapter')$$);
SELECT plgprobe.try('P02 plugin_id 大写被拒', 'err',
  $$INSERT INTO plgprobe.plugin_registration
      (plugin_id, name, plugin_version, author, api_version, extension_point_code, implementation_class)
    VALUES ('Stripe','x','1.0','a','1','payment.provider','a.b.C')$$);
SELECT plgprobe.try('P03 plugin_id 重复被拒', 'err',
  $$INSERT INTO plgprobe.plugin_registration
      (plugin_id, name, plugin_version, author, api_version, extension_point_code, implementation_class)
    VALUES ('stripe-adapter','x','1.0','a','1','payment.provider','a.b.C')$$);

-- ═══ ③ 版本 / apiVersion / 实现类 ═══
SELECT plgprobe.try('P04 版本 "v1.0" 被拒（必须以数字开头）', 'err',
  $$INSERT INTO plgprobe.plugin_registration
      (plugin_id, name, plugin_version, author, api_version, extension_point_code, implementation_class)
    VALUES ('p-v','x','v1.0','a','1','payment.provider','a.b.C')$$);
SELECT plgprobe.try('P05 api_version=2 被拒（白名单只有 1）', 'err',
  $$INSERT INTO plgprobe.plugin_registration
      (plugin_id, name, plugin_version, author, api_version, extension_point_code, implementation_class)
    VALUES ('p-api','x','1.0','a','2','payment.provider','a.b.C')$$);
SELECT plgprobe.try('P06 实现类无包名被拒', 'err',
  $$INSERT INTO plgprobe.plugin_registration
      (plugin_id, name, plugin_version, author, api_version, extension_point_code, implementation_class)
    VALUES ('p-impl','x','1.0','a','1','payment.provider','Foo')$$);

-- ═══ ④ jsonb 必须是数组 ═══
SELECT plgprobe.try('P07 dependencies 是对象被拒', 'err',
  $$INSERT INTO plgprobe.plugin_registration
      (plugin_id, name, plugin_version, author, api_version, extension_point_code, implementation_class, dependencies)
    VALUES ('p-d1','x','1.0','a','1','payment.provider','a.b.C','{"a":1}'::jsonb)$$);
SELECT plgprobe.try('P08 permissions 是字符串被拒', 'err',
  $$INSERT INTO plgprobe.plugin_registration
      (plugin_id, name, plugin_version, author, api_version, extension_point_code, implementation_class, permissions)
    VALUES ('p-d2','x','1.0','a','1','payment.provider','a.b.C','"audit:log:view"'::jsonb)$$);

-- ═══ ⑤ enabled 必须先校验（闸门 ⑦）═══
SELECT plgprobe.try('P09 enabled=true 但未校验被拒', 'err',
  $$INSERT INTO plgprobe.plugin_registration
      (plugin_id, name, plugin_version, author, api_version, extension_point_code, implementation_class, enabled)
    VALUES ('p-en1','x','1.0','a','1','payment.provider','a.b.C',TRUE)$$);
SELECT plgprobe.try('P10 enabled=true 且已校验成功', 'ok',
  $$INSERT INTO plgprobe.plugin_registration
      (plugin_id, name, plugin_version, author, api_version, extension_point_code, implementation_class,
       enabled, validated_at)
    VALUES ('p-en2','x','1.0','a','1','payment.provider','a.b.C',TRUE, now())$$);

-- ═══ ⑥ 外键与平台级 ═══
SELECT plgprobe.try('P11 扩展点不存在被拒（外键）', 'err',
  $$INSERT INTO plgprobe.plugin_registration
      (plugin_id, name, plugin_version, author, api_version, extension_point_code, implementation_class)
    VALUES ('p-ext','x','1.0','a','1','nope.provider','a.b.C')$$);
SELECT plgprobe.try('P12 tenant_id<>0 被拒（平台级）', 'err',
  $$INSERT INTO plgprobe.plugin_registration
      (tenant_id, plugin_id, name, plugin_version, author, api_version, extension_point_code, implementation_class)
    VALUES (7,'p-t','x','1.0','a','1','payment.provider','a.b.C')$$);

-- ═══ ⑦ 默认值与空数组 ═══
SELECT plgprobe.try('P13 不传两个 jsonb → 默认空数组', 'ok',
  $$INSERT INTO plgprobe.plugin_registration
      (plugin_id, name, plugin_version, author, api_version, extension_point_code, implementation_class)
    VALUES ('p-def','x','1.0','a','1','payment.provider','a.b.C')$$);
SELECT plgprobe.try('P14 空数组可插入（表示「没有」，不是「没填」）', 'ok',
  $$INSERT INTO plgprobe.plugin_registration
      (plugin_id, name, plugin_version, author, api_version, extension_point_code, implementation_class,
       dependencies, permissions)
    VALUES ('p-empty','x','1.0','a','1','payment.provider','a.b.C','[]'::jsonb,'[]'::jsonb)$$);
SELECT plgprobe.try('P15 半语义化版本 2.0.0-rc.1 可插入', 'ok',
  $$INSERT INTO plgprobe.plugin_registration
      (plugin_id, name, plugin_version, author, api_version, extension_point_code, implementation_class)
    VALUES ('p-rc','x','2.0.0-rc.1','a','1','payment.provider','a.b.C')$$);

-- ═══ 汇总 ═══
\echo ''
\echo '=== 明细（期望 ok 的行必须 actual=ok；期望 err 的必须 actual=err）==='
SELECT seq, expect, actual, detail FROM plgprobe.result ORDER BY seq;
\echo '=== 断言：不匹配数必须为 0 ==='
SELECT count(*) AS mismatches FROM plgprobe.result WHERE expect <> actual;
\echo '=== 断言：用例数必须为 17 ==='
SELECT count(*) AS total FROM plgprobe.result;
