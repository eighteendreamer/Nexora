package com.nexora.task.domain.model;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 任务优先级（M04 {@code PRIORITY} 字典的 item code）。
 *
 * <p><strong>只校验格式，不校验「是否在字典里」</strong>——合法性由写入路径
 * 查 M04 的字典（{@code 02-domain-model.md} §2.1）。
 *
 * <table border="1">
 *   <caption>为什么不把字典查询放进值对象</caption>
 *   <tr><th>理由</th><th>说明</th></tr>
 *   <tr><td>值对象必须是<strong>纯函数</strong>（可单测、无 IO）</td>
 *       <td>与 M06 的 {@code ProjectVisibilityResolver} 保持纯函数同一原则</td></tr>
 *   <tr><td>值对象在<strong>反序列化</strong>时会被构造</td>
 *       <td>若它查库，则「从库里读出一条历史任务」也会触发字典查询
 *           （历史数据的优先级可能已被字典删除）</td></tr>
 * </table>
 *
 * <p><strong>最后一条是本设计的关键</strong>：<strong>历史数据必须能读出来</strong>。
 * 若值对象强制「优先级必须在字典里」，那么「租户删掉了『紧急』这个字典项」之后，
 * 所有历史任务的读取都会失败。校验只发生在写入路径
 * （与 M07 的 {@code RequirementPriority} 逐字同源）。
 *
 * <p><strong>M08 不新增字典</strong>（{@code 03-database-design.md} §8）：
 * 复用 M04 的 {@code PRIORITY}（低 / 中 / 高 / 紧急）。
 *
 * @param code 优先级编码
 */
public record TaskPriority(String code) {

    /** 编码最大长度，与库层 {@code task.priority varchar(32)} 一致。 */
    public static final int MAX_LENGTH = 32;

    private static final Pattern FORMAT = Pattern.compile("^[A-Za-z0-9_-]{1,32}$");

    /**
     * 构造优先级并校验格式。
     *
     * @param code 优先级编码
     * @throws NexoraException 为空或格式非法
     */
    public TaskPriority {
        Objects.requireNonNull(code, "优先级编码不可为空");
        if (!FORMAT.matcher(code).matches()) {
            // 契约（04-api-contract.md §2.1）里没有「优先级非法」这一项，
            // 借 TASK_CUSTOM_FIELD_INVALID 会把「优先级格式不对」提示成「自定义字段不合法」。
            // 与 M07 的同类处理一致：用平台通用 400，不借用语义不符的业务码
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST, "优先级编码格式非法：" + code);
        }
    }
}
