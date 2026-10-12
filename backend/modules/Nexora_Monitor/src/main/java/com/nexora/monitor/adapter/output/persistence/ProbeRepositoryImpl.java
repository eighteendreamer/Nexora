package com.nexora.monitor.adapter.output.persistence;

import static com.nexora.monitor.adapter.output.persistence.entity.table.ProbeEntityTableDef.PROBE_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.monitor.adapter.output.persistence.entity.ProbeEntity;
import com.nexora.monitor.adapter.output.persistence.mapper.ProbeMapper;
import com.nexora.monitor.domain.model.Probe;
import com.nexora.monitor.domain.model.ProbeKind;
import com.nexora.monitor.domain.repository.ProbeRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 探测项仓储实现（{@code observability.probe}）。
 *
 * <h2>⚠️ 所有查询都显式带 {@code tenant_id}</h2>
 * <p>租户隔离的第一道防线是<strong>仓储签名</strong>而不是「调用方记得加条件」
 * （{@code MEMORY.md} 4.9）—— 因此每条 {@code QueryWrapper} 里都有一行
 * {@code TENANT_ID.eq(...)}，便于 {@code grep} 复核。
 *
 * <p>⚠️ 唯一的例外是 {@link #findScheduleBatch}（<strong>跨租户</strong>）——
 * 它的方法名里带 {@code Schedule} 就是为了让这个例外<strong>看得见</strong>
 * （与 M10 的 {@code findHeartbeatBatch} 同一手法）。
 */
@Repository
public class ProbeRepositoryImpl implements ProbeRepository {

    private final ProbeMapper mapper;

    /**
     * 构造。
     *
     * @param mapper 探测项 Mapper
     */
    public ProbeRepositoryImpl(ProbeMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public Optional<Probe> findById(long tenantId, long id) {
        QueryWrapper query = QueryWrapper.create()
                .from(PROBE_ENTITY)
                .where(PROBE_ENTITY.ID.eq(id))
                .and(PROBE_ENTITY.TENANT_ID.eq(tenantId));
        return Optional.ofNullable(mapper.selectOneByQuery(query)).map(ProbeRepositoryImpl::toDomain);
    }

    @Override
    public List<Probe> findPage(long tenantId, int offset, int limit) {
        QueryWrapper query = QueryWrapper.create()
                .from(PROBE_ENTITY)
                .where(PROBE_ENTITY.TENANT_ID.eq(tenantId))
                .orderBy(PROBE_ENTITY.ID.desc())
                .limit(offset, limit);
        return mapper.selectListByQuery(query).stream().map(ProbeRepositoryImpl::toDomain).toList();
    }

    @Override
    public long countByTenant(long tenantId) {
        return mapper.selectCountByQuery(
                QueryWrapper.create().from(PROBE_ENTITY).where(PROBE_ENTITY.TENANT_ID.eq(tenantId)));
    }

    @Override
    public List<Probe> findScheduleBatch(long cursor, int limit) {
        // ⚠️ 跨租户（唯一一处）—— 没有 tenant_id 条件，靠调用方是本模块的调度任务。
        QueryWrapper query = QueryWrapper.create()
                .from(PROBE_ENTITY)
                .where(PROBE_ENTITY.ID.gt(cursor))
                .and(PROBE_ENTITY.ENABLED.eq(true))
                .orderBy(PROBE_ENTITY.ID.asc())
                .limit(limit);
        return mapper.selectListByQuery(query).stream().map(ProbeRepositoryImpl::toDomain).toList();
    }

    @Override
    public boolean existsTarget(long tenantId, ProbeKind kind, Long serverId, String target) {
        QueryWrapper query = QueryWrapper.create()
                .from(PROBE_ENTITY)
                .where(PROBE_ENTITY.TENANT_ID.eq(tenantId))
                .and(PROBE_ENTITY.KIND.eq(kind.name()))
                .and(PROBE_ENTITY.TARGET.eq(target));
        // ⚠️ serverId 为 null 时**必须**写 `IS NULL` —— `= NULL` 在 SQL 里恒为 UNKNOWN，
        //    会让「同一个 HTTP 目标」的重复检查**永远查不到**（去重静默失效）。
        query.and(serverId == null
                ? PROBE_ENTITY.SERVER_ID.isNull()
                : PROBE_ENTITY.SERVER_ID.eq(serverId));
        return mapper.selectCountByQuery(query) > 0;
    }

    @Override
    public Probe insert(Probe probe) {
        ProbeEntity entity = toEntity(probe);
        mapper.insert(entity);
        // ⚠️ 回填主键（MEMORY.md 2.9：调用方拿这个返回值要能继续干活）。
        return toDomain(entity);
    }

    @Override
    public Optional<Probe> updateWithVersion(Probe probe) {
        if (probe.id() == null) {
            throw new IllegalArgumentException("乐观锁更新必须携带探测项标识（id 不能为空）");
        }
        long expectedVersion = probe.version();
        ProbeEntity entity = toEntity(probe);
        entity.setVersion(expectedVersion + 1);
        QueryWrapper query = QueryWrapper.create()
                .where(PROBE_ENTITY.ID.eq(probe.id()))
                .and(PROBE_ENTITY.TENANT_ID.eq(probe.tenantId()))
                .and(PROBE_ENTITY.VERSION.eq(expectedVersion));
        // ⚠️ 三参数重载：`updateByQuery(entity, ignoreNulls, where)` ——
        //    WHERE 是**第三个参数**，不是从别处带过来的（用 `javap` 核对过，
        //    `MEMORY.md` 2.6：写实现前逐个核对被调用的 API）。
        // ⚠️ ignoreNulls = false：把**全部**列写进去。用 true 会让「把 serverId 置空」
        //    静默失效（NULL 不会进 SET）—— 而 HTTP 探测本来就允许没有归属服务器。
        int rows = mapper.updateByQuery(entity, false, query);
        return rows == 0 ? Optional.empty() : Optional.of(toDomain(entity));
    }

    /**
     * 领域 → 实体。
     *
     * @param probe 探测项
     * @return 实体
     */
    private static ProbeEntity toEntity(Probe probe) {
        ProbeEntity entity = new ProbeEntity();
        entity.setId(probe.id());
        entity.setTenantId(probe.tenantId());
        entity.setServerId(probe.serverId());
        entity.setKind(probe.kind().name());
        entity.setTarget(probe.target().value());
        entity.setIntervalSeconds(probe.intervalSeconds());
        entity.setTimeoutMillis(probe.timeoutMillis());
        entity.setFailureThreshold(probe.failureThreshold());
        entity.setEnabled(probe.enabled());
        entity.setVersion(probe.version());
        entity.setCreatedBy(probe.createdBy());
        entity.setCreatedAt(probe.createdAt());
        entity.setUpdatedBy(probe.updatedBy());
        entity.setUpdatedAt(probe.updatedAt());
        return entity;
    }

    /**
     * 实体 → 领域。
     *
     * <p>⚠️ 走 {@code Probe.restore(...)} 而不是直接 new ——
     * 它<strong>逐条重跑不变式</strong>，因此一条被写坏的历史行
     * <strong>不会</strong>绕过所有校验进入内存（{@code MEMORY.md} 1.8）。
     *
     * @param entity 实体
     * @return 探测项
     */
    private static Probe toDomain(ProbeEntity entity) {
        return Probe.restore(
                entity.getId(),
                entity.getTenantId(),
                entity.getServerId(),
                ProbeKind.valueOf(entity.getKind()),
                entity.getTarget(),
                entity.getIntervalSeconds(),
                entity.getTimeoutMillis(),
                entity.getFailureThreshold(),
                Boolean.TRUE.equals(entity.getEnabled()),
                entity.getCreatedBy(),
                entity.getCreatedAt(),
                entity.getUpdatedBy(),
                entity.getUpdatedAt(),
                entity.getVersion() == null ? 0L : entity.getVersion());
    }
}
