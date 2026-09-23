package com.nexora.task.domain.service;

import com.nexora.task.domain.model.TaskCode;
import com.nexora.task.domain.repository.TaskCodeGenerator;
import java.util.Objects;

/**
 * 任务编码生成（<strong>由后端生成</strong>，不由用户输入）。
 *
 * <p>格式：{@code TASK} + 至少 6 位序号，形如 {@code TASK000042}。
 * 与库层 {@code ck_task_code_format}（{@code ^TASK[0-9]{6,12}$}）一致。
 *
 * <p><strong>为什么任务编码由后端生成</strong>（与 M06 的项目编码由用户输入相反）：
 * 任务是<strong>高频创建</strong>的（一个团队每周几十条），让用户每次想一个唯一编码
 * 是无谓的摩擦，且会导致编码格式漂移（{@code T1} / {@code TASK-1} / {@code 任务1}）；
 * 任务的「给人看的标识」是<strong>标题</strong>，编码只需要「能引用」。
 *
 * <p><strong>不带类型前缀</strong>（{@code 01-module-design.md} §4.1 D1b）：
 * 缺陷也叫 {@code TASK000123}——否则「把 TASK 改成 BUG」就要改编码，
 * 而编码是被外部引用的不可变标识。
 *
 * <p><strong>不用「查最大值 + 1」</strong>：并发下会产生重复。序号由
 * {@link TaskCodeGenerator} 原子分配，且与事务同生共死（不跳号）。
 *
 * <p><strong>位数与溢出</strong>：序号<strong>零填充到 6 位</strong>，
 * 但<strong>不做截断</strong>——序号 1000000 生成 {@code TASK1000000}（7 位数字），
 * 仍然满足 {@link TaskCode} 的格式 {@code ^TASK[0-9]{6,12}$}。
 * 上限是 999999999999（12 位）。再往上会因编码格式校验失败而拒绝创建——
 * <strong>这是一个已知的边界，不是静默截断</strong>。
 */
public class TaskCodePolicy {

    /** 编码前缀。 */
    private static final String PREFIX = "TASK";

    /** 序号零填充宽度（不足补零，超过不截断）。 */
    private static final int SEQUENCE_WIDTH = 6;

    private final TaskCodeGenerator codeGenerator;

    /**
     * 构造编码策略。
     *
     * @param codeGenerator 序号分配端口
     */
    public TaskCodePolicy(TaskCodeGenerator codeGenerator) {
        this.codeGenerator = Objects.requireNonNull(codeGenerator, "序号端口不能为空");
    }

    /**
     * 生成下一个任务编码。
     *
     * @param tenantId 租户标识
     * @return 形如 {@code TASK000042} 的编码
     */
    public TaskCode next(long tenantId) {
        long seq = codeGenerator.nextTaskSeq(tenantId);
        return new TaskCode(PREFIX + String.format("%0" + SEQUENCE_WIDTH + "d", seq));
    }
}
