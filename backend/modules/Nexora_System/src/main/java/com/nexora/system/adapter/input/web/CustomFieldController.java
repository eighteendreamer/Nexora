package com.nexora.system.adapter.input.web;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import com.nexora.system.adapter.input.web.dto.CreateCustomFieldRequest;
import com.nexora.system.adapter.input.web.dto.CustomFieldDefinitionResponse;
import com.nexora.system.adapter.input.web.dto.CustomFieldImpactResponse;
import com.nexora.system.adapter.input.web.dto.CustomFieldValuesResponse;
import com.nexora.system.adapter.input.web.dto.ReplaceCustomFieldValuesRequest;
import com.nexora.system.adapter.input.web.dto.UpdateCustomFieldRequest;
import com.nexora.system.application.CustomFieldCommandService;
import com.nexora.system.application.CustomFieldQueryService;
import com.nexora.system.application.command.CreateCustomFieldDefinitionCommand;
import com.nexora.system.application.command.DeleteCustomFieldDefinitionCommand;
import com.nexora.system.application.command.ReplaceCustomFieldValuesCommand;
import com.nexora.system.application.command.UpdateCustomFieldDefinitionCommand;
import com.nexora.system.domain.SystemErrorCode;
import com.nexora.system.domain.model.CustomFieldDefinition;
import com.nexora.system.domain.repository.CustomFieldRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 自定义字段接口（字段定义 + 取值）。
 *
 * <p>对应 {@code 04-api-contract.md} §7，权限见 §11。
 *
 * <p>本控制器挂两个基路径（{@code /custom-fields} 与 {@code /custom-field-values}），
 * 因此类级映射取公共父路径 {@code /api/v1/system}。
 *
 * <p>租户标识一律取自 {@link TenantContext}：字段定义与取值都是租户级数据。
 *
 * <p><strong>已知的一处越层调用</strong>：{@link #impact} 需要字段定义所属的业务对象类型
 * 来填充 {@code entityTypes}，而 {@code CustomFieldQueryService} 只暴露
 * 「按业务对象类型列定义」与「统计取值条数」，没有「按字段标识取定义」。
 * 本次交付不允许改动 {@code application/}，故这里直接读领域仓储
 * {@link CustomFieldRepository}。**待应用层补一个按标识取定义的读方法后应改回走用例服务。**
 */
@Tag(name = "系统自定义字段", description = "字段定义管理、取值读写与删除影响评估")
@RestController
@RequestMapping("/api/v1/system")
public class CustomFieldController {

    private final CustomFieldCommandService commandService;
    private final CustomFieldQueryService queryService;
    private final CustomFieldRepository customFieldRepository;
    private final JsonMapper jsonMapper;

    /**
     * 构造控制器。
     *
     * @param commandService        自定义字段写用例
     * @param queryService          自定义字段读用例
     * @param customFieldRepository 自定义字段仓储（仅用于影响评估取所属业务对象类型）
     * @param jsonMapper            JSON 解析器，用于把领域里的 JSON 文本还原为结构
     */
    public CustomFieldController(
            CustomFieldCommandService commandService,
            CustomFieldQueryService queryService,
            CustomFieldRepository customFieldRepository,
            JsonMapper jsonMapper) {
        this.commandService = commandService;
        this.queryService = queryService;
        this.customFieldRepository = customFieldRepository;
        this.jsonMapper = jsonMapper;
    }

    /**
     * 查询某业务对象类型的字段定义列表。
     *
     * @param entityType 业务对象类型
     * @return 字段定义列表
     */
    @Operation(summary = "查询字段定义列表")
    @RequiresPermission("system:custom-field:view")
    @GetMapping("/custom-fields")
    public Result<List<CustomFieldDefinitionResponse>> listDefinitions(
            @RequestParam String entityType) {
        return Result.success(
                queryService.listDefinitions(TenantContext.requireId(), entityType).stream()
                        .map(definition ->
                                CustomFieldDefinitionResponse.from(definition, jsonMapper))
                        .toList());
    }

    /**
     * 创建字段定义。
     *
     * @param request 创建请求
     * @return 新建的字段定义
     */
    @Operation(summary = "创建字段定义")
    @RequiresPermission("system:custom-field:manage")
    @PostMapping("/custom-fields")
    @ResponseStatus(HttpStatus.CREATED)
    public Result<CustomFieldDefinitionResponse> createDefinition(
            @Valid @RequestBody CreateCustomFieldRequest request) {
        CustomFieldDefinition definition =
                commandService.createDefinition(
                        TenantContext.requireId(),
                        new CreateCustomFieldDefinitionCommand(
                                request.entityType(),
                                request.code(),
                                request.label(),
                                request.fieldType(),
                                request.required(),
                                request.defaultValue(),
                                jsonText(request.options()),
                                jsonText(request.validation()),
                                request.sortOrder(),
                                request.enabled()));
        return Result.success(CustomFieldDefinitionResponse.from(definition, jsonMapper));
    }

    /**
     * 修改字段定义（部分更新）。
     *
     * @param fieldId 字段标识
     * @param request 修改请求
     * @return 修改后的字段定义
     */
    @Operation(summary = "修改字段定义")
    @RequiresPermission("system:custom-field:manage")
    @PatchMapping("/custom-fields/{fieldId}")
    public Result<CustomFieldDefinitionResponse> updateDefinition(
            @PathVariable long fieldId, @Valid @RequestBody UpdateCustomFieldRequest request) {
        CustomFieldDefinition definition =
                commandService.updateDefinition(
                        TenantContext.requireId(),
                        fieldId,
                        new UpdateCustomFieldDefinitionCommand(
                                request.label(),
                                request.required(),
                                request.defaultValue(),
                                jsonText(request.options()),
                                jsonText(request.validation()),
                                request.sortOrder(),
                                request.enabled()));
        return Result.success(CustomFieldDefinitionResponse.from(definition, jsonMapper));
    }

    /**
     * 删除字段定义（高危，需二次确认）。
     *
     * <p>删除会连带删除该字段的所有取值（外键 CASCADE），
     * 界面应先调 {@link #impact} 拿到影响行数再确认。
     *
     * @param fieldId   字段标识
     * @param confirmed 是否已二次确认
     * @return 空响应
     */
    @Operation(summary = "删除字段定义")
    @RequiresPermission("system:custom-field:manage")
    @DeleteMapping("/custom-fields/{fieldId}")
    public Result<Void> deleteDefinition(
            @PathVariable long fieldId,
            @RequestParam(defaultValue = "false") boolean confirmed) {
        commandService.deleteDefinition(
                TenantContext.requireId(),
                fieldId,
                new DeleteCustomFieldDefinitionCommand(confirmed));
        return Result.success(null);
    }

    /**
     * 评估删除字段定义的影响行数。
     *
     * <p>界面据此提示「将删除 N 条取值」并要求二次确认。对不存在的字段必须报错而不是
     * 返回 0——返回 0 会让界面显示「删除不会影响任何数据」，比报错危险得多（决策 D26）。
     *
     * @param fieldId 字段标识
     * @return 影响评估
     */
    @Operation(summary = "查询删除字段定义的影响行数")
    @RequiresPermission("system:custom-field:view")
    @GetMapping("/custom-fields/{fieldId}/impact")
    public Result<CustomFieldImpactResponse> impact(@PathVariable long fieldId) {
        long tenantId = TenantContext.requireId();
        long valueCount = queryService.countValues(tenantId, fieldId);
        CustomFieldDefinition definition = customFieldRepository
                .findDefinition(tenantId, fieldId)
                .orElseThrow(() -> new NexoraException(
                        SystemErrorCode.CUSTOM_FIELD_NOT_FOUND, "字段定义不存在，id=" + fieldId));
        return Result.success(
                CustomFieldImpactResponse.of(
                        fieldId, valueCount, List.of(definition.entityType())));
    }

    /**
     * 查询某业务对象的全部字段取值。
     *
     * @param entityType 业务对象类型
     * @param entityId   业务对象标识
     * @return 字段标识 → 取值
     */
    @Operation(summary = "查询自定义字段取值")
    @RequiresPermission("system:custom-field:view")
    @GetMapping("/custom-field-values")
    public Result<CustomFieldValuesResponse> findValues(
            @RequestParam String entityType, @RequestParam long entityId) {
        return Result.success(
                CustomFieldValuesResponse.of(
                        entityType,
                        entityId,
                        queryService.findValues(TenantContext.requireId(), entityType, entityId)));
    }

    /**
     * 整体替换某业务对象的字段取值。
     *
     * @param request 替换请求
     * @return 空响应
     */
    @Operation(summary = "替换自定义字段取值")
    @RequiresPermission("system:custom-field:manage")
    @PutMapping("/custom-field-values")
    public Result<Void> replaceValues(
            @Valid @RequestBody ReplaceCustomFieldValuesRequest request) {
        commandService.replaceValues(
                TenantContext.requireId(),
                new ReplaceCustomFieldValuesCommand(
                        request.entityType(), request.entityId(), request.values()));
        return Result.success(null);
    }

    /** 把请求里的 JSON 结构转成领域与数据库使用的 JSON 文本；JSON null 视同未提供。 */
    private static String jsonText(JsonNode node) {
        return node == null || node.isNull() ? null : node.toString();
    }
}
