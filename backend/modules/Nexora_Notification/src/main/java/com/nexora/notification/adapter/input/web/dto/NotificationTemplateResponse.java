package com.nexora.notification.adapter.input.web.dto;

import com.nexora.notification.domain.model.NotificationTemplate;
import com.nexora.notification.domain.service.TemplateRenderer;
import java.time.Instant;
import java.util.List;

/**
 * 模板视图（{@code 04-api-contract} §3.4）。
 *
 * <h2>⚠️ {@code variables} 是<u>服务端算出来的</u>，不是让前端解析 body</h2>
 * <p>占位符的规则（{@code ${name}}）只能有<strong>一份实现</strong> ——
 * 让前端自己正则匹配，会在后端放宽/收紧规则时<strong>不会跟着改</strong>，
 * 而症状是「界面提示的变量与实际能用的不一致」，<strong>不报错</strong>。
 *
 * @param id        模板标识
 * @param code      模板码
 * @param title     标题
 * @param body      正文
 * @param variables ⚠️ 本模板声明的变量名（由 {@link TemplateRenderer#declaredVariables} 算出）
 * @param enabled   是否启用
 * @param version   乐观锁版本
 * @param createdAt 创建时刻
 * @param updatedAt 更新时刻
 */
public record NotificationTemplateResponse(
        long id,
        String code,
        String title,
        String body,
        List<String> variables,
        boolean enabled,
        long version,
        Instant createdAt,
        Instant updatedAt) {

    /**
     * 由聚合构造。
     *
     * @param template 模板
     * @return 视图
     */
    public static NotificationTemplateResponse from(NotificationTemplate template) {
        return new NotificationTemplateResponse(
                template.id(),
                template.code().value(),
                template.title(),
                template.body(),
                List.copyOf(TemplateRenderer.declaredVariables(template.body())),
                template.enabled(),
                template.version(),
                template.createdAt(),
                template.updatedAt());
    }
}
