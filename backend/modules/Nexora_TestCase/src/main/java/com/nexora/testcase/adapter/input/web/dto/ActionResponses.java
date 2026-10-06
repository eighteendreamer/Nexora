package com.nexora.testcase.adapter.input.web.dto;

import com.nexora.testcase.application.query.MoveSuiteView;
import com.nexora.testcase.application.query.TestCaseTransitionView;
import java.util.List;

/**
 * 状态流转与套件移动的响应。
 *
 * <p>对应 {@code 04-api-contract.md} §4.7 / §3.4。
 */
public final class ActionResponses {

    private ActionResponses() {
    }

    /**
     * 状态流转响应。
     *
     * <p><strong>返回 {@code allowedActions} 而不只是新状态</strong>：
     * 流转之后「还能做什么」与状态一样重要——只返回新状态会让前端
     * <strong>再调一次详情</strong>才知道该显示哪些按钮。
     *
     * @param id             用例标识
     * @param status         流转后的状态
     * @param version        流转后的乐观锁版本（**前端下一次写请求要用它**）
     * @param versionNo      流转后的业务版本号（状态流转**不**触发新版本）
     * @param allowedActions 流转后允许的动作
     */
    public record TransitionResponse(
            long id,
            String status,
            long version,
            int versionNo,
            List<String> allowedActions) {

        /**
         * 由读模型构造。
         *
         * @param view 读模型
         * @return 响应
         */
        public static TransitionResponse from(TestCaseTransitionView view) {
            return new TransitionResponse(
                    view.id(),
                    view.status(),
                    view.version(),
                    view.versionNo(),
                    view.allowedActions());
        }
    }

    /**
     * 移动套件响应。
     *
     * <p><strong>返回 {@code affectedCount}</strong>：移动套件是
     * 「一次业务操作、N 行副作用」。把它返回给调用方，
     * 让「这次移动影响面多大」成为<strong>可见的事实</strong>——
     * 否则用户点完移动后，界面上没有任何东西能证明「子树真的跟着走了」。
     *
     * @param testSuiteId      被移动的套件标识
     * @param previousParentId 移动前的父套件，可为 {@code null}
     * @param newParentId      移动后的父套件，可为 {@code null}
     * @param affectedCount    受影响的后代行数（**不含被移动节点自己**）
     */
    public record MoveSuiteResponse(
            long testSuiteId,
            Long previousParentId,
            Long newParentId,
            int affectedCount) {

        /**
         * 由读模型构造。
         *
         * @param view 读模型
         * @return 响应
         */
        public static MoveSuiteResponse from(MoveSuiteView view) {
            return new MoveSuiteResponse(
                    view.testSuiteId(),
                    view.previousParentId(),
                    view.newParentId(),
                    view.affectedCount());
        }
    }
}
