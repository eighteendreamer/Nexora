package com.nexora.project.domain.repository;

import com.nexora.project.domain.model.Project;
import com.nexora.project.domain.model.ProjectCode;
import com.nexora.project.domain.model.ProjectQuery;
import com.nexora.project.domain.model.ProjectStatus;
import com.nexora.project.domain.model.ProjectVisibility;
import java.util.List;
import java.util.Optional;

/**
 * 项目仓储。
 *
 * <p><strong>所有方法显式带 {@code tenantId}</strong>，不提供「不带租户查全部」的重载——
 * 否则调用方很容易写出跨租户查询，而这类越权<strong>不会报错</strong>，
 * 只会静默读到别人的数据。这与 M04 / M05 的约定一致。
 *
 * <p><strong>列表查询额外强制 {@link ProjectVisibility}</strong>：可见性是项目查询的
 * <strong>必经条件</strong>，把它做成参数而不是「可选条件」，可以让「忘了带可见性」
 * 在编译期就失败。同理，本接口<strong>不提供不带可见性的 {@code findById}</strong>——
 * 只有 {@code findByIdVisible}（{@code 05-permission-matrix.md} §7.5 规则 2）。
 *
 * <p><strong>可见性过滤必须在 SQL 里完成</strong>（规则 1）：禁止「先查全量再在 Java 里
 * {@code if (!visible)}」——那会让分页的 {@code total} 与条目数不一致、
 * 在两次调用之间产生「项目被转走」的窗口，而且极易漏写。
 *
 * <p><strong>刻意不提供的方法</strong>：
 * <ul>
 *   <li>{@code deleteByProject(...)} / {@code delete(...)}：本模块不提供物理删除
 *       （决策 D3），也不提供「批量清空项目内容」的路径。清理只能通过归档 +
 *       未来的人工数据治理。</li>
 *   <li>{@code findAll()}：任何「查全部项目」的方法都不该存在。</li>
 * </ul>
 */
public interface ProjectRepository {

    /**
     * 按标识查询，并施加可见性过滤。
     *
     * <p>写操作也复用它：这样「可见性 → 归档状态 → 项目角色」的判定顺序天然成立，
     * 不会出现「先判角色后判可见性」而泄露存在性的问题。
     *
     * @param tenantId   租户标识
     * @param projectId  项目标识
     * @param visibility 可见性条件，不可为空
     * @return 项目，不存在或不在可见范围内时为空
     */
    Optional<Project> findByIdVisible(long tenantId, long projectId, ProjectVisibility visibility);

    /**
     * 按编码查询（编码在租户内唯一）。
     *
     * <p>不做可见性过滤：它服务于「编码查重」这类系统判定，
     * 而不是「用户点开某个项目」。用户侧的入口一律走 {@link #findByIdVisible}。
     *
     * @param tenantId 租户标识
     * @param code     项目编码（已归一）
     * @return 项目，不存在时为空
     */
    Optional<Project> findByCode(long tenantId, ProjectCode code);

    /**
     * 按可见性 + 条件分页查询（按最近活跃排序）。
     *
     * @param tenantId   租户标识
     * @param query      查询条件（含分页），不可为空
     * @param visibility 可见性条件，不可为空
     * @return 项目列表
     */
    List<Project> query(long tenantId, ProjectQuery query, ProjectVisibility visibility);

    /**
     * 按可见性 + 条件计数。
     *
     * <p>必须与 {@link #query} 使用<strong>同一组条件</strong>，否则分页的
     * {@code total} 与实际条目数会不一致。这也是 {@code ProjectQuery} 同时承载
     * 分页与过滤条件的原因。
     *
     * @param tenantId   租户标识
     * @param query      查询条件
     * @param visibility 可见性条件
     * @return 总条数
     */
    long count(long tenantId, ProjectQuery query, ProjectVisibility visibility);

    /**
     * 判定某项目是否在可见范围内。
     *
     * <p>用于需要「只要一个布尔」的场景（例如 api 包的调用方），
     * 避免为了判断可见性而把整个聚合读出来。
     *
     * @param tenantId   租户标识
     * @param projectId  项目标识
     * @param visibility 可见性条件
     * @return 可见返回 {@code true}
     */
    boolean isVisible(long tenantId, long projectId, ProjectVisibility visibility);

    /**
     * 保存新项目。
     *
     * @param project 项目（{@code id} 为空）
     * @return 保存后的项目（含生成的标识）
     */
    Project save(Project project);

    /**
     * 乐观锁更新。
     *
     * <p>SQL 形如 {@code UPDATE ... SET version = version + 1 WHERE id = ? AND tenant_id = ?
     * AND version = ?}。<strong>版本递增由库层完成</strong>，聚合携带的
     * {@code version} 是加载时的值——若在 Java 里先递增，事务回滚后内存与库就不一致了。
     *
     * @param project         项目（携带新状态）
     * @param expectedVersion 期望版本（加载时读到的值）
     * @return 更新成功返回 {@code true}；版本不匹配返回 {@code false}
     *         （调用方映射为 {@code PROJECT_CONCURRENT_MODIFICATION}）
     */
    boolean update(Project project, long expectedVersion);

    /**
     * 编码是否已被占用。
     *
     * <p>应用层的检查只为给出可读的 {@code PROJECT_CODE_DUPLICATE}；
     * <strong>真正的唯一性由库层 {@code uk_project_code} 保证</strong>——
     * 并发创建同名编码时，「先查后插」会漏。
     *
     * @param tenantId        租户标识
     * @param code            项目编码
     * @param excludeProjectId 排除的项目标识（更新场景传自身，创建场景传 {@code null}）
     * @return 已存在返回 {@code true}
     */
    boolean existsByCode(long tenantId, ProjectCode code, Long excludeProjectId);

    /**
     * 统计某企业下的项目数（供企业停用前的引用检查）。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param status         状态筛选，可为 {@code null} 表示不过滤
     * @return 项目数
     */
    long countByOrganization(long tenantId, long organizationId, ProjectStatus status);
}
