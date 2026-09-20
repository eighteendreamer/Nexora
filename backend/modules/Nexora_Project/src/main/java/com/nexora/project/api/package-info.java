/**
 * Nexora_Project 对外契约。
 *
 * <p>其它模块（M07 / M08 / M09）<strong>只能</strong>依赖本包与
 * {@code com.nexora.project.domain.event}，不得引用 {@code domain} / {@code application} /
 * {@code adapter} / {@code infrastructure} 下的任何类型。与 M04 的
 * {@code com.nexora.system.api}、M05 的 {@code com.nexora.audit.api} 同一约定。
 *
 * <p><strong>本门面不做可见性过滤与权限判定</strong>：{@link com.nexora.project.api.ProjectQueryFacade}
 * 的 Javadoc 写明了理由——可见性是入口（HTTP 层）的职责，不是 Facade 的职责。
 * 调用方若以为「Facade 已经过滤过了」，就会把内部调用当成用户请求来用。
 *
 * <p><strong>为什么现在就要把包声明出来</strong>：Spring Modulith 的
 * {@code ApplicationModules.verify()} 会因为「未导出的包被外部引用」直接让构建失败。
 * M01 / M02 / M04 / M05 都踩过「交付时才发现没导出」这个坑——
 * 边界声明与模块骨架同批交付，代价最低。
 */
@org.springframework.modulith.NamedInterface("api")
package com.nexora.project.api;
