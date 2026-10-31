package com.nexora.notification.application;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.iam.api.IamQueryFacade;
import com.nexora.iam.api.UserSnapshot;
import com.nexora.notification.domain.model.DeliveryOutcome;
import com.nexora.notification.domain.model.Notification;
import com.nexora.notification.domain.model.NotificationChannel;
import com.nexora.notification.domain.model.NotificationDelivery;
import com.nexora.notification.domain.model.NotificationProvider;
import com.nexora.notification.domain.model.ProviderSecret;
import com.nexora.notification.domain.port.DeliveryResult;
import com.nexora.notification.domain.port.NotificationSender;
import com.nexora.notification.domain.port.RenderedMessage;
import com.nexora.notification.domain.repository.NotificationProviderRepository;
import com.nexora.notification.domain.repository.NotificationRepository;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/**
 * 把一条投递行<strong>变成一次真实的出站调用</strong>
 * （{@code 01-module-design} D102 的第 ④ 步里「调 {@code provider.send(...)}」那一半）。
 *
 * <h2>⚠️⚠️ 本类<u>没有</u> {@code @Transactional} —— 这是刻意的</h2>
 * <p>它内部有一次<strong>外部调用</strong>（SMTP / HTTP），而外部调用绝不能落在事务里：
 * <ul>
 *   <li>一次 SMTP 超时会把数据库事务拖到超时；</li>
 *   <li>更严重的是：若它与「标记 {@code SENDING}」在<strong>同一个</strong>事务里，
 *       进程在「已发出、未提交」之间崩溃时，那条 {@code SENDING} 会被<strong>回滚</strong> ——
 *       下一次扫描会<strong>再发一次</strong>（这正是 D103 要避免的重复发送）。</li>
 * </ul>
 * <p>因此调用方（{@code NotificationDispatchJob}）的顺序是
 * <strong>「提交 {@code SENDING} → 调本类 → 提交结果」</strong>三个独立步骤。
 *
 * <h2>⚠️⚠️ 收件人地址在<u>投递那一刻</u>从 IAM 取（{@code 02} §2.2）</h2>
 * <p>投递行里存的是 {@code recipientUserId}，<strong>不是</strong>邮箱/手机号 ——
 * 快照邮箱会让「员工换了邮箱」后历史通知仍指向旧地址（而那可能已属于别人）。
 *
 * <p>⚠️ <strong>代价（刻意）</strong>：IAM 不可用时<strong>投递失败</strong>，
 * 而不是发到一个可能已失效的地址。发错人<strong>不可撤销</strong>（与 D103 同一条判据）。
 *
 * <h2>⚠️ {@code IN_APP} 不经过端口</h2>
 * <p>它读写的都是本模块自己的库 —— 「投递」这件事在落库那一刻就已经完成了。
 * 因此这里直接返回成功（{@code 09-test-plan} 用例 41）。
 */
@Service
public class NotificationDeliverySender {

    /** 结果码：通知行不见了（⚠️ 数据被外部改动，不该发生）。 */
    static final String CODE_NOTIFICATION_MISSING = "NOTIFICATION_MISSING";

    /** 结果码：Provider 配置取不回来。 */
    static final String CODE_PROVIDER_MISSING = "PROVIDER_MISSING";

    /** 结果码：收件人地址无法解析（用例 43 的落点）。 */
    static final String CODE_RECIPIENT_UNRESOLVED = "RECIPIENT_UNRESOLVED";

    private final NotificationRepository notificationRepository;
    private final NotificationProviderRepository providerRepository;
    private final ObjectProvider<IamQueryFacade> iamQueryFacadeProvider;
    private final NotificationSender sender;

    /**
     * 构造。
     *
     * @param notificationRepository 通知仓储（取渲染后的标题与正文）
     * @param providerRepository     Provider 仓储（按投递行里的编码取配置）
     * @param iamQueryFacadeProvider M03 查询门面（⚠️ 用 {@code ObjectProvider} 以支持模块热插拔）
     * @param sender                 投递端口（D101 的唯一端口）
     */
    public NotificationDeliverySender(
            NotificationRepository notificationRepository,
            NotificationProviderRepository providerRepository,
            ObjectProvider<IamQueryFacade> iamQueryFacadeProvider,
            NotificationSender sender) {
        this.notificationRepository = notificationRepository;
        this.providerRepository = providerRepository;
        this.iamQueryFacadeProvider = iamQueryFacadeProvider;
        this.sender = sender;
    }

    /**
     * 执行一次投递尝试。
     *
     * @param delivery 已认领（库里为 {@code SENDING}）的投递行
     * @return 投递结果（<strong>不抛异常</strong> —— 端口契约，{@code MEMORY.md} 4.17）
     */
    public DeliveryResult send(NotificationDelivery delivery) {
        long tenantId = delivery.tenantId();
        Notification notification =
                notificationRepository.findById(tenantId, delivery.notificationId()).orElse(null);
        if (notification == null) {
            return DeliveryResult.failed(
                    DeliveryOutcome.of(CODE_NOTIFICATION_MISSING, "通知行不存在，无法投递"));
        }

        // ⚠️ IN_APP：不经过任何 Provider —— 「投递」= 行已经在库里了
        if (!delivery.channel().requiresProvider()) {
            return DeliveryResult.ok(DeliveryOutcome.none());
        }

        try {
            String recipient =
                    recipientOf(delivery.channel(), tenantId, notification.recipientUserId());
            NotificationProvider provider = resolveProvider(tenantId, delivery);
            // ⚠️ 凭据单独取（聚合不持有它 —— `ProviderConfig` 的分量被守卫钉死为两个）：
            //    按 id 取而不是按编码，见仓储接口上的说明。
            ProviderSecret secret = providerRepository.findSecret(tenantId, provider.id());
            RenderedMessage message =
                    new RenderedMessage(
                            delivery.channel(),
                            recipient,
                            notification.title(),
                            notification.body());
            return sender.send(message, provider.config(), secret);
        } catch (NexoraException ex) {
            // ⚠️ 解析类失败**不是**「供应商失败」—— 它是「这条投递注定发不出去」。
            //    但仍然走 failed（会按次数重试）：IAM 的短暂故障也会走到这里。
            return DeliveryResult.failed(DeliveryOutcome.of(CODE_RECIPIENT_UNRESOLVED, ex.getMessage()));
        }
    }

    /**
     * 按渠道解析收件地址。
     *
     * <h2>⚠️⚠️ 用 {@code switch} 而不是三元表达式</h2>
     * <p>写成 {@code channel == EMAIL ? email : phone} 会让
     * <strong>{@code WEBHOOK} 静默走成「取手机号」</strong> ——
     * 而 {@link RenderedMessage} 的构造器<strong>随后</strong>才拒它（WEBHOOK 的 recipient 必须为 null），
     * 于是错误信息指向「recipient 不为 null」，<strong>而根因是这里选错了字段</strong>。
     * ⚠️ 枚举有四个取值时，<strong>穷举</strong>比「不是 A 就是 B」安全。
     *
     * @param channel  渠道
     * @param tenantId 租户
     * @param userId   收件人账号 id
     * @return 收件地址；<strong>WEBHOOK 恒为 {@code null}</strong>
     * @throws NexoraException IAM 不可用 / 用户不存在 / 地址为空
     */
    private String recipientOf(NotificationChannel channel, long tenantId, long userId) {
        return switch (channel) {
            // ⚠️ Webhook 的目标地址是 **Provider 的配置**，不是「这个人」的属性
            case WEBHOOK -> null;
            case EMAIL -> requireAddress(channel, tenantId, userId, true);
            case SMS -> requireAddress(channel, tenantId, userId, false);
            // ⚠️ IN_APP 走不到这里（调用方已提前返回）；写出来是为了**穷举**，不是为了运行
            case IN_APP -> throw new NexoraException(
                    ErrorCode.NOT_FOUND, "IN_APP 不经过投递端口");
        };
    }

    /**
     * 从 IAM 取地址。
     *
     * @param channel  渠道（EMAIL / SMS）
     * @param tenantId 租户
     * @param userId   收件人账号 id
     * @param email    {@code true} 取邮箱，{@code false} 取手机号
     * @return 地址
     * @throws NexoraException IAM 不可用 / 用户不存在 / 地址为空
     */
    private String requireAddress(
            NotificationChannel channel, long tenantId, long userId, boolean email) {
        IamQueryFacade facade = iamQueryFacadeProvider.getIfAvailable();
        if (facade == null) {
            throw new NexoraException(
                    ErrorCode.MODULE_DISABLED, "IAM 模块不可用，无法解析收件人地址（宁可失败也不发错人）");
        }
        UserSnapshot user =
                facade.findUser(tenantId, userId)
                        .orElseThrow(
                                () ->
                                        new NexoraException(
                                                ErrorCode.NOT_FOUND, "收件人不存在：" + userId));
        String address = email ? user.email() : user.phone();
        if (address == null || address.isBlank()) {
            throw new NexoraException(
                    ErrorCode.NOT_FOUND, "收件人未配置 " + channel + " 地址：" + userId);
        }
        return address;
    }

    /**
     * 取回<strong>投递那一刻选中的</strong>那份 Provider 配置。
     *
     * <p>⚠️ 按 {@code delivery.providerCode()} 查，<strong>不是</strong>
     * 「当前可用的那一条」—— 换了 Provider 之后，历史待重试的投递仍应发到
     * <strong>原来的目标</strong>（{@code 02} §2.2：投递行是快照）。
     *
     * @param tenantId 租户
     * @param delivery 投递行
     * @return 配置
     * @throws NexoraException 配置取不回来
     */
    private NotificationProvider resolveProvider(long tenantId, NotificationDelivery delivery) {
        String code = delivery.providerCode();
        if (code == null || code.isBlank()) {
            throw new NexoraException(
                    ErrorCode.NOT_FOUND,
                    "投递行没有记 Provider 编码：" + delivery.id() + "（渠道 " + delivery.channel() + "）");
        }
        NotificationProvider provider =
                providerRepository
                        .findByCode(tenantId, delivery.channel(), code)
                        .orElseThrow(
                                () ->
                                        new NexoraException(
                                                ErrorCode.NOT_FOUND,
                                                "Provider 不存在：" + code + "（渠道 " + delivery.channel() + "）"));
        return provider;
    }
}
