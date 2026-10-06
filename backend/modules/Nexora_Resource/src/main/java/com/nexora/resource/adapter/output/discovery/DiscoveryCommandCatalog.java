package com.nexora.resource.adapter.output.discovery;

import com.nexora.resource.domain.model.DiscoveryCommandKey;
import java.util.List;

/**
 * <strong>9 条发现命令的唯一出处</strong>（{@code 01-module-design} §1.1）。
 *
 * <h2>⚠️⚠️ 它们被合成<u>一条</u>复合脚本 —— 不是 9 次调用</h2>
 * <p><strong>实测</strong>（{@code SshTransport.java:159-161}）：
 * {@code ServerTransport.execute} <strong>每次调用都新建一条 SSH 会话</strong>
 * （{@code try (ClientSession session = openSession(spec))}）。
 * <p>因此 9 条命令各调一次 = <strong>9 次 TCP + KEX + 认证</strong>
 * （顺利时 1.8–9s，机器半死不活时<strong>最坏 9 × 连接超时 10s = 90s</strong>）。
 * <p>→ <strong>一条复合命令，而不是 N 次往返</strong>（与 M10 的 D7 指标采集同源）。
 *
 * <h2>⚠️⚠️ 每一条都必须带「稳定选项」—— 这是本类的核心价值</h2>
 * <table border="1">
 *   <caption>不加会出什么事</caption>
 *   <tr><th>选项</th><th>不加的后果</th></tr>
 *   <tr><td>{@code --no-trunc}</td><td>容器 id 被截断成 <strong>12 位</strong>，而 12 位<strong>不保证唯一</strong> ——
 *       而自然键就是它，于是<strong>去重与差异静默出错</strong></td></tr>
 *   <tr><td>{@code --no-pager}</td><td>{@code systemctl} <strong>卡在分页器里直到超时</strong> ——
 *       而超时看起来像「服务器慢」</td></tr>
 *   <tr><td>{@code --format}（显式字段）</td><td>{@code docker ps} 的默认表格<strong>列宽随终端变化</strong></td></tr>
 *   <tr><td>{@code -a}（compose）</td><td><strong>实测</strong>：不带 {@code -a} 时
 *       {@code docker compose ls} 只列 running 的，<strong>返回 {@code []}</strong></td></tr>
 * </table>
 * <p>⚠️ {@code 09-test-plan} 用例 200 有一条守卫测试<strong>断言每条命令都带稳定选项</strong> ——
 * 它防的是「有人加了第 10 条命令却忘了 {@code --no-pager}」。
 *
 * <h2>⚠️⚠️ 为什么用「制表符 + {{.Label "x"}}」而不是 {{json .}}</h2>
 * <p><strong>实测</strong>：{@code docker ps --format '{{json .}}'} 的 {@code Labels}
 * 是<strong>逗号拼接的字符串</strong>，而 <strong>label 的值可以含逗号</strong> ——
 * {@code split(",")} 会切坏，且<strong>不报错</strong>。
 * <p>改用 {@code {{.Label "…"}}}（Docker 自己取值，只输出值）+ 制表符分隔
 * （<strong>制表符不会出现在任何字段里，而逗号会出现</strong>）。
 *
 * <h2>⚠️ 每节自己回显 {@code rc=$?}</h2>
 * <p>合成一条后<strong>整条命令只有一个退出码</strong>，而 {@code PARTIAL} 语义需要<strong>逐条</strong>的成败。
 * <p>⚠️ {@code echo "rc=$?"} 必须<strong>紧跟</strong>命令 —— 中间插入别的命令会让 {@code $?} 变成上一条的。
 */
public final class DiscoveryCommandCatalog {

    /** 每节的分节标记前缀。 */
    public static final String SECTION_PREFIX = "==NEXORA:";

    /** 分节标记的后缀。 */
    public static final String SECTION_SUFFIX = "==";

    /** 退出码回显的前缀。 */
    public static final String RC_PREFIX = "rc=";

    /** 工具类，不实例化。 */
    private DiscoveryCommandCatalog() {
    }

    /**
     * 一条发现命令。
     *
     * @param key             命令键
     * @param command         命令（**已带全部稳定选项**）
     * @param requiredOptions 必须出现的选项（守卫测试断言用）
     */
    public record DiscoveryCommand(
            DiscoveryCommandKey key, String command, List<String> requiredOptions) {

        /**
         * 构造并归一化。
         *
         * @param requiredOptions 选项列表
         */
        public DiscoveryCommand {
            requiredOptions = requiredOptions == null ? List.of() : List.copyOf(requiredOptions);
        }
    }

    /**
     * 全部 9 条命令（**顺序即脚本里的执行顺序，也是界面上的展示顺序**）。
     *
     * <p>⚠️ <strong>不要重排</strong> —— 重排会让「第 N 节的退出码」对错节。
     *
     * @return 命令列表
     */
    public static List<DiscoveryCommand> all() {
        return List.of(
                new DiscoveryCommand(DiscoveryCommandKey.CONTAINERS,
                        "docker ps -a --no-trunc --format "
                                + "'{{.ID}}{{\"\\t\"}}{{.Names}}{{\"\\t\"}}{{.Image}}"
                                + "{{\"\\t\"}}{{.State}}{{\"\\t\"}}{{.Ports}}"
                                + "{{\"\\t\"}}{{.Label \"com.docker.compose.project\"}}"
                                + "{{\"\\t\"}}{{.Label \"com.docker.compose.service\"}}"
                                + "{{\"\\t\"}}{{.Label \"com.docker.compose.project.working_dir\"}}'",
                        List.of("--no-trunc", "--format")),
                new DiscoveryCommand(DiscoveryCommandKey.IMAGES,
                        "docker images --no-trunc --format '{{json .}}'",
                        List.of("--no-trunc", "--format")),
                new DiscoveryCommand(DiscoveryCommandKey.VOLUMES,
                        "docker volume ls --format '{{json .}}'",
                        List.of("--format")),
                new DiscoveryCommand(DiscoveryCommandKey.NETWORKS,
                        "docker network ls --no-trunc --format '{{json .}}'",
                        List.of("--no-trunc", "--format")),
                // ⚠️ 必须带 -a：不带时只列 running 的，**实测返回 []**
                new DiscoveryCommand(DiscoveryCommandKey.COMPOSE_PROJECTS,
                        "docker compose ls -a --format json",
                        List.of("-a", "--format")),
                // ⚠️ nginx -T 本身就会 dump 全部配置（含 # configuration file 注释行）
                new DiscoveryCommand(DiscoveryCommandKey.NGINX_SITES,
                        "nginx -T 2>&1",
                        List.of("-T")),
                // ⚠️ 必须带 --no-pager：不加会**卡在分页器里直到超时**
                new DiscoveryCommand(DiscoveryCommandKey.SERVICES,
                        "systemctl list-units --type=service --all --no-pager --no-legend",
                        List.of("--no-pager", "--no-legend")),
                // ⚠️ -p 需要 root：非 root 时**不报错**，只是进程列全空
                new DiscoveryCommand(DiscoveryCommandKey.LISTENING_PORTS,
                        "ss -H -lntp 2>/dev/null || ss -H -lnt",
                        List.of("-H", "-lnt")),
                // ⚠️ 输出可达数百 KB —— 必须限量（进程不落库，见 00-scope D6）
                new DiscoveryCommand(DiscoveryCommandKey.PROCESSES,
                        processesCommand(PROCESS_HEAD_LIMIT),
                        List.of(PROCESS_COLUMNS, "--no-headers", "head ")));
    }

    /**
     * 进程命令的<strong>列选择</strong>。
     *
     * <p>⚠️⚠️ <strong>顺序即协议</strong> —— {@link ProcessParser} 按位置取值，
     * 调换顺序会让「用户名叫 2.1」这类错位<strong>静默发生</strong>。
     * <p>⚠️ {@code %cpu} / {@code %mem} <strong>必须在列里</strong>：
     * {@code 07-ui-pages} §2.4 的表格要显示它们，
     * 而初稿只写了 {@code comm,args}（按 CPU 排序却不输出 CPU）→ 那两列永远填不上。
     */
    private static final String PROCESS_COLUMNS = "pid,user,%cpu,%mem,args";

    /** 发现脚本里进程节的条数上限（{@code 00-scope} §264 的 {@code head -500}）。 */
    private static final int PROCESS_HEAD_LIMIT = 500;

    /**
     * 构造进程命令（<strong>唯一定义处</strong>）。
     *
     * <h2>⚠️⚠️ 为什么抽成方法而不是让调用方自己拼</h2>
     * <p>它<strong>曾经有两份</strong>：本类里的（发现脚本用）与
     * {@code ResourceOperationService} 里的（进程页用）——
     * 两者列选择不同、{@code head} 写法也不同（{@code -500} vs {@code 500}）。
     * <p>⚠️ 后果是<strong>静默的</strong>：改了其中一份，另一份不会跟着变，
     * 表现为「发现里跑的命令与进程页跑的不是同一条」，而**没有任何报错**。
     * <p><strong>判据：同一个语义只能有一处实现</strong>（{@code AGENTS.md} 硬约束 ②）。
     *
     * <h2>⚠️ 为什么允许 {@code limit} 这个参数</h2>
     * <p>{@code 01-module-design} D1 的顾虑是「带参数的命令可能被注入」——
     * 而 {@code limit} 是 {@code int}（调用方已 clamp），拼不出任何 shell 元字符。
     * <p>⚠️ 因此<strong>本方法只接受 {@code int}</strong>，
     * 不接受 {@code String} 形式的条数 —— 那是把注入面重新打开。
     *
     * @param limit 最多输出多少行（**正整数**）
     * @return 命令
     */
    public static String processesCommand(int limit) {
        return "ps -eo " + PROCESS_COLUMNS + " --sort=-%cpu --no-headers 2>/dev/null | head " + limit;
    }

    /**
     * 构造<strong>一条</strong>复合发现脚本。
     *
     * <p>⚠️ 每节：分节标记 → 命令 → {@code echo "rc=$?"}（<strong>紧跟命令</strong>）。
     *
     * @return 脚本
     */
    public static String buildCompositeScript() {
        StringBuilder script = new StringBuilder(2048);
        for (DiscoveryCommand command : all()) {
            script.append("echo '").append(SECTION_PREFIX).append(command.key().code())
                    .append(SECTION_SUFFIX).append("'\n");
            script.append(command.command()).append("\n");
            // ⚠️ rc=$? 必须紧跟命令 —— 中间插入别的命令会让它变成上一条的退出码
            script.append("echo '").append(RC_PREFIX).append("$?'\n");
        }
        return script.toString();
    }
}
