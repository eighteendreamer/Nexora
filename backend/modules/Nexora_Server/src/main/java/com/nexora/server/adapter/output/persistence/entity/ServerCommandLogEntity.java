package com.nexora.server.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 命令执行日志持久化实体，对应 {@code infra.server_command_log}（{@code V1002}）。
 *
 * <p>⚠️ <strong>不存命令全文</strong>（{@code 03-database-design.md} §3.7）：
 * 只存 {@code commandSha256}（可比对）+ {@code commandDigest}（可读）。
 * 理由：§57 禁止凭据进审计，而命令里可能含密码（{@code mysql -pXXX}）。
 *
 * <p>⚠️ 库层 {@code ck_command_log_denied_shape} 要求
 * 「被拒绝」与「有退出码」互斥 —— 否则会出现「被拒绝且退出码为 0」
 * 这种在审计里<strong>无法解释</strong>的记录。
 */
@Table(value = "server_command_log", schema = "infra")
public class ServerCommandLogEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户标识 */
    private Long tenantId;

    /** 服务器标识 */
    private Long serverId;

    /** 命令的 SHA-256（64 位小写十六进制） */
    private String commandSha256;

    /** 脱敏摘要（前 32 字符 + 凭据打码） */
    private String commandDigest;

    /** 退出码，被拒绝时为 null */
    private Integer exitCode;

    /** 耗时（毫秒），被拒绝时为 null */
    private Integer durationMs;

    /** 输出字节数，被拒绝时为 null */
    private Integer outputBytes;

    /** 输出是否被截断 */
    private Boolean truncated;

    /** 是否被拒绝 */
    private Boolean denied;

    /** 命中的规则 id，未被拒绝时为 null */
    private String deniedRule;

    /** 执行人 */
    private String executedBy;

    /** 执行时间 */
    private Instant executedAt;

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
     * 取服务器标识。
     *
     * @return 服务器标识
     */
    public Long getServerId() {
        return serverId;
    }

    /**
     * 设服务器标识。
     *
     * @param serverId 服务器标识
     */
    public void setServerId(Long serverId) {
        this.serverId = serverId;
    }

    /**
     * 取命令的 SHA-256（64 位小写十六进制）。
     *
     * @return 命令的 SHA-256（64 位小写十六进制）
     */
    public String getCommandSha256() {
        return commandSha256;
    }

    /**
     * 设命令的 SHA-256（64 位小写十六进制）。
     *
     * @param commandSha256 命令的 SHA-256（64 位小写十六进制）
     */
    public void setCommandSha256(String commandSha256) {
        this.commandSha256 = commandSha256;
    }

    /**
     * 取脱敏摘要（前 32 字符 + 凭据打码）。
     *
     * @return 脱敏摘要（前 32 字符 + 凭据打码）
     */
    public String getCommandDigest() {
        return commandDigest;
    }

    /**
     * 设脱敏摘要（前 32 字符 + 凭据打码）。
     *
     * @param commandDigest 脱敏摘要（前 32 字符 + 凭据打码）
     */
    public void setCommandDigest(String commandDigest) {
        this.commandDigest = commandDigest;
    }

    /**
     * 取退出码，被拒绝时为 null。
     *
     * @return 退出码，被拒绝时为 null
     */
    public Integer getExitCode() {
        return exitCode;
    }

    /**
     * 设退出码，被拒绝时为 null。
     *
     * @param exitCode 退出码，被拒绝时为 null
     */
    public void setExitCode(Integer exitCode) {
        this.exitCode = exitCode;
    }

    /**
     * 取耗时（毫秒），被拒绝时为 null。
     *
     * @return 耗时（毫秒），被拒绝时为 null
     */
    public Integer getDurationMs() {
        return durationMs;
    }

    /**
     * 设耗时（毫秒），被拒绝时为 null。
     *
     * @param durationMs 耗时（毫秒），被拒绝时为 null
     */
    public void setDurationMs(Integer durationMs) {
        this.durationMs = durationMs;
    }

    /**
     * 取输出字节数，被拒绝时为 null。
     *
     * @return 输出字节数，被拒绝时为 null
     */
    public Integer getOutputBytes() {
        return outputBytes;
    }

    /**
     * 设输出字节数，被拒绝时为 null。
     *
     * @param outputBytes 输出字节数，被拒绝时为 null
     */
    public void setOutputBytes(Integer outputBytes) {
        this.outputBytes = outputBytes;
    }

    /**
     * 取输出是否被截断。
     *
     * @return 输出是否被截断
     */
    public Boolean getTruncated() {
        return truncated;
    }

    /**
     * 设输出是否被截断。
     *
     * @param truncated 输出是否被截断
     */
    public void setTruncated(Boolean truncated) {
        this.truncated = truncated;
    }

    /**
     * 取是否被拒绝。
     *
     * @return 是否被拒绝
     */
    public Boolean getDenied() {
        return denied;
    }

    /**
     * 设是否被拒绝。
     *
     * @param denied 是否被拒绝
     */
    public void setDenied(Boolean denied) {
        this.denied = denied;
    }

    /**
     * 取命中的规则 id，未被拒绝时为 null。
     *
     * @return 命中的规则 id，未被拒绝时为 null
     */
    public String getDeniedRule() {
        return deniedRule;
    }

    /**
     * 设命中的规则 id，未被拒绝时为 null。
     *
     * @param deniedRule 命中的规则 id，未被拒绝时为 null
     */
    public void setDeniedRule(String deniedRule) {
        this.deniedRule = deniedRule;
    }

    /**
     * 取执行人。
     *
     * @return 执行人
     */
    public String getExecutedBy() {
        return executedBy;
    }

    /**
     * 设执行人。
     *
     * @param executedBy 执行人
     */
    public void setExecutedBy(String executedBy) {
        this.executedBy = executedBy;
    }

    /**
     * 取执行时间。
     *
     * @return 执行时间
     */
    public Instant getExecutedAt() {
        return executedAt;
    }

    /**
     * 设执行时间。
     *
     * @param executedAt 执行时间
     */
    public void setExecutedAt(Instant executedAt) {
        this.executedAt = executedAt;
    }

}
