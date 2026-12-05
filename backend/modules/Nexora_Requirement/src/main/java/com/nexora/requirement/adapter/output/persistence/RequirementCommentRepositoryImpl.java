package com.nexora.requirement.adapter.output.persistence;

import static com.nexora.requirement.adapter.output.persistence.entity.table.RequirementCommentEntityTableDef.REQUIREMENT_COMMENT_ENTITY;

import com.mybatisflex.core.paginate.Page;
import com.mybatisflex.core.query.QueryMethods;
import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.requirement.adapter.output.persistence.entity.RequirementCommentEntity;
import com.nexora.requirement.adapter.output.persistence.mapper.RequirementCommentMapper;
import com.nexora.requirement.domain.model.CommentContent;
import com.nexora.requirement.domain.model.RequirementComment;
import com.nexora.requirement.domain.repository.RequirementCommentRepository;
import java.time.Instant;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * 需求评论仓储实现（MyBatis-Flex）。
 *
 * <p>所有方法都带 {@code tenant_id}（与 M04 / M05 / M06 的约定一致），
 * 不提供「不带租户查全部」的重载。
 *
 * <p><strong>软删除</strong>：{@link #softDelete} 只改 {@code deleted_at} / {@code deleted_by}，
 * 并额外要求 {@code deleted_at IS NULL}——于是重复删除返回 0 行（调用方映射为 409），
 * 而不是把删除时间覆盖成「最后一次删除的时间」。
 *
 * <p><strong>列表按 {@code COALESCE(parent_comment_id, id)} 分组</strong>
 * （{@code 02-domain-model.md} §4.3）：顶层评论的 {@code parent_comment_id} 为
 * {@code null}，用自身 id 作为分组键；回复用它指向的顶层评论 id 作为分组键。
 * 同一分组内按 {@code created_at ASC} 排序，于是「顶层评论 + 它的所有回复」自然相邻。
 *
 * <p>{@link #findById} <strong>刻意不排除已软删除的行</strong>：命令服务需要用它区分
 * 「不存在」（404）与「已删除」（409），两者的错误码不同。
 */
@Repository
public class RequirementCommentRepositoryImpl implements RequirementCommentRepository {

    private final RequirementCommentMapper requirementCommentMapper;
    private final JdbcTemplate jdbcTemplate;

    /**
     * 构造仓储实现。
     *
     * @param requirementCommentMapper 评论 Mapper
     * @param jdbcTemplate             JDBC 模板（用于 GROUP BY 批量聚合计数）
     */
    public RequirementCommentRepositoryImpl(
            RequirementCommentMapper requirementCommentMapper, JdbcTemplate jdbcTemplate) {
        this.requirementCommentMapper = requirementCommentMapper;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public RequirementComment insert(RequirementComment comment) {
        RequirementCommentEntity entity = toEntity(comment);
        requirementCommentMapper.insert(entity);
        return toDomain(entity);
    }

    @Override
    public int softDelete(long tenantId, long id, String operatorId, Instant at) {
        RequirementCommentEntity patch = new RequirementCommentEntity();
        patch.setDeletedAt(at);
        patch.setDeletedBy(operatorId);
        QueryWrapper wrapper = QueryWrapper.create()
                .where(REQUIREMENT_COMMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(REQUIREMENT_COMMENT_ENTITY.ID.eq(id))
                // 已删除的行不再参与更新：影响 0 行 → 调用方给出
                // REQUIREMENT_COMMENT_DELETED（409），而不是「静默成功」
                .and(REQUIREMENT_COMMENT_ENTITY.DELETED_AT.isNull());
        return requirementCommentMapper.updateByQuery(patch, true, wrapper);
    }

    @Override
    public Optional<RequirementComment> findById(long tenantId, long id) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(REQUIREMENT_COMMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(REQUIREMENT_COMMENT_ENTITY.ID.eq(id));
        return Optional.ofNullable(requirementCommentMapper.selectOneByQuery(wrapper))
                .map(RequirementCommentRepositoryImpl::toDomain);
    }

    @Override
    public PageSlice<RequirementComment> listByRequirement(
            long tenantId, long requirementId, int pageNumber, int pageSize) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(REQUIREMENT_COMMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(REQUIREMENT_COMMENT_ENTITY.REQUIREMENT_ID.eq(requirementId))
                // 软删除的行不出现在列表里（它的存在只为让「该评论已删除」这个
                // 占位可以被渲染，那由 findById 承担）
                .and(REQUIREMENT_COMMENT_ENTITY.DELETED_AT.isNull())
                .orderBy(
                        QueryMethods.coalesce(
                                REQUIREMENT_COMMENT_ENTITY.PARENT_COMMENT_ID,
                                REQUIREMENT_COMMENT_ENTITY.ID).asc(),
                        REQUIREMENT_COMMENT_ENTITY.CREATED_AT.asc(),
                        REQUIREMENT_COMMENT_ENTITY.ID.asc());
        // paginate 的 count 查询会自动去掉 ORDER BY（MyBatis-Flex 默认开启
        // optimizeCountQuery），因此按函数列排序不会让计数语句变成非法 SQL
        Page<RequirementCommentEntity> page =
                requirementCommentMapper.paginate(pageNumber, pageSize, wrapper);
        List<RequirementComment> comments = page.getRecords().stream()
                .map(RequirementCommentRepositoryImpl::toDomain)
                .toList();
        return new PageSlice<>(comments, page.getTotalRow(), pageNumber, pageSize);
    }

    @Override
    public Map<Long, Long> countByRequirements(long tenantId, Collection<Long> requirementIds) {
        if (requirementIds == null || requirementIds.isEmpty()) {
            return Map.of();
        }
        String placeholders = String.join(",", Collections.nCopies(requirementIds.size(), "?"));
        Object[] args = new Object[requirementIds.size() + 1];
        args[0] = tenantId;
        int idx = 1;
        for (Long id : requirementIds) {
            args[idx++] = id;
        }
        Map<Long, Long> counts = new LinkedHashMap<>();
        jdbcTemplate.query(
                "SELECT requirement_id, COUNT(*) AS cnt FROM project.requirement_comment"
                        + " WHERE tenant_id = ? AND deleted_at IS NULL"
                        + " AND requirement_id IN (" + placeholders + ")"
                        + " GROUP BY requirement_id",
                rs -> {
                    counts.put(rs.getLong("requirement_id"), rs.getLong("cnt"));
                },
                args);
        return counts;
    }

    private static RequirementCommentEntity toEntity(RequirementComment comment) {
        RequirementCommentEntity entity = new RequirementCommentEntity();
        entity.setId(comment.id());
        entity.setTenantId(comment.tenantId());
        entity.setRequirementId(comment.requirementId());
        entity.setContent(comment.content().value());
        entity.setParentCommentId(comment.parentCommentId());
        entity.setCreatedAt(comment.createdAt());
        entity.setCreatedBy(comment.createdBy());
        entity.setDeletedAt(comment.deletedAt());
        entity.setDeletedBy(comment.deletedBy());
        return entity;
    }

    private static RequirementComment toDomain(RequirementCommentEntity entity) {
        return new RequirementComment(
                entity.getId(),
                entity.getTenantId() == null ? 0L : entity.getTenantId(),
                entity.getRequirementId() == null ? 0L : entity.getRequirementId(),
                new CommentContent(entity.getContent()),
                entity.getParentCommentId(),
                entity.getCreatedAt(),
                entity.getCreatedBy(),
                entity.getDeletedAt(),
                entity.getDeletedBy());
    }
}
