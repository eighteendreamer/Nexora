package com.nexora.requirement.application.query;

import java.util.List;

/**
 * 需求树节点读模型（<strong>嵌套</strong>结构）。
 *
 * <p>对应 {@code 04-api-contract.md} §5.1。
 *
 * <table border="1">
 *   <caption>为什么是嵌套而不是平铺</caption>
 *   <tr><th>方案</th><th>问题</th></tr>
 *   <tr><td>平铺 + {@code parentId}</td>
 *       <td>前端渲染树需要嵌套，每次都要自己组装，而组装逻辑会在多个页面重复</td></tr>
 *   <tr><td><strong>嵌套（本稿）</strong></td>
 *       <td>一次请求即可渲染；代价是响应体更大，因此有 {@code maxDepth} 与节点数保护</td></tr>
 * </table>
 *
 * <p><strong>{@code children} 是空列表而不是 {@code null}</strong>：
 * 前端不需要判空（空数组与「无子节点」语义相同，且 {@code null} 会让 {@code map} 报错）。
 *
 * @param id              需求标识
 * @param code            需求编码
 * @param title           标题
 * @param requirementType 类型
 * @param status          状态
 * @param priority        优先级编码，可为 {@code null}
 * @param depth           深度
 * @param childCount      直接子需求数
 * @param children        子节点（受 {@code maxDepth} 控制，可能为空列表）
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record RequirementTreeNodeView(
        Long id,
        String code,
        String title,
        String requirementType,
        String status,
        String priority,
        int depth,
        long childCount,
        List<RequirementTreeNodeView> children) {

    /**
     * 构造节点并归一子节点。
     */
    public RequirementTreeNodeView {
        children = children == null ? List.of() : List.copyOf(children);
    }
}
