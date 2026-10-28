package com.nexora.requirement.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.requirement.adapter.input.web.dto.ReplaceCustomFieldValuesRequest;
import com.nexora.requirement.adapter.input.web.dto.RequirementCustomFieldResponse;
import com.nexora.requirement.application.RequirementCustomFieldService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 需求自定义字段接口（取值读写）。
 *
 * <p>对应 {@code 04-api-contract.md} §8，权限点见 {@code 05-permission-matrix.md} §5.2。
 *
 * <p><strong>本控制器不代理字段定义管理</strong>（契约 §8.3）：定义的新建 / 修改 /
 * 删除在 M04 的 {@code /api/v1/system/custom-fields}。代理会让「改字段定义」
 * 有两种入口，而 M07 无权判定「谁能改定义」（那是 {@code system:custom-field:manage}）。
 *
 * <p><strong>GET 与 PUT 的形状对称</strong>（契约 §3.3.1）：GET 返回
 * {@code {定义id: 值}}，PUT 提交 {@code {定义id: 值}}。
 * 若 GET 返回数组，前端要先转成 Map 才能提交——多一步转换，且转换可能出错
 * （例如漏掉空值字段）。
 *
 * <p><strong>写入是「整体替换」而不是「增量」</strong>：未出现在 {@code values}
 * 里的字段会被清空，传 {@code null} 值表示清空该字段。这个语义来自 M04 的
 * {@code CustomFieldWriteFacade.replaceValues} 签名，M07 不自己实现增量合并
 * ——那会让「谁是取值的权威」变成两个答案。
 *
 * <p><strong>提交空 {@code values} 表示「不修改」，不是「清空全部」</strong>（2026-10-28 修正）：
 * 空集合不写库、不推进版本，也不触发必填校验。清空某个字段请提交该字段的空白值。
 *
 * <p><strong>写入受需求终态限制</strong>（决策 D66）：自定义字段是<strong>需求本身的
 * 属性</strong>（与评论 / 附件这些协作痕迹不同），因此 {@code DONE} / {@code CANCELLED}
 * 时返回 409。这条判定在应用层，因为「终态」是一个需要读库的事实。
 *
 * <p><strong>值类型校验走 M04 的规则</strong>：本模块只负责它该负责的那部分
 * ——引用完整性（{@code user} / {@code department} / {@code project} 是否指向本租户
 * 的有效对象）。值的格式（数字、日期、选项）由 M04 的定义与校验器决定
 * （「同一规则只能有一个可信实现」）。
 */
@Tag(name = "需求自定义字段", description = "需求级自定义字段取值的读取与整体替换")
@RestController
@RequestMapping("/api/v1/requirements/{id}/custom-fields")
public class RequirementCustomFieldController {

    private final RequirementCustomFieldService customFieldService;

    /**
     * 构造控制器。
     *
     * @param customFieldService 自定义字段用例
     */
    public RequirementCustomFieldController(RequirementCustomFieldService customFieldService) {
        this.customFieldService = customFieldService;
    }

    /**
     * 读取需求自定义字段（定义 + 取值）。
     *
     * <p>只返回<strong>启用中</strong>的字段定义：停用的定义不再展示，
     * 但历史取值不删——停用是「不再让用户填」，不是「抹掉已经填过的数据」。
     *
     * <p>M04 不可用时 {@code definitions} 与 {@code values} 都为空，
     * 同时响应里带 {@code degradations}，前端不渲染该区域（契约 §3.3）。
     *
     * @param id 需求标识
     * @return 字段定义与取值
     */
    @Operation(summary = "读取需求自定义字段")
    @RequiresPermission("requirement:view")
    @GetMapping
    public Result<RequirementCustomFieldResponse> list(@PathVariable long id) {
        return Result.success(
                RequirementCustomFieldResponse.from(customFieldService.list(id)),
                customFieldService.degradations());
    }

    /**
     * 整体替换需求自定义字段取值。
     *
     * <p><strong>前端必须先 GET 再改</strong>（契约 §8.2）：只提交要改的字段会让
     * 「我只改了一个字段」与「其它字段被静默清空」同时成立。
     *
     * <p>字段标识的键解析在 {@code RequirementWebSupport.fieldValues} 完成，
     * 非数字键返回 400 而不是被静默丢弃。
     *
     * @param id      需求标识
     * @param request 替换请求
     * @return 空响应
     */
    @Operation(summary = "整体替换需求自定义字段取值")
    @RequiresPermission("requirement:custom-field:manage")
    @PutMapping
    public Result<Void> replaceValues(
            @PathVariable long id, @Valid @RequestBody ReplaceCustomFieldValuesRequest request) {
        customFieldService.replaceValues(
                id, request.toCommand(RequirementWebSupport.fieldValues(request.values())));
        return Result.success();
    }
}
