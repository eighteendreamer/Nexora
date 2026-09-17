package com.nexora.system.adapter.output.persistence;

import static com.nexora.system.adapter.output.persistence.entity.table.ThemeEntityTableDef.THEME_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.system.adapter.output.persistence.entity.ThemeEntity;
import com.nexora.system.adapter.output.persistence.mapper.ThemeMapper;
import com.nexora.system.domain.SystemErrorCode;
import com.nexora.system.domain.model.Theme;
import com.nexora.system.domain.model.ThemeCode;
import com.nexora.system.domain.model.ThemeVariables;
import com.nexora.system.domain.repository.ThemeRepository;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Repository;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * 主题仓储实现（MyBatis-Flex）。
 *
 * <p><strong>每个方法都显式带 {@code tenantId}</strong>：平台默认主题（{@code tenant_id = 0}）
 * 与租户主题同表，漏掉租户条件不会报错，只会让某个租户读到另一个租户的主题。
 *
 * <p><strong>JSON 只在这里做编解码</strong>：领域层的 {@link ThemeVariables} 是
 * 「白名单校验过的键值对」，落库时才变成 JSON 文本。反过来，
 * 从库里读出的 JSON 也要经过 {@code ThemeVariables} 构造器——
 * 白名单校验对<strong>写入与读取两侧</strong>都成立，手工改库塞进去的越界键
 * 不会被静默放行给前端。
 */
@Repository
public class ThemeRepositoryImpl implements ThemeRepository {

    private final ThemeMapper themeMapper;
    private final JsonMapper jsonMapper;

    /**
     * 构造仓储实现。
     *
     * @param themeMapper 主题 Mapper
     * @param jsonMapper  JSON 编解码器（主题变量以 {@code jsonb} 存储）
     */
    public ThemeRepositoryImpl(ThemeMapper themeMapper, JsonMapper jsonMapper) {
        this.themeMapper = themeMapper;
        this.jsonMapper = jsonMapper;
    }

    @Override
    public Theme save(Theme theme) {
        Instant now = Instant.now();
        ThemeEntity existing = themeMapper.selectOneByQuery(byCode(theme));
        if (existing == null) {
            ThemeEntity entity = new ThemeEntity();
            entity.setTenantId(theme.tenantId());
            entity.setThemeCode(theme.code().value());
            applyTo(entity, theme);
            entity.setCreatedAt(now);
            entity.setUpdatedAt(now);
            themeMapper.insert(entity);
            return theme;
        }
        applyTo(existing, theme);
        existing.setUpdatedAt(now);
        themeMapper.update(existing, false);
        return theme;
    }

    @Override
    public Optional<Theme> find(long tenantId, ThemeCode code) {
        ThemeEntity entity = themeMapper.selectOneByQuery(byCode(tenantId, code.value()));
        return Optional.ofNullable(entity).map(this::toDomain);
    }

    @Override
    public List<Theme> findAll(long tenantId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(THEME_ENTITY.TENANT_ID.eq(tenantId))
                .orderBy(THEME_ENTITY.THEME_CODE.asc());
        return themeMapper.selectListByQuery(wrapper).stream().map(this::toDomain).toList();
    }

    private static QueryWrapper byCode(Theme theme) {
        return byCode(theme.tenantId(), theme.code().value());
    }

    private static QueryWrapper byCode(long tenantId, String themeCode) {
        return QueryWrapper.create()
                .where(THEME_ENTITY.TENANT_ID.eq(tenantId))
                .and(THEME_ENTITY.THEME_CODE.eq(themeCode));
    }

    private void applyTo(ThemeEntity entity, Theme theme) {
        entity.setName(theme.name());
        entity.setVariables(toJson(theme.variables()));
        entity.setIsDefault(theme.isDefault());
    }

    private Theme toDomain(ThemeEntity entity) {
        return Theme.of(
                entity.getTenantId(),
                ThemeCode.of(entity.getThemeCode()),
                entity.getName(),
                ThemeVariables.of(parseVariables(entity.getVariables())),
                Boolean.TRUE.equals(entity.getIsDefault()));
    }

    /** 主题变量序列化为 JSON 文本；空集合序列化为 {@code {}}，满足 {@code jsonb} 对象约束。 */
    private String toJson(ThemeVariables variables) {
        try {
            return jsonMapper.writeValueAsString(variables.values());
        } catch (JacksonException ex) {
            throw new NexoraException(
                    SystemErrorCode.CONFIG_VALUE_INVALID,
                    "主题变量无法序列化为 JSON，主题：" + variables);
        }
    }

    /** JSON 文本还原为键值对；非对象或非法 JSON 一律拒绝，不静默当成空主题。 */
    private Map<String, String> parseVariables(String raw) {
        if (raw == null || raw.isBlank()) {
            return Map.of();
        }
        try {
            Map<String, String> parsed =
                    jsonMapper.readValue(raw, new TypeReference<Map<String, String>>() {});
            return parsed == null ? Map.of() : new LinkedHashMap<>(parsed);
        } catch (JacksonException ex) {
            throw new NexoraException(
                    SystemErrorCode.CONFIG_VALUE_INVALID, "主题变量不是合法的 JSON 对象：" + raw);
        }
    }
}
