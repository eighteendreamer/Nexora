package com.nexora.notification.adapter.output.persistence;

import static com.nexora.notification.adapter.output.persistence.entity.table.NotificationTemplateEntityTableDef.NOTIFICATION_TEMPLATE_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.notification.adapter.output.persistence.entity.NotificationTemplateEntity;
import com.nexora.notification.adapter.output.persistence.mapper.NotificationTemplateMapper;
import com.nexora.notification.domain.model.NotificationTemplate;
import com.nexora.notification.domain.model.TemplateCode;
import com.nexora.notification.domain.repository.NotificationTemplateRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 模板仓储实现。
 *
 * <p>⚠️ <strong>所有查询都在 SQL 里带 {@code tenant_id}</strong> —— 不靠应用层过滤。
 * 判据（{@code MEMORY.md} 4.10）：应用层过滤会被某一次忘记调用而失效，
 * 而 SQL 里的条件<strong>只要写了就在</strong>。
 *
 * <p>⚠️ <strong>没有物理删除</strong>：接口形状就没有 {@code delete}（{@code 04} §六）。
 */
@Repository
public class NotificationTemplateRepositoryImpl implements NotificationTemplateRepository {

    private final NotificationTemplateMapper notificationTemplateMapper;

    /**
     * 构造。
     *
     * @param notificationTemplateMapper 模板 Mapper
     */
    public NotificationTemplateRepositoryImpl(NotificationTemplateMapper notificationTemplateMapper) {
        this.notificationTemplateMapper = notificationTemplateMapper;
    }

    @Override
    public Optional<NotificationTemplate> findById(long tenantId, long id) {
        NotificationTemplateEntity entity =
                notificationTemplateMapper.selectOneByQuery(
                        QueryWrapper.create()
                                .where(NOTIFICATION_TEMPLATE_ENTITY.ID.eq(id))
                                .and(NOTIFICATION_TEMPLATE_ENTITY.TENANT_ID.eq(tenantId)));
        return Optional.ofNullable(entity).map(NotificationTemplateRepositoryImpl::toDomain);
    }

    @Override
    public Optional<NotificationTemplate> findByCode(long tenantId, TemplateCode code) {
        NotificationTemplateEntity entity =
                notificationTemplateMapper.selectOneByQuery(
                        QueryWrapper.create()
                                .where(NOTIFICATION_TEMPLATE_ENTITY.CODE.eq(code.value()))
                                .and(NOTIFICATION_TEMPLATE_ENTITY.TENANT_ID.eq(tenantId)));
        return Optional.ofNullable(entity).map(NotificationTemplateRepositoryImpl::toDomain);
    }

    @Override
    public PageSlice<NotificationTemplate> list(
            long tenantId, boolean enabledOnly, int page, int pageSize) {
        // ⚠️ 计数与列表用**同一组条件**（否则「列表 3 条、总数 10 条」）
        //    两次都新建 wrapper —— selectCountByQuery 会临时改写查询列
        long total = notificationTemplateMapper.selectCountByQuery(filter(tenantId, enabledOnly));
        List<NotificationTemplateEntity> entities =
                notificationTemplateMapper.selectListByQuery(
                        filter(tenantId, enabledOnly)
                                // ⚠️ id 参与排序：给同一 created_at 一个稳定顺序，
                                //    否则分页时它们可能重复或遗漏
                                .orderBy(
                                        NOTIFICATION_TEMPLATE_ENTITY.CREATED_AT.desc(),
                                        NOTIFICATION_TEMPLATE_ENTITY.ID.desc())
                                .limit((page - 1) * pageSize, pageSize));
        return new PageSlice<>(
                entities.stream().map(NotificationTemplateRepositoryImpl::toDomain).toList(),
                total, page, pageSize);
    }

    @Override
    public NotificationTemplate insert(NotificationTemplate template) {
        NotificationTemplateEntity entity = toEntity(template);
        notificationTemplateMapper.insert(entity);
        // ⚠️ 回填主键（MEMORY.md 2.11：调用方拿这个返回值要能继续干活）
        return toDomain(entity);
    }

    @Override
    public Optional<NotificationTemplate> updateWithVersion(NotificationTemplate template) {
        if (template.id() == null) {
            throw new IllegalArgumentException("乐观锁更新必须携带模板标识（id 不能为空）");
        }
        long expectedVersion = template.version();
        NotificationTemplateEntity entity = toEntity(template);
        entity.setVersion(expectedVersion + 1);

        QueryWrapper wrapper =
                QueryWrapper.create()
                        .where(NOTIFICATION_TEMPLATE_ENTITY.ID.eq(template.id()))
                        .and(NOTIFICATION_TEMPLATE_ENTITY.TENANT_ID.eq(template.tenantId()))
                        .and(NOTIFICATION_TEMPLATE_ENTITY.VERSION.eq(expectedVersion));
        // ⚠️ ignoreNulls = false：把**全部**列写进去（本表没有「不该被覆盖」的可空业务列，
        //    但保持与 M19 一致的显式写法，避免将来加列时静默漏写）
        int rows = notificationTemplateMapper.updateByQuery(entity, false, wrapper);
        return rows == 0 ? Optional.empty() : Optional.of(toDomain(entity));
    }

    /**
     * 构造过滤条件。
     *
     * @param tenantId    租户标识
     * @param enabledOnly 只看启用的
     * @return 查询条件
     */
    private static QueryWrapper filter(long tenantId, boolean enabledOnly) {
        QueryWrapper wrapper =
                QueryWrapper.create().where(NOTIFICATION_TEMPLATE_ENTITY.TENANT_ID.eq(tenantId));
        if (enabledOnly) {
            wrapper.and(NOTIFICATION_TEMPLATE_ENTITY.ENABLED.eq(true));
        }
        return wrapper;
    }

    /**
     * 实体 → 领域。
     *
     * @param entity 实体
     * @return 聚合
     */
    private static NotificationTemplate toDomain(NotificationTemplateEntity entity) {
        return NotificationTemplate.restore(
                entity.getId(),
                entity.getTenantId(),
                new TemplateCode(entity.getCode()),
                entity.getTitle(),
                entity.getBody(),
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
     * @param template 聚合
     * @return 实体
     */
    private static NotificationTemplateEntity toEntity(NotificationTemplate template) {
        NotificationTemplateEntity entity = new NotificationTemplateEntity();
        entity.setId(template.id());
        entity.setTenantId(template.tenantId());
        entity.setCode(template.code().value());
        entity.setTitle(template.title());
        entity.setBody(template.body());
        entity.setEnabled(template.enabled());
        entity.setVersion(template.version());
        entity.setCreatedBy(template.createdBy());
        entity.setCreatedAt(template.createdAt());
        entity.setUpdatedBy(template.updatedBy());
        entity.setUpdatedAt(template.updatedAt());
        return entity;
    }
}
