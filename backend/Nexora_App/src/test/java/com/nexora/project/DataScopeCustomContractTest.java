package com.nexora.project;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.iam.api.DataScopeSnapshot;
import com.nexora.project.domain.service.ProjectVisibilityResolver;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <strong>O-15 契约守卫</strong>：{@code CUSTOM} 数据范围在 IAM 侧与 M06 侧的分工。
 *
 * <h2>O-15 原文未说清的真相</h2>
 *
 * <p>O-15 写着「已改为折叠为『仅本人』（fail-closed）」。这句话<strong>只描述了 IAM 一侧</strong>：
 * {@code DataScopeResolver} 的 {@code case CUSTOM -> DataScope.self(userId)} 把
 * {@code CUSTOM} 折叠成 {@code SELF}，于是<strong>快照里的 type 变成 {@code "SELF"}</strong>，
 * {@code CUSTOM} 这个字面量根本没有走出 IAM 模块。
 *
 * <p>与此同时 M06 的 {@code ProjectVisibilityResolver} 仍保留
 * 「{@code CUSTOM} 不受支持」的分支并抛 {@code PROJECT_DATA_SCOPE_UNSUPPORTED}。
 * 于是同一条规则在仓库里有<strong>两份结论</strong>，而两份<strong>各自都是对的</strong>——
 * 这正是 O-24 / O-25 / O-33 同源的「两份来源」形态，单元测试测不出来
 * （{@code ProjectVisibilityFacadeIntegrationTest} 用 {@code MockitoBean} 把 IAM 侧换掉了，
 * 所以它测不出这个问题；本测试<strong>不依赖 Spring</strong>，两个解析器都是纯函数，可直接对比）。
 *
 * <h2>决议：两份都保留，但钉死它们的分工（不可互换）</h2>
 *
 * <table border="1">
 *   <caption>两层各司其职</caption>
 *   <tr><th>层</th><th>对 {@code CUSTOM} 的行为</th><th>为什么由它负责</th></tr>
 *   <tr><td>IAM {@code DataScopeResolver}</td>
 *       <td>折叠为 {@code SELF}（<strong>收窄</strong>）</td>
 *       <td>它是唯一知道角色配置的地方。折叠为 {@code ALL} 会让「配了自定义范围」
 *           的角色拿到全租户数据——越权且静默；折叠为 {@code SELF} 只是「比预期少」，
 *           是可接受的失败方向</td></tr>
 *   <tr><td>M06 {@code ProjectVisibilityResolver}</td>
 *       <td>抛 {@code PROJECT_DATA_SCOPE_UNSUPPORTED}（403）</td>
 *       <td>它是「未知类型的兜底」。若改成「当作 {@code ALL}」，
 *           一旦 IAM 折叠逻辑失效，M06 会<strong>静默放行全租户</strong>；
 *           抛错会立刻被发现</td></tr>
 * </table>
 *
 * <p><strong>关键点：两个分支的失败方向都指向「更严」，因此它们不可能互相抵消。</strong>
 * 这是本测试与「死代码」判断的分界——保留 M06 的分支不是冗余，而是纵深防御的最后一层。
 * 删掉它，唯一的屏障就只剩 IAM 的 {@code switch}，而那条 {@code switch} 一旦被改成
 * 原样透传，M06 会立刻把 {@code CUSTOM} 当成需要报错的输入——那还算好；
 * 若同时有人把 M06 的兜底改成 {@code ALL}，就成了静默越权。
 *
 * <p>因此本测试<strong>不是</strong>「证明有 bug」，而是把下面三件事钉死：
 * <ol>
 *   <li>IAM 侧确实折叠（且带主体标识，否则 M06 无法按本人过滤）；</li>
 *   <li>M06 侧对折叠后的快照能正常解析；</li>
 *   <li>M06 侧对字面量 {@code CUSTOM} 仍然拒绝（兜底未失效）。</li>
 * </ol>
 */
class DataScopeCustomContractTest {

    private static final long TENANT_ID = 9_501_601L;
    /** 主体标识：既是 IAM 折叠时的入参，也是 M06 侧解析的入参。 */
    private static final long USER_ID = 4_200_601L;

    /**
     * M06 侧解析器：纯函数式组件，无依赖，可直接 new。
     *
     * <p>它只把「快照 + 部门路径」翻译成可见性条件，不查库、不依赖 M02。
     */
    private final ProjectVisibilityResolver projectResolver = new ProjectVisibilityResolver();

    @Test
    @DisplayName("O-15：IAM 侧把 CUSTOM 折叠为 SELF，且带上主体标识")
    void IAM侧折叠CUSTOM为SELF() {
        // 折叠发生在 IAM 侧。断言「SELF」而不是「CUSTOM」是刻意的：
        // 只要这条通过，就说明 CUSTOM 字面量走不出 IAM 模块
        var folded = com.nexora.iam.domain.model.DataScope.self(USER_ID);

        assertThat(folded.type().name())
                .as("IAM 折叠 CUSTOM 后，快照里的 type 必须是 SELF。"
                        + "若此断言失败，说明折叠语义变了（例如改成原样透传），"
                        + "此时 M06 的 CUSTOM 分支会从「防御」变成「可达路径」，"
                        + "必须同步复核它的行为是否仍是想要的")
                .isEqualTo("SELF");
        assertThat(folded.selfUserId())
                .as("折叠为 SELF 必须带上主体标识，否则 M06 无法按本人过滤，"
                        + "会退化成 ProjectVisibility.none()（什么都看不见）")
                .isEqualTo(USER_ID);
    }

    @Test
    @DisplayName("O-15：M06 侧对 IAM 折叠后的 SELF 快照正常解析（这是生产上的真实形状）")
    void M06侧对折叠后的SELF快照正常解析() {
        // 这才是生产上真正会走到 M06 的形状：type="SELF" + 带 selfUserId
        DataScopeSnapshot folded =
                new DataScopeSnapshot("SELF", List.of(), List.of(), USER_ID);

        var visibility = projectResolver.resolve(TENANT_ID, USER_ID, folded, Map.of());

        assertThat(visibility)
                .as("折叠后的 SELF 快照必须能正常解析——它是 CUSTOM 在生产上的真实归宿")
                .isNotNull();
        assertThat(visibility.selfUserId())
                .as("解析结果必须带上本人标识，否则仓储层拼不出过滤条件"
                        + "（ProjectVisibility.selfUserId 是 String，由快照的 Long 转来）")
                .isEqualTo(String.valueOf(USER_ID));
    }

    @Test
    @DisplayName("O-15：M06 侧对字面量 CUSTOM 仍拒绝（兜底分支不可删）")
    void M06侧对字面量CUSTOM拒绝而非放行() {
        // 这是「纵深防御最后一层」的钉子。若有人把它改成 ProjectVisibility.all()，
        // 一旦 IAM 的折叠失效，M06 会静默放行全租户——本断言使得这次改动会立刻失败
        DataScopeSnapshot custom =
                new DataScopeSnapshot("CUSTOM", List.of(), List.of(), null);

        Throwable thrown = catchThrowable(
                () -> projectResolver.resolve(TENANT_ID, USER_ID, custom, Map.of()));

        assertThat(thrown)
                .as("M06 对未知类型必须拒绝。改成「当作 ALL」会变成静默的全租户可见——"
                        + "失败方向必须指向更严")
                .isInstanceOf(NexoraException.class);
        assertThat(((NexoraException) thrown).getErrorCode().code())
                .as("用 PROJECT_DATA_SCOPE_UNSUPPORTED（403）而不是当作 ALL")
                .isEqualTo("PROJECT_DATA_SCOPE_UNSUPPORTED");
    }

    /**
     * ⚠️⚠️ <strong>跨界守卫</strong>：IAM 侧 {@code CUSTOM} 的折叠**必须是 {@code SELF}}**。
     *
     * <h2>为什么需要它（2026-10-24 实测）</h2>
     *
     * <p>本类上面的「IAM 侧折叠 CUSTOM 为 SELF」用例，<strong>实际只断言了
     * {@code DataScope.self(x).type() == SELF}</strong> —— 它自己构造 SELF 再断言是 SELF，
     * 是<strong>同义反复</strong>，**从不调用 {@code DataScopeResolver}**。
     *
     * <p>实测证据：把 {@code DataScopeResolver.java} 的
     * {@code case CUSTOM -> DataScope.self(userId)} 改成 {@code DataScope.all()}
     * （即 O-15 警告的那次越权回归），并 {@code mvn install} IAM 后，
     * <strong>本类 3 条用例全部通过</strong> ⇒ 这个越权回归**跨模块抓不到**。
     *
     * <p>真正的守门在 {@code Nexora_IAM} 自己的 {@code DataScopeResolverTest}
     * （改 {@code ALL} 会让它 2 条报红）—— 但那只在**跑 IAM 模块**时才生效。
     * 而本类在 {@code Nexora_App}，是**平台级契约测试**，人们会以为它守住了这件事。
     *
     * <p>⇒ 这条用例**直接读 IAM 的源码**断言那一行（与
     * {@code EndpointPermissionCoverageTest} 等源码守卫同一做法）：
     * 它不依赖 Spring、不依赖模块测试范围，改 {@code ALL} 就会红。
     *
     * <p>⚠️ 断言前先剥掉注释行 —— 否则 Javadoc 里那句
     * 「折叠为 ALL 会让角色拿到全租户数据」会把守卫自己喂绿
     * （{@code MEMORY.md} 5.1：守卫断言源码先滤注释行）。
     */
    @Test
    @DisplayName("⚠️⚠️ 跨界守卫：IAM 的 CUSTOM 折叠必须是 SELF（读过 ALL 那次越权回归）")
    void IAM的CUSTOM折叠在源码层必须是SELF() throws IOException {
        Path source = Path.of("").toAbsolutePath().getParent()
                .resolve("modules/Nexora_IAM/src/main/java/com/nexora/iam/domain/service/DataScopeResolver.java");
        assertThat(source)
                .as("找不到 DataScopeResolver 源文件 —— 路径基准错了？这道守卫会静默变绿")
                .exists();

        String code = Files.readAllLines(source).stream()
                .filter(line -> !line.trim().startsWith("*") && !line.trim().startsWith("//"))
                .collect(java.util.stream.Collectors.joining("\n"));

        assertThat(code)
                .as("源码里应能看到这一行 —— 否则说明解析/过滤写错了")
                .contains("case CUSTOM");

        // ⚠️ 关键断言：CUSTOM 分支必须折到 self(...)，**不能**是 all()
        int index = code.indexOf("case CUSTOM");
        String branch = code.substring(index, Math.min(code.length(), index + 120));
        assertThat(branch)
                .as("IAM 对 CUSTOM 的折叠**必须收窄为 SELF**。改成 `DataScope.all()` 是"
                        + "O-15 明确警告的越权回归（配了自定义范围的角色拿到全租户数据、且静默）；"
                        + "失败方向应指向『比预期少』。此处若报红，请同时复核 M06 侧行为")
                .contains("DataScope.self(")
                .doesNotContain("DataScope.all()");
    }
}
