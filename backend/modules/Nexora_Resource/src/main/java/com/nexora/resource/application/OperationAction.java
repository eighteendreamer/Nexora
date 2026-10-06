package com.nexora.resource.application;

/**
 * 容器 / 服务器资源的操作动作（{@code 04-api-contract} §2.4–§2.5）。
 *
 * <h2>⚠️ 它是<u>领域概念</u>而不是「命令字符串」</h2>
 * <p>同一个动作可能对应不同的命令（{@code REBUILD} 依赖工作目录），
 * 而审计与事件载荷里需要的是<strong>稳定的动作名</strong>。
 *
 * <h2>⚠️ {@code LOGS} / {@code INSPECT} / {@code PROCESSES} 是<u>只读</u>动作</h2>
 * <p>它们<strong>不进审计</strong>（{@code 01-module-design} D9）——
 * 日志与 {@code Config.Env} 可能含密码。
 * <p>⚠️ 但它们<strong>仍然在这个枚举里</strong>：它们与其它动作走<strong>同一条执行路径</strong>
 * （经 M10 的门面），只是审计与否不同。
 */
public enum OperationAction {

    /** 启动。 */
    START("START"),
    /** 停止（**会中断服务**）。 */
    STOP("STOP"),
    /** 重启（**会中断服务**）。 */
    RESTART("RESTART"),
    /** 删除（**不可逆**）。 */
    REMOVE("REMOVE"),
    /** 重建（**销毁并新建**，仅 Compose 容器）。 */
    REBUILD("REBUILD"),
    /** 清理（服务器级，**不可逆且影响面大**）。 */
    CLEAN("CLEAN"),
    /** 查看日志（**只读，不进审计**）。 */
    LOGS("LOGS"),
    /** 查看详情（**只读，不进审计**）。 */
    INSPECT("INSPECT"),
    /** 列进程（**只读，不进审计**）。 */
    PROCESSES("PROCESSES");

    private final String code;

    OperationAction(String code) {
        this.code = code;
    }

    /**
     * 接口与事件载荷的取值。
     *
     * @return 取值
     */
    public String code() {
        return code;
    }

    /**
     * 是否是高危动作（**进审计**）。
     *
     * <p>⚠️ 「高危」的判据是「<strong>要么不可逆，要么会中断正在跑的服务</strong>」——
     * 与「是不是写操作」**不是一回事**（{@code 05-permission-matrix} §3.3）：
     * <ul>
     *   <li>{@code START} 是写操作但<strong>不高危</strong>（它让服务<strong>起来</strong>）；</li>
     *   <li>{@code LOGS} <strong>不是</strong>写操作但需要独立权限点。</li>
     * </ul>
     *
     * @return {@code true} 表示高危
     */
    public boolean isHighRisk() {
        return this == STOP || this == RESTART || this == REMOVE
                || this == REBUILD || this == CLEAN;
    }

    /**
     * 是否是只读动作（**不进审计**）。
     *
     * @return {@code true} 表示只读
     */
    public boolean isReadOnly() {
        return this == LOGS || this == INSPECT || this == PROCESSES;
    }
}
