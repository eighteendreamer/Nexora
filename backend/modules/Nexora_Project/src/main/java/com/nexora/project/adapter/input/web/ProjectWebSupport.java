package com.nexora.project.adapter.input.web;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.project.domain.model.ProjectRole;
import com.nexora.project.domain.model.ViewLayout;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Web 层的入参解析工具。
 *
 * <p><strong>为什么需要它</strong>：有两个转换在两个以上的控制器里出现，
 * 各写一遍会让「非法输入返回什么错误码」出现分叉——
 * 而分叉之后，前端要按接口分别处理同一个错误。
 *
 * <table border="1">
 *   <caption>两处共用转换</caption>
 *   <tr><th>转换</th><th>出现位置</th><th>为什么不能靠 Jackson 自动做</th></tr>
 *   <tr><td>角色字符串 → {@link ProjectRole}</td>
 *       <td>添加成员、变更成员角色</td>
 *       <td>声明成枚举会让非法值在反序列化阶段被框架拒绝，
 *           错误信息来自框架而不是本模块的错误码体系</td></tr>
 *   <tr><td>{@code Map<String, String>} → {@code Map<Long, String>}</td>
 *       <td>创建项目、写入自定义字段取值</td>
 *       <td>JSON 的对象键只能是字符串，而字段标识是数字。
 *           静默丢弃非数字键会让「我填了但没保存上」无从解释</td></tr>
 * </table>
 *
 * <p>本类<strong>不做业务校验</strong>：角色是否允许、字段是否存在都由领域层判定。
 * 它只负责「把 HTTP 能表达的形状转成应用层能接受的形状」，转换失败即 400。
 */
final class ProjectWebSupport {

    private ProjectWebSupport() {
    }

    /**
     * 解析项目角色。
     *
     * @param role 角色名（大小写不敏感），可为 {@code null}
     * @return 角色枚举；入参为 {@code null} 或空白时返回 {@code null}
     * @throws NexoraException 角色名非法
     */
    static ProjectRole roleOf(String role) {
        if (role == null || role.isBlank()) {
            return null;
        }
        try {
            return ProjectRole.valueOf(role.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "项目角色非法：" + role, ex);
        }
    }

    /**
     * 解析视图布局。
     *
     * @param layout 布局名（大小写不敏感），可为 {@code null}
     * @return 布局枚举；入参为 {@code null} 或空白时返回 {@code null}
     * @throws NexoraException 布局名非法
     */
    static ViewLayout layoutOf(String layout) {
        if (layout == null || layout.isBlank()) {
            return null;
        }
        try {
            return ViewLayout.valueOf(layout.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "视图布局非法：" + layout, ex);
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
