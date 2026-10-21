package com.nexora.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@code ProjectMemberRemovedEvent} 的「批量路径漏发」守门人。
 *
 * <h2>⚠️⚠️ 它防的是什么</h2>
 * <p>「移除项目成员」有<b>两条路径</b>：
 * <ul>
 *   <li><b>单条</b>：{@code ProjectMemberCommandService.removeMember} → <b>发</b>
 *       {@code ProjectMemberRemovedEvent}；</li>
 *   <li><b>批量</b>：{@code ProjectMemberRepository.deactivateByEmployee}（员工离职/禁用时，
 *       由 M02 事件触发）→ 一次 UPDATE，<b>不发</b>事件。</li>
 * </ul>
 *
 * <p>今天这个不对称是<b>安全的</b>：该事件<b>零订阅方</b>，按
 * {@code MEMORY.md} 4.13（事件的判据是「订阅方存在」）没有消费者就不该为它付代价。
 *
 * <p>但一旦有人加了第一个订阅方（通知、指标、外部 webhook），
 * <b>批量路径会静默漏发</b> —— 离职的人收不到通知、指标少算，且<b>没有任何东西会报错</b>。
 * 这与 {@code O-37}（刷新方法零调用方）是同一族：<b>两条路径里只接了一条</b>。
 *
 * <h2>⚠️ 本守卫的语义</h2>
 * <p>它<b>不</b>要求现在就去发事件（那是过度设计）。它要求的是：
 * <b>当第一个订阅方出现时，必须做出决定</b> —— 要么让批量路径也发，
 * 要么在 {@code deactivateByEmployee} 的 javadoc 里写明「为什么批量不需要」。
 * 不决定就红。
 */
@DisplayName("ProjectMemberRemovedEvent：批量回收路径不得静默漏发")
class ProjectMemberRemovedEventCoverageTest {

    /** 事件类型名（改名字时这里要跟着改，红的就是它）。 */
    private static final String EVENT = "ProjectMemberRemovedEvent";

    /** 订阅方的形态：监听注解 + 方法参数里出现该事件类型。 */
    private static final Pattern LISTENER = Pattern.compile(
            "\\b(?:[\\w.]+\\s+)?\\w+\\s*\\(\\s*(?:@[\\w.]+\\s+)?(?:final\\s+)?" + EVENT + "\\s+\\w+");

    /** 批量回收路径（M06 的事件订阅者）。 */
    private static final String BULK_PATH =
            "backend/modules/Nexora_Project/src/main/java/com/nexora/project/infrastructure/OrganizationEventListener.java";

    @Test
    @DisplayName("扫描范围非空：事件类型在全仓至少被 2 个文件引用")
    void 扫描范围非空() {
        List<Path> referencing = javaFiles().stream()
                .filter(file -> read(file).contains(EVENT))
                .toList();
        assertThat(referencing)
                .as("⚠️ 一个都没扫到 → 路径或类型名写错，本守卫会永远绿（守卫自己也需要守卫）")
                .hasSizeGreaterThanOrEqualTo(2);
    }

    @Test
    @DisplayName("出现订阅方时，批量回收路径必须也发该事件（或明确写下不需要）")
    void 有订阅方则批量路径不能漏发() {
        List<String> subscribers = new ArrayList<>();
        for (Path file : javaFiles()) {
            String source = read(file);
            if (!source.contains(EVENT)) {
                continue;
            }
            boolean hasListenerAnnotation = source.contains("@ApplicationModuleListener")
                    || source.contains("@EventListener")
                    || source.contains("@TransactionalEventListener");
            if (hasListenerAnnotation && LISTENER.matcher(source).find()) {
                subscribers.add(file.getFileName().toString());
            }
        }

        if (subscribers.isEmpty()) {
            // 今天的状态：零订阅方 → 批量不发是安全的（理由写在 deactivateByEmployee 的 javadoc）
            return;
        }

        String bulk = read(repoRoot().resolve(BULK_PATH));
        assertThat(bulk)
                .as("⚠️ 已经有人订阅 %s（%s），但批量回收路径（员工离职/禁用）不发它 ——"
                                + " 离职的人会收不到通知、指标会少算，且不报错。"
                                + " 要么让批量路径也发，要么在 deactivateByEmployee 的 javadoc 里"
                                + "写明「为什么批量不需要」，然后改本守卫。",
                        EVENT, subscribers)
                .contains(EVENT);
    }

    // ------------------------------------------------------------ 内部

    private static List<Path> javaFiles() {
        Path root = repoRoot().resolve("backend");
        try (Stream<Path> stream = Files.walk(root)) {
            return stream
                    .filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(".java"))
                    .filter(path -> !path.toString().contains("target"))
                    .toList();
        } catch (IOException broken) {
            throw new UncheckedIOException(broken);
        }
    }

    private static String read(Path file) {
        try {
            // ⚠️ 归一换行：仓库源文件是 CRLF，而 LISTENER 用 `\s`（含 \r 之外的空白）——
            //    这里归一主要是为了 `\n` 类断言的一致性，代价可忽略。
            return Files.readString(file, StandardCharsets.UTF_8).replace("\r\n", "\n");
        } catch (IOException broken) {
            throw new UncheckedIOException(broken);
        }
    }

    private static Path repoRoot() {
        Path dir = Paths.get("").toAbsolutePath();
        while (dir != null) {
            if (Files.exists(dir.resolve("backend/Nexora_App"))) {
                return dir;
            }
            dir = dir.getParent();
        }
        throw new IllegalStateException("找不到仓库根目录（从 " + Paths.get("").toAbsolutePath() + " 向上）");
    }
}
