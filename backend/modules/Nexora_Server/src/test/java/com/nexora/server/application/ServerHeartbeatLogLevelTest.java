package com.nexora.server.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.server.domain.model.OnlineStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * 心跳采集失败时**日志级别**的判据：只在「状态翻转」时记 WARN。
 *
 * <h2>为什么这是一条产品判据，不是日志洁癖</h2>
 *
 * <p>2026-11-03 实测：e2e 库里积了 **106 台**带凭据但口令是假的夹具服务器，
 * 心跳每 60 秒对它们各试一次。两种做法都不对：
 *
 * <ul>
 *   <li><b>只记 DEBUG</b>（修复前的行为）⇒ 一台**真的**挂了的机器在日志里
 *       一个字都没有，运维只能看到「状态是离线」而不知道为什么。
 *       这正是「可见的缺失」：缺失本身应当可观察。</li>
 *   <li><b>一律 WARN</b> ⇒ 106 条/分钟、15 万条/天 ⇒ 运维把日志级别调高
 *       ⇒ **真正的告警也被一起淹掉**。</li>
 * </ul>
 *
 * <p>正确的切分点是「**这一轮有没有新信息**」：
 * <b>翻转那一刻有</b>（刚才还好、现在挂了），持续失败没有（上一轮就是这样）。
 *
 * <h2>为什么单独抽成纯函数</h2>
 *
 * <p>{@code applyFailure} 是 private 且依赖三个仓储 + 领域对象，直接测它要造
 * 一整套夹具，而真正要钉住的判据只有一个三值映射。抽出来之后：
 * <b>判据能被精确断言，变异也精确落在判据上</b>。
 */
class ServerHeartbeatLogLevelTest {

    @Test
    @DisplayName("⚠️ 持续失败（已是 OFFLINE）→ 不记 WARN，否则 106 台会刷屏")
    void 持续失败不记WARN() {
        assertThat(ServerHeartbeatTask.shouldWarnOnFailure(OnlineStatus.OFFLINE))
                .as("上一轮就失败了 ⇒ 本轮没有新信息 ⇒ 记 DEBUG 即可")
                .isFalse();
    }

    @ParameterizedTest
    @EnumSource(value = OnlineStatus.class, names = {"ONLINE", "UNKNOWN"})
    @DisplayName("⚠️ 翻转（ONLINE / UNKNOWN → OFFLINE）→ 必须记 WARN")
    void 翻转时记WARN(OnlineStatus before) {
        assertThat(ServerHeartbeatTask.shouldWarnOnFailure(before))
                .as("%s → OFFLINE 是新信息，运维必须看得见（UNKNOWN 也含："
                        + "新加的机器第一次就连不上，不能毫无痕迹）", before)
                .isTrue();
    }
}
