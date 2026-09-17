package com.nexora.system.adapter.output.persistence;

import static com.nexora.system.adapter.output.persistence.entity.table.SystemConfigEntityTableDef.SYSTEM_CONFIG_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.system.adapter.output.persistence.entity.SystemConfigEntity;
import com.nexora.system.adapter.output.persistence.mapper.SystemConfigMapper;
import com.nexora.system.domain.model.ConfigKey;
import com.nexora.system.domain.model.ConfigValueType;
import com.nexora.system.domain.model.SystemConfig;
import com.nexora.system.domain.repository.SystemConfigRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 系统参数仓储实现（MyBatis-Flex）。
 *
 * <p><strong>每个方法都显式带 {@code tenantId}</strong>：平台默认值（{@code tenant_id = 0}）
 * 与租户级数据同在一张表，漏掉租户条件不会报错，只会让某个租户读到另一个租户的设置。
 *
 * <p>复合主键 {@code (tenant_id, config_key)} 的两列都声明为 {@code @Id}：
 * MyBatis-Flex 支持多主键，{@code UPDATE} 的 {@code WHERE} 会以全部主键列生成，
 * 语义与数据库主键一致。
 *
 * <p>更新一律「先按主键加载、命中则整体覆盖」：覆盖全部非主键列（含 {@code null}），
 * 这样「把配置值清空」能真正落库；{@code created_at} 由已加载的行保留，不会被写掉。
 */
@Repository
public class SystemConfigRepositoryImpl implements SystemConfigRepository {

    private final SystemConfigMapper systemConfigMapper;

    /**
     * 构造仓储实现。
     *
     * @param systemConfigMapper 系统参数 Mapper
     */
    public SystemConfigRepositoryImpl(SystemConfigMapper systemConfigMapper) {
        this.systemConfigMapper = systemConfigMapper;
    }

    @Override
    public SystemConfig save(SystemConfig config) {
        Instant now = Instant.now();
        SystemConfigEntity existing = systemConfigMapper.selectOneByQuery(byKey(config));
        if (existing == null) {
            SystemConfigEntity entity = new SystemConfigEntity();
            entity.setTenantId(config.tenantId());
            entity.setConfigKey(config.key().value());
            applyTo(entity, config);
            entity.setCreatedAt(now);
            entity.setUpdatedAt(now);
            systemConfigMapper.insert(entity);
            return config;
        }
        applyTo(existing, config);
        existing.setUpdatedAt(now);
        systemConfigMapper.update(existing, false);
        return config;
    }

    @Override
    public Optional<SystemConfig> find(long tenantId, ConfigKey key) {
        SystemConfigEntity entity =
                systemConfigMapper.selectOneByQuery(byKey(tenantId, key.value()));
        return Optional.ofNullable(entity).map(SystemConfigRepositoryImpl::toDomain);
    }

    @Override
    public List<SystemConfig> findAll(long tenantId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(SYSTEM_CONFIG_ENTITY.TENANT_ID.eq(tenantId))
                .orderBy(SYSTEM_CONFIG_ENTITY.CONFIG_KEY.asc());
        return systemConfigMapper.selectListByQuery(wrapper).stream()
                .map(SystemConfigRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public boolean delete(long tenantId, ConfigKey key) {
        return systemConfigMapper.deleteByQuery(byKey(tenantId, key.value())) > 0;
    }

    private static QueryWrapper byKey(SystemConfig config) {
        return byKey(config.tenantId(), config.key().value());
    }

    private static QueryWrapper byKey(long tenantId, String configKey) {
        return QueryWrapper.create()
                .where(SYSTEM_CONFIG_ENTITY.TENANT_ID.eq(tenantId))
                .and(SYSTEM_CONFIG_ENTITY.CONFIG_KEY.eq(configKey));
    }

    private static void applyTo(SystemConfigEntity entity, SystemConfig config) {
        entity.setConfigValue(config.value());
        entity.setValueType(config.valueType().name());
        entity.setDescription(config.description());
        entity.setSensitive(config.sensitive());
        entity.setEditable(config.editable());
    }

    private static SystemConfig toDomain(SystemConfigEntity entity) {
        return SystemConfig.of(
                entity.getTenantId(),
                ConfigKey.of(entity.getConfigKey()),
                entity.getConfigValue(),
                ConfigValueType.valueOf(entity.getValueType()),
                entity.getDescription(),
                Boolean.TRUE.equals(entity.getSensitive()),
                Boolean.TRUE.equals(entity.getEditable()));
    }
}
