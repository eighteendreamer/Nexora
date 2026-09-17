package com.nexora.system.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import com.nexora.system.adapter.input.web.dto.CreateDictionaryItemRequest;
import com.nexora.system.adapter.input.web.dto.CreateDictionaryTypeRequest;
import com.nexora.system.adapter.input.web.dto.DictionaryItemResponse;
import com.nexora.system.adapter.input.web.dto.DictionaryTypeResponse;
import com.nexora.system.adapter.input.web.dto.UpdateDictionaryItemRequest;
import com.nexora.system.adapter.input.web.dto.UpdateDictionaryTypeRequest;
import com.nexora.system.application.DictionaryCommandService;
import com.nexora.system.application.DictionaryQueryService;
import com.nexora.system.application.command.CreateDictionaryItemCommand;
import com.nexora.system.application.command.CreateDictionaryTypeCommand;
import com.nexora.system.application.command.DeleteDictionaryTypeCommand;
import com.nexora.system.application.command.UpdateDictionaryItemCommand;
import com.nexora.system.application.command.UpdateDictionaryTypeCommand;
import com.nexora.system.domain.model.DictionaryType;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 字典接口（字典类型 + 字典项）。
 *
 * <p>对应 {@code 04-api-contract.md} §6，权限见 §11。
 *
 * <p><strong>本控制器挂两个基路径</strong>（{@code /dictionaries} 与
 * {@code /dictionary-items}），因此类级映射取公共父路径 {@code /api/v1/system}，
 * 方法上写全相对路径——契约就是这么定的，把项级操作硬塞进 {@code /dictionaries}
 * 会让 URL 与实际语义对不上。
 *
 * <p><strong>项级写操作额外要求 {@code typeId} 查询参数</strong>：契约 §6 的路径里
 * 只有 {@code itemId}，但用例要求同时给出所属类型——仓储没有「按项 id 直查」的方法，
 * 且顺带确认这个项确实属于该类型与租户，避免拿着别的租户的 {@code itemId} 来删。
 * <strong>此处为契约 §6 的补充，需评审确认</strong>；若不愿扩展参数，
 * 替代方案是把路径改为 {@code /dictionaries/{typeId}/items/{itemId}}。
 *
 * <p>租户标识一律取自 {@link TenantContext}：字典是两级配置，
 * {@code tenantId = 0} 为平台内置，租户可自建自己的字典。
 */
@Tag(name = "系统字典", description = "字典类型与字典项的增删改查")
@RestController
@RequestMapping("/api/v1/system")
public class DictionaryController {

    private final DictionaryCommandService commandService;
    private final DictionaryQueryService queryService;

    /**
     * 构造控制器。
     *
     * @param commandService 字典写用例
     * @param queryService   字典读用例
     */
    public DictionaryController(
            DictionaryCommandService commandService, DictionaryQueryService queryService) {
        this.commandService = commandService;
        this.queryService = queryService;
    }

    /**
     * 查询字典类型列表。
     *
     * @return 字典类型列表
     */
    @Operation(summary = "查询字典类型列表")
    @RequiresPermission("system:dictionary:view")
    @GetMapping("/dictionaries")
    public Result<List<DictionaryTypeResponse>> listTypes() {
        return Result.success(
                queryService.listTypes(TenantContext.requireId()).stream()
                        .map(DictionaryTypeResponse::from)
                        .toList());
    }

    /**
     * 创建字典类型。
     *
     * @param request 创建请求
     * @return 新建的字典类型
     */
    @Operation(summary = "创建字典类型")
    @RequiresPermission("system:dictionary:manage")
    @PostMapping("/dictionaries")
    @ResponseStatus(HttpStatus.CREATED)
    public Result<DictionaryTypeResponse> createType(
            @Valid @RequestBody CreateDictionaryTypeRequest request) {
        DictionaryType type =
                commandService.createType(
                        TenantContext.requireId(),
                        new CreateDictionaryTypeCommand(
                                request.code(), request.name(), request.description()));
        return Result.success(DictionaryTypeResponse.from(type));
    }

    /**
     * 修改字典类型（部分更新）。
     *
     * <p>契约 §6 未列出该接口，但用例服务已提供 {@code updateType}，
     * 且管理界面必须有「改字典名」的入口，故在此暴露；权限沿用
     * {@code system:dictionary:manage}。<strong>属契约 §6 的补充，需评审确认。</strong>
     *
     * @param typeId  类型标识
     * @param request 修改请求
     * @return 修改后的字典类型
     */
    @Operation(summary = "修改字典类型")
    @RequiresPermission("system:dictionary:manage")
    @PatchMapping("/dictionaries/{typeId}")
    public Result<DictionaryTypeResponse> updateType(
            @PathVariable long typeId, @Valid @RequestBody UpdateDictionaryTypeRequest request) {
        return Result.success(
                DictionaryTypeResponse.from(
                        commandService.updateType(
                                TenantContext.requireId(),
                                typeId,
                                new UpdateDictionaryTypeCommand(
                                        request.name(), request.description()))));
    }

    /**
     * 删除字典类型（高危，需二次确认）。
     *
     * <p>删除会连带删除其所有字典项（外键 CASCADE），因此必须二次确认；
     * 内置类型由用例拒绝（{@code SYS_DICTIONARY_BUILT_IN_IMMUTABLE}）。
     *
     * @param typeId    类型标识
     * @param confirmed 是否已二次确认
     * @return 空响应
     */
    @Operation(summary = "删除字典类型")
    @RequiresPermission("system:dictionary:manage")
    @DeleteMapping("/dictionaries/{typeId}")
    public Result<Void> deleteType(
            @PathVariable long typeId,
            @RequestParam(defaultValue = "false") boolean confirmed) {
        commandService.deleteType(
                TenantContext.requireId(), typeId, new DeleteDictionaryTypeCommand(confirmed));
        return Result.success(null);
    }

    /**
     * 查询某字典类型下的字典项。
     *
     * @param typeId 类型标识
     * @return 字典项列表
     */
    @Operation(summary = "查询字典项列表")
    @RequiresPermission("system:dictionary:view")
    @GetMapping("/dictionaries/{typeId}/items")
    public Result<List<DictionaryItemResponse>> listItems(@PathVariable long typeId) {
        return Result.success(
                queryService.listItems(TenantContext.requireId(), typeId).stream()
                        .map(DictionaryItemResponse::from)
                        .toList());
    }

    /**
     * 创建字典项。
     *
     * @param typeId  所属类型标识
     * @param request 创建请求
     * @return 新建的字典项
     */
    @Operation(summary = "创建字典项")
    @RequiresPermission("system:dictionary:manage")
    @PostMapping("/dictionaries/{typeId}/items")
    @ResponseStatus(HttpStatus.CREATED)
    public Result<DictionaryItemResponse> createItem(
            @PathVariable long typeId, @Valid @RequestBody CreateDictionaryItemRequest request) {
        return Result.success(
                DictionaryItemResponse.from(
                        commandService.createItem(
                                TenantContext.requireId(),
                                typeId,
                                new CreateDictionaryItemCommand(
                                        request.code(),
                                        request.label(),
                                        request.value(),
                                        request.sortOrder(),
                                        request.enabled()))));
    }

    /**
     * 修改字典项（部分更新）。
     *
     * @param typeId  所属类型标识，来自查询参数（见类注释）
     * @param itemId  项标识
     * @param request 修改请求
     * @return 修改后的字典项
     */
    @Operation(summary = "修改字典项")
    @RequiresPermission("system:dictionary:manage")
    @PatchMapping("/dictionary-items/{itemId}")
    public Result<DictionaryItemResponse> updateItem(
            @RequestParam long typeId,
            @PathVariable long itemId,
            @Valid @RequestBody UpdateDictionaryItemRequest request) {
        return Result.success(
                DictionaryItemResponse.from(
                        commandService.updateItem(
                                TenantContext.requireId(),
                                typeId,
                                itemId,
                                new UpdateDictionaryItemCommand(
                                        request.label(),
                                        request.value(),
                                        request.sortOrder(),
                                        request.enabled()))));
    }

    /**
     * 删除字典项。
     *
     * @param typeId 所属类型标识，来自查询参数（见类注释）
     * @param itemId 项标识
     * @return 空响应
     */
    @Operation(summary = "删除字典项")
    @RequiresPermission("system:dictionary:manage")
    @DeleteMapping("/dictionary-items/{itemId}")
    public Result<Void> deleteItem(@RequestParam long typeId, @PathVariable long itemId) {
        commandService.deleteItem(TenantContext.requireId(), typeId, itemId);
        return Result.success(null);
    }
}
