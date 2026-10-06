/**
 * Nexora_Resource 的 URL 常量。
 *
 * ## ⚠️ 5 个页面（`07-ui-pages.md` §一 的逐条归位）
 *
 * §34 的「运维」段里属 M11 的是
 * `Docker / Nginx / Processes / Applications / Resources` 5 个
 * （`Servers / Server Detail / Terminal / Files` 归 M10）。
 *
 * ## ⚠️ **没有** `SERVER_API_BASE`
 *
 * REST 的 `/api/v1` 前缀由 `@/lib/api-client` 的 `BASE` 统一加。
 * 本模块**曾经**在 M10 里踩过「自己再拼一次前缀」的坑（得到 `/api/v1/api/v1/...`，
 * 而它**不在编译期报错**，只表现为「所有接口 404」）。
 * 因此这里只有**裸路径**。
 */
export const RESOURCE_PATHS = {
  /** 资源（跨类型的统一清单）—— 本模块的入口页。 */
  resources: "/resources",

  /** Docker（容器 / 镜像 / 卷 / 网络 / Compose 五个 Tab）。 */
  docker: "/resources/docker",

  /** 容器详情（**抽屉的深链**，不是独立页面 —— 见 `07-ui-pages` §2.2.1）。 */
  container: (containerRowId: number | string) => `/resources/docker/containers/${containerRowId}`,

  /** Nginx 站点。 */
  nginx: "/resources/nginx",

  /** 进程（**必须选服务器** —— 它是按需拉取的）。 */
  processes: "/resources/processes",

  /** 应用（+ 项目关联）。 */
  applications: "/resources/applications",
} as const;

/**
 * ⚠️ **没有「凭据管理」路径** —— M11 不涉及凭据（那是 M10 的）。
 *
 * ⚠️ **也没有「容器终端」路径** —— 它跳转到 M10 的
 * `/servers/{serverId}/terminal`（用的是 M10 的权限点）。
 *
 * @param serverId 服务器标识
 * @returns M10 的终端页路径
 */
export function serverTerminalPath(serverId: number | string): string {
  return `/servers/${serverId}/terminal`;
}

/**
 * 跳转到 M10 的服务器详情页（看主机级信息，如监听端口）。
 *
 * @param serverId 服务器标识
 * @returns M10 的服务器详情路径
 */
export function serverDetailPath(serverId: number | string): string {
  return `/servers/${serverId}`;
}
