package com.nexora.iam.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.iam.application.command.ConsolidateRoleCopiesCommand;
import com.nexora.iam.domain.IamErrorCode;
import com.nexora.iam.domain.model.PermissionCode;
import com.nexora.iam.domain.model.Role;
import com.nexora.iam.domain.model.RoleCode;
import com.nexora.iam.domain.model.UserRole;
import com.nexora.iam.domain.repository.RolePermissionRepository;
import com.nexora.iam.domain.repository.RoleRepository;
import com.nexora.iam.domain.repository.UserRoleRepository;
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
 * 把**租户角色副本**合并回「平台模板 + 租户覆盖行」（{@code O-55} 收尾）。
 *
 * <h2>⚠️⚠️ 它解决什么</h2>
 * <p>本模块历史上存在**两代机制并存**：
 * <ol>
 *   <li><b>覆盖行</b>：{@code iam_role_permission} 里挂 <b>模板角色 id</b> + 本租户 ——
 *       {@code findByRoles} 的语义是「本租户有该角色的行 → 用本租户的；否则回退模板」。
 *       这是 D16「租户可裁剪内置角色」的实现方式；</li>
 *   <li><b>角色副本</b>：{@code iam_role} 里给每个租户复制一份内置角色 —— <b>更早一代</b>，
 *       老代码留下。副本一旦存在就<b>冻结在当时的权限集</b>，而启动刷新只刷 {@code tenant_id = 0}
 *       → 这类租户拿不到后来新增模块的权限点（403 且不报错）。</li>
 * </ol>
 * <p>本类把 (2) 迁回 (1)：用户的角色引用改挂到模板，副本上<b>已有的裁剪</b>搬成覆盖行，然后删副本。
 * 迁完之后所有租户统一靠「模板刷新 + 覆盖行」，新模块权限<b>自动到达</b>。
 *
 * <h2>⚠️ 顺序不能换</h2>
 * <pre>
 * ① 先写覆盖行（保住裁剪）→ ② 再改挂用户 → ③ 最后删副本
 * </pre>
 * <p>反了会出事：先删副本 → 用户的外键（{@code fk_iam_user_role_role} 是 <b>RESTRICT</b>）直接挡住；
 * 先改挂再写覆盖行 → 中间态里用户看到的是「模板的全量权限」（比裁剪后<b>更大</b>，是越权窗口）。
 *
 * <h2>⚠️ 默认 dry-run</h2>
 * <p>它会改用户的角色分配 —— 不可逆且影响登录后的权限。缺省只算不写；
 * 执行要 {@code dryRun=false} + {@code confirmed=true}，并写审计。
 */
@Service
public class RoleConsolidationService {

    /** 审计动作。 */
    public static final String ACTION_CONSOLIDATE = "iam.role.consolidate-copies";

    /** 审计资源类型。 */
    public static final String RESOURCE_TYPE = "iam";

    private static final Logger log = LoggerFactory.getLogger(RoleConsolidationService.class);

    private final RoleRepository roleRepository;

    private final RolePermissionRepository rolePermissionRepository;

    private final UserRoleRepository userRoleRepository;

    private final AuditEventPublisher auditPublisher;

    /**
     * 构造。
     *
     * @param roleRepository           角色仓储
     * @param rolePermissionRepository 角色权限仓储（覆盖行也走它）
     * @param userRoleRepository       用户授权仓储（改挂）
     * @param auditPublisher           审计发布器
     */
    public RoleConsolidationService(
            RoleRepository roleRepository,
            RolePermissionRepository rolePermissionRepository,
            UserRoleRepository userRoleRepository,
            AuditEventPublisher auditPublisher) {
        this.roleRepository = roleRepository;
        this.rolePermissionRepository = rolePermissionRepository;
        this.userRoleRepository = userRoleRepository;
        this.auditPublisher = auditPublisher;
    }

    /**
     * 合并指定租户的内置角色副本。
     *
     * @param command 命令
     * @return 每个角色的处理结果
     * @throws NexoraException 执行时缺少二次确认（428）；或改挂时授权行消失（数据被并发改动）
     */
    @Transactional
    public ConsolidateResult consolidate(ConsolidateRoleCopiesCommand command) {
        if (!command.dryRun()) {
            CommandSupport.requireConfirmed(command.confirmed(), "合并内置角色副本");
        }
        List<RoleConsolidation> results = new ArrayList<>();
        int totalRepointed = 0;
        int totalDeduped = 0;
        int totalRemoved = 0;

        for (IamPermissionCatalog.BuiltInRoleDefinition definition
                : IamPermissionCatalog.BUILT_IN_ROLES) {
            if (!matches(command.roleCodes(), definition.code())) {
                continue;
            }
            RoleConsolidation result = consolidateOne(command, definition.code());
            results.add(result);
            totalRepointed += result.repointed();
            totalDeduped += result.deduped();
            totalRemoved += result.removed() ? 1 : 0;
        }

        if (!command.dryRun() && totalRemoved > 0) {
            CommandSupport.audit(
                    auditPublisher,
                    RESOURCE_TYPE,
                    ACTION_CONSOLIDATE,
                    String.valueOf(command.tenantId()),
                    true,
                    "合并内置角色副本（租户 " + command.tenantId() + "）：删除副本 " + totalRemoved
                            + " 个、改挂授权 " + totalRepointed + " 条、去重 " + totalDeduped + " 条");
        }
        return new ConsolidateResult(
                command.tenantId(), command.dryRun(), results,
                totalRepointed, totalDeduped, totalRemoved);
    }

    /**
     * 处理单个内置角色。
     *
     * @param command  命令
     * @param roleCode 角色编码
     * @return 结果
     */
    private RoleConsolidation consolidateOne(
            ConsolidateRoleCopiesCommand command, String roleCode) {
        long tenantId = command.tenantId();
        // ⚠️ 只查「本租户自己的副本」——`findByCode` 会回落模板，拿模板行当副本
        //    会把模板删掉（灾难），也会把覆盖行写到模板上（越权面）
        Optional<Role> copy = roleRepository.findOwnedByCode(tenantId, RoleCode.of(roleCode));
        if (copy.isEmpty()) {
            // 没有副本 → 已经在「模板 + 覆盖行」这一代，无需处理
            return RoleConsolidation.notPresent(roleCode);
        }
        Optional<Role> template = roleRepository.findByCode(
                Role.PLATFORM_TENANT_ID, RoleCode.of(roleCode));
        if (template.isEmpty()) {
            // 模板都不在 → 不碰（fail-closed：没有目标就不知道该改挂到哪）
            log.warn("合并角色副本：找不到平台模板，跳过 tenant={} role={}", tenantId, roleCode);
            return RoleConsolidation.templateMissing(roleCode);
        }

        long copyId = copy.get().getId();
        long templateId = template.get().getId();
        List<PermissionCode> copyPermissions = rolePermissionRepository.findByRole(tenantId, copyId);
        Set<PermissionCode> templatePermissions = new LinkedHashSet<>(
                rolePermissionRepository.findByRole(Role.PLATFORM_TENANT_ID, templateId));
        boolean sameAsTemplate = new LinkedHashSet<>(copyPermissions).equals(templatePermissions);
        List<UserRole> holders = userRoleRepository.findByRole(tenantId, copyId);

        if (command.dryRun()) {
            return new RoleConsolidation(
                    roleCode, true, sameAsTemplate, copyPermissions.size(),
                    holders.size(), 0, 0, false);
        }

        // ① 先保裁剪：副本权限集与模板不同 → 写成「挂在模板 id 上的租户覆盖行」
        if (!sameAsTemplate) {
            rolePermissionRepository.replace(tenantId, templateId, copyPermissions);
        }
        // ② 再改挂用户（已持有模板同 scope 的 → 删副本行，避免撞 uk_iam_user_role）
        int repointed = 0;
        int deduped = 0;
        for (UserRole holder : holders) {
            if (userRoleRepository.existsByUserAndRole(
                    tenantId, holder.userId(), templateId, holder.scopeId())) {
                userRoleRepository.delete(tenantId, holder.id());
                deduped++;
            } else if (userRoleRepository.updateRoleId(tenantId, holder.id(), templateId) != 1) {
                // ⚠️ 0 行说明这条授权在本次事务里不见了（并发删用户/角色）→ 中止整个合并，
                //    不要继续删副本（否则可能删掉还有引用的角色）
                throw new NexoraException(
                        IamErrorCode.IAM_ROLE_IN_USE,
                        "改挂授权时目标行已消失（userRoleId=" + holder.id() + "），本次合并已中止");
            } else {
                repointed++;
            }
        }
        // ③ 最后删副本（iam_role_permission 由外键 ON DELETE CASCADE 清掉）
        roleRepository.delete(tenantId, copyId);
        log.info("已合并角色副本：tenant={} role={} 覆盖行={} 改挂={} 去重={}",
                tenantId, roleCode, sameAsTemplate ? 0 : copyPermissions.size(), repointed, deduped);
        return new RoleConsolidation(
                roleCode, true, sameAsTemplate, copyPermissions.size(), holders.size(),
                repointed, deduped, true);
    }

    /**
     * 角色编码筛选（空集合 = 全部）。
     *
     * @param roleCodes 请求里的编码
     * @param code      候选编码
     * @return 是否处理
     */
    private static boolean matches(List<String> roleCodes, String code) {
        return roleCodes == null || roleCodes.isEmpty() || roleCodes.contains(code);
    }

    /**
     * 合并结果。
     *
     * @param tenantId       租户
     * @param dryRun         是否只算不写
     * @param roles          每个角色的结果
     * @param totalRepointed 改挂的授权数
     * @param totalDeduped   去重删除的授权数
     * @param totalRemoved   删除的副本数
     */
    public record ConsolidateResult(
            long tenantId,
            boolean dryRun,
            List<RoleConsolidation> roles,
            int totalRepointed,
            int totalDeduped,
            int totalRemoved) {
    }

    /**
     * 单个角色的合并结果。
     *
     * @param roleCode       角色编码
     * @param hasCopy        是否存在租户副本（false = 本来就在「模板 + 覆盖行」这一代）
     * @param sameAsTemplate 副本权限集与模板一致（true = 无需覆盖行）
     * @param permissionCount 副本持有的权限点数
     * @param holderCount    引用副本的授权行数
     * @param repointed      改挂的授权行数
     * @param deduped        因「已持有模板角色」而删除的授权行数
     * @param removed        是否已删除副本
     */
    public record RoleConsolidation(
            String roleCode,
            boolean hasCopy,
            boolean sameAsTemplate,
            int permissionCount,
            int holderCount,
            int repointed,
            int deduped,
            boolean removed) {

        /**
         * 没有副本。
         *
         * @param roleCode 角色编码
         * @return 结果
         */
        static RoleConsolidation notPresent(String roleCode) {
            return new RoleConsolidation(roleCode, false, true, 0, 0, 0, 0, false);
        }

        /**
         * 找不到平台模板（跳过）。
         *
         * @param roleCode 角色编码
         * @return 结果
         */
        static RoleConsolidation templateMissing(String roleCode) {
            return new RoleConsolidation(roleCode, true, false, 0, 0, 0, 0, false);
        }
    }
}
