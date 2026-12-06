package com.nexora.server.adapter.output.persistence;

import static com.nexora.server.adapter.output.persistence.entity.table.ServerEntityTableDef.SERVER_ENTITY;
import static com.nexora.server.adapter.output.persistence.entity.table.ServerTagLinkEntityTableDef.SERVER_TAG_LINK_ENTITY;

import com.mybatisflex.core.query.QueryMethods;
import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.server.adapter.output.persistence.entity.ServerEntity;
import com.nexora.server.application.query.ServerQuery;
import com.nexora.server.adapter.output.persistence.mapper.ServerMapper;
import com.nexora.server.domain.model.Server;
import com.nexora.server.domain.repository.ServerRepository;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 服务器仓储实现（MyBatis-Flex）。
 *
 * <h2>⚠️ 三处必须与 M09 逐字同源的地方</h2>
 * <ol>
 *   <li><strong>{@code insert} 必须回填主键</strong> ——
 *       M09 交付时<strong>真的抓到过 3 处</strong>「{@code insert} 不返回带标识的对象」，
 *       表现为「附件登记接口返回 {@code null}，前端拿不到标识也就无法上传」；</li>
 *   <li><strong>版本递增只能有一处定义</strong>（新版本 = 期望版本 + 1）——
 *       M08 的 O-36 是这条纪律的来处：适配器与聚合各递增一次，
 *       结果「库里的 version 是 1、接口响应里的是 0」；</li>
 *   <li><strong>{@code updateByQuery} 必须传 {@code ignoreNulls = false}</strong> ——
 *       否则「解绑凭据 / 清空分组 / 清空描述」会被<strong>静默忽略</strong>
 *       （{@code null} 字段不参与 SET 子句）。</li>
 * </ol>
 *
 * <h2>⚠️ 租户隔离</h2>
 * <p>所有查询都带 {@code tenantId}，且<strong>没有「不带租户」的重载</strong>。
 */
@Repository
public class ServerRepositoryImpl implements ServerRepository {

    /** 描述列的最大长度（与库层 {@code varchar(2000)} 一致）。 */
    private static final int DESCRIPTION_MAX = 2000;

    private final ServerMapper serverMapper;

    /**
     * 构造。
     *
     * @param serverMapper 服务器 Mapper
     */
    public ServerRepositoryImpl(ServerMapper serverMapper) {
        this.serverMapper = serverMapper;
    }

    @Override
    public Optional<Server> findById(long tenantId, long id) {
        ServerEntity entity = serverMapper.selectOneByQuery(QueryWrapper.create()
                .where(SERVER_ENTITY.ID.eq(id))
                .and(SERVER_ENTITY.TENANT_ID.eq(tenantId))
                // ⚠️ 软删除的行不返回 —— 但**不物理删除**，恢复时还能用
                .and(SERVER_ENTITY.DELETED_AT.isNull()));
        return Optional.ofNullable(entity).map(ServerRepositoryImpl::toDomain);
    }

    @Override
    public PageSlice<Server> list(ServerQuery query) {
        // ⚠️ 计数与列表用**同一组条件**（否则「列表 3 条、总数 10 条」）
        //    两次都新建 wrapper —— selectCountByQuery 会临时改写查询列
        long total = serverMapper.selectCountByQuery(filter(query));
        List<ServerEntity> entities = serverMapper.selectListByQuery(
                filter(query)
                        // 排序：最近更新优先；id 参与排序给同一 updated_at 一个稳定顺序，
                        // 否则分页时它们可能重复或遗漏
                        .orderBy(SERVER_ENTITY.UPDATED_AT.desc(), SERVER_ENTITY.ID.desc())
                        .limit(query.offset(), query.pageSize()));
        return new PageSlice<>(
                entities.stream().map(ServerRepositoryImpl::toDomain).toList(),
                total, query.pageNumber(), query.pageSize());
    }

    /**
     * 构造列表 / 计数的筛选条件（**唯一一处** —— 两次查询共用它）。
     *
     * @param query 查询条件
     * @return wrapper
     */
    private static QueryWrapper filter(ServerQuery query) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(SERVER_ENTITY.TENANT_ID.eq(query.tenantId()))
                // ⚠️ 软删除的行不出现在列表里
                .and(SERVER_ENTITY.DELETED_AT.isNull());
        if (query.keyword() != null) {
            // ⚠️ 用 ILIKE 而不是 LIKE：契约要求大小写不敏感，
            //    而 MyBatis-Flex 的 like 生成 LIKE —— 在 PostgreSQL 下区分大小写，
            //    搜 "web" 会漏掉 "Web"，**且不报错**（M09 已记录这条）。
            wrapper.and(QueryMethods.raw("name ILIKE ?", "%" + query.keyword() + "%"));
        }
        if (query.groupId() != null) {
            wrapper.and(SERVER_ENTITY.GROUP_ID.eq(query.groupId()));
        }
        if (query.environment() != null) {
            // ⚠️ 单值 —— 与 M09 的 status 同一处理
            wrapper.and(SERVER_ENTITY.ENVIRONMENT.eq(query.environment().name()));
        }
        if (query.onlineStatus() != null) {
            wrapper.and(SERVER_ENTITY.ONLINE_STATUS.eq(query.onlineStatus()));
        }
        if (query.hasTagFilter()) {
            // 「任一标签命中」—— 用子查询而不是 JOIN（JOIN 会让同一台服务器出现多行）
            wrapper.and(SERVER_ENTITY.ID.in(QueryWrapper.create()
                    .select(SERVER_TAG_LINK_ENTITY.SERVER_ID)
                    .from(SERVER_TAG_LINK_ENTITY)
                    .where(SERVER_TAG_LINK_ENTITY.TENANT_ID.eq(query.tenantId()))
                    .and(SERVER_TAG_LINK_ENTITY.TAG_ID.in(query.tagIds()))));
        }
        return wrapper;
    }

    @Override
    public List<Server> findAllByIds(long tenantId, Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        List<ServerEntity> entities = serverMapper.selectListByQuery(QueryWrapper.create()
                .where(SERVER_ENTITY.ID.in(ids))
                .and(SERVER_ENTITY.TENANT_ID.eq(tenantId))
                .and(SERVER_ENTITY.DELETED_AT.isNull()));
        return entities.stream().map(ServerRepositoryImpl::toDomain).toList();
    }

    @Override
    public Server insert(Server server) {
        ServerEntity entity = toEntity(server);
        // 主键为 null → MyBatis-Flex 走自增并**回填 entity.id**
        serverMapper.insert(entity);
        // ⚠️ 回填主键：若不回填，调用方拿到 null 的 id，
        //    后续「写标签关联」「写审计」会全部失败（M09 抓到过 3 处）
        return toDomain(entity);
    }

    @Override
    public Optional<Server> updateWithVersion(Server server) {
        if (server.id() == null) {
            throw new IllegalArgumentException("乐观锁更新必须携带服务器标识（id 不能为空）");
        }
        long expectedVersion = server.version();
        ServerEntity entity = toEntity(server);
        // ⚠️ 版本递增**只在这一处**（新版本 = 期望版本 + 1）
        entity.setVersion(expectedVersion + 1);

        QueryWrapper wrapper = QueryWrapper.create()
                .where(SERVER_ENTITY.ID.eq(server.id()))
                .and(SERVER_ENTITY.TENANT_ID.eq(server.tenantId()))
                .and(SERVER_ENTITY.VERSION.eq(expectedVersion));
        // ignoreNulls = false：解绑凭据 / 清空分组 / 清空描述都要把列写成 NULL
        int rows = serverMapper.updateByQuery(entity, false, wrapper);
        if (rows == 0) {
            return Optional.empty();
        }
        return Optional.of(toDomain(entity));
    }

    @Override
    public boolean softDelete(long tenantId, long id, long expectedVersion, Instant at, String operator) {
        ServerEntity patch = new ServerEntity();
        patch.setDeletedAt(at == null ? Instant.now() : at);
        patch.setDeletedBy(operator);
        patch.setUpdatedAt(Instant.now());
        patch.setUpdatedBy(operator);
        patch.setVersion(expectedVersion + 1);

        QueryWrapper wrapper = QueryWrapper.create()
                .where(SERVER_ENTITY.ID.eq(id))
                .and(SERVER_ENTITY.TENANT_ID.eq(tenantId))
                .and(SERVER_ENTITY.VERSION.eq(expectedVersion))
                // ⚠️ 已删除的不再删（幂等失败比重复删好）
                .and(SERVER_ENTITY.DELETED_AT.isNull());
        // ⚠️⚠️ `ignoreNulls = **true**` —— 这里的 patch 是**部分实体**，
        //    只设了 5 个字段。若传 false，MyBatis-Flex 会把 patch 上**所有** null 字段
        //    写进 SET 子句，于是 tenant_id / name / host / ssh_user … 全部被写成 NULL，
        //    PostgreSQL 直接报 `null value in column "tenant_id" violates not-null constraint`。
        //
        //    也就是说：**软删除根本执行不了**（DELETE /servers/{id} 恒 500），
        //    而报错信息指向 tenant_id，看起来像「租户没传」。
        //
        //    ⚠️ 这与 updateWithVersion 的取舍**相反且都正确**：
        //    那边传的是**完整实体**（toEntity(聚合)），传 false 才能表达
        //    「解绑凭据 / 清空分组 / 清空描述」；这边传的是**部分 patch**，必须 true。
        //    **判据：问一句「这个实体的 null 字段，是『要写成 NULL』还是『我没设』」。**
        return serverMapper.updateByQuery(patch, true, wrapper) > 0;
    }

    @Override
    public boolean existsByName(long tenantId, String name, Long excludeId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(SERVER_ENTITY.TENANT_ID.eq(tenantId))
                .and(SERVER_ENTITY.NAME.eq(name))
                // ⚠️ 已软删除的名字**可以重用** —— 否则「删了再加同名的」会永远失败
                .and(SERVER_ENTITY.DELETED_AT.isNull());
        if (excludeId != null) {
            wrapper.and(SERVER_ENTITY.ID.ne(excludeId));
        }
        return serverMapper.selectCountByQuery(wrapper) > 0;
    }

    @Override
    public List<Server> findByCredentialId(long tenantId, long credentialId) {
        return serverMapper.selectListByQuery(QueryWrapper.create()
                        .where(SERVER_ENTITY.TENANT_ID.eq(tenantId))
                        .and(SERVER_ENTITY.CREDENTIAL_ID.eq(credentialId))
                        .and(SERVER_ENTITY.DELETED_AT.isNull()))
                .stream()
                .map(ServerRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public List<String> findNamesByCredentialId(long tenantId, long credentialId) {
        return serverMapper.selectListByQuery(QueryWrapper.create()
                        .select(SERVER_ENTITY.NAME)
                        .where(SERVER_ENTITY.TENANT_ID.eq(tenantId))
                        .and(SERVER_ENTITY.CREDENTIAL_ID.eq(credentialId))
                        .and(SERVER_ENTITY.DELETED_AT.isNull()))
                .stream()
                .map(ServerEntity::getName)
                .toList();
    }

    @Override
    public List<String> findNamesByGroupId(long tenantId, long groupId) {
        return serverMapper.selectListByQuery(QueryWrapper.create()
                        .select(SERVER_ENTITY.NAME)
                        .where(SERVER_ENTITY.TENANT_ID.eq(tenantId))
                        .and(SERVER_ENTITY.GROUP_ID.eq(groupId))
                        .and(SERVER_ENTITY.DELETED_AT.isNull()))
                .stream()
                .map(ServerEntity::getName)
                .toList();
    }

    @Override
    public long countByTenant(long tenantId) {
        return serverMapper.selectCountByQuery(QueryWrapper.create()
                .where(SERVER_ENTITY.TENANT_ID.eq(tenantId))
                .and(SERVER_ENTITY.DELETED_AT.isNull()));
    }

    @Override
    public long countByCredentialId(long tenantId, long credentialId) {
        return serverMapper.selectCountByQuery(QueryWrapper.create()
                .where(SERVER_ENTITY.TENANT_ID.eq(tenantId))
                .and(SERVER_ENTITY.CREDENTIAL_ID.eq(credentialId))
                .and(SERVER_ENTITY.DELETED_AT.isNull()));
    }

    @Override
    public List<Server> findHeartbeatBatch(long afterId, int limit) {
        // ⚠️⚠️ **刻意没有 tenant_id 条件** —— 心跳是平台级任务，
        //    它没有请求上下文。见接口上的说明。
        List<ServerEntity> entities = serverMapper.selectListByQuery(QueryWrapper.create()
                .where(SERVER_ENTITY.ID.gt(afterId))
                .and(SERVER_ENTITY.DELETED_AT.isNull())
                // 游标分页必须按 id 升序，否则「取 id 大于 X 的前 N 条」会漏
                .orderBy(SERVER_ENTITY.ID.asc())
                .limit(Math.max(1, limit)));
        return entities.stream().map(ServerRepositoryImpl::toDomain).toList();
    }

    /**
     * 领域对象 → 持久化实体。
     *
     * @param server 服务器
     * @return 实体
     */
    private static ServerEntity toEntity(Server server) {
        ServerEntity entity = new ServerEntity();
        entity.setId(server.id());
        entity.setTenantId(server.tenantId());
        entity.setName(server.name().value());
        entity.setHost(server.host().value());
        entity.setPort(server.port().value());
        entity.setSshUser(server.sshUser().value());
        entity.setCredentialId(server.credentialId());
        entity.setGroupId(server.groupId());
        entity.setEnvironment(server.environment().name());
        entity.setDescription(server.description());
        entity.setPrivateIp(server.privateIp());
        entity.setCloudProvider(server.cloudProvider());
        entity.setRegion(server.region());
        entity.setOwnerName(server.ownerName());
        entity.setOnlineStatus(server.onlineStatus().name());
        entity.setLastSeenAt(server.lastSeenAt());
        if (server.hostKey() != null) {
            entity.setHostKeyAlgorithm(server.hostKey().algorithm());
            entity.setHostKeySha256(server.hostKey().sha256());
            entity.setHostKeyFirstSeenAt(server.hostKey().firstSeenAt());
        }
        entity.setOsInfo(server.osInfo());
        entity.setVersion(server.version());
        entity.setCreatedAt(server.createdAt());
        entity.setUpdatedAt(server.updatedAt());
        entity.setDeletedAt(server.deletedAt());
        entity.setCreatedBy(server.createdBy());
        entity.setUpdatedBy(server.updatedBy());
        return entity;
    }

    /**
     * 持久化实体 → 领域对象。
     *
     * <p>⚠️ 走 {@code Server.restore} 而不是 {@code new Server(...)} ——
     * 后者的构造器会<strong>把 onlineStatus 强制成 UNKNOWN</strong>，
     * 于是「从库里读出来的 ONLINE」会变成 UNKNOWN。
     *
     * @param entity 实体
     * @return 服务器
     */
    private static Server toDomain(ServerEntity entity) {
        return Server.restore(
                entity.getId(),
                entity.getTenantId(),
                entity.getName(),
                entity.getHost(),
                entity.getPort(),
                entity.getSshUser(),
                entity.getCredentialId(),
                entity.getGroupId(),
                entity.getEnvironment(),
                truncate(entity.getDescription()),
                entity.getPrivateIp(),
                entity.getCloudProvider(),
                entity.getRegion(),
                entity.getOwnerName(),
                entity.getOnlineStatus(),
                entity.getLastSeenAt(),
                entity.getHostKeyAlgorithm(),
                entity.getHostKeySha256(),
                entity.getHostKeyFirstSeenAt(),
                entity.getOsInfo(),
                entity.getVersion() == null ? 0L : entity.getVersion(),
                entity.getCreatedAt(),
                entity.getUpdatedAt(),
                entity.getDeletedAt(),
                entity.getCreatedBy(),
                entity.getUpdatedBy());
    }

    /**
     * 截断描述（防「库里被手工写入超长值」导致读取抛错）。
     *
     * <p>⚠️ 与「实体不做业务校验」同一取舍：<strong>读出来的数据应当是「信」的</strong>，
     * 但描述字段的超长值只影响显示，截断它比抛错好 ——
     * 抛错会让<strong>整个列表读不出来</strong>。
     *
     * @param description 描述
     * @return 截断后的描述
     */
    private static String truncate(String description) {
        if (description == null || description.length() <= DESCRIPTION_MAX) {
            return description;
        }
        return description.substring(0, DESCRIPTION_MAX);
    }

}
