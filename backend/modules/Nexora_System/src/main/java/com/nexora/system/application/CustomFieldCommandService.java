package com.nexora.system.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.tenant.TenantContext;
import com.nexora.system.application.command.CreateCustomFieldDefinitionCommand;
import com.nexora.system.application.command.DeleteCustomFieldDefinitionCommand;
import com.nexora.system.application.command.ReplaceCustomFieldValuesCommand;
import com.nexora.system.application.command.UpdateCustomFieldDefinitionCommand;
import com.nexora.system.domain.SystemErrorCode;
import com.nexora.system.domain.event.CustomFieldDefinitionChangedEvent;
import com.nexora.system.domain.model.CustomFieldCode;
import com.nexora.system.domain.model.CustomFieldDefinition;
import com.nexora.system.domain.model.FieldType;
import com.nexora.system.domain.repository.CustomFieldRepository;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 自定义字段写用例（字段定义 + 取值）。
 *
 * <p>对应 {@code 04-api-contract.md} §7。全部是<strong>租户级</strong>数据，
 * 方法一律带 {@code tenantId}。
 *
 * <p><strong>只提供机制，不校验业务语义</strong>（决策 D14）：{@code user} /
 * {@code department} 类型的值是否是本租户的有效对象，需要跨模块查询，
 * 放在这里会让 M04 依赖 M01–M03，模块边界彻底破裂。取值语义由使用方业务模块负责，
 * 本服务只校验格式（由 {@code FieldType} 完成）。
 */
@Service
public class CustomFieldCommandService {

    private static final Logger log =
            LoggerFactory.getLogger(CustomFieldCommandService.class);

    /** 字段定义变更动作，与 {@code 06-event-contract.md} §2.3 的 {@code action} 对齐。 */
    private static final String ACTION_CREATE = "CREATE";

    private static final String ACTION_UPDATE = "UPDATE";
    private static final String ACTION_DELETE = "DELETE";

    private final CustomFieldRepository customFieldRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final AuditEventPublisher auditPublisher;

    /**
     * 构造服务。
     *
     * @param customFieldRepository 自定义字段仓储
     * @param eventPublisher        领域事件发布器
     * @param auditPublisher        审计发布器
     */
    public CustomFieldCommandService(
            CustomFieldRepository customFieldRepository,
            ApplicationEventPublisher eventPublisher,
            AuditEventPublisher auditPublisher) {
        this.customFieldRepository = customFieldRepository;
        this.eventPublisher = eventPublisher;
        this.auditPublisher = auditPublisher;
    }

    /**
     * 创建字段定义。
     *
     * <p>先查重再保存：仓储按 {@code (tenantId, entityType, code)} 做「存在即更新」，
     * 不先拦一道的话「创建」会静默覆盖已有字段定义，而该字段的取值还在。
     *
     * @param tenantId 租户标识
     * @param command  创建命令
     * @return 新建的字段定义
     * @throws NexoraException 编码重复、字段类型不支持或选项缺失
     */
    @Transactional
    public CustomFieldDefinition createDefinition(
            long tenantId, CreateCustomFieldDefinitionCommand command) {
        String entityType = requireEntityType(command.entityType());
        CustomFieldCode code = CustomFieldCode.of(command.code());
        if (customFieldRepository.findDefinition(tenantId, entityType, code).isPresent()) {
            throw new NexoraException(
                    SystemErrorCode.CUSTOM_FIELD_CODE_DUPLICATED,
                    "字段编码已存在：" + entityType + "." + code.value());
        }
        CustomFieldDefinition definition = CustomFieldDefinition.of(
                null,
                tenantId,
                entityType,
                code,
                command.label(),
                parseFieldType(command.fieldType()),
                command.required(),
                command.defaultValue(),
                command.options(),
                command.validation(),
                command.sortOrder(),
                command.enabled() == null || command.enabled());
        CustomFieldDefinition saved = customFieldRepository.saveDefinition(definition);
        publish(saved, ACTION_CREATE);
        CommandSupport.audit(
                auditPublisher,
                "system",
                "system.custom-field.create",
                String.valueOf(saved.id()),
                false,
                "创建字段定义 " + entityType + "." + code.value());
        return saved;
    }

    /**
     * 修改字段定义（部分更新）。
     *
     * <p>字段编码与字段类型不可改：编码是业务模块回填取值的引用键；类型一旦改动，
     * 已存取值可能再也解析不回去（比如 {@code string} 改成 {@code number}），
     * 而这些值分散在各业务模块的表里，本模块无法一次性修正。需要换类型就新建一个字段
     * 并把取值迁过去——迁移是显式的，才不会有人不知情地丢数据。
     *
     * @param tenantId 租户标识
     * @param fieldId  字段标识
     * @param command  修改命令，字段为 {@code null} 表示不修改
     * @return 修改后的字段定义
     * @throws NexoraException 字段定义不存在或修改后不满足不变式
     */
    @Transactional
    public CustomFieldDefinition updateDefinition(
            long tenantId, long fieldId, UpdateCustomFieldDefinitionCommand command) {
        CustomFieldDefinition definition = requireDefinition(tenantId, fieldId);
        CustomFieldDefinition updated = CustomFieldDefinition.of(
                definition.id(),
                definition.tenantId(),
                definition.entityType(),
                definition.code(),
                command.label() == null || command.label().isBlank()
                        ? definition.label()
                        : command.label(),
                definition.fieldType(),
                command.required() == null ? definition.required() : command.required(),
                command.defaultValue() == null ? definition.defaultValue() : command.defaultValue(),
                command.options() == null ? definition.options() : command.options(),
                command.validation() == null ? definition.validation() : command.validation(),
                command.sortOrder() == null ? definition.sortOrder() : command.sortOrder(),
                command.enabled() == null ? definition.enabled() : command.enabled());
        CustomFieldDefinition saved = customFieldRepository.saveDefinition(updated);
        publish(saved, ACTION_UPDATE);
        CommandSupport.audit(
                auditPublisher,
                "system",
                "system.custom-field.update",
                String.valueOf(fieldId),
                false,
                "修改字段定义 " + saved.entityType() + "." + saved.code().value());
        return saved;
    }

    /**
     * 删除字段定义（高危，需二次确认）。
     *
     * <p><strong>先查影响行数再删</strong>：删除定义会连带删除该字段的所有取值
     * （外键 CASCADE），因此影响行数要同时写进审计与日志——这是「删定义丢数据」
     * 这类操作的唯一护栏，事后追责与告警都靠它（决策 D26）。
     *
     * @param tenantId 租户标识
     * @param fieldId  字段标识
     * @param command  删除命令
     * @throws NexoraException 字段定义不存在或未二次确认
     */
    @Transactional
    public void deleteDefinition(
            long tenantId, long fieldId, DeleteCustomFieldDefinitionCommand command) {
        CommandSupport.requireConfirmed(command.confirmed(), "删除自定义字段定义");
        CustomFieldDefinition definition = requireDefinition(tenantId, fieldId);
        long affected = customFieldRepository.countValues(tenantId, fieldId);
        customFieldRepository.deleteDefinition(tenantId, fieldId);
        log.warn(
                "删除自定义字段定义 {}.{}（fieldId={}，租户={}），连带删除取值 {} 条",
                definition.entityType(),
                definition.code().value(),
                fieldId,
                TenantContext.get(),
                affected);
        publish(definition, ACTION_DELETE);
        CommandSupport.audit(
                auditPublisher,
                "system",
                "system.custom-field.delete",
                String.valueOf(fieldId),
                true,
                "删除字段定义 " + definition.entityType() + "." + definition.code().value()
                        + "，影响取值 " + affected + " 条");
    }

    /**
     * 整体替换某业务对象的自定义字段取值。
     *
     * <p>写入前逐个校验：字段必须存在、必须属于同一个业务对象类型，取值必须能被
     * 该字段类型解析（含必填校验）。<strong>不校验取值是否指向本租户的有效对象</strong>——
     * 那是使用方业务模块的职责（决策 D14）。
     *
     * @param tenantId 租户标识
     * @param command  替换命令
     * @throws NexoraException 字段不存在、不属于该业务对象类型或取值格式非法
     */
    @Transactional
    public void replaceValues(long tenantId, ReplaceCustomFieldValuesCommand command) {
        String entityType = requireEntityType(command.entityType());
        Map<Long, String> values = command.values() == null ? Map.of() : command.values();
        for (Map.Entry<Long, String> entry : values.entrySet()) {
            CustomFieldDefinition definition = customFieldRepository
                    .findDefinition(tenantId, entry.getKey())
                    .orElseThrow(() -> new NexoraException(
                            SystemErrorCode.CUSTOM_FIELD_NOT_FOUND,
                            "字段定义不存在，id=" + entry.getKey()));
            if (!definition.entityType().equals(entityType)) {
                throw new NexoraException(
                        SystemErrorCode.CUSTOM_FIELD_NOT_FOUND,
                        "字段 " + definition.code().value() + " 不属于业务对象类型 " + entityType);
            }
            definition.assertValueAcceptable(entry.getValue());
        }
        customFieldRepository.replaceValues(tenantId, entityType, command.entityId(), values);
        CommandSupport.audit(
                auditPublisher,
                "system",
                "system.custom-field.values.replace",
                entityType + ":" + command.entityId(),
                false,
                "替换业务对象 " + entityType + "#" + command.entityId() + " 的字段取值 "
                        + values.size() + " 项");
    }

    // ------------------------------------------------------------ 内部

    private CustomFieldDefinition requireDefinition(long tenantId, long fieldId) {
        return customFieldRepository
                .findDefinition(tenantId, fieldId)
                .orElseThrow(() -> new NexoraException(
                        SystemErrorCode.CUSTOM_FIELD_NOT_FOUND, "字段定义不存在，id=" + fieldId));
    }

    private void publish(CustomFieldDefinition definition, String action) {
        eventPublisher.publishEvent(CustomFieldDefinitionChangedEvent.of(
                definition.tenantId(),
                definition.entityType(),
                definition.id(),
                definition.code().value(),
                action));
    }

    private static String requireEntityType(String entityType) {
        if (entityType == null || entityType.isBlank()) {
            throw new NexoraException(SystemErrorCode.CONFIG_VALUE_INVALID, "业务对象类型不能为空");
        }
        return entityType.trim();
    }

    private static FieldType parseFieldType(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new NexoraException(SystemErrorCode.CUSTOM_FIELD_VALUE_INVALID, "字段类型不能为空");
        }
        return FieldType.fromExternal(raw);
    }
}
