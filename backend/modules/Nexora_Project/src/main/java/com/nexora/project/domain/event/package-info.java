/**
 * M06 对外发布的领域事件。
 *
 * <p><strong>本包必须显式导出</strong>（{@code 06-event-contract.md} §1.2）：
 * Spring Modulith 默认 {@code Type.CLOSED}，模块内部包对外不可见，
 * 未导出的事件包会让订阅方（M07 / M08 / M09 / M20）拿不到类型，
 * 并且 {@code ApplicationModules.verify()} 直接让构建失败。
 *
 * <p>M01 / M02 / M04 都踩过「先编码、后补 {@code @NamedInterface}」这个坑。
 * 本模块在<strong>首次编码时</strong>就声明好，不重复第四次。
 *
 * <p><strong>载荷纪律</strong>（{@code 06-event-contract.md} §3.4）：
 * 只含标识与必要标量——不含实体对象、不含 {@code description} / {@code goal} 等长文本、
 * 不含自定义字段取值、不含凭据与带预签名参数的 URL。
 * 长文本会让事件在日志与审计里膨胀；实体对象会让订阅方与 M06 的表结构耦合，
 * 事件就失去了「稳定契约」的意义。
 *
 * <p><strong>跨模块的标量一律用 {@code String}</strong>（角色 / 状态 / 动作 / 原因）：
 * 事件里出现 {@code domain.model} 的枚举会让「M06 加一个枚举值」变成
 * 「M08 编译失败」——那是不必要的耦合（决策 D61）。
 */
@org.springframework.modulith.NamedInterface("events")
package com.nexora.project.domain.event;
