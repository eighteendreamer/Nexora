/**
 * Nexora_Audit 对外契约。
 *
 * <p>其它模块只允许依赖本包，不得触达 {@code domain} / {@code adapter} / {@code application}。
 * 与 M04 的 {@code com.nexora.system.api} 同一约定。
 */
@org.springframework.modulith.NamedInterface("api")
package com.nexora.audit.api;
