package com.nexora.iam.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.iam.application.command.SyncBuiltInRolesCommand;
import com.nexora.iam.domain.model.PermissionCode;
import com.nexora.iam.domain.model.Role;
import com.nexora.iam.domain.model.RoleCode;
import com.nexora.iam.domain.repository.PermissionRepository;
import com.nexora.iam.domain.repository.RolePermissionRepository;
import com.nexora.iam.domain.repository.RoleRepository;
import com.nexora.iam.infrastructure.BuiltInRoleProvisioner;
import com.nexora.iam.infrastructure.IamPermissionCatalog;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 内置角色权限同步（{@code O-55} 方案 ②）。
 *
 * <h2>⚠️⚠️ 它解决的问题</h2>
 * <p>{@link BuiltInRoleProvisioner#ensureForTenant} 刻意「角色已存在则跳过」，
 * 而启动时的 {@code refreshPlatformTemplatePermissions} **只刷 {@code tenant_id = 0}**（O-13 的边界）。
 * → 后果：<b>每个新模块的权限点对「已存在的租户」永远不生效</b> ——
 * 表现为「租户所有者进不去新模块、所有接口 403，且不报错」。
 *
 * <h2>⚠️ 语义：只增不减，但会「加回」租户刻意删掉的点</h2>
 * <p>本服务<b>只加不删</b>。但「没给过」与「被租户删掉了」在库里**无法区分**
 * （没有标记列，见 O-55 方案 ①）—— 所以执行一次同步会<b>重新加回</b>那些被删掉的点。
 * → 因此：
 * <ol>
 *   <li><b>默认 dry-run</b>（缺省值选安全的一侧，{@code MEMORY.md} 4.16）；</li>
 *   <li>真正执行要二次确认；</li>
 *   <li>**写审计**，明细里列出「加了哪些点」——这是事后唯一能回答「谁把它加回来的」的地方。</li>
 * </ol>
 *
 * <h2>⚠️ 为什么不做成「启动时自动刷」</h2>
 * <p>那会**覆盖 O-13 写明的边界**（租户级裁剪必须保留）。人工触发 = 由知道后果的人按下按钮。
 */
@Service
public class BuiltInRoleSyncService {

    private static final Logger log = LoggerFactory.getLogger(BuiltInRoleSyncService.class);

    /** 审计动作（{@code 06} 同族命名）。 */
    public static final String ACTION_SYNC = "iam.role.sync-builtin";

    /** 审计资源类型。 */
    public static final String RESOURCE_TYPE = "iam";

    private final RoleRepository roleRepository;

    private final RolePermissionRepository rolePermissionRepository;

    private final PermissionRepository permissionRepository;

    private final AuditEventPublisher auditPublisher;

    /**
     * 构造。
     *
     * @param roleRepository           角色仓储
     * @param rolePermissionRepository 角色权限仓储
     * @param permissionRepository     权限点仓储（已注册集合的唯一来源）
     * @param auditPublisher           审计发布器
     */
    public BuiltInRoleSyncService(
            RoleRepository roleRepository,
            RolePermissionRepository rolePermissionRepository,
            PermissionRepository permissionRepository,
            AuditEventPublisher auditPublisher) {
        this.roleRepository = roleRepository;
        this.rolePermissionRepository = rolePermissionRepository;
        this.permissionRepository = permissionRepository;
        this.auditPublisher = auditPublisher;
    }

    /**
     * 执行同步。
     *
     * @param command 命令
     * @return 结果（含每个角色的差异）
     */
    @Transactional
    public SyncResult sync(SyncBuiltInRolesCommand command) {
        if (!command.dryRun()) {
            CommandSupport.requireConfirmed(command.confirmed(), "同步内置角色权限");
        }
        Set<String> registered = registeredPermissionCodes();
        List<RoleSync> results = new ArrayList<>();
        int totalToAdd = 0;

        for (IamPermissionCatalog.BuiltInRoleDefinition definition
                : IamPermissionCatalog.BUILT_IN_ROLES) {
            if (!matches(command.roleCodes(), definition.code())) {
                continue;
            }
            // ⚠️ 用 findOwnedByCode 而**不是** findByCode：后者会回落平台模板，
            //    拿到模板行的 id 再按租户写授权 = 往模板上插租户行（越权面）
            Optional<Role> found = roleRepository.findOwnedByCode(
                    command.tenantId(), RoleCode.of(definition.code()));
            // ⚠️⚠️ `findByCode` 走的是 `visibleTenants` = {本租户, 平台模板 0} ——
            //    它**可能返回平台模板行**（该租户没有自己的副本时）。
            //    若把模板当成租户副本，下一步 `replace(tenantId, 模板roleId, …)` 会往
            //    **模板角色上插本租户的行** —— 同一个角色被多个租户共享，
            //    那是比「403」更糟的越权面（M21 的 `m21_grant.sql` 也记过同一坑）。
            //    → 必须显式判「这行到底属于谁」。
            if (found.isEmpty()) {
                // 该租户没有自己的副本（从未 provision / 只有平台模板）→ 报告，不创建也不碰模板
                results.add(new RoleSync(definition.code(), 0, 0, List.of(), true));
                continue;
            }
            Role role = found.get();
            Set<String> current = rolePermissionRepository
                    .findByRole(command.tenantId(), role.getId()).stream()
                    .map(PermissionCode::value)
                    .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
            List<String> expected = BuiltInRoleProvisioner
                    .resolvePermissions(definition, registered).stream()
                    .map(PermissionCode::value)
                    .toList();
            List<String> toAdd = expected.stream().filter(code -> !current.contains(code)).toList();
            if (!command.dryRun() && !toAdd.isEmpty()) {
                Set<String> merged = new LinkedHashSet<>(current);
                merged.addAll(expected);
                rolePermissionRepository.replace(
                        command.tenantId(), role.getId(),
                        merged.stream().map(PermissionCode::of).toList());
                log.info("内置角色权限已同步：tenant={} role={} 新增 {} 个点",
                        command.tenantId(), definition.code(), toAdd.size());
            }
            totalToAdd += toAdd.size();
            results.add(new RoleSync(
                    definition.code(), current.size(), expected.size(), toAdd, false));
        }

        if (!command.dryRun() && totalToAdd > 0) {
            CommandSupport.audit(
                    auditPublisher,
                    RESOURCE_TYPE,
                    ACTION_SYNC,
                    String.valueOf(command.tenantId()),
                    true,
                    "同步内置角色权限（租户 " + command.tenantId() + "）："
                            + results.stream()
                                    .filter(item -> !item.toAdd().isEmpty())
                                    .map(item -> item.roleCode() + "+" + item.toAdd().size())
                                    .collect(java.util.stream.Collectors.joining("、"))
                            + "；⚠️ 只增不减（可能加回被租户删除的点）");
        }
        return new SyncResult(command.tenantId(), command.dryRun(), results, totalToAdd);
    }

    private static boolean matches(List<String> roleCodes, String code) {
        return roleCodes == null || roleCodes.isEmpty() || roleCodes.contains(code);
    }

    private Set<String> registeredPermissionCodes() {
        return permissionRepository.findAll().stream()
                .map(permission -> permission.codeValue())
                .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
    }

    /**
     * 同步结果。
     *
     * @param tenantId  租户
     * @param dryRun    是否只算不写
     * @param roles     每个角色的差异
     * @param totalToAdd 一共要加多少个点
     */
    public record SyncResult(
            long tenantId, boolean dryRun, List<RoleSync> roles, int totalToAdd) {
    }

    /**
     * 单个角色的差异。
     *
     * @param roleCode    角色编码
     * @param current     当前持有的点数
     * @param expected    按目录应有几个点
     * @param toAdd       要补的点
     * @param roleMissing ⚠️ 该租户没有这个内置角色副本（不创建，只报告）
     */
    public record RoleSync(
            String roleCode, int current, int expected, List<String> toAdd, boolean roleMissing) {
    }
}
