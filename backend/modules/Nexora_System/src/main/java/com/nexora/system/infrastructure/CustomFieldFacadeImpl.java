package com.nexora.system.infrastructure;

import com.nexora.system.api.CustomFieldDefinitionSnapshot;
import com.nexora.system.api.CustomFieldFacade;
import com.nexora.system.domain.model.CustomFieldDefinition;
import com.nexora.system.domain.repository.CustomFieldRepository;
import com.nexora.system.infrastructure.SysRedisCache.Entry;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 自定义字段读取门面实现。
 *
 * <p>定义（低频写、高频读）走缓存，按 {@code (tenantId, entityType)} 建键，
 * 与 {@code CustomFieldDefinitionChangedEvent} 的载荷粒度一致——事件带什么就失效什么，
 * 不需要额外查询就能精确失效。
 *
 * <p><strong>取值刻意不缓存</strong>：取值随业务数据变化，而领域事件里<strong>没有</strong>
 * 取值变更事件（只有定义变更事件）。缓存它等于造出一条永远失效不掉的脏数据路径——
 * 「改了字段值但界面还是旧的」比多打一次库严重得多。
 *
 * <p>实现放在 {@code infrastructure} 而非 {@code application}：它依赖 Redis 缓存，
 * 而各模块的 {@code application} 层都只依赖领域端口，不引用基础设施。
 */
@Service
@Transactional(readOnly = true)
public class CustomFieldFacadeImpl implements CustomFieldFacade {

    private final CustomFieldRepository customFieldRepository;
    private final SysRedisCache cache;

    /**
     * 构造门面实现。
     *
     * @param customFieldRepository 自定义字段仓储
     * @param cache                 配置读缓存
     */
    public CustomFieldFacadeImpl(CustomFieldRepository customFieldRepository, SysRedisCache cache) {
        this.customFieldRepository = customFieldRepository;
        this.cache = cache;
    }

    @Override
    public List<CustomFieldDefinitionSnapshot> definitions(long tenantId, String entityType) {
        String type = normalize(entityType);
        if (type == null) {
            return List.of();
        }
        String cacheKey = SysCacheKeys.customField(tenantId, type);
        Optional<Entry<List<CustomFieldDefinitionSnapshot>>> cached =
                cache.getList(cacheKey, CustomFieldDefinitionSnapshot[].class);
        if (cached.isPresent()) {
            Entry<List<CustomFieldDefinitionSnapshot>> entry = cached.get();
            return entry.present() ? entry.value() : List.of();
        }
        List<CustomFieldDefinitionSnapshot> loaded = customFieldRepository
                .findDefinitions(tenantId, type)
                .stream()
                .map(CustomFieldFacadeImpl::toSnapshot)
                .toList();
        // 空列表也是有效结果，直接缓存，不需要「已知不存在」标记
        cache.put(cacheKey, loaded);
        return loaded;
    }

    @Override
    public Map<Long, String> values(long tenantId, String entityType, long entityId) {
        String type = normalize(entityType);
        if (type == null) {
            return Map.of();
        }
        return customFieldRepository.findValues(tenantId, type, entityId);
    }

    private static CustomFieldDefinitionSnapshot toSnapshot(CustomFieldDefinition definition) {
        return new CustomFieldDefinitionSnapshot(
                definition.id(),
                definition.entityType(),
                definition.code().value(),
                definition.label(),
                definition.fieldType().externalName(),
                definition.required(),
                definition.defaultValue(),
                definition.options(),
                definition.validation(),
                definition.sortOrder(),
                definition.enabled());
    }

    private static String normalize(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
