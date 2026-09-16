package com.nexora.iam.infrastructure;

import com.nexora.iam.domain.model.RoleScope;
import java.util.List;

/**
 * IAM 权限点与内置角色目录。
 *
 * <p>对应 {@code 05-permission-matrix.md} §2、§3.2、§4。
 *
 * <p><strong>为什么权限点是代码常量而不是数据库配置</strong>：权限点由各业务模块
 * 声明、随发布更新（{@code 01-module-design.md} §3.3）。若让租户在库里自定义，
 * 会出现「同码不同义」——同一个 {@code project:create} 在不同租户下含义不同，
 * 审计与排障将无法对齐。因此这里是唯一可信来源，启动时幂等同步进
 * {@code iam_permission} 表供角色配置界面选择。
 *
 * <p>其它模块的权限点（{@code tenant:*} / {@code organization:*} 等）不在此列，
 * 由启动初始化器扫描 {@code @RequiresPermission} 注解自动收集。
 */
public final class IamPermissionCatalog {

    /**
     * 权限点定义。
     *
     * @param code        权限编码
     * @param description 说明
     * @param highRisk    是否高危（授予与使用均需二次确认）
     */
    public record PermissionPoint(String code, String description, boolean highRisk) {
    }

    /**
     * 内置角色定义。
     *
     * @param code               角色编码
     * @param name               角色名称
     * @param scope              作用域
     * @param description        描述
     * @param iamPermissions     默认获得的 {@code iam:*} 权限点
     * @param crossModulePrefixes 默认获得的跨模块权限点匹配串。按 {@code code.startsWith(entry)}
     *                            匹配，因此既可以写前缀（{@code tenant:} 表示该模块全部权限点），
     *                            也可以写完整编码（{@code system:menu:view} 表示只给这一个）
     */
    public record BuiltInRoleDefinition(
            String code,
            String name,
            RoleScope scope,
            String description,
            List<String> iamPermissions,
            List<String> crossModulePrefixes) {
    }

    /** 本模块的权限点（{@code 05-permission-matrix.md} §2）。 */
    public static final List<PermissionPoint> PERMISSION_POINTS =
            List.of(
                    new PermissionPoint("iam:user:view", "查看用户列表与详情", false),
                    new PermissionPoint("iam:user:manage", "创建 / 修改 / 禁用 / 启用 / 解锁用户", false),
                    new PermissionPoint("iam:user:reset-password", "重置他人密码", true),
                    new PermissionPoint("iam:role:view", "查看角色、权限点与菜单", false),
                    new PermissionPoint(
                            "iam:role:manage",
                            "创建 / 修改 / 删除角色，配置权限点与菜单，变更角色继承",
                            true),
                    new PermissionPoint("iam:role:assign", "为用户授予 / 撤销角色（含数据范围）", true));

    private static final List<String> ALL_IAM =
            PERMISSION_POINTS.stream().map(PermissionPoint::code).toList();

    private static final List<String> TENANT_LEVEL_CROSS =
            List.of("tenant:", "organization:", "system:config:", "system:dictionary:",
                    "system:custom-field:", "system:menu:view");
    private static final List<String> ORG_LEVEL_CROSS = List.of("organization:");

    /**
     * 内置角色（{@code 05-permission-matrix.md} §3.2 与 §4）。
     *
     * <p>跨模块匹配是**第一阶段的默认授权**：新租户的所有者若拿不到
     * {@code tenant:*} / {@code organization:*} / {@code system:config:*}，
     * 装好系统后什么都做不了。
     *
     * <p><strong>新增模块时必须同步这里</strong>：权限点由各模块声明、由本模块统一注册，
     * 但「哪些角色默认拿到它」是本模块的事。只加 {@code @RequiresPermission}
     * 而没同步本表，会出现「权限点注册了但没人有」——**不报错**，
     * 只是平台管理员进不去新模块的管理页。`IamPermissionCatalogTest` 会守住这条。
     * 平台模板（{@code tenant_id = 0}）在启动时建立，新租户创建时复制一份到自己名下。
     */
    public static final List<BuiltInRoleDefinition> BUILT_IN_ROLES =
            List.of(
                    new BuiltInRoleDefinition(
                            "PLATFORM_ADMIN",
                            "平台管理员",
                            RoleScope.PLATFORM,
                            "平台运营方，拥有全部权限",
                            ALL_IAM,
                            List.of("tenant:", "organization:", "iam:", "system:")),
                    new BuiltInRoleDefinition(
                            "TENANT_OWNER",
                            "租户所有者",
                            RoleScope.TENANT,
                            "租户所有者，可管理租户内全部资源与授权",
                            List.of(
                                    "iam:user:view",
                                    "iam:user:manage",
                                    "iam:user:reset-password",
                                    "iam:role:view",
                                    "iam:role:manage",
                                    "iam:role:assign"),
                            TENANT_LEVEL_CROSS),
                    new BuiltInRoleDefinition(
                            "TENANT_ADMIN",
                            "租户管理员",
                            RoleScope.TENANT,
                            "租户管理员，可管理用户与授权，不可管理角色定义",
                            List.of(
                                    "iam:user:view",
                                    "iam:user:manage",
                                    "iam:role:view",
                                    "iam:role:assign"),
                            TENANT_LEVEL_CROSS),
                    new BuiltInRoleDefinition(
                            "TENANT_MEMBER",
                            "租户成员",
                            RoleScope.TENANT,
                            "租户普通成员，仅只读",
                            List.of(),
                            List.of()),
                    new BuiltInRoleDefinition(
                            "ORG_OWNER",
                            "企业所有者",
                            RoleScope.ORGANIZATION,
                            "企业所有者，可管理本企业人员与授权",
                            List.of(
                                    "iam:user:view",
                                    "iam:user:manage",
                                    "iam:role:view",
                                    "iam:role:assign"),
                            ORG_LEVEL_CROSS),
                    new BuiltInRoleDefinition(
                            "ORG_ADMIN",
                            "企业管理员",
                            RoleScope.ORGANIZATION,
                            "企业管理员（HR / 行政），可管理本企业人员",
                            List.of("iam:user:view", "iam:user:manage", "iam:role:view"),
                            ORG_LEVEL_CROSS),
                    new BuiltInRoleDefinition(
                            "ORG_MEMBER",
                            "企业成员",
                            RoleScope.ORGANIZATION,
                            "企业普通成员，仅只读",
                            List.of(),
                            List.of()));

    private IamPermissionCatalog() {
    }
}
