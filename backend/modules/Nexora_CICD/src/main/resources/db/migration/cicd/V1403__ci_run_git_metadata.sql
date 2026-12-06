-- V1403: 为 CI 运行记录补充 Git 分支与提交 SHA 元数据（可追溯具体构建分支与提交版本）
ALTER TABLE devops.ci_run
    ADD COLUMN IF NOT EXISTS git_branch VARCHAR(128),
    ADD COLUMN IF NOT EXISTS commit_sha VARCHAR(64);

COMMENT ON COLUMN devops.ci_run.git_branch IS '本次运行对应的 Git 分支快照（可空；默认取仓库默认分支或 webhook 推送分支）';
COMMENT ON COLUMN devops.ci_run.commit_sha IS '本次运行对应的 Git 提交 SHA 快照（可空；webhook 或手动触发提供）';
