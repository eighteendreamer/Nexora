package com.nexora.project.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.project.adapter.input.web.dto.ProjectCustomFieldResponse;
import com.nexora.project.adapter.input.web.dto.ReplaceProjectCustomFieldValuesRequest;
import com.nexora.project.application.ProjectCustomFieldService;
import com.nexora.project.application.command.ReplaceCustomFieldValuesCommand;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 项目级自定义字段接口（取值读写）。
 *
 * <p>对应 {@code 04-api-contract.md} §7，权限点见 {@code 05-permission-matrix.md} §5.2。
 *
 * <p><strong>本控制器不代理字段定义管理</strong>（§7.3）：定义的新建 / 修改 / 删除在 M04 的
 * {@code /api/v1/system/custom-fields}。代理会让「改字段定义」有两种入口，
 * 而 M06 无权判定「谁能改定义」（那是 {@code system:custom-field:manage}）。
 * 前端应从项目设置页<strong>跳转</strong>到 M04 的管理页（带 {@code entityType=project} 预筛选）。
 *
 * <p><strong>读用 {@code project:view}，写用 {@code project:custom-field:manage}
 * 且要求项目角色 {@code ≥ MEMBER}</strong>：与 M04 的
 * {@code PUT /api/v1/system/custom-field-values}（{@code system:custom-field:manage}，
 * 系统管理员的批量维护通道）写的是<strong>同一份数据</strong>，
 * 但定位不同——本接口是业务用户的日常填写通道。
 *
 * <p><strong>写入语义是「整体替换」而不是「增量」</strong>：未出现在 {@code values}
 * 里的字段被清空，传 {@code null} 表示清空该字段。与 M04 的
 * {@code ReplaceCustomFieldValuesRequest} 保持一致。
 *
 * <p><strong>已知的实现缺口</strong>：M04 尚未提供 {@code CustomFieldWriteFacade}，
 * 因此本次写入路径在「取值非空」时会返回 503
 * （{@code PROJECT_DEPENDENCY_UNAVAILABLE}）而不是落库。
 * 校验<strong>先做</strong>（让用户可以修正的问题先得到正确的 400），
 * 这是「设计文档要求 M04 新增该 Facade、但至今未交付」的直接后果，如实记录。
 */
@Tag(name = "项目自定义字段", description = "项目级自定义字段取值的读取与整体替换")
@RestController
@RequestMapping("/api/v1/projects/{id}/custom-fields")
public class ProjectCustomFieldController {

    private final ProjectCustomFieldService customFieldService;

    /**
     * 构造控制器。
     *
     * @param customFieldService 自定义字段用例
     */
    public ProjectCustomFieldController(ProjectCustomFieldService customFieldService) {
        this.customFieldService = customFieldService;
    }

    /**
     * 读取项目自定义字段（定义 + 取值）。
     *
     * <p>只返回<strong>启用中</strong>的字段定义：停用的定义不再展示，
     * 但历史取值不删——停用是「不再让用户填」，不是「抹掉已经填过的数据」。
     *
     * @param id 项目标识
     * @return 字段定义与取值
     */
    @Operation(summary = "读取项目自定义字段")
    @RequiresPermission("project:view")
    @GetMapping
    public Result<List<ProjectCustomFieldResponse>> list(@PathVariable long id) {
        return Result.success(customFieldService.list(id).stream()
                .map(ProjectCustomFieldResponse::from)
                .toList());
    }

    /**
     * 整体替换项目自定义字段取值。
     *
     * @param id      项目标识
     * @param request 替换请求
     * @return 空响应
     */
    @Operation(summary = "整体替换项目自定义字段取值")
    @RequiresPermission("project:custom-field:manage")
    @PutMapping
    public Result<Void> replaceValues(
            @PathVariable long id,
            @Valid @RequestBody ReplaceProjectCustomFieldValuesRequest request) {
        customFieldService.replaceValues(
                id,
                new ReplaceCustomFieldValuesCommand(
                        ProjectWebSupport.fieldValues(request.values())));
        return Result.success();
    }
}
