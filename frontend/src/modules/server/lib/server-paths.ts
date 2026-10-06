/**
 * Nexora_Server 的 URL 常量。
 *
 * ## 为什么路径要收在一处
 *
 * 与 M09 同源：路径散落在页面与 hook 里时，改一个名字要搜全模块，
 * 而**漏掉一处不会报错** —— 只是那一条链接指向不存在的路由（404）。
 * 收在这里后，「路径变了」只需改一处，且 `module.test.ts` 会断言它与
 * 路由注册、`navItems` 指向同一批 URL。
 *
 * ## ⚠️ 后端路径的命名风格**不统一**，这是契约的既成事实
 *
 * | 前缀 | 风格 | 例子 |
 * |---|---|---|
 * | `/servers` | 复数 | `/servers/12` |
 * | `/server-credentials` | **连字符 + 复数** | `/server-credentials/7/rotate` |
 * | `/server-groups` | 连字符 + 复数 | `/server-groups/3` |
 * | `/server-tags` | 连字符 + 复数 | `/server-tags/5` |
 *
 * 三种风格并存是**后端的契约**（`RouteRegistrationTest` 逐条断言了它们）。
 * 前端**不能「统一」** —— 统一会让其中几条 404。
 *
 * ## ⚠️ WebSocket 的路径**不带 `/api/v1` 前缀**
 *
 * 它是 `/ws/servers/{id}/terminal`（`04-api-contract.md` §1 的 W1），
 * 与 REST 的 `/api/v1` 是**两套前缀**。
 * 开发期 `vite.config.ts` 的 proxy 必须同时转发 `/api` 与 `/ws`，
 * 否则终端页在开发环境连不上（而生产环境同源，看不出这个问题）。
 */

/**
 * ⚠️ **这里没有 `SERVER_API_BASE`** —— REST 的 `/api/v1` 前缀由
 * `@/lib/api-client` 的 `BASE` 统一加（`api.get("/servers")` → `/api/v1/servers`）。
 *
 * 本模块**曾经**自己定义过一个 `SERVER_API_BASE = "/api/v1"` 并拼进每个路径，
 * 结果是 `/api/v1/api/v1/servers` —— 而它**不会在编译期报错**，
 * 只表现为「所有接口 404」。
 * 教训：**前缀只能有一处**（与「同一规则只能有一个实现」同源）。
 *
 * 下面这个常量只用于**WebSocket** —— 它不走 `api-client`，
 * 因此需要自己知道 `/ws` 这个前缀。
 */

/** 本模块的 WebSocket 路径前缀（**不是 `/api/v1`**）。 */
export const SERVER_WS_BASE = "/ws";

/**
 * 本模块的路由路径（前端 URL）。
 *
 * ⚠️ 与后端 API 路径**不同**：前端用 `/servers/:serverId/terminal`，
 * 后端用 `/servers/{serverId}/terminal-ticket`。
 * 两者不是一回事 —— 前者是页面地址，后者是接口地址。
 */
export const SERVER_PATHS = {
  /** 服务器列表。 */
  list: "/servers",

  /** 服务器详情。 */
  detail: (serverId: number | string) => `/servers/${serverId}`,

  /** 在线终端。 */
  terminal: (serverId: number | string) => `/servers/${serverId}/terminal`,

  /** 文件管理。 */
  files: (serverId: number | string) => `/servers/${serverId}/files`,
} as const;

/**
 * ⚠️ **没有「凭据管理」页面** —— 凭据管理是一个**对话框**。
 *
 * ## 为什么不是第 5 个页面
 *
 * `07-ui-pages.md` §一 的页面清单**只有 4 个**，且它来自 §34 的逐条归位
 * （§34 的「运维」段里属 M10 的就是 Servers / Server Detail / Terminal / Files）。
 * 加第 5 个页面会让「页面清单的权威来源是 §34」这句话失效 ——
 * 而那正是那份文档用来防止「顺手多做一个页面」的机制。
 *
 * ## 但凭据**必须有地方新建**（否则 SSH 功能不可用）
 *
 * §2.2 的区块 7 只写了「更换凭据（**只选不填**）」，
 * 于是「谁来建凭据」在 4 个页面里**没有落点** ——
 * 而「没有凭据 → 服务器连不上 → 整个 M10 不可用」。
 *
 * ## 采用：对话框（`ServerCredentialDialog`）
 *
 * 入口有两处：
 * | 入口 | 权限点 | 为什么放这里 |
 * |---|---|---|
 * | 服务器列表页头部的「凭据管理」 | `server:credential:view` | 凭据是**跨服务器**的配置，不隶属于某一台 |
 * | 服务器详情页「凭据」区块的「更换凭据」 | `server:credential:assign` | 就地换凭据时顺手能建一个新的 |
 *
 * 这样**页面数仍是 4**，而功能闭环。
 * ⚠️ 已回写 `07-ui-pages.md`（§2.5），避免下一个人读到「4 个页面」时
 * 以为凭据无处可建。
 */

