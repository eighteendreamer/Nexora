package com.nexora.database.adapter.output.jdbc;

import com.nexora.database.domain.model.DatabaseAccessSpec;
import com.nexora.database.domain.model.DatabaseKind;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.SQLException;
import java.util.EnumMap;
import java.util.Map;
import java.util.Properties;
import org.springframework.stereotype.Component;

/**
 * JDBC 驱动注册表 —— **驱动白名单就是 {@link DatabaseKind} 枚举本身**（{@code 00} D2）。
 *
 * <h2>⚠️ 为什么不用 {@code DriverManager}（两条理由）</h2>
 * <ol>
 *   <li><strong>白名单必须是显式的</strong>：{@code DriverManager} 会遍历 classpath 上
 *       所有注册的驱动——「classpath 上多了一个驱动」不该悄悄扩大可连的家族。
 *       本类只认两个类名，{@link #connect} 还要过 {@code acceptsURL} 双验
 *       （防「kind 与 URL 前缀不一致」时静默换驱动）；</li>
 *   <li><strong>不污染全局注册表</strong>：{@code Class.forName} 会自动注册到
 *       {@code DriverManager}（驱动静态块），我们直接持有驱动实例、走
 *       {@code driver.connect(...)}——平台进程的全局状态越少越好。</li>
 * </ol>
 */
@Component
public class JdbcDriverRegistry {

    /** 白名单（**恰好两个家族**——{@code 09} 有「恰好 2 个」守卫）。 */
    private static final Map<DatabaseKind, String> DRIVER_CLASSES = Map.of(
            DatabaseKind.POSTGRESQL, "org.postgresql.Driver",
            DatabaseKind.MYSQL, "org.mariadb.jdbc.Driver");

    private final Map<DatabaseKind, Driver> drivers = new EnumMap<>(DatabaseKind.class);

    /** 构造：实例化两个驱动（启动即失败——比「第一次连接时才发现驱动缺失」好）。 */
    public JdbcDriverRegistry() {
        for (Map.Entry<DatabaseKind, String> entry : DRIVER_CLASSES.entrySet()) {
            drivers.put(entry.getKey(), instantiate(entry.getValue()));
        }
    }

    /**
     * 驱动类名（守卫测试与诊断用）。
     *
     * @param kind 家族
     * @return 类名
     */
    public static String driverClass(DatabaseKind kind) {
        return DRIVER_CLASSES.get(kind);
    }

    /**
     * 建立连接（{@code acceptsURL} 双验——kind 与 URL 前缀不一致时**拒绝而不是换驱动**）。
     *
     * @param spec 访问规格（取 kind 与凭据）
     * @param url  已构造的 URL（{@link JdbcUrlBuilder} 的产物）
     * @return 连接
     * @throws SQLException 连接失败（由调用方分类映射）
     */
    public Connection connect(DatabaseAccessSpec spec, String url) throws SQLException {
        Driver driver = drivers.get(spec.kind());
        if (driver == null || !driver.acceptsURL(url)) {
            // fail-closed：绝不让「kind 与 URL 不一致」落到别的驱动上
            throw new SQLException(
                    "驱动与连接串不匹配（kind=" + spec.kind() + "）——已拒绝，不会换用其它驱动");
        }
        Properties props = new Properties();
        props.setProperty("user", spec.username());
        props.setProperty("password", spec.plainPassword());
        return driver.connect(url, props);
    }

    private static Driver instantiate(String className) {
        try {
            Class<?> clazz = Class.forName(className);
            return (Driver) clazz.getDeclaredConstructor().newInstance();
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException("JDBC 驱动缺失（classpath 问题）：" + className, e);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("JDBC 驱动无法实例化：" + className, e);
        }
    }
}
