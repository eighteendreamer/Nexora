-- ══════════════════════════════════════════════════════════════════════════════
-- TD-8 收尾：删掉「容器 → 应用」的物化列（**只写不读的死重量**）
-- ══════════════════════════════════════════════════════════════════════════════
--
-- ## 为什么删
--
-- 这个列由 `relinkContainersToApplications` 的一段 UPDATE 写入，而**全仓没有任何地方读它**：
-- 唯一的读者是实体自己的 getter，没有任何调用方。界面上的「容器数」走的是
-- `ResourceViewAssembler.countContainers` —— 它**从已加载的容器列表现算**，不查这一列。
--
-- 于是同一个规则（`compose:<项目>` / `container:<名>`）存在**两份实现**：
--   · Java 读路径（现算）—— 唯一被使用的那份；
--   · SQL 写路径（物化）—— 只写不读。
-- 两份一旦分叉，后果是「物化列不准」，而**没人会发现**（因为没人读）。
-- 按 AGENTS.md「同一规则只能有一个可信实现」→ 删掉写的那份。
--
-- ⚠️ 为什么现在才删：读路径此前**没有任何测试**（唯一的歧义守卫打在 SQL 上）。
--    2026-10-21 先补了 `ResourceViewAssemblerCountTest`（3 例，含「Compose 与同名普通容器
--    不互相误匹配」的歧义场景，红验证已做），守卫就位后才做这次删除。
--
-- ⚠️ 这是**破坏性**迁移（DROP COLUMN）。本列只写不读，删除不影响任何读路径；
--    若将来需要「按应用查容器」，应当在读路径上加条件，而不是重新物化一份。
-- ══════════════════════════════════════════════════════════════════════════════

DROP INDEX IF EXISTS infra.idx_resource_container_app;

ALTER TABLE infra.resource_container
    DROP CONSTRAINT IF EXISTS fk_resource_container_app;

ALTER TABLE infra.resource_container
    DROP COLUMN IF EXISTS application_id;
