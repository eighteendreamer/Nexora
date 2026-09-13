package com.nexora.organization.adapter.input.web.dto;

import com.nexora.organization.domain.model.Team;
import java.time.Instant;

/**
 * 团队响应。
 *
 * @param id          团队标识
 * @param code        团队编码
 * @param name        团队名称
 * @param description 描述，可为空
 * @param status      团队状态
 * @param createdAt   创建时间
 * @param updatedAt   更新时间
 */
public record TeamResponse(
        Long id,
        String code,
        String name,
        String description,
        String status,
        Instant createdAt,
        Instant updatedAt) {

    /**
     * 由领域对象转换。
     *
     * @param team 团队聚合
     * @return 响应 DTO
     */
    public static TeamResponse from(Team team) {
        return new TeamResponse(
                team.getId(),
                team.getCode().value(),
                team.getName().value(),
                team.getDescription(),
                team.getStatus().name(),
                team.getCreatedAt(),
                team.getUpdatedAt());
    }
}
