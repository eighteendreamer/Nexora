package com.nexora.organization.domain.repository;

import com.nexora.organization.domain.model.Position;
import com.nexora.organization.domain.model.PositionCode;
import com.nexora.organization.domain.model.PositionStatus;
import java.util.List;
import java.util.Optional;

/**
 * 岗位仓储。
 *
 * <p>与部门一样强制双层隔离：所有查询都必须同时携带 {@code tenantId} 与
 * {@code organizationId}。
 */
public interface PositionRepository {

    /**
     * 保存岗位（新增或更新）。
     *
     * @param position 岗位聚合
     * @return 保存后的岗位，已回填主键
     */
    Position save(Position position);

    /**
     * 按租户、企业与主键查询。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param positionId     岗位标识
     * @return 岗位，不存在时为空
     */
    Optional<Position> findById(long tenantId, long organizationId, long positionId);

    /**
     * 判断编码在企业内是否已被占用。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param code           岗位编码
     * @return 已存在返回 {@code true}
     */
    boolean existsByCode(long tenantId, long organizationId, PositionCode code);

    /**
     * 查询企业下的岗位。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param status         状态筛选，为 {@code null} 表示不筛选
     * @return 岗位列表
     */
    List<Position> findByOrganization(long tenantId, long organizationId, PositionStatus status);

    /**
     * 统计企业下的岗位总数。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @return 岗位总数
     */
    long countByOrganization(long tenantId, long organizationId);
}
