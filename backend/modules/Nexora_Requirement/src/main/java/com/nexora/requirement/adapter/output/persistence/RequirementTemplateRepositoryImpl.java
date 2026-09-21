package com.nexora.requirement.adapter.output.persistence;

import static com.nexora.requirement.adapter.output.persistence.entity.table.RequirementTemplateEntityTableDef.REQUIREMENT_TEMPLATE_ENTITY;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.requirement.adapter.output.persistence.entity.RequirementTemplateEntity;
import com.nexora.requirement.adapter.output.persistence.mapper.RequirementTemplateMapper;
import com.nexora.requirement.domain.RequirementErrorCode;
import com.nexora.requirement.domain.model.RequirementTemplate;
import com.nexora.requirement.domain.model.RequirementType;
import com.nexora.requirement.domain.repository.RequirementTemplateRepository;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;

/**
 * 需求模板仓储实现（MyBatis-Flex）。
 *
 * <p>所有方法都带 {@code tenant_id}（与 M04 / M05 / M06 的约定一致）。
 *
 * <p><strong>唯一性由两个部分唯一索引保证</strong>（决策 D37）：
 * {@code uk_requirement_template_project}（{@code WHERE project_id IS NOT NULL}）与
 * {@code uk_requirement_template_tenant}（{@code WHERE project_id IS NULL}）。
 * 仓储在写入时捕获 {@link DuplicateKeyException} 并映射为
 * {@code REQUIREMENT_TEMPLATE_NAME_CONFLICT}（409）——把「唯一键冲突」原样抛到
 * HTTP 层会变成 500，而它对用户是「模板名已存在」这个可自助解决的冲突。
 *
 * <p><strong>{@code default_custom_fields} 的 JSON 文本 ↔ {@code Map<Long, String>} 互转</strong>
 * 在本层完成：领域模型持有 Map，实体持有 JSON 文本，而列是 {@code jsonb}
 * （写入必须经过 {@code JsonbStringTypeHandler}，见实体上的注解）。
 *
 * <p><strong>{@link #delete} 是物理删除</strong>：模板与需求没有「属于」关系，
 * 需求只复制了默认值、不引用模板，因此删除模板不影响任何已创建的需求。
 * 这与需求（不提供物理删除，只有 {@code CANCELLED}）刻意不同。
 */
@Repository
public class RequirementTemplateRepositoryImpl implements RequirementTemplateRepository {

    /**
     * 自定义字段默认值的 JSON 形态：{@code {"字段定义id": "值"}}。
     *
     * <p>JSON 对象的键必然是字符串，Jackson 会把 {@code Long} 键写成数字字符串，
     * 读取时再按 {@code Long} 还原——因此这个 Map 可以原样往返。
     */
    private static final TypeReference<Map<Long, String>> CUSTOM_FIELDS_TYPE =
            new TypeReference<>() {
            };

    /**
     * 仅用于 JSON 文本 ↔ Map 的互转。{@code ObjectMapper} 的读写操作是线程安全的，
     * 因此可以安全地作为静态常量复用（每次新建会带来不必要的解析器构建开销）。
     */
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final RequirementTemplateMapper requirementTemplateMapper;

    /**
     * 构造仓储实现。
     *
     * @param requirementTemplateMapper 模板 Mapper
     */
    public RequirementTemplateRepositoryImpl(RequirementTemplateMapper requirementTemplateMapper) {
        this.requirementTemplateMapper = requirementTemplateMapper;
    }

    @Override
    public RequirementTemplate insert(RequirementTemplate template) {
        RequirementTemplateEntity entity = toEntity(template);
        try {
            requirementTemplateMapper.insert(entity);
        } catch (DuplicateKeyException ex) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_TEMPLATE_NAME_CONFLICT,
                    "模板名已存在：" + template.name(),
                    ex);
        }
        return toDomain(entity);
    }

    @Override
    public boolean update(RequirementTemplate template, long expectedVersion) {
        if (template.id() == null) {
            // 没有 id 时 eq(null) 会被 MyBatis-Flex 当成「条件不生效」直接忽略，
            // 于是 WHERE 只剩 tenant_id + version——一次更新会改掉本租户内所有
            // 版本号相同的模板，且不报错
            throw new IllegalArgumentException("乐观锁更新必须携带模板标识（id 不能为空）");
        }
        RequirementTemplateEntity entity = toEntity(template);
        entity.setVersion(expectedVersion + 1);
        QueryWrapper wrapper = QueryWrapper.create()
                .where(REQUIREMENT_TEMPLATE_ENTITY.ID.eq(template.id()))
                .and(REQUIREMENT_TEMPLATE_ENTITY.TENANT_ID.eq(template.tenantId()))
                .and(REQUIREMENT_TEMPLATE_ENTITY.VERSION.eq(expectedVersion));
        try {
            // ignoreNulls = false：改说明、清空默认优先级 / 默认负责人 / 截止偏移
            // 都是合法操作，跳过 null 字段会让它们静默无效
            return requirementTemplateMapper.updateByQuery(entity, false, wrapper) > 0;
        } catch (DuplicateKeyException ex) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_TEMPLATE_NAME_CONFLICT,
                    "模板名已存在：" + template.name(),
                    ex);
        }
    }

    @Override
    public int delete(long tenantId, long id) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(REQUIREMENT_TEMPLATE_ENTITY.TENANT_ID.eq(tenantId))
                .and(REQUIREMENT_TEMPLATE_ENTITY.ID.eq(id));
        return requirementTemplateMapper.deleteByQuery(wrapper);
    }

    @Override
    public Optional<RequirementTemplate> findById(long tenantId, long id) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(REQUIREMENT_TEMPLATE_ENTITY.TENANT_ID.eq(tenantId))
                .and(REQUIREMENT_TEMPLATE_ENTITY.ID.eq(id));
        return Optional.ofNullable(requirementTemplateMapper.selectOneByQuery(wrapper))
                .map(RequirementTemplateRepositoryImpl::toDomain);
    }

    @Override
    public List<RequirementTemplate> listAvailable(long tenantId, Long projectId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(REQUIREMENT_TEMPLATE_ENTITY.TENANT_ID.eq(tenantId))
                .and(REQUIREMENT_TEMPLATE_ENTITY.ENABLED.eq(Boolean.TRUE));
        if (projectId == null) {
            // 只列租户级模板
            wrapper.and(REQUIREMENT_TEMPLATE_ENTITY.PROJECT_ID.isNull());
        } else {
            // 项目级（该项目）+ 租户级。OR 组由 MyBatis-Flex 自动加括号，
            // 不会退化成「(tenant AND enabled AND project_id = ?) OR project_id IS NULL」
            // 而把别的租户的模板也带出来
            wrapper.and(REQUIREMENT_TEMPLATE_ENTITY.PROJECT_ID.eq(projectId)
                    .or(REQUIREMENT_TEMPLATE_ENTITY.PROJECT_ID.isNull()));
        }
        wrapper.orderBy(
                REQUIREMENT_TEMPLATE_ENTITY.NAME.asc(), REQUIREMENT_TEMPLATE_ENTITY.ID.asc());
        return requirementTemplateMapper.selectListByQuery(wrapper).stream()
                .map(RequirementTemplateRepositoryImpl::toDomain)
                .toList();
    }

    private static RequirementTemplateEntity toEntity(RequirementTemplate template) {
        RequirementTemplateEntity entity = new RequirementTemplateEntity();
        entity.setId(template.id());
        entity.setTenantId(template.tenantId());
        entity.setProjectId(template.projectId());
        entity.setName(template.name());
        entity.setDescription(template.description());
        entity.setDefaultType(
                template.defaultType() == null ? null : template.defaultType().name());
        entity.setDefaultPriority(template.defaultPriority());
        entity.setDefaultOwnerEmployeeId(template.defaultOwnerEmployeeId());
        entity.setDefaultDueOffsetDays(template.defaultDueOffsetDays());
        entity.setDefaultCustomFields(toJson(template.defaultCustomFields()));
        entity.setEnabled(template.enabled());
        entity.setVersion(template.version());
        entity.setCreatedAt(template.createdAt());
        entity.setCreatedBy(template.createdBy());
        entity.setUpdatedAt(template.updatedAt());
        entity.setUpdatedBy(template.updatedBy());
        return entity;
    }

    private static RequirementTemplate toDomain(RequirementTemplateEntity entity) {
        return new RequirementTemplate(
                entity.getId(),
                entity.getTenantId() == null ? 0L : entity.getTenantId(),
                entity.getProjectId(),
                entity.getName(),
                entity.getDescription(),
                entity.getDefaultType() == null
                        ? null : RequirementType.valueOf(entity.getDefaultType()),
                entity.getDefaultPriority(),
                entity.getDefaultOwnerEmployeeId(),
                entity.getDefaultDueOffsetDays(),
                fromJson(entity.getDefaultCustomFields()),
                Boolean.TRUE.equals(entity.getEnabled()),
                entity.getVersion() == null ? 0L : entity.getVersion(),
                entity.getCreatedAt(),
                entity.getCreatedBy(),
                entity.getUpdatedAt(),
                entity.getUpdatedBy());
    }

    /**
     * 把默认自定义字段序列化成 JSON 文本。
     *
     * <p>空 Map 写成 {@code {}} 而不是 {@code NULL}：领域模型把「没有默认值」与
     * 「默认值为空」归一成同一个 {@code Map.of()}，写 {@code {}} 才能让读写两侧
     * 的表达一致。
     *
     * @param customFields 默认自定义字段
     * @return JSON 文本
     * @throws NexoraException 序列化失败（理论上不可达）
     */
    private static String toJson(Map<Long, String> customFields) {
        try {
            return MAPPER.writeValueAsString(customFields);
        } catch (JsonProcessingException ex) {
            throw new NexoraException(
                    ErrorCode.INTERNAL_ERROR, "序列化模板默认自定义字段失败", ex);
        }
    }

    /**
     * 把 JSON 文本还原成默认自定义字段。
     *
     * <p>列是 {@code jsonb}，因此文本必然是合法 JSON；走到解析失败说明有人绕过本仓储
     * 直接改了库（例如把键写成非数字），此时以 {@code INTERNAL_ERROR} 明确失败，
     * 而不是静默丢掉默认值——静默丢失会让「从模板创建」悄悄少填几个字段。
     *
     * @param json JSON 文本，可为 {@code null}
     * @return 默认自定义字段；{@code null} 或空白返回空 Map
     * @throws NexoraException 解析失败
     */
    private static Map<Long, String> fromJson(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return MAPPER.readValue(json, CUSTOM_FIELDS_TYPE);
        } catch (JsonProcessingException ex) {
            throw new NexoraException(
                    ErrorCode.INTERNAL_ERROR,
                    "解析模板默认自定义字段失败：" + json,
                    ex);
        }
    }
}
