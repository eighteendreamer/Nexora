package com.nexora.testcase.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.testcase.domain.TestCaseErrorCode;

/**
 * 测试步骤序号（**服务端生成，不接受客户端传入**）。
 *
 * <p>从 1 开始<strong>连续</strong>。{@code 02-domain-model.md} §2.3 不变式 #8：
 * 步骤整组替换时，服务端按数组顺序重排序号，
 * <strong>客户端传的 {@code stepNo} 被忽略</strong>。
 *
 * <p><strong>为什么必须忽略客户端传入的序号</strong>：
 * 若信任客户端，会出现 ① 空洞（{@code 1, 2, 5}）、
 * ② 重复（库层 {@code uk_test_case_step_no} 会拒绝但报错难懂）、
 * ③ 与数组顺序不一致（用户拖拽后前端传的序号与渲染顺序不同）。
 * 三者都让「第几步」这个说法失去意义。
 *
 * <p>⚠️ <strong>库层的 {@code uk_test_case_step_no} 防不了空洞</strong>
 * （{@code 1, 2, 5} 满足唯一性）——「连续」只能靠服务端的重排保证，
 * 这也正是「必须由服务端生成」而不是「校验客户端传来的值」的原因：
 * 校验解决不了「用户跳过了第 3 步」这种输入。
 *
 * @param value 序号，>= 1
 */
public record StepNo(int value) {

    /**
     * 构造并校验。
     *
     * @param value 序号
     * @throws NexoraException 非正数
     */
    public StepNo {
        if (value < 1) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_STEP_ACTION_REQUIRED,
                    "步骤序号从 1 开始：" + value);
        }
    }

    /**
     * 由数组下标生成序号（**唯一的生成入口**，0-based 下标 → 1-based 序号）。
     *
     * @param index 数组下标，>= 0
     * @return 序号
     */
    public static StepNo fromIndex(int index) {
        return new StepNo(index + 1);
    }

    @Override
    public String toString() {
        return String.valueOf(value);
    }
}
