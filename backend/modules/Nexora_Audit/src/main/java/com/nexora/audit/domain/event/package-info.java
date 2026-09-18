/**
 * M05 对外发布的领域事件。
 *
 * <p><strong>本包必须显式导出</strong>（{@code 06-event-contract.md} §2.1）：
 * Spring Modulith 默认 {@code Type.CLOSED}，模块内部包对外不可见，
 * 未导出的事件包会让订阅方拿不到类型，并且 {@code ApplicationModules.verify()}
 * 直接让构建失败。
 *
 * <p>M01 / M02 / M04 都踩过「先编码、后补 {@code @NamedInterface}」这个坑。
 * 本模块在<strong>首次编码时</strong>就声明好，不重复第四次。
 */
@org.springframework.modulith.NamedInterface("events")
package com.nexora.audit.domain.event;
