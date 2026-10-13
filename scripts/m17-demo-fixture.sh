#!/usr/bin/env bash
# M17 集成测试的演示库固定装置（幂等——可重复执行）
#
# 用途：为 Nexora_App 的 DatabaseQueryIntegrationTest / DatabaseMetadataIntegrationTest
#       准备「真库两家族」靶子：bigdata-major 容器里的 PG + MySQL 各一份 nexora_m17_demo，
#       读写账号各一，表 demo_user 带固定数据（含中文/emoji 行）。
#
# 用法：bash scripts/m17-demo-fixture.sh
#
# ⚠️ 凭据说明：以下口令是**本地演示库专用**（不是秘密、不保护任何真实数据），
#    与集成测试类里的常量逐字一致。生产主密钥/凭据一律走 NEXORA_SECRET_MASTER_KEY 链路。
set -euo pipefail

CONTAINER=bigdata-major

echo "① PG 侧：库 / 只读账号 / 写账号 / 数据"
docker exec -i "$CONTAINER" sh -c 'PGPASSWORD=postgres psql -h 127.0.0.1 -U postgres -q' <<'SQL'
DO $$ BEGIN
    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'nexora_m17_ro') THEN
        CREATE USER nexora_m17_ro PASSWORD 'NexoraM17Demo2026x';
    END IF;
    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'nexora_m17_rw') THEN
        CREATE USER nexora_m17_rw PASSWORD 'NexoraM17Demo2026x';
    END IF;
END $$;
SELECT 'CREATE DATABASE nexora_m17_demo'
WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = 'nexora_m17_demo')\gexec
SQL

docker exec -i "$CONTAINER" sh -c 'PGPASSWORD=postgres psql -h 127.0.0.1 -U postgres -d nexora_m17_demo -q' <<'SQL'
CREATE TABLE IF NOT EXISTS demo_user (
    id    serial PRIMARY KEY,
    name  text,
    email text
);
CREATE SEQUENCE IF NOT EXISTS demo_seq;
-- 固定数据（幂等：清后重插，行数恒为 3）
TRUNCATE demo_user RESTART IDENTITY;
INSERT INTO demo_user (name, email)
VALUES ('alice', 'a@x.com'), ('bob', 'b@x.com'), ('carol', 'c@x.com');
-- 截断用例的靶 schema：3 张表 > limit=2（⚠️ information_schema 的表在 PG 驱动里是
-- SYSTEM VIEW，会被 TABLE/VIEW 类型过滤排除——不能拿它当靶子，2026-10-13 实测）
CREATE SCHEMA IF NOT EXISTS m17_meta;
CREATE TABLE IF NOT EXISTS m17_meta.alpha (id serial PRIMARY KEY);
CREATE TABLE IF NOT EXISTS m17_meta.beta  (id serial PRIMARY KEY);
CREATE TABLE IF NOT EXISTS m17_meta.gamma (id serial PRIMARY KEY);
GRANT USAGE ON SCHEMA public TO nexora_m17_ro, nexora_m17_rw;
GRANT SELECT ON ALL TABLES IN SCHEMA public TO nexora_m17_ro;
GRANT ALL ON ALL TABLES IN SCHEMA public TO nexora_m17_rw;
GRANT USAGE ON SCHEMA m17_meta TO nexora_m17_ro, nexora_m17_rw;
GRANT SELECT ON ALL TABLES IN SCHEMA m17_meta TO nexora_m17_ro;
GRANT ALL ON ALL TABLES IN SCHEMA m17_meta TO nexora_m17_rw;
GRANT USAGE, SELECT ON SEQUENCE demo_seq TO nexora_m17_ro;
GRANT ALL ON ALL SEQUENCES IN SCHEMA public TO nexora_m17_rw;
SQL

# ⚠️ --default-character-set=utf8mb4 是**必须的**：容器里的 mysql 客户端默认 latin1，
#    中文/emoji 会被双重编码（实测 HEX=C3A5C2BC… ——「乱码的 UTF-8」）。
echo "② MySQL 侧：库 / 只读账号 / 写账号 / 数据"
docker exec -i "$CONTAINER" sh -c "mysql --default-character-set=utf8mb4 -udebian-sys-maint -pqAOcYpTMJ7RctPYa" <<'SQL'
CREATE DATABASE IF NOT EXISTS nexora_m17_demo;
CREATE USER IF NOT EXISTS 'nexora_m17_ro'@'%' IDENTIFIED BY 'NexoraM17Demo2026x';
CREATE USER IF NOT EXISTS 'nexora_m17_rw'@'%' IDENTIFIED BY 'NexoraM17Demo2026x';
GRANT SELECT ON nexora_m17_demo.* TO 'nexora_m17_ro'@'%';
GRANT ALL PRIVILEGES ON nexora_m17_demo.* TO 'nexora_m17_rw'@'%';
FLUSH PRIVILEGES;
USE nexora_m17_demo;
CREATE TABLE IF NOT EXISTS demo_user (
    id    INT PRIMARY KEY AUTO_INCREMENT,
    name  VARCHAR(64),
    email VARCHAR(128)
);
TRUNCATE demo_user;
INSERT INTO demo_user (name, email) VALUES
    ('alice', 'a@x.com'), ('bob', 'b@x.com'), ('carol', 'c@x.com'),
    ('张三😀', 'zhang@x.com');
SQL

echo "③ 验证"
docker exec "$CONTAINER" sh -c \
    "PGPASSWORD=postgres psql -h 127.0.0.1 -U postgres -d nexora_m17_demo -t -c 'SELECT count(*) FROM demo_user;'"
docker exec "$CONTAINER" sh -c \
    "mysql --default-character-set=utf8mb4 -unexora_m17_ro -pNexoraM17Demo2026x -N -e 'SELECT count(*) FROM nexora_m17_demo.demo_user;' 2>/dev/null"
echo "完成（PG 期望 3 / MySQL 期望 4）"
