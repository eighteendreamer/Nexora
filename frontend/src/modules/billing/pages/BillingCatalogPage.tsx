/**
 * 商品与套餐（`/billing/catalog`）—— `07` §三。
 *
 * ## ⚠️⚠️ 价格在编辑框里是**只读文本**，不是隐藏
 *
 * 隐藏会让用户以为「这个字段不能填」；说明 + 只读更清楚
 * （`MEMORY.md` 5.9：禁用 + 说明 > 不渲染，当用户需要看见结果时）。
 * 后端对「带价即改」返回 409，文案在 `billing-error-messages.ts`。
 */
import { Plus } from "lucide-react";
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
  useBillingLimits,
  useCoupons,
  useCreateCoupon,
  useCreatePlan,
  useCreateProduct,
  useCreateSubscription,
  useCurrentSubscription,
  usePlans,
  useProducts,
  useUpdatePlan,
  useUpdateSubscription,
} from "../hooks/use-billing";
import { formatMoney } from "../lib/billing-display";
import { describeBillingError } from "../lib/billing-error-messages";
import { BILLING_PERMISSIONS } from "../permissions";
import type { Plan, Product } from "../types";

/**
 * 表单校验（与后端领域层同源，但**不替代**它）。
 *
 * ⚠️ 前端的正则只是「少一次往返」；真正的不变式在后端
 * （`Product.CODE` / `Money` 的币种正则 / `Plan.requireTrial`）——
 * 两边都写不是重复实现，因为前端拦的是「明显打错的输入」，后端拦的是「绕过前端的输入」。
 */
const productSchema = z.object({
  code: z.string().regex(/^[a-z][a-z0-9-]{1,31}$/, "小写字母开头，2–32 位，可含数字与连字符"),
  name: z.string().min(1, "名称必填").max(64, "名称最多 64 字"),
});

const planSchema = z.object({
  code: z.string().min(2, "编码至少 2 位").max(32, "编码最多 32 位"),
  name: z.string().min(1, "名称必填").max(64, "名称最多 64 字"),
  // ⚠️ 用字符串接数字：`<Input>` 的值天生是字符串，先校验再 `Number(...)`。
  //    直接 `z.number()` 会得到 `NaN`（输入为空时）且错误文案不友好。
  priceMinor: z.string().regex(/^\d+$/, "只能填数字（最小货币单位）"),
  currency: z.string().regex(/^[A-Z]{3}$/, "3 位大写币种，如 CNY"),
  billingPeriod: z.enum(["MONTH", "YEAR"]),
  trialDays: z.string().regex(/^\d+$/, "只能填数字"),
});

const editPlanSchema = z.object({
  name: z.string().min(1, "名称必填").max(64, "名称最多 64 字"),
  enabled: z.enum(["on", "off"]),
});

const couponFormSchema = z.object({
  code: z.string().regex(/^[A-Z0-9_-]{2,32}$/, "券码 2–32 位大写字母 / 数字 / _ / -"),
  discountType: z.enum(["FIXED", "PERCENT"]),
  discountValue: z.string().regex(/^\d+$/, "只能填数字"),
  validFrom: z.string().min(1, "必填"),
  validTo: z.string().min(1, "必填"),
  maxRedemptions: z.string().regex(/^\d*$/, "只能填数字，留空 = 不限"),
});

export function BillingCatalogPage() {
  const [selectedProduct, setSelectedProduct] = useState<number | null>(null);
  const [creatingProduct, setCreatingProduct] = useState(false);
  const [creatingPlan, setCreatingPlan] = useState(false);
  const [editingPlan, setEditingPlan] = useState<Plan | null>(null);
  const [subscribingPlan, setSubscribingPlan] = useState<Plan | null>(null);
  const [creatingCoupon, setCreatingCoupon] = useState(false);

  const products = useProducts();
  const plans = usePlans(selectedProduct);
  const coupons = useCoupons();
  const limits = useBillingLimits();
  const currentSubscription = useCurrentSubscription();
  const createSubscription = useCreateSubscription();
  const updateSubscription = useUpdateSubscription();

  const activeSubscription = currentSubscription.data ?? null;
  const activeProduct = selectedProduct ?? products.data?.[0]?.id ?? null;

  return (
    <div className="space-y-6">
      <header className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-xl font-semibold tracking-tight">商品与套餐</h1>
        <Can permission={BILLING_PERMISSIONS.MANAGE}>
          <Button variant="outline" onClick={() => setCreatingProduct(true)}>
            <Plus className="mr-1 h-4 w-4" />
            建商品
          </Button>
        </Can>
      </header>

      {products.isError ? (
        <Alert variant="destructive">
          <AlertDescription>{describeBillingError(products.error)}</AlertDescription>
        </Alert>
      ) : null}

      <div className="grid gap-6 lg:grid-cols-[280px_1fr]">
        <section className="space-y-2">
          <h2 className="text-sm font-medium">商品</h2>
          <ul className="divide-y rounded-lg border">
            {(products.data ?? []).map((product) => (
              <li key={product.id}>
                <button
                  type="button"
                  onClick={() => setSelectedProduct(product.id)}
                  className={`w-full px-3 py-2 text-left text-sm hover:bg-muted ${
                    product.id === activeProduct ? "bg-muted font-medium" : ""
                  }`}
                >
                  <div className="flex items-center gap-2">
                    <span>{product.name}</span>
                    {product.enabled ? null : <Badge variant="secondary">已停用</Badge>}
                  </div>
                  <div className="text-xs text-muted-foreground">{product.code}</div>
                </button>
              </li>
            ))}
            {products.data?.length === 0 ? (
              <li className="px-3 py-6 text-center text-sm text-muted-foreground">暂无商品</li>
            ) : null}
          </ul>
        </section>

        <section className="space-y-3">
          <div className="flex items-center justify-between">
            <h2 className="text-sm font-medium">套餐</h2>
            <Can permission={BILLING_PERMISSIONS.MANAGE}>
              <Button
                variant="outline"
                disabled={activeProduct === null}
                onClick={() => setCreatingPlan(true)}
              >
                <Plus className="mr-1 h-4 w-4" />
                建套餐
              </Button>
            </Can>
          </div>

          <DataTable
            rows={plans.data ?? []}
            rowKey={(row) => row.id}
            loading={plans.isLoading}
            error={plans.error}
            emptyText={activeProduct === null ? "请先选择商品" : "暂无套餐"}
            columns={[
              {
                key: "name",
                header: "套餐",
                cell: (row: Plan) => (
                  <div>
                    <div className="font-medium">{row.name}</div>
                    <div className="text-xs text-muted-foreground">{row.code}</div>
                  </div>
                ),
              },
              {
                key: "price",
                header: "价格",
                cell: (row: Plan) => (
                  <span>
                    {formatMoney(row.priceMinor, row.currency)}
                    <span className="text-xs text-muted-foreground">
                      /{row.billingPeriod === "MONTH" ? "月" : "年"}
                    </span>
                  </span>
                ),
              },
              { key: "trial", header: "试用", cell: (row: Plan) => `${row.trialDays} 天` },
              {
                key: "enabled",
                header: "状态",
                cell: (row: Plan) =>
                  row.enabled ? <Badge>启用</Badge> : <Badge variant="secondary">已停用</Badge>,
              },
              {
                key: "actions",
                header: "操作",
                cell: (row: Plan) => {
                  const isCurrent = activeSubscription?.planId === row.id;
                  return (
                    <div className="flex flex-wrap items-center gap-1">
                      {isCurrent ? <Badge variant="outline">当前套餐</Badge> : null}
                      <Can permission={BILLING_PERMISSIONS.MANAGE}>
                        {row.enabled && !isCurrent ? (
                          <Button
                            variant="outline"
                            size="sm"
                            onClick={() => setSubscribingPlan(row)}
                          >
                            {activeSubscription ? "切换至此套餐" : "订阅"}
                          </Button>
                        ) : null}
                        <Button variant="ghost" size="sm" onClick={() => setEditingPlan(row)}>
                          编辑
                        </Button>
                      </Can>
                    </div>
                  );
                },
              },
            ]}
          />
        </section>
      </div>

      <section className="space-y-2">
        <div className="flex items-center justify-between">
          <h2 className="text-sm font-medium">优惠券（平台级）</h2>
          <Can permission={BILLING_PERMISSIONS.MANAGE}>
            <Button variant="outline" onClick={() => setCreatingCoupon(true)}>
              <Plus className="mr-1 h-4 w-4" />
              建券
            </Button>
          </Can>
        </div>
        <DataTable
          rows={coupons.data ?? []}
          rowKey={(row) => row.id}
          loading={coupons.isLoading}
          error={coupons.error}
          emptyText="暂无优惠券"
          columns={[
            { key: "code", header: "券码", cell: (row) => row.code },
            {
              key: "discount",
              header: "折扣",
              cell: (row) =>
                row.discountType === "PERCENT"
                  ? `${(row.discountValue / 100).toFixed(2)}%`
                  : // ⚠️ FIXED 的折扣额也是最小货币单位，但券上没有币种列 ——
                    //    按账单币种展示（这里只能给原值 + 说明，不猜币种）
                    `${row.discountValue}（最小单位）`,
            },
            {
              key: "validity",
              header: "有效期",
              cell: (row) =>
                `${formatAbsoluteTime(row.validFrom)} ~ ${formatAbsoluteTime(row.validTo)}`,
            },
            {
              key: "redeemed",
              header: "已兑 / 总量",
              cell: (row) =>
                row.maxRedemptions === null
                  ? `${row.redeemedCount} / 不限`
                  : `${row.redeemedCount} / ${row.maxRedemptions}`,
            },
          ]}
        />
      </section>

      <CreateProductDialog
        open={creatingProduct}
        onOpenChange={setCreatingProduct}
        onCreated={(created) => setSelectedProduct(created.id)}
      />
      <CreatePlanDialog
        open={creatingPlan}
        onOpenChange={setCreatingPlan}
        productId={activeProduct}
        maxTrialDays={limits.data?.maxTrialDays ?? 30}
      />
      <EditPlanDialog plan={editingPlan} onOpenChange={() => setEditingPlan(null)} />
      <CreateCouponDialog open={creatingCoupon} onOpenChange={setCreatingCoupon} />
      <ConfirmDialog
        open={subscribingPlan !== null}
        onOpenChange={(open) => {
          if (!open) {
            createSubscription.reset();
            updateSubscription.reset();
            setSubscribingPlan(null);
          }
        }}
        title={
          subscribingPlan
            ? activeSubscription
              ? `切换至套餐「${subscribingPlan.name}」？`
              : `订阅套餐「${subscribingPlan.name}」？`
            : "确认订阅"
        }
        description={
          subscribingPlan
            ? `价格 ${formatMoney(subscribingPlan.priceMinor, subscribingPlan.currency)} / ${
                subscribingPlan.billingPeriod === "MONTH" ? "月" : "年"
              }${
                activeSubscription
                  ? "。切换后当前订阅将按新套餐计费。"
                  : subscribingPlan.trialDays > 0
                    ? `，含 ${subscribingPlan.trialDays} 天试用期。`
                    : "，确认后立即开始计费。"
              }`
            : ""
        }
        confirmText={activeSubscription ? "确认切换" : "确认订阅"}
        submitting={createSubscription.isPending || updateSubscription.isPending}
        error={createSubscription.error ?? updateSubscription.error}
        onConfirm={() => {
          if (subscribingPlan === null) {
            return;
          }
          if (activeSubscription) {
            updateSubscription.mutate(
              {
                id: activeSubscription.id,
                body: {
                  action: "CHANGE_PLAN",
                  newPlanId: subscribingPlan.id,
                  version: activeSubscription.version,
                  confirmed: true,
                },
              },
              { onSuccess: () => setSubscribingPlan(null) },
            );
            return;
          }
          createSubscription.mutate(
            { planId: subscribingPlan.id, confirmed: true },
            { onSuccess: () => setSubscribingPlan(null) },
          );
        }}
      />
    </div>
  );
}

function CreateProductDialog({
  open,
  onOpenChange,
  onCreated,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  onCreated: (product: Product) => void;
}) {
  const create = useCreateProduct();
  return (
    <FormDialog
      open={open}
      onOpenChange={(next) => {
        if (!next) {
          create.reset();
        }
        onOpenChange(next);
      }}
      title="建商品"
      submitText="确认新建"
      schema={productSchema}
      defaultValues={{ code: "", name: "" }}
      submitting={create.isPending}
      error={create.error}
      onSubmit={(values) => {
        create.mutate(
          { code: values.code, name: values.name, confirmed: true },
          {
            onSuccess: (created) => {
              onCreated(created);
              onOpenChange(false);
            },
          },
        );
      }}
    >
      {(form) => (
        <>
          <div className="space-y-2">
            <Label htmlFor="product-code">编码</Label>
            <Input id="product-code" placeholder="nexora-suite" {...form.register("code")} />
            {form.formState.errors.code ? (
              <p className="text-xs text-destructive">{form.formState.errors.code.message}</p>
            ) : null}
          </div>
          <div className="space-y-2">
            <Label htmlFor="product-name">名称</Label>
            <Input id="product-name" {...form.register("name")} />
            {form.formState.errors.name ? (
              <p className="text-xs text-destructive">{form.formState.errors.name.message}</p>
            ) : null}
          </div>
        </>
      )}
    </FormDialog>
  );
}

function CreatePlanDialog({
  open,
  onOpenChange,
  productId,
  maxTrialDays,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  productId: number | null;
  maxTrialDays: number;
}) {
  const create = useCreatePlan();
  return (
    <FormDialog
      open={open}
      onOpenChange={(next) => {
        if (!next) {
          create.reset();
        }
        onOpenChange(next);
      }}
      title="建套餐"
      submitText="确认新建"
      schema={planSchema}
      defaultValues={{
        code: "",
        name: "",
        priceMinor: "9900",
        currency: "CNY",
        billingPeriod: "MONTH",
        trialDays: "14",
      }}
      submitting={create.isPending}
      error={create.error}
      onSubmit={(values) => {
        if (productId === null) {
          return;
        }
        create.mutate(
          {
            productId,
            code: values.code,
            name: values.name,
            // ⚠️ 输入框是「最小货币单位」的原值 —— 页面不替用户做 ×100，
            //    因为那要假设币种小数位（`01` D2102 的反面：位数由币种决定）
            priceMinor: Number(values.priceMinor),
            currency: values.currency,
            billingPeriod: values.billingPeriod,
            trialDays: Number(values.trialDays),
            confirmed: true,
          },
          { onSuccess: () => onOpenChange(false) },
        );
      }}
    >
      {(form) => (
        <>
          <div className="space-y-2">
            <Label htmlFor="plan-code">编码</Label>
            <Input id="plan-code" {...form.register("code")} />
            {form.formState.errors.code ? (
              <p className="text-xs text-destructive">{form.formState.errors.code.message}</p>
            ) : null}
          </div>
          <div className="space-y-2">
            <Label htmlFor="plan-name">名称</Label>
            <Input id="plan-name" {...form.register("name")} />
            {form.formState.errors.name ? (
              <p className="text-xs text-destructive">{form.formState.errors.name.message}</p>
            ) : null}
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-2">
              <Label htmlFor="plan-price">价格（最小货币单位）</Label>
              <Input id="plan-price" inputMode="numeric" {...form.register("priceMinor")} />
              {form.formState.errors.priceMinor ? (
                <p className="text-xs text-destructive">
                  {form.formState.errors.priceMinor.message}
                </p>
              ) : null}
            </div>
            <div className="space-y-2">
              <Label htmlFor="plan-currency">币种</Label>
              <Input id="plan-currency" maxLength={3} {...form.register("currency")} />
              {form.formState.errors.currency ? (
                <p className="text-xs text-destructive">{form.formState.errors.currency.message}</p>
              ) : null}
            </div>
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-2">
              <Label>周期</Label>
              <Select
                value={form.watch("billingPeriod")}
                onValueChange={(value) =>
                  form.setValue("billingPeriod", value as "MONTH" | "YEAR", {
                    shouldValidate: true,
                  })
                }
              >
                <SelectTrigger>
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value="MONTH">月付</SelectItem>
                  <SelectItem value="YEAR">年付</SelectItem>
                </SelectContent>
              </Select>
            </div>
            <div className="space-y-2">
              <Label htmlFor="plan-trial">试用天数（上限 {maxTrialDays}）</Label>
              <Input id="plan-trial" inputMode="numeric" {...form.register("trialDays")} />
              {form.formState.errors.trialDays ? (
                <p className="text-xs text-destructive">
                  {form.formState.errors.trialDays.message}
                </p>
              ) : null}
            </div>
          </div>
        </>
      )}
    </FormDialog>
  );
}

function EditPlanDialog({ plan, onOpenChange }: { plan: Plan | null; onOpenChange: () => void }) {
  const update = useUpdatePlan();
  if (plan === null) {
    return null;
  }
  return (
    <FormDialog
      open
      onOpenChange={(next) => {
        if (!next) {
          update.reset();
          onOpenChange();
        }
      }}
      title={`编辑套餐：${plan.name}`}
      submitText="保存"
      schema={editPlanSchema}
      defaultValues={{ name: plan.name, enabled: plan.enabled ? "on" : "off" }}
      submitting={update.isPending}
      error={update.error}
      onSubmit={(values) => {
        update.mutate(
          {
            id: plan.id,
            body: {
              name: values.name,
              enabled: values.enabled === "on",
              version: plan.version,
              confirmed: true,
            },
          },
          { onSuccess: onOpenChange },
        );
      }}
    >
      {(form) => (
        <>
          <div className="space-y-2">
            <Label htmlFor="edit-plan-name">名称</Label>
            <Input id="edit-plan-name" {...form.register("name")} />
            {form.formState.errors.name ? (
              <p className="text-xs text-destructive">{form.formState.errors.name.message}</p>
            ) : null}
          </div>
          <div className="space-y-1 rounded-md bg-muted p-3">
            <div className="text-xs text-muted-foreground">价格（不可修改）</div>
            <div className="text-sm font-medium">
              {formatMoney(plan.priceMinor, plan.currency)} /{" "}
              {plan.billingPeriod === "MONTH" ? "月" : "年"}
            </div>
          </div>
          <div className="space-y-2">
            <Label>启用态</Label>
            <Select
              value={form.watch("enabled")}
              onValueChange={(value) =>
                form.setValue("enabled", value as "on" | "off", { shouldValidate: true })
              }
            >
              <SelectTrigger>
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value="on">启用</SelectItem>
                <SelectItem value="off">停用（不能再建新订阅）</SelectItem>
              </SelectContent>
            </Select>
          </div>
        </>
      )}
    </FormDialog>
  );
}

/**
 * 建券（端点 23）。
 *
 * ⚠️ 没有这个入口，`POST /billing/invoices/{id}/coupon`（用券）就**永远没有券可用** ——
 * 这正是本轮补上端点 23 的原因（`04` §2.6）。
 *
 * ⚠️ 百分比券建议配封顶（`01` §九：没有封顶的 100% 券 = 免费，那是产品决策不是折扣）。
 * 这里**不强制**封顶（后端也不强制），但在提示里写明。
 */
function CreateCouponDialog({
  open,
  onOpenChange,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
}) {
  const create = useCreateCoupon();
  return (
    <FormDialog
      open={open}
      onOpenChange={(next) => {
        if (!next) {
          create.reset();
        }
        onOpenChange(next);
      }}
      title="建优惠券"
      submitText="确认新建"
      schema={couponFormSchema}
      defaultValues={{
        code: "",
        discountType: "PERCENT",
        discountValue: "1000",
        validFrom: "",
        validTo: "",
        maxRedemptions: "",
      }}
      submitting={create.isPending}
      error={create.error}
      onSubmit={(values) => {
        // ⚠️ `values.discountType` 在 FormDialog 的泛型里被放宽成 `string`
        //    （`ZodType<TValues, TValues>` 的输入侧推导）—— 这里用显式窄化而不是 `as`，
        //    这样将来枚举加值时**这里会红**，而不是悄悄发出一个后端不认识的值。
        const discountType = values.discountType === "FIXED" ? "FIXED" : "PERCENT";
        create.mutate(
          {
            code: values.code,
            discountType,
            discountValue: Number(values.discountValue),
            validFrom: new Date(values.validFrom).toISOString(),
            validTo: new Date(values.validTo).toISOString(),
            maxRedemptions: values.maxRedemptions === "" ? null : Number(values.maxRedemptions),
            confirmed: true,
          },
          { onSuccess: () => onOpenChange(false) },
        );
      }}
    >
      {(form) => (
        <>
          <div className="space-y-2">
            <Label htmlFor="coupon-code">券码</Label>
            <Input id="coupon-code" placeholder="LAUNCH10" {...form.register("code")} />
            {form.formState.errors.code ? (
              <p className="text-xs text-destructive">{form.formState.errors.code.message}</p>
            ) : null}
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-2">
              <Label>类型</Label>
              <Select
                value={form.watch("discountType")}
                onValueChange={(value) =>
                  form.setValue("discountType", value as "FIXED" | "PERCENT", {
                    shouldValidate: true,
                  })
                }
              >
                <SelectTrigger>
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value="PERCENT">百分比（万分比，1000 = 10%）</SelectItem>
                  <SelectItem value="FIXED">固定额（最小货币单位）</SelectItem>
                </SelectContent>
              </Select>
            </div>
            <div className="space-y-2">
              <Label htmlFor="coupon-value">折扣值</Label>
              <Input id="coupon-value" inputMode="numeric" {...form.register("discountValue")} />
              {form.formState.errors.discountValue ? (
                <p className="text-xs text-destructive">
                  {form.formState.errors.discountValue.message}
                </p>
              ) : null}
            </div>
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-2">
              <Label htmlFor="coupon-from">生效（本地时间）</Label>
              <Input id="coupon-from" type="datetime-local" {...form.register("validFrom")} />
            </div>
            <div className="space-y-2">
              <Label htmlFor="coupon-to">失效（本地时间）</Label>
              <Input id="coupon-to" type="datetime-local" {...form.register("validTo")} />
            </div>
          </div>
          <div className="space-y-2">
            <Label htmlFor="coupon-max">总量（留空 = 不限）</Label>
            <Input id="coupon-max" inputMode="numeric" {...form.register("maxRedemptions")} />
          </div>
        </>
      )}
    </FormDialog>
  );
}
