package com.nexora.system.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import com.nexora.system.adapter.input.web.dto.CreateCustomTagRequest;
import com.nexora.system.adapter.input.web.dto.CustomTagResponse;
import com.nexora.system.domain.model.CustomTag;
import com.nexora.system.domain.repository.CustomTagRepository;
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
 * 自定义标签接口（<strong>只提供定义管理</strong>）。
 *
 * <p>对应 {@code 04-api-contract.md} §8。<strong>第一阶段只提供定义管理</strong>，
 * 不做「谁打了哪个标签」的关联（决策 D17）。
 *
 * <p><strong>权限点说明</strong>：契约 §11 的对照表<strong>没有</strong>为
 * {@code /custom-tags} 单独列权限点，权限矩阵 §2 也未定义 {@code system:custom-tag:*}。
 * 这里复用 {@code system:custom-field:view} / {@code system:custom-field:manage}：
 * 自定义标签与自定义字段同属「业务对象的可配置扩展」，且这两个权限点已按权限矩阵 §3
 * 授予 PLATFORM_ADMIN 与 TENANT_OWNER/ADMIN。<strong>若另立新权限点，必须同步扩
 * M03 的 {@code IamPermissionCatalog} 前缀授予，否则会出现「权限点注册了但没人有」
 * ——表现为管理员也点不进去且不报错</strong>（权限矩阵 §4）。此处为契约 §11 的补充，
 * 需评审确认。
 *
 * <p><strong>已知的越层调用（待补齐项）</strong>：本模块的 {@code application/} 下
 * <strong>没有</strong> CustomTag 的用例服务——领域模型、仓储与持久化实现都已交付，
 * 但应用层用例缺失。本次交付的约束是不允许新增 {@code application/} 下的文件，
 * 因此本控制器直接调用领域仓储 {@link CustomTagRepository}。
 * <strong>待应用层补出 {@code CustomTagCommandService} / {@code CustomTagQueryService}
 * 后，本控制器必须改回走用例服务</strong>（并补上审计与领域事件，与其它定义类接口对齐）。
 *
 * <p>租户标识一律取自 {@link TenantContext}：标签定义是租户级数据。
 */
@Tag(name = "系统自定义标签", description = "业务对象可配置标签的定义管理")
@RestController
@RequestMapping("/api/v1/system/custom-tags")
public class CustomTagController {

    private final CustomTagRepository customTagRepository;

    /**
     * 构造控制器。
     *
     * @param customTagRepository 自定义标签仓储
     */
    public CustomTagController(CustomTagRepository customTagRepository) {
        this.customTagRepository = customTagRepository;
    }

    /**
     * 查询某业务对象类型的全部标签定义。
     *
     * @param entityType 业务对象类型
     * @return 标签定义列表
     */
    @Operation(summary = "查询自定义标签列表")
    @RequiresPermission("system:custom-field:view")
    @GetMapping
    public Result<List<CustomTagResponse>> list(@RequestParam String entityType) {
        return Result.success(
                customTagRepository.findAll(TenantContext.requireId(), entityType).stream()
                        .map(CustomTagResponse::from)
                        .toList());
    }

    /**
     * 新增或覆盖标签定义。
     *
     * <p>按 {@code (tenantId, entityType, code)} 幂等覆盖：同编码再次提交是
     * 「改展示名 / 改颜色」，不会新增第二条——这是仓储刻意的设计，不是遗漏。
     *
     * @param request 创建请求
     * @return 保存后的标签定义
     */
    @Operation(summary = "创建自定义标签")
    @RequiresPermission("system:custom-field:manage")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Result<CustomTagResponse> create(@Valid @RequestBody CreateCustomTagRequest request) {
        CustomTag saved =
                customTagRepository.save(
                        CustomTag.of(
                                null,
                                TenantContext.requireId(),
                                request.entityType(),
                                request.code(),
                                request.label(),
                                request.color()));
        return Result.success(CustomTagResponse.from(saved));
    }
}
