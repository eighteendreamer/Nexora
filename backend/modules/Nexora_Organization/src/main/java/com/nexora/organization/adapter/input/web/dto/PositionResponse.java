package com.nexora.organization.adapter.input.web.dto;

import com.nexora.organization.domain.model.Position;
import java.time.Instant;

/**
 * 岗位响应。
 *
 * @param id          岗位标识
 * @param code        岗位编码
 * @param name        岗位名称
 * @param level       职级，可为空
 * @param description 描述，可为空
 * @param status      岗位状态
 * @param createdAt   创建时间
 * @param updatedAt   更新时间
 */
public record PositionResponse(
        Long id,
        String code,
        String name,
        Integer level,
        String description,
        String status,
        Instant createdAt,
        Instant updatedAt) {

    /**
     * 由领域对象转换。
     *
     * @param position 岗位聚合
     * @return 响应 DTO
     */
    public static PositionResponse from(Position position) {
        return new PositionResponse(
                position.getId(),
                position.getCode().value(),
                position.getName().value(),
                position.getLevel(),
                position.getDescription(),
                position.getStatus().name(),
                position.getCreatedAt(),
                position.getUpdatedAt());
    }
}
