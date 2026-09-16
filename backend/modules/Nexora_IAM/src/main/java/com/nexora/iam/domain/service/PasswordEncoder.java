package com.nexora.iam.domain.service;

import com.nexora.iam.domain.model.PasswordHash;

/**
 * 密码散列端口。
 *
 * <p>定义在领域层、实现在 {@code infrastructure}（依赖倒置）：领域模型只关心
 * 「密码必须散列存储」，不关心用哪种算法库。这样领域层不引入任何加密库，
 * 单测可用廉价实现替换 BCrypt（BCrypt 单次散列约 100ms，会让领域测试变慢）。
 *
 * <p>实施文档 §57：Secrets 禁止明文进入代码、日志、审计。
 * 因此本端口<strong>只暴露单向散列与比对</strong>，不提供「解密」。
 */
public interface PasswordEncoder {

    /**
     * 生成密码散列。
     *
     * @param rawPassword 明文密码
     * @return 带算法标识前缀的散列
     */
    PasswordHash encode(String rawPassword);

    /**
     * 比对明文密码与散列。
     *
     * @param rawPassword 明文密码
     * @param hash        已存储的散列
     * @return 匹配返回 {@code true}
     */
    boolean matches(String rawPassword, PasswordHash hash);
}
