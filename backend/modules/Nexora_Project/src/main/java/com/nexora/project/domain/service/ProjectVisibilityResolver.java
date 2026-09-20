package com.nexora.project.domain.service;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.iam.api.DataScopeSnapshot;
import com.nexora.project.domain.ProjectErrorCode;
import com.nexora.project.domain.model.ProjectVisibility;

/**
 * 项目可见性解析器：把 M03 的数据范围快照翻译成项目查询的附加条件。
 *
 * <p>这是「业务模块自行拼查询条件」的落地处——M03 明确不生成 SQL 条件，
 * 因为「哪些列是部门列」只有业务模块知道：M06 的部门列是
 * {@code project_member.department_id}，而 M07 的会是别的列，M03 无法同时知道。
 *
 * <p><strong>翻译规则与三条不可违反的边界</strong>（{@code 05-permission-matrix.md} §7）：
 *
 * <table border="1">
 *   <caption>快照 → 可见性</caption>
 *   <tr><th>{@code dataScopeType}</th><th>结果</th><th>说明</th></tr>
 *   <tr><td>{@code ALL}</td><td>{@code ALL}</td><td>无附加条件</td></tr>
 *   <tr><td>{@code ORGANIZATION}（企业列表非空）</td><td>{@code ORGANIZATION}</td>
 *       <td>{@code project.organization_id IN (...)}</td></tr>
 *   <tr><td>{@code ORGANIZATION}（企业列表<strong>为空</strong>）</td><td>{@code ALL}</td>
 *       <td>决策 D8：租户级角色声明了企业范围但没给具体企业，
 *           「企业上下文本身即是范围」，而项目接口上企业上下文恒为 0</td></tr>
 *   <tr><td>{@code DEPARTMENT}</td><td>{@code DEPARTMENT} 或 {@code NONE}</td>
 *       <td>空部门集合视为「看不见任何项目」——部门范围是<strong>收窄</strong>语义，
 *           收窄时遇到空值应指向更严</td></tr>
 *   <tr><td>{@code DEPARTMENT_AND_SUB}</td><td>{@code DEPARTMENT}（见下）</td>
 *       <td><strong>当前退化为「只按直接部门 id」</strong>，见「已知阻塞」</td></tr>
 *   <tr><td>{@code SELF}</td><td>{@code SELF} 或 {@code NONE}</td>
 *       <td>三个分支（成员 / 负责人 / 创建者）由仓储在 SQL 里展开</td></tr>
 *   <tr><td>其它（含 {@code CUSTOM}）</td><td>抛 {@code PROJECT_DATA_SCOPE_UNSUPPORTED}</td>
 *       <td>见下</td></tr>
 *   <tr><td>快照为 {@code null} / 类型为空</td><td>{@code NONE}</td>
 *       <td>调用方主体无效 → 失败方向指向最小可见范围</td></tr>
 * </table>
 *
 * <h2>已知阻塞：部门子树过滤暂不可实现</h2>
 *
 * <p>{@code DEPARTMENT_AND_SUB} 的完整语义是「成员所属部门在指定部门的<strong>子树</strong>内」，
 * 依赖 {@code project_member.department_path} 的物化路径前缀匹配
 * （{@code LIKE '/1/5/%'}）。但查证结论（Q4 / E4）表明：M02 的
 * {@code EmployeeSnapshot} <strong>含 {@code primaryDepartmentId}、不含 {@code path}</strong>，
 * 因此本模块<strong>无法填充</strong> {@code department_path}。
 *
 * <p>本阶段的处理：<strong>只按直接部门 id 过滤</strong>（不展开子树），
 * 并在返回值里明确标注。方向是<strong>可见性收窄</strong>（不会越权），
 * 代价是「我的下级部门参与的项目看不见」——这是「看得少」而不是「看多了」，
 * 是两者中唯一可接受的失败方向。
 *
 * <p><strong>待 M02 补 {@code path} 或改用其它判定方式</strong>（例如让 M02 在部门事件里
 * 直接给出 path）。M06 <strong>不自行给 M02 加字段</strong>——那需要先定方案并评审。
 * 补上之后，本方法只需把返回值换成 {@code ProjectVisibility.departmentPaths(...)}，
 * 库层索引 {@code idx_project_member_dept_path} 已经就位。
 *
 * <h2>为什么未知类型直接抛 403 而不是「当作 ALL」</h2>
 *
 * <p>按 M03 的实现，{@code CUSTOM} 已被折叠为 {@code SELF}（fail-closed），
 * 因此本错误码<strong>当前不可达</strong>。保留这条分支是<strong>防御</strong>：
 * 若将来 M03 真的返回了一个本模块不认识的类型，「当作 ALL」会变成静默的全租户可见，
 * 而抛出 403 会立刻被发现。失败方向必须指向更严。
 */
public class ProjectVisibilityResolver {

    /**
     * 解析可见性。
     *
     * @param tenantId 租户标识（用于错误信息，便于运维定位是哪租户的配置有问题）
     * @param userId   当前用户标识（{@code SELF} 模式下作为账号标识的来源之一）
     * @param scope    数据范围快照，可为 {@code null}（表示拿不到范围 → 不可见任何项目）
     * @return 可见性条件
     * @throws NexoraException 数据范围类型不受支持
     */
    public ProjectVisibility resolve(long tenantId, long userId, DataScopeSnapshot scope) {
        if (scope == null || scope.dataScopeType() == null || scope.dataScopeType().isBlank()) {
            // 拿不到数据范围就当作「什么都看不见」：宁可让用户看不到，也不能让他看到不该看的
            return ProjectVisibility.none();
        }
        return switch (scope.dataScopeType()) {
            case "ALL" -> ProjectVisibility.all();
            case "ORGANIZATION" -> resolveOrganization(scope);
            case "DEPARTMENT" -> resolveDepartment(scope);
            case "DEPARTMENT_AND_SUB" -> resolveDepartmentAndSub(scope);
            case "SELF" -> resolveSelf(userId, scope);
            default -> throw new NexoraException(
                    ProjectErrorCode.PROJECT_DATA_SCOPE_UNSUPPORTED,
                    "租户 " + tenantId + " 的数据范围类型 " + scope.dataScopeType()
                            + " 不受支持（CUSTOM 第一阶段不实现解析）");
        };
    }

    /**
     * {@code ORGANIZATION}：企业列表非空时按企业过滤，空列表视为「本租户全部项目」。
     *
     * <p>空集合的处理是决策 D8，<strong>需评审确认与 M03 的意图一致</strong>：
     * 一个 {@code TENANT_ADMIN} 被授予 {@code ORGANIZATION} 范围但没填企业，
     * 不是想「看不见任何项目」，而是「暂时不限定企业」。若视为 {@code NONE}，
     * 他会在项目列表里看到<strong>空列表且没有任何提示</strong>——
     * 那比越权更难排查（无错误、无日志）。
     *
     * @param scope 数据范围快照
     * @return 可见性条件
     */
    private ProjectVisibility resolveOrganization(DataScopeSnapshot scope) {
        if (scope.organizationIds().isEmpty()) {
            return ProjectVisibility.all();
        }
        return ProjectVisibility.organization(scope.organizationIds());
    }

    /**
     * {@code DEPARTMENT}：按精确部门过滤；空集合视为看不见任何项目。
     *
     * <p>与 {@code ORGANIZATION} 的空集合处理<strong>方向相反</strong>，理由见类注释：
     * 部门范围是收窄语义，收窄时遇到空值应指向更严。
     *
     * @param scope 数据范围快照
     * @return 可见性条件
     */
    private ProjectVisibility resolveDepartment(DataScopeSnapshot scope) {
        if (scope.departmentIds().isEmpty()) {
            return ProjectVisibility.none();
        }
        return ProjectVisibility.departments(scope.departmentIds());
    }

    /**
     * {@code DEPARTMENT_AND_SUB}：<strong>当前退化为「只按直接部门 id」</strong>。
     *
     * <p>完整的子树语义需要 {@code department_path}，而该列当前无法填充（见类注释的
     * 「已知阻塞」）。退化后的行为是<strong>可见性收窄</strong>：
     * 下级部门成员参与的项目看不见，但不会越权。
     *
     * <p>刻意<strong>不</strong>返回 {@code ProjectVisibility.departmentPaths(...)}：
     * 拿不到真实路径时构造出的前缀会匹配不到任何行（等于 {@code NONE}），
     * 那会让「下级部门参与的项目看不见」升级为「所有部门级用户什么都看不见」——
     * 退化到「按直接部门」至少保留了主部门这一层信息。
     *
     * @param scope 数据范围快照
     * @return 可见性条件（{@code DEPARTMENT} 模式）
     */
    private ProjectVisibility resolveDepartmentAndSub(DataScopeSnapshot scope) {
        // TODO(待 M02 补 department.path 或改用其它判定方式)：改为
        //   ProjectVisibility.departmentPaths(前缀列表)，库层索引 idx_project_member_dept_path 已就位。
        //   在 path 可用之前，不假设 M03 的 Javadoc「已展开子树」——查证结论 F2 表明
        //   租户级分配下 M03 返回的是未展开的声明值，按 Javadoc 实现会漏掉子树。
        return resolveDepartment(scope);
    }

    /**
     * {@code SELF}：按本人账号标识过滤。
     *
     * <p>账号标识优先取快照里的 {@code selfUserId}（M03 权威给出），
     * 快照未给时回退到调用方传入的 {@code userId}。两者是同一标识空间
     * （都是 IAM 用户主键，查证结论 Q2），因此回退是安全的。
     *
     * <p>两者都拿不到时返回 {@code NONE}——「未登录」的操作人标识是常量
     * {@code "anonymous"}，它不该参与 {@code created_by} 比较（查证结论 Q1 的建议）。
     * 若放它过去，{@code created_by = 'anonymous'} 会匹配到所有「未登录创建的」记录。
     *
     * @param userId 当前用户标识
     * @param scope  数据范围快照
     * @return 可见性条件
     */
    private ProjectVisibility resolveSelf(long userId, DataScopeSnapshot scope) {
        Long selfUserId = scope.selfUserId();
        if (selfUserId != null && selfUserId > 0) {
            return ProjectVisibility.self(String.valueOf(selfUserId));
        }
        if (userId > 0) {
            return ProjectVisibility.self(String.valueOf(userId));
        }
        return ProjectVisibility.none();
    }
}
