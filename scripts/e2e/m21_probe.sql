\set ON_ERROR_STOP on
DROP SCHEMA IF EXISTS m21probe CASCADE;
CREATE SCHEMA m21probe;
SET search_path = m21probe, public;

-- Nexora_Billing（M21）核心表
-- 依据：docs/modules/Nexora_Billing/02-domain-model.md（7 聚合 / 9 表）
-- 版本段：2100–2199（M19 占 1900–1999、M20 占 2000–2099）
-- Schema：platform（V1__init_schemas.sql：'通知、对象存储、计费、AI、插件（M19-M23）'）
-- ⚠️ 金额一律是**最小货币单位**的 bigint（分/円），不是 numeric —— 见 01 D2102

-- ─────────────────────────────────────────────────────────────
-- 1. 商品（平台级；tenant_id 固定 0）
-- ⚠️ 不可删、只停用（有套餐引用 —— MEMORY 4.14）
-- ─────────────────────────────────────────────────────────────
CREATE TABLE m21probe.billing_product (
    id          BIGSERIAL    PRIMARY KEY,
    tenant_id   BIGINT       NOT NULL DEFAULT 0,
    code        VARCHAR(32)  NOT NULL,
    name        VARCHAR(64)  NOT NULL,
    description VARCHAR(200),
    enabled     BOOLEAN      NOT NULL DEFAULT TRUE,
    version     BIGINT       NOT NULL DEFAULT 0,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT ck_billing_product_code CHECK (code ~ '^[a-z][a-z0-9-]{1,31}$'),
    CONSTRAINT ck_billing_product_name CHECK (
        btrim(name) <> '' AND btrim(name) = name AND name !~ '[[:cntrl:]]'
    ),
    -- ⚠️ 商品是平台资产：tenant_id 只能是 0
    CONSTRAINT ck_billing_product_platform CHECK (tenant_id = 0)
);

CREATE UNIQUE INDEX uk_billing_product_code ON m21probe.billing_product (code);

-- ─────────────────────────────────────────────────────────────
-- 2. 套餐（价格**不可改** —— 01 D2107）
-- ─────────────────────────────────────────────────────────────
CREATE TABLE m21probe.billing_plan (
    id           BIGSERIAL    PRIMARY KEY,
    tenant_id    BIGINT       NOT NULL DEFAULT 0,
    product_id   BIGINT       NOT NULL REFERENCES m21probe.billing_product (id),
    code         VARCHAR(32)  NOT NULL,
    name         VARCHAR(64)  NOT NULL,
    description  VARCHAR(200),
    price_minor  BIGINT       NOT NULL,
    currency     CHAR(3)      NOT NULL,
    billing_period VARCHAR(8) NOT NULL,
    trial_days   INT          NOT NULL DEFAULT 0,
    enabled      BOOLEAN      NOT NULL DEFAULT TRUE,
    version      BIGINT       NOT NULL DEFAULT 0,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT ck_billing_plan_code CHECK (code ~ '^[a-z][a-z0-9-]{1,31}$'),
    CONSTRAINT ck_billing_plan_name CHECK (
        btrim(name) <> '' AND btrim(name) = name AND name !~ '[[:cntrl:]]'
    ),
    CONSTRAINT ck_billing_plan_price CHECK (price_minor >= 0),
    CONSTRAINT ck_billing_plan_currency CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT ck_billing_plan_period CHECK (billing_period IN ('MONTH', 'YEAR')),
    CONSTRAINT ck_billing_plan_trial CHECK (trial_days >= 0 AND trial_days <= 90),
    CONSTRAINT ck_billing_plan_platform CHECK (tenant_id = 0)
);

CREATE UNIQUE INDEX uk_billing_plan_code ON m21probe.billing_plan (code);
CREATE INDEX idx_billing_plan_product ON m21probe.billing_plan (product_id);

-- ─────────────────────────────────────────────────────────────
-- 3. 订阅（⭐ 唯一有业务状态的主体）
-- ⚠️⚠️ 一个租户**至多一个活跃订阅**（部分唯一索引 —— 库层闸门）
-- ─────────────────────────────────────────────────────────────
CREATE TABLE m21probe.billing_subscription (
    id                   BIGSERIAL   PRIMARY KEY,
    tenant_id            BIGINT      NOT NULL,
    plan_id              BIGINT      NOT NULL REFERENCES m21probe.billing_plan (id),
    status               VARCHAR(16) NOT NULL,
    started_at           TIMESTAMPTZ NOT NULL,
    current_period_start TIMESTAMPTZ NOT NULL,
    current_period_end   TIMESTAMPTZ NOT NULL,
    trial_ends_at        TIMESTAMPTZ,
    cancelled_at         TIMESTAMPTZ,
    expired_at           TIMESTAMPTZ,
    version              BIGINT      NOT NULL DEFAULT 0,
    created_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at           TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT ck_billing_subscription_status CHECK (
        status IN ('TRIALING', 'ACTIVE', 'PAST_DUE', 'CANCELLED', 'EXPIRED')
    ),
    -- ⚠️ 平台租户（0）不订阅
    CONSTRAINT ck_billing_subscription_tenant CHECK (tenant_id <> 0),
    -- 周期必须有序
    CONSTRAINT ck_billing_subscription_period CHECK (current_period_end > current_period_start),
    -- 终态必须有时间戳（双向）
    CONSTRAINT ck_billing_subscription_terminal CHECK (
        (status = 'CANCELLED' AND cancelled_at IS NOT NULL)
        OR (status = 'EXPIRED' AND expired_at IS NOT NULL)
        OR (status IN ('TRIALING', 'ACTIVE', 'PAST_DUE')
            AND cancelled_at IS NULL AND expired_at IS NULL)
    )
);

-- ⚠️⚠️ 至多一个**活跃**订阅（与 M15 的 uk_ci_run_active 同一手法）
CREATE UNIQUE INDEX uk_billing_subscription_active
    ON m21probe.billing_subscription (tenant_id)
    WHERE status IN ('TRIALING', 'ACTIVE', 'PAST_DUE');

CREATE INDEX idx_billing_subscription_list
    ON m21probe.billing_subscription (tenant_id, created_at DESC);

-- ─────────────────────────────────────────────────────────────
-- 4. 账单（明细进 jsonb；金额三件套必须自洽）
-- ─────────────────────────────────────────────────────────────
CREATE TABLE m21probe.billing_invoice (
    id              BIGSERIAL   PRIMARY KEY,
    tenant_id       BIGINT      NOT NULL,
    subscription_id BIGINT      NOT NULL REFERENCES m21probe.billing_subscription (id),
    period_start    TIMESTAMPTZ NOT NULL,
    period_end      TIMESTAMPTZ NOT NULL,
    currency        CHAR(3)     NOT NULL,
    subtotal_minor  BIGINT      NOT NULL,
    discount_minor  BIGINT      NOT NULL DEFAULT 0,
    total_minor     BIGINT      NOT NULL,
    lines           JSONB       NOT NULL DEFAULT '[]'::jsonb,
    coupon_id       BIGINT,
    status          VARCHAR(16) NOT NULL,
    due_at          TIMESTAMPTZ,
    paid_at         TIMESTAMPTZ,
    voided_at       TIMESTAMPTZ,
    version         BIGINT      NOT NULL DEFAULT 0,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT ck_billing_invoice_status CHECK (
        status IN ('DRAFT', 'OPEN', 'PAID', 'VOID')
    ),
    CONSTRAINT ck_billing_invoice_currency CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT ck_billing_invoice_period CHECK (period_end > period_start),
    -- ⚠️⚠️ 金额三件套：自洽 + 全非负 + 折扣不超过小计（否则「倒找钱」）
    CONSTRAINT ck_billing_invoice_amounts CHECK (
        subtotal_minor >= 0
        AND discount_minor >= 0
        AND total_minor >= 0
        AND discount_minor <= subtotal_minor
        AND total_minor = subtotal_minor - discount_minor
    ),
    CONSTRAINT ck_billing_invoice_lines CHECK (jsonb_typeof(lines) = 'array'),
    -- 终态时间戳双向
    CONSTRAINT ck_billing_invoice_paid_shape CHECK (
        (status = 'PAID' AND paid_at IS NOT NULL)
        OR (status <> 'PAID' AND paid_at IS NULL)
    ),
    CONSTRAINT ck_billing_invoice_void_shape CHECK (
        (status = 'VOID' AND voided_at IS NOT NULL)
        OR (status <> 'VOID' AND voided_at IS NULL)
    )
);

-- ⚠️ 同一订阅同一周期**只能有一张**（重复点「生成」返回已有那张）
CREATE UNIQUE INDEX uk_billing_invoice_period
    ON m21probe.billing_invoice (subscription_id, period_start);

CREATE INDEX idx_billing_invoice_list
    ON m21probe.billing_invoice (tenant_id, created_at DESC);

-- ─────────────────────────────────────────────────────────────
-- 5. 支付（⚠️ 外部 id 唯一 = 幂等的库层闸门）
-- ─────────────────────────────────────────────────────────────
CREATE TABLE m21probe.billing_payment (
    id            BIGSERIAL    PRIMARY KEY,
    tenant_id     BIGINT       NOT NULL,
    invoice_id    BIGINT       NOT NULL REFERENCES m21probe.billing_invoice (id),
    provider      VARCHAR(16)  NOT NULL,
    external_id   VARCHAR(128) NOT NULL,
    amount_minor  BIGINT       NOT NULL,
    currency      CHAR(3)      NOT NULL,
    status        VARCHAR(16)  NOT NULL,
    confirmed_at  TIMESTAMPTZ,
    failed_reason VARCHAR(200),
    version       BIGINT       NOT NULL DEFAULT 0,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT ck_billing_payment_provider CHECK (
        provider IN ('MANUAL', 'STRIPE', 'ALIPAY', 'WECHAT_PAY', 'PAYPAL')
    ),
    CONSTRAINT ck_billing_payment_status CHECK (
        status IN ('PENDING', 'SUCCEEDED', 'FAILED', 'CANCELLED')
    ),
    CONSTRAINT ck_billing_payment_amount CHECK (amount_minor > 0),
    CONSTRAINT ck_billing_payment_currency CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT ck_billing_payment_confirmed_shape CHECK (
        (status = 'SUCCEEDED' AND confirmed_at IS NOT NULL)
        OR (status <> 'SUCCEEDED' AND confirmed_at IS NULL)
    )
);

-- ⚠️⚠️ 同渠道同外部 id 只能有一条（重复回调的库层闸门 —— 01 D2105）
CREATE UNIQUE INDEX uk_billing_payment_external
    ON m21probe.billing_payment (provider, external_id);

CREATE INDEX idx_billing_payment_invoice ON m21probe.billing_payment (invoice_id);

-- ─────────────────────────────────────────────────────────────
-- 6. 退款（累计不超过已付）
-- ─────────────────────────────────────────────────────────────
CREATE TABLE m21probe.billing_refund (
    id            BIGSERIAL    PRIMARY KEY,
    tenant_id     BIGINT       NOT NULL,
    payment_id    BIGINT       NOT NULL REFERENCES m21probe.billing_payment (id),
    amount_minor  BIGINT       NOT NULL,
    currency      CHAR(3)      NOT NULL,
    status        VARCHAR(16)  NOT NULL,
    reason        VARCHAR(200) NOT NULL,
    confirmed_at  TIMESTAMPTZ,
    failed_reason VARCHAR(200),
    version       BIGINT       NOT NULL DEFAULT 0,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT ck_billing_refund_status CHECK (status IN ('PENDING', 'SUCCEEDED', 'FAILED')),
    CONSTRAINT ck_billing_refund_amount CHECK (amount_minor > 0),
    CONSTRAINT ck_billing_refund_currency CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT ck_billing_refund_reason CHECK (btrim(reason) <> '')
);

CREATE INDEX idx_billing_refund_payment ON m21probe.billing_refund (payment_id);

-- ─────────────────────────────────────────────────────────────
-- 7. 用量（只记不扣；append-only，无 version）
-- ─────────────────────────────────────────────────────────────
CREATE TABLE m21probe.billing_usage_record (
    id          BIGSERIAL   PRIMARY KEY,
    tenant_id   BIGINT      NOT NULL,
    metric      VARCHAR(64) NOT NULL,
    quantity    BIGINT      NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT ck_billing_usage_metric CHECK (metric ~ '^[a-z][a-z0-9.]{1,63}$'),
    CONSTRAINT ck_billing_usage_quantity CHECK (quantity > 0)
);

CREATE INDEX idx_billing_usage_tenant_time
    ON m21probe.billing_usage_record (tenant_id, occurred_at DESC);

-- ─────────────────────────────────────────────────────────────
-- 8. 优惠券 + 9. 核销记录
-- ⚠️ 百分比用**万分比整数**（1000 = 10.00%），不是 0.1
-- ─────────────────────────────────────────────────────────────
CREATE TABLE m21probe.billing_coupon (
    id                 BIGSERIAL    PRIMARY KEY,
    tenant_id          BIGINT       NOT NULL DEFAULT 0,
    code               VARCHAR(32)  NOT NULL,
    discount_type      VARCHAR(8)   NOT NULL,
    discount_value     BIGINT       NOT NULL,
    max_discount_minor BIGINT,
    valid_from         TIMESTAMPTZ  NOT NULL,
    valid_to           TIMESTAMPTZ  NOT NULL,
    max_redemptions    INT,
    redeemed_count     INT          NOT NULL DEFAULT 0,
    enabled            BOOLEAN      NOT NULL DEFAULT TRUE,
    version            BIGINT       NOT NULL DEFAULT 0,
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT ck_billing_coupon_code CHECK (code ~ '^[A-Za-z0-9-]{2,32}$'),
    CONSTRAINT ck_billing_coupon_type CHECK (discount_type IN ('FIXED', 'PERCENT')),
    CONSTRAINT ck_billing_coupon_value CHECK (discount_value > 0),
    -- ⚠️ 百分比：万分比 [1, 10000]
    CONSTRAINT ck_billing_coupon_percent CHECK (
        discount_type <> 'PERCENT' OR (discount_value BETWEEN 1 AND 10000)
    ),
    CONSTRAINT ck_billing_coupon_window CHECK (valid_to > valid_from),
    CONSTRAINT ck_billing_coupon_redemptions CHECK (
        max_redemptions IS NULL OR (max_redemptions > 0 AND redeemed_count <= max_redemptions)
    ),
    CONSTRAINT ck_billing_coupon_platform CHECK (tenant_id = 0)
);

CREATE UNIQUE INDEX uk_billing_coupon_code ON m21probe.billing_coupon (code);

CREATE TABLE m21probe.billing_coupon_redemption (
    id           BIGSERIAL   PRIMARY KEY,
    tenant_id    BIGINT      NOT NULL,
    coupon_id    BIGINT      NOT NULL REFERENCES m21probe.billing_coupon (id),
    invoice_id   BIGINT      NOT NULL REFERENCES m21probe.billing_invoice (id),
    amount_minor BIGINT      NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT ck_billing_redemption_amount CHECK (amount_minor >= 0)
);

-- ⚠️ 同一张券在同一张账单上只能用一次
CREATE UNIQUE INDEX uk_billing_redemption
    ON m21probe.billing_coupon_redemption (coupon_id, invoice_id);

COMMENT ON TABLE m21probe.billing_subscription IS
    '租户订阅；⚠️ 一个租户至多一个活跃订阅（uk_billing_subscription_active）';
COMMENT ON COLUMN m21probe.billing_plan.price_minor IS
    '价格（**最小货币单位** —— 分/円；⚠️ 建后不可改，改价 = 新套餐）';
COMMENT ON COLUMN m21probe.billing_coupon.discount_value IS
    'FIXED → 最小单位金额；PERCENT → **万分比**（1000 = 10.00%）';


CREATE TEMP TABLE probe(no int, name text, expected text, actual text);
DO $$
DECLARE ok boolean;
BEGIN

  BEGIN
    INSERT INTO m21probe.billing_product(tenant_id,code,name,enabled) VALUES (0,'pro','专业版',true);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (1, 'product 合法', 'ok',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m21probe.billing_product(tenant_id,code,name,enabled) VALUES (0,'Pro','x',true);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (2, 'product code 含大写', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m21probe.billing_product(tenant_id,code,name,enabled) VALUES (1,'pro2','x',true);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (3, 'product tenant_id=1（非平台）', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m21probe.billing_plan(tenant_id,product_id,code,name,price_minor,currency,billing_period,trial_days,enabled) VALUES (0,1,'pro-month','专业版月付',9900,'CNY','MONTH',14,true);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (4, 'plan 合法', 'ok',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m21probe.billing_plan(tenant_id,product_id,code,name,price_minor,currency,billing_period,trial_days,enabled) VALUES (0,1,'p2','x',-1,'CNY','MONTH',0,true);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (5, 'plan 负价', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m21probe.billing_plan(tenant_id,product_id,code,name,price_minor,currency,billing_period,trial_days,enabled) VALUES (0,1,'p3','x',100,'cny','MONTH',0,true);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (6, 'plan 币种小写', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m21probe.billing_plan(tenant_id,product_id,code,name,price_minor,currency,billing_period,trial_days,enabled) VALUES (0,1,'p4','x',100,'CNY','WEEK',0,true);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (7, 'plan 周期 WEEK', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m21probe.billing_plan(tenant_id,product_id,code,name,price_minor,currency,billing_period,trial_days,enabled) VALUES (0,1,'p5','x',100,'CNY','MONTH',91,true);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (8, 'plan 试用 91 天', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m21probe.billing_subscription(tenant_id,plan_id,status,started_at,current_period_start,current_period_end,cancelled_at,expired_at) VALUES (7,1,'TRIALING',now(),now(),now()+interval '30 day',null,null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (9, 'subscription 合法 TRIALING', 'ok',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m21probe.billing_subscription(tenant_id,plan_id,status,started_at,current_period_start,current_period_end,cancelled_at,expired_at) VALUES (7,1,'ACTIVE',now(),now(),now()+interval '30 day',null,null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (10, '★同租户第二个活跃订阅', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m21probe.billing_subscription(tenant_id,plan_id,status,started_at,current_period_start,current_period_end,cancelled_at,expired_at) VALUES (7,1,'CANCELLED',now(),now(),now()+interval '30 day',now(),null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (11, '★同租户第二个已取消订阅（不在部分索引里）', 'ok',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m21probe.billing_subscription(tenant_id,plan_id,status,started_at,current_period_start,current_period_end,cancelled_at,expired_at) VALUES (0,1,'ACTIVE',now(),now(),now()+interval '30 day',null,null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (12, 'subscription tenant_id=0', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m21probe.billing_subscription(tenant_id,plan_id,status,started_at,current_period_start,current_period_end,cancelled_at,expired_at) VALUES (8,1,'ACTIVE',now(),now(),now()-interval '1 day',null,null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (13, 'subscription 周期反序', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m21probe.billing_subscription(tenant_id,plan_id,status,started_at,current_period_start,current_period_end,cancelled_at,expired_at) VALUES (9,1,'CANCELLED',now(),now(),now()+interval '30 day',null,null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (14, 'subscription CANCELLED 但无时间戳', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m21probe.billing_invoice(tenant_id,subscription_id,period_start,period_end,currency,subtotal_minor,discount_minor,total_minor,status,paid_at,voided_at) VALUES (7,1,now(),now()+interval '30 day','CNY',9900,0,9900,'OPEN',null,null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (15, 'invoice 合法', 'ok',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m21probe.billing_invoice(tenant_id,subscription_id,period_start,period_end,currency,subtotal_minor,discount_minor,total_minor,status,paid_at,voided_at) VALUES (7,1,now()+interval '31 day',now()+interval '61 day','CNY',9900,0,9800,'OPEN',null,null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (16, 'invoice total ≠ subtotal-discount', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m21probe.billing_invoice(tenant_id,subscription_id,period_start,period_end,currency,subtotal_minor,discount_minor,total_minor,status,paid_at,voided_at) VALUES (7,1,now()+interval '62 day',now()+interval '92 day','CNY',100,200,-100,'OPEN',null,null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (17, 'invoice 折扣 > 小计', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m21probe.billing_invoice(tenant_id,subscription_id,period_start,period_end,currency,subtotal_minor,discount_minor,total_minor,status,paid_at,voided_at) VALUES (7,1,now(),now()+interval '30 day','CNY',9900,0,9900,'DRAFT',null,null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (18, '★同订阅同周期重复出账', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m21probe.billing_invoice(tenant_id,subscription_id,period_start,period_end,currency,subtotal_minor,discount_minor,total_minor,status,paid_at,voided_at) VALUES (7,1,now()+interval '93 day',now()+interval '123 day','CNY',100,0,100,'PAID',null,null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (19, 'invoice PAID 但无 paid_at', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m21probe.billing_payment(tenant_id,invoice_id,provider,external_id,amount_minor,currency,status,confirmed_at) VALUES (7,1,'MANUAL','MANUAL-001',9900,'CNY','PENDING',null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (20, 'payment 合法', 'ok',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m21probe.billing_payment(tenant_id,invoice_id,provider,external_id,amount_minor,currency,status,confirmed_at) VALUES (7,1,'MANUAL','MANUAL-001',9900,'CNY','PENDING',null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (21, '★同渠道同 external_id 重复', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m21probe.billing_payment(tenant_id,invoice_id,provider,external_id,amount_minor,currency,status,confirmed_at) VALUES (7,1,'MANUAL','MANUAL-002',0,'CNY','PENDING',null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (22, 'payment 金额 0', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m21probe.billing_refund(tenant_id,payment_id,amount_minor,currency,status,reason,confirmed_at) VALUES (7,1,1000,'CNY','PENDING','客户申请',null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (23, 'refund 合法', 'ok',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m21probe.billing_refund(tenant_id,payment_id,amount_minor,currency,status,reason,confirmed_at) VALUES (7,1,0,'CNY','PENDING','x',null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (24, 'refund 金额 0', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m21probe.billing_usage_record(tenant_id,metric,quantity,occurred_at) VALUES (7,'api.calls',100,now());
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (25, 'usage 合法', 'ok',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m21probe.billing_usage_record(tenant_id,metric,quantity,occurred_at) VALUES (7,'api.calls',0,now());
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (26, 'usage quantity 0', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m21probe.billing_coupon(tenant_id,code,discount_type,discount_value,max_discount_minor,valid_from,valid_to,max_redemptions,enabled) VALUES (0,'C1','PERCENT',10001,null,now(),now()+interval '30 day',null,true);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (27, 'coupon PERCENT 10001 万分比', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m21probe.billing_coupon(tenant_id,code,discount_type,discount_value,max_discount_minor,valid_from,valid_to,max_redemptions,enabled) VALUES (0,'C2','FIXED',1000,null,now(),now()+interval '30 day',100,true);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (28, 'coupon FIXED 合法', 'ok',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m21probe.billing_coupon_redemption(tenant_id,coupon_id,invoice_id,amount_minor) VALUES (7,2,1,500); INSERT INTO m21probe.billing_coupon_redemption(tenant_id,coupon_id,invoice_id,amount_minor) VALUES (7,2,1,500);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (29, '★同券同账单重复核销', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
END $$;

SELECT no, name, expected, actual,
       CASE WHEN expected = actual THEN 'PASS' ELSE '*** MISMATCH ***' END AS verdict
FROM probe ORDER BY no;
SELECT count(*) AS total, count(*) FILTER (WHERE expected = actual) AS matched,
       count(*) FILTER (WHERE expected <> actual) AS mismatched FROM probe;
