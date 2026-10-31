package com.nexora.notification.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.notification.api.NotificationRequest;
import com.nexora.notification.domain.NotificationErrorCode;
import com.nexora.notification.domain.event.NotificationCreatedEvent;
import com.nexora.notification.domain.model.Notification;
import com.nexora.notification.domain.model.NotificationChannel;
import com.nexora.notification.domain.model.NotificationDelivery;
import com.nexora.notification.domain.model.NotificationPreference;
import com.nexora.notification.domain.model.NotificationProvider;
import com.nexora.notification.domain.model.NotificationTemplate;
import com.nexora.notification.domain.model.NotificationWorkflow;
import com.nexora.notification.domain.model.TemplateCode;
import com.nexora.notification.domain.repository.NotificationDeliveryRepository;
import com.nexora.notification.domain.repository.NotificationPreferenceRepository;
import com.nexora.notification.domain.repository.NotificationProviderRepository;
import com.nexora.notification.domain.repository.NotificationRepository;
import com.nexora.notification.domain.repository.NotificationTemplateRepository;
import com.nexora.notification.domain.repository.NotificationWorkflowRepository;
import com.nexora.notification.domain.service.ChannelPreferencePolicy;
import com.nexora.notification.domain.service.TemplateRenderer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 一次通知的完整编排（{@code 01-module-design} D102 的第 ①②③ 步）。
 *
 * <pre>
 * ① 落 notification 行（PENDING）—— 由 {@link #send} 做
 * ② 按工作流选模板 + 按偏好过滤渠道     —— 由 {@link #send} 做
 * ③ 每个渠道落一行 notification_delivery（PENDING）
 * ④ 定时任务取 PENDING 的投递 → 标 SENDING → 调 provider.send(...)   ← **不在本类**
 * ⑤ 定时任务按结果改状态 + 重算通知状态                              ← **不在本类**
 * </pre>
 *
 * <h2>⚠️⚠️ 本类<u>不</u>同步投递（{@code 01} D102）</h2>
 * <p>同步发会把调用方的<strong>事务</strong>拉长（一次 SMTP 超时会把业务事务拖到超时），
 * 而且失败后<strong>没有「重试」的位置</strong>。
 * ⚠️ <strong>代价</strong>：投递有延迟（最坏 = 扫描间隔）—— <strong>这是刻意的</strong>。
 *
 * <h2>⚠️⚠️ 顺序：<u>先全部校验，再写库</u></h2>
 * <p>模板不存在、变量缺失、渠道没配 Provider —— 这三类都<strong>在读阶段</strong>就能发现。
 * 把它们放在「插入通知行」<strong>之前</strong>，就不会留下
 * <strong>「通知落了库、但一个投递行都没有」</strong>的半成品
 * （那种行会永远停在 {@code PENDING}，而<strong>看起来是正常的</strong>）。
 *
 * <h2>⚠️ 本类不做权限判定</h2>
 * <p>权限由<strong>拦截器</strong>在进入控制器之前判定（{@code 04} §一）。
 * 本类只做业务编排 —— 在服务里再判一次会形成<strong>第二份</strong>权限实现。
 */
@Service
public class NotificationDispatchService {

    /**
     * 被偏好拦掉的投递行，其 {@code suppressed_reason} 的取值（O-50）。
     *
     * <p>⚠️ 词表本身定义在领域层（{@link NotificationDelivery#SUPPRESS_REASON_PREFERENCE_OFF}）——
     * 这里只是<strong>转发</strong>一个更好找的名字，避免调用方为了一个字符串 import 两个类。
     */
    public static final String SUPPRESS_REASON_PREFERENCE_OFF =
            NotificationDelivery.SUPPRESS_REASON_PREFERENCE_OFF;

    private final NotificationTemplateRepository templateRepository;
    private final NotificationWorkflowRepository workflowRepository;
    private final NotificationProviderRepository providerRepository;
    private final NotificationPreferenceRepository preferenceRepository;
    private final NotificationRepository notificationRepository;
    private final NotificationDeliveryRepository deliveryRepository;
    private final NotificationWriteSupport writeSupport;

    /**
     * 构造。
     *
     * @param templateRepository   模板仓储
     * @param workflowRepository   工作流仓储
     * @param providerRepository   Provider 仓储
     * @param preferenceRepository 偏好仓储
     * @param notificationRepository 通知仓储
     * @param deliveryRepository   投递仓储
     * @param writeSupport         写支持（审计 / 事件）
     */
    public NotificationDispatchService(
            NotificationTemplateRepository templateRepository,
            NotificationWorkflowRepository workflowRepository,
            NotificationProviderRepository providerRepository,
            NotificationPreferenceRepository preferenceRepository,
            NotificationRepository notificationRepository,
            NotificationDeliveryRepository deliveryRepository,
            NotificationWriteSupport writeSupport) {
        this.templateRepository = templateRepository;
        this.workflowRepository = workflowRepository;
        this.providerRepository = providerRepository;
        this.preferenceRepository = preferenceRepository;
        this.notificationRepository = notificationRepository;
        this.deliveryRepository = deliveryRepository;
        this.writeSupport = writeSupport;
    }

    /**
     * 接收一条通知：渲染 → 过滤渠道 → 落通知与投递行 → 发事件。
     *
     * @param tenantId 租户标识
     * @param operator 操作人（写进 {@code created_by}；⚠️ <strong>不是</strong>收件人）
     * @param request  请求
     * @return 通知
     * @throws NexoraException 模板不存在（404）／模板停用（409）／变量缺失（400）／
     *                         正文超长（400）／渠道非法（400）／渠道没配 Provider（409）／
     *                         工作流不唯一（409）
     */
    @Transactional
    public Notification send(long tenantId, String operator, NotificationRequest request) {
        Instant now = Instant.now();
        TemplateCode code = new TemplateCode(request.templateCode());

        // ── ① 模板（读阶段，失败时不留下任何数据）──────────────────────
        NotificationTemplate template =
                templateRepository
                        .findByCode(tenantId, code)
                        .orElseThrow(
                                () ->
                                        new NexoraException(
                                                NotificationErrorCode.NOTIFICATION_TEMPLATE_NOT_FOUND,
                                                "模板不存在：" + code.value()));
        template.requireEnabled();

        // ── ② 渲染（标题与正文都要渲染）───────────────────────────────
        TemplateRenderer.Rendered renderedBody =
                TemplateRenderer.render(template.body(), request.variables());
        if (!renderedBody.complete()) {
            // ⚠️ 渲染器**不报错**（未声明的占位符原样保留），而这里**必须**拦住 ——
            //    否则用户会收到带占位符的残句（02 §2.4 第 4 条）
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_VARIABLE_MISSING,
                    "模板变量缺失：" + renderedBody.missingSummary());
        }
        String title = TemplateRenderer.render(template.title(), request.variables()).text();

        // ── ③ 候选渠道（显式给的 或 工作流配的）───────────────────────
        List<NotificationChannel> candidates = resolveCandidates(tenantId, code, request);

        // ── ④ 用户偏好过滤（⚠️「没有行 = 默认开启」）──────────────────
        List<NotificationPreference> preferences =
                preferenceRepository.listByUser(tenantId, request.recipientUserId());
        List<NotificationChannel> allowed =
                ChannelPreferencePolicy.allowedChannels(preferences, candidates, code.preferenceCategory());
        // ⚠️ O-50：被拦的渠道**也要留一行**（SUPPRESSED）。
        //    只留「没被拦的」会让「用户说没收到」在数据里查不到原因 ——
        //    而投递日志的全部用途就是回答这个。
        List<NotificationChannel> suppressed =
                candidates.stream().filter(channel -> !allowed.contains(channel)).toList();
        int suppressedCount = suppressed.size();

        // ── ⑤ 每个渠道的 Provider（**必须在插入之前**校验完）──────────
        List<ProviderChoice> choices = new ArrayList<>(allowed.size());
        for (NotificationChannel channel : allowed) {
            choices.add(new ProviderChoice(channel, resolveProviderCode(tenantId, channel)));
        }

        // ── ⑥ 落通知 ─────────────────────────────────────────────────
        Notification notification =
                new Notification(
                        tenantId, request.recipientUserId(), code, title, renderedBody.text(),
                        operator, now);
        notification = notificationRepository.insert(notification);

        // ── ⑦ 落投递行（**每个候选渠道**一行）────────────────────────
        //    ⚠️ 未拦的 → PENDING（等定时任务）；
        //    ⚠️ 被拦的 → SUPPRESSED（**从不尝试**，见 DeliveryStatus 的三候选对比）
        List<NotificationDelivery> created = new ArrayList<>(candidates.size());
        for (ProviderChoice choice : choices) {
            created.add(
                    deliveryRepository.insert(
                            new NotificationDelivery(
                                    tenantId,
                                    notification.id(),
                                    choice.channel(),
                                    choice.providerCode(),
                                    NotificationDelivery.DEFAULT_MAX_ATTEMPTS,
                                    now)));
        }
        for (NotificationChannel channel : suppressed) {
            created.add(
                    deliveryRepository.insert(
                            NotificationDelivery.suppressed(
                                    tenantId,
                                    notification.id(),
                                    channel,
                                    SUPPRESS_REASON_PREFERENCE_OFF,
                                    now)));
        }

        // ── ⑧ 重算状态与 suppressedCount ──────────────────────────────
        // ⚠️ **必须在这里调**，否则 `suppressedCount` 永远写不进去 ——
        //    而「部分被拦」正是那个字段要回答的场景（02 §3.4：
        //    「你关掉了邮件，所以只发了站内信」）。
        // ⚠️ 此时投递行都还是 PENDING（或 SUPPRESSED），因此目标状态仍是 PENDING —— **不会推动状态**。
        // ⚠️ 全部渠道被拦掉时**只有 SUPPRESSED 行**，而它们不参与状态判定 →
        //    目标仍是 DELIVERED（「本模块处理完毕」）。⚠️ 若不剔除它们，
        //    `delivered == 0` 会让通知变成 FAILED —— 用户什么也没做错却看到「投递失败」。
        boolean terminal = notification.recomputeStatus(created, suppressedCount);
        // ⚠️ 只在**真的变了**的时候才 UPDATE：状态到终态、或有被拦的渠道。
        //    否则这次写入没有任何语义变化（updated_at 不该被无意义地刷新）。
        if (terminal || suppressedCount > 0) {
            notification = update(notification);
        }

        // ── ⑨ 审计 + 事件 ────────────────────────────────────────────
        // ⚠️ 审计里**只记模板码与渠道**，不记正文、不记收件人邮箱/手机号
        writeSupport.audit(
                notification.id(),
                NotificationWriteSupport.ACTION_SEND,
                false,
                "templateCode=" + code.value() + "; channels=" + channelsOf(choices)
                        + "; suppressed=" + suppressedCount);
        writeSupport.publish(
                List.of(
                        NotificationCreatedEvent.of(
                                tenantId,
                                notification.id(),
                                notification.recipientUserId(),
                                code.value(),
                                notification.createdAt())));

        return notification;
    }

    /**
     * 解析候选渠道。
     *
     * @param tenantId 租户
     * @param code     模板码
     * @param request  请求
     * @return 候选渠道（**去重**，保持请求里的顺序）
     */
    private List<NotificationChannel> resolveCandidates(
            long tenantId, TemplateCode code, NotificationRequest request) {
        if (request.hasExplicitChannels()) {
            // ⚠️ 去重：重复的渠道会让**同一条通知被发两次**（两条投递行、各自独立重试）。
            //    领域层也会拒（NotificationWorkflow），但这里是从**请求**进来的，先挡住。
            return request.channels().stream()
                    .map(NotificationChannel::parse)
                    .distinct()
                    .toList();
        }
        return workflowChannels(tenantId, code);
    }

    /**
     * 从工作流取渠道（{@code channels} 省略时的路径）。
     *
     * <h2>⚠️⚠️ 一处契约缺口，本模块取的读法</h2>
     * <p>{@code 04} §3.2 说「省略时按 {@code notification_workflow} 的配置」，
     * 但<strong>没说按什么键查</strong> —— 请求里是 {@code templateCode}，
     * 而工作流的唯一键是 {@code eventCode}。
     *
     * <p>本实现按 <strong>{@code template_code} 反查</strong>，并要求<strong>恰好一条</strong>：
     * <ul>
     *   <li>0 条 → 409（没有配工作流，调用方应当显式给 {@code channels}）；</li>
     *   <li>&gt; 1 条 → 409（<strong>不唯一</strong>，调用方应当显式给 {@code channels}）。</li>
     * </ul>
     * ⚠️ <strong>不猜</strong>：返回 {@code Optional} 会把「有多条」变成「随机取一条」，
     * 而那时<strong>发出去的渠道取决于数据库返回顺序</strong>。
     *
     * @param tenantId 租户
     * @param code     模板码
     * @return 工作流配的渠道
     * @throws NexoraException 没有工作流，或工作流不唯一，或工作流已停用
     */
    private List<NotificationChannel> workflowChannels(long tenantId, TemplateCode code) {
        List<NotificationWorkflow> workflows = workflowRepository.listByTemplateCode(tenantId, code);
        if (workflows.isEmpty()) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_PROVIDER_NOT_CONFIGURED,
                    "模板 " + code.value() + " 没有对应的工作流，请显式指定 channels");
        }
        if (workflows.size() > 1) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_PROVIDER_NOT_CONFIGURED,
                    "模板 " + code.value() + " 对应 " + workflows.size()
                            + " 条工作流（不唯一），请显式指定 channels");
        }
        NotificationWorkflow workflow = workflows.get(0);
        workflow.requireEnabled();
        return workflow.channels();
    }

    /**
     * 解析某个渠道要用的 Provider 编码。
     *
     * @param tenantId 租户
     * @param channel  渠道
     * @return Provider 编码；{@code IN_APP} 返回 {@code null}
     * @throws NexoraException 该渠道没有可用的 Provider
     */
    private String resolveProviderCode(long tenantId, NotificationChannel channel) {
        if (!channel.requiresProvider()) {
            // ⚠️ IN_APP 读写本模块自己的库，不经过任何 Provider
            return null;
        }
        return providerRepository
                .findUsableByChannel(tenantId, channel)
                .map(NotificationProvider::code)
                .orElseThrow(
                        () ->
                                new NexoraException(
                                        NotificationErrorCode.NOTIFICATION_PROVIDER_NOT_CONFIGURED,
                                        channel + " 渠道没有可用的 Provider（启用且已配 credentialRef）"));
    }

    /**
     * 乐观锁更新（冲突时抛 409）。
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
     * 渠道清单的字符串（供审计）。
     *
     * @param choices 渠道选择
     * @return 如 {@code [IN_APP, EMAIL]}
     */
    private static String channelsOf(List<ProviderChoice> choices) {
        return choices.stream().map(choice -> choice.channel().name()).toList().toString();
    }

    /**
     * 一个渠道与它要用的 Provider。
     *
     * @param channel      渠道
     * @param providerCode Provider 编码（{@code IN_APP} 为 {@code null}）
     */
    private record ProviderChoice(NotificationChannel channel, String providerCode) {
    }
}
