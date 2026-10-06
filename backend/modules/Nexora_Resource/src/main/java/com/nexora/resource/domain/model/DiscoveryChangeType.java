package com.nexora.resource.domain.model;

/**
 * 差异的类型（{@code 00-scope} D4）。
 *
 * <h2>⚠️⚠️ 为什么「重建容器」是 {@code REMOVED} + {@code ADDED} 而不是 {@code CHANGED}</h2>
 * <p>{@code docker compose up --force-recreate} 会<strong>销毁旧容器、建一个新的</strong>
 * （<strong>新 id</strong>）。
 * <p>本模块的自然键是 <strong>容器 id</strong>（{@code 00-scope} D4）——
 * 因此重建前后是<strong>两条不同的记录</strong>，差异自然是「一条 REMOVED + 一条 ADDED」。
 *
 * <p>⚠️ 若用<strong>名字</strong>做自然键，重建会变成「同一个容器没变」——
 * 而用户<strong>最关心的恰恰是「它被重建了」</strong>。
 * <p><strong>判据：自然键选「重建后会变的那个」还是「不变的那个」，
 * 取决于「用户关心的是不是重建这件事」。</strong>
 */
public enum DiscoveryChangeType {

    /** 本轮有、上轮没有。 */
    ADDED("ADDED"),
    /** 上轮有、本轮没有。 */
    REMOVED("REMOVED"),
    /** 两边都有，但<strong>关键字段</strong>变了（关键字段逐类定义，见 {@code 02-domain-model} §七）。 */
    CHANGED("CHANGED");

    private final String code;

    DiscoveryChangeType(String code) {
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
}
