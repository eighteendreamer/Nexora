package com.nexora.cicd.domain.model;

import com.nexora.cicd.domain.CiErrorCode;

/**
 * 秘密明文（{@code 02-domain-model.md} §五 —— **只在本类型的生命周期内存在**）。
 *
 * <p>形状与 {@link VariableValue} 相同（非空、拒换行与 NUL、≤ 4 KB）——
 * 库层没有对应 CHECK（库里是密文 {@code ck_ci_secret_prefix}）；本类型是
 * **加密前 / 注入前** 的短暂载体。
 *
 * <h2>⚠️⚠️ toString 返回 {@code "***"}（redact）</h2>
 * <p>这是刻意的防御纵深：明文经 {@code toString()} 泄漏进日志 / 异常消息 / 调试输出
 * 是 CI 系统最经典的泄密渠道（`05` §2.1 的残余风险）。想拿明文只有一条明路——
 * {@link #value()}（调用点会被 review 盯住），而不是「顺手拼字符串」。
 * ⚠️ 与 {@link VariableValue} 的差异是**设计**，不是不一致（明文 vs 凭据）。
 *
 * @param value 明文
 */
public record SecretValue(String value) {

    public SecretValue {
        value = CiShapes.requireConfigValue(value, "秘密值", CiErrorCode.CI_SECRET_INVALID);
    }

    /**
     * ⚠️ redact：{@code toString()} 永远不返回明文（见类注释）。
     *
     * @return 固定占位符
     */
    @Override
    public String toString() {
        return "***";
    }
}
