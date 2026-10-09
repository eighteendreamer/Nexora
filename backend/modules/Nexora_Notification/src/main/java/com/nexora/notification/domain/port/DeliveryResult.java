package com.nexora.notification.domain.port;

import com.nexora.notification.domain.model.DeliveryOutcome;
import java.util.Objects;

/**
 * 一次投递的结果（{@code 01-module-design} D101 的端口出参）。
 *
 * <h2>⚠️⚠️ 端口<u>不抛异常</u>表达失败 —— 它返回本对象</h2>
 * <p>适配器必须把<strong>基础设施异常</strong>（连不上、超时、DNS 失败）也转成
 * {@code success = false} 的结果，<strong>不要让异常穿出端口</strong>。
 *
 * <table border="1">
 *   <caption>为什么</caption>
 *   <tr><th>若让异常穿出</th><th>后果</th></tr>
 *   <tr><td>编排层要为「异常」与「失败结果」写<strong>两条</strong>路径</td>
 *       <td>而它们的处置<strong>完全一样</strong>（记一次尝试、按上限决定回 PENDING 还是 FAILED）——
 *           两条路径会漂移，且其中一条迟早漏掉「记账」</td></tr>
 *   <tr><td>异常消息可能带出<strong>供应商响应体</strong></td>
 *       <td>⚠️ 那里面可能回显收件人地址（{@code 02} §四 第 5 条：必须脱敏）</td></tr>
 * </table>
 *
 * <blockquote>
 * ⚠️ <strong>判据：端口把「世界的复杂性」收敛成<u>一种</u>形状。</strong>
 * 让两种形状（值 + 异常）并存，等于把收敛工作推给每一个调用方。
 * </blockquote>
 *
 * <h2>⚠️ 没有 {@code retryable} 字段</h2>
 * <p>重试与否<strong>只看次数</strong>（{@code DeliveryStatus#nextAfterFailure}）——
 * 「永久失败不重试」不在本模块的设计里（{@code 02} §3.3 的重试上限是唯一的判据）。
 * ⚠️ 加一个 {@code retryable} 会让「要不要重试」出现<strong>第二份</strong>实现。
 *
 * @param success 是否投递成功
 * @param outcome 供应商响应码与<strong>已脱敏</strong>的说明
 */
public record DeliveryResult(boolean success, DeliveryOutcome outcome) {

    /**
     * 「基础设施不可用」的标准响应码。
     *
     * <p>⚠️ 适配器在「连不上 / 超时 / DNS 失败」时应当用它 ——
     * 让投递日志里能一眼看出「不是被对方拒绝，是根本没送到」。
     */
    public static final String UNAVAILABLE_CODE = "UNAVAILABLE";

    /**
     * 构造并校验。
     *
     * @param success 是否成功
     * @param outcome 结果
     * @throws NullPointerException 结果为 {@code null}（无结果时用 {@link DeliveryOutcome#none()}）
     */
    public DeliveryResult {
        Objects.requireNonNull(outcome, "结果不可为空（无结果时用 DeliveryOutcome.none()）");
    }

    /**
     * 成功。
     *
     * @param outcome 结果
     * @return 成功的结果
     */
    public static DeliveryResult ok(DeliveryOutcome outcome) {
        return new DeliveryResult(true, outcome);
    }

    /**
     * 失败（<strong>含基础设施不可用</strong>）。
     *
     * @param outcome 结果
     * @return 失败的结果
     */
    public static DeliveryResult failed(DeliveryOutcome outcome) {
        return new DeliveryResult(false, outcome);
    }

    /**
     * 基础设施不可用。
     *
     * <p>⚠️ {@code reason} 必须是<strong>已脱敏</strong>的短说明 ——
     * 它会被写进投递日志（{@code 02} §四 第 5 条）。
     *
     * @param reason 已脱敏的说明
     * @return 失败的结果，响应码为 {@link #UNAVAILABLE_CODE}
     */
    public static DeliveryResult unavailable(String reason) {
        return new DeliveryResult(false, DeliveryOutcome.of(UNAVAILABLE_CODE, reason));
    }
}
