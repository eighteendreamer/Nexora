package com.nexora.resource.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 发现命令结果实体，对应 {@code infra.discovery_run_command}（{@code V1101}）。
 *
 * <p>⚠️ {@code SKIPPED} **必须没有退出码**（它没被执行过）——
 * 库层有 {@code ck_run_command_skipped_shape} 守着。
 * <p>⚠️ {@code OK} **必须有退出码 0** —— 否则「命令失败但被当成成功」→
 * 产出空资源列表，用户以为「机器上什么都没有」。
 */
@Table(value = "discovery_run_command", schema = "infra")
public class DiscoveryRunCommandEntity {


    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户标识 */
    private Long tenantId;

    /** 轮次标识 */
    private Long runId;

    /** 命令键 */
    private String commandKey;

    /** 状态 */
    private String status;

    /** 退出码（**未执行时为 null**） */
    private Integer exitCode;

    /** 失败分类 */
    private String failureKind;

    /** 解析出的条目数 */
    private Integer itemCount;

    /** 耗时 */
    private Integer durationMs;

    /** stderr 截断摘要 */
    private String stderrExcerpt;

    /**
     * 取标识。
     *
     * @return 标识
     */
    public Long getId() {
        return id;
    }

    /**
     * 设标识。
     *
     * @param id 标识
     */
    public void setId(Long id) {
        this.id = id;
    }

    /**
     * 取租户标识。
     *
     * @return 租户标识
     */
    public Long getTenantId() {
        return tenantId;
    }

    /**
     * 设租户标识。
     *
     * @param tenantId 租户标识
     */
    public void setTenantId(Long tenantId) {
        this.tenantId = tenantId;
    }

    /**
     * 取轮次标识。
     *
     * @return 轮次标识
     */
    public Long getRunId() {
        return runId;
    }

    /**
     * 设轮次标识。
     *
     * @param runId 轮次标识
     */
    public void setRunId(Long runId) {
        this.runId = runId;
    }

    /**
     * 取命令键。
     *
     * @return 命令键
     */
    public String getCommandKey() {
        return commandKey;
    }

    /**
     * 设命令键。
     *
     * @param commandKey 命令键
     */
    public void setCommandKey(String commandKey) {
        this.commandKey = commandKey;
    }

    /**
     * 取状态。
     *
     * @return 状态
     */
    public String getStatus() {
        return status;
    }

    /**
     * 设状态。
     *
     * @param status 状态
     */
    public void setStatus(String status) {
        this.status = status;
    }

    /**
     * 取退出码（**未执行时为 null**）。
     *
     * @return 退出码（**未执行时为 null**）
     */
    public Integer getExitCode() {
        return exitCode;
    }

    /**
     * 设退出码（**未执行时为 null**）。
     *
     * @param exitCode 退出码（**未执行时为 null**）
     */
    public void setExitCode(Integer exitCode) {
        this.exitCode = exitCode;
    }

    /**
     * 取失败分类。
     *
     * @return 失败分类
     */
    public String getFailureKind() {
        return failureKind;
    }

    /**
     * 设失败分类。
     *
     * @param failureKind 失败分类
     */
    public void setFailureKind(String failureKind) {
        this.failureKind = failureKind;
    }

    /**
     * 取解析出的条目数。
     *
     * @return 解析出的条目数
     */
    public Integer getItemCount() {
        return itemCount;
    }

    /**
     * 设解析出的条目数。
     *
     * @param itemCount 解析出的条目数
     */
    public void setItemCount(Integer itemCount) {
        this.itemCount = itemCount;
    }

    /**
     * 取耗时。
     *
     * @return 耗时
     */
    public Integer getDurationMs() {
        return durationMs;
    }

    /**
     * 设耗时。
     *
     * @param durationMs 耗时
     */
    public void setDurationMs(Integer durationMs) {
        this.durationMs = durationMs;
    }

    /**
     * 取stderr 截断摘要。
     *
     * @return stderr 截断摘要
     */
    public String getStderrExcerpt() {
        return stderrExcerpt;
    }

    /**
     * 设stderr 截断摘要。
     *
     * @param stderrExcerpt stderr 截断摘要
     */
    public void setStderrExcerpt(String stderrExcerpt) {
        this.stderrExcerpt = stderrExcerpt;
    }
}
