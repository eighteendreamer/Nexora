package com.nexora.project.application.query;

import java.util.List;

/**
 * 项目详情读模型。
 *
 * <p>对应 {@code 04-api-contract.md} §2.3：<strong>与列表项同构 + 以下字段</strong>。
 * 用组合而不是继承：Java 的 record 不支持继承，而「详情 = 列表项 + 附加块」
 * 用组合表达得足够清楚（{@code item} 就是那一行）。
 *
 * <p><strong>详情不聚合全部子资源</strong>（§2.3）：不返回迭代 / 里程碑 / 标签 / 视图。
 * 项目可能有上百个成员与几十个迭代，一次性返回会让详情接口变成最慢的接口。
 * 这里只带 {@code customFields}（设置页要用）、{@code members}（概览页要用）、
 * {@code docLinks}（概览页要用）——三者都是「一屏能看完」的量级，
 * 且各自另有独立分页接口。
 *
 * <p><strong>{@code version} 必须返回</strong>（§2.3）：更新接口需要它做乐观锁。
 * 不返回会让调用方无法更新——这是一个「接口看起来完整、实际不可用」的缺口。
 *
 * @param item         列表项同构部分
 * @param customFields 自定义字段（定义 + 取值合并），只含启用中的定义
 * @param members      项目成员
 * @param docLinks     文档链接
 * @param version      乐观锁版本
 */
public record ProjectDetailView(
        ProjectListView item,
        List<ProjectCustomFieldView> customFields,
        List<ProjectMemberView> members,
        List<ProjectDocLinkView> docLinks,
        long version) {

    public ProjectDetailView {
        customFields = customFields == null ? List.of() : List.copyOf(customFields);
        members = members == null ? List.of() : List.copyOf(members);
        docLinks = docLinks == null ? List.of() : List.copyOf(docLinks);
    }
}
