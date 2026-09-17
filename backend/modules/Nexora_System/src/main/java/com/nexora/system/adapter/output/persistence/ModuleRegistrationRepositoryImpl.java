package com.nexora.system.adapter.output.persistence;

import static com.nexora.system.adapter.output.persistence.entity.table.ModuleEntityTableDef.MODULE_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.system.adapter.output.persistence.entity.ModuleEntity;
import com.nexora.system.adapter.output.persistence.mapper.ModuleMapper;
import com.nexora.system.domain.model.ModuleRegistration;
import com.nexora.system.domain.repository.ModuleRegistrationRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 模块注册仓储实现（MyBatis-Flex）。
 *
 * <p>模块是平台级运维数据，<strong>查询不带 {@code tenantId}</strong>。
 *
 * <p>主键是模块短名（业务主键）而非自增 id：短名是代码契约的一部分，
 * 用自增 id 会让「同一个模块在不同环境拿到不同 id」，启停状态无法跨环境对齐。
 * 因此这里用 {@code selectOneById(moduleName)} 按业务主键读写。
 */
@Repository
public class ModuleRegistrationRepositoryImpl implements ModuleRegistrationRepository {

    private final ModuleMapper moduleMapper;

    /**
     * 构造仓储实现。
     *
     * @param moduleMapper 模块注册 Mapper
     */
    public ModuleRegistrationRepositoryImpl(ModuleMapper moduleMapper) {
        this.moduleMapper = moduleMapper;
    }

    @Override
    public ModuleRegistration save(ModuleRegistration registration) {
        Instant now = Instant.now();
        ModuleEntity existing = moduleMapper.selectOneById(registration.moduleName());
        if (existing == null) {
            ModuleEntity entity = new ModuleEntity();
            applyTo(entity, registration);
            entity.setCreatedAt(now);
            entity.setUpdatedAt(now);
            moduleMapper.insert(entity);
            return toDomain(entity);
        }
        applyTo(existing, registration);
        existing.setUpdatedAt(now);
        moduleMapper.update(existing, false);
        return toDomain(existing);
    }

    @Override
    public Optional<ModuleRegistration> find(String moduleName) {
        return Optional.ofNullable(moduleMapper.selectOneById(moduleName))
                .map(ModuleRegistrationRepositoryImpl::toDomain);
    }

    @Override
    public List<ModuleRegistration> findAll() {
        QueryWrapper wrapper = QueryWrapper.create()
                .orderBy(MODULE_ENTITY.SORT_ORDER.asc(), MODULE_ENTITY.MODULE_NAME.asc());
        return moduleMapper.selectListByQuery(wrapper).stream()
                .map(ModuleRegistrationRepositoryImpl::toDomain)
                .toList();
    }

    private static void applyTo(ModuleEntity entity, ModuleRegistration registration) {
        entity.setModuleName(registration.moduleName());
        entity.setArtifact(registration.artifact());
        entity.setDisplayName(registration.displayName());
        entity.setSortOrder(registration.sortOrder());
        entity.setEnabled(registration.enabled());
        entity.setBuiltIn(registration.builtIn());
    }

    private static ModuleRegistration toDomain(ModuleEntity entity) {
        return ModuleRegistration.of(
                entity.getModuleName(),
                entity.getArtifact(),
                entity.getDisplayName(),
                entity.getSortOrder() == null ? 0 : entity.getSortOrder(),
                Boolean.TRUE.equals(entity.getEnabled()),
                Boolean.TRUE.equals(entity.getBuiltIn()));
    }
}
