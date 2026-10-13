package com.nexora.cicd.adapter.input.web.dto;

import com.nexora.cicd.application.TriggerService;
import java.util.List;

/**
 * Webhook 响应（{@code 04} §3.4 —— **恒 202**；未命中不解释原因）。
 *
 * @param triggered 是否触发了至少一条 run
 * @param runIds    触发的 run 标识（未命中时为空列表）
 */
public record WebhookResponse(boolean triggered, List<Long> runIds) {

    /**
     * 由视图转换。
     *
     * @param result 结果
     * @return 响应
     */
    public static WebhookResponse from(TriggerService.WebhookResult result) {
        return new WebhookResponse(result.triggered(), result.runIds());
    }
}
