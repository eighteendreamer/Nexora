/**
 * Nexora_Notification 前端模块的对外出口。
 *
 * ## ⚠️ 只导出 `InboxBell`
 *
 * 收件箱是**顶栏组件**（`07-ui-pages` §三），由 `AppLayout` import ——
 * 它是本模块**唯一**被模块外引用的东西。
 * 其余（页面、Tab、api）都通过路由与 `module.ts` 自注册，
 * **不需要**别的模块 import 它们。
 *
 * ⚠️ 判据：模块的出口**越小越好** —— 每多一个出口，就多一处
 * 「别人可以直接依赖本模块内部」的机会。
 */
export { InboxBell } from "./components/InboxBell";
