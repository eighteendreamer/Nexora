package com.nexora.database;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.database.adapter.output.jdbc.JdbcDriverRegistry;
import com.nexora.database.api.DatabaseQueryFacade;
import com.nexora.database.api.QueryResultSnapshot;
import com.nexora.database.domain.DatabaseErrorCode;
import com.nexora.database.domain.model.DatabaseKind;
import com.nexora.database.domain.service.ReadOnlySqlValidator;
import com.nexora.database.infrastructure.DatabaseConfigKeys;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.RecordComponent;
import java.net.JarURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.modulith.NamedInterface;

/**
 * M17 的<strong>声明守卫</strong>（{@code 09-test-plan.md} §六 用例 1017–1036 的核心组）。
 *
 * <h2>⚠️⚠️ 为什么「声明类」也要守卫</h2>
 * <p>这些断言的共同点：<strong>它们守护的东西「错了不会让任何功能变坏」</strong>——
 * 错误码多一个（死配置）、api 包漏了导出声明（下一个消费者才发现）、
 * 驱动白名单长了第三个（攻击面悄悄膨胀）。<strong>清单类断言必须逐个列全——
 * 而「漏列一个」与「通过」在测试结果上看起来一样？恰好相反：漏列一个恰好会红，
 * 所以这里全部用「恰好」写法，并尽量用反射从实现里数。</strong>
 */
@DisplayName("M17 声明守卫（09 §六）")
class DatabaseDeclarationGuardTest {

    @Test
    @DisplayName("⚠️ 1017：错误码恰好 16 个（不多不少 —— 多一个是死配置，少一个是契约缺项）")
    void 错误码恰好16个() {
        assertThat(DatabaseErrorCode.values())
                .as("04 §四的清单是恰好 16 个")
                .hasSize(16);
    }

    @Test
    @DisplayName("⚠️ 1025：错误码 HTTP 映射与 04 §四逐条一致（防「清单漂移」）")
    void 错误码HTTP映射逐条一致() {
        Map<DatabaseErrorCode, HttpStatus> expected = Map.ofEntries(
                Map.entry(DatabaseErrorCode.DATABASE_CONNECTION_NOT_FOUND, HttpStatus.NOT_FOUND),
                Map.entry(DatabaseErrorCode.DATABASE_CONNECTION_NAME_DUPLICATE, HttpStatus.CONFLICT),
                Map.entry(DatabaseErrorCode.DATABASE_CONNECTION_DISABLED, HttpStatus.CONFLICT),
                Map.entry(DatabaseErrorCode.DATABASE_CONNECTION_KIND_IMMUTABLE, HttpStatus.BAD_REQUEST),
                Map.entry(DatabaseErrorCode.DATABASE_CONNECTION_TARGET_INVALID, HttpStatus.BAD_REQUEST),
                Map.entry(DatabaseErrorCode.DATABASE_CREDENTIAL_REQUIRED, HttpStatus.BAD_REQUEST),
                Map.entry(DatabaseErrorCode.DATABASE_CREDENTIAL_INVALID, HttpStatus.BAD_REQUEST),
                Map.entry(DatabaseErrorCode.DATABASE_SERVER_NOT_FOUND, HttpStatus.NOT_FOUND),
                Map.entry(DatabaseErrorCode.DATABASE_SQL_NOT_ALLOWED, HttpStatus.BAD_REQUEST),
                Map.entry(DatabaseErrorCode.DATABASE_SQL_TOO_LARGE, HttpStatus.BAD_REQUEST),
                Map.entry(DatabaseErrorCode.DATABASE_AUTH_FAILED, HttpStatus.BAD_GATEWAY),
                Map.entry(DatabaseErrorCode.DATABASE_CONNECT_FAILED, HttpStatus.BAD_GATEWAY),
                Map.entry(DatabaseErrorCode.DATABASE_METADATA_FAILED, HttpStatus.BAD_GATEWAY),
                Map.entry(DatabaseErrorCode.DATABASE_QUERY_TIMEOUT, HttpStatus.GATEWAY_TIMEOUT),
                Map.entry(DatabaseErrorCode.DATABASE_QUERY_FAILED, HttpStatus.BAD_GATEWAY),
                Map.entry(DatabaseErrorCode.DATABASE_VERSION_CONFLICT, HttpStatus.CONFLICT));
        assertThat(expected).as("本表与 04 §四 逐行对应 —— 两边同时改才可能绿").hasSize(16);
        for (DatabaseErrorCode code : DatabaseErrorCode.values()) {
            assertThat(code.httpStatus())
                    .as(code.code())
                    .isEqualTo(expected.get(code));
            assertThat(code.code()).as("码的字面与枚举名一致").isEqualTo(code.name());
        }
    }

    @Test
    @DisplayName("⚠️ 1026：DatabaseConfigKeys 恰好 4 个键（前缀正确 —— 不预定义「没人读」的键）")
    void 配置键恰好4个() throws Exception {
        Set<String> keys = Arrays.stream(DatabaseConfigKeys.class.getDeclaredFields())
                .filter(field -> Modifier.isStatic(field.getModifiers()))
                .filter(field -> field.getType() == String.class)
                .map(field -> {
                    try {
                        return (String) field.get(null);
                    } catch (IllegalAccessException ex) {
                        throw new IllegalStateException(ex);
                    }
                })
                .collect(Collectors.toSet());
        assertThat(keys)
                .as("恰好四个键且全在 nexora.database. 命名空间")
                .containsExactlyInAnyOrder(
                        "nexora.database.query.max-rows",
                        "nexora.database.query.timeout-seconds",
                        "nexora.database.query.max-result-mb",
                        "nexora.database.history.retention-days");
    }

    @Test
    @DisplayName("⚠️ 1027：驱动白名单恰好 2 个家族（新驱动必须显式过审 + 改用例）")
    void 驱动白名单恰好2个() throws Exception {
        // 家族枚举本身恰好两个（枚举即白名单）
        assertThat(DatabaseKind.values())
                .extracting(Enum::name)
                .containsExactlyInAnyOrder("POSTGRESQL", "MYSQL");
        // registry 的类名表恰好覆盖这两个家族，且只有这两条
        Field field = JdbcDriverRegistry.class.getDeclaredField("DRIVER_CLASSES");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<DatabaseKind, String> driverClasses = (Map<DatabaseKind, String>) field.get(null);
        assertThat(driverClasses)
                .as("驱动类名表 —— 新加驱动必须同时改这里与用例（GPL 的 MySQL Connector/J 被拒是 08 的结论）")
                .hasSize(2)
                .containsEntry(DatabaseKind.POSTGRESQL, "org.postgresql.Driver")
                .containsEntry(DatabaseKind.MYSQL, "org.mariadb.jdbc.Driver");
    }

    @Test
    @DisplayName("⚠️ 1028：检查器规则号恰好 R1–R7（新规则必须显式过审 + 改用例）")
    void 检查器规则号恰好R1到R6() throws Exception {
        Set<String> rules = Arrays.stream(ReadOnlySqlValidator.class.getDeclaredFields())
                .filter(field -> Modifier.isStatic(field.getModifiers())
                        && field.getName().startsWith("RULE_"))
                .map(field -> {
                    try {
                        return (String) field.get(null);
                    } catch (IllegalAccessException ex) {
                        throw new IllegalStateException(ex);
                    }
                })
                .collect(Collectors.toSet());
        assertThat(rules)
                .as("七规则（R1 可执行注释 / R2 单语句 / R3 语句类型 / R4 特性位 / "
                        + "R5 锁与文件 / R6 嵌套 / R7 会话副作用——2026-10-23 新增）")
                .containsExactlyInAnyOrder("R1", "R2", "R3", "R4", "R5", "R6", "R7");
    }

    @Test
    @DisplayName("⚠️ 735 同款：api 包有 @NamedInterface(\"api\")（直接检查声明本身）")
    void api包有命名接口声明() {
        NamedInterface annotation =
                DatabaseQueryFacade.class.getPackage().getAnnotation(NamedInterface.class);
        assertThat(annotation)
                .as("⚠️ api 包漏了 @NamedInterface —— 下一个消费者（M18）会在 NexoraModulithTest 才发现"
                        + "（而当前调用方为零，那道测试也不会红）")
                .isNotNull();
        // ⚠️ NamedInterface#value() 是 String[]（一个包可以声明多个命名接口）——用 containsExactly。
        assertThat(annotation.value()).containsExactly("api");
    }

    @Test
    @DisplayName("⚠️ 1014 前提：api 包的顶层类型<u>恰好</u> {DatabaseQueryFacade, QueryResultSnapshot}")
    void api包声明面恰好() throws Exception {
        List<String> topLevelTypes = topLevelTypesInApiPackage();
        assertThat(topLevelTypes)
                .as("⚠️ 「顺手加公开方法/类型」是 D112 明令禁止的方向 —— 扩面要有真实调用方")
                .containsExactly("DatabaseQueryFacade", "QueryResultSnapshot");
    }

    /**
     * 列出 {@code com.nexora.database.api} 包的顶层类型（⚠️ 兼容目录与 JAR 两种载体）。
     *
     * <p>⚠️ 必须兼容两态：模块测试跑在 {@code target/classes} 目录上；而 Nexora_App 单跑时
     * 模块是<strong>已安装的 JAR</strong>（只有全反应堆构建才是目录）——只写 Files.list
     * 会在另一种模式下抛 {@code FileSystemNotFoundException}。
     *
     * @return 顶层类型简单名（排除 package-info 与匿名/内部类）
     * @throws Exception 扫描失败
     */
    private static List<String> topLevelTypesInApiPackage() throws Exception {
        String resourcePath = "com/nexora/database/api";
        URL url = DatabaseQueryFacade.class.getClassLoader().getResource(resourcePath);
        assertThat(url).as("api 包应能在 classpath 找到").isNotNull();
        List<String> names = new ArrayList<>();
        if ("file".equals(url.getProtocol())) {
            try (var stream = Files.list(Path.of(url.toURI()))) {
                stream.map(path -> path.getFileName().toString())
                        .filter(name -> name.endsWith(".class"))
                        .forEach(names::add);
            }
        } else if ("jar".equals(url.getProtocol())) {
            JarURLConnection connection = (JarURLConnection) url.openConnection();
            try (JarFile jar = connection.getJarFile()) {
                Enumeration<JarEntry> entries = jar.entries();
                while (entries.hasMoreElements()) {
                    String name = entries.nextElement().getName();
                    if (name.startsWith(resourcePath + "/") && name.endsWith(".class")) {
                        names.add(name.substring(name.lastIndexOf('/') + 1));
                    }
                }
            }
        } else {
            throw new IllegalStateException("未知的 classpath 协议：" + url);
        }
        return names.stream()
                .filter(name -> !name.contains("$"))
                .map(name -> name.substring(0, name.length() - ".class".length()))
                .filter(name -> !"package-info".equals(name))
                .sorted()
                .toList();
    }

    @Test
    @DisplayName("⚠️ 门面形状自检：恰好一个抽象方法（没有消费者的契约只能这样守）")
    void 门面恰好一个方法() {
        Method[] abstractMethods = Arrays.stream(DatabaseQueryFacade.class.getDeclaredMethods())
                .filter(method -> Modifier.isAbstract(method.getModifiers()))
                .toArray(Method[]::new);
        assertThat(abstractMethods)
                .as("⚠️ v1 刻意只留最小面 —— 「发着没人用」是被禁止的")
                .hasSize(1);
        assertThat(abstractMethods[0].getName()).isEqualTo("execute");
        assertThat(abstractMethods[0].getReturnType()).isEqualTo(Optional.class);
        // 签名上没有「已校验」开关 / raw 执行 —— 形状上不给旁路（D112）
        assertThat(abstractMethods[0].getParameterTypes())
                .containsExactly(long.class, long.class, String.class, Integer.class);
        // ⚠️ String 之后只有 Integer（maxRows）——不存在「confirmation / validated」之类的参数
        assertThat(abstractMethods[0].getParameterCount()).isEqualTo(4);
    }

    @Test
    @DisplayName("⚠️ 快照自包含：record 分量不引用 com.nexora.database 的内部类型")
    void 快照自包含() {
        assertThat(QueryResultSnapshot.class.isRecord()).isTrue();
        assertNotInternalPackage(QueryResultSnapshot.class);
        assertNotInternalPackage(QueryResultSnapshot.Column.class);
    }

    /**
     * 断言 record 的所有分量的类型不在本模块的内部包（domain/application/adapter/infrastructure）里。
     *
     * @param recordType record 类型
     */
    private static void assertNotInternalPackage(Class<?> recordType) {
        for (RecordComponent component : recordType.getRecordComponents()) {
            String typeName = component.getGenericType().getTypeName();
            assertThat(typeName)
                    .as(recordType.getSimpleName() + "." + component.getName()
                            + " 不得引用内部类型（快照只允许 JDK 类型）")
                    .doesNotContain("com.nexora.database.domain")
                    .doesNotContain("com.nexora.database.application")
                    .doesNotContain("com.nexora.database.adapter")
                    .doesNotContain("com.nexora.database.infrastructure");
        }
    }
}
