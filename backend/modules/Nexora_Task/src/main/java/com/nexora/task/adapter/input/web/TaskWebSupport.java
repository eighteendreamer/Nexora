package com.nexora.task.adapter.input.web;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.task.domain.model.ChangeType;
import com.nexora.task.domain.model.TaskStatus;
import com.nexora.task.domain.model.TaskType;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Web 层的入参解析工具。
 *
 * <p><strong>为什么需要它</strong>：有三处转换在两个以上的控制器里出现，
 * 各写一遍会让「非法输入返回什么错误码」出现分叉——而分叉之后，
 * 前端要按接口分别处理同一个错误。
 *
 * <table border="1">
 *   <caption>三处共用转换</caption>
 *   <tr><th>转换</th><th>出现位置</th><th>为什么不能靠框架自动做</th></tr>
 *   <tr><td>状态串 → {@code List<TaskStatus>}</td>
 *       <td>任务池列表、项目内列表、缺陷列表</td>
 *       <td>声明成枚举会让非法值在参数绑定阶段被框架拒绝，
 *           错误信息来自框架而不是本模块的错误码体系</td></tr>
 *   <tr><td>类型串 → {@code List<TaskType>} / {@code TaskType}</td>
 *       <td>任务池列表、缺陷列表、子任务树</td>
 *       <td>同上</td></tr>
 *   <tr><td>{@code Map<String, String>} → {@code Map<Long, String>}</td>
 *       <td>整体替换自定义字段取值</td>
 *       <td>JSON 的对象键只能是字符串，而字段标识是数字。
 *           静默丢弃非数字键会让「我填了但没保存上」无从解释</td></tr>
 * </table>
 *
 * <p><strong>为什么筛选值是字符串而不是枚举</strong>（契约 §3.2）：契约把
 * {@code status} / {@code taskType} 定义成<strong>查询参数</strong>，且明确
 * 「单个值；不接受多值（多值会让索引失效）」。若声明成枚举，Spring 会在参数绑定
 * 阶段抛 {@code MethodArgumentTypeMismatchException}，前端拿到的是框架的 400 形状，
 * 与本模块的 {@code Result} 不一致——而前端只有一套错误处理。
 *
 * <p><strong>多值会被自然拒绝</strong>：{@code status=TODO,DONE} 会被
 * {@code TaskStatus.valueOf("TODO,DONE")} 判为非法并返回 400，
 * 不需要额外写一条「禁止逗号」的规则。
 *
 * <p>本类<strong>不做业务校验</strong>：状态是否允许该动作、字段是否存在都由
 * 领域层判定。它只负责「把 HTTP 能表达的形状转成应用层能接受的形状」，
 * 转换失败即 400。
 */
final class TaskWebSupport {

    private TaskWebSupport() {
    }

    /**
     * 解析状态筛选（单值）。
     *
     * <p>返回一个至多一个元素的列表：应用层接受的是集合，而契约只允许单值。
     * 空白返回 {@code null}（不筛选），而不是空列表——空列表在仓储层会被拼成
     * {@code status IN ()}，那是语法错误。
     *
     * @param status 状态名（大小写不敏感），可为 {@code null}
     * @return 状态列表；入参为空白时返回 {@code null}
     * @throws NexoraException 状态名非法（含多值）
     */
    static List<TaskStatus> statusesOf(String status) {
        TaskStatus parsed = statusOf(status);
        return parsed == null ? null : List.of(parsed);
    }

    /**
     * 解析状态筛选（单值）。
     *
     * @param status 状态名（大小写不敏感），可为 {@code null}
     * @return 状态；入参为空白时返回 {@code null}
     * @throws NexoraException 状态名非法
     */
    static TaskStatus statusOf(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        try {
            return TaskStatus.valueOf(status.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "任务状态非法：" + status, ex);
        }
    }

    /**
     * 解析类型筛选（单值）。
     *
     * @param taskType 类型名（大小写不敏感），可为 {@code null}
     * @return 类型列表；入参为空白时返回 {@code null}
     * @throws NexoraException 类型名非法（含多值）
     */
    static List<TaskType> typesOf(String taskType) {
        TaskType parsed = typeOf(taskType);
        return parsed == null ? null : List.of(parsed);
    }

    /**
     * 解析类型筛选（单值）。
     *
     * @param taskType 类型名（大小写不敏感），可为 {@code null}
     * @return 类型；入参为空白时返回 {@code null}
     * @throws NexoraException 类型名非法
     */
    static TaskType typeOf(String taskType) {
        if (taskType == null || taskType.isBlank()) {
            return null;
        }
        try {
            return TaskType.valueOf(taskType.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "任务类型非法：" + taskType, ex);
        }
    }

    /**
     * 把「字段标识字符串 → 值」转成「字段标识 → 值」。
     *
     * <p>键不是数字时<strong>报错而不是跳过</strong>：跳过会让调用方以为
     * 「这几个字段保存成功了」，而实际没有——静默丢数据比报错更难排查。
     * 值为 {@code null} 是合法输入（表示清空该字段）。
     *
     * @param raw 原始映射，可为 {@code null}
     * @return 转换后的映射；入参为 {@code null} 时返回空映射
     * @throws NexoraException 存在非数字键
     */
    static Map<Long, String> fieldValues(Map<String, String> raw) {
        Map<Long, String> values = new LinkedHashMap<>();
        if (raw == null) {
            return values;
        }
        for (Map.Entry<String, String> entry : raw.entrySet()) {
            values.put(fieldIdOf(entry.getKey()), entry.getValue());
        }
        return values;
    }

    /**
     * 解析字段标识。
     *
     * @param key 字段标识的字符串形式
     * @return 字段标识
     * @throws NexoraException 键为空或不是数字
     */
    private static long fieldIdOf(String key) {
        if (key == null || key.isBlank()) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "自定义字段标识不能为空");
        }
        try {
            return Long.parseLong(key.trim());
        } catch (NumberFormatException ex) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST, "自定义字段标识必须是数字：" + key, ex);
        }
    }
}
