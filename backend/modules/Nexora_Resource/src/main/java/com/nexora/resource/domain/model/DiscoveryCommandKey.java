package com.nexora.resource.domain.model;

import java.util.Locale;
import java.util.Optional;

/**
 * 9 条发现命令的<strong>键</strong>（{@code 03-database-design} §3.8 的 {@code command_key}）。
 *
 * <h2>⚠️⚠️ 它与 {@code DiscoveryCommandCatalog} 的关系是「一对一」</h2>
 * <p>本枚举是<strong>键</strong>（落库、进接口），
 * {@code DiscoveryCommandCatalog} 是<strong>命令与解析器</strong>的定义处。
 * <p>⚠️ 守卫测试会断言「<strong>两边的集合完全一致</strong>」——
 * 漏一条的表现是「某一类资源永远是空的」，而它<strong>不报错</strong>。
 *
 * <h2>⚠️ 顺序有意义</h2>
 * <p>复合脚本按声明顺序执行，而 {@code rc=$?} 回显的退出码按顺序解析。
 * <p>⚠️ <strong>不要重排</strong> —— 重排会让「第 N 节的退出码」对错节。
 *
 * <h2>⚠️ 为什么 {@code PROCESSES} 也在这里（它不落库）</h2>
 * <p>进程<strong>不落资源表</strong>（{@code 00-scope} D6），
 * 但它<strong>仍然是发现脚本的一节</strong> ——
 * 因此它的执行结果（成功/失败/条数）**要记在轮次里**，
 * 否则「为什么进程页是空的」无法回答。
 */
public enum DiscoveryCommandKey {

    /** {@code docker ps -a --no-trunc --format '…'} */
    CONTAINERS("CONTAINERS"),
    /** {@code docker images --no-trunc --format '{{json .}}'} */
    IMAGES("IMAGES"),
    /** {@code docker volume ls --format '{{json .}}'} */
    VOLUMES("VOLUMES"),
    /** {@code docker network ls --no-trunc --format '{{json .}}'} */
    NETWORKS("NETWORKS"),
    /** {@code docker compose ls -a --format json} —— ⚠️ 必须带 {@code -a} */
    COMPOSE_PROJECTS("COMPOSE_PROJECTS"),
    /** {@code nginx -T} */
    NGINX_SITES("NGINX_SITES"),
    /** {@code systemctl list-units --type=service --all --no-pager --no-legend} */
    SERVICES("SERVICES"),
    /** {@code ss -H -lntp} */
    LISTENING_PORTS("LISTENING_PORTS"),
    /** {@code ps -eo pid,user,%cpu,%mem,args --no-headers | head 500} —— **不落库**，只记执行结果 */
    PROCESSES("PROCESSES");

    private final String code;

    DiscoveryCommandKey(String code) {
        this.code = code;
    }

    /**
     * 库层与接口的取值。
     *
     * @return 取值
     */
    public String code() {
        return code;
    }

    /**
     * 从取值解析。
     *
     * @param raw 取值
     * @return 键；不认识时为空
     */
    public static Optional<DiscoveryCommandKey> fromCode(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        for (DiscoveryCommandKey key : values()) {
            if (key.code.equals(normalized)) {
                return Optional.of(key);
            }
        }
        return Optional.empty();
    }
}
