package com.nexora.testcase;

import com.nexora.testcase.domain.repository.TestCaseSequencePort;
import com.nexora.testcase.domain.service.TestCaseCodePolicy;
import com.nexora.testcase.domain.service.TestCaseLinkPolicy;
import com.nexora.testcase.domain.service.TestCaseStatusPolicy;
import com.nexora.testcase.domain.service.TestCaseVersionPolicy;
import com.nexora.testcase.domain.service.TestSuiteHierarchyPolicy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Nexora_TestCase 模块装配。
 *
 * <p><strong>显式指定 bean 名</strong>：每个模块都有一个 {@code ModuleConfiguration}
 * 放在模块根包，默认 bean 名都是 {@code moduleConfiguration}，在同一应用上下文里会抛
 * {@code ConflictingBeanDefinitionException} 导致启动失败（M02–M08 接入时都踩过）。
 * 因此这里显式写成 {@code testCaseModuleConfiguration}，不依赖默认命名。
 *
 * <p><strong>为什么把无状态的领域服务也登记为 bean</strong>：本模块登记在册的四个服务
 * 承载的都是「同一条规则只能有一处实现」的判定——状态流转表、套件层级约束、
 * 版本触发边界、关联同项目校验。各自 {@code new} 一份<strong>不会报错</strong>，
 * 只会让「线上跑的是哪一份」变成一个无法回答的问题；
 * 而它们出错的后果（放过一次非法流转、漏一次跨项目拦截）都是静默的。
 * 收成 bean 之后，「有没有第二份实现」是一个可以用 grep 回答的问题。
 *
 * <p>⚠️ <strong>{@code TestCaseCodePolicy} 的 {@code @Bean} 与
 * {@code TestCaseSequencePortImpl} 同轮交付</strong>（本轮的持久化层）——
 * 理由是一条已踩过的坑（M08 的 {@code ModuleConfiguration} 类注释逐字记录）：
 * <strong>「先声明 {@code @Bean}、后写实现」会让应用上下文因为找不到
 * {@link com.nexora.testcase.domain.repository.TestCaseSequencePort} 的实例而
 * 启动失败，连带所有 {@code @SpringBootTest} 一起挂掉</strong>。
 * 因此两者必须在<strong>同一次交付</strong>里落地——本轮已满足。
 *
 * <p><strong>为什么本类不注入任何跨模块 Facade</strong>：M09 的可见性走 M06 的
 * {@code ProjectVisibilityFacade}、关联校验走 M07 / M08 的 Facade、
 * 姓名解析走 M02、字典走 M04——但这些都发生在<strong>应用层</strong>
 * （命令服务 / 查询服务 / {@code TestCaseAccessGuard}），而本轮<strong>只交付
 * api + infrastructure</strong>。领域层刻意保持「无 IO、可纯单测」：
 * 需要跨模块数据的地方，由调用方把快照作为参数传进来
 * （例如 {@code TestSuiteHierarchyPolicy} 只接收算好的深度与同名标志，不自己去查 M06）。
 *
 * <p>{@code proxyBeanMethods = false}：本类不调用自身的 {@code @Bean} 方法，
 * 关掉 CGLIB 代理可以少一层间接。
 */
@Configuration(value = "testCaseModuleConfiguration", proxyBeanMethods = false)
public class ModuleConfiguration {

    /**
     * 用例编码生成策略（编码由后端生成，格式 {@code TC000042}）。
     *
     * <p>它注入 {@link TestCaseSequencePort}，该端口的实现是
     * {@code adapter.output.persistence.TestCaseSequencePortImpl}。
     *
     * <p><strong>本轮才登记它</strong>：端口实现与 {@code @Bean} 必须
     * <strong>同一次交付</strong>——M08 曾「先声明 {@code @Bean}、后写实现」，
     * 让应用上下文因为找不到端口而<strong>启动失败</strong>，
     * 连带所有 {@code @SpringBootTest} 一起挂掉。类注释的说明在本次落地。
     *
     * <p><strong>它不做唯一性保证</strong>：唯一性由库层 {@code uk_test_case_code}
     * 与序列表的原子自增（{@code INSERT ... ON CONFLICT DO UPDATE ... RETURNING}）
     * 共同保证；本类只负责把序号格式化成编码
     * （格式化规则<strong>只在 {@code TestCaseCode.of} 一处</strong>）。
     *
     * @param sequencePort 序号分配端口
     * @return 编码生成策略
     */
    @Bean
    public TestCaseCodePolicy testCaseCodePolicy(TestCaseSequencePort sequencePort) {
        return new TestCaseCodePolicy(sequencePort);
    }

    /**
     * 用例状态策略（4 态状态机，6 条合法流转 / 10 条非法组合的唯一实现）。
     *
     * <p><strong>这是本模块最不能有第二份实现的规则</strong>：流转表错一条，
     * 就会放过一次非法流转（例如从 {@code DRAFT} 直接 {@code ARCHIVED}），
     * 而它的表现只是「某个不该能做的操作成功了」——不会报错，也不会有人报障。
     *
     * <p><strong>它与聚合内部的静态实例不冲突</strong>：{@code TestCase} 持有一个
     * {@code private static final TestCaseStatusPolicy}（聚合需要在改状态之前校验，
     * 见 {@code 02-domain-model.md} §3.4 的「先校验状态，再产生副作用」），
     * 而本 bean 供应用层使用（生成详情页的 {@code allowedActions}、做前置校验）。
     * 两者是同一个<strong>无状态</strong>类的两个实例——没有字段，
     * 因此不存在状态漂移。
     *
     * @return 状态策略
     */
    @Bean
    public TestCaseStatusPolicy testCaseStatusPolicy() {
        return new TestCaseStatusPolicy();
    }

    /**
     * 套件层级策略（环检测 / 树深 / 跨项目 / 跨测试项目 / 同级同名的唯一实现）。
     *
     * <p><strong>当前用编译期默认值构造</strong>：{@code maxDepth = 3}，与
     * {@code V900} 的 {@code ck_test_suite_depth_range}
     * （{@code depth BETWEEN 0 AND 3}）一致。
     *
     * <p><strong>为什么现在可以不读配置</strong>：{@code maxDepth} 不是
     * 「一个可以调大的参数」——库层 CHECK 把它钉在 3
     * （{@code 03-database-design.md} §9 明确写了「改大它需要同时改库层 CHECK，
     * 属结构性变更」）。因此 3 是目前唯一合法值，用默认值构造与读配置得到的值相同。
     *
     * <p><strong>待办（应用层那一轮）</strong>：改为从 M04 的
     * {@code SystemConfigFacade} 读取 {@code nexora.testcase.suite.max-depth}
     * （含租户级覆盖），并让读取结果与库层 CHECK 做一致性校验——
     * 配置写大而库层不认时，失败会发生在插入时（一个数据库异常），
     * 而不是在移动前的校验里（一个 400），排查成本完全不同。
     *
     * @return 层级策略
     */
    @Bean
    public TestSuiteHierarchyPolicy testSuiteHierarchyPolicy() {
        // ⚠️ 两个上限的**归属不同**，不要一起改：
        //    - `maxDepth = 3`：库层 CHECK 钉死（见上），由策略持有，读配置必须先改库层。
        //    - 子树规模上限（用例 45）：**纯应用层参数**，库层无约束 ⇒
        //      **不在策略里**，由 `TestSuiteCommandService` 每次按租户读
        //      `TestCaseSettings.suiteMaxSubtreeSize` 后**传参**
        //      （策略是单例、不知道租户，持有它就会让租户级覆盖失效）。
        return new TestSuiteHierarchyPolicy();
    }

    /**
     * 用例版本策略（D4b「什么算关键变更」的唯一实现）。
     *
     * <p><strong>它是本模块最有价值的纯函数</strong>
     * （{@code 02-domain-model.md} §10）：「什么算关键变更」是最容易写错、
     * 也最难在集成测试里覆盖的规则（要构造「改标题」「改步骤」两组场景）。
     * 做成无状态 bean 之后可以用参数化单测穷尽。
     *
     * <p><strong>它<u>不</u>决定版本号</strong>：只回答「要不要记版本 + 一句摘要」。
     * 版本号由 {@code TestCase.advanceVersionNo} 产生——
     * 两个职责分开，是为了让「版本号是否连续」与「哪些变更触发版本」
     * 各自只有一处实现。
     *
     * @return 版本策略
     */
    @Bean
    public TestCaseVersionPolicy testCaseVersionPolicy() {
        return new TestCaseVersionPolicy();
    }

    /**
     * 关联策略（用例与需求 / 任务的<strong>同项目</strong>校验的唯一实现）。
     *
     * <p>⚠️ <strong>它只做「同项目」这一件事</strong>，另一半「目标可写」
     * 由 {@code infrastructure} 的 {@code RequirementFacadeAdapter} /
     * {@code TaskFacadeAdapter} 调 M07 / M08 的 Facade 完成。
     * <strong>两者刻意不合并</strong>：{@code isRequirementWritable}
     * 完全不看项目，合并后用户会看到「目标不可写」而真实原因是「跨项目」
     * （{@code 01-module-design.md} §4.5 的 O-41 形态）。
     *
     * @return 关联策略
     */
    @Bean
    public TestCaseLinkPolicy testCaseLinkPolicy() {
        return new TestCaseLinkPolicy();
    }
}
