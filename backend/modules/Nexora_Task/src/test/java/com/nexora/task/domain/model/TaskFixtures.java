package com.nexora.task.domain.model;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * M08 <strong>领域层测试夹具</strong>。
 *
 * <h2>⚠️ 为什么需要它（2026-10-27 实测出来的缺口）</h2>
 * <p>上轮发现：`TaskAccessPolicy` / `TaskHierarchyPolicy` / `TaskLinkPolicy`
 * 三个领域服务**在全仓测试里零提到**（M08 的 `09-test-plan.md` §2.3–2.7 承诺过它们的测试类）。
 * <p>⚠️ 而补测试的**前置**是「能造出一个**有 id / path / depth** 的 `Task`」——
 * `Task.create(...)` **做不到**：它的 id 是 {@code null}、path 是
 * {@link TaskPath#placeholder()}（`/0/`）。于是：
 * <ul>
 *   <li>{@code TaskHierarchyPolicy.checkMove} 的**环检测**用的是
 *       {@code moving.path().contains(newParent.path())} ⇒ 占位路径下**测不到**；</li>
 *   <li>{@code TaskAccessPolicy} 的角色判定也要按「真实的任务」来看。</li>
 * </ul>
 * <p>⇒ 本类就是那个前置：提供 {@link #persisted(long, String, long, long)} 等工厂。
 *
 * <h2>⚠️ 为什么用 {@link Task#withPersistedIdentity(long, TaskPath)} 而不是反射</h2>
 * <p>{@code Task} <b>没有</b> {@code restore(...)}（与 `DeploymentRelease` 不同），
 * 但它有一个**仓储回填专用**的 {@code withPersistedIdentity(id, newPath)}：
 * 仓储在 {@code INSERT ... RETURNING id} 之后调用它。
 * <p>⚠️ **它比反射好**：它会**重新执行全部不变式校验**（构造器），
 * 因此 {@code 「末段 = 自身 id」}、{@code 「path.depth() == depth」} 这两条**第一次真正生效**
 * ⇒ 用夹具造出来的任务**本身是合法的**，不会把「夹具造了一个非法对象」混进测试失败里。
 *
 * <h2>⚠️ 与既有夹具的关系</h2>
 * <p>仓库里已有 {@code ArtifactFixtures} / {@code DeployFixtures}（模块自己的 {@code src/test}），
 * 本类照同一位置与风格（`MEMORY.md`：「先找仓库里已有什么」）。
 */
public final class TaskFixtures {

    /** 固定时间（断言可读）。 */
    public static final Instant NOW = Instant.parse("2026-10-27T02:00:00Z");

    /** 默认租户。 */
    public static final long TENANT = 9_601_101L;

    /** 默认项目。 */
    public static final long PROJECT = 7_701_101L;

    /** 用不到时传它（把「这个参数本用例不关心」写出来，而不是传一个魔法数）。 */
    public static final Long IGNORED = null;

    private TaskFixtures() {
    }

    /**
     * 造一个（尚未持久化的）任务：id 为 {@code null}、path 为占位 `/0/`、{@code depth = 0}。
     *
     * @param code  编码
     * @param title 标题
     * @return 任务
     */
    public static Task draft(String code, String title) {
        return draft(code, title, 0L, null);
    }

    /**
     * 造一个（尚未持久化的）任务。
     *
     * @param code     编码
     * @param title    标题
     * @param projectId 项目标识
     * @param depth    层级（0 = 根）
     * @return 任务
     */
    public static Task draft(String code, String title, long projectId, Integer depth) {
        return Task.create(
                TENANT,
                projectId,
                new TaskCode(code),
                new TaskTitle(title),
                null,
                TaskType.TASK,
                new TaskPriority("MEDIUM"),
                null,
                depth == null ? 0 : depth,
                null,
                null,
                null,
                null,
                null,
                "fixtures",
                null);
    }

    /**
     * 造一个**已持久化**的任务（有 id 与真实 path）—— 这是本夹具的主要用途。
     *
     * <p>路径按 {@code depth} 自动生成：
     * <pre>
     * depth=0 → /{id}/
     * depth=1 → /{parentId}/{id}/
     * depth=2 → /{grandParentId}/{parentId}/{id}/
     * </pre>
     * ⚠️ 中间段**不需要是真实存在的任务**：`TaskPath` 只校验「末段 = 自身 id」与
     * 「`path.depth() == depth`」，环检测用的是**路径前缀**（`contains` 的尾斜杠语义）。
     *
     * @param id       新任务的 id
     * @param projectId 项目标识
     * @param depth    层级（0 = 根）
     * @return 有 id 与真实 path 的任务
     */
    public static Task persisted(long id, long projectId, int depth) {
        return persisted(id, projectId, depth, null);
    }

    /**
     * 造一个已持久化的任务（可指定父 id）。
     *
     * @param id       新任务的 id
     * @param projectId 项目标识
     * @param depth    层级
     * @param parentId 父 id（影响生成的路径中间段；{@code null} 时用 {@code id - 1} 占位）
     * @return 有 id 与真实 path 的任务
     */
    public static Task persisted(long id, long projectId, int depth, Long parentId) {
        long parent = parentId == null ? Math.max(1L, id - 1) : parentId;
        return persisted(id, code(id), projectId, depth, pathFor(id, depth, parent));
    }

    /**
     * 造一个已持久化的任务（**精确指定路径**）—— 用于环检测等需要精确前缀的用例。
     *
     * <p>⚠️ 名字用 `persistedAt` 而**不是**重载 `persisted` —— 后者会和
     * `persisted(long, long, int, Long)` 在传字面量时**歧义**（实测编译不过）。
     *
     * @param id       任务 id
     * @param projectId 项目标识
     * @param depth    层级（必须与 {@code path} 的深度一致，否则构造器会抛）
     * @param path     物化路径（如 {@code "/9/12/"}）
     * @return 任务
     */
    public static Task persistedAt(long id, long projectId, int depth, String path) {
        return persisted(id, code(id), projectId, depth, path);
    }

    /**
     * 造一个已持久化的任务（**完全指定编码与路径**）。
     *
     * @param id       任务 id
     * @param code     编码
     * @param projectId 项目标识
     * @param depth    层级（必须与 {@code path} 的深度一致，否则构造器会抛）
     * @param path     物化路径（如 {@code "/9/12/"}）
     * @return 任务
     */
    public static Task persisted(long id, String code, long projectId, int depth, String path) {
        // ⚠️⚠️ **depth > 0 必须给 parentId**（2026-10-27 实测踩到）：
        //    不变式「有层级就必须有父」——`parentId=null` + `depth=1` 直接抛
        //    `NexoraException: 父任务与层级不一致`（12 个 Error）。
        //    ⇒ 从路径里取**倒数第二段**作为父 id（那正是仓储回填时的真实父）。
        Long parentId = depth > 0 ? parentFromPath(path) : null;
        Task base = Task.create(
                TENANT,
                projectId,
                new TaskCode(code),
                new TaskTitle("任务 " + id),
                null,
                TaskType.TASK,
                new TaskPriority("MEDIUM"),
                parentId,
                depth,
                null,
                null,
                null,
                null,
                null,
                "fixtures",
                null);
        return base.withPersistedIdentity(id, new TaskPath(path));
    }

    /**
     * 从物化路径里取父 id（**倒数第二段**）。
     *
     * @param path 物化路径（如 {@code "/9/12/"}）
     * @return 父 id；没有父时返回 {@code null}
     */
    public static Long parentFromPath(String path) {
        String[] segments = path.split("/");
        // "/9/12/" ⇒ ["", "9", "12"] ⇒ 倒数第二段是 "9"
        return segments.length >= 3 ? Long.valueOf(segments[segments.length - 2]) : null;
    }

    /**
     * 按 id 生成**合法**的编码（`TaskCode` 的格式是 `TASK` + 6–12 位数字）。
     *
     * <p>⚠️ 实测踩到：第一版写 `"T-" + id` ⇒ 所有用例在**夹具里**就抛
     * `NexoraException: 编码格式非法`（16 个 Error）——
     * **不是被测逻辑的问题**。⇒ 夹具必须自己产出**合法**的值。
     *
     * @param id 任务 id
     * @return 编码
     */
    public static String code(long id) {
        return "TASK" + String.format("%06d", id % 1_000_000L);
    }

    /**
     * 按 depth 生成物化路径。
     *
     * @param id       任务 id
     * @param depth    层级
     * @param parentId 父 id
     * @return 路径字符串
     */
    public static String pathFor(long id, int depth, long parentId) {
        return switch (depth) {
            case 0 -> "/" + id + "/";
            case 1 -> "/" + parentId + "/" + id + "/";
            default -> "/" + Math.max(1L, parentId - 1) + "/" + parentId + "/" + id + "/";
        };
    }

    /**
     * 取默认的小数（收窄重复的 {@code BigDecimal} 字面量）。
     *
     * @param value 值
     * @return 小数
     */
    public static BigDecimal hours(double value) {
        return BigDecimal.valueOf(value);
    }
}