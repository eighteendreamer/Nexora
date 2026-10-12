package com.nexora.database.domain.port;

import com.nexora.database.domain.model.ConnectionProbeResult;
import com.nexora.database.domain.model.ColumnDefinition;
import com.nexora.database.domain.model.DatabaseAccessSpec;
import com.nexora.database.domain.model.QueryOutcome;
import com.nexora.database.domain.model.TableListing;
import java.util.List;

/**
 * 数据库访问端口 —— 本模块**唯一的「出站」端口**（{@code 01} §一）。
 *
 * <p>实现 = JDBC 适配器（{@code JdbcDatabaseAccessAdapter}）；测试用桩。
 *
 * <h2>⚠️ 端口形状的两条纪律（{@code 04.17} 的同族）</h2>
 * <ol>
 *   <li><strong>失败用异常、不用返回值里的「软标记」</strong>——除了两个**结果本来就是它**的场景：
 *       {@link #probe}（测试连接的结论信封）与 {@code truncated} 标志（截断不是错误）；
 *   <li><strong>每个方法自己负责「打开一次连接」</strong>——v1 不池化（{@code 00} D6），
 *       连接初始化包（会话只读 + 超时）由实现负责（{@code 01} D102），调用方无感知。</li>
 * </ol>
 */
public interface DatabaseAccessPort {

    /**
     * 测试连接（**恒 200 的结论信封**——失败分类见 {@link ConnectionProbeResult.Conclusion}）。
     *
     * @param spec 访问规格
     * @return 结论（不含凭据信息）
     */
    ConnectionProbeResult probe(DatabaseAccessSpec spec);

    /**
     * 执行一条只读 SQL（**调用方保证已过检查器**——本端口不做语义校验）。
     *
     * @param spec             访问规格
     * @param sql              SQL 原文（校验过的文本 = 执行的文本——不重写）
     * @param maxRows          行数帽（**多取一行以判定截断**）
     * @param timeoutSeconds   超时秒数
     * @param maxResultBytes   结果字节帽
     * @return 结果（截断是状态不是错误）
     */
    QueryOutcome executeQuery(
            DatabaseAccessSpec spec, String sql, int maxRows, int timeoutSeconds, long maxResultBytes);

    /**
     * 库 / 目录列表。
     *
     * <p>⚠️ 执行 scope = 连接的默认库（{@code 02} §6.1）：PG 只回默认库一项；
     * MySQL 回目录列表（**界面 discipline**——{@code 02} §九-1）。
     *
     * @param spec 访问规格
     * @return 库名列表
     */
    List<String> loadDatabases(DatabaseAccessSpec spec);

    /**
     * schema 列表（PG 有意义；MySQL 单层——返回单元素 {@code null} 语义的空列表）。
     *
     * @param spec     访问规格
     * @param database 库名（PG 忽略——连接已限定库；MySQL 忽略）
     * @return schema 名列表
     */
    List<String> loadSchemas(DatabaseAccessSpec spec, String database);

    /**
     * 表 / 视图列表（带关键词过滤与上限）。
     *
     * @param spec     访问规格
     * @param database 库名
     * @param schema   schema 名（MySQL 可为空）
     * @param keyword  名称过滤（可空）
     * @param limit    上限（**多取一行判定 truncated**）
     * @return 表列表（含截断标志）
     */
    TableListing loadTables(
            DatabaseAccessSpec spec, String database, String schema, String keyword, int limit);

    /**
     * 列列表。
     *
     * @param spec     访问规格
     * @param database 库名
     * @param schema   schema 名（MySQL 可为空）
     * @param table    表名
     * @return 列定义列表
     */
    List<ColumnDefinition> loadColumns(
            DatabaseAccessSpec spec, String database, String schema, String table);
}
