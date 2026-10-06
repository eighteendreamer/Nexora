package com.nexora.server.adapter.input.web;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.server.domain.model.OnlineStatus;
import com.nexora.server.domain.model.ServerEnvironment;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

/**
 * Web 层的入参解析工具（{@code 04-api-contract.md} §2.1）。
 *
 * <h2>⚠️ 为什么筛选值是字符串而不是枚举</h2>
 * <p>若把 {@code @RequestParam} 声明成枚举，Spring 会在<strong>参数绑定阶段</strong>抛
 * {@code MethodArgumentTypeMismatchException}，前端拿到的是<strong>框架的 400 形状</strong>，
 * 与本平台的 {@code Result} 不一致 —— 而前端只有一套错误处理。
 * （与 M09 的 {@code TestCaseWebSupport} 同源。）
 *
 * <h2>⚠️ {@code environment} / {@code onlineStatus} 是<u>单值</u></h2>
 * <p>契约 §2.1：多值（逗号分隔）会被判非法并返回 400 ——
 * 这与 M09 的 {@code status} 同一处理。
 * <strong>前端不得发逗号分隔的多值</strong>，因此这里刻意<strong>不</strong>支持它。
 *
 * <p>⚠️ 例外是 {@code tagIds} —— 契约明写它是「多值，逗号分隔」，
 * 因此它有自己的一套解析。
 */
final class ServerWebSupport {

    /**
     * 工具类，不实例化。
     */
    private ServerWebSupport() {
    }

    /**
     * 解析环境筛选（单值，大小写不敏感）。
     *
     * @param environment 环境名，可为 {@code null}
     * @return 环境；入参为空白时返回 {@code null}
     * @throws NexoraException 环境名非法（400）
     */
    static ServerEnvironment serverEnvironmentOf(String environment) {
        if (environment == null || environment.isBlank()) {
            return null;
        }
        try {
            return ServerEnvironment.valueOf(environment.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "服务器环境非法：" + environment, ex);
        }
    }

    /**
     * 解析在线状态筛选（单值，大小写不敏感）。
     *
     * @param onlineStatus 状态名，可为 {@code null}
     * @return 规范化后的状态名；入参为空白时返回 {@code null}
     * @throws NexoraException 状态名非法（400）
     */
    static String onlineStatusOf(String onlineStatus) {
        if (onlineStatus == null || onlineStatus.isBlank()) {
            return null;
        }
        try {
            return OnlineStatus.valueOf(onlineStatus.trim().toUpperCase(Locale.ROOT)).name();
        } catch (IllegalArgumentException ex) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "在线状态非法：" + onlineStatus, ex);
        }
    }

    /**
     * 解析逗号分隔的标签标识。
     *
     * @param tagIds 形如 {@code "1,4,9"}，可为 {@code null}
     * @return 标签标识；入参为空白时返回空列表
     * @throws NexoraException 含非数字（400）
     */
    static List<Long> tagIdsOf(String tagIds) {
        if (tagIds == null || tagIds.isBlank()) {
            return List.of();
        }
        List<Long> result = new ArrayList<>();
        for (String part : tagIds.split(",")) {
            String trimmed = part.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            try {
                result.add(Long.valueOf(trimmed));
            } catch (NumberFormatException ex) {
                throw new NexoraException(ErrorCode.BAD_REQUEST, "标签标识非法：" + part, ex);
            }
        }
        return result;
    }

    /**
     * 归一化请求体里的标签标识集合。
     *
     * <p>⚠️ 刻意<strong>不</strong>过滤掉 {@code null} 元素：
     * 静默丢弃会让「前端发了一个空 id」变成「成功但少了一个标签」，
     * 而那是<strong>不报错</strong>的数据丢失。让领域层去拒绝它。
     *
     * @param tagIds 标签标识，可为 {@code null}
     * @return 标签标识；入参为 {@code null} 时返回空列表
     */
    static List<Long> tagIdsOf(Collection<Long> tagIds) {
        return tagIds == null ? List.of() : List.copyOf(tagIds);
    }
}
