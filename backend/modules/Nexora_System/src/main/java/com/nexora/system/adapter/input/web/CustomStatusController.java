package com.nexora.system.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import com.nexora.system.adapter.input.web.dto.CreateCustomStatusRequest;
import com.nexora.system.adapter.input.web.dto.CustomStatusResponse;
import com.nexora.system.domain.model.CustomStatus;
import com.nexora.system.domain.repository.CustomStatusRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 自定义状态接口（<strong>只提供定义管理</strong>）。
 *
 * <p>对应 {@code 04-api-contract.md} §8。<strong>第一阶段不做状态流转引擎</strong>
 * （决策 D17）：流转合法性依赖每个业务对象自己的规则，放进通用模块会变成业务逻辑的垃圾场。
 *
 * <p><strong>权限点说明</strong>：契约 §11 的对照表<strong>没有</strong>为
 * {@code /custom-statuses} 单独列权限点，权限矩阵 §2 也未定义
 * {@code system:custom-status:*}。这里复用 {@code system:custom-field:view} /
 * {@code system:custom-field:manage}：自定义状态与自定义字段同属「业务对象的可配置扩展」，
 * 且这两个权限点已按权限矩阵 §3 授予 PLATFORM_ADMIN 与 TENANT_OWNER/ADMIN。
 * <strong>若另立新权限点，必须同步扩 M03 的 {@code IamPermissionCatalog} 前缀授予，
 * 否则会出现「权限点注册了但没人有」——表现为管理员也点不进去且不报错</strong>（权限矩阵 §4）。
 * 此处为契约 §11 的补充，需评审确认。
 *
 * <p><strong>已知的越层调用（待补齐项）</strong>：本模块的 {@code application/} 下
 * <strong>没有</strong> CustomStatus 的用例服务——领域模型、仓储与持久化实现都已交付，
 * 但应用层用例缺失。本次交付的约束是不允许新增 {@code application/} 下的文件，
 * 因此本控制器直接调用领域仓储 {@link CustomStatusRepository}。
 * <strong>待应用层补出 {@code CustomStatusCommandService} / {@code CustomStatusQueryService}
 * 后，本控制器必须改回走用例服务</strong>（并补上审计与领域事件，与其它定义类接口对齐）。
 *
 * <p>租户标识一律取自 {@link TenantContext}：状态定义是租户级数据。
 */
@Tag(name = "系统自定义状态", description = "业务对象可配置状态的定义管理（不含流转引擎）")
@RestController
@RequestMapping("/api/v1/system/custom-statuses")
public class CustomStatusController {

    private final CustomStatusRepository customStatusRepository;

    /**
     * 构造控制器。
     *
     * @param customStatusRepository 自定义状态仓储
     */
    public CustomStatusController(CustomStatusRepository customStatusRepository) {
        this.customStatusRepository = customStatusRepository;
    }

    /**
     * 查询某业务对象类型的全部状态定义。
     *
     * @param entityType 业务对象类型
     * @return 状态定义列表
     */
    @Operation(summary = "查询自定义状态列表")
    @RequiresPermission("system:custom-field:view")
    @GetMapping
    public Result<List<CustomStatusResponse>> list(@RequestParam String entityType) {
        return Result.success(
                customStatusRepository.findAll(TenantContext.requireId(), entityType).stream()
                        .map(CustomStatusResponse::from)
                        .toList());
    }

    /**
     * 新增或覆盖状态定义。
     *
     * <p>按 {@code (tenantId, entityType, code)} 幂等覆盖：同编码再次提交是
     * 「改展示名 / 改颜色」，不会新增第二条——这是仓储刻意的设计，不是遗漏。
     *
     * @param request 创建请求
     * @return 保存后的状态定义
     */
    @Operation(summary = "创建自定义状态")
    @RequiresPermission("system:custom-field:manage")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Result<CustomStatusResponse> create(
            @Valid @RequestBody CreateCustomStatusRequest request) {
        CustomStatus saved =
                customStatusRepository.save(
                        CustomStatus.of(
                                null,
                                TenantContext.requireId(),
                                request.entityType(),
                                request.code(),
                                request.label(),
                                request.color(),
                                request.initial(),
                                request.finalState(),
                                request.sortOrder()));
        return Result.success(CustomStatusResponse.from(saved));
    }
}
