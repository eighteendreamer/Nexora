package com.nexora.project.domain.service;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.iam.api.DataScopeSnapshot;
import com.nexora.project.domain.ProjectErrorCode;
import com.nexora.project.domain.model.ProjectVisibility;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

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
 *   <tr><td>{@code DEPARTMENT_AND_SUB}</td><td>{@code DEPARTMENT_PATH}（拿不到路径时
 *       降级为 {@code DEPARTMENT}）</td>
 *       <td>按部门物化路径前缀匹配，见下</td></tr>
 *   <tr><td>{@code SELF}</td><td>{@code SELF} 或 {@code NONE}</td>
 *       <td>三个分支（成员 / 负责人 / 创建者）由仓储在 SQL 里展开</td></tr>
 *   <tr><td>其它（含 {@code CUSTOM}）</td><td>抛 {@code PROJECT_DATA_SCOPE_UNSUPPORTED}</td>
 *       <td>见下</td></tr>
 *   <tr><td>快照为 {@code null} / 类型为空</td><td>{@code NONE}</td>
 *       <td>调用方主体无效 → 失败方向指向最小可见范围</td></tr>
 * </table>
 *
 * <h2>部门子树：为什么需要「部门标识 → 物化路径」的映射</h2>
 *
 * <p>{@code DEPARTMENT_AND_SUB} 的完整语义是「成员所属部门在指定部门的<strong>子树</strong>内」。
 * 租户级分配下 M03 <strong>不做子树展开</strong>，只返回声明的部门标识，
 * 并在源码注释里写明「由消费方按 path 前缀自行匹配」。
 *
 * <p>而<strong>部门标识本身推不出路径</strong>：部门 5 的路径是 {@code /1/5/}，
 * 其中 {@code /1/} 是父链，只能向 M02 查。因此本类的调用方
 * （{@code ProjectAccessGuard}）把每个根部门的物化路径查好后作为
 * {@code departmentPathById} 传进来，本类保持<strong>纯函数</strong>：
 * 不查库、不依赖 M02，规则可以只靠单测覆盖
 * （{@code 05-permission-matrix.md} §7.4 的方案 D：前导无通配符，走得上
 * {@code idx_project_member_dept_path}）。
 *
 * <p><strong>拿不到某个根部门的路径时按直接部门 id 过滤</strong>（不是返回 {@code NONE}）：
 * 构造不出前缀而返回 {@code DEPARTMENT_PATH} 会匹配不到任何行（等于 {@code NONE}），
 * 把「下级部门参与的项目看不见」升级为「所有部门级用户什么都看不见」——
 * 那是一个静默的空列表。退化到「按直接部门」至少保留了主部门这一层信息，
 * 方向仍然是<strong>可见性收窄</strong>（不会越权）。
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
     * @param tenantId            租户标识（用于错误信息，便于运维定位是哪租户的配置有问题）
     * @param userId              当前用户标识（{@code SELF} 模式下作为账号标识的来源之一）
     * @param scope               数据范围快照，可为 {@code null}（表示拿不到范围 → 不可见任何项目）
     * @param departmentPathById  部门标识 → 物化路径（{@code DEPARTMENT_AND_SUB} 构造前缀用）；
     *                            缺项表示该部门的路径不可得，此时该根部门退化为按 id 过滤。
     *                            可为 {@code null}（等同全部缺项）
     * @return 可见性条件
     * @throws NexoraException 数据范围类型不受支持
     */
    public ProjectVisibility resolve(
            long tenantId,
            long userId,
            DataScopeSnapshot scope,
            Map<Long, String> departmentPathById) {
        if (scope == null || scope.dataScopeType() == null || scope.dataScopeType().isBlank()) {
            // 拿不到数据范围就当作「什么都看不见」：宁可让用户看不到，也不能让他看到不该看的
            return ProjectVisibility.none();
        }
        return switch (scope.dataScopeType()) {
            case "ALL" -> ProjectVisibility.all();
            case "ORGANIZATION" -> resolveOrganization(scope);
            case "DEPARTMENT" -> resolveDepartment(scope);
            case "DEPARTMENT_AND_SUB" -> resolveDepartmentAndSub(scope, departmentPathById);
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
     * {@code DEPARTMENT_AND_SUB}：按部门<strong>物化路径前缀</strong>过滤子树。
     *
     * <p>前缀由根部门的物化路径直接给出（如部门 5 → {@code /1/5/}），
     * 因此匹配 {@code LIKE '/1/5/%'} 能同时命中部门 5 自身（{@code /1/5/}）
     * 与它的子树（{@code /1/5/9/}），且<strong>不会</strong>误命中相邻编号的部门 50
     * （{@code /1/50/}）——这正是尾斜杠必须存在的原因（决策 D82）。
     *
     * <p>拿不到路径的根部门<strong>不参与前缀列表</strong>；一个前缀都构造不出来时
     * 整体退化为「按直接部门 id」（见类注释）。空部门集合仍视为看不见任何项目：
     * 那是「声明了范围但没配值」的配置错误，与「路径拿不到」是两回事。
     *
     * @param scope              数据范围快照
     * @param departmentPathById 部门标识 → 物化路径，可为 {@code null}
     * @return 可见性条件（{@code DEPARTMENT_PATH}，降级时为 {@code DEPARTMENT}／{@code NONE}）
     */
    private ProjectVisibility resolveDepartmentAndSub(
            DataScopeSnapshot scope, Map<Long, String> departmentPathById) {
        if (scope.departmentIds().isEmpty()) {
            return ProjectVisibility.none();
        }
        List<String> prefixes = new ArrayList<>(scope.departmentIds().size());
        for (Long departmentId : scope.departmentIds()) {
            String path = departmentPathById == null ? null : departmentPathById.get(departmentId);
            if (path != null && !path.isBlank()) {
                prefixes.add(withTrailingSlash(path.trim()));
            }
        }
        if (prefixes.isEmpty()) {
            // 一个根部门的路径都拿不到（M02 不可用 / 部门已不存在）：
            // 退化到「按直接部门 id」，而不是返回 NONE——后者会让所有部门级用户
            // 看到一个没有任何提示的空列表
            return resolveDepartment(scope);
        }
        return ProjectVisibility.departmentPaths(prefixes);
    }

    /**
     * 保证路径前缀以 {@code /} 结尾（决策 D82）。
     *
     * <p>M02 的物化路径本身就以 {@code /} 结尾（{@code ^/(\d+/)+$}），
     * 这里再兜一次是因为「少一个斜杠」的后果是<strong>跨部门越权</strong>
     * （{@code /1/5} 会命中 {@code /1/50/}），而这类错误在测试里几乎看不出来。
     *
     * @param path 物化路径
     * @return 以 {@code /} 结尾的路径前缀
     */
    private static String withTrailingSlash(String path) {
        return path.endsWith("/") ? path : path + "/";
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
