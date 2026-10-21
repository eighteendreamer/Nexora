package com.nexora.plugin.adapter.output.persistence;

import static com.nexora.plugin.adapter.output.persistence.entity.table.PluginExtensionPointEntityTableDef.PLUGIN_EXTENSION_POINT_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.plugin.adapter.output.persistence.entity.PluginExtensionPointEntity;
import com.nexora.plugin.adapter.output.persistence.mapper.PluginExtensionPointMapper;
import com.nexora.plugin.domain.model.PluginExtensionPoint;
import com.nexora.plugin.domain.repository.PluginExtensionPointStore;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/** 扩展点仓储实现（只读）。 */
@Repository
public class PluginExtensionPointStoreImpl implements PluginExtensionPointStore {

    private final PluginExtensionPointMapper mapper;

    /**
     * 构造。
     *
     * @param mapper Mapper
     */
    public PluginExtensionPointStoreImpl(PluginExtensionPointMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public List<PluginExtensionPoint> findAll() {
        QueryWrapper query = QueryWrapper.create()
                .from(PLUGIN_EXTENSION_POINT_ENTITY)
                .orderBy(PLUGIN_EXTENSION_POINT_ENTITY.CODE.asc());
        return mapper.selectListByQuery(query).stream().map(this::toDomain).toList();
    }

    @Override
    public Optional<PluginExtensionPoint> findByCode(String code) {
        QueryWrapper query = QueryWrapper.create()
                .from(PLUGIN_EXTENSION_POINT_ENTITY)
                .where(PLUGIN_EXTENSION_POINT_ENTITY.CODE.eq(code));
        return Optional.ofNullable(mapper.selectOneByQuery(query)).map(this::toDomain);
    }

    private PluginExtensionPoint toDomain(PluginExtensionPointEntity entity) {
        return PluginExtensionPoint.restore(
                entity.getCode(),
                entity.getName(),
                entity.getDescription(),
                Boolean.TRUE.equals(entity.getBuiltin()));
    }
}
