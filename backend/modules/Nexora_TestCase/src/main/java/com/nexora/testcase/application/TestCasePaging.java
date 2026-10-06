package com.nexora.testcase.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.testcase.domain.TestCaseErrorCode;

/**
 * 分页参数校验（本模块<strong>不经过用例列表</strong>的读用例共用）。
 *
 * <p>用例列表的分页参数会进 {@code TestCaseQuery}，但版本历史、变更记录、附件列表
 * 的分页参数<strong>不经过它</strong>。若不校验，{@code pageSize = 0} 或 {@code 100000}
 * 会被静默传给仓储——{@code 0} 会返回空页而看不出原因，
 * {@code 100000} 会让调用方以为「拿到了全部」。
 *
 * <p><strong>越界即拒绝，不做静默钳制</strong>（契约 §1.2）：
 * 把越界值悄悄改成上限会让调用方无法察觉自己的参数写错了。
 * 错误码统一 {@code TEST_CASE_PAGE_SIZE_INVALID}（400）。
 */
final class TestCasePaging {

    private TestCasePaging() {
    }

    /**
     * 校验页码与每页条数。
     *
     * @param pageNumber  页码，从 1 开始
     * @param pageSize    每页条数
     * @param maxPageSize 每页条数上限（来自配置 {@code nexora.testcase.list.max-page-size}）
     * @throws NexoraException 页码或每页条数越界（400）
     */
    static void requirePage(int pageNumber, int pageSize, int maxPageSize) {
        if (pageNumber < 1) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_PAGE_SIZE_INVALID,
                    "页码必须从 1 开始：" + pageNumber);
        }
        if (pageSize < 1 || pageSize > maxPageSize) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_PAGE_SIZE_INVALID,
                    "每页条数必须在 1.." + maxPageSize + " 之间：" + pageSize);
        }
    }
}
