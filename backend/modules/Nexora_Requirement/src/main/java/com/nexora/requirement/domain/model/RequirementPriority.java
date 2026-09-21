package com.nexora.requirement.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.requirement.domain.RequirementErrorCode;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 需求优先级（M04 {@code PRIORITY} 字典的 item code）。
 *
 * <p><strong>只校验格式，不校验「是否在字典里」</strong>——合法性由
 * {@link com.nexora.requirement.domain.service.RequirementPriorityValidator}
 * 在<strong>写入路径</strong>查 M04 的字典（决策 D41）。
 *
 * <table border="1">
 *   <caption>为什么不把字典查询放进值对象</caption>
 *   <tr><th>理由</th><th>说明</th></tr>
 *   <tr><td>值对象必须是<strong>纯函数</strong>（可单测、无 IO）</td>
 *       <td>与 M06 的 {@code ProjectVisibilityResolver} 保持纯函数同一原则</td></tr>
 *   <tr><td>值对象在<strong>反序列化</strong>时会被构造</td>
 *       <td>若它查库，则「从库里读出一条历史需求」也会触发字典查询
 *           （历史数据的优先级可能已被字典删除）</td></tr>
 * </table>
 *
 * <p><strong>最后一条是本设计的关键</strong>：<strong>历史数据必须能读出来</strong>。
 * 若值对象强制「优先级必须在字典里」，那么「租户删掉了『紧急』这个字典项」之后，
 * 所有历史需求的读取都会失败。校验只发生在写入路径。
 *
 * @param code 优先级编码
 */
public record RequirementPriority(String code) {

    /** 编码最大长度，与库层 {@code requirement.priority varchar(32)} 一致。 */
    public static final int MAX_LENGTH = 32;

    private static final Pattern FORMAT = Pattern.compile("^[A-Za-z0-9_-]{1,32}$");

    /**
     * 构造优先级并校验格式。
     *
     * @param code 优先级编码
     * @throws NexoraException 为空或格式非法
     */
    public RequirementPriority {
        Objects.requireNonNull(code, "优先级编码不可为空");
        if (!FORMAT.matcher(code).matches()) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_PRIORITY_INVALID,
                    "优先级编码格式非法：" + code);
        }
    }
}
