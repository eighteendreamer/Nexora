/**
 * 触发配置表单（**结构化 —— 不暴露 JSON**；`07-ui-pages.md` §4.4）。
 *
 * ## ⚠️ 为什么它是模块内组件（设计稿 §12.2 只列了三个组件 —— 这是实现期补充）
 *
 * §4.5 的「新建流水线」弹窗里写着「触发（**同 §4.4**）」—— 也就是**同一个表单**。
 * 抽成组件而不是写两份，是「同一形状多处 → 抽形状的家」的直接应用
 * （`MEMORY.md` 1.8）；设计稿的组件清单只是**当时想到的**，不是穷举。
 *
 * ## ⚠️ 前端**不校验** cron 语法（那是第二份实现）
 *
 * cron 的形状在**后端**（`CronGrammar`）；前端保存后由后端失败直出 message
 * （`07-ui-pages.md` §4.4 逐字）。这里只做「非空」的输入提示。
 *
 * ## ⚠️ 不变式 4（至少一种触发）**前端提前告知**
 *
 * 全关时本组件显示提示、调用方**禁用保存按钮** —— 但后端仍会拒
 * （`CI_DEFINITION_INVALID`）：前端只是提前告知，不是边界。
 */
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Switch } from "@/components/ui/switch";

import type { PipelineTriggers } from "../types";

/** 三个 provider 的常用事件名（⚠️ 后端**不做白名单** —— 这里只是常用项）。 */
const STANDARD_EVENTS = ["push", "tag", "pull_request"] as const;

/** 打开「定时」时的默认 cron（每天 02:00 —— 低峰期）。 */
const DEFAULT_CRON = "0 2 * * *";

export interface TriggersFormProps {
  value: PipelineTriggers;
  onChange: (next: PipelineTriggers) => void;
  disabled?: boolean;
}

/**
 * 触发配置表单。
 *
 * @param props 见 {@link TriggersFormProps}
 * @returns 表单
 */
export function TriggersForm({ value, onChange, disabled = false }: TriggersFormProps) {
  const webhook = value.webhook;
  const schedule = value.schedule;

  /**
   * 事件复选组的全集。
   *
   * ⚠️ **必须包含「当前已配置的非标准事件」**：后端允许任意 provider 事件名
   * （不做白名单），若只渲染三个标准项，用 API 建的 `release` 事件会**看不见**，
   * 而一旦保存就被**静默丢掉** —— 「取消勾选」的静默失效（`MEMORY.md` 4.18）。
   */
  const allEvents = Array.from(new Set<string>([...STANDARD_EVENTS, ...(webhook?.events ?? [])]));

  function setManual(next: boolean) {
    onChange({ ...value, manual: next });
  }

  function toggleWebhook(next: boolean) {
    onChange({
      ...value,
      webhook: next ? { events: ["push"], branches: [] } : null,
    });
  }

  function toggleEvent(event: string, checked: boolean) {
    if (webhook === null) {
      return;
    }
    const events = checked
      ? Array.from(new Set([...webhook.events, event]))
      : webhook.events.filter((item) => item !== event);
    onChange({ ...value, webhook: { ...webhook, events } });
  }

  function setBranches(raw: string) {
    if (webhook === null) {
      return;
    }
    const branches = raw
      .split(",")
      .map((item) => item.trim())
      .filter((item) => item !== "");
    onChange({ ...value, webhook: { ...webhook, branches } });
  }

  function toggleSchedule(next: boolean) {
    onChange({ ...value, schedule: next ? { cron: DEFAULT_CRON } : null });
  }

  function setCron(cron: string) {
    onChange({ ...value, schedule: { cron } });
  }

  const hasAny = value.manual || webhook !== null || schedule !== null;

  return (
    <div className="space-y-4">
      {/* 手动 */}
      <div className="flex items-center justify-between">
        <div>
          <Label htmlFor="trigger-manual">手动触发</Label>
          <p className="text-muted-foreground text-xs">允许在界面上点「触发」（以及 API 触发）。</p>
        </div>
        <Switch
          id="trigger-manual"
          checked={value.manual}
          disabled={disabled}
          onCheckedChange={setManual}
        />
      </div>

      {/* Webhook */}
      <div className="space-y-2 rounded-md border p-3">
        <div className="flex items-center justify-between">
          <div>
            <Label htmlFor="trigger-webhook">Webhook 触发</Label>
            <p className="text-muted-foreground text-xs">
              外部 Git 推事件时触发（需要在仓库页配置 webhook 地址）。
            </p>
          </div>
          <Switch
            id="trigger-webhook"
            checked={webhook !== null}
            disabled={disabled}
            onCheckedChange={toggleWebhook}
          />
        </div>

        {webhook !== null ? (
          <div className="space-y-2 pt-2">
            <Label>事件（按 provider 原样字符串）</Label>
            <div className="flex flex-wrap gap-3">
              {allEvents.map((event) => (
                <label key={event} className="flex items-center gap-1.5 text-sm">
                  <input
                    type="checkbox"
                    checked={webhook.events.includes(event)}
                    disabled={disabled}
                    onChange={(checked) => toggleEvent(event, checked.target.checked)}
                  />
                  <code className="font-mono text-xs">{event}</code>
                </label>
              ))}
            </div>
            {webhook.events.length === 0 ? (
              <p className="text-destructive text-xs">
                至少要勾选一个事件 —— 否则这个 webhook 永远不会命中（后端会拒）。
              </p>
            ) : null}

            <div className="space-y-1">
              <Label htmlFor="trigger-branches">分支过滤（逗号分隔；留空 = 全部分支）</Label>
              <Input
                id="trigger-branches"
                placeholder="main, release/*"
                disabled={disabled}
                value={webhook.branches.join(", ")}
                onChange={(event) => setBranches(event.target.value)}
              />
            </div>
          </div>
        ) : null}
      </div>

      {/* 定时 */}
      <div className="space-y-2 rounded-md border p-3">
        <div className="flex items-center justify-between">
          <div>
            <Label htmlFor="trigger-schedule">定时触发</Label>
            <p className="text-muted-foreground text-xs">
              平台停机时错过的档期<strong>不补跑</strong>。
            </p>
          </div>
          <Switch
            id="trigger-schedule"
            checked={schedule !== null}
            disabled={disabled}
            onCheckedChange={toggleSchedule}
          />
        </div>

        {schedule !== null ? (
          <div className="space-y-1 pt-2">
            <Label htmlFor="trigger-cron">cron（5 段式：分 时 日 月 周）</Label>
            <Input
              id="trigger-cron"
              placeholder={DEFAULT_CRON}
              disabled={disabled}
              value={schedule.cron}
              onChange={(event) => setCron(event.target.value)}
            />
            <p className="text-muted-foreground text-xs">
              语法不在前端校验 —— 保存后由后端给出具体错误。
            </p>
          </div>
        ) : null}
      </div>

      {!hasAny ? (
        <p className="text-destructive text-xs">
          至少要启用一种触发（手动 / Webhook / 定时）—— 否则流水线建了也永远不会跑。
        </p>
      ) : null}
    </div>
  );
}
