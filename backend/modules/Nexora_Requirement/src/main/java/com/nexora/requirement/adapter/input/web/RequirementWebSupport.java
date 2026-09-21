package com.nexora.requirement.adapter.input.web;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.requirement.domain.model.RequirementStatus;
import com.nexora.requirement.domain.model.RequirementType;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Web 层的入参解析工具。
 *
 * <p><strong>为什么需要它</strong>：有三个转换在两个以上的控制器里出现，
 * 各写一遍会让「非法输入返回什么错误码」出现分叉——而分叉之后，
 * 前端要按接口分别处理同一个错误。
 *
 * <table border="1">
 *   <caption>三处共用转换</caption>
 *   <tr><th>转换</th><th>出现位置</th><th>为什么不能靠 Jackson 自动做</th></tr>
 *   <tr><td>逗号分隔的状态串 → {@code List<RequirementStatus>}</td>
 *       <td>需求池列表、项目内列表</td>
 *       <td>声明成枚举集合会让非法值在反序列化阶段被框架拒绝，
 *           错误信息来自框架而不是本模块的错误码体系</td></tr>
 *   <tr><td>逗号分隔的类型串 → {@code List<RequirementType>}</td>
 *       <td>同上</td><td>同上</td></tr>
 *   <tr><td>{@code Map<String, String>} → {@code Map<Long, String>}</td>
 *       <td>创建需求、创建模板、写入自定义字段取值</td>
 *       <td>JSON 的对象键只能是字符串，而字段标识是数字。
 *           静默丢弃非数字键会让「我填了但没保存上」无从解释</td></tr>
 * </table>
 *
 * <p><strong>为什么筛选值声明成字符串而不是枚举集合</strong>：契约 §3.2 把
 * {@code status} 定义成「可多值，逗号分隔」的<strong>查询参数</strong>。
 * 若声明成 {@code List<RequirementStatus>}，Spring 会在参数绑定阶段抛
 * {@code MethodArgumentTypeMismatchException}，前端拿到的是框架的 400 形状，
 * 与本模块的 {@code Result} 不一致——而前端只有一套错误处理。
 *
 * <p>本类<strong>不做业务校验</strong>：状态是否允许该动作、字段是否存在都由
 * 领域层判定。它只负责「把 HTTP 能表达的形状转成应用层能接受的形状」，
 * 转换失败即 400。
 */
final class RequirementWebSupport {

    /** 多值查询参数的分隔符。 */
    private static final String MULTI_VALUE_SEPARATOR = ",";

    private RequirementWebSupport() {
    }

    /**
     * 解析状态筛选。
     *
     * <p>空串与 {@code null} 都返回 {@code null}（不筛选），而不是空列表——
     * 空列表在仓储层会被拼成 {@code status IN ()}，那是语法错误；
     * 「不筛选」才是调用方的本意。
     *
     * @param statuses 逗号分隔的状态名（大小写不敏感），可为 {@code null}
     * @return 状态列表；入参为空白时返回 {@code null}
     * @throws NexoraException 存在非法状态名
     */
    static List<RequirementStatus> statusesOf(String statuses) {
        List<String> tokens = tokensOf(statuses);
        if (tokens.isEmpty()) {
            return null;
        }
        List<RequirementStatus> parsed = new ArrayList<>(tokens.size());
        for (String token : tokens) {
            try {
                parsed.add(RequirementStatus.valueOf(token.toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException ex) {
                throw new NexoraException(
                        ErrorCode.BAD_REQUEST, "需求状态非法：" + token, ex);
            }
        }
        return parsed;
    }

    /**
     * 解析类型筛选。
     *
     * @param types 逗号分隔的类型名（大小写不敏感），可为 {@code null}
     * @return 类型列表；入参为空白时返回 {@code null}
     * @throws NexoraException 存在非法类型名
     */
    static List<RequirementType> typesOf(String types) {
        List<String> tokens = tokensOf(types);
        if (tokens.isEmpty()) {
            return null;
        }
        List<RequirementType> parsed = new ArrayList<>(tokens.size());
        for (String token : tokens) {
            parsed.add(requireType(token));
        }
        return parsed;
    }

    /**
     * 解析单个类型（可为空）。
     *
     * @param type 类型名（大小写不敏感），可为 {@code null}
     * @return 类型；入参为空白时返回 {@code null}
     * @throws NexoraException 类型名非法
     */
    static RequirementType typeOf(String type) {
        if (type == null || type.isBlank()) {
            return null;
        }
        return requireType(type.trim());
    }

    /**
     * 解析单个状态（可为空）。
     *
     * @param status 状态名（大小写不敏感），可为 {@code null}
     * @return 状态；入参为空白时返回 {@code null}
     * @throws NexoraException 状态名非法
     */
    static RequirementStatus statusOf(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        try {
            return RequirementStatus.valueOf(status.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "需求状态非法：" + status, ex);
        }
    }

    /**
     * 解析优先级筛选。
     *
     * <p>优先级是字典编码而不是枚举（{@code RequirementPriority} 是
     * {@code record(String code)}），因此这里<strong>只做切分与去空白</strong>，
     * 合法性由领域层查字典判定。
     *
     * @param priorities 逗号分隔的优先级编码，可为 {@code null}
     * @return 编码列表；入参为空白时返回 {@code null}
     */
    static List<String> prioritiesOf(String priorities) {
        List<String> tokens = tokensOf(priorities);
        return tokens.isEmpty() ? null : tokens;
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
     * 解析类型名。
     *
     * @param type 类型名
     * @return 类型
     * @throws NexoraException 类型名非法
     */
    private static RequirementType requireType(String type) {
        try {
            return RequirementType.valueOf(type.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "需求类型非法：" + type, ex);
        }
    }

    /**
     * 切分逗号分隔的多值参数。
     *
     * <p>顺带丢弃空段：{@code "DRAFT,,SUBMITTED"} 与 {@code "DRAFT,SUBMITTED"}
     * 等价——让前端少一次「先 join 再 trim」的拼接。
     *
     * @param raw 原始参数，可为 {@code null}
     * @return 非空段列表（可能为空列表）
     */
    private static List<String> tokensOf(String raw) {
        List<String> tokens = new ArrayList<>();
        if (raw == null || raw.isBlank()) {
            return tokens;
        }
        for (String part : raw.split(MULTI_VALUE_SEPARATOR)) {
            String token = part.trim();
            if (!token.isEmpty()) {
                tokens.add(token);
            }
        }
        return tokens;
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
