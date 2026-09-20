package com.nexora.project.adapter.input.web.dto;

/**
 * 新建资源的响应（只含标识）。
 *
 * <p>对应 {@code 04-api-contract.md} §2.1 的「响应：{@code { "id": 100 }}（201）」。
 *
 * <p><strong>为什么只返回标识而不是完整对象</strong>：创建成功后调用方通常立刻
 * 跳转到详情页或刷新列表，回传完整对象意味着要再拼一次读模型（多一次查询），
 * 而调用方未必用得上。只给标识，让它自己决定要不要再读。
 *
 * @param id 新建资源的标识
 */
public record IdResponse(Long id) {
}
