package com.nexora.notification.adapter.output.persistence;

import static com.nexora.notification.adapter.output.persistence.entity.table.NotificationWorkflowEntityTableDef.NOTIFICATION_WORKFLOW_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.notification.adapter.output.persistence.entity.NotificationWorkflowEntity;
import com.nexora.notification.adapter.output.persistence.mapper.NotificationWorkflowMapper;
import com.nexora.notification.domain.model.EventCode;
import com.nexora.notification.domain.model.NotificationChannel;
import com.nexora.notification.domain.model.NotificationWorkflow;
import com.nexora.notification.domain.model.TemplateCode;
import com.nexora.notification.domain.repository.NotificationWorkflowRepository;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 工作流仓储实现。
 *
 * <h2>⚠️ {@code channels} 是 PostgreSQL 原生数组列（{@code varchar(16)[]}）</h2>
 * <p>实体上声明了 {@code StringArrayTypeHandler}（{@code @Column(typeHandler = ...)}）——
 * <strong>不指定它会在真实数据库上直接失败</strong>
 * （{@code varchar} 不能隐式转 {@code varchar[]}）。
 *
 * <p>⚠️ 本类做 {@code String[]} ↔ {@code List<NotificationChannel>} 的转换，
 * 转换时走 {@link NotificationChannel#parse} —— <strong>不自己写 {@code valueOf}</strong>：
 * 那会让「渠道名的解析规则」出现第二份实现（大小写、空白都不一致）。
 */
@Repository
public class NotificationWorkflowRepositoryImpl implements NotificationWorkflowRepository {

    private final NotificationWorkflowMapper notificationWorkflowMapper;

    /**
     * 构造。
     *
     * @param notificationWorkflowMapper 工作流 Mapper
     */
    public NotificationWorkflowRepositoryImpl(NotificationWorkflowMapper notificationWorkflowMapper) {
        this.notificationWorkflowMapper = notificationWorkflowMapper;
    }

    @Override
    public Optional<NotificationWorkflow> findById(long tenantId, long id) {
        NotificationWorkflowEntity entity =
                notificationWorkflowMapper.selectOneByQuery(
                        QueryWrapper.create()
                                .where(NOTIFICATION_WORKFLOW_ENTITY.ID.eq(id))
                                .and(NOTIFICATION_WORKFLOW_ENTITY.TENANT_ID.eq(tenantId)));
        return Optional.ofNullable(entity).map(NotificationWorkflowRepositoryImpl::toDomain);
    }

    @Override
    public Optional<NotificationWorkflow> findByEventCode(long tenantId, EventCode eventCode) {
        NotificationWorkflowEntity entity =
                notificationWorkflowMapper.selectOneByQuery(
                        QueryWrapper.create()
                                .where(NOTIFICATION_WORKFLOW_ENTITY.EVENT_CODE.eq(eventCode.value()))
                                .and(NOTIFICATION_WORKFLOW_ENTITY.TENANT_ID.eq(tenantId)));
        return Optional.ofNullable(entity).map(NotificationWorkflowRepositoryImpl::toDomain);
    }

    @Override
    public List<NotificationWorkflow> listByTemplateCode(long tenantId, TemplateCode templateCode) {
        List<NotificationWorkflowEntity> entities =
                notificationWorkflowMapper.selectListByQuery(
                        QueryWrapper.create()
                                .where(NOTIFICATION_WORKFLOW_ENTITY.TENANT_ID.eq(tenantId))
                                .and(NOTIFICATION_WORKFLOW_ENTITY.TEMPLATE_CODE.eq(templateCode.value()))
                                .orderBy(NOTIFICATION_WORKFLOW_ENTITY.ID.asc()));
        return entities.stream().map(NotificationWorkflowRepositoryImpl::toDomain).toList();
    }

    @Override
    public PageSlice<NotificationWorkflow> list(long tenantId, int page, int pageSize) {
        // ⚠️ 计数与列表用**同一组条件**
        long total =
                notificationWorkflowMapper.selectCountByQuery(
                        QueryWrapper.create().where(NOTIFICATION_WORKFLOW_ENTITY.TENANT_ID.eq(tenantId)));
        List<NotificationWorkflowEntity> entities =
                notificationWorkflowMapper.selectListByQuery(
                        QueryWrapper.create()
                                .where(NOTIFICATION_WORKFLOW_ENTITY.TENANT_ID.eq(tenantId))
                                .orderBy(
                                        NOTIFICATION_WORKFLOW_ENTITY.CREATED_AT.desc(),
                                        NOTIFICATION_WORKFLOW_ENTITY.ID.desc())
                                .limit((page - 1) * pageSize, pageSize));
        return new PageSlice<>(
                entities.stream().map(NotificationWorkflowRepositoryImpl::toDomain).toList(),
                total, page, pageSize);
    }

    @Override
    public NotificationWorkflow insert(NotificationWorkflow workflow) {
        NotificationWorkflowEntity entity = toEntity(workflow);
        notificationWorkflowMapper.insert(entity);
        // ⚠️ 回填主键（MEMORY.md 2.11）
        return toDomain(entity);
    }

    @Override
    public Optional<NotificationWorkflow> updateWithVersion(NotificationWorkflow workflow) {
        if (workflow.id() == null) {
            throw new IllegalArgumentException("乐观锁更新必须携带工作流标识（id 不能为空）");
        }
        long expectedVersion = workflow.version();
        NotificationWorkflowEntity entity = toEntity(workflow);
        entity.setVersion(expectedVersion + 1);

        QueryWrapper wrapper =
                QueryWrapper.create()
                        .where(NOTIFICATION_WORKFLOW_ENTITY.ID.eq(workflow.id()))
                        .and(NOTIFICATION_WORKFLOW_ENTITY.TENANT_ID.eq(workflow.tenantId()))
                        .and(NOTIFICATION_WORKFLOW_ENTITY.VERSION.eq(expectedVersion));
        int rows = notificationWorkflowMapper.updateByQuery(entity, false, wrapper);
        return rows == 0 ? Optional.empty() : Optional.of(toDomain(entity));
    }

    /**
     * 实体 → 领域。
     *
     * @param entity 实体
     * @return 聚合
     */
    private static NotificationWorkflow toDomain(NotificationWorkflowEntity entity) {
        List<NotificationChannel> channels =
                Arrays.stream(entity.getChannels()).map(NotificationChannel::parse).toList();
        return NotificationWorkflow.restore(
                entity.getId(),
                entity.getTenantId(),
                new EventCode(entity.getEventCode()),
                new TemplateCode(entity.getTemplateCode()),
                channels,
                // ⚠️ null → 空列表（列是 NOT NULL DEFAULT '{}'，但**旧 jar 写的行**或
                //    手工 SQL 可能留 null）—— 让「没有收件人」只有一种表示法。
                entity.getRecipientUserIds() == null
                        ? List.of()
                        : Arrays.asList(entity.getRecipientUserIds()),
                Boolean.TRUE.equals(entity.getEnabled()),
                entity.getCreatedBy(),
                entity.getCreatedAt(),
                entity.getUpdatedBy(),
                entity.getUpdatedAt(),
                entity.getVersion() == null ? 0L : entity.getVersion());
    }

    /**
     * 领域 → 实体。
     *
     * @param workflow 聚合
     * @return 实体
     */
    private static NotificationWorkflowEntity toEntity(NotificationWorkflow workflow) {
        NotificationWorkflowEntity entity = new NotificationWorkflowEntity();
        entity.setId(workflow.id());
        entity.setTenantId(workflow.tenantId());
        entity.setEventCode(workflow.eventCode().value());
        entity.setTemplateCode(workflow.templateCode().value());
        // ⚠️ 落库用枚举名（与库层 ck_..._channels_valid 的取值清单一致）
        entity.setChannels(
                workflow.channels().stream().map(NotificationChannel::name).toArray(String[]::new));
        // ⚠️ 空列表也要写空数组（`{}`）—— 不写会让这一列在 UPDATE 里被**跳过**
        //    （ignoreNulls）→ 收件人被**静默清不掉**。
        entity.setRecipientUserIds(workflow.recipientUserIds().toArray(Long[]::new));
        entity.setEnabled(workflow.enabled());
        entity.setVersion(workflow.version());
        entity.setCreatedBy(workflow.createdBy());
        entity.setCreatedAt(workflow.createdAt());
        entity.setUpdatedBy(workflow.updatedBy());
        entity.setUpdatedAt(workflow.updatedAt());
        return entity;
    }
}
