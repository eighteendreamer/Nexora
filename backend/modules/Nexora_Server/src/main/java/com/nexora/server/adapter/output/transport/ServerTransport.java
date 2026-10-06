package com.nexora.server.adapter.output.transport;

/**
 * 服务器传输（<strong>SSH 与 Agent 两种实现的公共契约</strong>）。
 *
 * <h2>⚠️ 五个方法，一个不多</h2>
 * <p>它们<strong>一一对应 §20 的功能清单</strong>：
 * <table border="1">
 *   <caption>方法与业务的对应</caption>
 *   <tr><th>方法</th><th>§20 的业务</th></tr>
 *   <tr><td>{@link #probe}</td><td>「SSH 测试」</td></tr>
 *   <tr><td>{@link #execute}</td><td>「命令执行」</td></tr>
 *   <tr><td>{@link #openShell}</td><td>「在线终端」</td></tr>
 *   <tr><td>{@link #openSftp}</td><td>「文件管理」</td></tr>
 *   <tr><td>{@link #collectMetrics}</td><td>「CPU / 内存 / 磁盘 / 网络 / 端口」</td></tr>
 * </table>
 *
 * <p>⚠️ <strong>不加 {@code executeBatch}、不加 {@code copyFile}</strong> ——
 * 那些是<strong>组合</strong>，应当由上层用这五个拼出来。
 *
 * <p><strong>判据</strong>：<em>接口的方法数应当等于「不可再分的操作数」。</em>
 * 加一个「便捷方法」= 同一件事的第二条路径。
 *
 * <h2>⚠️ 任何方法签名里都<u>不出现明文凭据</u></h2>
 * <p>见 {@link ServerConnectionSpec} —— 它只有一个 {@code credentialId}。
 * 明文由实现方在建立连接的那一刻从 {@code ServerSecretPort} 取用并解密。
 *
 * <h2>⚠️ 两个实现</h2>
 * <p>本模块交付 {@code SshTransport}（{@code ssh} 子包）。
 * {@code AgentTransport} <strong>接口先定、实现随 M11</strong>
 * （{@code 00-scope.md} D9）—— 因为 Agent 的真正价值在
 * 「Docker / Nginx / 进程探测」（§21，M11），而 M10 只需要主机级指标。
 *
 * <p>⚠️ 这<strong>不违反</strong>「同一规则只能有一个实现」：
 * {@code CommandPolicy}（危险命令判定）<strong>只有一处</strong>；
 * 而本接口的两个实现是<strong>可替换的适配器</strong>（两种传输方式），
 * 不是「同一条规则写了两遍」。
 * <p>分界线：<em>换掉一个实现时，另一个的代码需要改吗？</em>
 * 不需要 → 适配器；需要 → 重复实现。
 */
public interface ServerTransport {

    /**
     * 一次连接性探测（§20 的「SSH 测试」）。
     *
     * <p>⚠️ <strong>只读探测</strong>：执行的是 {@code uptime} 之类的无害命令，
     * <strong>不执行用户提供的任何内容</strong>。
     *
     * @param spec 连接参数
     * @return 探测结果（失败时给**分类**，不给原始报错）
     */
    ConnectionProbeResult probe(ServerConnectionSpec spec);

    /**
     * 执行一条命令。
     *
     * <p>⚠️ <strong>调用方必须先完成危险命令判定</strong>
     * （{@code CommandPolicy}）—— 本层不判，因为策略源在应用层。
     *
     * @param spec    连接参数
     * @param request 命令请求（含超时与输出上限）
     * @return 执行结果
     */
    CommandResult execute(ServerConnectionSpec spec, CommandRequest request);

    /**
     * 打开一个交互式 shell（在线终端用）。
     *
     * @param spec    连接参数
     * @param options shell 选项（终端类型 / 初始尺寸）
     * @return shell 会话（**调用方负责在 WS 关闭前先关它**）
     */
    ShellSession openShell(ServerConnectionSpec spec, ShellOptions options);

    /**
     * 打开一个 SFTP 会话（文件管理用）。
     *
     * @param spec 连接参数
     * @return SFTP 会话
     */
    SftpSession openSftp(ServerConnectionSpec spec);

    /**
     * 采集一次主机指标（心跳任务用）。
     *
     * <p>⚠️ <strong>本方法没有对应的 API 端点</strong> ——
     * 它由心跳任务调用，结果落到 {@code server_metric_sample} 与 {@code server_port}，
     * 通过 {@code GET /servers/{id}/metrics} 读出来。
     * <p><strong>不提供「手动触发采集」的端点</strong>：那会让「谁在什么时候采的」
     * 变得模糊，而指标的价值在于<strong>等间隔</strong>。
     *
     * @param spec 连接参数
     * @return 指标（**所有数值字段可为 {@code null}** —— 采不到不是 0）
     */
    HostMetrics collectMetrics(ServerConnectionSpec spec);

    /**
     * shell 选项。
     *
     * @param term      终端类型（如 {@code xterm-256color}）
     * @param cols      初始列数
     * @param rows      初始行数
     * @param idleLimit 空闲上限（超过则服务端主动断开）
     */
    record ShellOptions(String term, int cols, int rows, java.time.Duration idleLimit) {

        /** 默认终端类型。 */
        public static final String DEFAULT_TERM = "xterm-256color";

        /** 默认空闲上限（30 分钟，{@code 00-scope.md} §2.4）。 */
        public static final java.time.Duration DEFAULT_IDLE_LIMIT =
                java.time.Duration.ofMinutes(30);

        /**
         * 紧凑构造器：补默认值。
         *
         * @param term      终端类型
         * @param cols      列数
         * @param rows      行数
         * @param idleLimit 空闲上限
         */
        public ShellOptions {
            if (term == null || term.isBlank()) {
                term = DEFAULT_TERM;
            }
            if (cols <= 0) {
                cols = 80;
            }
            if (rows <= 0) {
                rows = 24;
            }
            if (idleLimit == null || idleLimit.isZero() || idleLimit.isNegative()) {
                idleLimit = DEFAULT_IDLE_LIMIT;
            }
        }

        /**
         * 用默认值构造。
         *
         * @return 选项
         */
        public static ShellOptions defaults() {
            return new ShellOptions(null, 0, 0, null);
        }
    }
}
