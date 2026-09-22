/**
 * 租户上下文的本地读写。
 *
 * <p><strong>为什么放在 {@code lib} 而不是 IAM 模块</strong>：
 * {@code api-client} 需要读取租户来统一注入 {@code X-Tenant-Id}，
 * 而会话层（{@code modules/iam/auth/auth-store}）需要写入租户；
 * 若把读写留在会话层，{@code api-client} → 会话层 → {@code api-client}
 * 就会形成循环依赖，在 Vite 的 ESM 下表现为「模块尚未初始化」的运行时错误。
 * 下沉到 {@code lib} 这个中立位置后，两侧都只依赖它，依赖方向保持单向。
 *
 * <p>租户标识存在 sessionStorage（与令牌同生命周期）：关闭标签页即失效，
 * 不跨标签页共享，缩小 XSS 后的驻留窗口。
 */

const TENANT_KEY = "nexora.iam.tenant";

/** 后端承载租户上下文的请求头名，与后端 {@code WebSupport.resolveTenantId} 的约定一致。 */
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

/** 记住租户标识。 */
export function writeStoredTenant(tenantId: string): void {
  try {
    sessionStorage.setItem(TENANT_KEY, tenantId);
  } catch {
    // 忽略：写不进去只影响刷新后的保持，不影响本次会话
  }
}
