package com.nexora.resource.adapter.output.persistence;

import static com.nexora.resource.adapter.output.persistence.entity.table.ResourceApplicationEntityTableDef.RESOURCE_APPLICATION_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.resource.adapter.output.persistence.entity.ResourceApplicationEntity;
import com.nexora.resource.adapter.output.persistence.mapper.ResourceApplicationMapper;
import com.nexora.resource.domain.model.ApplicationKey;
import com.nexora.resource.domain.model.ResourceApplication;
import com.nexora.resource.domain.repository.ResourceApplicationRepository;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 应用仓储实现（MyBatis-Flex）。
 *
 * <h2>⚠️ 三处必须与 M09/M10 逐字同源的地方</h2>
 * <ol>
 *   <li><strong>{@code insert} 必须回填主键</strong> ——
 *       M09 交付时<strong>真的抓到过 3 处</strong>「{@code insert} 不返回带标识的对象」，
 *       表现为「接口返回 {@code null}，调用方拿不到标识」；</li>
 *   <li><strong>版本递增只能有一处定义</strong>（新版本 = 期望版本 + 1）——
 *       M08 的 O-36：适配器与聚合各递增一次，结果「库里的 version 是 1、接口响应里的是 0」；</li>
 *   <li><strong>所有查询都带 {@code tenantId}</strong>，且<strong>没有「不带租户」的重载</strong> ——
 *       跨租户读<strong>不会报错</strong>，只会静默读到别人的数据。</li>
 * </ol>
 *
 * <h2>⚠️ 本表<u>没有</u> jsonb 列</h2>
 * <p>「平台的建议」不落库（{@code 02-domain-model} §3.1），因此这里只有
 * {@code project_id} / {@code confirmed_by} / {@code confirmed_at} 三个普通列。
 * <p>⚠️ <strong>{@code projectId} 与 {@code confirmedAt} 必须一起写</strong> ——
 * 库层的 {@code ck_resource_app_link_shape} 会拒绝「只有一个」的行。
 * 本实现通过<strong>只调用聚合的 {@code confirmLink} / {@code unlink}</strong> 来保证 ——
 * 那两条方法内部就会校验形状。
 */
@Repository
public class ResourceApplicationRepositoryImpl implements ResourceApplicationRepository {

    private final ResourceApplicationMapper mapper;

    /**
     * 构造。
     *
     * @param mapper Mapper
     */
    public ResourceApplicationRepositoryImpl(ResourceApplicationMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public Optional<ResourceApplication> findById(long tenantId, long id) {
        ResourceApplicationEntity entity = mapper.selectOneByQuery(QueryWrapper.create()
                .where(RESOURCE_APPLICATION_ENTITY.TENANT_ID.eq(tenantId))
                .and(RESOURCE_APPLICATION_ENTITY.ID.eq(id)));
        return Optional.ofNullable(entity).map(ResourceApplicationRepositoryImpl::toDomain);
    }

    @Override
    public Optional<ResourceApplication> findByKey(long tenantId, long serverId, ApplicationKey key) {
        ResourceApplicationEntity entity = mapper.selectOneByQuery(QueryWrapper.create()
                .where(RESOURCE_APPLICATION_ENTITY.TENANT_ID.eq(tenantId))
                .and(RESOURCE_APPLICATION_ENTITY.SERVER_ID.eq(serverId))
                .and(RESOURCE_APPLICATION_ENTITY.APP_KEY.eq(key.value())));
        return Optional.ofNullable(entity).map(ResourceApplicationRepositoryImpl::toDomain);
    }

    @Override
    public List<ResourceApplication> listByServer(long tenantId, long serverId) {
        return mapper.selectListByQuery(QueryWrapper.create()
                        .where(RESOURCE_APPLICATION_ENTITY.TENANT_ID.eq(tenantId))
                        .and(RESOURCE_APPLICATION_ENTITY.SERVER_ID.eq(serverId))
                        .orderBy(RESOURCE_APPLICATION_ENTITY.ID.asc()))
                .stream()
                .map(ResourceApplicationRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public List<ResourceApplication> listByServers(long tenantId, Collection<Long> serverIds) {
        if (serverIds == null || serverIds.isEmpty()) {
            return List.of();
        }
        return mapper.selectListByQuery(QueryWrapper.create()
                        .where(RESOURCE_APPLICATION_ENTITY.TENANT_ID.eq(tenantId))
                        .and(RESOURCE_APPLICATION_ENTITY.SERVER_ID.in(serverIds))
                        .orderBy(RESOURCE_APPLICATION_ENTITY.SERVER_ID.asc(),
                                RESOURCE_APPLICATION_ENTITY.ID.asc()))
                .stream()
                .map(ResourceApplicationRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public List<ResourceApplication> listByProject(long tenantId, long projectId) {
        return mapper.selectListByQuery(QueryWrapper.create()
                        .where(RESOURCE_APPLICATION_ENTITY.TENANT_ID.eq(tenantId))
                        .and(RESOURCE_APPLICATION_ENTITY.PROJECT_ID.eq(projectId))
                        .orderBy(RESOURCE_APPLICATION_ENTITY.ID.asc()))
                .stream()
                .map(ResourceApplicationRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public List<ResourceApplication> listByTenant(
            long tenantId, Long serverId, Long projectId, String keyword,
            int pageNumber, int pageSize) {
        int offset = Math.max(0, (Math.max(1, pageNumber) - 1) * Math.max(1, pageSize));
        return mapper.selectListByQuery(filter(tenantId, serverId, projectId, keyword)
                        .orderBy(RESOURCE_APPLICATION_ENTITY.SERVER_ID.asc(),
                                RESOURCE_APPLICATION_ENTITY.ID.asc())
                        .limit(Math.max(1, pageSize)).offset(offset))
                .stream()
                .map(ResourceApplicationRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public long countByTenant(long tenantId, Long serverId, Long projectId, String keyword) {
        return mapper.selectCountByQuery(filter(tenantId, serverId, projectId, keyword));
    }

    /**
     * 构造筛选条件（{@link #listByTenant} 与 {@link #countByTenant} **共用**）。
     *
     * <p>⚠️ <strong>共用同一个方法</strong> —— 若两处各写一遍，
     * 「总数」与「列表」会在筛条件上分叉，表现为「翻页翻到空页但总数还有」。
     *
     * @param tenantId  租户标识
     * @param serverId  服务器标识（可为 {@code null}）
     * @param projectId 项目标识（可为 {@code null}）
     * @param keyword   关键字（可为 {@code null}）
     * @return 查询条件
     */
    private static QueryWrapper filter(
            long tenantId, Long serverId, Long projectId, String keyword) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(RESOURCE_APPLICATION_ENTITY.TENANT_ID.eq(tenantId));
        if (serverId != null) {
            wrapper.and(RESOURCE_APPLICATION_ENTITY.SERVER_ID.eq(serverId));
        }
        if (projectId != null) {
            // ⚠️ 「某项目下的应用」= project_id 恰好等于它。
            //    未确认的应用**不属于任何项目**，因此天然被排除 —— 这是正确的。
            wrapper.and(RESOURCE_APPLICATION_ENTITY.PROJECT_ID.eq(projectId));
        }
        if (keyword != null && !keyword.isBlank()) {
            // ⚠️ 同时匹配**展示名**与**身份**（`compose:dify` / `container:redis-cache`）——
            //    用户可能记得其中一个而记不住另一个。
            // ⚠️ ILIKE：应用名大小写敏感（Compose 项目名可以有大写），
            //    而用户搜的时候不该在意大小写
            wrapper.and(com.mybatisflex.core.query.QueryMethods.raw(
                    "(display_name ILIKE ? OR app_key ILIKE ?)",
                    "%" + keyword + "%", "%" + keyword + "%"));
        }
        return wrapper;
    }

    @Override
    public ResourceApplication insert(ResourceApplication application) {
        ResourceApplicationEntity entity = toEntity(application);
        // 主键为 null → MyBatis-Flex 走自增并**回填 entity.id**
        mapper.insert(entity);
        // ⚠️ 回填主键：若不回填，调用方拿到 null 的 id（M09 抓到过 3 处）
        return toDomain(entity);
    }

    @Override
    public Optional<ResourceApplication> updateWithVersion(ResourceApplication application) {
        if (application.id() == null) {
            throw new IllegalArgumentException("乐观锁更新必须携带应用标识（id 不能为空）");
        }
        long expectedVersion = application.version();
        ResourceApplicationEntity entity = toEntity(application);
        // ⚠️ 版本递增**只在这一处**（新版本 = 期望版本 + 1）
        entity.setVersion(expectedVersion + 1);

        QueryWrapper wrapper = QueryWrapper.create()
                .where(RESOURCE_APPLICATION_ENTITY.ID.eq(application.id()))
                .and(RESOURCE_APPLICATION_ENTITY.TENANT_ID.eq(application.tenantId()))
                .and(RESOURCE_APPLICATION_ENTITY.VERSION.eq(expectedVersion));
        // ⚠️ `ignoreNulls = false`：本实体是**完整实体**（toEntity(聚合)），
        //    因此「取消关联」（projectId 与 confirmedAt 都变 null）必须能写进 SET。
        //    ⚠️ 这与 M10 的 `softDelete`（部分 patch → 必须传 true）**取舍相反且都正确**。
        //    判据：问一句「这个实体的 null 字段，是『要写成 NULL』还是『我没设』」。
        int rows = mapper.updateByQuery(entity, false, wrapper);
        if (rows == 0) {
            return Optional.empty();
        }
        return Optional.of(toDomain(entity));
    }

    @Override
    public int deleteByServer(long tenantId, long serverId) {
        return mapper.deleteByQuery(QueryWrapper.create()
                .where(RESOURCE_APPLICATION_ENTITY.TENANT_ID.eq(tenantId))
                .and(RESOURCE_APPLICATION_ENTITY.SERVER_ID.eq(serverId)));
    }

    /**
     * 领域对象 → 实体。
     *
     * @param application 应用
     * @return 实体
     */
    private static ResourceApplicationEntity toEntity(ResourceApplication application) {
        ResourceApplicationEntity entity = new ResourceApplicationEntity();
        entity.setId(application.id());
        entity.setTenantId(application.tenantId());
        entity.setServerId(application.serverId());
        entity.setAppKey(application.key().value());
        entity.setDisplayName(application.displayName());
        entity.setProjectId(application.projectId());
        entity.setConfirmedBy(application.confirmedBy());
        entity.setConfirmedAt(application.confirmedAt());
        entity.setVersion(application.version());
        entity.setCreatedAt(application.createdAt());
        entity.setCreatedBy(application.createdBy());
        entity.setUpdatedAt(application.updatedAt());
        entity.setUpdatedBy(application.updatedBy());
        return entity;
    }

    /**
     * 实体 → 领域对象。
     *
     * <p>⚠️ 走 {@code restore} 而不是构造器 —— 后者会把 {@code projectId} 清成 {@code null}
     * （构造器表达的是「新建一个未关联的应用」）。
     *
     * @param entity 实体
     * @return 应用
     */
    private static ResourceApplication toDomain(ResourceApplicationEntity entity) {
        return ResourceApplication.restore(
                entity.getId(), entity.getTenantId(), entity.getServerId(),
                entity.getAppKey(), entity.getDisplayName(),
                entity.getProjectId(), entity.getConfirmedBy(), entity.getConfirmedAt(),
                entity.getVersion() == null ? 0L : entity.getVersion(),
                entity.getCreatedAt(), entity.getUpdatedAt(),
                entity.getCreatedBy(), entity.getUpdatedBy());
    }
}
