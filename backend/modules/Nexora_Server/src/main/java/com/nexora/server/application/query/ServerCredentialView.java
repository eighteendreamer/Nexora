package com.nexora.server.application.query;

import java.time.Instant;

/**
 * 服务器凭据读模型（{@code 04-api-contract.md} §2.4）。
 *
 * <h2>⚠️⚠️ 本 record <u>没有</u>承载密钥材料的字段</h2>
 * <p>既没有 {@code encryptedSecret}（密文），也没有明文。
 * <p><strong>这是一个结构性的保障</strong>：因为<strong>字段根本不存在</strong>，
 * 「某条路径忘了脱敏」在<strong>类型层面不可能</strong>
 * （{@code 00-scope.md} §2.2 的「<em>不存在 &gt; 置空</em>」）。
 *
 * <h2>⚠️ {@code keyVersion} 可以给前端</h2>
 * <p>它只是<strong>版本号</strong>，不是密钥材料 ——
 * 让用户能看到「这个凭据用的是哪一版主密钥」，便于规划轮换。
 *
 * <h2>⚠️ {@code referencedByCount} 是给「退役」用的</h2>
 * <p>退役的前置条件是「无 {@code ACTIVE} 引用」（{@code 02-domain-model.md} §3.3），
 * 前端据此<strong>提前禁用</strong>退役按钮，而不是让用户点了才 409。
 *
 * @param id                标识
 * @param name              名称
 * @param type              类型（{@code SSH_KEY} / {@code PASSWORD}）
 * @param fingerprint       公钥指纹，{@code PASSWORD} 时为 {@code null}
 * @param rotationNo        轮换次数
 * @param status            状态（{@code ACTIVE} / {@code RETIRED}）
 * @param keyVersion        主密钥版本
 * @param referencedByCount 引用它的服务器数
 * @param version           乐观锁版本
 * @param updatedAt         更新时间
 */
public record ServerCredentialView(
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
}
