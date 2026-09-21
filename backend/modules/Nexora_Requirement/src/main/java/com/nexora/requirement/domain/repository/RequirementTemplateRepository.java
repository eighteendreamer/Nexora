package com.nexora.requirement.domain.repository;

import com.nexora.requirement.domain.model.RequirementTemplate;
import java.util.List;
import java.util.Optional;

/**
 * 需求模板仓储。
 *
 * <p>所有方法显式带 {@code tenantId}，不提供「不带租户查全部」的重载。
 *
 * <p><strong>唯一性由两个部分唯一索引保证</strong>（决策 D37）：
 * {@code uk_requirement_template_project}（{@code WHERE project_id IS NOT NULL}）与
 * {@code uk_requirement_template_tenant}（{@code WHERE project_id IS NULL}）。
 * 仓储在插入 / 更新时若撞上唯一索引，应映射为
 * {@code REQUIREMENT_TEMPLATE_NAME_CONFLICT}（409），而不是让数据库异常冒到 HTTP 层。
 */
public interface RequirementTemplateRepository {

    /**
     * 插入模板。
     *
     * @param template 模板（{@code id} 为空）
     * @return 插入后的模板（含生成的标识）
     */
    RequirementTemplate insert(RequirementTemplate template);

    /**
     * 乐观锁更新。
     *
     * @param template        模板（携带新内容）
     * @param expectedVersion 期望版本
     * @return 更新成功返回 {@code true}；版本不匹配返回 {@code false}
     */
    boolean update(RequirementTemplate template, long expectedVersion);

    /**
     * 物理删除模板。
     *
     * <p>模板与需求没有「属于」关系，删除它不影响任何已创建的需求
     * （需求只复制了默认值，不引用模板）。因此模板是少数允许物理删除的聚合。
     *
     * @param tenantId 租户标识
     * @param id       模板标识
     * @return 影响行数（0 表示模板不存在）
     */
    int delete(long tenantId, long id);

    /**
     * 按标识查询。
     *
     * @param tenantId 租户标识
     * @param id       模板标识
     * @return 模板，不存在时为空
     */
    Optional<RequirementTemplate> findById(long tenantId, long id);

    /**
     * 可用的模板：项目级（该项目）+ 租户级（{@code projectId} 为空），且 {@code enabled = true}。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识，可为 {@code null}（只列租户级模板）
     * @return 模板列表
     */
    List<RequirementTemplate> listAvailable(long tenantId, Long projectId);
}
