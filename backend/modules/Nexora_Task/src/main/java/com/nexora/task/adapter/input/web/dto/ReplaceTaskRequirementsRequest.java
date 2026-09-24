package com.nexora.task.adapter.input.web.dto;

import com.nexora.task.application.command.ReplaceTaskRequirementsCommand;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * 整体替换任务关联需求请求。
 *
 * <p>对应 {@code 04-api-contract.md} §8.2。
 *
 * <p><strong>「整体替换」必须在文档里写明</strong>：<strong>未出现在
 * {@code requirementIds} 里的关联会被解除</strong>——前端必须先 GET 再改，
 * 不能只提交要新增的那几条。否则「我只加了一条」与「其它关联被静默清空」
 * 会同时成立。
 *
 * <p>空数组 = <strong>清空全部关联</strong>（合法）；{@code null} 也按空处理。
 * 数量上限（默认 20）由配置决定，因此不在注解里——硬编码会让「改配置」
 * 需要重新发布后端。逐条校验（需求存在/可见、同项目、可写）在应用层完成。
 *
 * @param version        乐观锁版本，必填
 * @param requirementIds 目标关联需求标识集合，可为 {@code null}（等同清空）
 */
public record ReplaceTaskRequirementsRequest(
        @NotNull(message = "替换关联需求必须提供 version（乐观锁）")
        Long version,
        List<Long> requirementIds) {

    /**
     * 转成应用层命令。
     *
     * @return 替换命令
     */
    public ReplaceTaskRequirementsCommand toCommand() {
        return new ReplaceTaskRequirementsCommand(version, requirementIds);
    }
}
