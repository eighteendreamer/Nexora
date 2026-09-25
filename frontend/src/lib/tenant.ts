/**
 * 租户标识的**本地记忆**（仅用于登录页回填，不参与请求上下文）。
 *
 * <p><strong>O-1 之后本模块的定位变了</strong>：此前它保存的租户会被
 * {@code api-client} 注入到每个请求的 {@code X-Tenant-Id} 头上；
 * 现在后端在登录时把租户写进会话、之后从会话推导，前端<strong>不再需要</strong>
 * 为请求提供租户。这里保留的读写在语义上只剩「记住上次填的租户，
 * 下次打开登录页时预填」，属于纯体验优化。
 *
 * <p>为什么还放在 {@code lib}：登录页（读，用于回填）与会话层（写，登录成功时记下）
 * 都要用它，放中立位置避免两侧互相依赖。它已经<strong>不</strong>被
 * {@code api-client} 引用——请求上下文与本地记忆彻底解耦。
 *
 * <p>租户标识存在 sessionStorage（与令牌同生命周期）：关闭标签页即失效，
 * 不跨标签页共享，缩小 XSS 后的驻留窗口。
 */

const TENANT_KEY = "nexora.iam.tenant";

/** 后端承载租户上下文的请求头名；仅登录请求会用到它（O-1）。 */
export const TENANT_HEADER = "X-Tenant-Id";

/** 读取记住的租户标识；没有或存储不可用时返回空串。 */
export function readStoredTenant(): string {
  try {
    return sessionStorage.getItem(TENANT_KEY) ?? "";
  } catch {
    // 隐私模式下 sessionStorage 可能不可用，降级为「没有租户」
    return "";
  }
}

/** 记住租户标识，用于下次登录页回填。 */
export function writeStoredTenant(tenantId: string): void {
  try {
    sessionStorage.setItem(TENANT_KEY, tenantId);
  } catch {
    // 忽略：写不进去只影响下次回填，不影响本次登录
  }
}
