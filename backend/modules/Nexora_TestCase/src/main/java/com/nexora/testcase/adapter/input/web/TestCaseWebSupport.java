package com.nexora.testcase.adapter.input.web;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.testcase.domain.model.TestCaseStatus;
import com.nexora.testcase.domain.model.TestProjectStatus;
import java.util.Locale;

/**
 * Web 层的入参解析工具。
 *
 * <p><strong>为什么需要它</strong>：状态串的解析在两个以上的控制器里出现
 * （用例列表的状态筛选、测试项目列表的状态筛选），
 * 各写一遍会让「非法输入返回什么错误码」出现分叉——而分叉之后，
 * 前端要按接口分别处理同一个错误。
 *
 * <p><strong>为什么筛选值是字符串而不是枚举</strong>（契约 §1.2）：
 * 若把 {@code @RequestParam} 声明成枚举，Spring 会在参数绑定阶段抛
 * {@code MethodArgumentTypeMismatchException}，前端拿到的是<strong>框架的 400 形状</strong>，
 * 与本模块的 {@code Result} 不一致——而前端只有一套错误处理。
 *
 * <p>本类<strong>不做业务校验</strong>：状态是否允许该动作由领域层判定。
 * 它只负责「把 HTTP 能表达的形状转成应用层能接受的形状」，转换失败即 400。
 */
final class TestCaseWebSupport {

    private TestCaseWebSupport() {
    }

    /**
     * 解析用例状态筛选（单值，大小写不敏感）。
     *
     * <p>空白返回 {@code null}（不筛选），而不是「抛错」或「空字符串」——
     * 前者会让「不传 status」变成 400，后者会让仓储层收到一个匹配不到任何行的值。
     *
     * @param status 状态名，可为 {@code null}
     * @return 状态；入参为空白时返回 {@code null}
     * @throws NexoraException 状态名非法（400）
     */
    static TestCaseStatus testCaseStatusOf(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        try {
            return TestCaseStatus.valueOf(status.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "用例状态非法：" + status, ex);
        }
    }

    /**
     * 解析测试项目状态筛选（单值，大小写不敏感）。
     *
     * @param status 状态名，可为 {@code null}
     * @return 状态；入参为空白时返回 {@code null}
     * @throws NexoraException 状态名非法（400）
     */
    static TestProjectStatus testProjectStatusOf(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        try {
            return TestProjectStatus.valueOf(status.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "测试项目状态非法：" + status, ex);
        }
    }
}
