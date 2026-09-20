package com.nexora.project.domain.model;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.project.domain.ProjectErrorCode;

/**
 * 视图筛选条件。
 *
 * <p>保持 JSON 文本形态，<strong>不在后端解析</strong>：筛选条件的字段来自
 * M08 的任务 / 缺陷模型，M06 解析它就等于依赖 M08 的字段语义
 * （{@code 01-module-design.md} §1）。
 *
 * <p>与 M04 的 {@code CustomFieldDefinitionSnapshot.options} 同一思路：
 * 「只负责存储与透传，解释规则是使用方的事」。
 *
 * <p><strong>本类只做两件事</strong>：① 校验是合法 JSON；② 校验长度 ≤ 4096。
 * 语义校验由前端负责（它与后端共享 {@code types.ts}）。
 * 「合法 JSON」这一条仍然值得校验——它是库层 {@code jsonb} 列能接受写入的前提，
 * 不校验的话错误会以「数据库报类型错误」的形式出现，而那时调用方已经拿不到上下文了。
 *
 * @param json 合法 JSON 文本
 */
public record ViewFilter(String json) {

    /** 筛选条件最大长度，与 {@code 03-database-design.md} §9 的约束一致。 */
    public static final int MAX_LENGTH = 4096;

    /**
     * 仅用于校验 JSON 合法性。{@code ObjectMapper} 的读取操作是线程安全的，
     * 因此可以安全地作为静态常量复用（每次新建会带来不必要的解析器构建开销）。
     */
    private static final ObjectMapper MAPPER = new ObjectMapper();

    /**
     * 构造筛选条件并校验。
     *
     * @param json JSON 文本
     * @throws NexoraException 为空、超长或不是合法 JSON
     */
    public ViewFilter {
        if (json == null || json.isBlank()) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_VIEW_FILTER_INVALID, "视图筛选条件不能为空");
        }
        if (json.length() > MAX_LENGTH) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_VIEW_FILTER_INVALID,
                    "视图筛选条件长度不能超过 " + MAX_LENGTH + "，实际：" + json.length());
        }
        assertValidJson(json);
    }

    /**
     * 断言文本是合法 JSON。
     *
     * <p>显式捕获 {@code JsonProcessingException} 而不是更宽的异常类型：
     * 宽泛的 catch 会把「解析器自身的 bug」也当成「用户输入非法」吞掉。
     *
     * @param json JSON 文本
     */
    private static void assertValidJson(String json) {
        try {
            MAPPER.readTree(json);
        } catch (JsonProcessingException ex) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_VIEW_FILTER_INVALID,
                    "视图筛选条件不是合法 JSON：" + ex.getOriginalMessage(),
                    ex);
        }
    }
}
