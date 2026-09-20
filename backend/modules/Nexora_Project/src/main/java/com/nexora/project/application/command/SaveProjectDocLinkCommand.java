package com.nexora.project.application.command;

/**
 * 保存项目文档链接命令（新建与更新共用）。
 *
 * <p>对应 {@code 04-api-contract.md} §8。
 *
 * <p><strong>只存链接，不存文档内容</strong>（决策 D6）：实施文档的模块清单里没有
 * 文档 / 知识库模块，M19 Storage 也未交付。协议白名单（{@code http} / {@code https}）
 * 由领域值对象 {@code DocLinkUrl} 在构造时强制，库层另有
 * {@code ck_project_doc_link_url_scheme} 兜底——<strong>把安全约定变成构造即校验</strong>。
 *
 * @param title     链接标题
 * @param url       外部链接地址（协议限 {@code http} / {@code https}）
 * @param sortOrder 排序序号，≥ 0
 */
public record SaveProjectDocLinkCommand(String title, String url, Integer sortOrder) {
}
