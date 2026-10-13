package com.nexora.cicd.adapter.input.web;

import com.nexora.cicd.adapter.input.web.dto.WebhookResponse;
import com.nexora.cicd.application.TriggerService;
import com.nexora.core.common.response.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Webhook 端点（{@code 04} §2.4 的端点 17 —— **平台唯一的无会话路径**）。
 *
 * <h2>⚠️⚠️ 无会话 = token 即鉴权（且是白名单里唯一的模块端点）</h2>
 * <ul>
 *   <li>无 {@code @RequiresPermission}（外部系统没有平台身份）；
 *       登录拦截器按 {@code IamWebConfiguration.PUBLIC_ENDPOINTS} 的
 *       {@code /api/v1/ci/webhooks/*}{@code /*} 放行——**鉴权完全在服务层**
 *       （SHA-256 哈希点查；失败 401 不带更多信息）；</li>
 *   <li>⚠️ **不用 {@code TenantContext}**（无会话、无租户头）——租户来自
 *       token 定位到的仓库（服务层负责）；</li>
 *   <li>⚠️ **恒 202**：命中 = {@code triggered:true + runIds}；未命中（无匹配 /
 *       仓库停用 / 闸门被拒）**统一 {@code triggered:false}**——不解释原因
 *       （防「用 webhook 探测配置」）；</li>
 *   <li>事件头按 provider 选：{@code gitea→X-Gitea-Event} / {@code gitlab→X-Gitlab-Event} /
 *       {@code github→X-GitHub-Event}；body 只读 {@code ref} 字段。</li>
 * </ul>
 */
@Tag(name = "CI/CD Webhook", description = "外部 Git 事件触发（token 鉴权——无会话）")
@RestController
@RequestMapping("/api/v1/ci/webhooks")
public class CiWebhookController {

    private final TriggerService triggerService;

    /**
     * 构造。
     *
     * @param triggerService 触发服务（webhook 分支）
     */
    public CiWebhookController(TriggerService triggerService) {
        this.triggerService = triggerService;
    }

    /**
     * 接收一次 webhook 事件（**恒 202**）。
     *
     * @param provider   提供商路径段（gitea / gitlab / github——大小写不敏感）
     * @param token      明文 token（与库中哈希比对）
     * @param giteaEvent  Gitea 事件头（可空）
     * @param gitlabEvent GitLab 事件头（可空）
     * @param githubEvent GitHub 事件头（可空）
     * @param body       原始 body（可空——只读 ref 字段）
     * @return 恒 202：{@code {triggered, runIds}}
     */
    @PostMapping("/{provider}/{token}")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "外部 webhook 触发（⚠️ 无会话：token 即鉴权；恒 202）")
    public Result<WebhookResponse> handle(
            @PathVariable String provider,
            @PathVariable String token,
            @RequestHeader(value = "X-Gitea-Event", required = false) String giteaEvent,
            @RequestHeader(value = "X-Gitlab-Event", required = false) String gitlabEvent,
            @RequestHeader(value = "X-GitHub-Event", required = false) String githubEvent,
            @RequestBody(required = false) String body) {
        String eventName = selectEvent(provider, giteaEvent, gitlabEvent, githubEvent);
        return Result.success(WebhookResponse.from(
                triggerService.handleWebhook(provider, token, eventName, body, Instant.now())));
    }

    /** 按 provider 选事件头（不认识的 provider → 事件名缺失 → 不匹配——fail-closed）。 */
    private static String selectEvent(
            String provider, String giteaEvent, String gitlabEvent, String githubEvent) {
        String normalized = provider == null ? "" : provider.toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "gitea" -> giteaEvent;
            case "gitlab" -> gitlabEvent;
            case "github" -> githubEvent;
            default -> null;
        };
    }
}
