package com.nexora.project.adapter.input.web.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 归档项目请求（<strong>高危</strong>）。
 *
 * <p>对应 {@code 04-api-contract.md} §2.6。归档让项目的所有写操作失效，
 * 因此需要二次确认；恢复归档<strong>不</strong>需要（决策 D69）——
 * 恢复只是把只读改回可写，给它加确认是噪音，而噪音会让用户对真正的确认弹窗脱敏。
 *
 * @param confirmed 二次确认位，必填且须为 {@code true}
 */
public record ArchiveProjectRequest(
        @NotNull(message = "归档项目必须二次确认") Boolean confirmed) {
}
