package com.nexora.iam.infrastructure;

import com.nexora.iam.application.UserCommandService;
import com.nexora.iam.application.command.DisableUserCommand;
import com.nexora.iam.domain.model.User;
import com.nexora.iam.domain.model.UserStatus;
import com.nexora.iam.domain.repository.UserRepository;
import com.nexora.organization.api.EmployeeSnapshot;
import com.nexora.organization.api.OrganizationQueryFacade;
import com.nexora.organization.domain.event.EmployeeResignedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

/**
 * 员工离职事件订阅者。
 *
 * <p>对应 {@code 01-module-design.md} §9.2 与 {@code 06-event-contract.md} §3.2：
 * M02 标记员工离职后，本模块停用其对应账号——离职的人不该还能登录。
 *
 * <p><strong>链路</strong>：事件只带 {@code employeeId}，账号标识在员工档案上
 * （{@code employee.user_id}），因此先经 M02 的
 * {@link OrganizationQueryFacade} 反查 {@link EmployeeSnapshot#userId()}。
 * 依赖的是 M02 导出的命名接口（{@code organization::api} 与
 * {@code organization::events}），属实施文档 §4.2 允许的通信方式。
 *
 * <p><strong>幂等</strong>：账号已是 {@code DISABLED} 时直接返回；
 * 未绑定账号、标识非数值、账号不存在都只记日志——这些都是**正常情况**
 * （员工可以没有账号），不是错误。
 */
@Component
public class EmployeeResignedListener {

    private static final Logger log = LoggerFactory.getLogger(EmployeeResignedListener.class);

    /** 系统操作人，便于在审计中与人工操作区分。 */
    private static final String SYSTEM_OPERATOR = "system";

    private final OrganizationQueryFacade organizationQueryFacade;
    private final UserRepository userRepository;
    private final UserCommandService userCommandService;

    public EmployeeResignedListener(
            OrganizationQueryFacade organizationQueryFacade,
            UserRepository userRepository,
            UserCommandService userCommandService) {
        this.organizationQueryFacade = organizationQueryFacade;
        this.userRepository = userRepository;
        this.userCommandService = userCommandService;
    }

    /**
     * 处理员工离职事件：停用对应账号。
     *
     * @param event 员工离职事件
     */
    @ApplicationModuleListener
    public void onEmployeeResigned(EmployeeResignedEvent event) {
        String rawUserId =
                organizationQueryFacade
                        .findEmployee(event.tenantId(), event.employeeId())
                        .map(EmployeeSnapshot::userId)
                        .orElse(null);
        if (rawUserId == null || rawUserId.isBlank()) {
            log.info(
                    "员工 {} 未绑定账号，离职事件不触发账号停用（租户 {}）",
                    event.employeeId(),
                    event.tenantId());
            return;
        }

        Long accountId = parseAccountId(rawUserId);
        if (accountId == null) {
            log.warn(
                    "员工 {} 绑定的账号标识不是数值主键（{}），无法停用账号",
                    event.employeeId(),
                    rawUserId);
            return;
        }

        User user = userRepository.findById(event.tenantId(), accountId).orElse(null);
        if (user == null) {
            log.info(
                    "员工 {} 绑定的账号 {} 在本模块不存在，跳过停用",
                    event.employeeId(),
                    accountId);
            return;
        }
        if (user.getStatus() == UserStatus.DISABLED) {
            // 幂等：事件可能重复投递
            return;
        }

        userCommandService.disableUser(
                event.tenantId(),
                accountId,
                new DisableUserCommand("员工离职：" + event.reason(), true),
                SYSTEM_OPERATOR);
        log.info("员工 {} 离职，账号 {} 已停用", event.employeeId(), accountId);
    }

    private static Long parseAccountId(String rawUserId) {
        try {
            return Long.valueOf(rawUserId.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
