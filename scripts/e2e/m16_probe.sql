\set ON_ERROR_STOP on
DROP SCHEMA IF EXISTS m16probe CASCADE;
CREATE SCHEMA m16probe;
SET search_path = m16probe, public;

-- Nexora_Artifact（M16）核心表
-- 依据：docs/modules/Nexora_Artifact/02-domain-model.md（2 聚合）
-- 版本段：1600–1699（M15 占 1500–1599）
-- Schema：devops（V1__init_schemas.sql：'CI/CD、部署、制品（M14-M16）'）

-- ─────────────────────────────────────────────────────────────
-- 1. 制品仓库（名字 + 类型 + 保留期 + 启用态）
-- ⚠️ 不可删、只停用（02 §2.2 不变式 4）—— 有制品引用
-- ⚠️ kind 建时定死（D207）：一个仓库里混 OCI 坐标与文件会让「怎么下载」没有统一答案
-- ─────────────────────────────────────────────────────────────
CREATE TABLE m16probe.artifact_repository (
    id             BIGSERIAL    PRIMARY KEY,
    tenant_id      BIGINT       NOT NULL,
    name           VARCHAR(64)  NOT NULL,
    kind           VARCHAR(8)   NOT NULL,
    retention_days INT          NOT NULL DEFAULT 0,
    description    VARCHAR(200),
    enabled        BOOLEAN      NOT NULL DEFAULT TRUE,
    version        BIGINT       NOT NULL DEFAULT 0,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),

    -- 名称形状：非空（trim 后）、无首尾空白（规范形态）、无控制字符
    CONSTRAINT ck_artifact_repo_name_shape CHECK (
        btrim(name) <> '' AND btrim(name) = name AND name !~ '[[:cntrl:]]'
    ),
    CONSTRAINT ck_artifact_repo_kind CHECK (kind IN ('OCI', 'FILE')),
    -- 保留期：[0, 3650]；0 = 永久。⚠️ 硬上限是常量，配置只能收紧（02 §七）
    CONSTRAINT ck_artifact_repo_retention CHECK (
        retention_days >= 0 AND retention_days <= 3650
    )
);

-- 仓库不可删 → 普通唯一索引（不需要部分索引）
CREATE UNIQUE INDEX uk_artifact_repo_name
    ON m16probe.artifact_repository (tenant_id, name);

COMMENT ON TABLE m16probe.artifact_repository IS
    '制品仓库：名字 + 类型（OCI/FILE）+ 保留期；不可删、只停用';
COMMENT ON COLUMN m16probe.artifact_repository.retention_days IS
    '保留天数；0 = 永久。⚠️ 过期是派生值（created_at + 本值），不落库、不靠调度器';

-- ─────────────────────────────────────────────────────────────
-- 2. 制品（一次构建产物的登记）
-- ⚠️ 没有乐观锁 version 列：制品登记后不可改（02 §3.1）
-- ⚠️ status 只有两态：AVAILABLE / DELETED（EXPIRED 是派生值，不是状态）
-- ─────────────────────────────────────────────────────────────
CREATE TABLE m16probe.artifact (
    id             BIGSERIAL    PRIMARY KEY,
    tenant_id      BIGINT       NOT NULL,
    repository_id  BIGINT       NOT NULL
        REFERENCES m16probe.artifact_repository (id),
    version        VARCHAR(64)  NOT NULL,
    kind           VARCHAR(8)   NOT NULL,
    file_type      VARCHAR(16),
    storage_key    VARCHAR(512),
    sha256         CHAR(64)     NOT NULL,
    size_bytes     BIGINT       NOT NULL DEFAULT 0,
    oci_registry   VARCHAR(255),
    oci_project    VARCHAR(255),
    oci_repository VARCHAR(255),
    oci_tag        VARCHAR(128),
    source_run_id  BIGINT,
    description    VARCHAR(200),
    status         VARCHAR(16)  NOT NULL DEFAULT 'AVAILABLE',
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    deleted_at     TIMESTAMPTZ,

    CONSTRAINT ck_artifact_version_shape CHECK (version ~ '^[A-Za-z0-9._+-]{1,64}$'),
    CONSTRAINT ck_artifact_kind CHECK (kind IN ('OCI', 'FILE')),
    -- ⚠️ 小写 hex：值对象归一化后落库（02 §四）
    CONSTRAINT ck_artifact_sha256 CHECK (sha256 ~ '^[0-9a-f]{64}$'),
    CONSTRAINT ck_artifact_size CHECK (size_bytes >= 0 AND size_bytes <= 2147483648),
    CONSTRAINT ck_artifact_status CHECK (status IN ('AVAILABLE', 'DELETED')),
    CONSTRAINT ck_artifact_file_type CHECK (
        file_type IS NULL
        OR file_type IN ('JAR', 'ZIP', 'TAR', 'BINARY', 'APK', 'DEB', 'RPM')
    ),
    -- 存储键形状：无空白、无控制字符（它是 M19 的对象键）
    CONSTRAINT ck_artifact_storage_key_shape CHECK (
        storage_key IS NULL
        OR (storage_key !~ '[[:space:][:cntrl:]]' AND btrim(storage_key) <> '')
    ),
    -- ⚠️⚠️ 双向：类型与载荷必须一致（只写一半会留下「OCI 记录带一个孤立存储键」——
    --      那个键永远不会被清理，02 §3.3 不变式 4）
    CONSTRAINT ck_artifact_payload_shape CHECK (
        (kind = 'FILE'
            AND file_type IS NOT NULL
            AND storage_key IS NOT NULL
            AND oci_registry IS NULL
            AND oci_project IS NULL
            AND oci_repository IS NULL
            AND oci_tag IS NULL)
        OR (kind = 'OCI'
            AND file_type IS NULL
            AND storage_key IS NULL
            AND oci_registry IS NOT NULL
            AND oci_project IS NOT NULL
            AND oci_repository IS NOT NULL
            AND oci_tag IS NOT NULL)
    ),
    -- ⚠️ 双向：deleted_at 与 status 必须成对
    CONSTRAINT ck_artifact_deleted_shape CHECK (
        (status = 'DELETED' AND deleted_at IS NOT NULL)
        OR (status = 'AVAILABLE' AND deleted_at IS NULL)
    )
);

-- 同仓库同版本唯一（⚠️ 软删后释放 → 部分唯一索引）
CREATE UNIQUE INDEX uk_artifact_version
    ON m16probe.artifact (tenant_id, repository_id, version)
    WHERE deleted_at IS NULL;

-- 列表（租户 + 仓库 + 时间倒序）
CREATE INDEX idx_artifact_list
    ON m16probe.artifact (tenant_id, repository_id, created_at DESC);

-- 按来源 run 查（「这次构建产出了什么」）
CREATE INDEX idx_artifact_source_run
    ON m16probe.artifact (tenant_id, source_run_id)
    WHERE source_run_id IS NOT NULL;

COMMENT ON TABLE m16probe.artifact IS
    '制品登记：版本 + 校验和 + （FILE: storage_key | OCI: 四段坐标）+ 来源 run';
COMMENT ON COLUMN m16probe.artifact.source_run_id IS
    'M14 的 run id —— 只存 id，不建跨模块外键（悬空引用由登记时的归属校验兜底）';
COMMENT ON COLUMN m16probe.artifact.status IS
    'AVAILABLE / DELETED；⚠️ 过期不是状态（派生值），所以只有两态';


CREATE TEMP TABLE probe(no int, name text, expected text, actual text);
DO $$
DECLARE ok boolean;
BEGIN

  BEGIN
    INSERT INTO m16probe.artifact_repository(tenant_id,name,kind,retention_days,description,enabled) VALUES (1,'releases','FILE',0,'主仓库',true);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (1, '合法 FILE 仓库', 'ok',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m16probe.artifact_repository(tenant_id,name,kind,retention_days,description,enabled) VALUES (1,'images','OCI',30,null,true);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (2, '合法 OCI 仓库', 'ok',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m16probe.artifact_repository(tenant_id,name,kind,retention_days,description,enabled) VALUES (1,'  spaced','FILE',0,null,true);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (3, '仓库名带前导空格', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m16probe.artifact_repository(tenant_id,name,kind,retention_days,description,enabled) VALUES (1,'docker','DOCKER',0,null,true);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (4, '仓库类型 DOCKER', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m16probe.artifact_repository(tenant_id,name,kind,retention_days,description,enabled) VALUES (1,'neg','FILE',-1,null,true);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (5, '保留期 -1', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m16probe.artifact_repository(tenant_id,name,kind,retention_days,description,enabled) VALUES (1,'big','FILE',3651,null,true);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (6, '保留期 3651（超硬上限）', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m16probe.artifact_repository(tenant_id,name,kind,retention_days,description,enabled) VALUES (1,'releases','FILE',0,null,true);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (7, '同租户重名仓库', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m16probe.artifact(tenant_id,repository_id,version,kind,file_type,storage_key,sha256,size_bytes,oci_registry,oci_project,oci_repository,oci_tag,source_run_id,status,deleted_at) VALUES (1,1,'1.0.0','FILE','JAR','t/1/a.jar','aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa',1024,null,null,null,null,42,'AVAILABLE',null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (8, '合法 FILE 制品', 'ok',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m16probe.artifact(tenant_id,repository_id,version,kind,file_type,storage_key,sha256,size_bytes,oci_registry,oci_project,oci_repository,oci_tag,source_run_id,status,deleted_at) VALUES (1,2,'1.0.0','OCI',null,null,'aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa',0,'harbor.example.com','app','web','1.0.0',null,'AVAILABLE',null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (9, '合法 OCI 制品', 'ok',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m16probe.artifact(tenant_id,repository_id,version,kind,file_type,storage_key,sha256,size_bytes,oci_registry,oci_project,oci_repository,oci_tag,source_run_id,status,deleted_at) VALUES (1,1,'1.0.0','FILE','JAR','t/1/b.jar','aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa',1,null,null,null,null,null,'AVAILABLE',null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (10, '同仓库同版本重复（未删）', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m16probe.artifact(tenant_id,repository_id,version,kind,file_type,storage_key,sha256,size_bytes,oci_registry,oci_project,oci_repository,oci_tag,source_run_id,status,deleted_at) VALUES (1,1,'2.0.0','FILE','JAR',null,'aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa',1,null,null,null,null,null,'AVAILABLE',null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (11, 'FILE 缺 storage_key', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m16probe.artifact(tenant_id,repository_id,version,kind,file_type,storage_key,sha256,size_bytes,oci_registry,oci_project,oci_repository,oci_tag,source_run_id,status,deleted_at) VALUES (1,1,'2.0.1','FILE','JAR','t/1/c.jar','aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa',1,'harbor',null,null,null,null,'AVAILABLE',null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (12, 'FILE 却带 oci_registry（混装）', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m16probe.artifact(tenant_id,repository_id,version,kind,file_type,storage_key,sha256,size_bytes,oci_registry,oci_project,oci_repository,oci_tag,source_run_id,status,deleted_at) VALUES (1,2,'2.0.0','OCI',null,'t/1/d.jar','aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa',1,'h','p','r','t',null,'AVAILABLE',null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (13, 'OCI 却带 storage_key（混装）', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m16probe.artifact(tenant_id,repository_id,version,kind,file_type,storage_key,sha256,size_bytes,oci_registry,oci_project,oci_repository,oci_tag,source_run_id,status,deleted_at) VALUES (1,2,'2.0.1','OCI',null,null,'aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa',0,'h','p','r',null,null,'AVAILABLE',null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (14, 'OCI 缺 oci_tag', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m16probe.artifact(tenant_id,repository_id,version,kind,file_type,storage_key,sha256,size_bytes,oci_registry,oci_project,oci_repository,oci_tag,source_run_id,status,deleted_at) VALUES (1,1,'2.0.2','FILE','JAR','t/1/e.jar','AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA',1,null,null,null,null,null,'AVAILABLE',null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (15, 'sha256 大写', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m16probe.artifact(tenant_id,repository_id,version,kind,file_type,storage_key,sha256,size_bytes,oci_registry,oci_project,oci_repository,oci_tag,source_run_id,status,deleted_at) VALUES (1,1,'2.0.3','FILE','JAR','t/1/f.jar','aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa',1,null,null,null,null,null,'AVAILABLE',null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (16, 'sha256 长度 63', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m16probe.artifact(tenant_id,repository_id,version,kind,file_type,storage_key,sha256,size_bytes,oci_registry,oci_project,oci_repository,oci_tag,source_run_id,status,deleted_at) VALUES (1,1,'2.0 4','FILE','JAR','t/1/g.jar','aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa',1,null,null,null,null,null,'AVAILABLE',null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (17, '版本号带空格', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m16probe.artifact(tenant_id,repository_id,version,kind,file_type,storage_key,sha256,size_bytes,oci_registry,oci_project,oci_repository,oci_tag,source_run_id,status,deleted_at) VALUES (1,1,'2.0.5','FILE','EXE','t/1/h.jar','aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa',1,null,null,null,null,null,'AVAILABLE',null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (18, 'file_type EXE（不在 7 种）', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m16probe.artifact(tenant_id,repository_id,version,kind,file_type,storage_key,sha256,size_bytes,oci_registry,oci_project,oci_repository,oci_tag,source_run_id,status,deleted_at) VALUES (1,1,'2.0.6','FILE','JAR','t/1/i.jar','aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa',1,null,null,null,null,null,'DELETED',null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (19, 'DELETED 但 deleted_at 为空', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m16probe.artifact(tenant_id,repository_id,version,kind,file_type,storage_key,sha256,size_bytes,oci_registry,oci_project,oci_repository,oci_tag,source_run_id,status,deleted_at) VALUES (1,1,'2.0.7','FILE','JAR','t/1/j.jar','aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa',1,null,null,null,null,null,'AVAILABLE',now());
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (20, 'AVAILABLE 但 deleted_at 有值', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m16probe.artifact(tenant_id,repository_id,version,kind,file_type,storage_key,sha256,size_bytes,oci_registry,oci_project,oci_repository,oci_tag,source_run_id,status,deleted_at) VALUES (1,1,'2.0.8','FILE','JAR','t/1/k.jar','aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa',2147483649,null,null,null,null,null,'AVAILABLE',null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (21, '大小超过 2GiB', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m16probe.artifact(tenant_id,repository_id,version,kind,file_type,storage_key,sha256,size_bytes,oci_registry,oci_project,oci_repository,oci_tag,source_run_id,status,deleted_at) VALUES (1,1,'2.0.9','FILE','JAR','t/1 k.jar','aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa',1,null,null,null,null,null,'AVAILABLE',null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (22, 'storage_key 含空格', 'rejected',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    UPDATE m16probe.artifact SET status='DELETED', deleted_at=now() WHERE tenant_id=1 AND repository_id=1 AND version='1.0.0'; INSERT INTO m16probe.artifact(tenant_id,repository_id,version,kind,file_type,storage_key,sha256,size_bytes,oci_registry,oci_project,oci_repository,oci_tag,source_run_id,status,deleted_at) VALUES (1,1,'1.0.0','FILE','JAR','t/1/again.jar','aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa',2,null,null,null,null,null,'AVAILABLE',null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (23, '软删后同版本可重发（部分唯一索引）', 'ok',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m16probe.artifact_repository(tenant_id,name,kind,retention_days,description,enabled) VALUES (2,'releases','FILE',0,null,true);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (24, '跨租户同名仓库（不同租户 → 允许）', 'ok',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
  BEGIN
    INSERT INTO m16probe.artifact(tenant_id,repository_id,version,kind,file_type,storage_key,sha256,size_bytes,oci_registry,oci_project,oci_repository,oci_tag,source_run_id,status,deleted_at) VALUES (1,2,'9.9.9','FILE','JAR','t/1/m.jar','aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa',1,null,null,null,null,null,'AVAILABLE',null);
    ok := true;
  EXCEPTION WHEN others THEN ok := false;
  END;
  INSERT INTO probe VALUES (25, '仓库类型与制品类型不一致由应用层判（库层不管）', 'ok',
      CASE WHEN ok THEN 'ok' ELSE 'rejected' END);
END $$;

SELECT no, name, expected, actual,
       CASE WHEN expected = actual THEN 'PASS' ELSE '*** MISMATCH ***' END AS verdict
FROM probe ORDER BY no;
SELECT count(*) AS total,
       count(*) FILTER (WHERE expected = actual) AS matched,
       count(*) FILTER (WHERE expected <> actual) AS mismatched
FROM probe;
