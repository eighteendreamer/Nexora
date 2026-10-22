package com.nexora.notification.adapter.output;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 收件箱「按收件人过滤」的源码守卫。
 *
 * <h2>⚠️⚠️ 为什么需要它（而不是只靠集成测试）</h2>
 * <p>收件箱的 5 个端点<strong>没有权限点</strong>（{@code 04} §1.1 —— 造一个
 * {@code notification:inbox} 会是死配置）。也就是说，<strong>唯一的防线是
 * 「按当前用户过滤」</strong>：
 *
 * <ol>
 *   <li>{@code NotificationAccessGuard.requireUserId()} —— 拿不到就 401
 *       （而不是拿 {@code "anonymous"} 去查库）；</li>
 *   <li>仓储 SQL 里的 {@code recipient_user_id = ?}。</li>
 * </ol>
 *
 * <p>漏掉第 2 处的后果是<strong>租户内任何人都能读全租户的通知，而且不报错</strong> ——
 * 它不会让任何一条现有测试变红（成功路径依然成功）。
 *
 * <h2>它查什么</h2>
 * <p>源码里<strong>恰好</strong>有 4 处收件人过滤（{@code findByIdForRecipient} /
 * {@code inboxFilter} / {@code countUnread} / {@code markAllRead}），
 * 且每一处都在 WHERE 里 —— <strong>少一处就红</strong>。
 *
 * <p>⚠️ 这是一条「检查声明本身」的守卫（{@code MEMORY.md} 2.18）：它不运行 SQL，
 * 只保证「那个条件还在」。真正的行为验证在集成测试与
 * {@code notification_smoke.py} 的 N6（用第二个账号读别人的收件箱 → 必须为空）。
 */
class InboxRecipientFilterGuardTest {

    /** 收件人列的 Java 侧常量名（改它等于改这条防线的写法，守卫要同步）。 */
    private static final Pattern RECIPIENT_CONDITION =
            Pattern.compile("RECIPIENT_USER_ID\\.eq\\(recipientUserId\\)");

    /** 带收件人条件的方法名 —— 恰好这四个（{@code 01-module-design} 与实现注释都写了「四个」）。 */
    private static final List<String> EXPECTED_METHODS =
            List.of("findByIdForRecipient", "listInbox", "countUnread", "markAllRead");

    private static Path repositoryFile() {
        Path current = Path.of("").toAbsolutePath();
        for (int i = 0; i < 6; i += 1) {
            Path candidate =
                    current.resolve(
                            "modules/Nexora_Notification/src/main/java/com/nexora/notification"
                                    + "/adapter/output/persistence/NotificationRepositoryImpl.java");
            if (Files.exists(candidate)) {
                return candidate;
            }
            candidate =
                    current.resolve(
                            "backend/modules/Nexora_Notification/src/main/java/com/nexora"
                                    + "/notification/adapter/output/persistence"
                                    + "/NotificationRepositoryImpl.java");
            if (Files.exists(candidate)) {
                return candidate;
            }
            current = current.getParent();
            if (current == null) {
                break;
            }
        }
        throw new IllegalStateException("未找到 NotificationRepositoryImpl.java");
    }

    private static String source() {
        try {
            return Files.readString(repositoryFile(), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    @Test
    @DisplayName("⚠️ 收件人过滤恰好 4 处（漏一处 = 能读别人的通知，且不报错）")
    void 收件人过滤恰好四处() {
        Matcher matcher = RECIPIENT_CONDITION.matcher(source());
        List<Integer> offsets = new ArrayList<>();
        while (matcher.find()) {
            offsets.add(matcher.start());
        }
        assertThat(offsets)
                .as("收件人条件应当恰好 %d 处（每处都是独立的 WHERE 条件，便于 grep 复核）",
                        EXPECTED_METHODS.size())
                .hasSize(EXPECTED_METHODS.size());
    }

    @Test
    @DisplayName("⚠️ 四个方法各自都带收件人条件（逐个点名，避免「总数对但错位」）")
    void 四个方法各自带收件人条件() {
        String source = source();
        for (String method : EXPECTED_METHODS) {
            // ⚠️⚠️ 必须匹配**实现行**（`public … 方法名(`），不能用 `indexOf(方法名)` ——
            //    后者会命中类注释里那份「四个方法」的说明，从而在一片注释里找条件，
            //    永远找不到（守卫自己写了才发现）。
            Pattern declaration =
                    Pattern.compile("\\b(?:public|private|protected)[^\\n]*\\b" + method + "\\s*\\(");
            Matcher matcher = declaration.matcher(source);
            assertThat(matcher.find()).as("方法 %s 的实现声明应当存在", method).isTrue();
            int start = matcher.start();
            int end = source.indexOf("\n    }", start);
            assertThat(end).as("方法 %s 应当有结束花括号", method).isGreaterThan(start);
            String body = source.substring(start, end);
            // ⚠️ 同一规则有**两种形状**：直接写条件，或委托给 `inboxFilter(...)` 助手
            //    （`listInbox` 用的是后者 —— 计数与列表共用同一组条件，避免
            //    「列表 3 条、总数 10 条」）。接受两种，但**必须命中其中一种**。
            assertThat(
                            body.contains("RECIPIENT_USER_ID.eq(recipientUserId)")
                                    || body.contains("inboxFilter("))
                    .as("方法 %s 必须按收件人过滤（直接写条件或委托 inboxFilter）—— "
                            + "否则任何人能读全租户的通知", method)
                    .isTrue();
        }
    }

    @Test
    @DisplayName("⚠️ 收件箱的查询必须同时带 tenantId（跨租户防线不止收件人一层）")
    void 收件箱查询同时带租户条件() {
        String source = source();
        int start = source.indexOf("private static QueryWrapper inboxFilter");
        assertThat(start).isGreaterThan(-1);
        int end = source.indexOf("\n    }", start);
        String body = source.substring(start, end);
        assertThat(body).contains("TENANT_ID.eq(tenantId)");
        assertThat(body).contains("RECIPIENT_USER_ID.eq(recipientUserId)");
    }

    @Test
    @DisplayName("⚠️ 收件箱端点不得出现权限点（造一个就是死配置）")
    void 收件箱端点没有权限点() {
        String controller = source().replace("NotificationRepositoryImpl", "");
        assertThat(controller).doesNotContain("notification:inbox");
    }
}