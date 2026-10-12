package com.nexora.monitor.domain.model;

/**
 * 告警级别（{@code 02-domain-model.md} §四.3）。
 *
 * <h2>⚠️ 本枚举是「本稿新定」的（实施文档没有）</h2>
 * <p>{@code §22} 的「技术」只提到 <strong>Alertmanager</strong>，而
 * <strong>Alertmanager 的 {@code severity} 是<u>标签</u></strong>
 * （由用户自定义），<strong>不是内建级别</strong> —— 因此本模块<strong>必须</strong>
 * 自己定一个封闭集。
 *
 * <h2>⚠️ 刻意<u>只有两个</u></h2>
 * <p><strong>级别的数量决定了「值班的人要分几档判断」</strong>，
 * 而每多一档就多一次<strong>判断分歧</strong>。两个够用；
 * 将来真需要再加（<strong>加在封闭集里</strong>，不是自由文本）。
 */
public enum AlertSeverity {

    /** 需要关注，<strong>不打断</strong>。 */
    WARNING,

    /** 需要立刻处理。 */
    CRITICAL
}
