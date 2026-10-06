package com.nexora.resource.adapter.output.operation;

/**
 * 容器操作的<strong>命令唯一定义处</strong>（与 {@code DiscoveryCommandCatalog} 同源）。
 *
 * <h2>⚠️⚠️ 为什么必须抽出来</h2>
 * <p>这些命令<strong>曾经内联在 {@code ResourceOperationService} 里</strong> ——
 * 而那个类同时在做「编排」（确认 → 查容器 → 执行 → 审计 → 发事件）与
 * 「拼命令」两件事。
 * <p>⚠️ 抽它的直接触发是 {@code checkstyle-service-length}（{@code *Service.java} ≤ 500 行），
 * 但<strong>行数只是症状</strong> ——
 * <strong>判据（与 {@code DiscoveryOutcomeMapper} 同源）：
 * 文件长度上限的价值不在于限制行数，而在于它逼你把「两件事」分开。</strong>
 *
 * <h2>⚠️⚠️ 命令注入：<u>白名单</u>而不是转义（{@code 01-module-design} D7）</h2>
 * <p>本类的每个方法都<strong>只接受已经被校验过的值</strong>：
 * <ul>
 *   <li>{@code containerName}：由 {@code ContainerName} 的白名单保证
 *       （构造时就校验过：不允许空格、{@code $}、{@code ;}、反引号等）；</li>
 *   <li>{@code workingDir}：由 {@code requireSafeWorkingDir} 逐条校验
 *       （绝对 POSIX 路径、不含 {@code ..}、不含 shell 元字符）——
 *       ⚠️ 它<strong>来自容器标签</strong>，而「这个值来自机器」<strong>不等于</strong>
 *       「这个值可信」：一台被入侵的机器可以伪造标签。</li>
 * </ul>
 * <p><strong>本类不做校验，也不做转义</strong> —— 它只负责「拼」。
 * 校验在各自的构造器 / 校验方法里，因为<strong>那是「值是否合法」的问题，
 * 不是「命令怎么拼」的问题</strong>。
 * <p>⚠️ 这条分工要写清楚：把校验挪进本类，会让
 * 「同一个值在别处被使用时不校验」变成可能。
 *
 * <h2>⚠️ 为什么用容器<u>名</u>而不是 64 位 id</h2>
 * <p>审计里看得懂 —— 「谁重启了 {@code web-1}」比「谁重启了 {@code a1b2c3…}」有用。
 * <p>⚠️ 这与「URL 里用<strong>行 id</strong>」（{@code 04-api-contract} §2.5）**不矛盾**：
 * 那是 <strong>URL</strong> 的问题（短、可反查），这是<strong>拼命令</strong>的问题
 * （要能在审计里读出来）。**两个问题，两个答案。**
 */
public final class OperationCommandCatalog {

    /** 工具类，不实例化。 */
    private OperationCommandCatalog() {
    }

    /**
     * 启动容器。
     *
     * @param containerName 容器名（**已被白名单校验**）
     * @return 命令
     */
    public static String start(String containerName) {
        return "docker start " + containerName;
    }

    /**
     * 停止容器。
     *
     * @param containerName 容器名（**已被白名单校验**）
     * @return 命令
     */
    public static String stop(String containerName) {
        return "docker stop " + containerName;
    }

    /**
     * 重启容器。
     *
     * @param containerName 容器名（**已被白名单校验**）
     * @return 命令
     */
    public static String restart(String containerName) {
        return "docker restart " + containerName;
    }

    /**
     * 删除容器。
     *
     * @param containerName 容器名（**已被白名单校验**）
     * @return 命令
     */
    public static String remove(String containerName) {
        return "docker rm " + containerName;
    }

    /**
     * 查看日志。
     *
     * <p>⚠️ 用 {@code --tail} 限制，而<strong>不是</strong>靠输出上限截断 ——
     * 后者会得到「前半段日志」，而用户想看的是<strong>最后几行</strong>。
     *
     * <p>⚠️ {@code 2>&1}：{@code docker logs` 把容器日志写在 stderr 上，
     * 不合并的话「日志是空的」而 stderr 里全是内容。
     *
     * @param containerName 容器名（**已被白名单校验**）
     * @param lines         取最后多少行
     * @return 命令
     */
    public static String logs(String containerName, int lines) {
        return "docker logs --tail " + lines + " " + containerName + " 2>&1";
    }

    /**
     * 查看容器详情。
     *
     * @param containerName 容器名（**已被白名单校验**）
     * @return 命令
     */
    public static String inspect(String containerName) {
        return "docker inspect " + containerName;
    }

    /**
     * 重建 Compose 容器。
     *
     * <p>⚠️ 用 {@code cd <dir> && docker compose} —— 而<strong>不是</strong>
     * {@code docker compose -f <file>}：compose 会读工作目录下的 {@code .env} 与
     * override 文件，跳过它们会得到「重建出来的容器与原来不一样」。
     *
     * @param workingDir    Compose 工作目录（**已被 {@code requireSafeWorkingDir} 校验**）
     * @param composeProject Compose 项目名（来自容器标签）
     * @return 命令
     */
    public static String rebuild(String workingDir, String composeProject) {
        return "cd " + workingDir
                + " && docker compose -p " + composeProject + " up -d --force-recreate";
    }

    /**
     * 清理未使用的资源（服务器级）。
     *
     * <p>⚠️ {@code -f} 是必要的：不加它会<strong>等交互式确认</strong>，
     * 而我们的命令<strong>没有 TTY → 挂死直到超时</strong>。
     *
     * @return 命令
     */
    public static String clean() {
        return "docker system prune -f";
    }
}
