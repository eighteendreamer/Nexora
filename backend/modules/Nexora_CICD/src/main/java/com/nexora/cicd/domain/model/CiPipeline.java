package com.nexora.cicd.domain.model;

import com.nexora.cicd.domain.CiErrorCode;
import com.nexora.cicd.domain.service.PipelineYamlParser;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

/**
 * 流水线（聚合根，{@code 02-domain-model.md} §三 —— 定义 = YAML 原文 + 解析快照 + 修订号）。
 *
 * <h2>⚠️⚠️ 解析在聚合内（一处），不在调用方</h2>
 * <p>{@code 02} §3.4 的签名 {@code update(yamlText, triggers, runnerServerId, operator, now)}
 * **没有 parsed 参数**——解析由本类经 {@link PipelineYamlParser} 完成：这样
 * 「{@code parsed_json} 与 {@code yaml_text} 永远同源」是**类型保证**，不是调用纪律
 * （让调用方各传一份 = 迟早出现「yaml 改了、parsed 没改」的静默分叉）。
 *
 * <h2>⚠️ 修订号（revisionNo）只有一处自增</h2>
 * <p>{@link #update} 里 {@code revisionNo++}——**唯一自增处**（{@code 02} §3.3 不变式 5）。
 * 「这条 run 用的是哪版定义」= 运行记录的快照 {@code revisionNo} 直取
 * {@code ci_pipeline_revision} 的当时原文（D201）。
 *
 * <h2>⚠️ 不可变字段</h2>
 * <p>{@code repositoryId}（换仓库 = 新建——照 M17「kind 不可变」的精神）与 {@code name}
 * （{@code 04} 端点 9 的行为面是「改定义/触发/runner/启停」——**没有改名**）。
 *
 * <h2>⚠️ enabled 不冻结编辑</h2>
 * <p>停用只拒**触发**（三种触发共用），不禁止改配置（照 M17）。
 */
public class CiPipeline {

    /** YAML 原文上限（64 KB 字节——与库层 {@code ck_ci_pipeline_yaml_size} 同尺）。 */
    private static final int MAX_YAML_BYTES = 65536;

    /** 无状态纯函数——静态共享（解析器线程安全：内部 mapper 配置后只读）。 */
    private static final PipelineYamlParser PARSER = new PipelineYamlParser();

    private Long id;

    private final long tenantId;

    /** 归属仓库（**不可换**——02 §3.1）。 */
    private final long repositoryId;

    private final PipelineName name;

    /** 原文（审计 / 回显 / 修订的事实来源）。 */
    private String yamlText;

    /** 解析快照（与 {@link #yamlText} **同源**——见类注释）。 */
    private PipelineDefinition parsed;

    /** 每次 {@link #update} +1（从 1 起——创建即第 1 版）。 */
    private int revisionNo;

    private PipelineTriggers triggers;

    /** 执行目标（= M10 服务器；**执行前每次校验归属与存在**——02 §3.1）。 */
    private long runnerServerId;

    /** 归属项目标识（软引用 M06，可空）。 */
    private Long projectId;

    private boolean enabled;

    private long version;

    private final Instant createdAt;

    private final String createdBy;

    private Instant updatedAt;

    private String updatedBy;

    private Instant deletedAt;

    /**
     * 新建流水线（{@code enabled}、version 0、**revisionNo = 1**；解析在构造内完成——
     * 解析失败直接抛，不产生半成品对象）。
     *
     * @param tenantId       租户
     * @param repositoryId   归属仓库
     * @param name           名称
     * @param yamlText       YAML 原文（≤ 64 KB 字节）
     * @param triggers       触发配置（至少一种）
     * @param runnerServerId 执行目标服务器
     * @param operator       操作者
     * @param now            时间
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public CiPipeline(
            long tenantId,
            long repositoryId,
            PipelineName name,
            String yamlText,
            PipelineTriggers triggers,
            long runnerServerId,
            String operator,
            Instant now) {
        this(tenantId, repositoryId, name, yamlText, triggers, runnerServerId, null, operator, now);
    }

    @SuppressWarnings("checkstyle:ParameterNumber")
    public CiPipeline(
            long tenantId,
            long repositoryId,
            PipelineName name,
            String yamlText,
            PipelineTriggers triggers,
            long runnerServerId,
            Long projectId,
            String operator,
            Instant now) {
        this.id = null;
        this.tenantId = tenantId;
        this.repositoryId = requirePositive(repositoryId, "归属仓库");
        this.name = require(name, "流水线名称");
        String rawYaml = requireYaml(yamlText);
        this.yamlText = rawYaml;
        this.parsed = PARSER.parse(rawYaml);
        this.revisionNo = 1;
        this.triggers = require(triggers, "触发配置");
        this.runnerServerId = requirePositive(runnerServerId, "执行器服务器");
        this.projectId = validateProjectId(projectId);
        this.enabled = true;
        this.version = 0;
        this.createdAt = now;
        this.createdBy = operator;
        this.updatedAt = now;
        this.updatedBy = operator;
        this.deletedAt = null;
    }

    /** 全状态私有构造（恢复用——**parsed 直传**：库里的 jsonb 就是当时的解析结果）。 */
    private CiPipeline(
            long tenantId,
            long repositoryId,
            PipelineName name,
            String yamlText,
            PipelineDefinition parsed,
            int revisionNo,
            PipelineTriggers triggers,
            long runnerServerId,
            String operator,
            Instant now) {
        this.id = null;
        this.tenantId = tenantId;
        this.repositoryId = requirePositive(repositoryId, "归属仓库");
        this.name = require(name, "流水线名称");
        this.yamlText = requireYaml(yamlText);
        this.parsed = require(parsed, "解析快照");
        this.revisionNo = revisionNo;
        this.triggers = require(triggers, "触发配置");
        this.runnerServerId = requirePositive(runnerServerId, "执行器服务器");
        this.enabled = true;
        this.version = 0;
        this.createdAt = now;
        this.createdBy = operator;
        this.updatedAt = now;
        this.updatedBy = operator;
        this.deletedAt = null;
    }

    /**
     * 从持久层恢复（仓储专用）。
     *
     * @param id             主键
     * @param tenantId       租户
     * @param repositoryId   归属仓库
     * @param name           名称
     * @param yamlText       YAML 原文
     * @param parsed         解析快照（jsonb 读回）
     * @param revisionNo     修订号
     * @param triggers       触发配置
     * @param runnerServerId 执行目标服务器
     * @param enabled        启用态
     * @param version        版本
     * @param createdAt      创建时间
     * @param createdBy      创建人
     * @param updatedAt      更新时间
     * @param updatedBy      更新人
     * @param deletedAt      软删时间（可空）
     * @return 聚合
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public static CiPipeline restore(
            Long id,
            long tenantId,
            long repositoryId,
            PipelineName name,
            String yamlText,
            PipelineDefinition parsed,
            int revisionNo,
            PipelineTriggers triggers,
            long runnerServerId,
            boolean enabled,
            long version,
            Instant createdAt,
            String createdBy,
            Instant updatedAt,
            String updatedBy,
            Instant deletedAt) {
        return restore(id, tenantId, repositoryId, name, yamlText, parsed, revisionNo, triggers,
                runnerServerId, null, enabled, version, createdAt, createdBy, updatedAt,
                updatedBy, deletedAt);
    }

    @SuppressWarnings("checkstyle:ParameterNumber")
    public static CiPipeline restore(
            Long id,
            long tenantId,
            long repositoryId,
            PipelineName name,
            String yamlText,
            PipelineDefinition parsed,
            int revisionNo,
            PipelineTriggers triggers,
            long runnerServerId,
            Long projectId,
            boolean enabled,
            long version,
            Instant createdAt,
            String createdBy,
            Instant updatedAt,
            String updatedBy,
            Instant deletedAt) {
        CiPipeline pipeline = new CiPipeline(
                tenantId, repositoryId, name, yamlText, parsed, revisionNo, triggers,
                runnerServerId, createdBy, createdAt);
        pipeline.id = id;
        pipeline.projectId = projectId;
        pipeline.enabled = enabled;
        pipeline.version = version;
        pipeline.updatedAt = updatedAt;
        pipeline.updatedBy = updatedBy;
        pipeline.deletedAt = deletedAt;
        return pipeline;
    }

    // ────────────────────────── 行为 ──────────────────────────

    /**
     * 保存定义（{@code 02} §3.4 的 {@code update} —— **解析 + revisionNo+1**）。
     *
     * <p>⚠️ 这是「改定义 / 触发 / runner」的**唯一入口**（{@code 04} 端点 9 的保存路径）：
     * {@code yamlText} 每次都给全量（UI 的保存按钮提交整个表单）；启停走
     * {@link #disable}/{@link #enable}（**不**涨修订——启停不是定义的变更）。
     *
     * @param newYamlText    YAML 原文（全量）
     * @param newTriggers    触发配置
     * @param newRunner     执行目标服务器
     * @param operator       操作者
     * @param now            时间
     */
    public void update(
            String newYamlText,
            PipelineTriggers newTriggers,
            long newRunner,
            String operator,
            Instant now) {
        requireNotDeleted();
        String rawYaml = requireYaml(newYamlText);
        // ⚠️ 先解析（失败抛出、对象不变——「解析成功是保存的前置」02 §3.3 不变式 1）
        PipelineDefinition newParsed = PARSER.parse(rawYaml);
        this.yamlText = rawYaml;
        this.parsed = newParsed;
        this.triggers = require(newTriggers, "触发配置");
        this.runnerServerId = requirePositive(newRunner, "执行器服务器");
        this.revisionNo++;
        touch(operator, now);
    }

    /** 更新关联项目（不涨修订号）。 */
    public void updateProject(Long newProjectId, String operator, Instant now) {
        requireNotDeleted();
        Long validated = validateProjectId(newProjectId);
        if (java.util.Objects.equals(this.projectId, validated)) {
            return;
        }
        this.projectId = validated;
        touch(operator, now);
    }

    /** 停用（**幂等**：已停用则 no-op——不 touch、不涨版本、不涨修订）。 */
    public void disable(String operator, Instant now) {
        requireNotDeleted();
        if (!enabled) {
            return;
        }
        this.enabled = false;
        touch(operator, now);
    }

    /** 启用（**幂等**：已启用则 no-op）。 */
    public void enable(String operator, Instant now) {
        requireNotDeleted();
        if (enabled) {
            return;
        }
        this.enabled = true;
        touch(operator, now);
    }

    /**
     * 软删（**幂等**：已删则 no-op；运行历史与修订**保留**——快照字段的既有判据）。
     *
     * @param at 删除时间
     */
    public void softDelete(Instant at) {
        if (deletedAt != null) {
            return;
        }
        this.deletedAt = at == null ? Instant.now() : at;
        this.updatedAt = this.deletedAt;
    }

    /** 是否已软删。 */
    public boolean isDeleted() {
        return deletedAt != null;
    }

    /** 是否可被触发（启用且未删——三种触发共用这一处判定）。 */
    public boolean isTriggerable() {
        return enabled && !isDeleted();
    }

    // ────────────────────────── 取值 ──────────────────────────

    public Long id() {
        return id;
    }

    public long tenantId() {
        return tenantId;
    }

    public long repositoryId() {
        return repositoryId;
    }

    public PipelineName name() {
        return name;
    }

    public String yamlText() {
        return yamlText;
    }

    public PipelineDefinition parsed() {
        return parsed;
    }

    public int revisionNo() {
        return revisionNo;
    }

    public PipelineTriggers triggers() {
        return triggers;
    }

    public long runnerServerId() {
        return runnerServerId;
    }

    public Long projectId() {
        return projectId;
    }

    public boolean enabled() {
        return enabled;
    }

    public long version() {
        return version;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public String createdBy() {
        return createdBy;
    }

    public Instant updatedAt() {
        return updatedAt;
    }

    public String updatedBy() {
        return updatedBy;
    }

    public Instant deletedAt() {
        return deletedAt;
    }

    // ────────────────────────── 内部 ──────────────────────────

    private void requireNotDeleted() {
        if (isDeleted()) {
            throw new NexoraException(CiErrorCode.CI_PIPELINE_NOT_FOUND, "流水线不存在");
        }
    }

    private void touch(String operator, Instant now) {
        this.updatedAt = now;
        this.updatedBy = operator;
    }

    private static String requireYaml(String yamlText) {
        if (yamlText == null || yamlText.isBlank()) {
            throw new NexoraException(CiErrorCode.CI_YAML_INVALID, "流水线定义不能为空");
        }
        int bytes = yamlText.getBytes(StandardCharsets.UTF_8).length;
        if (bytes > MAX_YAML_BYTES) {
            throw new NexoraException(
                    CiErrorCode.CI_YAML_INVALID,
                    "流水线定义不能超过 64 KB，实际：" + bytes + " 字节");
        }
        return yamlText;
    }

    private static Long validateProjectId(Long projectId) {
        if (projectId == null) {
            return null;
        }
        if (projectId <= 0) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "所属项目标识非法");
        }
        return projectId;
    }

    private static long requirePositive(long value, String field) {
        if (value <= 0) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, field + "标识非法");
        }
        return value;
    }

    private static <T> T require(T value, String field) {
        if (value == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, field + "不能为空");
        }
        return value;
    }
}
