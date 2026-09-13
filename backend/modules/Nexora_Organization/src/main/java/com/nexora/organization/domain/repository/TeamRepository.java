package com.nexora.organization.domain.repository;

import com.nexora.organization.domain.model.Team;
import com.nexora.organization.domain.model.TeamCode;
import com.nexora.organization.domain.model.TeamStatus;
import java.util.List;
import java.util.Optional;

/**
 * 团队仓储。
 *
 * <p>与部门一样强制双层隔离：所有查询都必须同时携带 {@code tenantId} 与
 * {@code organizationId}。
 */
public interface TeamRepository {

    /**
     * 保存团队（新增或更新）。
     *
     * @param team 团队聚合
     * @return 保存后的团队，已回填主键
     */
    Team save(Team team);

    /**
     * 按租户、企业与主键查询。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param teamId         团队标识
     * @return 团队，不存在时为空
     */
    Optional<Team> findById(long tenantId, long organizationId, long teamId);

    /**
     * 判断编码在企业内是否已被占用。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param code           团队编码
     * @return 已存在返回 {@code true}
     */
    boolean existsByCode(long tenantId, long organizationId, TeamCode code);

    /**
     * 查询企业下的团队。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param status         状态筛选，为 {@code null} 表示不筛选
     * @return 团队列表
     */
    List<Team> findByOrganization(long tenantId, long organizationId, TeamStatus status);

    /**
     * 统计企业下的团队总数。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @return 团队总数
     */
    long countByOrganization(long tenantId, long organizationId);
}
