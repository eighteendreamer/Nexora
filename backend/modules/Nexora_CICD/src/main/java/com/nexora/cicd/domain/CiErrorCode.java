package com.nexora.cicd.domain;

import com.nexora.core.common.exception.NexoraError;
import org.springframework.http.HttpStatus;

/**
 * Nexora_CICD 的错误码（{@code 04-api-contract.md} §3.5 的落点，**恰好 19 个**）。
 *
 * <p>⚠️ **19 个码 / 17 行**：{@code 02} §七 的清单有 17 行，其中两行各承载两个码
 * （{@code CI_REPOSITORY_NOT_FOUND} / {@code CI_REPOSITORY_DISABLED}；
 * {@code CI_SECRET_INVALID} / {@code CI_VARIABLE_INVALID}）——
 * 守卫断言数的是**枚举常量**（19），不是行数（`09` §六 的 1319 按此写）。
 *
 * <h2>HTTP 状态的选取原则（{@code 04} §3.5）</h2>
 * <ul>
 *   <li>{@code 400} —— 定义 / 值<strong>写错了</strong>（YAML 语法、危险语法、语义、键值形状）；</li>
 *   <li>{@code 401} —— <strong>无会话路径的唯一鉴权失败</strong>（webhook token——不带更多信息）；</li>
 *   <li>{@code 404} —— 不存在<strong>或不属于本租户</strong>（⚠️ <strong>刻意不区分</strong>）；</li>
 *   <li>{@code 409} —— 状态冲突（重名 / 停用 / 并发闸门 / 乐观锁）；</li>
 *   <li>{@code 502} —— <strong>世界 / 配置的当前状态</strong>：步骤命中危险命令被拒
 *       （请求没错——引导用户<strong>改脚本</strong>，不是找管理员确认：M14 无确认面，
 *       {@code 02} §七 的防误导判据）。</li>
 * </ul>
 *
 * <h2>⚠️ 不做成错误码的四件事（{@code 04} §四）</h2>
 * <ol>
 *   <li><strong>run 未成功</strong>（SUCCEEDED 之外的四态）—— 世界的<strong>结果</strong>不是请求的问题；
 *       读 run 详情的 {@code status}；</li>
 *   <li><strong>步骤输出被截断</strong> —— 状态位 {@code truncated}（M17 同款判据）；</li>
 *   <li><strong>webhook 未命中触发条件</strong> —— {@code 202 + triggered:false}（外部不区分原因）；</li>
 *   <li><strong>M10 不可用（runners 页）</strong> —— {@code 200 + degradations}（读可降级）。</li>
 * </ol>
 */
public enum CiErrorCode implements NexoraError {

    // ── 仓库（2 码 + 重名）────────────────────────────────────
    /** 仓库不存在（或不属于本租户 / 已软删 —— **刻意不区分**）。 */
    CI_REPOSITORY_NOT_FOUND("CI_REPOSITORY_NOT_FOUND", "仓库不存在", HttpStatus.NOT_FOUND),
    /** 对**停用**仓库的 webhook（⚠️ 外部侧是静默 202 —— 本码只在界面路径出现）。 */
    CI_REPOSITORY_DISABLED(
            "CI_REPOSITORY_DISABLED", "该仓库已停用（先启用）", HttpStatus.CONFLICT),
    /** 租户内仓库名重复（软删后名字释放 —— `03` 的部分唯一索引）。 */
    CI_REPOSITORY_NAME_DUPLICATE(
            "CI_REPOSITORY_NAME_DUPLICATE", "已存在同名仓库", HttpStatus.CONFLICT),

    // ── 流水线（2 码 + 重名 + 停用）────────────────────────────
    /** 流水线不存在（含软删 / 跨租户）。 */
    CI_PIPELINE_NOT_FOUND("CI_PIPELINE_NOT_FOUND", "流水线不存在", HttpStatus.NOT_FOUND),
    /** 同仓库内流水线重名。 */
    CI_PIPELINE_NAME_DUPLICATE(
            "CI_PIPELINE_NAME_DUPLICATE", "该仓库下已存在同名流水线", HttpStatus.CONFLICT),
    /** 对**停用**流水线的触发（三种触发共用；webhook 外部侧静默 202）。 */
    CI_PIPELINE_DISABLED(
            "CI_PIPELINE_DISABLED", "该流水线已停用（先启用再触发）", HttpStatus.CONFLICT),

    // ── 定义解析（三层防护的两个出口 + 语义）─────────────────────
    /** YAML 解析失败（message 带**行 / 列** —— 原样透出解析器的位置信息）。 */
    CI_YAML_INVALID("CI_YAML_INVALID", "流水线定义无法解析", HttpStatus.BAD_REQUEST),
    /** 原文预检命中（`*` 别名 / `&` 锚 / `!!` 标签 —— D103 的三层防护①）。 */
    CI_YAML_FORBIDDEN_SYNTAX(
            "CI_YAML_FORBIDDEN_SYNTAX",
            "流水线定义包含平台不支持的语法（锚点 / 别名 / 类型标签）",
            HttpStatus.BAD_REQUEST),
    /** 语义校验未通过（空 stages / 重复 step 名 / step 无 run / 超过上限）。 */
    CI_DEFINITION_INVALID(
            "CI_DEFINITION_INVALID", "流水线定义不合法", HttpStatus.BAD_REQUEST),

    // ── 运行（3 码）──────────────────────────────────────────
    /** 运行记录不存在。 */
    CI_RUN_NOT_FOUND("CI_RUN_NOT_FOUND", "运行记录不存在", HttpStatus.NOT_FOUND),
    /**
     * ⚠️ 并发闸门（D107）：同一流水线至多一个活跃 run —— message **带在跑 run 的 id**
     * （「等它结束或先取消」）。
     */
    CI_RUN_ALREADY_RUNNING(
            "CI_RUN_ALREADY_RUNNING", "该流水线已有运行中的 run", HttpStatus.CONFLICT),
    /**
     * 该租户的活跃 run 已达上限（{@code O-54} 接线，2026-10-20）。
     *
     * <p>⚠️ 与 {@link #CI_RUN_ALREADY_RUNNING} **不是一回事**：那个是「同一条流水线只能有一个」，
     * 这个是「整个租户最多 N 个」—— 前者是正确性防线，后者是**资源帽**。
     */
    CI_RUN_TENANT_LIMIT(
            "CI_RUN_TENANT_LIMIT",
            "该租户的运行数已达上限（等正在跑的结束，或调高 nexora.cicd.run.max-concurrent-per-tenant）",
            HttpStatus.CONFLICT),
    /** 对**终态** run 的非法动作（取消已完成 / 重试语义走新 run —— 不是本码）。 */
    CI_RUN_ALREADY_FINISHED(
            "CI_RUN_ALREADY_FINISHED", "该运行已结束（重试请新建运行）", HttpStatus.CONFLICT),

    // ── 执行器（1 码）─────────────────────────────────────────
    /** M10 里服务器不存在（执行前**每次**校验归属与存在——悬空引用显式报错）。 */
    CI_RUNNER_SERVER_NOT_FOUND(
            "CI_RUNNER_SERVER_NOT_FOUND", "执行器服务器不存在（可能已被删除）", HttpStatus.NOT_FOUND),

    // ── 步骤闸门（1 码 —— 执行期）───────────────────────────────
    /**
     * ⚠️ 步骤命中危险命令规则（fail-closed —— `01` D102）。
     *
     * <p>⚠️ 它发生在**执行期**（不是保存期）：save 时不拦（策略可能变化），执行到该步时该步
     * FAILED + 本码；message 指「**改脚本**」，**不指「找管理员确认」**（M14 无确认面）。
     * ⚠️ 且**门面路径的 CONFIRM 是放行的**（「按钮即确认」）——M14 的预判是**唯一闸门**。
     */
    CI_STEP_DANGEROUS_COMMAND(
            "CI_STEP_DANGEROUS_COMMAND",
            "步骤命中危险命令规则（请改写或拆掉该步骤）",
            HttpStatus.BAD_GATEWAY),

    // ── 变量与秘密（2 码 + 键冲突）──────────────────────────────
    /** 秘密非法（键名形状 / 值含换行或 NUL / 超上限）。 */
    CI_SECRET_INVALID("CI_SECRET_INVALID", "秘密非法（键名形状或值含非法字符）", HttpStatus.BAD_REQUEST),
    /** 变量非法（同上——变量是明文但形状约束相同）。 */
    CI_VARIABLE_INVALID(
            "CI_VARIABLE_INVALID", "变量非法（键名形状或值含非法字符）", HttpStatus.BAD_REQUEST),
    /** 同键的 variable 与 secret 并存（创建时校验——**写错名字的静默陷阱**）。 */
    CI_SECRET_KEY_CONFLICT(
            "CI_SECRET_KEY_CONFLICT", "同名键已被变量 / 秘密占用（两者不能同名）", HttpStatus.CONFLICT),

    // ── 乐观锁（1 码 —— 既有族）────────────────────────────────
    /** 乐观锁冲突（pipeline / repository 的 PATCH 与 DELETE）。 */
    CI_VERSION_CONFLICT(
            "CI_VERSION_CONFLICT", "数据已被他人修改（刷新后重试）", HttpStatus.CONFLICT),

    // ── webhook（1 码 —— 无会话路径的唯一鉴权）──────────────────
    /** webhook token 无效（401 —— **不带更多信息**：不区分「没这个仓库」与「token 错」）。 */
    CI_WEBHOOK_TOKEN_INVALID("CI_WEBHOOK_TOKEN_INVALID", "webhook token 无效", HttpStatus.UNAUTHORIZED);

    private final String code;
    private final String message;
    private final HttpStatus httpStatus;

    CiErrorCode(String code, String message, HttpStatus httpStatus) {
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
