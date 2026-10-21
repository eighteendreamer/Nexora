package com.nexora.system.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.NexoraException;
import org.springframework.dao.DuplicateKeyException;
import com.nexora.system.application.command.CreateDictionaryItemCommand;
import com.nexora.system.application.command.CreateDictionaryTypeCommand;
import com.nexora.system.application.command.DeleteDictionaryTypeCommand;
import com.nexora.system.application.command.UpdateDictionaryItemCommand;
import com.nexora.system.application.command.UpdateDictionaryTypeCommand;
import com.nexora.system.domain.SystemErrorCode;
import com.nexora.system.domain.event.DictionaryChangedEvent;
import com.nexora.system.domain.model.DictionaryCode;
import com.nexora.system.domain.model.DictionaryItem;
import com.nexora.system.domain.model.DictionaryType;
import com.nexora.system.domain.repository.DictionaryRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 字典写用例（字典类型 + 字典项）。
 *
 * <p>对应 {@code 04-api-contract.md} §6。字典是<strong>两级配置</strong>：
 * {@code tenantId = 0} 为平台内置，租户可自建自己的字典，因此所有方法都显式带
 * {@code tenantId}，并且不提供「不带租户」的重载。
 *
 * <p>项级操作要求同时给出 {@code typeId}：仓储没有「按项 id 直查」的方法，
 * 只能按类型列出后定位；顺带还能确认这个项确实属于该类型与租户，
 * 避免拿着别的租户的 itemId 来删。
 */
@Service
public class DictionaryCommandService {

    private final DictionaryRepository dictionaryRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final AuditEventPublisher auditPublisher;

    /**
     * 构造服务。
     *
     * @param dictionaryRepository 字典仓储
     * @param eventPublisher       领域事件发布器
     * @param auditPublisher       审计发布器
     */
    public DictionaryCommandService(
            DictionaryRepository dictionaryRepository,
            ApplicationEventPublisher eventPublisher,
            AuditEventPublisher auditPublisher) {
        this.dictionaryRepository = dictionaryRepository;
        this.eventPublisher = eventPublisher;
        this.auditPublisher = auditPublisher;
    }

    /**
     * 创建字典类型。
     *
     * <p>先查重再保存：仓储的 {@code saveType} 是「按 (tenantId, code) 存在即更新」的
     * upsert 语义，不先拦一道的话，「创建」会静默变成「覆盖已有字典」。
     * 新建的类型固定 {@code builtIn = false}——内置类型由迁移脚本注入，
     * 界面不该有能力把自建类型伪装成内置（内置类型不可删除，伪装等于绕开删除保护）。
     *
     * @param tenantId 租户标识，{@code 0} 表示平台内置
     * @param command  创建命令
     * @return 新建的字典类型
     * @throws NexoraException 编码已存在或名称非法
     */
    @Transactional
    public DictionaryType createType(long tenantId, CreateDictionaryTypeCommand command) {
        DictionaryCode code = DictionaryCode.of(command.code());
        if (dictionaryRepository.findType(tenantId, code).isPresent()) {
            throw new NexoraException(
                    SystemErrorCode.DICTIONARY_CODE_DUPLICATED, "字典编码已存在：" + code.value());
        }
        DictionaryType type = DictionaryType.of(
                null, tenantId, code, command.name(), normalize(command.description()), false);
        // ⚠️⚠️ 「先查后插」在并发下必然漏：两个请求都查到「不存在」，第二个 INSERT 撞
        //    `uk_sys_dictionary_type`。库层防线是对的，但异常是 DuplicateKeyException，
        //    不翻译就会落到 500（2026-10-21 并发冒烟实测：201 + 500）。
        //    翻译成**同一个**业务码，用户才看得到「编码已存在」而不是「服务器内部错误」。
        DictionaryType saved;
        try {
            saved = dictionaryRepository.saveType(type);
        } catch (DuplicateKeyException conflict) {
            throw new NexoraException(
                    SystemErrorCode.DICTIONARY_CODE_DUPLICATED, "字典编码已存在：" + code.value());
        }
        publish(tenantId, saved.code().value());
        CommandSupport.audit(
                auditPublisher,
                "system",
                "system.dictionary.type.create",
                String.valueOf(saved.id()),
                false,
                "创建字典类型 " + code.value());
        return saved;
    }

    /**
     * 修改字典类型的名称与说明。
     *
     * <p>编码不可改：它是各模块引用下拉项的稳定标识，改了会让引用方取不到值。
     * 内置标记也不可改（见 {@link #createType}）。
     *
     * @param tenantId 租户标识
     * @param typeId   类型标识
     * @param command  修改命令，字段为 {@code null} 表示不修改
     * @return 修改后的字典类型
     * @throws NexoraException 字典类型不存在
     */
    @Transactional
    public DictionaryType updateType(
            long tenantId, long typeId, UpdateDictionaryTypeCommand command) {
        DictionaryType type = requireType(tenantId, typeId);
        DictionaryType updated = DictionaryType.of(
                type.id(),
                type.tenantId(),
                type.code(),
                command.name() == null || command.name().isBlank() ? type.name() : command.name(),
                command.description() == null ? type.description() : command.description(),
                type.builtIn());
        DictionaryType saved = dictionaryRepository.saveType(updated);
        publish(tenantId, saved.code().value());
        CommandSupport.audit(
                auditPublisher,
                "system",
                "system.dictionary.type.update",
                String.valueOf(typeId),
                false,
                "修改字典类型 " + saved.code().value());
        return saved;
    }

    /**
     * 删除字典类型（高危，需二次确认）。
     *
     * <p>删除会连带删除其<strong>所有字典项</strong>（外键 CASCADE），因此先要求确认；
     * 内置类型由 {@code DictionaryType#assertDeletable()} 挡住——平台代码可能依赖它，
     * 删掉会让别人的下拉框变空。
     *
     * @param tenantId 租户标识
     * @param typeId   类型标识
     * @param command  删除命令
     * @throws NexoraException 字典类型不存在、内置或未二次确认
     */
    @Transactional
    public void deleteType(long tenantId, long typeId, DeleteDictionaryTypeCommand command) {
        CommandSupport.requireConfirmed(command.confirmed(), "删除字典类型");
        DictionaryType type = requireType(tenantId, typeId);
        type.assertDeletable();
        dictionaryRepository.deleteType(tenantId, typeId);
        publish(tenantId, type.code().value());
        CommandSupport.audit(
                auditPublisher,
                "system",
                "system.dictionary.type.delete",
                String.valueOf(typeId),
                true,
                "删除字典类型 " + type.code().value() + "，其字典项一并删除");
    }

    /**
     * 创建字典项。
     *
     * @param tenantId 租户标识
     * @param typeId   所属类型标识
     * @param command  创建命令
     * @return 新建的字典项
     * @throws NexoraException 字典类型不存在或项编码重复
     */
    @Transactional
    public DictionaryItem createItem(
            long tenantId, long typeId, CreateDictionaryItemCommand command) {
        DictionaryType type = requireType(tenantId, typeId);
        String code = requireItemCode(command.code());
        boolean duplicated = dictionaryRepository.findItems(tenantId, typeId).stream()
                .anyMatch(item -> item.code().equals(code));
        if (duplicated) {
            throw new NexoraException(
                    SystemErrorCode.DICTIONARY_CODE_DUPLICATED,
                    "字典 " + type.code().value() + " 下项编码已存在：" + code);
        }
        // ⚠️⚠️ `value` 在 DTO 上是**可选**（"实际值，可为 null"），而库里是 `NOT NULL`。
        //    两者同时成立只有一条路：**未给就取编码**（字典的通行约定 —— `code` 是键、
        //    `value` 是落库值，绝大多数场景两者相同；不同时调用方显式给）。
        //    ⚠️ 2026-10-21 全链路冒烟抓到的现场：不传 `value` → ORM 显式写 NULL →
        //    撞 NOT NULL → **500 INTERNAL_ERROR**（而不是 400，也不是「用编码兜底」）。
        String value = command.value() == null || command.value().isBlank()
                ? code
                : command.value();
        DictionaryItem item = DictionaryItem.of(
                null,
                tenantId,
                typeId,
                code,
                command.label(),
                value,
                command.sortOrder(),
                command.enabled() == null || command.enabled());
        DictionaryItem saved = dictionaryRepository.saveItem(item);
        publish(tenantId, type.code().value());
        CommandSupport.audit(
                auditPublisher,
                "system",
                "system.dictionary.item.create",
                String.valueOf(saved.id()),
                false,
                "字典 " + type.code().value() + " 新增项 " + code);
        return saved;
    }

    /**
     * 修改字典项（部分更新）。
     *
     * <p>项编码不可改：它与类型编码一起构成各模块引用下拉项的稳定标识。
     *
     * @param tenantId 租户标识
     * @param typeId   所属类型标识
     * @param itemId   项标识
     * @param command  修改命令，字段为 {@code null} 表示不修改
     * @return 修改后的字典项
     * @throws NexoraException 字典类型或字典项不存在
     */
    @Transactional
    public DictionaryItem updateItem(
            long tenantId, long typeId, long itemId, UpdateDictionaryItemCommand command) {
        DictionaryType type = requireType(tenantId, typeId);
        DictionaryItem item = requireItem(tenantId, type, itemId);
        DictionaryItem updated = DictionaryItem.of(
                item.id(),
                item.tenantId(),
                item.typeId(),
                item.code(),
                command.label() == null || command.label().isBlank()
                        ? item.label()
                        : command.label(),
                command.value() == null ? item.value() : command.value(),
                command.sortOrder() == null ? item.sortOrder() : command.sortOrder(),
                command.enabled() == null ? item.enabled() : command.enabled());
        DictionaryItem saved = dictionaryRepository.saveItem(updated);
        publish(tenantId, type.code().value());
        CommandSupport.audit(
                auditPublisher,
                "system",
                "system.dictionary.item.update",
                String.valueOf(itemId),
                false,
                "字典 " + type.code().value() + " 修改项 " + item.code());
        return saved;
    }

    /**
     * 删除字典项。
     *
     * @param tenantId 租户标识
     * @param typeId   所属类型标识
     * @param itemId   项标识
     * @throws NexoraException 字典类型或字典项不存在
     */
    @Transactional
    public void deleteItem(long tenantId, long typeId, long itemId) {
        DictionaryType type = requireType(tenantId, typeId);
        DictionaryItem item = requireItem(tenantId, type, itemId);
        dictionaryRepository.deleteItem(tenantId, itemId);
        publish(tenantId, type.code().value());
        CommandSupport.audit(
                auditPublisher,
                "system",
                "system.dictionary.item.delete",
                String.valueOf(itemId),
                false,
                "字典 " + type.code().value() + " 删除项 " + item.code());
    }

    // ------------------------------------------------------------ 内部

    private DictionaryType requireType(long tenantId, long typeId) {
        return dictionaryRepository
                .findTypeById(tenantId, typeId)
                .orElseThrow(() -> new NexoraException(
                        SystemErrorCode.DICTIONARY_NOT_FOUND, "字典类型不存在，id=" + typeId));
    }

    private DictionaryItem requireItem(long tenantId, DictionaryType type, long itemId) {
        return dictionaryRepository.findItems(tenantId, type.id()).stream()
                .filter(item -> item.id() != null && item.id() == itemId)
                .findFirst()
                .orElseThrow(() -> new NexoraException(
                        SystemErrorCode.DICTIONARY_NOT_FOUND,
                        "字典 " + type.code().value() + " 下不存在该项，itemId=" + itemId));
    }

    private void publish(long tenantId, String typeCode) {
        eventPublisher.publishEvent(DictionaryChangedEvent.of(tenantId, typeCode));
    }

    private static String requireItemCode(String code) {
        if (code == null || code.isBlank()) {
            throw new NexoraException(SystemErrorCode.CONFIG_VALUE_INVALID, "字典项编码不能为空");
        }
        return code.trim();
    }

    private static String normalize(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
