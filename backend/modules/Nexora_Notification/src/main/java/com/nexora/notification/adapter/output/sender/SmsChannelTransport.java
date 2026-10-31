package com.nexora.notification.adapter.output.sender;

import com.nexora.notification.domain.model.NotificationChannel;
import com.nexora.notification.domain.model.ProviderConfig;
import com.nexora.notification.domain.model.ProviderSecret;
import com.nexora.notification.domain.port.DeliveryResult;
import com.nexora.notification.domain.port.RenderedMessage;
import org.springframework.stereotype.Component;

/**
 * SMS 渠道的发送实现 —— <strong>第一阶段是一个「如实说做不到」的桩</strong>。
 *
 * <h2>⚠️⚠️ 为什么它是一个桩，而不是「先写个 HTTP 泛化实现」</h2>
 * <p>{@code 00-scope} D2 的决定是：<strong>「第一阶段只留端口，无真实供应商凭据」</strong>。
 * 而「短信网关」各家协议不同（阿里云 / 腾讯云 / Twilio 的签名与鉴权方式都不一样），
 * 在没有真实凭据的情况下<strong>无法验证任何一种</strong> ——
 * 写一个「看起来能用」的实现会让「短信能发出去吗」这个问题<strong>看起来已经解决了</strong>
 * （{@code MEMORY.md}：不报错但行为不对）。
 *
 * <p>⚠️ 因此它返回 {@link DeliveryResult#unavailable(String)} ——
 * 「<strong>环境未就绪</strong>」而不是「发送失败」。这个区别有实际后果：
 * 编排层会<strong>重试</strong>它，而真正的配置错误（如「渠道不支持」）不该重试。
 *
 * <p>⚠️ 它<strong>不静默成功</strong> —— 静默成功会让用户以为短信已送达
 * （而收件人什么也没收到），这是最坏的一种。
 *
 * <p>⚠️ 如实登记：{@code 09-test-plan} §八 第 1 条已写明「真实短信能发出去吗」<strong>未验证</strong>。
 */
@Component
class SmsChannelTransport implements ChannelTransport {

    @Override
    public NotificationChannel channel() {
        return NotificationChannel.SMS;
    }

    @Override
    public DeliveryResult send(
            RenderedMessage message, ProviderConfig config, ProviderSecret secret) {
        return DeliveryResult.unavailable(
                "短信供应商尚未接入（00-scope D2：第一阶段只留端口，无真实凭据）");
    }
}
