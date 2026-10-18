package com.nexora.deployment.domain.model;

import com.nexora.core.common.exception.NexoraError;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.deployment.domain.DeployErrorCode;

/**
 * M15 值对象的**共用形状**（package-private —— 模块内的「形状的家」，{@code MEMORY.md} 1.8①）。
 *
 * <p>为什么集中在一处：{@code EnvironmentName} / {@code TargetName}（显示名族）规则完全相同；
 * 五段命令（precheck / backup / deploy / healthcheck / rollback）规则也完全相同 ——
 * 分成几份实现，下一次改规则就会只改一处
 * （AGENTS.md 硬约束②：「同一规则只有一个可信实现」）。
 *
 * <h2>⚠️ 「抛哪个错误码」由调用方给（形状共用 ≠ 语义相同）</h2>
 * <p>{@code MEMORY.md} 1.8②：名称错该报 {@code DEPLOY_NAME_INVALID}、
 * 命令错该报 {@code DEPLOY_TARGET_COMMAND_INVALID}（方向不同），
 * 因此 {@code error} 是<strong>参数</strong>，不是写死在这里的常量。
 */
final class DeployShapes {

    /** 显示名上限（与库层 `varchar(64)` 同宽）。 */
    static final int MAX_NAME_LENGTH = 64;

    /** 部署目录上限（与库层 `varchar(512)` 同宽）。 */
    static final int MAX_PATH_LENGTH = 512;

    /** 制品引用上限（与库层 `varchar(512)` 同宽）。 */
    static final int MAX_ARTIFACT_LENGTH = 512;

    private DeployShapes() {
    }

    /**
     * 显示名（环境 / 目标）：非空、trim、≤ 64、无控制字符。
     *
     * <p>⚠️ **返回 trim 后的值**：库层 CHECK 有 `btrim(name) = name`（规范形态）——
     * 值对象若不 trim，带首尾空格的名称会在落库时被库层拒绝，
     * 而用户看到的是 400「名称不合法」，看不出真正原因是空格。
     *
     * @param value 原始值
     * @param field 字段名（进消息）
     * @param error 调用方的错误码
     * @return trim 后的值
     */
    static String requireDisplayName(String value, String field, NexoraError error) {
        if (value == null || value.isBlank()) {
            throw new NexoraException(error, field + "不能为空");
        }
        String trimmed = value.trim();
        if (trimmed.length() > MAX_NAME_LENGTH) {
            throw new NexoraException(
                    error, field + "不能超过 " + MAX_NAME_LENGTH + " 个字符，实际：" + trimmed.length());
        }
        requireNoControlChars(trimmed, field, error);
        return trimmed;
    }

    /**
     * 部署目录：绝对路径、无 `..`、无换行、≤ 512。
     *
     * <p>⚠️ `..` 的判定是**子串**而不是「路径段」：`/opt/app..bak` 这种写法在 POSIX 里
     * 不是上跳，但它同样会被其它命令按自己的规则解释 —— 拒绝它比解释它便宜。
     * 库层 CHECK 用的是同一判据（`deploy_path !~ '\.\.'`）。
     *
     * @param value 原始值
     * @return 值本身（**不 trim** —— 尾随空格的路径是错的，应该报错而不是被悄悄修好）
     */
    static String requirePath(String value) {
        if (value == null || value.isBlank()) {
            throw new NexoraException(DeployErrorCode.DEPLOY_TARGET_PATH_INVALID, "部署目录不能为空");
        }
        if (!value.startsWith("/")) {
            throw new NexoraException(
                    DeployErrorCode.DEPLOY_TARGET_PATH_INVALID, "部署目录必须是绝对路径（以 `/` 开头）");
        }
        if (value.contains("..")) {
            throw new NexoraException(
                    DeployErrorCode.DEPLOY_TARGET_PATH_INVALID, "部署目录不得包含 `..`（不允许上跳）");
        }
        if (value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0) {
            throw new NexoraException(DeployErrorCode.DEPLOY_TARGET_PATH_INVALID, "部署目录不得包含换行");
        }
        if (value.length() > MAX_PATH_LENGTH) {
            throw new NexoraException(
                    DeployErrorCode.DEPLOY_TARGET_PATH_INVALID,
                    "部署目录不能超过 " + MAX_PATH_LENGTH + " 个字符");
        }
        return value;
    }

    /**
     * 一段部署命令：非空（trim 后）、≤ maxLength、无 NUL。
     *
     * <p>⚠️ **允许换行**（多行脚本是常态），但**拒绝 NUL** ——
     * NUL 会被 C 字符串截断，从而让「平台看到的命令」与「shell 执行的命令」不一致
     * （M14 的 E1a 同族：未转义 / 截断的值会<strong>真的被执行</strong>）。
     *
     * @param value     原始值（调用方已判过「可空段是否为空」）
     * @param field     字段名（进消息）
     * @param maxLength 长度上限（配置 `nexora.deployment.command.max-length`）
     * @return 值本身（**不 trim** —— 多行脚本的首行缩进有意义）
     */
    static String requireCommand(String value, String field, int maxLength) {
        if (value == null || value.isBlank()) {
            throw new NexoraException(DeployErrorCode.DEPLOY_TARGET_COMMAND_INVALID, field + "不能为空");
        }
        if (value.indexOf('\0') >= 0) {
            throw new NexoraException(
                    DeployErrorCode.DEPLOY_TARGET_COMMAND_INVALID, field + "不得包含 NUL 字符");
        }
        if (value.length() > maxLength) {
            throw new NexoraException(
                    DeployErrorCode.DEPLOY_TARGET_COMMAND_INVALID,
                    field + "不能超过 " + maxLength + " 个字符，实际：" + value.length());
        }
        return value;
    }

    /**
     * 无控制字符（`< 0x20` 或 `0x7F`）。
     *
     * @param value 值
     * @param field 字段名（进消息）
     * @param error 调用方的错误码
     */
    static void requireNoControlChars(String value, String field, NexoraError error) {
        for (int index = 0; index < value.length(); index++) {
            char ch = value.charAt(index);
            if (ch < 0x20 || ch == 0x7F) {
                throw new NexoraException(error, field + "不得包含控制字符");
            }
        }
    }
}
