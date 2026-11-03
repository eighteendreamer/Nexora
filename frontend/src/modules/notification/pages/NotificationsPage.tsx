/**
 * 「系统 → 通知」管理页（`07-ui-pages.md` §二）。
 *
 * ## ⚠️⚠️ 一个页面承载三项配置，用 <u>Tab</u> 而不是拆成三个页面
 *
 * §34 只给了「Notifications」**一个词**。拆成三个页面 = **擅自扩清单**，
 * 而「§34 是页面清单的权威来源」这条机制比「Tab 里多一层」更值钱。
 *
 * ## ⚠️ 这一页在「系统」而不是「项目」
 *
 * 模板与 Provider 是**租户级配置**（不属于某个项目），与 `Settings` / `Audit` 同类。
 *
 * ## ⚠️ 页面可见 ≠ 按钮可见
 *
 * 菜单按 `notification:view` 控制；而页面内的写按钮**逐个**按各自的权限点控制
 * （`07-ui-pages` §五）—— 那由各 Tab 内部的 `Can` 判定。
 */
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";

import { ProviderTab } from "../components/ProviderTab";
import { TemplateTab } from "../components/TemplateTab";
import { WorkflowTab } from "../components/WorkflowTab";

/**
 * 通知管理页。
 *
 * @returns 页面
 */
export function NotificationsPage() {
  return (
    <div className="space-y-4">
      <div>
        <h1 className="text-xl font-semibold tracking-tight">通知</h1>
        <p className="text-sm text-muted-foreground">模板、工作流与投递 Provider 的租户级配置。</p>
      </div>

      <Tabs defaultValue="templates">
        <TabsList>
          <TabsTrigger value="templates">模板</TabsTrigger>
          <TabsTrigger value="workflows">工作流</TabsTrigger>
          <TabsTrigger value="providers">Provider</TabsTrigger>
        </TabsList>

        <TabsContent value="templates">
          <Card>
            <CardHeader>
              <CardTitle className="text-sm">模板</CardTitle>
            </CardHeader>
            <CardContent>
              <TemplateTab />
            </CardContent>
          </Card>
        </TabsContent>

        <TabsContent value="workflows">
          <Card>
            <CardHeader>
              <CardTitle className="text-sm">工作流</CardTitle>
            </CardHeader>
            <CardContent>
              <WorkflowTab />
            </CardContent>
          </Card>
        </TabsContent>

        <TabsContent value="providers">
          <Card>
            <CardHeader>
              <CardTitle className="text-sm">Provider</CardTitle>
            </CardHeader>
            <CardContent>
              <ProviderTab />
            </CardContent>
          </Card>
        </TabsContent>
      </Tabs>
    </div>
  );
}
