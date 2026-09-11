-- Nexora 数据库初始分区
-- 依据：实施文档 §36「数据库总体分区」
--
-- 说明：§36 明确「是否最终物理拆 Schema，由实际迁移成本决定；逻辑模块边界必须先建立」。
-- 因此这里先建立逻辑分区，后续各模块的建表迁移脚本按所属 Schema 落位。
-- 约定：模块自持数据库对象（AGENTS.md 模块边界规则），禁止跨模块直接修改他方表。

CREATE SCHEMA IF NOT EXISTS core;
COMMENT ON SCHEMA core IS '租户、组织人员、IAM、系统、审计（M01-M05）';

CREATE SCHEMA IF NOT EXISTS project;
COMMENT ON SCHEMA project IS '项目、需求、任务、缺陷、测试用例（M06-M09）';

CREATE SCHEMA IF NOT EXISTS devops;
COMMENT ON SCHEMA devops IS 'CI/CD、部署、制品（M14-M16）';

CREATE SCHEMA IF NOT EXISTS infra;
COMMENT ON SCHEMA infra IS '服务器、资源发现、数据库连接（M10、M11、M17）';

CREATE SCHEMA IF NOT EXISTS observability;
COMMENT ON SCHEMA observability IS '监控指标、告警、日志（M12、M13）';

CREATE SCHEMA IF NOT EXISTS data;
COMMENT ON SCHEMA data IS '数据集、报表、Dashboard（M18）';

CREATE SCHEMA IF NOT EXISTS platform;
COMMENT ON SCHEMA platform IS '通知、对象存储、计费、AI、插件（M19-M23）';

CREATE SCHEMA IF NOT EXISTS audit;
COMMENT ON SCHEMA audit IS '审计日志归档与检索（M05）';
