package com.nexora.resource.domain;

import com.nexora.core.common.exception.NexoraError;
import org.springframework.http.HttpStatus;

/**
 * Nexora_Resource 的错误码（{@code 04-api-contract.md} §四）。
 *
 * <p>实现 {@link NexoraError} 而不是往 Core 的 {@code ErrorCode} 里堆 ——
 * 与 M10 同源（AGENTS.md：不把 Common 变成业务垃圾桶）。
 *
 * <h2>⚠️ HTTP 状态的选取原则（与 M10 同源，但有两处本模块特有）</h2>
 * <ul>
 *   <li>{@code 400} —— 请求不合法（值对象校验失败 / 非 Compose 容器不能重建）；</li>
 *   <li>{@code 403} —— 有权限点但业务上拒绝；</li>
 *   <li>{@code 404} —— 资源不存在；</li>
 *   <li>{@code 409} —— 状态冲突（**已有发现在跑** / 乐观锁）；</li>
 *   <li>{@code 428} —— 需要二次确认（**用平台的 {@code CONFIRMATION_REQUIRED}，不在这里定义**）；</li>
 *   <li>{@code 502} —— <strong>被管机器</strong>的问题（不可达 / 命令退出码非 0）；</li>
 *   <li>{@code 504} —— 操作超时。</li>
 * </ul>
 *
 * <h2>⚠️⚠️ 两处本模块特有的取舍</h2>
 * <ol>
 *   <li><strong>命令退出码非 0 是 {@code 502} 而不是 {@code 500}</strong>：
 *       失败的是<strong>被管的机器</strong>（上游），不是平台自己 ——
 *       {@code 500} 会让用户以为「平台坏了」，而实际是「那台机器上那个容器不见了」。</li>
 *   <li><strong>「已有发现在跑」是 {@code 409} 而不是 {@code 429}</strong>：
 *       它不是「你请求太频繁」（限流语义），而是<strong>状态冲突</strong>
 *       （这台服务器上已经有一次发现在跑）。<br>
 *       ⚠️ 而且 {@code 409} 的响应里带 {@code runId} —— 前端可以**直接开始轮询那一次**，
 *       而不是让用户干等（{@code 04-api-contract} §3.1）。</li>
 * </ol>
 *
 * <h2>⚠️ 这里<u>没有</u> {@code RESOURCE_CONFIRMATION_REQUIRED}</h2>
 * <p>428 用平台的 {@code Nexora_Core.ErrorCode.CONFIRMATION_REQUIRED} ——
 * <strong>M10 在这一处踩过</strong>（当时新造了 {@code SERVER_CONFIRMATION_REQUIRED}，
 * 而平台早有 {@code CONFIRMATION_REQUIRED}）。
 * <p><strong>判据：平台已有同义 code → 复用；没有 → 模块自建。</strong>
 * <p>（{@code SERVER_COMMAND_DENIED} 属于后者 —— 「命中危险命令规则」是 M10 特有的语义，
 * 而它由 M10 抛，M11 **不重复定义**。）
 */
public enum ResourceErrorCode implements NexoraError {

    // ── 资源（通用）────────────────────────────────────────────
    /** 资源不存在。 */
    RESOURCE_NOT_FOUND("RESOURCE_NOT_FOUND", "资源不存在", HttpStatus.NOT_FOUND),
    /** 应用不存在。 */
    RESOURCE_APPLICATION_NOT_FOUND(
            "RESOURCE_APPLICATION_NOT_FOUND", "应用不存在", HttpStatus.NOT_FOUND),
    /** 资源名不匹配白名单（**命令注入防护**，见 {@code DockerName}）。 */
    RESOURCE_UNSAFE_NAME(
            "RESOURCE_UNSAFE_NAME", "名称含不允许的字符，无法安全执行命令", HttpStatus.BAD_REQUEST),
    /** 乐观锁冲突。 */
    RESOURCE_VERSION_CONFLICT(
            "RESOURCE_VERSION_CONFLICT", "资源已被他人修改，请刷新后重试", HttpStatus.CONFLICT),

    // ── 发现 ─────────────────────────────────────────────────
    /** 发现轮次不存在。 */
    RESOURCE_DISCOVERY_NOT_FOUND(
            "RESOURCE_DISCOVERY_NOT_FOUND", "发现轮次不存在", HttpStatus.NOT_FOUND),
    /** 这台服务器上已有一次发现在进行中。 */
    RESOURCE_DISCOVERY_IN_PROGRESS(
            "RESOURCE_DISCOVERY_IN_PROGRESS", "这台服务器上已有一次发现在进行中",
            HttpStatus.CONFLICT),
    /** 发现整体失败（0 条命令成功）。 */
    RESOURCE_DISCOVERY_FAILED(
            "RESOURCE_DISCOVERY_FAILED", "资源发现失败", HttpStatus.BAD_GATEWAY),

    // ── 操作 ─────────────────────────────────────────────────
    /** 服务器不可达（复用 M10 的分类，但用本模块的码 —— 语义是「这次发现/操作失败」）。 */
    RESOURCE_SERVER_UNREACHABLE(
            "RESOURCE_SERVER_UNREACHABLE", "服务器不可达", HttpStatus.BAD_GATEWAY),
    /** 命令退出码非 0（**被管机器的问题，不是平台的**）。 */
    RESOURCE_OPERATION_FAILED(
            "RESOURCE_OPERATION_FAILED", "命令执行失败", HttpStatus.BAD_GATEWAY),
    /** 操作超时。 */
    RESOURCE_OPERATION_TIMEOUT(
            "RESOURCE_OPERATION_TIMEOUT", "操作超时", HttpStatus.GATEWAY_TIMEOUT),
    /** 非 Compose 管理的容器不能重建。 */
    RESOURCE_NOT_COMPOSE_MANAGED(
            "RESOURCE_NOT_COMPOSE_MANAGED",
            "只有 Compose 管理的容器才能重建（重建需要 compose 文件与工作目录）",
            HttpStatus.BAD_REQUEST),

    // ── 关联 ─────────────────────────────────────────────────
    /** 关联的目标项目不存在。 */
    RESOURCE_PROJECT_NOT_FOUND(
            "RESOURCE_PROJECT_NOT_FOUND", "关联的目标项目不存在", HttpStatus.BAD_REQUEST),
    /** 服务器不存在（由 M10 的门面给出，本模块透传）。 */
    RESOURCE_SERVER_NOT_FOUND(
            "RESOURCE_SERVER_NOT_FOUND", "服务器不存在", HttpStatus.NOT_FOUND),

    /**
     * 依赖模块不可用（运行期，<strong>503</strong>）。
     *
     * <p>只用于<strong>写路径的判定入口</strong>：确认关联前校验目标项目存在且可见。
     * 若把这种失败降级成「候选集为空」，会报 {@code RESOURCE_PROJECT_NOT_FOUND}
     * （<strong>400</strong>「关联的目标项目不存在」）——用户会去核对一个本来正确的
     * 项目 id，而真相是项目模块读库失败。
     *
     * <p><strong>读路径不用它</strong>：读降级为「不显示项目名」（设计 §2.10 的
     * {@code #12}），并带一条 {@code degradations} 记录。
     */
    RESOURCE_DEPENDENCY_UNAVAILABLE(
            "RESOURCE_DEPENDENCY_UNAVAILABLE", "依赖模块不可用，暂时无法完成该操作",
            HttpStatus.SERVICE_UNAVAILABLE);

    private final String code;
    private final String message;
    private final HttpStatus httpStatus;

    ResourceErrorCode(String code, String message, HttpStatus httpStatus) {
        this.code = code;
        this.message = message;
        this.httpStatus = httpStatus;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public String message() {
        return message;
    }

    @Override
    public HttpStatus httpStatus() {
        return httpStatus;
    }
}
