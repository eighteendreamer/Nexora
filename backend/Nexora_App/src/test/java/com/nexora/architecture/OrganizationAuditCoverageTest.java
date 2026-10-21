package com.nexora.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@code O-38} 的守门人：<b>M02 的每个写用例都必须写审计</b>。
 *
 * <h2>⚠️⚠️ 为什么需要这个守卫</h2>
 * <p>{@code O-38} 的形态是「功能都在，但没人调用」—— 契约要求「写接口全部审计」，
 * 而 M02 原先只有 **7 处** {@code CommandSupport.audit}，员工 / 岗位 / 团队 / 邀请的
 * 写操作**一条审计都没有**。这类缺失<b>不报错、没有现象</b>，
 * 只有在「事后要追溯某个操作」时才会发现，而那时已经晚了。
 *
 * <p>逐个补上只能解决今天；下一个新增的写方法照样会漏。所以这里钉一条
 * <b>结构约束</b>：{@code application} 包里所有 {@code *CommandService} 的
 * <b>写事务方法</b>（裸 {@code @Transactional}）方法体内必须出现
 * {@code CommandSupport.audit(}。
 *
 * <h2>⚠️ 判据为什么是「裸 @Transactional」</h2>
 * <p>查询服务用的是<b>类级</b> {@code @Transactional(readOnly = true)} ——
 * 读操作不需要审计（审计写多了会让审计表被查询淹没，真正的高危动作反而查不出来）。
 * 本守卫只认<b>方法级、且不带 {@code readOnly}</b> 的 {@code @Transactional}，
 * 与「写用例」一一对应。
 *
 * <h2>⚠️ 为什么扫源码而不是反射</h2>
 * <p>反射能拿到注解，但拿不到「方法体里有没有调用审计」——
 * 而「有 {@code @Transactional} 但没写审计」正是要抓的缺陷。
 */
@DisplayName("O-38：M02 写用例必须写审计")
class OrganizationAuditCoverageTest {

    /** 被扫描的包（M02 的应用层）。 */
    private static final String APP_DIR =
            "backend/modules/Nexora_Organization/src/main/java/com/nexora/organization/application";

    /** 写方法的分界：方法级、不带 {@code readOnly} 的 {@code @Transactional} 紧跟 {@code public}。 */
    private static final Pattern WRITE_METHOD =
            Pattern.compile("\\n    @Transactional\\n    public ");

    /**
     * 从「{@code public } 之后」的片段里取方法名（仅用于报错信息）。
     *
     * <p>⚠️ 片段里已经<b>没有</b> {@code public} 这个词 —— 第一版按 {@code public\s+...} 匹配，
     * 永远匹配不到，报错就退化成 {@code #unknown()}。
     */
    private static final Pattern METHOD_NAME =
            Pattern.compile("^\\s*[\\w<>\\[\\],\\s]*?\\b(\\w+)\\s*\\(");

    /** 审计调用。 */
    private static final String AUDIT_CALL = "CommandSupport.audit(";

    /** 审计动作名（字符串字面量，形如 {@code organization.employee.create}）。 */
    private static final Pattern ACTION_LITERAL =
            Pattern.compile("\"(organization\\.[a-z.-]+)\"");

    @Test
    @DisplayName("扫描范围非空：真的读到了 5 个命令服务")
    void 扫描范围非空() {
        List<Path> files = commandServiceFiles();
        assertThat(files)
                .as("⚠️ 路径写错时「零个文件、零个方法」会让本守卫静默通过 —— 这是守卫自身的守卫")
                .hasSizeGreaterThanOrEqualTo(5);
    }

    @Test
    @DisplayName("每个写方法体内都有 CommandSupport.audit")
    void 每个写方法都有审计() {
        List<String> missing = new ArrayList<>();
        int writeMethods = 0;
        for (Path file : commandServiceFiles()) {
            String source = read(file);
            List<int[]> starts = new ArrayList<>();
            Matcher matcher = WRITE_METHOD.matcher(source);
            while (matcher.find()) {
                starts.add(new int[] {matcher.start(), matcher.end()});
            }
            for (int i = 0; i < starts.size(); i++) {
                int bodyStart = starts.get(i)[1];
                int bodyEnd = i + 1 < starts.size() ? starts.get(i + 1)[0] : source.length();
                String body = source.substring(bodyStart, bodyEnd);
                writeMethods++;
                if (!body.contains(AUDIT_CALL)) {
                    missing.add(file.getFileName() + "#" + methodName(source, bodyStart) + "()");
                }
            }
        }
        assertThat(writeMethods)
                .as("⚠️ 一个写方法都没扫到 → 正则失效，本守卫会变成假绿")
                .isGreaterThanOrEqualTo(20);
        assertThat(missing)
                .as("⚠️ 契约要求「写接口全部审计」（O-38）：漏审计不报错、没有现象，事后无法追溯")
                .isEmpty();
    }

    @Test
    @DisplayName("审计动作名唯一：两个不同操作不能用同一个 action")
    void 审计动作名不重复() {
        List<String> all = new ArrayList<>();
        for (Path file : commandServiceFiles()) {
            Matcher matcher = ACTION_LITERAL.matcher(read(file));
            while (matcher.find()) {
                all.add(matcher.group(1));
            }
        }
        assertThat(all)
                .as("⚠️ 动作名重复会让审计检索把两个操作混成一个（'改了哪个' 从此无法回答）")
                .doesNotHaveDuplicates();
        Set<String> distinct = new LinkedHashSet<>(all);
        assertThat(distinct)
                .as("⚠️ 动作名数量应与审计调用点数量一致（有调用点用了非 organization. 前缀？）")
                .hasSizeGreaterThanOrEqualTo(20);
    }

    // ------------------------------------------------------------ 内部

    private static List<Path> commandServiceFiles() {
        Path dir = repoRoot().resolve(APP_DIR);
        try (Stream<Path> stream = Files.list(dir)) {
            return stream
                    .filter(path -> path.getFileName().toString().endsWith("CommandService.java"))
                    .sorted()
                    .toList();
        } catch (IOException broken) {
            throw new UncheckedIOException(broken);
        }
    }

    /**
     * 取方法名用于报错信息。
     *
     * <p>⚠️ {@code bodyStart} 是 {@code "    public "} 之后的位置，方法名在它<b>后面</b> ——
     * 第一版从后往前找，结果报出 {@code #unknown()}，红是红了但没法据此定位。
     *
     * @param source    归一化后的源码
     * @param bodyStart {@code public } 之后的下标
     * @return 方法名（取不到时 {@code unknown}）
     */
    private static String methodName(String source, int bodyStart) {
        Matcher matcher = METHOD_NAME.matcher(
                source.substring(bodyStart, Math.min(source.length(), bodyStart + 300)));
        return matcher.find() ? matcher.group(1) : "unknown";
    }

    private static String read(Path file) {
        try {
            // ⚠️ 必须统一换行：本仓库的源文件是 CRLF，而下面的正则按 `\n` 分界 ——
            //    不归一就会「一个方法都扫不到」，守卫以「0 个方法」静默通过（第一次写就踩了）。
            //    所以本类的 `扫描范围非空` 与 `写方法数 ≥ 20` 两条断言是**守卫自己的守卫**。
            return Files.readString(file, StandardCharsets.UTF_8).replace("\r\n", "\n");
        } catch (IOException broken) {
            throw new UncheckedIOException(broken);
        }
    }

    private static Path repoRoot() {
        Path dir = Paths.get("").toAbsolutePath();
        while (dir != null) {
            if (Files.exists(dir.resolve(APP_DIR))) {
                return dir;
            }
            dir = dir.getParent();
        }
        throw new IllegalStateException("找不到仓库根目录（从 " + Paths.get("").toAbsolutePath() + " 向上）");
    }
}
