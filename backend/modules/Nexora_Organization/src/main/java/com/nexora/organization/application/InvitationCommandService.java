package com.nexora.organization.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.tenant.TenantContext;
import com.nexora.organization.application.command.AcceptInvitationCommand;
import com.nexora.organization.application.command.SendInvitationCommand;
import com.nexora.organization.domain.OrganizationErrorCode;
import com.nexora.organization.domain.model.Email;
import com.nexora.organization.domain.model.Employee;
import com.nexora.organization.domain.model.EmployeeStatus;
import com.nexora.organization.domain.model.OrganizationInvitation;
import com.nexora.organization.domain.repository.EmployeeRepository;
import com.nexora.organization.domain.repository.OrganizationInvitationRepository;
import com.nexora.organization.domain.repository.OrganizationRepository;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.util.Base64;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 企业邀请写用例。
 *
 * <p>拆分自 {@code OrganizationCommandService}，理由见该类 Javadoc。
 *
 * <p>令牌是<strong>唯一</strong>的跨企业查询入口：接受邀请时用户尚未归属任何企业，
 * 不应要求他先知道企业标识（{@code 04-api-contract.md} §7.4）。
 * 令牌全局唯一且高熵，返回的聚合自带 {@code tenantId} / {@code organizationId}，
 * 后续写入仍受双层隔离约束。
 *
 * <p>令牌只在创建时返回一次（设计决策 D27）：可重复查看的令牌等价于长期凭据，
 * 一旦日志或界面泄露就无法追责。事件载荷亦刻意不含令牌（§2.6）。
 */
@Service
public class InvitationCommandService {

    /** 默认有效期天数。 */
    private static final int DEFAULT_EXPIRES_IN_DAYS = 7;

    /** 令牌随机字节数：32 字节 Base64URL 后为 43 字符，落在 {@code varchar(64)} 内。 */
    private static final int TOKEN_BYTES = 32;

    private static final SecureRandom RANDOM = new SecureRandom();

    private final OrganizationRepository organizationRepository;
    private final EmployeeRepository employeeRepository;
    private final OrganizationInvitationRepository invitationRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final AuditEventPublisher auditPublisher;
    private final CurrentOperatorResolver operatorResolver;

    public InvitationCommandService(
            OrganizationRepository organizationRepository,
            EmployeeRepository employeeRepository,
            OrganizationInvitationRepository invitationRepository,
            ApplicationEventPublisher eventPublisher,
            AuditEventPublisher auditPublisher,
            CurrentOperatorResolver operatorResolver) {
        this.organizationRepository = organizationRepository;
        this.employeeRepository = employeeRepository;
        this.invitationRepository = invitationRepository;
        this.eventPublisher = eventPublisher;
        this.auditPublisher = auditPublisher;
        this.operatorResolver = operatorResolver;
    }

    /**
     * 发出邀请。
     *
     * <p>{@code employeeId} 可空——允许先邀请再补档案（§7.1）。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param command        邀请命令
     * @param operatorId     操作人
     * @return 新建的邀请，令牌由调用方在响应中返回一次
     */
    @Transactional
    public OrganizationInvitation sendInvitation(
            long tenantId,
            long organizationId,
            SendInvitationCommand command,
            String operatorId) {
        organizationRepository
                .findById(tenantId, organizationId)
                .orElseThrow(() -> new NexoraException(
                        OrganizationErrorCode.ORGANIZATION_NOT_FOUND,
                        "企业不存在或不属于租户，id=" + organizationId))
                .assertActive("发出邀请");

        if (command.employeeId() != null) {
            employeeRepository
                    .findById(tenantId, organizationId, command.employeeId())
                    .orElseThrow(() -> new NexoraException(
                            OrganizationErrorCode.EMPLOYEE_NOT_FOUND,
                            "员工不存在，id=" + command.employeeId()));
        }

        int expiresInDays = command.expiresInDays() == null
                ? DEFAULT_EXPIRES_IN_DAYS
                : command.expiresInDays();
        Email inviteeEmail = Email.of(command.email());
        OrganizationInvitation invitation = OrganizationInvitation.create(
                tenantId,
                organizationId,
                command.employeeId(),
                inviteeEmail,
                newToken(),
                expiresInDays,
                operatorId);
        invitation = invitationRepository.save(invitation);
        publish(invitation.pullDomainEvents());
        CommandSupport.audit(
                auditPublisher,
                "organization",
                "organization.invitation.send",
                String.valueOf(invitation.getId()),
                false,
                "发出邀请 " + maskEmail(inviteeEmail.value()));
        return invitation;
    }

    /**
     * 撤销邀请。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param invitationId   邀请标识
     * @param operatorId     操作人
     * @return 撤销后的邀请
     */
    @Transactional
    public OrganizationInvitation revokeInvitation(
            long tenantId, long organizationId, long invitationId, String operatorId) {
        OrganizationInvitation invitation = invitationRepository
                .findById(tenantId, organizationId, invitationId)
                .orElseThrow(() -> new NexoraException(
                        OrganizationErrorCode.INVITATION_NOT_FOUND,
                        "邀请不存在，id=" + invitationId));
        invitation.revoke(operatorId);
        // ⚠️⚠️ 这里**必须整行 save**（2026-10-23 修一个我自己引入的回归）：
        //    上一轮的批量替换把「acceptIfPending 之后不再整行 save」的注释与
        //    **删除动作**一起误加到了 revoke 上 —— 于是撤销**只改内存、不落库**，
        //    接口返回 `REVOKED` 而库里仍是 `PENDING`，
        //    接受已撤销的邀请**照样成功**（`OrganizationApiIntegrationTest.撤销邀请` 期望 409 得到 200）。
        //    ⚠️ 与 accept 不同：accept 有 `acceptIfPending` 做条件更新，
        //    revoke **没有**对应的条件更新方法 —— 所以它的落库只能靠 save。
        invitation = invitationRepository.save(invitation);
        publish(invitation.pullDomainEvents());
        CommandSupport.audit(
                auditPublisher,
                "organization",
                "organization.invitation.revoke",
                String.valueOf(invitation.getId()),
                // ⚠️ 高危：撤销会让已发出的链接立即失效（外部已持有凭据），属于需要留痕的破坏性动作
                true,
                "撤销邀请 " + maskEmail(invitation.getEmail().value()));
        return invitation;
    }

    /**
     * 接受邀请。
     *
     * <p>副作用：员工状态 {@code PENDING -> ACTIVE} 并回填 {@code user_id}
     * （账号由 M03 IAM 提供），发布 {@code InvitationAcceptedEvent}（§7.4）。
     *
     * <p>过期与重复接受的校验<strong>不在本方法内重复实现</strong>：由
     * {@link OrganizationInvitation#accept(String, String)} 内部的
     * {@code assertPending()} 承载，包括惰性的过期判定。规则只有一处实现，
     * 应用层只负责编排。
     *
     * <p>校验的<strong>顺序</strong>同样由聚合决定：邀请自身的状态跃迁先于员工侧写入执行。
     * 否则「重复接受同一令牌」会被员工绑定冲突（{@code EMPLOYEE_ALREADY_BOUND}）抢先掩盖，
     * 而调用方真正需要知道的是「这张邀请已经用过了」（{@code INVITATION_ALREADY_ACCEPTED}）。
     * 员工侧后续若失败，事务回滚，前面在内存中完成的跃迁不会落库。
     *
     * <p>⚠️ <strong>绑定到哪个账号取自会话，不取自请求体（2026-10-24，O-57）</strong>：
     * 原先由 {@code AcceptInvitationCommand.userId()} 自报 —— 持有令牌者即可把员工
     * 绑到<strong>任意</strong>账号（含他人账号）上，且这是<strong>没有现象</strong>的越权。
     * 本端点需要登录（不在 {@code PUBLIC_ENDPOINTS}），会话身份是现成的，
     * 用自报身份纯属多余。解析走 Core 的 {@code userId()}（平台唯一实现，
     * 未登录时为空 → <strong>401</strong>，而不是拿 {@code "anonymous"} 去做绑定）。
     *
     * @param command    接受命令（只含令牌）
     * @param operatorId 操作人（审计用）
     * @return 接受后的邀请
     */
    @Transactional
    public OrganizationInvitation acceptInvitation(
            AcceptInvitationCommand command, String operatorId) {
        // ⚠️ 身份来自会话（`CurrentOperatorResolver` 是「当前用户 id」的平台唯一实现）。
        //    未登录即 401 —— 绝不用 `resolve()` 的字符串（未登录时是 "anonymous"，
        //    那会被当成一个合法账号绑上去）。
        String acceptedUserId = String.valueOf(operatorResolver
                .userId()
                .orElseThrow(() -> new NexoraException(
                        ErrorCode.UNAUTHORIZED, "未登录或登录已失效，无法确定接受邀请的账号")));

        OrganizationInvitation invitation = invitationRepository
                .findByToken(command.token())
                .orElseThrow(() -> new NexoraException(
                        OrganizationErrorCode.INVITATION_NOT_FOUND, "邀请令牌无效或已被清理"));
        long currentTenantId = TenantContext.requireId();
        if (currentTenantId != invitation.getTenantId()) {
            throw new NexoraException(
                    OrganizationErrorCode.INVITATION_NOT_FOUND, "邀请令牌无效或已被清理");
        }
        invitation.accept(acceptedUserId, operatorId);

        // ⚠️⚠️ **条件更新立刻做**（邀请自身的状态跃迁先于员工侧写入 —— 与聚合的校验顺序一致）。
        //
        //    为什么不能留到最后 `save(invitation)`：并发下两个请求读到的是同一个 PENDING，
        //    各自把内存对象改成 ACCEPTED 再整行写回，**后写的覆盖先写的** →
        //    两个调用方都拿到 200，而「这张邀请已经被用过了」这条规则被悄悄绕过
        //    （2026-10-21 并发冒烟实测：同一令牌并发接受两次 = 两个 200）。
        //
        //    ⚠️ 邀请表没有 version 列，用不了乐观锁 → 用条件更新：
        //    `WHERE status = 'PENDING'` 影响 0 行 = 被别人先领走了（`MEMORY.md` 4.15）。
        //    ⚠️ 抢不到就抛业务错误，事务回滚把下面员工侧的写入一起撤掉。
        if (!invitationRepository.acceptIfPending(
                invitation.getId(), invitation.getAcceptedAt(), operatorId)) {
            throw new NexoraException(
                    OrganizationErrorCode.INVITATION_ALREADY_ACCEPTED,
                    "这张邀请已经被接受过了（令牌一次性）");
        }

        Long employeeId = invitation.getEmployeeId();
        if (employeeId != null) {
            Employee employee = employeeRepository
                    .findByTenantAndId(invitation.getTenantId(), employeeId)
                    .orElseThrow(() -> new NexoraException(
                            OrganizationErrorCode.EMPLOYEE_NOT_FOUND,
                            "邀请关联的员工不存在，id=" + employeeId));
            if (employee.getStatus() == EmployeeStatus.PENDING) {
                employee.onboard(LocalDate.now(), operatorId);
            }
            employee.bindUser(acceptedUserId, operatorId);
            employeeRepository.save(employee);
            publish(employee.pullDomainEvents());
        }

        // ⚠️ 状态已在上面**条件更新**过，这里不再整行 save（整行写回会覆盖并发窗口里的其它列）
        publish(invitation.pullDomainEvents());
        CommandSupport.audit(
                auditPublisher,
                "organization",
                "organization.invitation.accept",
                String.valueOf(invitation.getId()),
                false,
                "接受邀请 " + maskEmail(invitation.getEmail().value()));
        return invitation;
    }

    /**
     * 邮箱脱敏（审计明细不写完整邮箱 —— 它是 PII，审计表不是通讯录）。
     *
     * @param email 原始邮箱
     * @return 形如 {@code z***@acme.com}；不含 {@code @} 时返回 {@code ***}
     */
    private static String maskEmail(String email) {
        int at = email.indexOf('@');
        if (at <= 0) {
            return "***";
        }
        return email.charAt(0) + "***" + email.substring(at);
    }

    /**
     * 生成高熵邀请令牌。
     *
     * <p>禁止可预测的序列号：令牌本身即凭据，可预测意味着可以枚举他人企业的邀请。
     *
     * @return Base64URL 编码的 32 字节随机值
     */
    private static String newToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private void publish(List<Object> events) {
        events.forEach(eventPublisher::publishEvent);
    }
}
