package com.nexora.database.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.security.secret.SecretCipher;
import com.nexora.database.domain.DatabaseErrorCode;
import com.nexora.database.domain.model.ColumnDefinition;
import com.nexora.database.domain.model.DatabaseAccessSpec;
import com.nexora.database.domain.model.DatabaseConnection;
import com.nexora.database.domain.model.DatabaseCredential;
import com.nexora.database.domain.model.TableListing;
import com.nexora.database.domain.port.DatabaseAccessPort;
import com.nexora.database.domain.repository.DatabaseCredentialRepository;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 元数据浏览（{@code 04} 端点 6–9 —— 树形懒加载，每层一次调用）。
 *
 * <h2>⚠️ 不落库（{@code 00} D8）</h2>
 * <p>元数据<b>实时</b>读目标库——「快照是会撒谎的副本」：库改了结构，落库的快照
 * 只会让用户看着一份过期的清单做决定。落库的只有三张表（连接/凭据/历史）。
 *
 * <h2>⚠️ 层级差异由适配器吸收（{@code 01} D108）</h2>
 * <p>本服务只做薄编排（取连接 → 解密 → 调端口）；「PG 只回默认库一项 / MySQL 单层
 * schema」这类两库差异在 JDBC 适配器一处吸收。
 *
 * <h2>⚠️ 表层的上限是<b>代码常量</b>（不占配置位——照 M13 {@code LogConfigKeys} 纪律）</h2>
 * <p>{@code truncated=true} 即「还有，收窄关键词」；数总量本身就可能很贵，故不提供 total。
 */
@Component("databaseSchemaQueryService")
public class SchemaQueryService {

    /** 表层缺省条数（{@code 04} §3.4 的示例值）。 */
    public static final int DEFAULT_TABLE_LIMIT = 200;

    /** 表层上限（再大没有意义——前端提示收窄关键词）。 */
    public static final int MAX_TABLE_LIMIT = 1000;

    private final DatabaseCredentialRepository credentialRepository;

    private final DatabaseAccessPort accessPort;

    private final SecretCipher secretCipher;

    private final ConnectionQueryService queryService;

    /**
     * 构造。
     *
     * @param credentialRepository 凭据仓储
     * @param accessPort           数据库访问端口
     * @param secretCipher         平台唯一加解密 bean
     * @param queryService         查询服务（404 语义的唯一实现）
     */
    public SchemaQueryService(
            DatabaseCredentialRepository credentialRepository,
            DatabaseAccessPort accessPort,
            SecretCipher secretCipher,
            ConnectionQueryService queryService) {
        this.credentialRepository = credentialRepository;
        this.accessPort = accessPort;
        this.secretCipher = secretCipher;
        this.queryService = queryService;
    }

    /**
     * 第 1 层：库 / 目录列表。
     *
     * @param tenantId 租户
     * @param id       连接标识
     * @return 库名列表（PG 仅回连接默认库一项）
     */
    public List<String> databases(long tenantId, long id) {
        return accessPort.loadDatabases(specOf(tenantId, id));
    }

    /**
     * 第 2 层：schema 列表。
     *
     * @param tenantId 租户
     * @param id       连接标识
     * @param database 库名（可空）
     * @return schema 列表（MySQL 单层返回空）
     */
    public List<String> schemas(long tenantId, long id, String database) {
        return accessPort.loadSchemas(specOf(tenantId, id), blankToNull(database));
    }

    /**
     * 第 3 层：表 / 视图列表（带关键词 + 上限 + 截断位）。
     *
     * @param tenantId 租户
     * @param id       连接标识
     * @param database 库名（可空）
     * @param schema   schema 名（可空）
     * @param keyword  名称关键词（可空；已由适配器转义）
     * @param limit    条数上限（夹到 [1, {@value #MAX_TABLE_LIMIT}]；缺省 {@value #DEFAULT_TABLE_LIMIT}）
     * @return 表列表 + 截断位
     */
    public TableListing tables(
            long tenantId, long id, String database, String schema, String keyword, Integer limit) {
        int safeLimit = limit == null ? DEFAULT_TABLE_LIMIT : Math.max(1, Math.min(MAX_TABLE_LIMIT, limit));
        return accessPort.loadTables(
                specOf(tenantId, id), blankToNull(database), blankToNull(schema), blankToNull(keyword), safeLimit);
    }

    /**
     * 第 4 层：列列表。
     *
     * @param tenantId 租户
     * @param id       连接标识
     * @param database 库名（可空）
     * @param schema   schema 名（可空）
     * @param table    表名（必填）
     * @return 列定义列表
     */
    public List<ColumnDefinition> columns(
            long tenantId, long id, String database, String schema, String table) {
        if (table == null || table.isBlank()) {
            throw new NexoraException(DatabaseErrorCode.DATABASE_METADATA_FAILED, "必须指定表名");
        }
        return accessPort.loadColumns(
                specOf(tenantId, id), blankToNull(database), blankToNull(schema), table);
    }

    // ────────────────────────── 内部 ──────────────────────────

    /**
     * 组装访问规格（取连接 + 凭据 → 解密）。
     *
     * @param tenantId 租户
     * @param id       连接标识
     * @return 规格（明文密码生命周期最短——{@code 01} D107）
     */
    private DatabaseAccessSpec specOf(long tenantId, long id) {
        DatabaseConnection connection = queryService.require(tenantId, id);
        DatabaseCredential credential = credentialRepository
                .findByConnectionId(tenantId, id)
                .orElseThrow(() -> new IllegalStateException(
                        "连接 " + id + " 缺少凭据行（1:1 引用被破坏）"));
        return new DatabaseAccessSpec(
                connection.kind(),
                connection.host(),
                connection.port(),
                connection.databaseName(),
                connection.params(),
                credential.username().value(),
                secretCipher.decrypt(credential.encryptedSecret()));
    }

    /**
     * 空白 → {@code null}（查询参数的空串与缺省等价）。
     *
     * @param value 原值
     * @return 归一值
     */
    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
