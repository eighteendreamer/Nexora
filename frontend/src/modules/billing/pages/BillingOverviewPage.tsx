/**
 * 计费概览（`/billing`）—— `07` §二。
 *
 * ## ⚠️ 三种「没有订阅」要分得开（`07` §2.1）
 * 从未订阅 / 已取消 / 已到期 三者的文案与出口不同，
 * 混成一句「无订阅」会让用户不知道为什么功能不能用。
 *
 * ## ⚠️ 没有轮询
 * 计费数据不自动刷新（没有调度器，也没有「正在变化的状态」）——
 * 用户操作后由 hook 精确失效（`07` §五）。
 */
import { AlertCircle, Receipt } from "lucide-react";
import { useState } from "react";
import { useNavigate } from "react-router-dom";

import { Can } from "@/app/permissions/Can";
import { DataTable } from "@/components/data-table";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { formatAbsoluteTime } from "@/lib/time-format";

import {
  useCurrentSubscription,
  useInvoices,
  useIssueInvoice,
  usePlans,
  useSubscriptionHistory,
  useUpdateSubscription,
  useUsage,
} from "../hooks/use-billing";
import {
  describeInvoiceStatus,
  describeNoSubscription,
  describeSubscriptionStatus,
  formatMoney,
} from "../lib/billing-display";
import { describeBillingError } from "../lib/billing-error-messages";
import { BILLING_PERMISSIONS } from "../permissions";
import type { Invoice } from "../types";

/** 徽标色调 → Tailwind 类（避免用 `c-*` 之类的未实现类名）。 */
const TONE_CLASS: Record<string, string> = {
  info: "bg-sky-100 text-sky-800",
  success: "bg-emerald-100 text-emerald-800",
  danger: "bg-red-100 text-red-800",
  muted: "bg-muted text-muted-foreground",
};

export function BillingOverviewPage() {
  const [confirmCancel, setConfirmCancel] = useState(false);
  const navigate = useNavigate();

  const current = useCurrentSubscription();
  const history = useSubscriptionHistory(1);
  const plans = usePlans(null);
  const invoices = useInvoices({ status: null }, 1);
  const usage = useUsage(null);
  const cancel = useUpdateSubscription();
  const issue = useIssueInvoice();

  // ⚠️ 三个状态必须互斥：加载中 / 加载失败 / 已加载。
  //    不能用 `data === undefined` 当作「没有订阅」—— 它在**加载中**和**加载失败**时同样成立，
  //    于是「加载失败」与「还没有订阅」会同时渲染（2026-12-17 实测：一页上既报错又说没订阅）。
  //    「没有订阅」的判据只能是 `isSuccess && data === null`。
  const subscription = current.data ?? null;
  const subscriptionMissing = current.isSuccess && subscription === null;
  const plan = plans.data?.find((item) => item.id === subscription?.planId) ?? null;
  const lastSubscription = history.data?.records[0] ?? null;
  const unpaid = (invoices.data?.records ?? []).filter((item) => item.status === "OPEN");
  const unpaidMinor = unpaid.reduce((sum, item) => sum + item.totalMinor, 0);
  const unpaidCurrency = unpaid[0]?.currency ?? plan?.currency ?? "CNY";
  const usageTotal = (usage.data ?? []).reduce((sum, item) => sum + item.quantity, 0);

  return (
    <div className="space-y-6">
      <header>
        <h1 className="text-xl font-semibold tracking-tight">计费概览</h1>
      </header>

      {current.isError ? (
        <Alert variant="destructive">
          <AlertCircle className="h-4 w-4" />
          <AlertDescription>{describeBillingError(current.error)}</AlertDescription>
        </Alert>
      ) : null}

      {subscriptionMissing ? (
        <NoSubscription
          last={lastSubscription}
          onResubscribe={() => {
            // ⚠️ 重新订阅与首次订阅走**同一条**接口（后端按「已有活跃 → 409」把关），
            //    这里只把用户引导到价目表，不在概览页内联一个套餐选择器（两处实现同一件事）。
            navigate("/billing/catalog");
          }}
        />
      ) : null}

      {subscription ? (
        <section className="rounded-lg border p-4">
          <div className="flex flex-wrap items-center gap-3">
            <span className="text-sm text-muted-foreground">当前套餐：</span>
            <span className="font-medium">{plan?.name ?? `套餐 #${subscription.planId}`}</span>
            {plan ? (
              <span className="text-sm text-muted-foreground">
                {formatMoney(plan.priceMinor, plan.currency)} /{" "}
                {plan.billingPeriod === "MONTH" ? "月" : "年"}
              </span>
            ) : null}
            <Badge
              className={
                TONE_CLASS[
                  describeSubscriptionStatus(subscription.status, subscription.trialEndsAt).tone
                ]
              }
            >
              {describeSubscriptionStatus(subscription.status, subscription.trialEndsAt).label}
            </Badge>
            <span className="text-sm text-muted-foreground">
              本期到期 {formatAbsoluteTime(subscription.currentPeriodEnd)}
            </span>
          </div>

          <div className="mt-4 flex flex-wrap gap-2">
            <Can permission={BILLING_PERMISSIONS.INVOICE}>
              <Button
                variant="outline"
                disabled={issue.isPending}
                onClick={() => issue.mutate({ subscriptionId: subscription.id })}
              >
                <Receipt className="mr-1 h-4 w-4" />
                生成账单
              </Button>
            </Can>
            <Can permission={BILLING_PERMISSIONS.MANAGE}>
              <Button variant="outline" onClick={() => setConfirmCancel(true)}>
                取消订阅
              </Button>
            </Can>
          </div>

          {issue.isSuccess ? (
            <Alert className="mt-3">
              <AlertDescription>
                {/* ⚠️ 这里**不区分** 201（新出）/ 200（同周期已有）：`api.post` 只交回 data，
                    拿不到状态码。要区分得扩展客户端（`getEnvelope` 也不带 status），
                    而「该周期已有账单」这句提示对两种情形都成立 —— 不为它改客户端。 */}
                已生成账期 {formatAbsoluteTime(issue.data.periodStart)} 的账单
                （若该周期已有账单，返回的是已有那张，不会重复收钱）。
              </AlertDescription>
            </Alert>
          ) : null}
          {issue.isError ? (
            <Alert variant="destructive" className="mt-3">
              <AlertDescription>{describeBillingError(issue.error)}</AlertDescription>
            </Alert>
          ) : null}
        </section>
      ) : null}

      <section className="grid gap-3 sm:grid-cols-3">
        <SummaryCard
          title="待付金额"
          value={formatMoney(unpaidMinor, unpaidCurrency)}
          hint={`${unpaid.length} 张待支付账单`}
        />
        <SummaryCard
          title="下次到期"
          value={subscription ? formatAbsoluteTime(subscription.currentPeriodEnd) : "—"}
        />
        <SummaryCard title="本月用量" value={String(usageTotal)} />
      </section>

      <section className="space-y-2">
        <h2 className="text-sm font-medium">最近账单</h2>
        <RecentInvoices invoices={(invoices.data?.records ?? []).slice(0, 5)} />
      </section>

      <ConfirmDialog
        open={confirmCancel}
        onOpenChange={(open) => {
          if (!open) {
            setConfirmCancel(false);
            cancel.reset();
          }
        }}
        title="取消订阅？"
        destructive
        confirmText="确认取消"
        description={
          subscription
            ? `取消后不再续费，当前周期到 ${formatAbsoluteTime(subscription.currentPeriodEnd)} 为止仍可用。`
            : "取消后不再续费。"
        }
        submitting={cancel.isPending}
        error={cancel.error}
        onConfirm={() => {
          if (!subscription) {
            return;
          }
          cancel.mutate(
            {
              id: subscription.id,
              body: { action: "CANCEL", version: subscription.version, confirmed: true },
            },
            { onSuccess: () => setConfirmCancel(false) },
          );
        }}
      />
    </div>
  );
}

function NoSubscription({
  last,
  onResubscribe,
}: {
  last: { status: "TRIALING" | "ACTIVE" | "PAST_DUE" | "CANCELLED" | "EXPIRED" } | null;
  onResubscribe: () => void;
}) {
  const described = describeNoSubscription(last);
  return (
    <section className="rounded-lg border border-dashed p-6">
      <h2 className="text-base font-medium">{described.label}</h2>
      <p className="mt-1 text-sm text-muted-foreground">{described.hint}</p>
      {described.canResubscribe ? (
        <Button className="mt-3" onClick={onResubscribe}>
          去选套餐
        </Button>
      ) : null}
    </section>
  );
}

function SummaryCard({ title, value, hint }: { title: string; value: string; hint?: string }) {
  return (
    <div className="rounded-lg border p-4">
      <div className="text-xs text-muted-foreground">{title}</div>
      <div className="mt-1 text-lg font-semibold">{value}</div>
      {hint ? <div className="mt-1 text-xs text-muted-foreground">{hint}</div> : null}
    </div>
  );
}

function RecentInvoices({ invoices }: { invoices: Invoice[] }) {
  return (
    <DataTable
      rows={invoices}
      rowKey={(row) => row.id}
      emptyText="暂无账单"
      columns={[
        {
          key: "period",
          header: "账期",
          cell: (row) => formatAbsoluteTime(row.periodStart),
        },
        {
          key: "total",
          header: "应付",
          cell: (row) => formatMoney(row.totalMinor, row.currency),
        },
        {
          key: "status",
          header: "状态",
          cell: (row) => (
            <Badge className={TONE_CLASS[describeInvoiceStatus(row.status).tone]}>
              {describeInvoiceStatus(row.status).label}
            </Badge>
          ),
        },
      ]}
    />
  );
}
