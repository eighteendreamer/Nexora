package com.nexora.iam.infrastructure;

import com.nexora.iam.application.UserCommandService;
import com.nexora.iam.application.command.CreateUserCommand;
import com.nexora.iam.domain.model.DataScopeType;
import com.nexora.iam.domain.model.Role;
import com.nexora.iam.domain.model.RoleCode;
import com.nexora.iam.domain.model.User;
import com.nexora.iam.domain.model.UserRole;
import com.nexora.iam.domain.repository.RoleRepository;
import com.nexora.iam.domain.repository.UserRoleRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 平台管理员供给器：建立首个平台管理员账号并授予 {@code PLATFORM_ADMIN}。
 *
 * <p>对应 {@code docs/OPEN-DECISIONS.md} O-17（全新部署无法创建首个用户）。
 * 与 {@link BuiltInRoleProvisioner} 并列：那个建的是<strong>角色模板</strong>，
 * 本类建的是<strong>持有该模板的第一个账号</strong>。
 *
 * <p><strong>账号创建必须复用 {@link UserCommandService}</strong>：密码散列、强度校验、
 * 领域事件与审计都只有那一份实现。引导路径若自己调 {@code PasswordEncoder}，
 * 就等于出现了第二条「建账号」的链路——它平时不被业务触发，一旦密码策略调整
 * （例如下限从 12 提到 16）就会静默地绕过新策略，而没有任何测试会发现。
 *
 * <p><strong>为什么角色分配不走 {@code RoleAssignmentCommandService}</strong>：
 * 那条路径带「授权上限」校验（{@code assertWithinCeiling}），基准是<strong>操作人的有效权限</strong>；
 * 引导时操作人尚不存在，会形成「要先有权限才能建出第一个有权限的人」的死循环。
 * 因此这里与 {@code TenantProvisioningService} 的租户所有者分配走同一形态：
 * 系统操作人 + 直接落分配。这是本模块既有的「系统驱动授权」唯一写法。
 *
 * <p><strong>角色模板必须已存在，本类刻意不自己补建</strong>：{@code PLATFORM_ADMIN}
 * 由 {@link IamBootstrapInitializer} 建立。之所以不顺手调一次
 * {@code BuiltInRoleProvisioner#ensurePlatformTemplates()}，是因为那种「顺手补一下」
 * 会把顺序缺陷藏起来：内置角色是「缺则补」，若在权限点注册之前就被补建出来，
 * 角色会永久停在没有权限点的状态，后续初始化再也不会修正它——结果是引导出的管理员
 * 能登录却没有任何权限，且全程没有一条错误日志。顺序由
 * {@link PlatformAdminBootstrapInitializer} 的 {@code @Order} 显式保证；
 * 角色确实缺失时这里直接失败（fail-fast），问题在启动时就暴露。
 *
 * <p><strong>不发布角色分配事件</strong>：本方法只在应用启动、且系统内一个用户都没有时执行，
 * 此刻不存在任何会话、缓存或订阅者状态需要失效；发布 {@code RoleAssignedEvent}
 * 只会制造一个「事件到达时什么都没有」的空转。
 *
 * <p>本类<strong>不做幂等判断</strong>：是否该引导由调用方
 * （{@link PlatformAdminBootstrapInitializer}）按「用户表是否为空」决定，
 * 唯一约束作为并发兜底。职责分开是为了让「事务边界」与「冲突处理」分开——
 * 冲突必须在事务<strong>之外</strong>捕获，否则捕获点所在事务已被标记回滚，
 * 提交时会抛 {@code UnexpectedRollbackException}。
 */
@Component
public class PlatformAdminProvisioner {

    /** 平台管理员内置角色编码（{@code 05-permission-matrix.md} §3.2）。 */
    public static final String PLATFORM_ADMIN_ROLE_CODE = "PLATFORM_ADMIN";

    /** 引导账号的显示名。 */
    public static final String ADMIN_DISPLAY_NAME = "平台管理员";

    /** 系统操作人标识，便于在审计中与人工操作区分。 */
    private static final String SYSTEM_OPERATOR = "system";

    private final RoleRepository roleRepository;
    private final UserRoleRepository userRoleRepository;
    private final UserCommandService userCommandService;

    public PlatformAdminProvisioner(
            RoleRepository roleRepository,
            UserRoleRepository userRoleRepository,
            UserCommandService userCommandService) {
        this.roleRepository = roleRepository;
        this.userRoleRepository = userRoleRepository;
        this.userCommandService = userCommandService;
    }

    /**
     * 建立平台管理员账号并授予 {@code PLATFORM_ADMIN}（平台作用域，租户 0）。
     *
     * @param username    登录名
     * @param rawPassword 明文初始密码，由 {@code PasswordPolicy} 校验后散列存储
     * @return 新建的账号
     * @throws IllegalStateException 内置角色 {@code PLATFORM_ADMIN} 缺失（说明初始化顺序被破坏）
     */
    @Transactional
    public User provision(String username, String rawPassword) {
        Role role = roleRepository
                .findByCode(Role.PLATFORM_TENANT_ID, RoleCode.of(PLATFORM_ADMIN_ROLE_CODE))
                .orElseThrow(() -> new IllegalStateException(
                        "内置角色 " + PLATFORM_ADMIN_ROLE_CODE + " 未建立，无法引导平台管理员"));

        User user = userCommandService.createUser(
                Role.PLATFORM_TENANT_ID,
                new CreateUserCommand(username, ADMIN_DISPLAY_NAME, rawPassword, null, null),
                SYSTEM_OPERATOR);

        if (userRoleRepository.existsByUserAndRole(
                Role.PLATFORM_TENANT_ID, user.getId(), role.getId(), Role.PLATFORM_TENANT_ID)) {
            return user;
        }
        userRoleRepository.save(UserRole.grant(
                Role.PLATFORM_TENANT_ID,
                user.getId(),
                role.getId(),
                role.getScope(),
                Role.PLATFORM_TENANT_ID,
                DataScopeType.ALL,
                null,
                SYSTEM_OPERATOR));
        return user;
    }
}
