package com.nexora.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * <b>「领域事件必须有发布方」</b>的全局守卫（`MEMORY.md` 4.13 / `ROADMAP` §5.2 自检第 3 条）。
 *
 * <h2>⚠️⚠️ 为什么需要它（这是本次实测出来的形态）</h2>
 * <p>实测（2026-10-25）：全仓 **121 个领域事件类**里，有 <b>2 个既无发布方、也无订阅方</b> ——
 * {@code HighRiskOperationRecordedEvent} 与 {@code AuditArchiveCompletedEvent}。
 * 而它们的 {@code 06-event-contract.md} **写明了触发条件、载荷与订阅方**（M20 通知 / M12 监控 / M13），
 * 类 javadoc 也写着「供通知模块做实时告警」—— <b>事件定义了、契约定义了用途，却从来没人发过</b>。
 *
 * <p>同一模块里 {@code AuditWriteFailedEvent} 是反例：它<b>真的在</b>
 * {@code AuditCommandService} 里发布。⇒ 说明「定义了就要发布」是本项目的既定做法，
 * 那两个只是<b>漏了</b>。
 *
 * <h2>⚠️ 为什么「零订阅方」不够、必须查「零发布方」</h2>
 * <p>项目已有 O-60（{@code OrganizationDisabledEvent} 零订阅方）这类登记。
 * 但<b>没有发布方时，订阅方也无从存在</b> —— 先查发布方，才是这类问题的<b>上游</b>。
 * ⚠️ 而且「零调用方的方法/事件要么接线、要么删掉」是 {@code ROADMAP} §5.2 的自检项，
 * 此前**只有人工核对**（`Nexora_Log/09-test-plan.md` 第 761 行就是「逐条」人工核）。
 *
 * <h2>⚠️ 判据：引用面里有没有「本模块之外」或「非事件定义本身」的文件</h2>
 * <p>「被引用」不足以说明「被发布」（可能只被 {@code @ApplicationModuleListener} 订阅）。
 * 因此本守卫按<b>两种引用</b>分别判：
 * <ul>
 *   <li><b>发布</b>：出现 {@code new XxxEvent(} 或 {@code XxxEvent.of(}；</li>
 *   <li><b>订阅</b>：出现 {@code XxxEvent} 且在同文件里有 {@code @ApplicationModuleListener}
 *       或 {@code @EventListener} / {@code @TransactionalEventListener}。</li>
 * </ul>
 * ⚠️ 两者<b>都缺</b>才是「完全没接线」（只缺订阅方是 O-60 那类，已在别处登记，不在本守卫范围）。
 *
 * <h2>⚠️ 它不判「订阅方对不对」</h2>
 * <p>契约要求「订阅方必须真实存在」是另一件事（`MEMORY.md` 4.1「预期订阅方表是建议」）。
 * 本守卫只回答「<b>这个事件有没有人发过</b>」。
 */
@Tag("architecture")
class DomainEventPublicationGuardTest {

    /**
     * **有意不发布**的领域事件（逐条带理由）。
     *
     * ⚠️ 只收「**已核实**：契约/设计明确它不需要发布方」的情况。
     * 任何「漏了但想蒙过去」的事件**不许**进这张表 —— 那等于关掉守卫。
     */
    private static final Map<String, String> INTENTIONALLY_UNPUBLISHED = Map.of(
            "ServerCredentialRotatedEvent",
            "契约 §3.1 第 4 项自己写着「**无预期订阅方**（安全事件，供 M05 检索）」，"
                    + "而 M05 `01-module-design.md` §4.4 的规则是「**一个业务动作只允许一条审计落库路径，"
                    + "默认是端口**」—— 凭据轮换**已走 `writeSupport.audit(...)` 端口**（`server.credential.rotate`），"
                    + "所以它不需要事件通道。⚠️ 该事件仍**刻意保留**：它有专门的载荷禁令守卫"
                    + "（`EventPackageGuardTest.凭据事件不含凭据材料`，7 个字段恰好）。"
                    + "⚠️ **两处口径矛盾**：M10 声明「供 M05 检索」，而 M05 声明「不订阅」——"
                    + "已登记待统一，见 PROGRESS §四十五");

    /** 领域事件类：`domain/event/` 下名字以 `Event` 结尾的 record/class。 */
    private static final Pattern EVENT_DECL =
            Pattern.compile("(?:public\\s+)?(?:record|class)\\s+(\\w+Event)\\b");

    /** 发布形态：构造或静态工厂。 */
    private static String publishPattern(String event) {
        return "(new\\s+" + event + "\\s*\\()|(" + event + "\\.of\\s*\\()";
    }

    /** 订阅注解。 */
    private static final Pattern LISTENER_ANNOTATION = Pattern.compile(
            "@(ApplicationModuleListener|EventListener|TransactionalEventListener)\\b");

    @Test
    @DisplayName("⚠️ 每个领域事件都必须有发布方（事件定义了却没人发 = 契约承诺落空）")
    void 每个领域事件都有发布方() throws IOException {
        Path root = findRepoRoot();
        List<Path> sources = javaSources(root);

        // ① 收集全部领域事件类（FQN 简名 → 定义文件）
        Map<String, Path> events = new LinkedHashMap<>();
        for (Path source : sources) {
            String path = source.toString().replace('\\', '/');
            if (!path.contains("/domain/event/")) {
                continue;
            }
            String text = read(source);
            Matcher matcher = EVENT_DECL.matcher(text);
            while (matcher.find()) {
                events.put(matcher.group(1), source);
            }
        }
        // ⚠️ 防假绿：解析不到事件时「没有问题」恒真
        assertThat(events.size())
                .as("一个领域事件类都没解析到 —— 路径或正则写错了，下面那条是空匹配")
                .isGreaterThan(50);

        // ② 逐事件找「发布方」（排除它自己的定义文件）
        List<String> unpublished = new ArrayList<>();
        for (Map.Entry<String, Path> entry : events.entrySet()) {
            String name = entry.getKey();
            Pattern publish = Pattern.compile(publishPattern(name));
            boolean published = false;
            for (Path source : sources) {
                if (source.equals(entry.getValue())) {
                    continue;
                }
                if (publish.matcher(read(source)).find()) {
                    published = true;
                    break;
                }
            }
            if (!published && !INTENTIONALLY_UNPUBLISHED.containsKey(name)) {
                unpublished.add(name + "  ← " + eventContractOf(root, entry.getValue()));
            }
        }

        assertThat(unpublished)
                .as("⚠️ 以下领域事件**没有任何发布方** —— 事件类与契约都定义了它，"
                        + "但代码里从来没人发过（`MEMORY.md` 4.13：事件的价值取决于订阅方，"
                        + "而没有发布方时订阅方也无从存在）。\n"
                        + "要么在触发点接线，要么按 `ROADMAP` §5.2 自检第 3 条删掉：")
                .isEmpty();
    }

    @Test
    @DisplayName("⚠️ 反向：已被接线的事件仍在（防守卫因解析失效而静默变绿）")
    void 已知已接线事件仍在发布() throws IOException {
        Path root = findRepoRoot();
        // 这两个是本次实测「曾经零发布」、现已接线的；若它们又变回零发布，上面那条会红，
        // 但若**解析逻辑坏了**（匹配不到任何发布），上面那条也会「全绿」⇒ 用这条钉住解析有效。
        String command = read(find(root, "AuditCommandService.java"));
        String archive = read(find(root, "AuditArchiveService.java"));

        assertThat(command)
                .as("HighRiskOperationRecordedEvent 的发布点不见了 —— 或者守卫的「发布」判据失效了")
                .contains("new HighRiskOperationRecordedEvent(");
        assertThat(archive)
                .as("AuditArchiveCompletedEvent 的发布点不见了 —— 或者守卫的「发布」判据失效了")
                .contains("new AuditArchiveCompletedEvent(");
    }

    @Test
    @DisplayName("⚠️ 「有意不发布」登记表不许失效（已接线的事件要从表里删掉）")
    void 登记表无失效条目() throws IOException {
        Path root = findRepoRoot();
        List<Path> sources = javaSources(root);

        List<String> stale = new ArrayList<>();
        for (Map.Entry<String, String> entry : INTENTIONALLY_UNPUBLISHED.entrySet()) {
            Pattern publish = Pattern.compile(publishPattern(entry.getKey()));
            // 若某处已经开始发布它，就说明登记表过期了。
            // ⚠️ **必须排除事件类自己的定义文件** —— 它的静态工厂 `of(...)` 形如发布调用，
            //    被算进来会让这条断言**恒红**（2026-10-25 实测踩到的那次）。
            boolean nowPublished = sources.stream().anyMatch(source -> {
                if (source.getFileName().toString().equals(entry.getKey() + ".java")) {
                    return false;
                }
                try {
                    return publish.matcher(read(source)).find();
                } catch (IOException ex) {
                    return false;
                }
            });
            if (nowPublished) {
                stale.add(entry.getKey());
            }
        }
        assertThat(stale)
                .as("以下事件已在别处接线，请从 INTENTIONALLY_UNPUBLISHED 删掉：")
                .isEmpty();
    }

    /** 事件对应的契约文件（用于报错时给人指路）。 */
    private static String eventContractOf(Path repoRoot, Path eventFile) {
        String path = eventFile.toString().replace('\\', '/');
        int index = path.indexOf("/modules/");
        if (index < 0) {
            return eventFile.getFileName().toString();
        }
        String module = path.substring(index + "/modules/".length()).split("/")[0];
        return "docs/modules/" + module + "/06-event-contract.md";
    }

    private static List<Path> javaSources(Path root) throws IOException {
        Set<Path> result = new LinkedHashSet<>();
        for (String scope : List.of("backend/modules", "backend/plugins", "backend/Nexora_App")) {
            Path base = root.resolve(scope);
            if (!Files.isDirectory(base)) {
                continue;
            }
            try (Stream<Path> stream = Files.walk(base)) {
                stream.filter(path -> path.toString().endsWith(".java"))
                        .filter(path -> !path.toString().replace('\\', '/').contains("/target/"))
                        .forEach(result::add);
            }
        }
        return new ArrayList<>(result);
    }

    private static Path find(Path root, String fileName) throws IOException {
        try (Stream<Path> stream = Files.walk(root.resolve("backend/modules"))) {
            return stream.filter(path -> path.getFileName().toString().equals(fileName))
                    .filter(path -> !path.toString().replace('\\', '/').contains("/target/"))
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("找不到 " + fileName));
        }
    }

    private static Path findRepoRoot() {
        Path dir = Path.of("").toAbsolutePath();
        for (int depth = 0; depth < 8 && dir != null; depth++) {
            if (Files.isDirectory(dir.resolve("backend"))
                    && Files.isDirectory(dir.resolve("frontend"))) {
                return dir;
            }
            dir = dir.getParent();
        }
        throw new IllegalStateException("找不到仓库根（同时含 backend/ 与 frontend/）");
    }

    private static String read(Path path) throws IOException {
        return String.join("\n", Files.readAllLines(path, StandardCharsets.UTF_8));
    }
}