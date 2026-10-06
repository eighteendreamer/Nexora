package com.nexora.testcase.application.query;

import java.util.List;

/**
 * 状态流转的结果（读模型）。
 *
 * <p>对应 {@code 04-api-contract.md} §4.7 的响应。
 *
 * <p><strong>返回 {@code allowedActions} 而不只是新状态</strong>：
 * 流转之后「还能做什么」与状态一样重要——只返回新状态会让前端
 * <strong>再调一次详情</strong>才知道该显示哪些按钮（一次多余的往返）。
 *
 * @param id             用例标识
 * @param status         流转后的状态
 * @param version        流转后的乐观锁版本（**前端下一次写请求要用它**）
 * @param versionNo      流转后的业务版本号（状态流转**不**触发新版本，因此通常不变）
 * @param allowedActions 流转后允许的动作
 */
public record TestCaseTransitionView(
        long id,
        String status,
        long version,
        int versionNo,
        List<String> allowedActions) {

    /**
     * 构造并归一化动作列表。
     */
    public TestCaseTransitionView {
        allowedActions = allowedActions == null ? List.of() : List.copyOf(allowedActions);
    }
}
