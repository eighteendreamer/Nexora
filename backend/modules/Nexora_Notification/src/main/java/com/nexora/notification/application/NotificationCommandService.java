package com.nexora.notification.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.tenant.TenantContext;
import com.nexora.notification.application.command.CreateTemplateCommand;
import com.nexora.notification.application.command.ReplacePreferencesCommand;
import com.nexora.notification.application.command.SaveProviderCommand;
import com.nexora.notification.application.command.UpdateTemplateCommand;
import com.nexora.notification.application.command.UpsertWorkflowCommand;
import com.nexora.notification.domain.NotificationErrorCode;
import com.nexora.notification.domain.model.Notification;
import com.nexora.notification.domain.model.NotificationChannel;
import com.nexora.notification.domain.model.NotificationPreference;
import com.nexora.notification.domain.model.NotificationProvider;
import com.nexora.notification.domain.model.NotificationTemplate;
import com.nexora.notification.domain.model.NotificationWorkflow;
import com.nexora.notification.domain.model.PreferenceCategory;
import com.nexora.notification.domain.model.ProviderConfig;
import com.nexora.notification.domain.repository.NotificationPreferenceRepository;
import com.nexora.notification.domain.repository.NotificationProviderRepository;
import com.nexora.notification.domain.repository.NotificationRepository;
import com.nexora.notification.domain.repository.NotificationTemplateRepository;
import com.nexora.notification.domain.repository.NotificationWorkflowRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 写用例（{@code 04-api-contract} 端点 3/4/8/9/11/13/14/16）。
 *
 * <h2>⚠️⚠️ 配置变更<u>只进审计，不发事件</u>（{@code 06-event-contract} §五 第 4 条）</h2>
 * <p>模板 / 工作流 / Provider / 偏好都是<strong>配置</strong> ——
 * 发事件会让订阅方要为「配置变了」设计响应，<strong>而没有哪个订阅方需要</strong>。
 * ⚠️ 审计回答的是「谁改的、什么时候改的」，那才是配置变更的正确载体。
 *
 * <h2>⚠️ 收件箱的两个写操作在这里（而不是查询服务里）</h2>
 * <p>「标记已读」是<strong>写</strong>（{@code 04} §2.1 用 {@code POST} 而不是 {@code PATCH}
 * 就是因为它是一个<strong>动作</strong>）—— 放进查询服务会让「读服务写数据」成为惯例。
 *
 * <h2>⚠️ Provider 的两个写操作是<u>高危</u></h2>
 * <p>改 Provider 等于<strong>改投递目标</strong>：把 SMTP 指向攻击者的服务器，
 * 就能收到本平台发出的<strong>所有邮件</strong>。因此必须走二次确认
 * （{@link CommandSupport#requireConfirmed}），并记 {@code highRisk = true} 的审计。
 */
@Service
public class NotificationCommandService {

    private final NotificationRepository notificationRepository;
    private final NotificationTemplateRepository templateRepository;
    private final NotificationWorkflowRepository workflowRepository;
    private final NotificationProviderRepository providerRepository;
    private final NotificationPreferenceRepository preferenceRepository;
    private final NotificationAccessGuard guard;
    private final NotificationWriteSupport writeSupport;

    /** 凭据加解密（O-49；主密钥缺失时 fail-closed）。 */
    private final ProviderSecretCodec secretCodec;

    /**
     * 构造。
     *
     * @param notificationRepository 通知仓储
     * @param templateRepository     模板仓储
     * @param workflowRepository     工作流仓储
     * @param providerRepository     Provider 仓储
     * @param preferenceRepository   偏好仓储
     * @param guard                  上下文守卫
     * @param writeSupport           写支持（审计 / 乐观锁）
     */
    public NotificationCommandService(
            NotificationRepository notificationRepository,
            NotificationTemplateRepository templateRepository,
            NotificationWorkflowRepository workflowRepository,
            NotificationProviderRepository providerRepository,
            NotificationPreferenceRepository preferenceRepository,
            NotificationAccessGuard guard,
            NotificationWriteSupport writeSupport,
            ProviderSecretCodec secretCodec) {
        this.notificationRepository = notificationRepository;
        this.templateRepository = templateRepository;
        this.workflowRepository = workflowRepository;
        this.providerRepository = providerRepository;
        this.preferenceRepository = preferenceRepository;
        this.guard = guard;
        this.writeSupport = writeSupport;
        this.secretCodec = secretCodec;
    }

    // ── 收件箱（**自己的**，无权限点）──────────────────────────────

    /**
     * 标记一条通知已读（<strong>幂等</strong>）。
     *
     * <p>⚠️ 重复标记<strong>不报错</strong> —— 界面上的「点一下」可能因网络重试到达两次。
     *
     * @param id 通知标识
     * @throws NexoraException 不存在或不属于自己（404）／未登录（401）
     */
    @Transactional
    public void markRead(long id) {
        long tenantId = guard.tenantId();
        long userId = guard.requireUserId();
        Notification notification =
                notificationRepository
                        .findByIdForRecipient(tenantId, userId, id)
                        .orElseThrow(
                                () ->
                                        new NexoraException(
                                                NotificationErrorCode.NOTIFICATION_NOT_FOUND,
                                                "通知不存在：" + id));

        if (!notification.markRead(guard.operator(), Instant.now())) {
            // ⚠️ 已经是已读 → 幂等返回，**不写库、不审计**
            //    （审计里记一条「他点了第二次已读」没有意义）
            return;
        }
        update(notification);
    }

    /**
     * 全部标记已读（<strong>只影响自己</strong>）。
     *
     * @return 影响的行数
     * @throws NexoraException 未登录（401）
     */
    @Transactional
    public int markAllRead() {
        return notificationRepository.markAllRead(
                guard.tenantId(), guard.requireUserId(), guard.operator(), Instant.now());
    }

    // ── 模板 ─────────────────────────────────────────────────────

    /**
     * 新建模板。
     *
     * @param command 命令
     * @return 模板
     * @throws NexoraException 模板码重复（409）
     */
    @Transactional
    public NotificationTemplate createTemplate(CreateTemplateCommand command) {
        long tenantId = TenantContext.requireBusinessId(guard.tenantId());
        // ⚠️ 码在租户内唯一（uk_notification_template_code）——
        //    先查一次是为了给出**可读的 409**，而不是一个库层唯一键冲突
        if (templateRepository.findByCode(tenantId, command.code()).isPresent()) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_TEMPLATE_CODE_DUPLICATE,
                    "模板码已存在：" + command.code().value());
        }
        String operator = guard.operator();
        NotificationTemplate template =
                templateRepository.insert(
                        new NotificationTemplate(
                                tenantId, command.code(), command.title(), command.body(), operator,
                                Instant.now()));
        writeSupport.audit(
                template.id(),
                NotificationWriteSupport.ACTION_TEMPLATE_CHANGE,
                false,
                "create code=" + template.code().value());
        return template;
    }

    /**
     * 更新模板（标题与正文；⚠️ <strong>不能改模板码</strong>）。
     *
     * @param id      模板标识
     * @param command 命令
     * @return 模板
     * @throws NexoraException 不存在（404）／版本缺失（400）／版本冲突（409）
     */
    @Transactional
    public NotificationTemplate updateTemplate(long id, UpdateTemplateCommand command) {
        long tenantId = guard.tenantId();
        NotificationTemplate template =
                templateRepository
                        .findById(tenantId, id)
                        .orElseThrow(
                                () ->
                                        new NexoraException(
                                                NotificationErrorCode.NOTIFICATION_TEMPLATE_NOT_FOUND,
                                                "模板不存在：" + id));
        writeSupport.requireVersion(command.version(), template.version());

        template.update(command.title(), command.body(), guard.operator(), Instant.now());
        NotificationCommandMapping.applyEnabled(command.enabled(), template, guard.operator());
        NotificationTemplate saved = update(template);
        writeSupport.audit(
                saved.id(),
                NotificationWriteSupport.ACTION_TEMPLATE_CHANGE,
                false,
                "update code=" + saved.code().value());
        return saved;
    }

    // ── 工作流 ───────────────────────────────────────────────────

    /**
     * 新建或更新工作流（{@code PUT}，<strong>按事件码 upsert</strong>）。
     *
     * @param command 命令
     * @return 工作流
     * @throws NexoraException 渠道为空/重复（400）／版本缺失（400）／版本冲突（409）
     */
    @Transactional
    public NotificationWorkflow upsertWorkflow(UpsertWorkflowCommand command) {
        long tenantId = TenantContext.requireBusinessId(guard.tenantId());
        String operator = guard.operator();
        Instant now = Instant.now();
        // ⚠️ 渠道名 → 枚举；重复会被 NotificationWorkflow 拒绝（重复 = 同一条通知发两次）
        List<NotificationChannel> channels =
                command.channels() == null
                        ? List.of()
                        : command.channels().stream().map(NotificationChannel::parse).toList();

        var existing = workflowRepository.findByEventCode(tenantId, command.eventCode());
        NotificationWorkflow saved;
        String action;
        if (existing.isEmpty()) {
            // ⚠️ 新建时**不该**带 version —— 带了说明调用方以为它在改一条已存在的记录
            if (command.version() != null) {
                throw new NexoraException(
                        NotificationErrorCode.NOTIFICATION_CONTENT_INVALID,
                        "工作流不存在，无法按版本更新（新建时不要传 version）");
            }
            saved =
                    workflowRepository.insert(
                            new NotificationWorkflow(
                                    tenantId, command.eventCode(), command.templateCode(), channels,
                                    operator, now));
            action = "create";
        } else {
            NotificationWorkflow workflow = existing.get();
            writeSupport.requireVersion(command.version(), workflow.version());
            workflow.update(command.templateCode(), channels, operator, now);
            saved = update(workflow);
            action = "update";
        }
        // ⚠️⚠️ **收件人必须能从这里配**（2026-10-22 实测的缺口）：
        //    领域层早就有了 `updateRecipients`，但**没有任何调用方** ——
        //    API 的请求体里也没有这个字段。于是工作流建出来永远是「启用但没配收件人」，
        //    而 `sendByEvent` 对这种情况是**明确拒绝**的（`recipientsMissing`）→
        //    M12 告警 / M14 CI 失败 / M15 发布失败的通知**全部发不出去**，且不报错。
        //    ⚠️ `null` = 不改（PATCH 语义）；空列表 = 清空。
        if (command.recipientUserIds() != null) {
            saved.updateRecipients(command.recipientUserIds(), operator, now);
            saved = update(saved);
        }
        // ⚠️ enabled 只在**更新**时生效 —— 新建的工作流恒为启用
        //    （与 Provider 同一条约定：新建时忽略 enabled）
        if ("update".equals(action) && command.enabled() != null) {
            NotificationCommandMapping.applyEnabled(command.enabled(), saved, operator);
            saved = update(saved);
        }
        writeSupport.audit(
                saved.id(),
                NotificationWriteSupport.ACTION_WORKFLOW_CHANGE,
                false,
                action + " eventCode=" + saved.eventCode().value() + "; channels=" + saved.channels()
                        + "; enabled=" + saved.enabled());
        return saved;
    }

    // ── Provider（⚠️ 高危）────────────────────────────────────────

    /**
     * 新建 Provider（⚠️ <strong>高危，需二次确认</strong>）。
     *
     * @param command 命令
     * @return Provider
     * @throws NexoraException 缺二次确认（428）／渠道为 {@code IN_APP}（400）／
     *                         Webhook 缺合法目标（400）
     */
    @Transactional
    public NotificationProvider createProvider(SaveProviderCommand command) {
        // ⚠️ 二次确认：改 Provider 等于**改投递目标**
        CommandSupport.requireConfirmed(command.confirmed(), "配置 Provider（等于改投递目标）");
        long tenantId = TenantContext.requireBusinessId(guard.tenantId());
        NotificationProvider provider =
                providerRepository.insert(
                        new NotificationProvider(
                                tenantId,
                                command.channel(),
                                command.code(),
                                NotificationCommandMapping.toConfig(command),
                                guard.operator(),
                                Instant.now()));
        applySecret(tenantId, provider, command.secret());
        writeSupport.audit(
                provider.id(),
                NotificationWriteSupport.ACTION_PROVIDER_CHANGE,
                true,
                "create channel=" + provider.channel() + "; code=" + provider.code());
        return provider;
    }

    /**
     * 更新 Provider（⚠️ <strong>高危，需二次确认</strong>）。
     *
     * @param id      Provider 标识
     * @param command 命令
     * @return Provider
     * @throws NexoraException 缺二次确认（428）／不存在（404）／版本缺失（400）／版本冲突（409）
     */
    @Transactional
    public NotificationProvider updateProvider(long id, SaveProviderCommand command) {
        CommandSupport.requireConfirmed(command.confirmed(), "配置 Provider（等于改投递目标）");
        long tenantId = guard.tenantId();
        NotificationProvider provider =
                providerRepository
                        .findById(tenantId, id)
                        .orElseThrow(
                                () ->
                                        new NexoraException(
                                                NotificationErrorCode.NOTIFICATION_PROVIDER_NOT_FOUND,
                                                "Provider 不存在：" + id));
        writeSupport.requireVersion(command.version(), provider.version());

        // ⚠️⚠️ `credentialRef` 为 null = **不改**（不是「清空」）——
        //    因为**响应里不回显它**（`04` §3.3：只回显 `hasCredentialRef`），
        //    所以调用方**根本拿不到它的值**、也就**构造不出**一个「把它带上」的 PATCH。
        //    ⚠️ 若实现成「缺失 = 清空」，那么「编辑一次 Provider 的描述」就会
        //    **静默地清掉凭据引用** → 该 Provider 立刻变成「不可用」（`findUsableByChannel`
        //    要求 `credential_ref IS NOT NULL`）→ 投递开始失败，而**没有人改过凭据**。
        provider.update(NotificationCommandMapping.toConfigKeepingCredential(command, provider), guard.operator(), Instant.now());
        NotificationCommandMapping.applyEnabled(command.enabled(), provider, guard.operator());
        NotificationProvider saved = update(provider);
        // ⚠️ 凭据单独写：不推进配置的乐观锁版本（换口令与改配置是两件事），
        //    也避免「配置没变、口令变了」被版本冲突挡掉
        applySecret(tenantId, saved, command.secret());
        writeSupport.audit(
                saved.id(),
                NotificationWriteSupport.ACTION_PROVIDER_CHANGE,
                true,
                "update channel=" + saved.channel() + "; code=" + saved.code());
        return saved;
    }

    /**
     * 写入 / 清空凭据（{@code null} = 不改，空串 = 清空）。
     *
     * <p>⚠️⚠️ 明文<strong>只在这一次调用里存在</strong>：加密后立即丢弃，
     * 不进日志、不进审计（审计只记「换过凭据」，不记内容）。
     *
     * @param tenantId 租户
     * @param provider Provider（其 {@code hasSecret} 会被就地更新）
     * @param secret   明文口令；{@code null} = 不改
     */
    private void applySecret(long tenantId, NotificationProvider provider, String secret) {
        if (secret == null) {
            // ⚠️ 「没带」= 不改（不是清空）。理由与 credentialRef 完全相同：
            //    响应不回显凭据 ⇒ 调用方构造不出「把它带上」的 PATCH ⇒
            //    若把缺失当清空，「改个端口」就会静默清掉口令，投递开始失败。
            return;
        }
        String ciphertext = secret.isBlank() ? null : secretCodec.encrypt(secret);
        providerRepository.updateSecret(tenantId, provider.id(), ciphertext);
        provider.markSecret(ciphertext != null);
    }

    // ── 偏好（**自己的**）────────────────────────────────────────

    /**
     * 整体替换自己的偏好（{@code PUT}）。
     *
     * <p>⚠️ <strong>不在列表里的组合 = 默认开启</strong>（不是关闭）——
     * 因此「取消勾选」必须由前端**显式**发出 {@code enabled = false}。
     * ⚠️ 仓储会<strong>先删后插</strong>，否则「取消勾选」会<strong>静默失效</strong>。
     *
     * @param command 命令
     * @return 写入的行数
     * @throws NexoraException 渠道或分类非法（400）／未登录（401）
     */
    @Transactional
    public int replacePreferences(ReplacePreferencesCommand command) {
        long tenantId = TenantContext.requireBusinessId(guard.tenantId());
        long userId = guard.requireUserId();
        String operator = guard.operator();
        Instant now = Instant.now();

        List<NotificationPreference> preferences = new ArrayList<>();
        for (ReplacePreferencesCommand.Item item : command.items()) {
            preferences.add(
                    new NotificationPreference(
                            tenantId,
                            userId,
                            NotificationChannel.parse(item.channel()),
                            new PreferenceCategory(item.category()),
                            Boolean.TRUE.equals(item.enabled()),
                            operator,
                            now));
        }

        int rows = preferenceRepository.replaceAll(tenantId, userId, preferences);
        // ⚠️ 审计里**只记条数**，不记「关了哪些渠道」——
        //    后者是用户自己的隐私，而审计的读者是管理员
        writeSupport.audit(
                userId, NotificationWriteSupport.ACTION_PREFERENCE_CHANGE, false,
                "replace items=" + rows);
        return rows;
    }

    // ── 私有 ─────────────────────────────────────────────────────

    /**
     * 乐观锁更新通知（冲突时抛 409）。
     *
     * @param notification 带当前版本的通知
     * @return 更新后的通知
     */
    private Notification update(Notification notification) {
        return notificationRepository
                .updateWithVersion(notification)
                .orElseThrow(() -> writeSupport.concurrent(notification.version()));
    }

    /**
     * 乐观锁更新模板（冲突时抛 409）。
     *
     * @param template 带当前版本的模板
     * @return 更新后的模板
     */
    private NotificationTemplate update(NotificationTemplate template) {
        return templateRepository
                .updateWithVersion(template)
                .orElseThrow(() -> writeSupport.concurrent(template.version()));
    }

    /**
     * 乐观锁更新工作流（冲突时抛 409）。
     *
     * @param workflow 带当前版本的工作流
     * @return 更新后的工作流
     */
    private NotificationWorkflow update(NotificationWorkflow workflow) {
        return workflowRepository
                .updateWithVersion(workflow)
                .orElseThrow(() -> writeSupport.concurrent(workflow.version()));
    }

    /**
     * 乐观锁更新 Provider（冲突时抛 409）。
     *
     * @param provider 带当前版本的 Provider
     * @return 更新后的 Provider
     */
    private NotificationProvider update(NotificationProvider provider) {
        return providerRepository
                .updateWithVersion(provider)
                .orElseThrow(() -> writeSupport.concurrent(provider.version()));
    }
}
