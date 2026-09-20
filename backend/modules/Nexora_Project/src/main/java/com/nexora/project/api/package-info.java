/**
 * Nexora_Project 对外契约。
 *
 * <p>其它模块（M07 / M08 / M09）<strong>只能</strong>依赖本包与
 * {@code com.nexora.project.domain.event}，不得引用 {@code domain} / {@code application} /
 * {@code adapter} / {@code infrastructure} 下的任何类型。与 M04 的
 * {@code com.nexora.system.api}、M05 的 {@code com.nexora.audit.api} 同一约定。
 *
 * <p><strong>本包当前只有骨架</strong>：本轮交付的是模块边界声明与错误码，
 * {@code ProjectQueryFacade} 与各 {@code Snapshot} 记录（{@code 04-api-contract.md} §10）
 * 随应用层一起交付。
 *
 * <p><strong>为什么现在就要把包声明出来</strong>：Spring Modulith 的
 * {@code ApplicationModules.verify()} 会因为「未导出的包被外部引用」直接让构建失败。
 * M01 / M02 / M04 / M05 都踩过「交付时才发现没导出」这个坑——
 * 边界声明与模块骨架同批交付，代价最低。
 */
@org.springframework.modulith.NamedInterface("api")
package com.nexora.project.api;
