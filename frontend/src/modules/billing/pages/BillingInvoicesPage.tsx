/**
 * 账单与支付（`/billing/invoices`）—— `07` §四（⭐ 主页面）。
 *
 * ## ⚠️⚠️「确认到账」的文案是本模块最重要的一处
 *
 * `MANUAL` 渠道没有支付网关可核 —— 点「确认到账」等于操作人**声明**「钱已到账」。
 * 因此确认框必须显示**金额**并写清后果（`07` §4.2）。
 *
 * ## ⚠️ 退款要显示「已退 / 可退」
 *
 * 「可退」= 该笔支付金额 − 已占用退款（含在途）。口径与后端
 * `sumReservedByPayment` 一致（`02` §六 更正后的语义）。
 */
import { Receipt } from "lucide-react";
import { useState } from "react";
import { z } from "zod";

import { Can } from "@/app/permissions/Can";
import { DataTable } from "@/components/data-table";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { FormDialog } from "@/components/form/form-dialog";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { formatAbsoluteTime } from "@/lib/time-format";

import {
  BILLING_PAGE_SIZE,
  useApplyCoupon,
  useCreatePayment,
  useCreateRefund,
  useCurrentSubscription,
  useInvoices,
  useIssueInvoice,
  usePayments,
  useRefunds,
  useUpdateInvoice,
  useUpdatePayment,
} from "../hooks/use-billing";
import { describeBillingError, BILLING_ERROR_MESSAGES } from "../lib/billing-error-messages";
import { describeInvoiceStatus, formatMoney, refundableMinor } from "../lib/billing-display";
import { BILLING_PERMISSIONS } from "../permissions";
import type { Invoice, InvoiceStatus } from "../types";

const TONE_CLASS: Record<string, string> = {
  info: "bg-sky-100 text-sky-800",
  success: "bg-emerald-100 text-emerald-800",
  danger: "bg-red-100 text-red-800",
  muted: "bg-muted text-muted-foreground",
};

const couponSchema = z.object({ code: z.string().min(1, "券码必填").max(32, "券码最多 32 位") });

const refundSchema = z.object({
  amountMinor: z.string().regex(/^\d+$/, "只能填数字（最小货币单位）"),
  reason: z.string().min(1, "退款必须写理由").max(200, "理由最多 200 字"),
});

export function BillingInvoicesPage() {
  const [status, setStatus] = useState<InvoiceStatus | null>(null);
  const [page, setPage] = useState(1);
  const [payingInvoice, setPayingInvoice] = useState<Invoice | null>(null);
  const [confirmingPayment, setConfirmingPayment] = useState<{
    paymentId: number;
    amountMinor: number;
    currency: string;
  } | null>(null);
  const [refundingPayment, setRefundingPayment] = useState<{
    paymentId: number;
    amountMinor: number;
    currency: string;
    refundedMinor: number;
  } | null>(null);
  const [couponInvoice, setCouponInvoice] = useState<Invoice | null>(null);

  const current = useCurrentSubscription();
  const invoices = useInvoices({ status }, page);
  const issue = useIssueInvoice();
  const updateInvoice = useUpdateInvoice();
  const updatePayment = useUpdatePayment();

  const records = invoices.data?.records ?? [];

  return (
    <div className="space-y-6">
      <header className="flex flex-wrap items-end justify-between gap-3">
        <div className="space-y-1">
          <h1 className="text-xl font-semibold tracking-tight">账单与支付</h1>
          <p className="text-sm text-muted-foreground">
            ⚠️ 本平台未对接支付网关 —— 「确认到账」是人工声明，会写审计（操作人 + 金额）。
          </p>
        </div>
        <div className="flex items-end gap-2">
          <div className="space-y-1">
            <Label className="text-xs">状态</Label>
            <Select
              value={status ?? "ALL"}
              onValueChange={(value) => {
                setStatus(value === "ALL" ? null : (value as InvoiceStatus));
                setPage(1);
              }}
            >
              <SelectTrigger className="w-40">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value="ALL">全部</SelectItem>
                <SelectItem value="DRAFT">草稿</SelectItem>
                <SelectItem value="OPEN">待支付</SelectItem>
                <SelectItem value="PAID">已支付</SelectItem>
                <SelectItem value="VOID">已作废</SelectItem>
              </SelectContent>
            </Select>
          </div>
          <Can permission={BILLING_PERMISSIONS.INVOICE}>
            <Button
              variant="outline"
              disabled={current.data === undefined || issue.isPending}
              onClick={() => {
                if (current.data !== undefined) {
                  issue.mutate({ subscriptionId: current.data.id });
                }
              }}
            >
              <Receipt className="mr-1 h-4 w-4" />
              生成账单
            </Button>
          </Can>
        </div>
      </header>

      {current.data === undefined ? (
        <Alert>
          <AlertDescription>
            还没有生效中的订阅 —— 先在「计费」页选一个套餐，才能生成账单。
          </AlertDescription>
        </Alert>
      ) : null}

      {issue.isError ? (
        <Alert variant="destructive">
          <AlertDescription>{describeBillingError(issue.error)}</AlertDescription>
        </Alert>
      ) : null}

      <DataTable
        rows={records}
        rowKey={(row) => row.id}
        loading={invoices.isLoading}
        error={invoices.error}
        onRetry={() => void invoices.refetch()}
        emptyText="还没有账单 —— 点「生成账单」按当前订阅的账期出一张。"
        pagination={{
          page,
          pageSize: BILLING_PAGE_SIZE,
          total: invoices.data?.total ?? 0,
          onPageChange: setPage,
        }}
        columns={[
          {
            key: "period",
            header: "账期",
            cell: (row: Invoice) =>
              `${formatAbsoluteTime(row.periodStart)} ~ ${formatAbsoluteTime(row.periodEnd)}`,
          },
          {
            key: "subtotal",
            header: "小计",
            cell: (row: Invoice) => formatMoney(row.subtotalMinor, row.currency),
          },
          {
            key: "discount",
            header: "折扣",
            cell: (row: Invoice) =>
              row.discountMinor === 0 ? "—" : `-${formatMoney(row.discountMinor, row.currency)}`,
          },
          {
            key: "total",
            header: "应付",
            cell: (row: Invoice) => (
              <span className="font-medium">{formatMoney(row.totalMinor, row.currency)}</span>
            ),
          },
          {
            key: "status",
            header: "状态",
            cell: (row: Invoice) => (
              <Badge className={TONE_CLASS[describeInvoiceStatus(row.status).tone]}>
                {describeInvoiceStatus(row.status).label}
              </Badge>
            ),
          },
          {
            key: "lines",
            header: "明细",
            cell: (row: Invoice) => (
              <ul className="space-y-0.5 text-xs text-muted-foreground">
                {row.lines.map((line) => (
                  <li key={`${row.id}-${line.description}`}>
                    {line.description} × {line.quantity} ={" "}
                    {formatMoney(line.amountMinor, row.currency)}
                  </li>
                ))}
              </ul>
            ),
          },
          {
            key: "actions",
            header: "操作",
            cell: (row: Invoice) => (
              <div className="flex flex-wrap gap-1">
                <Can permission={BILLING_PERMISSIONS.INVOICE}>
                  {row.status === "DRAFT" ? (
                    <Button
                      size="sm"
                      variant="ghost"
                      disabled={updateInvoice.isPending}
                      onClick={() =>
                        updateInvoice.mutate({
                          id: row.id,
                          body: { action: "OPEN", version: row.version, confirmed: true },
                        })
                      }
                    >
                      开单
                    </Button>
                  ) : null}
                  {row.status === "DRAFT" || row.status === "OPEN" ? (
                    <Button size="sm" variant="ghost" onClick={() => setCouponInvoice(row)}>
                      用券
                    </Button>
                  ) : null}
                  {row.status !== "PAID" && row.status !== "VOID" ? (
                    <Button
                      size="sm"
                      variant="ghost"
                      disabled={updateInvoice.isPending}
                      onClick={() =>
                        updateInvoice.mutate({
                          id: row.id,
                          body: { action: "VOID", version: row.version, confirmed: true },
                        })
                      }
                    >
                      作废
                    </Button>
                  ) : null}
                </Can>
                <Can permission={BILLING_PERMISSIONS.PAYMENT}>
                  {row.status === "OPEN" ? (
                    <Button size="sm" variant="ghost" onClick={() => setPayingInvoice(row)}>
                      发起支付
                    </Button>
                  ) : null}
                </Can>
              </div>
            ),
          },
        ]}
      />

      {updateInvoice.isError ? (
        <Alert variant="destructive">
          <AlertDescription>{describeBillingError(updateInvoice.error)}</AlertDescription>
        </Alert>
      ) : null}

      <PaymentPanel
        invoice={payingInvoice}
        onClose={() => setPayingInvoice(null)}
        onConfirmPayment={setConfirmingPayment}
        onRefund={setRefundingPayment}
      />

      <ConfirmDialog
        open={confirmingPayment !== null}
        onOpenChange={(open) => {
          if (!open) {
            setConfirmingPayment(null);
            updatePayment.reset();
          }
        }}
        title={
          confirmingPayment
            ? `确认收到 ${formatMoney(confirmingPayment.amountMinor, confirmingPayment.currency)}？`
            : "确认收到款项？"
        }
        destructive
        confirmText="确认已到账"
        description={
          <span className="space-y-1">
            <span className="block">
              ⚠️ 本平台没有对接支付网关 —— 这一步等于你<strong>声明</strong>「钱已到账」。
            </span>
            <span className="block">
              它会立即把账单标记为已付，并写审计（操作人 + 金额）。此操作不可撤销 ——
              要退钱请走「退款」。
            </span>
          </span>
        }
        submitting={updatePayment.isPending}
        error={updatePayment.error}
        onConfirm={() => {
          if (confirmingPayment === null) {
            return;
          }
          updatePayment.mutate(
            {
              id: confirmingPayment.paymentId,
              body: { action: "CONFIRM", confirmed: true },
            },
            { onSuccess: () => setConfirmingPayment(null) },
          );
        }}
      />

      <RefundDialog payment={refundingPayment} onClose={() => setRefundingPayment(null)} />

      <CouponDialog invoice={couponInvoice} onClose={() => setCouponInvoice(null)} />
    </div>
  );
}

/**
 * 支付面板：某账单的支付尝试 + 「确认到账 / 退款」入口。
 *
 * ⚠️ 支付尝试**可能有多次**（失败 / 取消后重试）—— 所以要按 `invoiceId` 列出，
 * 而不是假设「一张账单只有一笔支付」。
 */
function PaymentPanel({
  invoice,
  onClose,
  onConfirmPayment,
  onRefund,
}: {
  invoice: Invoice | null;
  onClose: () => void;
  onConfirmPayment: (value: { paymentId: number; amountMinor: number; currency: string }) => void;
  onRefund: (value: {
    paymentId: number;
    amountMinor: number;
    currency: string;
    refundedMinor: number;
  }) => void;
}) {
  const payments = usePayments(invoice?.id ?? null);
  const createPayment = useCreatePayment();
  const refunds = useRefunds(
    payments.data?.find((item) => item.status === "SUCCEEDED")?.id ?? null,
  );

  if (invoice === null) {
    return null;
  }

  const succeeded = payments.data?.find((item) => item.status === "SUCCEEDED") ?? null;
  const refundedMinor = (refunds.data ?? [])
    .filter((item) => item.status !== "FAILED")
    .reduce((sum, item) => sum + item.amountMinor, 0);

  return (
    <section className="space-y-3 rounded-lg border p-4">
      <div className="flex items-center justify-between">
        <h2 className="text-sm font-medium">
          账单 #{invoice.id} 的支付（应付 {formatMoney(invoice.totalMinor, invoice.currency)}）
        </h2>
        <Button size="sm" variant="ghost" onClick={onClose}>
          收起
        </Button>
      </div>

      {payments.isError ? (
        <Alert variant="destructive">
          <AlertDescription>{describeBillingError(payments.error)}</AlertDescription>
        </Alert>
      ) : null}

      <DataTable
        rows={payments.data ?? []}
        rowKey={(row) => row.id}
        loading={payments.isLoading}
        emptyText="还没有发起过支付。"
        columns={[
          { key: "provider", header: "渠道", cell: (row) => row.provider },
          {
            key: "amount",
            header: "金额",
            cell: (row) => formatMoney(row.amountMinor, row.currency),
          },
          { key: "status", header: "状态", cell: (row) => row.status },
          {
            key: "externalId",
            header: "流水号",
            cell: (row) => <span className="font-mono text-xs">{row.externalId}</span>,
          },
          {
            key: "actions",
            header: "操作",
            cell: (row) => (
              <div className="flex flex-wrap gap-1">
                <Can permission={BILLING_PERMISSIONS.PAYMENT}>
                  {row.status === "PENDING" ? (
                    <Button
                      size="sm"
                      variant="ghost"
                      onClick={() =>
                        onConfirmPayment({
                          paymentId: row.id,
                          amountMinor: row.amountMinor,
                          currency: row.currency,
                        })
                      }
                    >
                      确认到账
                    </Button>
                  ) : null}
                  {/* ⚠️ 退款只对**已成功**的支付开放：`PENDING` 的钱还没进来，
                      退它没有意义，后端也会以「支付未成功」拒绝（400）。
                      这不是「隐藏会 403 的按钮」，而是这个动作对它不成立。 */}
                  {row.status === "SUCCEEDED" ? (
                    <Button
                      size="sm"
                      variant="ghost"
                      onClick={() =>
                        onRefund({
                          paymentId: row.id,
                          amountMinor: row.amountMinor,
                          currency: row.currency,
                          refundedMinor: 0,
                        })
                      }
                    >
                      退款
                    </Button>
                  ) : null}
                </Can>
              </div>
            ),
          },
        ]}
      />

      <div className="flex flex-wrap items-center gap-3 text-sm">
        <Can permission={BILLING_PERMISSIONS.PAYMENT}>
          <Button
            variant="outline"
            disabled={createPayment.isPending || succeeded !== null}
            onClick={() => createPayment.mutate({ invoiceId: invoice.id })}
          >
            发起支付（MANUAL）
          </Button>
        </Can>
        {succeeded ? (
          <span className="text-muted-foreground">
            已收 {formatMoney(succeeded.amountMinor, succeeded.currency)} · 已退{" "}
            {formatMoney(refundedMinor, succeeded.currency)} · 可退{" "}
            {formatMoney(refundableMinor(succeeded.amountMinor, refundedMinor), succeeded.currency)}
          </span>
        ) : null}
        {succeeded ? (
          <Can permission={BILLING_PERMISSIONS.PAYMENT}>
            <Button
              variant="ghost"
              onClick={() =>
                onRefund({
                  paymentId: succeeded.id,
                  amountMinor: succeeded.amountMinor,
                  currency: succeeded.currency,
                  refundedMinor,
                })
              }
            >
              退款
            </Button>
          </Can>
        ) : null}
      </div>

      {createPayment.isError ? (
        <Alert variant="destructive">
          <AlertDescription>{describeBillingError(createPayment.error)}</AlertDescription>
        </Alert>
      ) : null}
    </section>
  );
}

function RefundDialog({
  payment,
  onClose,
}: {
  payment: {
    paymentId: number;
    amountMinor: number;
    currency: string;
    refundedMinor: number;
  } | null;
  onClose: () => void;
}) {
  const refund = useCreateRefund();
  if (payment === null) {
    return null;
  }
  const refundable = refundableMinor(payment.amountMinor, payment.refundedMinor);
  return (
    <FormDialog
      open
      onOpenChange={(next) => {
        if (!next) {
          refund.reset();
          onClose();
        }
      }}
      title="发起退款"
      description={`可退 ${formatMoney(refundable, payment.currency)}（已退 ${formatMoney(
        payment.refundedMinor,
        payment.currency,
      )}，含在途）。⚠️ 理由必填 —— 退款要能解释给财务。`}
      submitText="确认退款"
      schema={refundSchema}
      defaultValues={{ amountMinor: String(refundable), reason: "" }}
      submitting={refund.isPending}
      error={refund.error}
      onSubmit={(values) => {
        refund.mutate(
          {
            paymentId: payment.paymentId,
            amountMinor: Number(values.amountMinor),
            reason: values.reason,
          },
          { onSuccess: onClose },
        );
      }}
    >
      {(form) => (
        <>
          <div className="space-y-2">
            <Label htmlFor="refund-amount">退款金额（最小货币单位）</Label>
            <Input id="refund-amount" inputMode="numeric" {...form.register("amountMinor")} />
            {form.formState.errors.amountMinor ? (
              <p className="text-xs text-destructive">
                {form.formState.errors.amountMinor.message}
              </p>
            ) : null}
          </div>
          <div className="space-y-2">
            <Label htmlFor="refund-reason">理由（必填）</Label>
            <Input id="refund-reason" {...form.register("reason")} />
            {form.formState.errors.reason ? (
              <p className="text-xs text-destructive">{form.formState.errors.reason.message}</p>
            ) : null}
          </div>
        </>
      )}
    </FormDialog>
  );
}

function CouponDialog({ invoice, onClose }: { invoice: Invoice | null; onClose: () => void }) {
  const apply = useApplyCoupon();
  if (invoice === null) {
    return null;
  }
  return (
    <FormDialog
      open
      onOpenChange={(next) => {
        if (!next) {
          apply.reset();
          onClose();
        }
      }}
      title={`对账单 #${invoice.id} 用券`}
      description={`当前应付 ${formatMoney(invoice.totalMinor, invoice.currency)}。⚠️ 已支付的账单不能用券（钱已收，折扣无处落）。`}
      submitText="使用"
      schema={couponSchema}
      defaultValues={{ code: "" }}
      submitting={apply.isPending}
      error={apply.error}
      onSubmit={(values) => {
        apply.mutate(
          {
            id: invoice.id,
            body: { code: values.code, version: invoice.version, confirmed: true },
          },
          { onSuccess: onClose },
        );
      }}
    >
      {(form) => (
        <div className="space-y-2">
          <Label htmlFor="coupon-code">券码</Label>
          <Input id="coupon-code" placeholder="LAUNCH10" {...form.register("code")} />
          {form.formState.errors.code ? (
            <p className="text-xs text-destructive">{form.formState.errors.code.message}</p>
          ) : null}
          <p className="text-xs text-muted-foreground">
            {BILLING_ERROR_MESSAGES.BILLING_COUPON_ALREADY_REDEEMED}
          </p>
        </div>
      )}
    </FormDialog>
  );
}
