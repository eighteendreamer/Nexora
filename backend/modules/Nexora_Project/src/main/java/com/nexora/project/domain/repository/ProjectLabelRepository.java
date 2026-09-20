package com.nexora.project.domain.repository;

import com.nexora.project.domain.model.LabelCode;
import com.nexora.project.domain.model.ProjectLabel;
import java.util.List;
import java.util.Optional;

/**
 * 项目标签仓储。
 *
 * <p>「按项目聚合」的标准 CRUD。{@link #findById} <strong>必须同时给出 {@code projectId}</strong>：
 * 顺带确认这个标签确实属于该项目与当前租户（标签是<strong>项目内私有</strong>的，
 * 决策 D29，因此项目标识是它的一部分身份，而不是可选的过滤条件）。
 *
 * <p>所有方法显式带 {@code tenantId}，不提供「不带租户查全部」的重载。
 */
public interface ProjectLabelRepository {

    /**
     * 查某项目的全部标签（按排序序号）。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @return 标签列表
     */
    List<ProjectLabel> findByProject(long tenantId, long projectId);

    /**
     * 按标识查询（必须带项目标识）。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @param labelId   标签标识
     * @return 标签，不存在或不属于该项目时为空
     */
    Optional<ProjectLabel> findById(long tenantId, long projectId, long labelId);

    /**
     * 标签编码在该项目内是否已存在。
     *
     * <p>应用层的检查只为给出可读的 {@code PROJECT_LABEL_CODE_DUPLICATE}；
     * <strong>真正的唯一性由库层 {@code uk_project_label} 保证</strong>——
     * 并发创建同编码时，「先查后插」会漏。
     *
     * @param tenantId      租户标识
     * @param projectId     项目标识
     * @param code          标签编码
     * @param excludeLabelId 排除的标签标识（更新场景传自身，创建场景传 {@code null}）
     * @return 已存在返回 {@code true}
     */
    boolean existsByCode(long tenantId, long projectId, LabelCode code, Long excludeLabelId);

    /**
     * 保存标签（不存在则插入，存在则更新）。
     *
     * @param label 标签
     * @return 保存后的标签
     */
    ProjectLabel save(ProjectLabel label);

    /**
     * 删除标签。
     *
     * <p>只删自己的定义。M08 引用了该标签怎么办——M06 <strong>不检查</strong>
     * （依赖方向禁止）。M08 应订阅 {@code ProjectLabelChangedEvent} 并自行告警。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @param labelId   标签标识
     * @return 删除成功返回 {@code true}
     */
    boolean delete(long tenantId, long projectId, long labelId);
}
