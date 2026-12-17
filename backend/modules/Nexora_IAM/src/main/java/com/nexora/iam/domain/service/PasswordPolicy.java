package com.nexora.iam.domain.service;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.iam.domain.IamErrorCode;
import com.nexora.iam.domain.model.PasswordHash;
import java.util.Objects;

/**
 * 密码强度策略。
 *
 * <p>对应 {@code 02-domain-model.md} §2.5：长度 ≥ 8，且非纯数字 / 非纯字母。
 * 长度阈值可配置（AGENTS.md：可配置项不硬编码），由装配方注入。
 *
 * <p>刻意<strong>不</strong>做复杂度字符集校验（大小写+数字+符号）：强制字符集
 * 会诱导用户写出 {@code Abc123!@#} 这类可预测口令，长度约束的收益更稳定。
 * 也刻意不做「常见弱口令字典」——那需要外部数据，属后续增强。
 */
public class PasswordPolicy {

    /** 密码长度下限，决策 D13/D14 口径（2026-12-17 由 12 调整为 8，与前端统一）。 */
    public static final int DEFAULT_MIN_LENGTH = 8;

    private final int minLength;

    /**
     * 构造策略。
     *
     * @param minLength 长度下限，必须大于 0
     */
    public PasswordPolicy(int minLength) {
        if (minLength <= 0) {
            throw new IllegalArgumentException("密码长度下限必须大于 0，实际：" + minLength);
        }
        this.minLength = minLength;
    }

    /**
     * 使用默认长度下限构造策略。
     *
     * @return 密码强度策略
     */
    public static PasswordPolicy withDefaults() {
        return new PasswordPolicy(DEFAULT_MIN_LENGTH);
    }

    /**
     * 校验明文密码强度。
     *
     * @param rawPassword 明文密码
     * @throws NexoraException 长度不足、纯数字或纯字母
     */
    public void validate(String rawPassword) {
        if (rawPassword == null || rawPassword.isBlank()) {
            throw new NexoraException(IamErrorCode.IAM_PASSWORD_POLICY_VIOLATION, "密码不能为空");
        }
        if (rawPassword.length() < minLength) {
            throw new NexoraException(
                    IamErrorCode.IAM_PASSWORD_POLICY_VIOLATION,
                    "密码长度不能少于 " + minLength + " 个字符");
        }
        if (rawPassword.chars().allMatch(Character::isDigit)) {
            throw new NexoraException(
                    IamErrorCode.IAM_PASSWORD_POLICY_VIOLATION, "密码不能为纯数字");
        }
        if (rawPassword.chars().allMatch(Character::isLetter)) {
            throw new NexoraException(
                    IamErrorCode.IAM_PASSWORD_POLICY_VIOLATION, "密码不能为纯字母");
        }
    }

    /**
     * 校验并散列密码。
     *
     * @param rawPassword 明文密码
     * @param encoder     散列端口
     * @return 密码散列
     * @throws NexoraException 强度不足
     */
    public PasswordHash encode(String rawPassword, PasswordEncoder encoder) {
        validate(rawPassword);
        Objects.requireNonNull(encoder, "密码散列端口不能为空");
        return encoder.encode(rawPassword);
    }

    /**
     * 校验旧密码是否匹配。
     *
     * @param rawPassword 明文旧密码
     * @param stored      已存储的散列
     * @param encoder     散列端口
     * @throws NexoraException 旧密码不正确
     */
    public void assertMatches(String rawPassword, PasswordHash stored, PasswordEncoder encoder) {
        Objects.requireNonNull(stored, "已存储的密码散列不能为空");
        Objects.requireNonNull(encoder, "密码散列端口不能为空");
        if (rawPassword == null || !encoder.matches(rawPassword, stored)) {
            throw new NexoraException(
                    IamErrorCode.IAM_OLD_PASSWORD_MISMATCH, "原密码不正确");
        }
    }

    /** @return 密码长度下限。 */
    public int minLength() {
        return minLength;
    }
}
