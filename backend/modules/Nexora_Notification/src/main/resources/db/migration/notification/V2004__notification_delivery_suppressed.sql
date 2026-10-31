-- O-50（2026-10-31）：被偏好拦掉的渠道**也要留一行**，并说清「为什么没发」。
--
-- 背景（实测）：`send` 只给**通过偏好过滤**的渠道落投递行，被拦的渠道什么都不留，
-- 只在 `notification.suppressed_count` 里记一个数字。后果：
--   · 「用户说没收到」时，投递日志里**查不到这个渠道**——而投递日志的全部用途就是回答这个；
--   · 只看 `suppressed_count` 不知道**是哪个**渠道被拦；
--   · 数字与投递行**对不上**（`count(投递行) + suppressed_count ≠ 候选渠道数`）。
--
-- 改法：单列一个终态 `SUPPRESSED`，配一列 `suppressed_reason`。
-- 三个候选的代价（详见 `DeliveryStatus` 类注释的对比表）：
--   · 不建行（旧实现）→ 查不到原因；
--   · 置 DELIVERED      → **说谎**（一行没发却记「已送达」）；
--   · 置 FAILED         → 把**用户自己的选择**记成系统故障，污染失败率与告警。
--
-- ⚠️ `suppressed_reason` **不复用** `outcome_code`：后者的语义是
--    「**供应商**返回了什么」。塞进去会写出「响应码 = 偏好关闭」这种自相矛盾的记录，
--    并污染「按响应码统计失败率」。

ALTER TABLE platform.notification_delivery
    ADD COLUMN suppressed_reason varchar(64);

COMMENT ON COLUMN platform.notification_delivery.suppressed_reason IS
    '被偏好拦掉的原因（仅 SUPPRESSED 行有值，如 PREFERENCE_OFF）。'
    '⚠️ 与 outcome_code 分开：那个是「供应商返回了什么」（O-50）';

-- ⚠️⚠️ 状态取值必须**重定义**，不是新增一条 —— `ck_notification_delivery_status`
--    原先只允许四个值，不重定义的话插 SUPPRESSED 行会被库层直接拒绝。
--    （同一个约束名可以多次定义，后定义的覆盖前面的；守卫按**最后一次**取。）
ALTER TABLE platform.notification_delivery
    DROP CONSTRAINT ck_notification_delivery_status;

ALTER TABLE platform.notification_delivery
    ADD CONSTRAINT ck_notification_delivery_status
        CHECK (status IN ('PENDING', 'SENDING', 'DELIVERED', 'FAILED', 'SUPPRESSED'));

-- ⚠️⚠️ 形状约束用**布尔等值**（`(A) = (B)`），两个方向都拦：
--    ① 有原因的 SUPPRESSED 行 —— 否则「为什么没发」查不到；
--    ② 没有原因却标 SUPPRESSED —— 否则这行与「被悄悄取消」在数据里混成一种。
--    ⚠️ 写成 `status <> 'SUPPRESSED' OR suppressed_reason IS NOT NULL` 只拦①，
--    ② 会漏过去（那种行看起来像「被拦了但没原因」，谁也解释不了）。
ALTER TABLE platform.notification_delivery
    ADD CONSTRAINT ck_notification_delivery_suppressed_reason
        CHECK ((status = 'SUPPRESSED') = (suppressed_reason IS NOT NULL));

-- ⚠️ `SUPPRESSED` ⟹ **一次都没试过**。它是「没打算投」，不是「投了但失败了」——
--    有尝试次数的 SUPPRESSED 行意味着「发了之后才说没打算发」，与语义直接冲突。
ALTER TABLE platform.notification_delivery
    ADD CONSTRAINT ck_notification_delivery_suppressed_shape
        CHECK (status <> 'SUPPRESSED' OR attempt_count = 0);

COMMENT ON TABLE platform.notification_delivery IS
    '投递记录（Delivery Log + Retry）。⚠️ 状态机见 02-domain-model §3.2/§3.3；'
    '被偏好拦掉的渠道也留一行（SUPPRESSED，O-50）';
