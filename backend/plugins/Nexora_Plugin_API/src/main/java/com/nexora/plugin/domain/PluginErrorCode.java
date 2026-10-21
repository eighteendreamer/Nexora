package com.nexora.plugin.domain;

import com.nexora.core.common.exception.NexoraError;
import org.springframework.http.HttpStatus;

/**
 * Nexora_Plugin 的错误码（{@code 04-api-contract.md} §四 的落点，**恰好 11 个**）。
 *
 * <h2>HTTP 状态的选取原则</h2>
 * <ul>
 *   <li>{@code 400} —— 请求/元数据写错了（形状 / apiVersion / 实现类 / 依赖）；</li>
 *   <li>{@code 404} —— 不存在（⚠️ 本模块是平台级，没有「跨租户」这一层）；</li>
 *   <li>{@code 409} —— 冲突（重复 / 被依赖 / 乐观锁）；</li>
 *   <li>{@code 428} —— <b>前置条件没做</b>（未校验就启用）。</li>
 * </ul>
 *
 * <h2>⚠️ 428 与 409 的分工（本模块最容易判错的一处）</h2>
 * <p>{@link #PLUGIN_NOT_VALIDATED} 用 <b>428</b> 而不是 409：
 * 它的语义是「你还没做那件必须先做的事」（与「缺二次确认」同族），
 * 而 409 的语义是「当前状态不允许」。→ 用 409 会让前端给出「刷新后重试」的提示，
 * 而正确的动作是「去点校验」。
 *
 * <h2>⚠️ 不做成错误码的两件事</h2>
 * <ol>
 *   <li><b>扩展点下没有插件</b> → {@code 200 + 空列表}（{@code MEMORY.md} 4.5）；</li>
 *   <li><b>插件已停用但被引用</b> → 那是查询结果里的 {@code enabled=false}，不是错误。</li>
 * </ol>
 */
public enum PluginErrorCode implements NexoraError {

    // ── 元数据形状（1 码）────────────────────────────────────
    /** 元数据形状不合法（id / 名称 / 版本 / 作者 / 实现类 / 权限 / 扩展点 code）。 */
    PLUGIN_INVALID_METADATA(
            "PLUGIN_INVALID_METADATA", "插件元数据不合法（字段形状见接口文档）",
            HttpStatus.BAD_REQUEST),

    // ── 查找（2 码）───────────────────────────────────────────
    /** 登记不存在。 */
    PLUGIN_NOT_FOUND("PLUGIN_NOT_FOUND", "插件登记不存在", HttpStatus.NOT_FOUND),
    /** 扩展点不存在。 */
    PLUGIN_EXTENSION_POINT_NOT_FOUND(
            "PLUGIN_EXTENSION_POINT_NOT_FOUND", "扩展点不存在", HttpStatus.NOT_FOUND),

    // ── 冲突（3 码）───────────────────────────────────────────
    /** pluginId 重复。 */
    PLUGIN_ID_DUPLICATE("PLUGIN_ID_DUPLICATE", "已存在同 pluginId 的插件登记", HttpStatus.CONFLICT),
    /** 被依赖 / 状态不允许。 */
    PLUGIN_ILLEGAL_STATE(
            "PLUGIN_ILLEGAL_STATE", "当前状态不允许这个操作（可能有启用的插件依赖它）",
            HttpStatus.CONFLICT),
    /** 乐观锁冲突。 */
    PLUGIN_VERSION_CONFLICT(
            "PLUGIN_VERSION_CONFLICT", "数据已被他人修改（刷新后重试）", HttpStatus.CONFLICT),

    // ── 前置条件（1 码）───────────────────────────────────────
    /** ⚠️ 未校验就启用（428 —— 前置条件没做，不是状态冲突）。 */
    PLUGIN_NOT_VALIDATED(
            "PLUGIN_NOT_VALIDATED", "请先校验通过，再登记为可用", HttpStatus.PRECONDITION_REQUIRED),

    // ── 校验失败（4 码）───────────────────────────────────────
    /** apiVersion 不在支持集合。 */
    PLUGIN_API_VERSION_UNSUPPORTED(
            "PLUGIN_API_VERSION_UNSUPPORTED", "不支持的 apiVersion（当前只支持 1）",
            HttpStatus.BAD_REQUEST),
    /** 实现类加载不到。 */
    PLUGIN_IMPLEMENTATION_NOT_FOUND(
            "PLUGIN_IMPLEMENTATION_NOT_FOUND", "实现类不在 classpath 上", HttpStatus.BAD_REQUEST),
    /** 依赖未登记。 */
    PLUGIN_DEPENDENCY_MISSING(
            "PLUGIN_DEPENDENCY_MISSING", "有依赖的插件尚未登记", HttpStatus.BAD_REQUEST),
    /** 依赖已登记但停用。 */
    PLUGIN_DEPENDENCY_DISABLED(
            "PLUGIN_DEPENDENCY_DISABLED", "有依赖的插件已停用", HttpStatus.BAD_REQUEST);

    private final String code;

    private final String defaultMessage;

    private final HttpStatus httpStatus;

    PluginErrorCode(String code, String defaultMessage, HttpStatus httpStatus) {
        this.code = code;
        this.defaultMessage = defaultMessage;
        this.httpStatus = httpStatus;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public String message() {
        return defaultMessage;
    }

    @Override
    public HttpStatus httpStatus() {
        return httpStatus;
    }
}
