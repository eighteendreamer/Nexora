/**
 * 凭据下拉（**只选，不显示内容**）。
 *
 * ## ⚠️ 它展示的是**名称**，不是密钥
 *
 * 后端列表接口**只返回元数据**（`04-api-contract.md` §1.2），
 * 而 {@link ServerCredential} 这个类型**根本没有承载密钥的字段**。
 * 因此「不小心把密钥渲染出来」在**类型层面不可能** ——
 * 这个组件连能渲染的密钥数据都拿不到。
 *
 * ## ⚠️ 退役的凭据**不在这里出现**
 *
 * `status === "RETIRED"` 的凭据**不能用于连接**（`credential.requireUsable()`），
 * 选中它会让「保存成功但连不上」。因此下拉里过滤掉它们 ——
 * 而不是「显示出来但连接时报错」。
 */
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";

import { useCredentials } from "../hooks/use-server-credentials";

/** 「不使用凭据」的哨兵值（Radix 不接受空串）。 */
export const NO_CREDENTIAL = "__none__";

export interface ServerCredentialSelectProps {
  /** 当前值（`null` 表示未绑定）。 */
  value: number | null;
  /** 变更回调。 */
  onChange: (credentialId: number | null) => void;
  /** 控件 id。 */
  id?: string;
  /** 是否禁用。 */
  disabled?: boolean;
  /** 宽度类名。 */
  className?: string;
}

/**
 * 凭据下拉。
 *
 * @param props 组件属性
 */
export function ServerCredentialSelect({
  value,
  onChange,
  id,
  disabled = false,
  className = "w-56",
}: ServerCredentialSelectProps) {
  const { data: credentials = [] } = useCredentials();
  // ⚠️ 退役的凭据不能用于连接，因此不进入选项
  const usable = credentials.filter((item) => item.status === "ACTIVE");

  return (
    <Select
      value={value === null ? NO_CREDENTIAL : String(value)}
      onValueChange={(next) => onChange(next === NO_CREDENTIAL ? null : Number(next))}
      disabled={disabled}
    >
      <SelectTrigger id={id} className={className}>
        <SelectValue placeholder="未绑定凭据" />
      </SelectTrigger>
      <SelectContent>
        <SelectItem value={NO_CREDENTIAL}>不使用凭据</SelectItem>
        {usable.map((credential) => (
          <SelectItem key={credential.id} value={String(credential.id)}>
            {credential.name}（{credential.type === "SSH_KEY" ? "密钥" : "密码"}）
          </SelectItem>
        ))}
      </SelectContent>
    </Select>
  );
}
