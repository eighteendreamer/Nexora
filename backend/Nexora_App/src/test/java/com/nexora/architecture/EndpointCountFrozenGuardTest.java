package com.nexora.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * <b>每个模块的 HTTP 端点条数都被冻结</b> —— 漏写整个控制器会红。
 *
 * <h2>⚠️⚠️ 为什么需要它（这是项目里真实存在的守卫缺口）</h2>
 * <p>项目已有 `EndpointPermissionCoverageTest`（断言「每条端点都有权限点」），
 * 但它的判据是<b>「扫描到的每条都要有注解」</b> ——
 * ⚠️ <b>把整个控制器删掉（0 条端点）它也是绿的</b>。
 * 这一点 M22 自己的守卫注释**逐字写明了**：
 * <blockquote>
 * 「2219：端点条数 == 15（<b>只断言「每条都有注解」时，漏写整个控制器仍绿</b>）」
 * </blockquote>
 * ⚠️ 实测（2026-10-25）：**只有 M22（和 M21）有「条数 == N」的冻结**，
 * 其余 20 个模块**都没有** ⇒ 「契约承诺 N 条、实现只做 M 条」这类缺口**不会被发现**。
 *
 * <h2>⚠️ 为什么覆盖到「整个模块」</h2>
 * <p>逐模块守卫（`AiArchitectureTest` 那样）只保护 <b>M22</b>。
 * 本守卫把 <b>全部 23 个模块</b>的端点条数**一次冻结**，
 * 且**基数已与既有守卫交叉印证**：合计 <b>512</b> 条 ——
 * 与「端点 512/512 有 `@Operation`」那个数**精确吻合**。
 *
 * <h2>⚠️ 数法（必须写明，否则数字不可信 — `MEMORY.md` 1.2）</h2>
 * <p>判据 = ArchUnit 导入该模块的类，数<b>带
 * {@code @GetMapping}/{@code @PostMapping}/{@code @PutMapping}/{@code @PatchMapping}/{@code @DeleteMapping}
 * 的方法</b>，排除测试类。
 * ⚠️ 与「按源码文本数 `@XxxMapping`」可能差一点（注释里提到的会被文本数法算进去）
 * —— 本守卫用 <b>ArchUnit 的字节码视角</b>，比文本更准。
 *
 * <h2>⚠️ 失败了怎么办（别把守卫改成「符合现状」）</h2>
 * <ul>
 *   <li><b>条数变少</b>：要么是端点被删了（确认是否有意），要么是<b>整个控制器漏写</b>
 *       —— 后者正是本守卫要抓的；</li>
 *   <li><b>条数变多</b>（实现期补端点）：把本表的数字**改成新的**，
 *       并在提交信息里说明「补了哪几条、为什么」。</li>
 * </ul>
 */
@Tag("architecture")
class EndpointCountFrozenGuardTest {

    /**
     * 各模块的端点条数（**冻结值**，2026-10-25 实测）。
     *
     * ⚠️ 合计 512 —— 与「端点 512/512 有 `@Operation`」交叉印证。
     * ⚠️ **改这里的数字必须说明理由**（见类注释「失败了怎么办」）。
     */
    private static final Map<String, Integer> FROZEN = new LinkedHashMap<>();

    static {
        FROZEN.put("com.nexora.ai", 15);
        FROZEN.put("com.nexora.artifact", 12);
        FROZEN.put("com.nexora.audit", 14);
        FROZEN.put("com.nexora.billing", 23);
        FROZEN.put("com.nexora.cicd", 25);
        FROZEN.put("com.nexora.database", 12);
        FROZEN.put("com.nexora.deployment", 18);
        FROZEN.put("com.nexora.iam", 28);
        FROZEN.put("com.nexora.log", 9);
        FROZEN.put("com.nexora.monitor", 17);
        FROZEN.put("com.nexora.notification", 16);
        FROZEN.put("com.nexora.organization", 41);
        FROZEN.put("com.nexora.plugin", 9);
        FROZEN.put("com.nexora.project", 39);
        FROZEN.put("com.nexora.report", 20);
        FROZEN.put("com.nexora.requirement", 32);
        FROZEN.put("com.nexora.resource", 17);
        FROZEN.put("com.nexora.server", 32);
        FROZEN.put("com.nexora.storage", 10);
        FROZEN.put("com.nexora.system", 34);
        FROZEN.put("com.nexora.task", 35);
        FROZEN.put("com.nexora.tenant", 21);
        FROZEN.put("com.nexora.testcase", 40);
    }

    @Test
    @DisplayName("⚠️ 每个模块的端点条数都被冻结（漏写整个控制器必须红）")
    void 端点条数冻结() {
        List<String> mismatches = new ArrayList<>();
        int total = 0;

        for (Map.Entry<String, Integer> entry : FROZEN.entrySet()) {
            List<JavaMethod> endpoints = endpoints(entry.getKey());
            total += endpoints.size();
            if (endpoints.size() != entry.getValue()) {
                mismatches.add(entry.getKey() + "：期望 " + entry.getValue()
                        + " 条，实际 " + endpoints.size() + " 条");
            }
        }

        assertThat(mismatches)
                .as("⚠️ 以下模块的端点数与冻结值不一致 —— 若是**整个控制器漏写**，"
                        + "`EndpointPermissionCoverageTest` 抓不到（0 条它也是绿的）；\n"
                        + "若是有意增减，请更新 `FROZEN` 并说明理由：\n      "
                        + String.join("\n      ", mismatches))
                .isEmpty();

        // ⚠️ 防假绿锚点：合计必须是 519（2026-12-06 新增 CurrentEmployeeController#me +1、TestRunController +5、MonitorAlertController#events +1）
        assertThat(total)
                .as("端点数合计不是 519 —— 扫描范围可能变了（少扫了模块？），"
                        + "此时上面那条「逐模块一致」不可信")
                .isEqualTo(519);
    }

    @Test
    @DisplayName("⚠️ 扫描有效：每个模块至少 1 条端点（防「导入了 0 个类 → 全部 0 条」）")
    void 每个模块都扫到端点() {
        for (String module : FROZEN.keySet()) {
            assertThat(endpoints(module))
                    .as(module + " 一条端点都没扫到 —— 包名写错或导入失效了")
                    .isNotEmpty();
        }
    }

    /** 5 个映射注解（照 `AiArchitectureTest` 的既有写法）。 */
    private static final List<Class<? extends java.lang.annotation.Annotation>> MAPPINGS = List.of(
            org.springframework.web.bind.annotation.GetMapping.class,
            org.springframework.web.bind.annotation.PostMapping.class,
            org.springframework.web.bind.annotation.PutMapping.class,
            org.springframework.web.bind.annotation.PatchMapping.class,
            org.springframework.web.bind.annotation.DeleteMapping.class);

    /**
     * 该模块里带 `@XxxMapping` 的方法（排除测试类）。
     *
     * <p>⚠️ **不按包名过滤**（`AiArchitectureTest` 用 `packageName == MODULE + ".adapter.input.web"`）：
     * 各模块的 web 包不统一（有的在 `adapter.input.web`、有的在 `infrastructure`），
     * 按包过滤会**漏模块**。⇒ 只按注解过滤，配合「合计 == 512」的锚点兜住范围。
     *
     * @param modulePackage 模块根包
     * @return 端点方法
     */
    private static List<JavaMethod> endpoints(String modulePackage) {
        JavaClasses classes = new ClassFileImporter()
                .withImportOption(new ImportOption.DoNotIncludeTests())
                .importPackages(modulePackage);
        return classes.stream()
                .flatMap(item -> item.getMethods().stream())
                .filter(method -> MAPPINGS.stream().anyMatch(method::isAnnotatedWith))
                .toList();
    }
}