package com.nexora.storage.adapter.input.web.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Positive;
import java.util.List;

/**
 * 分片续签请求（{@code 04-api-contract.md} §3.2，端点 4）。
 *
 * <p>⚠️ <strong>只签客户端要的那几个分片</strong>：已上传的分片不需要重签 ——
 * 客户端先用端点 5 查哪些已上传，再只对缺的调本接口。
 * 因此这里<strong>不</strong>接受「全部」这种简写（那会让续传变重传）。
 *
 * @param partNumbers 要签的分片序号（从 1 起）
 */
public record PresignPartsRequest(
        @NotEmpty(message = "至少要指定一个分片") List<@Positive(message = "分片序号必须为正数") Integer> partNumbers) {
}
