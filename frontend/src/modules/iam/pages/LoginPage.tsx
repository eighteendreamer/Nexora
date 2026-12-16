/**
 * 登录页 `/login`。
 *
 * <p>对应 {@code 07-ui-pages.md} §4.1：**独立页面，不套后台外壳**——
 * 未登录时给用户看侧栏是错位的。
 *
 * <p>与设计稿的一处偏差（需评审确认）：设计稿的登录表单只有登录名与密码，
 * 但登录名在租户内唯一，后端必须先知道租户（见后端 {@code WebSupport}）。
 * 因此这里多一个「租户标识」输入，并用 sessionStorage 记住上次值。
 */
import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { useForm } from "react-hook-form";
import { Navigate, useLocation, useNavigate } from "react-router-dom";
import { z } from "zod";

import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";

import { readStoredTenant } from "@/lib/tenant";

import { useAuthStore } from "../auth/auth-store";

const loginSchema = z.object({
  tenantId: z.string().min(1, "请填写租户标识"),
  username: z.string().min(1, "请填写登录名"),
  password: z.string().min(1, "请填写密码"),
});

type LoginFormValues = z.infer<typeof loginSchema>;

export function LoginPage() {
  const navigate = useNavigate();
  const location = useLocation();
  const status = useAuthStore((state) => state.status);
  const error = useAuthStore((state) => state.error);
  const login = useAuthStore((state) => state.login);
  const [submitting, setSubmitting] = useState(false);

  const form = useForm<LoginFormValues>({
    resolver: zodResolver(loginSchema),
    defaultValues: { tenantId: readStoredTenant(), username: "", password: "" },
  });

  // 已登录时直接回到目标页，避免停留在登录页
  if (status === "authenticated") {
    const from = (location.state as { from?: string } | null)?.from;
    return <Navigate to={from ?? "/"} replace />;
  }

  const onSubmit = form.handleSubmit(async (values) => {
    setSubmitting(true);
    try {
      await login({ username: values.username, password: values.password }, values.tenantId);
      const from = (location.state as { from?: string } | null)?.from;
      navigate(from ?? "/", { replace: true });
    } catch {
      // 错误已写入 store，由下方统一展示
    } finally {
      setSubmitting(false);
    }
  });

  return (
    <div className="flex min-h-screen items-center justify-center bg-background p-6">
      <Card className="w-full max-w-sm">
        <CardHeader>
          <CardTitle className="text-base">登录 Nexora</CardTitle>
        </CardHeader>
        <CardContent>
          <form className="space-y-4" onSubmit={onSubmit} noValidate>
            <div className="space-y-2">
              <Label htmlFor="login-tenant">租户标识（数字 ID）</Label>
              <Input
                id="login-tenant"
                placeholder="0 或业务租户数字 ID（如 1）"
                {...form.register("tenantId")}
              />
              <p className="text-xs text-muted-foreground">
                0 为平台管理上下文；进入项目、服务器、CI/CD 等业务模块请填写对应业务租户的数字 ID。
              </p>
              {form.formState.errors.tenantId ? (
                <p className="text-xs text-destructive">{form.formState.errors.tenantId.message}</p>
              ) : null}
            </div>

            <div className="space-y-2">
              <Label htmlFor="login-username">登录名</Label>
              <Input id="login-username" autoComplete="username" {...form.register("username")} />
              {form.formState.errors.username ? (
                <p className="text-xs text-destructive">{form.formState.errors.username.message}</p>
              ) : null}
            </div>

            <div className="space-y-2">
              <Label htmlFor="login-password">密码</Label>
              <Input
                id="login-password"
                type="password"
                autoComplete="current-password"
                {...form.register("password")}
              />
              {form.formState.errors.password ? (
                <p className="text-xs text-destructive">{form.formState.errors.password.message}</p>
              ) : null}
            </div>

            {error ? <p className="text-sm text-destructive">{error}</p> : null}

            <Button type="submit" className="w-full" disabled={submitting}>
              {submitting ? "登录中…" : "登录"}
            </Button>
          </form>
        </CardContent>
      </Card>
    </div>
  );
}
