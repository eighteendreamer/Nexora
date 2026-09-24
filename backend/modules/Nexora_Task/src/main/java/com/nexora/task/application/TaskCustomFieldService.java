package com.nexora.task.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.system.api.CustomFieldDefinitionSnapshot;
import com.nexora.task.api.TaskApiErrorCode;
import com.nexora.task.application.command.ReplaceTaskCustomFieldValuesCommand;
import com.nexora.task.application.query.TaskCustomFieldListView;
import com.nexora.task.application.query.TaskCustomFieldOptionView;
import com.nexora.task.application.query.TaskCustomFieldView;
import com.nexora.task.domain.TaskErrorCode;
import com.nexora.task.domain.model.ProjectRole;
import com.nexora.task.domain.model.Task;
import com.nexora.task.domain.model.TaskEditor;
import com.nexora.task.domain.model.TaskMutation;
import com.nexora.task.infrastructure.SystemFacadeAdapter;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 任务级自定义字段用例（读取 + 写入编排）。
 *
 * <p>对应 {@code 04-api-contract.md} §10.2。取值数据的<strong>权威在 M04</strong>
 * （{@code sys_custom_field_value}），M08 只做两件事：读合并、编排写入。
 *
 * <p><strong>M08 不直接写 M04 的表</strong>：跨模块直接改数据库属明确禁止。
 * 合规路径是 M04 提供的写入门面（{@code CustomFieldWriteFacade}）。
 *
 * <p><strong>{@code entityType} 是小写 {@code "task"}</strong>：契约 §10.2 写的是
 * 大写 {@code "TASK"}，但核对 M04 迁移注释（「挂载的业务对象类型，由业务模块约定」）
 * 与 M07 的决策 D42（小写单数模块短名）后确认为<strong>小写</strong>。
 * 取值点收在 {@link SystemFacadeAdapter#ENTITY_TYPE} 一处。
 *
 * <p><strong>读降级、写失败</strong>：M04 不可用时读返回空列表（不阻断任务详情），
 * 写一律失败——写操作<strong>不做降级</strong>。
 *
 * <p><strong>乐观锁需要显式推进</strong>：取值存在 M04 的表里，任务行上没有它们的版本。
 * 契约要求写入走任务的 {@code version}，因此本类在写入前用一次
 * <strong>空变更的基本信息更新</strong>把版本推进（空变更不写变更记录），
 * 于是并发的两次写入只有一次成功——若不推进版本，
 * 「两个标签页各改一半字段」会静默互相覆盖
 * （与 M07 的 {@code RequirementCustomFieldService} 同一做法）。
 */
@Service
public class TaskCustomFieldService {

    private static final Logger log = LoggerFactory.getLogger(TaskCustomFieldService.class);

    private final TaskAccessGuard guard;
    private final TaskWriteSupport writeSupport;
    private final SystemFacadeAdapter systemAdapter;
    private final JsonMapper jsonMapper;

    /**
     * 构造服务。
     *
     * @param guard         任务访问守卫
     * @param writeSupport  写用例公共动作（推进乐观锁版本）
     * @param systemAdapter M04 适配器（定义 / 取值 / 写入门面）
     * @param jsonMapper    JSON 解析器（把 M04 的 {@code options} JSON 文本还原为结构）
     */
    public TaskCustomFieldService(
            TaskAccessGuard guard,
            TaskWriteSupport writeSupport,
            SystemFacadeAdapter systemAdapter,
            JsonMapper jsonMapper) {
        this.guard = guard;
        this.writeSupport = writeSupport;
        this.systemAdapter = systemAdapter;
        this.jsonMapper = jsonMapper;
    }

    /**
     * 读取任务的自定义字段（定义 + 取值合并）。
     *
     * <p>只返回<strong>启用中</strong>的定义：停用的定义不再展示，但历史取值不删
     * ——删掉会让「这条任务曾经填过什么」无从追溯。
     *
     * <p>M04 不可用时返回空结果（读降级），而不是让整个读接口失败。
     *
     * @param taskId 任务标识
     * @return 自定义字段列表读模型
     * @throws NexoraException 项目模块不可用（503）／任务不可见（404）
     */
    @Transactional(readOnly = true)
    public TaskCustomFieldListView list(long taskId) {
        long tenantId = guard.tenantId();
        guard.requireVisibleTask(taskId);
        if (!systemAdapter.customFieldAvailable()) {
            return new TaskCustomFieldListView(List.of(), 0L);
        }
        List<CustomFieldDefinitionSnapshot> definitions =
                systemAdapter.customFieldDefinitions(tenantId);
        Map<Long, String> values = systemAdapter.customFieldValues(tenantId, taskId);
        List<TaskCustomFieldView> items = new ArrayList<>();
        for (CustomFieldDefinitionSnapshot definition : definitions) {
            if (!definition.enabled()) {
                continue;
            }
            items.add(new TaskCustomFieldView(
                    definition.code(),
                    definition.label(),
                    definition.fieldType(),
                    values.get(definition.id()),
                    optionsOf(definition)));
        }
        return new TaskCustomFieldListView(items, items.size());
    }

    /**
     * 整体替换任务级自定义字段取值（权限 {@code task:custom-field:manage}）。
     *
     * <p>顺序是「校验取值 → 断言写入通道 → 推进版本 → 写入」：
     * 取值本身不合法必须先得到它应有的 400，而不是被依赖不可用的 503 掩盖。
     *
     * <p><strong>终态任务拒绝写入</strong>：自定义字段是任务本身的属性，
     * 因此与 {@code PATCH} 一样受 {@code CANCELLED} / {@code VERIFIED} 限制
     * （而评论与附件是协作痕迹，不受限制）。
     *
     * @param taskId  任务标识
     * @param command 替换命令
     * @throws NexoraException 不可见（404）／已归档（409）／角色不足（403）／
     *                         只读任务（409）／版本缺失或冲突（400/409）／
     *                         取值不合法（400）／依赖不可用（503）
     */
    @Transactional
    public void replaceValues(long taskId, ReplaceTaskCustomFieldValuesCommand command) {
        long tenantId = guard.tenantId();
        TaskAccessGuard.TaskAccess access = guard.requireWritableTask(taskId, ProjectRole.MEMBER);
        Task task = access.task();
        if (task.isReadOnly()) {
            throw new NexoraException(
                    TaskErrorCode.TASK_STATUS_TRANSITION_INVALID,
                    "任务处于 " + task.status() + " 状态（只读），不允许修改自定义字段");
        }
        if (command == null || command.version() == null) {
            throw new NexoraException(
                    TaskErrorCode.TASK_VERSION_MISSING,
                    "替换自定义字段取值必须提供 version（乐观锁）");
        }
        writeSupport.requireVersion(task, command.version());
        systemAdapter.requireCustomFieldAvailable();

        Map<Long, String> values = command.values() == null ? Map.of() : command.values();

        // 空变更的「基本信息更新」：只推进 version 与 updated_at，不写变更记录
        TaskMutation touch = task.updateBasicInfo(
                new TaskEditor(Set.of(), null, null, null, null, null, null, null, null),
                guard.operator(),
                Instant.now());
        writeSupport.persist(access, touch, command.version(), null);
        writeValues(tenantId, taskId, values);

        writeSupport.audit(taskId, "task.custom-field.update", false,
                // 只记「改了哪些字段标识」，**不含取值**：取值可能含敏感信息
                "asRole=" + access.auditRole() + "; fieldIds=" + values.keySet());
    }

    // ── 内部 ─────────────────────────────────────────────────────────────

    /**
     * 调用 M04 的写入门面，把「取值不合法」翻译成本模块的错误码。
     *
     * <p><strong>依赖不可用不翻译</strong>：{@code API_DEPENDENCY_MISSING} 是 503，
     * 伪装成 400 会让调用方以为是自己的参数错了（契约 §2.2 的取舍）。
     *
     * @param tenantId 租户标识
     * @param taskId   任务标识
     * @param values   字段标识 → 取值
     * @throws NexoraException 依赖不可用（503）／取值被 M04 拒绝（400）
     */
    private void writeValues(long tenantId, long taskId, Map<Long, String> values) {
        try {
            systemAdapter.replaceCustomFieldValues(tenantId, taskId, values);
        } catch (NexoraException ex) {
            if (ex.getErrorCode() == TaskApiErrorCode.API_DEPENDENCY_MISSING) {
                throw ex;
            }
            throw new NexoraException(
                    TaskErrorCode.TASK_CUSTOM_FIELD_INVALID,
                    "自定义字段取值不合法：" + ex.getMessage());
        }
    }

    /**
     * 解析字段的选项列表（M04 的 {@code options} 是 JSON 文本）。
     *
     * <p>兼容两种既有形态（与 M06 的 {@code ProjectCustomFieldValidator} 一致）：
     *
     * <ul>
     *   <li>{@code [{"code":"P1","label":"P1"}]} / {@code [{"value":"P1","label":"P1"}]}
     *       —— 对象形态；</li>
     *   <li>{@code ["P1","P2"]} —— 纯值数组。</li>
     * </ul>
     *
     * <p><strong>解析失败返回空列表而不是抛异常</strong>：{@code options} 是 M04 存储的
     * 旁路配置，它坏了的时候不该让「查看任务详情」整体失败。
     *
     * @param definition 字段定义
     * @return 选项列表（无法解析或非数组时为空列表）
     */
    private List<TaskCustomFieldOptionView> optionsOf(CustomFieldDefinitionSnapshot definition) {
        JsonNode options = parseJson(definition.options());
        if (options == null || !options.isArray()) {
            return List.of();
        }
        Map<String, String> byCode = new LinkedHashMap<>();
        for (JsonNode option : options) {
            if (option.isTextual()) {
                byCode.put(option.asText(), option.asText());
                continue;
            }
            String code = textOf(option, "code");
            if (code == null) {
                code = textOf(option, "value");
            }
            if (code == null) {
                continue;
            }
            String label = textOf(option, "label");
            byCode.put(code, label == null ? code : label);
        }
        List<TaskCustomFieldOptionView> views = new ArrayList<>(byCode.size());
        byCode.forEach((code, label) -> views.add(new TaskCustomFieldOptionView(code, label)));
        return views;
    }

    /**
     * 读 JSON 对象的某个文本字段。
     *
     * @param node  对象节点
     * @param field 字段名
     * @return 文本值；字段缺失或非文本时为 {@code null}
     */
    private static String textOf(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value != null && value.isTextual() ? value.asText() : null;
    }

    /**
     * 解析 JSON 文本（失败返回 {@code null}）。
     *
     * @param json JSON 文本，可为 {@code null}
     * @return 解析结果；空值或解析失败时为 {@code null}
     */
    private JsonNode parseJson(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return jsonMapper.readTree(json);
        } catch (JacksonException ex) {
            log.warn("自定义字段的 options 不是合法 JSON，按「无选项」处理：{}", json);
            return null;
        }
    }
}
