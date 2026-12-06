/**
 * 请求体构造（`PATCH` 语义的 `clearXxx` 规则**只有一处实现**）。
 *
 * ## ⚠️⚠️ 为什么需要它
 *
 * JSON 里「字段缺失」与「字段为 `null`」在后端反序列化后**无法区分**，
 * 因此后端用**显式的 `clearXxx` 标志**表达「清空」：
 *
 * | 用户动作 | 应该发什么 |
 * |---|---|
 * | 没动描述 | **不发** `description`，**不发** `clearDescription` |
 * | 把描述改成别的文字 | 发 `description: "新文字"` |
 * | 把描述清空 | 发 `clearDescription: true`（**不发** `description`） |
 *
 * **写错的后果**（两者都**不报错**）：
 * - 把「没动」当成「清空」→ 用户只改名字，描述被**静默删掉**
 * - 把「清空」当成「没动」→ 用户删掉描述后保存，描述**又回来了**
 *
 * 与 M09 同源：把这条规则收在一处，而不是在提交处临时判断 ——
 * 「新建」与「编辑」两条路径各判一遍**必然分叉**。
 *
 * ## ⚠️ 三组「值 + 清空标志」的形状**各不相同**
 *
 * | 字段 | 表达「清空」的方式 |
 * |---|---|
 * | `credentialId` | `clearCredential: true`（**解绑凭据**） |
 * | `groupId` | `clearGroup: true`（**移出分组**） |
 * | `description` | `clearDescription: true` |
 *
 * ⚠️ 注意 `credentialId` / `groupId` 传 `null` 是**合法的**「解绑」语义，
 * 但后端仍然要求用标志表达 —— 因为 record 分不清「缺失」与 `null`。
 */
import type { CreateServerPayload, ServerEnvironment, UpdateServerPayload } from "../types";

/** 表单值（与 `ServerFormDialog` 的 zod schema 对应）。 */
export interface ServerFormValues {
  name: string;
  host: string;
  port: string;
  sshUser: string;
  credentialId: string;
  groupId: string;
  environment: ServerEnvironment;
  description: string;
  tagIds: number[];
  privateIp?: string;
  cloudProvider?: string;
  region?: string;
  ownerName?: string;
}

/**
 * 构造创建请求体。
 *
 * @param values 表单值
 * @returns 请求体
 */
export function buildServerCreatePayload(values: ServerFormValues): CreateServerPayload {
  const port = parsePositiveInt(values.port);
  const credentialId = parsePositiveInt(values.credentialId);
  const groupId = parsePositiveInt(values.groupId);
  const description = values.description.trim();
  const privateIp = (values.privateIp ?? "").trim();
  const cloudProvider = (values.cloudProvider ?? "").trim();
  const region = (values.region ?? "").trim();
  const ownerName = (values.ownerName ?? "").trim();

  return {
    name: values.name.trim(),
    host: values.host.trim(),
    // ⚠️ 端口留空 = **不发该字段**（后端默认 22），而不是发 0
    ...(port === null ? {} : { port }),
    sshUser: values.sshUser.trim(),
    credentialId,
    groupId,
    environment: values.environment,
    description: description === "" ? null : description,
    tagIds: values.tagIds,
    ...(privateIp !== "" ? { privateIp } : {}),
    ...(cloudProvider !== "" ? { cloudProvider } : {}),
    ...(region !== "" ? { region } : {}),
    ...(ownerName !== "" ? { ownerName } : {}),
  };
}

/**
 * 构造更新请求体（**只发用户改过的字段**）。
 *
 * ⚠️ 「用户没碰过的字段不该出现在请求里」这条纪律，
 * 让「我改了什么」在请求体里一眼可见（排障时极有价值）。
 *
 * @param version  乐观锁版本
 * @param next     用户提交后的表单值
 * @param initial  打开对话框时的表单值
 * @returns 请求体
 */
export function buildServerUpdatePayload(
  version: number,
  next: ServerFormValues,
  initial: ServerFormValues,
): UpdateServerPayload {
  const payload: UpdateServerPayload = { version };

  if (next.name.trim() !== initial.name.trim()) {
    payload.name = next.name.trim();
  }
  if (next.host.trim() !== initial.host.trim()) {
    payload.host = next.host.trim();
  }
  if (next.port.trim() !== initial.port.trim()) {
    const port = parsePositiveInt(next.port);
    if (port !== null) {
      payload.port = port;
    }
  }
  if (next.sshUser.trim() !== initial.sshUser.trim()) {
    payload.sshUser = next.sshUser.trim();
  }
  if (next.environment !== initial.environment) {
    payload.environment = next.environment;
  }

  // ── 三组「值 / 清空」────────────────────────────────────────
  const credentialId = parsePositiveInt(next.credentialId);
  if (credentialId === null && parsePositiveInt(initial.credentialId) !== null) {
    payload.clearCredential = true;
  } else if (credentialId !== null && credentialId !== parsePositiveInt(initial.credentialId)) {
    payload.credentialId = credentialId;
  }

  const groupId = parsePositiveInt(next.groupId);
  if (groupId === null && parsePositiveInt(initial.groupId) !== null) {
    payload.clearGroup = true;
  } else if (groupId !== null && groupId !== parsePositiveInt(initial.groupId)) {
    payload.groupId = groupId;
  }

  const description = next.description.trim();
  const initialDescription = initial.description.trim();
  if (description === "" && initialDescription !== "") {
    payload.clearDescription = true;
  } else if (description !== "" && description !== initialDescription) {
    payload.description = description;
  }

  applyOptionalStringDiff(
    next.privateIp ?? "",
    initial.privateIp ?? "",
    (v) => {
      payload.privateIp = v;
    },
    () => {
      payload.clearPrivateIp = true;
    },
  );
  applyOptionalStringDiff(
    next.cloudProvider ?? "",
    initial.cloudProvider ?? "",
    (v) => {
      payload.cloudProvider = v;
    },
    () => {
      payload.clearCloudProvider = true;
    },
  );
  applyOptionalStringDiff(
    next.region ?? "",
    initial.region ?? "",
    (v) => {
      payload.region = v;
    },
    () => {
      payload.clearRegion = true;
    },
  );
  applyOptionalStringDiff(
    next.ownerName ?? "",
    initial.ownerName ?? "",
    (v) => {
      payload.ownerName = v;
    },
    () => {
      payload.clearOwnerName = true;
    },
  );

  return payload;
}

/**
 * 可选字符串字段的 PATCH 差异计算。
 */
function applyOptionalStringDiff(
  nextRaw: string,
  initialRaw: string,
  onSet: (value: string) => void,
  onClear: () => void,
): void {
  const next = nextRaw.trim();
  const initial = initialRaw.trim();
  if (next === "" && initial !== "") {
    onClear();
  } else if (next !== "" && next !== initial) {
    onSet(next);
  }
}

/**
 * 解析正整数（空串 / 非法返回 `null`）。
 *
 * @param value 文本
 * @returns 正整数；无法解析时返回 `null`
 */
export function parsePositiveInt(value: string): number | null {
  const trimmed = value.trim();
  if (trimmed === "") {
    return null;
  }
  const parsed = Number(trimmed);
  if (!Number.isInteger(parsed) || parsed <= 0) {
    return null;
  }
  return parsed;
}
