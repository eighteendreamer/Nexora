-- Nexora_TestCase 用例版本快照
-- 依据：docs/modules/Nexora_TestCase/03-database-design.md §5
--
-- ⚠️ 本表**是 M09 唯一的 jsonb 表**（03-database-design.md §2.4）：
--    snapshot 列必须用 JsonbStringTypeHandler 写入（setObject(..., Types.OTHER)）。
--    **绝不用 varchar 写**——M04 踩过：MyBatis 默认 StringTypeHandler 用 setString，
--    PostgreSQL 把参数声明为 varchar，而 varchar **不能隐式转 jsonb**，插入直接失败。
--    该错误只在真正写库时出现，单元测试与内存桩都发现不了。
--    **M09 是本项目里第一个「有 jsonb 列且必须专门测它」的模块**
--    （M07/M08 都写「没有 jsonb 列」）。
--
-- ⚠️ 只追加：**没有 updated_at / updated_by**（用表的形状强制不可变，
--    与 M07 的 requirement_change_log、M08 的 task_change_log 同）。
--
-- 快照形态选择：**全量 jsonb**，不用「常用字段结构化 + 其余 jsonb」的混合方案。
--    理由：混合会让快照的**还原语义分裂**——「标题从列读、步骤从 jsonb 读」，
--    一旦两处对不上（某次更新只改了列没改 jsonb），**没有任何规则能说出哪边是对的**。
--    **全 jsonb 只有一个真相。**

CREATE TABLE project.test_case_version (
    id             bigserial    PRIMARY KEY,
    tenant_id      bigint       NOT NULL,
    test_case_id   bigint       NOT NULL,
    version_no     integer      NOT NULL,
    snapshot       jsonb        NOT NULL,
    change_summary varchar(500),
    created_at     timestamptz  NOT NULL DEFAULT now(),
    created_by     varchar(64),

    CONSTRAINT fk_test_case_version_case
        FOREIGN KEY (test_case_id) REFERENCES project.test_case (id) ON DELETE CASCADE,

    -- 同一用例内版本号唯一（**这是「只追加」的护栏**）：
    -- 重复追加同一版本号会被拒绝，而不是静默产生两条内容可能不同的历史。
    -- 没有它，一次并发的重复追加会产生两条 version_no = 3 的记录。
    -- **「同一版本号只有一条」是版本管理的下限**，必须由库层保证
    CONSTRAINT uk_test_case_version_no
        UNIQUE (test_case_id, version_no),

    CONSTRAINT ck_test_case_version_no_positive
        CHECK (version_no >= 1),

    CONSTRAINT ck_test_case_version_tenant_positive
        CHECK (tenant_id > 0),

    -- ⚠️ 快照必须是一个 JSON 对象（不是数组 / 标量）。
    --    防止写入 '[1,2,3]' 或 '"text"' 这类合法 JSON 但语义错误的载荷
    CONSTRAINT ck_test_case_version_snapshot_object
        CHECK (jsonb_typeof(snapshot) = 'object'),

    -- ⚠️ 单版快照大小上限 1 MB（02-domain-model.md §2.3 / 01-module-design.md §9）。
    --    超过上限由领域层返回 TEST_CASE_VERSION_SNAPSHOT_TOO_LARGE，
    --    这条 CHECK 是兜底（防止绕过领域层的直接写入撑爆表）
    CONSTRAINT ck_test_case_version_snapshot_size
        CHECK (octet_length(snapshot::text) <= 1048576)
);

-- ★ 最热：「取某用例的最新一版」——DESC 排序 + 复合索引让它是索引首行。
--    EXPLAIN 断言：该查询**不得出现 Sort 节点**（03-database-design.md §7.2）
CREATE INDEX idx_test_case_version_latest
    ON project.test_case_version (test_case_id, version_no DESC);

-- 按租户的版本列表（审计 / 巡检）
CREATE INDEX idx_test_case_version_by_tenant
    ON project.test_case_version (tenant_id, created_at DESC);

COMMENT ON TABLE project.test_case_version IS
    '用例版本快照（只追加、不可变）。全量 jsonb 单一真相，不做结构化+jsonb 混合';
COMMENT ON COLUMN project.test_case_version.snapshot IS
    'JSON 对象，用例内容的完整副本。**必须用 JsonbStringTypeHandler 写入**——'
    'varchar 不能隐式转 jsonb，PostgreSQL 会静默拒绝。上限 1 MB';
COMMENT ON COLUMN project.test_case_version.version_no IS
    '业务版本号，从 1 连续。对应 test_case.current_version_no，两者应一致（有巡检 SQL）';
