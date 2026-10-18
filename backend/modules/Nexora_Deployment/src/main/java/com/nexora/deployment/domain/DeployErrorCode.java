package com.nexora.deployment.domain;

import com.nexora.core.common.exception.NexoraError;
import org.springframework.http.HttpStatus;

/**
 * Nexora_Deployment 的错误码（{@code 04-api-contract.md} §四 的落点，**恰好 20 个**）。
 *
 * <h2>HTTP 状态的选取原则（{@code 04} §四）</h2>
 * <ul>
 *   <li>{@code 400} —— <strong>配置写错了</strong>（名称形状 / 路径形状 / 命令形状 / 健康检查参数 /
 *       版本号形状 / 制品引用形状 / 受保护环境缺备份命令）；</li>
 *   <li>{@code 404} —— 不存在<strong>或不属于本租户</strong>（⚠️ <strong>刻意不区分</strong>）；</li>
 *   <li>{@code 409} —— 状态冲突（重名 / 停用 / 并发闸门 / 状态机 / 自批 / 乐观锁）；</li>
 *   <li>{@code 502} —— <strong>世界 / 配置的当前状态</strong>：执行通道不可用
 *       （配置或部署问题）与命令命中危险规则（用户要<strong>改脚本</strong>）。</li>
 * </ul>
 *
 * <h2>⚠️ 19 与 20 为什么分开（{@code 02} §七 的判据）</h2>
 * <p>19 是「<strong>通道坏了</strong>」——调用方该去找管理员看 M10 的部署；
 * 20 是「<strong>你的脚本里有危险命令</strong>」——调用方该去改脚本。
 * 两者的「下一步动作」不同，合并成一个码会让调用方<strong>往错的方向查</strong>
 * （{@code MEMORY.md} 4.5）。
 *
 * <h2>⚠️ 不做成错误码的四件事</h2>
 * <ol>
 *   <li><strong>发布失败 / 被回滚</strong> —— 世界的<strong>结果</strong>不是请求的问题；
 *       读发布详情的 {@code status} 与部署历史；</li>
 *   <li><strong>阶段输出被截断</strong> —— 状态位 {@code truncated}（M14/M17 同款判据）；</li>
 *   <li><strong>M10 不可用（目标列表里的服务器名）</strong> —— {@code 200 + degradations}（读可降级）；</li>
 *   <li><strong>健康检查重试次数用尽</strong> —— 它是 {@code HEALTH_CHECK} 段的多条记录，不是错误码。</li>
 * </ol>
 */
public enum DeployErrorCode implements NexoraError {

    // ── 环境（3 码）────────────────────────────────────────────
    /** 环境不存在（或不属于本租户 —— **刻意不区分**）。 */
    DEPLOY_ENVIRONMENT_NOT_FOUND(
            "DEPLOY_ENVIRONMENT_NOT_FOUND", "部署环境不存在", HttpStatus.NOT_FOUND),
    /** 租户内环境重名（环境不可删 → 普通唯一索引）。 */
    DEPLOY_ENVIRONMENT_NAME_DUPLICATE(
            "DEPLOY_ENVIRONMENT_NAME_DUPLICATE", "已存在同名部署环境", HttpStatus.CONFLICT),

    // ── 部署目标（4 码）────────────────────────────────────────
    /** 目标不存在（含软删 / 跨租户）。 */
    DEPLOY_TARGET_NOT_FOUND("DEPLOY_TARGET_NOT_FOUND", "部署目标不存在", HttpStatus.NOT_FOUND),
    /** 同环境内目标重名（软删后释放 —— 部分唯一索引）。 */
    DEPLOY_TARGET_NAME_DUPLICATE(
            "DEPLOY_TARGET_NAME_DUPLICATE", "该环境下已存在同名部署目标", HttpStatus.CONFLICT),
    /** 对**停用**目标发起发布（历史保留，新发布拒绝）。 */
    DEPLOY_TARGET_DISABLED(
            "DEPLOY_TARGET_DISABLED", "该部署目标已停用（先启用再发布）", HttpStatus.CONFLICT),

    // ── 形状（4 码 —— 值对象族）────────────────────────────────
    /** 环境 / 目标名称形状非法（空、超长、含控制字符）。 */
    DEPLOY_NAME_INVALID("DEPLOY_NAME_INVALID", "名称不合法（非空、≤64 字符、无控制字符）",
            HttpStatus.BAD_REQUEST),
    /** 部署目录形状非法（非绝对路径 / 含 `..` / 含换行 / 超长）。 */
    DEPLOY_TARGET_PATH_INVALID(
            "DEPLOY_TARGET_PATH_INVALID", "部署目录必须是绝对路径、不含 `..`、不含换行",
            HttpStatus.BAD_REQUEST),
    /** 命令形状非法（空 / 超长 / 含 NUL）。 */
    DEPLOY_TARGET_COMMAND_INVALID(
            "DEPLOY_TARGET_COMMAND_INVALID", "命令不合法（不能为空、不得含 NUL、不得超长）",
            HttpStatus.BAD_REQUEST),
    /** 健康检查参数越界（重试 / 间隔 / 总时长）。 */
    DEPLOY_TARGET_HEALTH_INVALID(
            "DEPLOY_TARGET_HEALTH_INVALID",
            "健康检查参数越界（重试 1–10、间隔 1–60 秒，且总时长不得超过上限）",
            HttpStatus.BAD_REQUEST),

    // ── 发布（4 码）────────────────────────────────────────────
    /** 发布不存在（含跨租户）。 */
    DEPLOY_RELEASE_NOT_FOUND("DEPLOY_RELEASE_NOT_FOUND", "发布单不存在", HttpStatus.NOT_FOUND),
    /**
     * ⚠️ 并发闸门（{@code 01} D207）：同一目标同时至多一条活跃发布 ——
     * message **带在跑那条的 id**（「等它结束或先取消」）。
     */
    DEPLOY_RELEASE_ALREADY_ACTIVE(
            "DEPLOY_RELEASE_ALREADY_ACTIVE", "该部署目标已有进行中的发布", HttpStatus.CONFLICT),
    /**
     * 状态机拒绝（{@code 02} §4.2）。
     *
     * <p>⚠️ 最常被撞到的是「<strong>执行中不能取消</strong>」——那是**刻意的决定**：
     * 部署执行到一半取消会留下「目标机上不知道是哪个版本」的半成品状态，
     * 比让它跑完再回滚<strong>更危险</strong>。
     */
    DEPLOY_RELEASE_STATE_INVALID(
            "DEPLOY_RELEASE_STATE_INVALID", "当前状态不允许该操作", HttpStatus.CONFLICT),
    /** 自批（四眼原则：审批人不能是发起人）。 */
    DEPLOY_SELF_APPROVAL(
            "DEPLOY_SELF_APPROVAL",
            "不能审批自己发起的发布（四眼原则）—— 请让其他人处理",
            HttpStatus.CONFLICT),

    // ── 配置缺失（1 码）────────────────────────────────────────
    /** `PROTECTED` 环境的发布缺备份命令（**发起时**校验，不是保存时）。 */
    DEPLOY_BACKUP_REQUIRED(
            "DEPLOY_BACKUP_REQUIRED",
            "受保护环境的发布必须先配置备份命令（否则无法回退）",
            HttpStatus.BAD_REQUEST),

    // ── 乐观锁（1 码 —— 既有族）────────────────────────────────
    /** 乐观锁冲突（环境 / 目标的 PATCH 与 DELETE）。 */
    DEPLOY_VERSION_CONFLICT(
            "DEPLOY_VERSION_CONFLICT", "数据已被他人修改（刷新后重试）", HttpStatus.CONFLICT),

    // ── 值对象（2 码）──────────────────────────────────────────
    /** 版本号形状非法（`^[A-Za-z0-9._+-]{1,64}$`）。 */
    DEPLOY_VERSION_LABEL_INVALID(
            "DEPLOY_VERSION_LABEL_INVALID",
            "版本号只允许字母 / 数字 / `.` `_` `+` `-`，且不超过 64 个字符",
            HttpStatus.BAD_REQUEST),
    /** 制品引用形状非法（空、超长、含空白）。 */
    DEPLOY_ARTIFACT_REF_INVALID(
            "DEPLOY_ARTIFACT_REF_INVALID", "制品引用不能含空白字符，且不超过 512 个字符",
            HttpStatus.BAD_REQUEST),

    // ── 执行通道（2 码 —— 502）─────────────────────────────────
    /** M10 里服务器不存在（执行前**每次**校验归属与存在 —— 悬空引用显式报错）。 */
    DEPLOY_SERVER_NOT_FOUND(
            "DEPLOY_SERVER_NOT_FOUND", "部署目标指向的服务器不存在（可能已被删除）",
            HttpStatus.NOT_FOUND),
    /**
     * ⚠️ 执行通道不可用（M10 模块缺失 / 命令被闸门拒）。
     *
     * <p>⚠️ 与 {@link #DEPLOY_STEP_DANGEROUS_COMMAND} 分开：本码是「<strong>通道坏了</strong>」
     * （配置 / 部署问题），那个是「<strong>你的脚本里有危险命令</strong>」（用户要改脚本）。
     */
    DEPLOY_EXECUTOR_UNAVAILABLE(
            "DEPLOY_EXECUTOR_UNAVAILABLE", "执行通道当前不可用（服务器模块缺失或不可达）",
            HttpStatus.BAD_GATEWAY),
    /**
     * ⚠️ 某阶段命令**命中危险规则**（发生在**执行期**，不是保存期）。
     *
     * <p>⚠️ 保存 Target 时**不拦**（策略可能变化，且用户不知道目标机的规则库）。
     * message 指「<strong>改脚本</strong>」，**不指「找管理员确认」**——
     * 本模块的审批面是「发布审批」，不是「命令放行」，两者不能混。
     */
    DEPLOY_STEP_DANGEROUS_COMMAND(
            "DEPLOY_STEP_DANGEROUS_COMMAND",
            "部署命令命中危险命令规则（请改写部署脚本）",
            HttpStatus.BAD_GATEWAY);

    private final String code;
    private final String message;
    private final HttpStatus httpStatus;

    DeployErrorCode(String code, String message, HttpStatus httpStatus) {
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
