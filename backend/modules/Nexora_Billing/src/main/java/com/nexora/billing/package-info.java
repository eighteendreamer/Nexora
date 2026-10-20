/**
 * Nexora 计费模块（M21）：商品 / 套餐 / 订阅 / 账单 / 支付 / 退款 / 用量 / 优惠券。
 *
 * <h2>⚠️⚠️ 三条边界（{@code 00-scope.md}）</h2>
 * <ol>
 *   <li><b>v1 不接真实支付渠道</b> —— 只有 {@code MANUAL}（线下付款 + 人工确认）。
 *       {@code PaymentProvider} 是端口，接真渠道时只加一个实现（{@code 01} D2103）；</li>
 *   <li><b>没有自动续费 / 定时出账</b> —— 平台没有调度器，账单由人点生成；</li>
 *   <li><b>不实现「没付钱就锁功能」</b> —— 那会让计费变成所有模块的运行时依赖，
 *       而 §31 要求「支付模块必须和业务模块解耦」。</li>
 * </ol>
 *
 * <h2>⚠️ 金额一律是<b>最小货币单位的 long</b></h2>
 * <p>{@code BigDecimal} 的 scale 在 jsonb 往返会漂移，{@code double} 有浮点误差 ——
 * 见 {@code 01} D2102 与 {@code MoneyMath}。
 *
 * <h2>⚠️ 没有 {@code api} 包 / 没有 {@code events} 包</h2>
 * <p>v1 零跨模块消费者；0 事件（逾期通知走 M20 的 {@code sendByEvent} 直调）。
 */
@org.springframework.modulith.ApplicationModule
package com.nexora.billing;
