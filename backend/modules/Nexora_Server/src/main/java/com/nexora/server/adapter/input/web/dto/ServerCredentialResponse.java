package com.nexora.server.adapter.input.web.dto;

import com.nexora.server.application.query.ServerCredentialView;
import java.time.Instant;

/**
 * 凭据响应（{@code 04-api-contract.md} §2.4）。
 *
 * <h2>⚠️⚠️ 本 record <u>没有</u>承载密钥材料的字段</h2>
 * <p>既没有 {@code encryptedSecret}，也没有明文。
 * <p><strong>这是结构性的保障</strong>：字段根本不存在，
 * 因此「某条路径忘了脱敏」在<strong>类型层面不可能</strong>
 * （{@code 00-scope.md} §2.2 的「<em>不存在 &gt; 置空</em>」）。
 *
 * <p>⚠️ <strong>也没有 {@code GET /server-credentials/{id}}</strong> ——
 * 列表端点返回的已经是全部可见信息，单个查询不会多给任何东西。
 *
 * @param id                标识
 * @param name              名称
 * @param type              类型
 * @param fingerprint       公钥指纹，{@code PASSWORD} 时为 {@code null}
 * @param rotationNo        轮换次数
 * @param status            状态
 * @param keyVersion        主密钥版本（**版本号不是密钥材料**）
 * @param referencedByCount 引用它的服务器数
 * @param version           乐观锁版本
 * @param updatedAt         更新时间
 */
public record ServerCredentialResponse(
        long id,
        String name,
        String type,
        String fingerprint,
        int rotationNo,
        String status,
        String keyVersion,
        long referencedByCount,
        long version,
        Instant updatedAt) {

    /**
     * 从读模型转换。
     *
     * @param view 读模型
     * @return 响应
     */
    public static ServerCredentialResponse from(ServerCredentialView view) {
        return new ServerCredentialResponse(
                view.id(), view.name(), view.type(), view.fingerprint(),
                view.rotationNo(), view.status(), view.keyVersion(),
                view.referencedByCount(), view.version(), view.updatedAt());
    }
}
