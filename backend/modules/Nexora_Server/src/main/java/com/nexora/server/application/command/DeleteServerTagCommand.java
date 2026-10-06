package com.nexora.server.application.command;

/**
 * 删除服务器标签的命令（对应 {@code DELETE /api/v1/server-tags/{id}?confirmed=}）。
 *
 * <h2>⚠️ 与 M06 的标签删除<u>刻意不同</u></h2>
 * <p>M06 删标签时<strong>不检查 M09 的引用</strong>（依赖方向禁止 M06 读 M09 的数据），
 * 因此 M09 的用例上会挂着<strong>悬空</strong>的标签标识。
 * <p>而本模块的标签与关联<strong>都在 M10 内部</strong>，
 * 因此库层的 {@code ON DELETE CASCADE} 会<strong>一并删除关联行</strong> ——
 * 不会留下悬空引用。
 *
 * <p>⚠️ <strong>但删除仍然会「静默地改变多台服务器的标签集合」</strong>，
 * 因此需要二次确认，并在确认文案里<strong>告知影响多少台服务器</strong>
 * （前端通过 {@code countByTagId} 拿）。
 *
 * @param tagId     标签标识
 * @param confirmed 是否已二次确认
 */
public record DeleteServerTagCommand(
        long tagId,
        Boolean confirmed) {
}
