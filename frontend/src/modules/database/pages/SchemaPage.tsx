/**
 * Schema 页（`/database/schema`）—— `07-ui-pages.md` §四。
 *
 * ## ⚠️ 四层懒加载树（每层点开才拉 —— `04` §3.4 的四个端点）
 *
 * PG：库（单元素）→ schema → 表 → 列；MySQL：**单层语义**（没有 schema 层，
 * `GET /schemas` 返回空 → 直接展开到表）。层级差异不是本页的规则 ——
 * 它是后端 D108 统一层级模型的呈现；本页只按「上一层给了什么」渲染下一层。
 *
 * ## ⚠️ 两条交互纪律
 *
 * 1. **切换连接时重置整棵树**（防「旧库的表挂在新库下面」的脏组合）；
 * 2. 元数据失败（502 `DATABASE_METADATA_FAILED`）→ 错误卡 + **「去测试连接」** ——
 *    诊断动线：先把连接测通，再回来浏览。
 */
import { ChevronDown, ChevronRight, Database, FolderTree, RefreshCw, Table2 } from "lucide-react";
import { useState } from "react";
import { useNavigate } from "react-router-dom";

import { DataState } from "@/components/data-state";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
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

import {
  useColumns,
  useConnectionOptions,
  useDatabases,
  useSchemas,
  useTables,
} from "../hooks/use-database";
import { describeDatabaseError } from "../lib/database-error-messages";
import type { ColumnNode, DatabaseConnectionView, DatabaseKind, TableNode } from "../types";

export function SchemaPage() {
  const [connectionId, setConnectionId] = useState<number | null>(null);
  // ⚠️ 连接选择器的数据源是「连接列表」（不是派生 —— 这里没有鸡生蛋问题：
  //    浏览的前提本来就是「已有一条连接」）
  // ⚠️ 2026-11-02 修：原来复用 `useDatabaseConnections(1)`（**只取 20 条**）——
  //    而列表按 id 升序 ⇒ **新建的连接在最后一页**，下拉里根本看不到，
  //    用户会以为「建失败了」。改成「选择器专用的大页查询」（与 M13 规则页同一手法）。
  const connections = useConnectionOptions();
  const records = connections.data?.records ?? [];
  const selected = records.find((connection) => connection.id === connectionId) ?? null;

  return (
    <div className="space-y-4">
      <div>
        <h1 className="text-xl font-semibold tracking-tight">Schema 浏览</h1>
        <p className="text-muted-foreground text-sm">
          结构是<strong>实时</strong>从目标库读的（不落库）——库改了结构，这里刷新即可见。
        </p>
      </div>

      <div className="flex flex-wrap items-end gap-3">
        <div className="w-72 space-y-1">
          <Label htmlFor="schema-connection">连接</Label>
          <Select
            value={connectionId === null ? "" : String(connectionId)}
            onValueChange={(value) => {
              // ⚠️ 切换连接 → 整棵树重置（key 变化会卸载子树）
              setConnectionId(value === "" ? null : Number(value));
            }}
          >
            <SelectTrigger id="schema-connection">
              <SelectValue placeholder="选择一条连接" />
            </SelectTrigger>
            <SelectContent>
              {records.map((connection) => (
                <SelectItem key={connection.id} value={String(connection.id)}>
                  {connection.name} · {connection.host}/{connection.databaseName ?? "默认库"}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
      </div>

      <DataState
        loading={connections.isLoading}
        error={connections.error}
        empty={records.length === 0}
        emptyText="还没有数据库连接 —— 先到「数据库连接」页新建一条"
        onRetry={() => void connections.refetch()}
      >
        {selected === null ? (
          <p className="text-muted-foreground py-8 text-center text-sm">
            选择一条连接后开始浏览它的库结构。
          </p>
        ) : (
          // ⚠️ key = 连接 id：切连接时整棵树重建（含所有展开状态与缓存的子树）
          <DatabaseTree key={selected.id} connection={selected} />
        )}
      </DataState>
    </div>
  );
}

/** 单条连接的树（切连接时整个组件按 key 重建）。 */
function DatabaseTree({ connection }: { connection: DatabaseConnectionView }) {
  const databases = useDatabases(connection.id);

  if (databases.isLoading) {
    return <p className="text-muted-foreground text-sm">正在读取库列表…</p>;
  }
  if (databases.isError) {
    return <MetadataFailure connectionId={connection.id} error={databases.error} />;
  }
  const nodes = databases.data?.databases ?? [];
  return (
    <div className="space-y-2 rounded-md border p-3">
      {nodes.map((node) => (
        <DatabaseBranch
          key={node.name}
          connectionId={connection.id}
          kind={connection.kind}
          database={node.name}
        />
      ))}
    </div>
  );
}

/** 第 1 层节点：库（展开后拉 schema —— MySQL 单层直接到表）。 */
function DatabaseBranch({
  connectionId,
  kind,
  database,
}: {
  connectionId: number;
  kind: DatabaseKind;
  database: string;
}) {
  // PG 的库层只有一项（scope = 连接的默认库）→ 默认展开；MySQL 目录可能多项 → 手动展开
  const [open, setOpen] = useState(kind === "POSTGRESQL");
  const schemas = useSchemas(connectionId, database, open);
  const singleLayer = kind === "MYSQL";

  return (
    <div>
      <NodeRow
        open={open}
        icon={<Database className="size-3.5" />}
        label={database}
        onClick={() => setOpen((current) => !current)}
      />
      {open ? (
        <div className="ml-5 border-l pl-3">
          {singleLayer ? (
            <TablesPanel connectionId={connectionId} database={database} schema={null} />
          ) : schemas.isLoading ? (
            <p className="text-muted-foreground text-xs">读取 schema…</p>
          ) : schemas.isError ? (
            <MetadataFailure connectionId={connectionId} error={schemas.error} />
          ) : (
            (schemas.data?.schemas ?? []).map((schema) => (
              <SchemaBranch
                key={schema.name}
                connectionId={connectionId}
                database={database}
                schema={schema.name}
              />
            ))
          )}
        </div>
      ) : null}
    </div>
  );
}

/** 第 2 层节点：schema（PG）。 */
function SchemaBranch({
  connectionId,
  database,
  schema,
}: {
  connectionId: number;
  database: string;
  schema: string;
}) {
  const [open, setOpen] = useState(false);
  return (
    <div>
      <NodeRow
        open={open}
        icon={<FolderTree className="size-3.5" />}
        label={schema}
        onClick={() => setOpen((current) => !current)}
      />
      {open ? (
        <div className="ml-5 border-l pl-3">
          <TablesPanel connectionId={connectionId} database={database} schema={schema} />
        </div>
      ) : null}
    </div>
  );
}

/** 第 3 层：表层（关键字过滤 + truncated 提示）。 */
function TablesPanel({
  connectionId,
  database,
  schema,
}: {
  connectionId: number;
  database: string | null;
  schema: string | null;
}) {
  const [keyword, setKeyword] = useState("");
  const tables = useTables(connectionId, database, schema, keyword, true);

  if (tables.isLoading) {
    return <p className="text-muted-foreground text-xs">读取表…</p>;
  }
  if (tables.isError) {
    return <MetadataFailure connectionId={connectionId} error={tables.error} />;
  }
  const nodes = tables.data?.tables ?? [];
  return (
    <div className="space-y-1 py-1">
      <Input
        className="h-7 w-56 text-xs"
        placeholder="按名称过滤…"
        value={keyword}
        onChange={(event) => setKeyword(event.target.value)}
      />
      {nodes.length === 0 ? (
        <p className="text-muted-foreground text-xs">
          {keyword === "" ? "这个层里没有表或视图" : "没有匹配的表（换个关键字试试）"}
        </p>
      ) : (
        nodes.map((table) => (
          <TableBranch
            key={table.name}
            connectionId={connectionId}
            database={database}
            schema={schema}
            table={table}
          />
        ))
      )}
      {tables.data?.truncated ? (
        <p className="text-xs text-amber-600">
          仅显示前 {nodes.length} 张表 —— 输入关键字收窄（截断不是错误）
        </p>
      ) : null}
    </div>
  );
}

/** 第 3 层节点：表 / 视图（展开拉列）。 */
function TableBranch({
  connectionId,
  database,
  schema,
  table,
}: {
  connectionId: number;
  database: string | null;
  schema: string | null;
  table: TableNode;
}) {
  const [open, setOpen] = useState(false);
  const columns = useColumns(connectionId, database, schema, open ? table.name : null);

  return (
    <div>
      <NodeRow
        open={open}
        icon={<Table2 className="size-3.5" />}
        label={table.name}
        suffix={<span className="text-muted-foreground text-xs">{table.type}</span>}
        onClick={() => setOpen((current) => !current)}
      />
      {open ? (
        <div className="ml-5 border-l pl-3 py-1">
          {columns.isLoading ? (
            <p className="text-muted-foreground text-xs">读取列…</p>
          ) : columns.isError ? (
            <MetadataFailure connectionId={connectionId} error={columns.error} />
          ) : (
            (columns.data?.columns ?? []).map((column) => (
              <ColumnRow key={column.name} column={column} />
            ))
          )}
        </div>
      ) : null}
    </div>
  );
}

/** 第 4 层：列（名 · 类型名；BINARY 灰字）。 */
function ColumnRow({ column }: { column: ColumnNode }) {
  return (
    <div className="flex items-center gap-2 py-0.5 text-xs">
      <span className={column.kind === "BINARY" ? "text-muted-foreground" : ""}>{column.name}</span>
      <span className="text-muted-foreground">· {column.typeName}</span>
      {column.nullable ? null : <Badge variant="secondary">非空</Badge>}
    </div>
  );
}

/** 展开/收起行。 */
function NodeRow({
  open,
  icon,
  label,
  suffix,
  onClick,
}: {
  open: boolean;
  icon: React.ReactNode;
  label: string;
  suffix?: React.ReactNode;
  onClick: () => void;
}) {
  return (
    <button
      type="button"
      className="hover:bg-muted flex w-full items-center gap-2 rounded px-1 py-0.5 text-left text-sm"
      onClick={onClick}
    >
      {open ? <ChevronDown className="size-3.5" /> : <ChevronRight className="size-3.5" />}
      {icon}
      <span>{label}</span>
      {suffix}
    </button>
  );
}

/** 元数据失败卡（诊断动线：去连接页测这条连接）。 */
function MetadataFailure({ connectionId, error }: { connectionId: number; error: unknown }) {
  const navigate = useNavigate();
  return (
    <Alert variant="destructive">
      <AlertTitle>读取目标库结构失败</AlertTitle>
      <AlertDescription className="space-y-2">
        <p>{describeDatabaseError(error)}</p>
        <Button
          size="sm"
          variant="outline"
          onClick={() => void navigate(`/database?highlight=${connectionId}`)}
        >
          <RefreshCw className="mr-1 size-3.5" />
          去测试连接
        </Button>
      </AlertDescription>
    </Alert>
  );
}
