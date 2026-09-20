package com.nexora.project.adapter.input.web;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.project.adapter.input.web.dto.IdResponse;
import com.nexora.project.adapter.input.web.dto.ProjectViewResponse;
import com.nexora.project.adapter.input.web.dto.SaveProjectViewRequest;
import com.nexora.project.application.ProjectViewCommandService;
import com.nexora.project.application.ProjectViewQueryService;
import com.nexora.project.application.command.SaveProjectViewCommand;
import com.nexora.project.domain.ProjectErrorCode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 项目视图接口。
 *
 * <p>对应 {@code 04-api-contract.md} §6.2，权限点见 {@code 05-permission-matrix.md} §5.2。
 *
 * <p><strong>视图的可见性与读写权限都不遵循「≥ MEMBER」这条通则</strong>（§6.2）：
 *
 * <table border="1">
 *   <caption>视图的权限与项目角色的关系</caption>
 *   <tr><th>动作</th><th>可见 / 可操作的集合</th></tr>
 *   <tr><td>读</td><td>{@code shared = true} 的视图 + 自己的私有视图（过滤在 SQL 里）</td></tr>
 *   <tr><td>写</td><td>{@code ownerId} 本人<strong>或</strong>项目 {@code OWNER}</td></tr>
 * </table>
 *
 * <p>因此「他人访问私有视图」返回 {@code PROJECT_VIEW_NOT_FOUND}（404）
 * 而不是 403——返回 403 等于确认「这个视图存在」（与项目不可见返回 404 同一思路）。
 *
 * <p><strong>服务端不解释 {@code filter} 的语义</strong>（决策 D67），
 * 但<strong>必须校验它是合法 JSON</strong>：否则前端会拿到一个无法
 * {@code JSON.parse} 的值，而错误发生在<strong>渲染时</strong>（离写入很远）。
 * 用 {@link JsonNode} 接参天然满足这一条。
 */
@Tag(name = "项目视图", description = "项目筛选视图的增删改查")
@RestController
@RequestMapping("/api/v1/projects/{id}/views")
public class ProjectViewController {

    private final ProjectViewQueryService queryService;
    private final ProjectViewCommandService commandService;
    private final JsonMapper jsonMapper;

    /**
     * 构造控制器。
     *
     * @param queryService   视图读用例
     * @param commandService 视图写用例
     * @param jsonMapper     JSON 解析器（把存库的 JSON 文本还原为结构）
     */
    public ProjectViewController(
            ProjectViewQueryService queryService,
            ProjectViewCommandService commandService,
            JsonMapper jsonMapper) {
        this.queryService = queryService;
        this.commandService = commandService;
        this.jsonMapper = jsonMapper;
    }

    /**
     * 视图列表（共享视图 + 自己的私有视图）。
     *
     * @param id 项目标识
     * @return 视图列表
     */
    @Operation(summary = "查询视图列表")
    @RequiresPermission("project:view")
    @GetMapping
    public Result<List<ProjectViewResponse>> list(@PathVariable long id) {
        return Result.success(queryService.list(id).stream()
                .map(view -> ProjectViewResponse.from(view, jsonMapper))
                .toList());
    }

    /**
     * 新建视图（归属为当前用户）。
     *
     * @param id      项目标识
     * @param request 保存请求
     * @return 新视图标识（201）
     */
    @Operation(summary = "新建视图")
    @RequiresPermission("project:view-config:manage")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Result<IdResponse> create(
            @PathVariable long id, @Valid @RequestBody SaveProjectViewRequest request) {
        long viewId = commandService.create(id, toCommand(request));
        return Result.success(new IdResponse(viewId));
    }

    /**
     * 修改视图（{@code ownerId} 本人或项目 {@code OWNER}）。
     *
     * <p>{@code ownerId} <strong>不可转移</strong>：视图归属一旦确定就不应改变——
     * 转移会让「私有视图只对创建者可见」这条规则难以解释
     * （原来的创建者会突然看不到自己建的视图）。
     *
     * @param id      项目标识
     * @param viewId  视图标识
     * @param request 保存请求
     * @return 空响应
     */
    @Operation(summary = "修改视图")
    @RequiresPermission("project:view-config:manage")
    @PatchMapping("/{viewId}")
    public Result<Void> update(
            @PathVariable long id,
            @PathVariable long viewId,
            @Valid @RequestBody SaveProjectViewRequest request) {
        commandService.update(id, viewId, toCommand(request));
        return Result.success();
    }

    /**
     * 删除视图（{@code ownerId} 本人或项目 {@code OWNER}）。
     *
     * @param id     项目标识
     * @param viewId 视图标识
     * @return 空响应（204）
     */
    @Operation(summary = "删除视图")
    @RequiresPermission("project:view-config:manage")
    @DeleteMapping("/{viewId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public Result<Void> delete(@PathVariable long id, @PathVariable long viewId) {
        commandService.delete(id, viewId);
        return Result.success();
    }

    /**
     * 把请求转成应用层命令。
     *
     * @param request 保存请求
     * @return 保存命令
     */
    private SaveProjectViewCommand toCommand(SaveProjectViewRequest request) {
        return new SaveProjectViewCommand(
                request.name(),
                ProjectWebSupport.layoutOf(request.layout()),
                toMap(request.filter()),
                request.groupBy(),
                request.sortSpec(),
                request.shared());
    }

    /**
     * 把请求里的 JSON 对象转成映射。
     *
     * <p>转换交给序列化库而不是手写递归遍历：手写版本必然在嵌套对象 / 数组 /
     * 数字精度上与序列化库分叉，而分叉的后果是「存进去的筛选条件与用户填的不一样」。
     *
     * <p>JSON {@code null} 视同「未提供」（返回 {@code null}）——与 M04 的
     * {@code ReplaceCustomFieldValuesRequest} 处理方式一致。
     *
     * @param node JSON 结构，可为 {@code null}
     * @return 映射；入参为 {@code null} 或 JSON null 时返回 {@code null}
     * @throws NexoraException 入参不是 JSON 对象
     */
    @SuppressWarnings("unchecked")
    private Map<String, Object> toMap(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (!node.isObject()) {
            // filter 的契约形状是「JSON 对象」（§6.2）。接受数组或标量会让
            // 「存进去的东西」与「前端能渲染的形状」不一致，且错误暴露得很晚
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_VIEW_FILTER_INVALID,
                    "视图筛选条件必须是 JSON 对象");
        }
        return jsonMapper.convertValue(node, Map.class);
    }
}
