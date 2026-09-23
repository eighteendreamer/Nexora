package com.nexora.task;

import com.nexora.task.domain.repository.TaskCodeGenerator;
import com.nexora.task.domain.service.TaskAccessPolicy;
import com.nexora.task.domain.service.TaskCodePolicy;
import com.nexora.task.domain.service.TaskHierarchyPolicy;
import com.nexora.task.domain.service.TaskLinkPolicy;
import com.nexora.task.domain.service.TaskStatusPolicy;
import com.nexora.task.domain.service.TaskVerificationPolicy;
import com.nexora.task.domain.service.TaskWorkLogPolicy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Nexora_Task 模块装配。
 *
 * <p><strong>显式指定 bean 名</strong>：每个模块都有一个 {@code ModuleConfiguration}
 * 放在模块根包，默认 bean 名都是 {@code moduleConfiguration}，在同一应用上下文里会抛
 * {@code ConflictingBeanDefinitionException} 导致启动失败（M02–M07 接入时都踩过）。
 * 因此这里显式写成 {@code taskModuleConfiguration}，不依赖默认命名。
 *
 * <p><strong>为什么把无状态的领域服务也登记为 bean</strong>：本模块登记在册的七个服务
 * 承载的都是「同一条规则只能有一处实现」的判定——状态流转表、层级约束、
 * 四眼原则、工时上下限、关联上限、项目角色门槛、编码格式。各自 {@code new} 一份
 * <strong>不会报错</strong>，只会让「线上跑的是哪一份」变成一个无法回答的问题；
 * 而它们出错的后果（放过一次非法流转、漏一次四眼校验）都是静默的。
 * 收成 bean 之后，「有没有第二份实现」是一个可以用 grep 回答的问题。
 *
 * <p><strong>{@code TaskCodePolicy} 的装配与实现同轮交付</strong>：它依赖
 * {@link TaskCodeGenerator}，而该端口的实现是
 * {@code adapter.output.persistence} 里的 {@code TaskCodeGeneratorImpl}。
 * M07 上曾出现「先声明 {@code @Bean}、后写实现」让应用上下文因为找不到端口而
 * <strong>启动失败</strong>、连带所有 {@code @SpringBootTest} 一起挂掉的记录，
 * 因此本轮把实现与装配放在同一次交付里。
 *
 * <p><strong>为什么本类不注入任何跨模块 Facade</strong>：M08 的可见性走 M06 的
 * {@code ProjectVisibilityFacade}、员工在职校验走 M02、字典走 M04——但这些都发生在
 * <strong>应用层</strong>（命令服务 / 查询服务），而本轮<strong>只交付基础层</strong>。
 * 领域层刻意保持「无 IO、可纯单测」：需要跨模块数据的地方，由调用方把快照作为参数传进来
 * （例如 {@code TaskVerificationPolicy} 只接收两个员工标识，不自己去查 M02）。
 * 因此本类<strong>不引入</strong> {@code Nexora_Project} / {@code Nexora_Organization} /
 * {@code Nexora_System} 的编译期依赖——基础层没有任何跨模块 import。
 *
 * <p>{@code proxyBeanMethods = false}：本类不调用自身的 {@code @Bean} 方法，
 * 关掉 CGLIB 代理可以少一层间接。
 */
@Configuration(value = "taskModuleConfiguration", proxyBeanMethods = false)
public class ModuleConfiguration {

    /**
     * 任务编码生成策略（编码由后端生成，格式 {@code TASK000042}）。
     *
     * <p>它注入 {@link TaskCodeGenerator}，该端口的实现是
     * {@code adapter.output.persistence.TaskCodeGeneratorImpl}。
     *
     * <p><strong>它不做唯一性保证</strong>：唯一性由库层 {@code uk_task_code} 与
     * 序列表的原子自增（{@code INSERT ... ON CONFLICT DO UPDATE ... RETURNING}）
     * 共同保证；本类只负责把序号格式化成编码。
     *
     * @param codeGenerator 序号分配端口
     * @return 编码生成策略
     */
    @Bean
    public TaskCodePolicy taskCodePolicy(TaskCodeGenerator codeGenerator) {
        return new TaskCodePolicy(codeGenerator);
    }

    /**
     * 任务状态策略（7 态状态机，11 条合法流转的唯一实现）。
     *
     * <p><strong>这是本模块最不能有第二份实现的规则</strong>：流转表错一条，
     * 就会放过一次非法流转（例如从 {@code TODO} 直接 {@code DONE}），
     * 而它的表现只是「某个不该能做的操作成功了」——不会报错，也不会有人报障。
     *
     * <p><strong>它与聚合内部的静态实例不冲突</strong>：{@code Task} 持有一个
     * {@code private static final TaskStatusPolicy}（聚合需要在构造新实例之前校验状态，
     * 见 {@code 02-domain-model.md} §3.4 的「先校验状态，再产生副作用」），
     * 而本 bean 供应用层使用（生成详情页的 {@code allowedActions}、做前置校验）。
     * 两者是同一个<strong>无状态</strong>类的两个实例——没有字段，
     * 因此不存在状态漂移。
     *
     * @return 状态策略
     */
    @Bean
    public TaskStatusPolicy taskStatusPolicy() {
        return new TaskStatusPolicy();
    }

    /**
     * 任务层级策略（环检测 / 树深 / 跨项目 / 子树最深层）。
     *
     * <p><strong>当前用编译期默认值构造</strong>：{@code maxDepth = 2}，与
     * {@code V800} 的 {@code ck_task_depth_range}（{@code depth BETWEEN 0 AND 2}）
     * 一致。
     *
     * <p><strong>为什么现在可以不读配置</strong>：{@code maxDepth} 不是「一个可以调大的
     * 参数」——库层 CHECK 把它钉在 2（{@code 03-database-design.md} §9 明确写了
     * 「改大它需要同时改库层 CHECK，属结构性变更」）。因此 2 是目前唯一合法值，
     * 用默认值构造与读配置得到的值相同。
     *
     * <p><strong>待办（应用层那一轮）</strong>：改为从 M04 的 {@code SystemConfigFacade}
     * 读取 {@code nexora.task.tree.max-depth}（含租户级覆盖），并让读取结果与库层 CHECK
     * 做一致性校验——配置写大而库层不认时，失败会发生在插入时（一个数据库异常），
     * 而不是在移动前的校验里（一个 409），排查成本完全不同。
     *
     * @return 层级策略
     */
    @Bean
    public TaskHierarchyPolicy taskHierarchyPolicy() {
        return new TaskHierarchyPolicy();
    }

    /**
     * 任务确认修复策略（四眼原则的唯一实现）。
     *
     * <p>四眼原则是内控规则：{@code verifiedBy ≠ assignee}。它<strong>不豁免</strong>
     * 治理者（{@code 02-domain-model.md} §3.5）。默认开启「必须由不同的人确认」，
     * 关闭它需要显式构造 {@code new TaskVerificationPolicy(false)}——
     * 而本类刻意不读配置来关闭它：内控规则的开关不应是一个可被运维改动的值。
     *
     * @return 确认修复策略
     */
    @Bean
    public TaskVerificationPolicy taskVerificationPolicy() {
        return new TaskVerificationPolicy();
    }

    /**
     * 工时策略（单条 {@code (0, 24]}、日期不晚于今天、登记人须为在职员工）。
     *
     * <p><strong>{@code today} 由调用方传入</strong>，本策略保持纯函数——
     * 不读时钟、不查库，因此可以纯单测，且「今天」在整条命令路径上只有一个来源。
     *
     * @return 工时策略
     */
    @Bean
    public TaskWorkLogPolicy taskWorkLogPolicy() {
        return new TaskWorkLogPolicy();
    }

    /**
     * 关联策略（关联需求 / 标签的上限与同项目校验）。
     *
     * <p>默认上限：关联需求 20 条、标签 10 条（{@code 02-domain-model.md} §9 的
     * 默认值）。与 {@code TaskHierarchyPolicy} 同一取舍——上限将来可从 M04 读，
     * 但库层没有对应的 CHECK 钉住它，因此<strong>上限是可以调的</strong>，
     * 只是本轮先固定。
     *
     * @return 关联策略
     */
    @Bean
    public TaskLinkPolicy taskLinkPolicy() {
        return new TaskLinkPolicy();
    }

    /**
     * 任务访问策略（「能不能以某角色操作」的唯一实现，含治理者规则）。
     *
     * <p>治理者规则继承自 M06：数据范围为 {@code ALL} 的调用方在项目内等同 {@code OWNER}。
     * 本类只回答「这个角色够不够」，不回答「他实际是什么角色」——
     * 后者来自 M06 的 {@code ProjectQueryFacade.projectRoleOf}，
     * 属于应用层的事。
     *
     * @return 访问策略
     */
    @Bean
    public TaskAccessPolicy taskAccessPolicy() {
        return new TaskAccessPolicy();
    }
}
