package com.nexora.requirement;

import com.nexora.requirement.domain.repository.RequirementSequencePort;
import com.nexora.requirement.domain.service.RequirementAccessPolicy;
import com.nexora.requirement.domain.service.RequirementCodePolicy;
import com.nexora.requirement.domain.service.RequirementCustomFieldValidator;
import com.nexora.requirement.domain.service.RequirementHierarchyPolicy;
import com.nexora.requirement.domain.service.RequirementPriorityValidator;
import com.nexora.requirement.domain.service.RequirementReviewPolicy;
import com.nexora.requirement.domain.service.RequirementStatusPolicy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Nexora_Requirement 模块装配。
 *
 * <p><strong>显式指定 bean 名</strong>：每个模块都有一个 {@code ModuleConfiguration}
 * 放在模块根包，默认 bean 名都是 {@code moduleConfiguration}，在同一应用上下文里会抛
 * {@code ConflictingBeanDefinitionException} 导致启动失败（M02、M03、M04、M05、M06
 * 接入时都踩过）。因此这里显式写成 {@code requirementModuleConfiguration}，
 * 不依赖默认命名。
 *
 * <p><strong>为什么把无状态的领域服务也登记为 bean</strong>：本模块登记在册的
 * 六个服务承载的都是「同一条规则只能有一处实现」的判定——
 * 状态流转表、层级约束、四眼原则、项目角色门槛、优先级字典、自定义字段校验。
 * 各自 {@code new} 一份<strong>不会报错</strong>，只会让「线上跑的是哪一份」
 * 变成一个无法回答的问题；而它们出错的后果（放过一次非法流转、漏一次四眼校验）
 * 都是静默的。收成 bean 之后，「有没有第二份实现」是一个可以用 grep 回答的问题。
 *
 * <p><strong>{@code RequirementCodePolicy} 的装配是在持久化层落地之后才加上去的</strong>：
 * 它依赖 {@code RequirementSequencePort}，而该端口的实现
 * （{@code adapter.output.persistence} 里的 {@code RequirementSequenceRepositoryImpl}）
 * 与装配声明不在同一轮交付。先声明 {@code @Bean}、后写实现会让应用上下文因为找不到
 * {@code RequirementSequencePort} 而<strong>启动失败</strong>，从而让所有
 * {@code @SpringBootTest} 一起挂掉——因此本轮先落地实现，再补这条声明。
 * M06 的 {@code ModuleConfiguration} 上有同源记录。
 *
 * <p>{@code proxyBeanMethods = false}：本类不调用自身的 {@code @Bean} 方法，
 * 关掉 CGLIB 代理可以少一层间接。
 */
@Configuration(value = "requirementModuleConfiguration", proxyBeanMethods = false)
public class ModuleConfiguration {

    /**
     * 需求编码生成策略（决策 D22：编码由后端生成，格式 {@code REQ000042}）。
     *
     * <p><strong>它注入 {@code RequirementSequencePort}</strong>，该端口的实现是
     * {@code adapter.output.persistence} 里的 {@code RequirementSequenceRepositoryImpl}。
     * 本方法必须在实现落地之后才存在——否则应用上下文会因为找不到该端口而启动失败。
     *
     * <p><strong>为什么它必须登记为 bean</strong>：编码是<strong>租户内唯一</strong>的
     * （库层 {@code uk_requirement_code}），而「下一个序号」的来源只有一处实现。
     * 各自 {@code new} 一份不会报错，只会让「线上跑的是哪一份」无法回答——
     * 与其它五个领域服务的理由相同。
     *
     * <p><strong>注意它不做唯一性保证</strong>：唯一性由库层约束与序列表的原子自增
     * （{@code INSERT ... ON CONFLICT DO UPDATE ... RETURNING}，决策 D48）共同保证。
     * 本类只负责把序号格式化成编码。
     *
     * @param sequencePort 序号分配端口
     * @return 编码生成策略
     */
    @Bean
    public RequirementCodePolicy requirementCodePolicy(RequirementSequencePort sequencePort) {
        return new RequirementCodePolicy(sequencePort);
    }

    /**
     * 需求状态策略（8 态状态机，11 条合法流转的唯一实现）。
     *
     * <p><strong>这是本模块最不能有第二份实现的规则</strong>：流转表错一条，
     * 就会放过一次非法流转（例如从 {@code DRAFT} 直接 {@code APPROVE}），
     * 而它的表现只是「某个不该能做的操作成功了」——不会报错，也不会有人报障。
     *
     * <p><strong>它与聚合内部的静态实例不冲突</strong>：{@code Requirement}
     * 持有一个 {@code private static final RequirementStatusPolicy}
     * （聚合需要在<strong>构造新实例之前</strong>校验状态，见
     * {@code 02-domain-model.md} §3.3 的「先校验状态，再产生副作用」），
     * 而本 bean 供应用层使用（生成详情页的 {@code allowedActions}、
     * 做前置校验）。两者是同一个无状态类的两个实例，<strong>没有字段，
     * 因此不存在状态漂移</strong>——这与「有状态的仓储被 new 两份」是不同性质的问题。
     *
     * @return 状态策略
     */
    @Bean
    public RequirementStatusPolicy requirementStatusPolicy() {
        return new RequirementStatusPolicy();
    }

    /**
     * 需求层级策略（环检测 / 树深 / 跨项目 / 子数上限 / 子树最深层）。
     *
     * <p><strong>当前用编译期默认值构造</strong>：{@code maxDepth = 2}、
     * {@code maxChildren = 100}，与 {@code 03-database-design.md} §9 的
     * {@code requirement.tree.max-depth} 与 {@code requirement.children.max-count}
     * 默认值一致。
     *
     * <p><strong>为什么现在可以不读配置</strong>：{@code maxDepth} 不是「一个可以调大的
     * 参数」——库层 CHECK 把它钉在 {@code depth BETWEEN 0 AND 2}
     * （{@code 03-database-design.md} §9 明确写了「改大它需要同时改库层 CHECK，
     * 属结构性变更」）。因此 2 是目前<strong>唯一合法值</strong>，
     * 用默认值构造与读配置得到的值相同。
     *
     * <p><strong>待办（持久化 / 应用层那一轮）</strong>：改为从 M04 的
     * {@code SystemConfigFacade} 读取这两个键（含租户级覆盖），
     * 并让 {@code maxDepth} 的读取结果与库层 CHECK 做一致性校验——
     * 配置写大而库层不认时，失败会发生在<strong>插入时</strong>（一个数据库异常），
     * 而不是在移动前的校验里（一个 409），排查成本完全不同。
     *
     * @return 层级策略
     */
    @Bean
    public RequirementHierarchyPolicy requirementHierarchyPolicy() {
        return new RequirementHierarchyPolicy();
    }

    /**
     * 需求评审策略（四眼原则与治理者代批的唯一实现）。
     *
     * <p>四眼原则是内控规则，它的唯一例外（治理者代批）要求
     * 「创建者已离职 <strong>且</strong> 显式确认」（{@code 02-domain-model.md} §3.5）。
     * 两条判定的顺序与叠加方式只有一处实现，才谈得上「例外只有这一个」。
     *
     * @return 评审策略
     */
    @Bean
    public RequirementReviewPolicy requirementReviewPolicy() {
        return new RequirementReviewPolicy();
    }

    /**
     * 需求访问策略（「能不能以某角色操作」的唯一实现，含治理者规则）。
     *
     * <p>治理者规则继承自 M06（决策 D78）：数据范围为 {@code ALL} 的调用方
     * 在项目内等同 {@code OWNER}。本类只回答「这个角色够不够」，
     * 不回答「他实际是什么角色」——后者来自 M06 的
     * {@code ProjectQueryFacade.projectRoleOf} 与 {@code ProjectVisibilityFacade}。
     *
     * @return 访问策略
     */
    @Bean
    public RequirementAccessPolicy requirementAccessPolicy() {
        return new RequirementAccessPolicy();
    }

    /**
     * 需求优先级校验器（写入路径上对 M04 的 {@code PRIORITY} 字典做成员校验）。
     *
     * <p><strong>本类不注入任何 Facade</strong>：字典项由调用方传入
     * （{@code List<DictionaryItemSnapshot>}）。这样领域层不依赖 M04 的运行时，
     * 可以纯单测；而「拿字典」这一步留在应用层，M04 不可用时的降级
     * （{@code REQUIREMENT_DICTIONARY_UNAVAILABLE}）也留在那一层决定。
     *
     * @return 优先级校验器
     */
    @Bean
    public RequirementPriorityValidator requirementPriorityValidator() {
        return new RequirementPriorityValidator();
    }

    /**
     * 需求级自定义字段校验器。
     *
     * <p>它的校验规则（定义存在、启用、必填、类型、引用完整性、敏感值形态）
     * 来自 {@code 02-domain-model.md} §9.4，是写入口与「从模板创建」入口共用的
     * 同一份判定。{@code ENTITY_TYPE = "requirement"} 是决策 D42 的小写单数模块短名，
     * 与 M04 的字段定义表里的取值必须逐字一致。
     *
     * <p>与 {@code RequirementPriorityValidator} 同一取舍：三个引用校验端口
     * （user / department / project）是函数式接口，由应用层注入实现，
     * 领域层不持有 M02 / M04 / M06 的运行时依赖。
     *
     * @return 自定义字段校验器
     */
    @Bean
    public RequirementCustomFieldValidator requirementCustomFieldValidator() {
        return new RequirementCustomFieldValidator();
    }
}
