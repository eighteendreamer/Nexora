/**
 * 服务器选择器（「Docker / Nginx / 进程」页共用）。
 *
 * ## ⚠️⚠️ 它复用 M10 的服务器列表，不新造接口
 *
 * 服务器是 **M10 的对象** —— M11 只是引用它。
 * 前端跨模块 import 在本仓库是既有约定（`project` 就 import 了 `organizationApi`），
 * 因此这里直接用 `@/modules/server/hooks/use-servers`。
 *
 * ## ⚠️ 它是「必须先选服务器」那三页的唯一落点
 *
 * `07-ui-pages` §2.4（进程）明写「必须先选服务器」；
 * Docker 与 Nginx 同理 —— 它们的资源是**某台机器上的**，不是全租户的。
 * ⚠️ 而「应用」页是**跨服务器**的（§2.5 有「来源」列），因此它**不用**这个组件。
 */
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { useServers } from "@/modules/server/hooks/use-servers";

/**
 * 服务器选择器。
 *
 * @param props.value      当前选中的服务器标识（`null` 表示未选）
 * @param props.onChange   变更回调
 * @param props.className  额外样式
 */
const ALL_SERVERS = "__all__";

export function ResourceServerSelect({
  value,
  onChange,
  includeAll = false,
  className,
}: {
  value: number | null;
  onChange: (serverId: number | null) => void;
  includeAll?: boolean;
  className?: string;
}) {
  // ⚠️ 一次取 100 台 —— 分页在这里没有意义（选择器不该有「下一页」）
  const servers = useServers({ pageNumber: 1, pageSize: 100 });
  const records = servers.data?.records ?? [];

  return (
    <Select
      value={value === null ? (includeAll ? ALL_SERVERS : "") : String(value)}
      onValueChange={(next) =>
        onChange(next === "" || next === ALL_SERVERS ? null : Number(next))
      }
    >
      <SelectTrigger className={className ?? "w-64"}>
        <SelectValue placeholder={includeAll ? "全部服务器" : "请选择服务器"} />
      </SelectTrigger>
      <SelectContent>
        {includeAll ? <SelectItem value={ALL_SERVERS}>全部服务器</SelectItem> : null}
        {records.map((server) => (
          <SelectItem key={server.id} value={String(server.id)}>
            {server.name}
          </SelectItem>
        ))}
      </SelectContent>
    </Select>
  );
}

/**
 * 未选服务器时的提示（三页共用，避免三处文案不一致）。
 *
 * @returns 提示节点
 */
export function ServerRequiredHint() {
  return (
    <p className="rounded-lg border border-dashed p-6 text-center text-sm text-muted-foreground">
      请先选择一台服务器
    </p>
  );
}
