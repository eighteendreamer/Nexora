package com.nexora.project.adapter.input.web.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 新建 / 修改文档链接请求。
 *
 * <p>对应 {@code 04-api-contract.md} §8。
 *
 * <p><strong>{@code url} 的协议校验在领域层</strong>（{@code DocLinkUrl} 只接受
 * {@code http} / {@code https} 绝对地址），库层另有
 * {@code ck_project_doc_link_url_scheme} 兜底。这里只做长度校验——
 * 在 DTO 上再写一遍协议判定会让规则有两处实现，而两者迟早会分叉。
 *
 * <p><strong>只存链接，不存文档内容</strong>（决策 D6）：M06 不抓取 URL 内容，
 * 因此没有出网请求，也就没有 SSRF 面。
 *
 * @param title     标题（1–128）
 * @param url       外部链接地址（绝对 URL，协议限 http / https）
 * @param sortOrder 排序序号（≥ 0）
 */
public record SaveProjectDocLinkRequest(
        @NotBlank(message = "文档链接标题不能为空")
        @Size(max = 128, message = "文档链接标题不能超过 128 个字符")
        String title,
        @NotBlank(message = "文档链接地址不能为空")
        @Size(max = 1024, message = "文档链接地址不能超过 1024 个字符")
        String url,
        @Min(value = 0, message = "排序序号不能为负数") Integer sortOrder) {
}
