package com.nexora.project.application.query;

import com.nexora.project.domain.model.ProjectDocLink;

/**
 * 文档链接读模型。
 *
 * <p>对应 {@code 04-api-contract.md} §2.3 与 §8 的响应项。<strong>详情与列表共用同一个类型</strong>：
 * 两个接口返回的是同一份投影（标识 + 标题 + 地址 + 排序），各自再定义一个会让
 * 「哪个才是权威形状」变模糊。契约 §2.3 给出的四个字段就是这里的全部字段。
 *
 * <p>{@code url} 摊平成字符串：{@code DocLinkUrl} 是本模块的值对象，
 * 直接序列化出去会让调用方依赖它的形状。库层已保证协议只有 {@code http} / {@code https}。
 *
 * @param id        链接标识
 * @param title     标题
 * @param url       外部链接地址
 * @param sortOrder 排序序号
 */
public record ProjectDocLinkView(Long id, String title, String url, int sortOrder) {

    /**
     * 由文档链接聚合构造读模型。
     *
     * @param docLink 文档链接
     * @return 读模型
     */
    public static ProjectDocLinkView of(ProjectDocLink docLink) {
        return new ProjectDocLinkView(
                docLink.id(), docLink.title(), docLink.url().value(), docLink.sortOrder());
    }
}
