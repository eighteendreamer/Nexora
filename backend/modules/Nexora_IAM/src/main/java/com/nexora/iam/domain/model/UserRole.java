package com.nexora.iam.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.iam.domain.IamErrorCode;
import java.time.Instant;
import java.util.Objects;

/**
 * 用户-角色分配聚合根。
 *
 * <p>对应 {@code 02-domain-model.md} §6。关系表单独成聚合的理由：一个用户可能被
 * 授予多个角色，若塞进 {@code User} 聚合，每次调整一条关系都要加载并锁住整个聚合，
 * 在批量授权场景下冲突严重。
 *
 * <p><strong>数据范围为什么挂在分配上而不是角色上</strong>：同一个 {@code ORG_ADMIN}
 * 角色，A 企业的人可能只能看本部门，B 企业的人能看全企业——范围是<strong>分配时的
 * 上下文</strong>，不是角色自身的属性。
 *
 * @param id             主键
 * @param tenantId       归属租户
 * @param userId         用户
 * @param roleId         角色
 * @param scopeType      作用域类型（冗余自角色，便于查询）
 * @param scopeId        作用域标识：PLATFORM=0，TENANT=tenantId，ORGANIZATION=organizationId
 * @param dataScopeType  数据范围类型
 * @param dataScopeValue 数据范围参数（JSON 数组字符串）
 * @param grantedAt      授予时间
 * @param grantedBy      授予人
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record UserRole(
        Long id,
        Long tenantId,
        Long userId,
        Long roleId,
        RoleScope scopeType,
        long scopeId,
        DataScopeType dataScopeType,
        String dataScopeValue,
        Instant grantedAt,
        String grantedBy) {

    public UserRole {
        Objects.requireNonNull(tenantId, "租户标识不能为空");
        Objects.requireNonNull(userId, "用户标识不能为空");
        Objects.requireNonNull(roleId, "角色标识不能为空");
        Objects.requireNonNull(scopeType, "作用域类型不能为空");
        Objects.requireNonNull(dataScopeType, "数据范围类型不能为空");
    }

    /**
     * 授予角色。
     *
     * <p>不变式（{@code 02-domain-model.md} §6）：
     * <ol>
     *   <li>{@code ORGANIZATION} 作用域必须提供具体企业；</li>
     *   <li>{@code PLATFORM} 作用域的 {@code scopeId} 固定为 0；</li>
     *   <li>{@code TENANT} 作用域的 {@code scopeId} 必须等于租户标识；</li>
     *   <li>{@code dataScopeType} 与 {@code dataScopeValue} 必须匹配。</li>
     * </ol>
     *
     * <p>「{@code scopeType} 必须与 {@code role.scope} 一致」需要加载角色，
     * 跨越聚合边界，由应用层校验。
     *
     * @param tenantId       租户标识
     * @param userId         用户标识
     * @param roleId         角色标识
     * @param scopeType      作用域类型
     * @param scopeId        作用域标识
     * @param dataScopeType  数据范围类型
     * @param dataScopeValue 数据范围参数，可为 {@code null}
     * @param grantedBy      授予人
     * @return 新建的分配
     * @throws NexoraException 作用域或数据范围参数不合法
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public static UserRole grant(
            long tenantId,
            long userId,
            long roleId,
            RoleScope scopeType,
            long scopeId,
            DataScopeType dataScopeType,
            String dataScopeValue,
            String grantedBy) {
        validateScope(tenantId, scopeType, scopeId);
        DataScope.validateValue(dataScopeType, dataScopeValue);
        return new UserRole(
                null,
                tenantId,
                userId,
                roleId,
                scopeType,
                scopeId,
                dataScopeType,
                dataScopeValue,
                Instant.now(),
                grantedBy);
    }

    /**
     * 从持久化数据恢复分配。
     *
     * @param id             主键
     * @param tenantId       租户标识
     * @param userId         用户标识
     * @param roleId         角色标识
     * @param scopeType      作用域类型
     * @param scopeId        作用域标识
     * @param dataScopeType  数据范围类型
     * @param dataScopeValue 数据范围参数
     * @param grantedAt      授予时间
     * @param grantedBy      授予人
     * @return 恢复后的分配
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public static UserRole rehydrate(
            Long id,
            long tenantId,
            long userId,
            long roleId,
            RoleScope scopeType,
            long scopeId,
            DataScopeType dataScopeType,
            String dataScopeValue,
            Instant grantedAt,
            String grantedBy) {
        return new UserRole(
                id,
                tenantId,
                userId,
                roleId,
                scopeType,
                scopeId,
                dataScopeType,
                dataScopeValue,
                grantedAt,
                grantedBy);
    }

    /**
     * 判断本次分配在当前判定上下文中是否生效。
     *
     * <p>租户级角色在整个租户内生效；企业级角色只在其企业生效。
     * {@code organizationId} 为 0 表示「无企业上下文」，此时企业级角色也全部计入。
     *
     * @param tenantId       当前租户标识
     * @param organizationId 当前企业标识，0 表示无企业上下文
     * @return 生效返回 {@code true}
     */
    public boolean effectiveIn(long tenantId, long organizationId) {
        if (this.tenantId == null || this.tenantId != tenantId) {
            return false;
        }
        return switch (scopeType) {
            case PLATFORM, TENANT -> true;
            // 企业级分配必须「有企业上下文且匹配」才生效。
            // 刻意不用「organizationId == 0 视为通配」：那会让不带企业路径的接口
            // （如 /api/v1/iam/users）把所有企业级权限都算进来，属静默越权。
            // 宁可少放行，也不要在拿不到企业维度时误放行。
            case ORGANIZATION -> organizationId > 0L && this.scopeId == organizationId;
        };
    }

    private static void validateScope(long tenantId, RoleScope scopeType, long scopeId) {
        switch (scopeType) {
            case PLATFORM -> {
                if (scopeId != 0L) {
                    throw new NexoraException(
                            IamErrorCode.IAM_ROLE_SCOPE_VIOLATION,
                            "平台级分配的 scopeId 必须为 0，实际：" + scopeId);
                }
            }
            case TENANT -> {
                if (scopeId != tenantId) {
                    throw new NexoraException(
                            IamErrorCode.IAM_ROLE_SCOPE_VIOLATION,
                            "租户级分配的 scopeId 必须等于租户标识 " + tenantId + "，实际：" + scopeId);
                }
            }
            case ORGANIZATION -> {
                if (scopeId <= 0L) {
                    throw new NexoraException(
                            IamErrorCode.IAM_ROLE_SCOPE_VIOLATION,
                            "企业级分配必须给出具体企业标识，实际：" + scopeId);
                }
            }
            default -> throw new NexoraException(
                    IamErrorCode.IAM_ROLE_SCOPE_VIOLATION,
                    "不支持的作用域类型：" + scopeType);
        }
    }
}
