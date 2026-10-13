package com.nexora.database.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import com.nexora.database.adapter.input.web.dto.ColumnsResponse;
import com.nexora.database.adapter.input.web.dto.DatabasesResponse;
import com.nexora.database.adapter.input.web.dto.SchemasResponse;
import com.nexora.database.adapter.input.web.dto.TablesResponse;
import com.nexora.database.application.SchemaQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 元数据端点（{@code 04} §2.2 的端点 6–9 —— 树形懒加载，每层一次调用）。
 *
 * <p>⚠️ 元数据是<strong>实时</strong>读目标库的（{@code 00} D8：不落库——
 * 「快照是会撒谎的副本」）。表层带 {@code keyword} + {@code limit} + {@code truncated}。
 * 失败（连不上/读不到）→ 502 {@code DATABASE_METADATA_FAILED}（引导用「测试连接」定位）。
 */
@Tag(name = "数据库元数据", description = "库/模式/表/列的树形浏览")
@RestController
@RequestMapping("/api/v1/database/connections/{id}")
public class DatabaseSchemaController {

    private final SchemaQueryService schemaQueryService;

    /**
     * 构造。
     *
     * @param schemaQueryService 元数据查询服务
     */
    public DatabaseSchemaController(SchemaQueryService schemaQueryService) {
        this.schemaQueryService = schemaQueryService;
    }

    /**
     * 第 1 层：库 / 目录（端点 6）。
     *
     * @param id 连接标识
     * @return 库列表
     */
    @GetMapping("/databases")
    @RequiresPermission("database:connection:view")
    @Operation(summary = "库/目录列表（PG 仅回默认库一项）")
    public Result<DatabasesResponse> databases(@PathVariable long id) {
        return Result.success(
                DatabasesResponse.from(schemaQueryService.databases(TenantContext.requireId(), id)));
    }

    /**
     * 第 2 层：schema（端点 7）。
     *
     * @param id       连接标识
     * @param database 库名（可空）
     * @return schema 列表
     */
    @GetMapping("/schemas")
    @RequiresPermission("database:connection:view")
    @Operation(summary = "schema 列表（PG 有意义；MySQL 单层空列表）")
    public Result<SchemasResponse> schemas(
            @PathVariable long id, @RequestParam(required = false) String database) {
        return Result.success(SchemasResponse.from(
                schemaQueryService.schemas(TenantContext.requireId(), id, database)));
    }

    /**
     * 第 3 层：表 / 视图（端点 8；关键词 + 上限 + 截断位）。
     *
     * @param id       连接标识
     * @param database 库名（可空）
     * @param schema   schema 名（可空）
     * @param keyword  名称关键词（可空）
     * @param limit    条数上限（可空 → 缺省 200）
     * @return 表列表
     */
    @GetMapping("/tables")
    @RequiresPermission("database:connection:view")
    @Operation(summary = "表/视图列表（keyword + limit + truncated）")
    public Result<TablesResponse> tables(
            @PathVariable long id,
            @RequestParam(required = false) String database,
            @RequestParam(required = false) String schema,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer limit) {
        return Result.success(TablesResponse.from(schemaQueryService.tables(
                TenantContext.requireId(), id, database, schema, keyword, limit)));
    }

    /**
     * 第 4 层：列（端点 9）。
     *
     * @param id       连接标识
     * @param database 库名（可空）
     * @param schema   schema 名（可空）
     * @param table    表名（必填）
     * @return 列列表
     */
    @GetMapping("/columns")
    @RequiresPermission("database:connection:view")
    @Operation(summary = "列列表（名 + 类型名 + 档位 + 可空）")
    public Result<ColumnsResponse> columns(
            @PathVariable long id,
            @RequestParam(required = false) String database,
            @RequestParam(required = false) String schema,
            @RequestParam String table) {
        return Result.success(ColumnsResponse.from(
                schemaQueryService.columns(TenantContext.requireId(), id, database, schema, table)));
    }
}
