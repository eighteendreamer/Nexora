/**
 * 接受邀请页 `/invitations/:token`。
 *
 * 对应 07-ui-pages.md §4.6：**独立页面，不套后台外壳**——被邀请人此时可能还没有账号，
 * 给他一个带侧栏的后台界面是错位的。
 *
 * 与设计稿的偏差（必须说明）：
 * 设计稿希望页面展示「企业名称、邀请人、过期时间」，但后端**没有**按令牌查询邀请详情的
 * 接口（令牌只用于接受，不提供查询，见 04-api-contract.md §7.1 与决策 D27）。
 * 因此本页只能展示令牌本身，并要求填写账号标识后直接提交接受。
 */
import { useState } from "react";
import { useParams } from "react-router-dom";

import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { ApiError } from "@/lib/api-client";

import { useAcceptInvitation } from "../hooks/use-invitations";

/** 已知错误码 → 明确原因（设计稿要求：不能显示模糊的「操作失败」）。 */
const ERROR_TEXT: Record<string, string> = {
  INVITATION_NOT_FOUND: "邀请不存在或令牌无效，请确认链接是否完整。",
  INVITATION_EXPIRED: "该邀请已过期，请联系企业管理员重新发出邀请。",
  INVITATION_ALREADY_ACCEPTED: "该邀请已被接受，无需重复操作。",
  VALIDATION_ERROR: "账号标识不能为空。",
};

export function AcceptInvitationPage() {
  const params = useParams<{ token: string }>();
  const token = params.token ?? "";
  const acceptInvitation = useAcceptInvitation(token);
  const [userId, setUserId] = useState("");
  const [accepted, setAccepted] = useState(false);

  const error = acceptInvitation.error;
  const apiError = error instanceof ApiError ? error : undefined;
  const knownMessage = apiError ? ERROR_TEXT[apiError.code] : undefined;

  return (
    <div className="flex min-h-screen items-center justify-center bg-background p-6">
      <Card className="w-full max-w-md">
        <CardHeader>
          <CardTitle className="text-base">接受企业邀请</CardTitle>
        </CardHeader>
        <CardContent className="space-y-4">
          {accepted ? (
            <div className="space-y-2">
              <p className="text-sm">邀请已接受，你已加入该企业。</p>
              <p className="text-xs text-muted-foreground">
                账号绑定与后续登录流程由 Nexora_IAM（M03）提供，当前尚未接入。
              </p>
            </div>
          ) : (
            <>
              <div className="space-y-2">
                <Label htmlFor="invitation-token-display">邀请令牌</Label>
                <Input id="invitation-token-display" readOnly value={token} className="font-mono" />
              </div>

              <div className="space-y-2">
                <Label htmlFor="invitation-user-id">你的账号标识</Label>
                <Input
                  id="invitation-user-id"
                  value={userId}
                  placeholder="例如：u-10086"
                  onChange={(event) => setUserId(event.target.value)}
                />
                <p className="text-xs text-muted-foreground">
                  账号由 Nexora_IAM（M03）创建，当前尚未接入；此处先以标识完成绑定。
                </p>
              </div>

              {apiError ? (
                <div className="space-y-1">
                  <p className="text-sm text-destructive">
                    {knownMessage ?? `${apiError.message}（${apiError.code}）`}
                  </p>
                  {apiError.traceId ? (
                    <p className="text-xs text-muted-foreground">追踪号 {apiError.traceId}</p>
                  ) : null}
                </div>
              ) : null}

              <Button
                className="w-full"
                disabled={!userId.trim() || acceptInvitation.isPending}
                onClick={() =>
                  acceptInvitation.mutate(
                    { userId: userId.trim() },
                    { onSuccess: () => setAccepted(true) },
                  )
                }
              >
                {acceptInvitation.isPending ? "提交中…" : "接受邀请"}
              </Button>
            </>
          )}
        </CardContent>
      </Card>
    </div>
  );
}
