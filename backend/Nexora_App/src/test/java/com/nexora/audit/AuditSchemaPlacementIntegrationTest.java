package com.nexora.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.nexora.AbstractIntegrationTest;
import com.nexora.audit.adapter.output.persistence.AuditPartitionMaintainer;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 守卫测试（集成）：审计表在真实数据库中必须落在 {@code audit} schema（O-14）。
 *
 * <p><strong>与 {@link AuditSchemaPlacementGuardTest} 的分工</strong>：
 * 那个类扫源码，拦「代码写错」；本类查 {@code pg_class}，拦「迁移没跑到位」。
 * <strong>两者都要有</strong>——只查源码时，一个把 {@code SET SCHEMA} 漏掉分区的迁移脚本
 * 能顺利通过（源码完全正确，库里却是错位的）。
 *
 * <p><strong>本类要拦的具体故障</strong>（O-14 实施时实测确认的 PostgreSQL 行为）：
 * {@code ALTER TABLE <父表> SET SCHEMA} <strong>不会带走它的分区</strong>。
 * 只迁父表的话，父表在 {@code audit}、分区仍在 {@code core}，而且<strong>不报任何错</strong>，
 * 插入也能成功。表现为 {@code \d+ audit.audit_log} 看不到分区、按分区名归档时找不到表。
 * 这类静默错位只能靠「查真实库的对象位置」发现。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class AuditSchemaPlacementIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private AuditPartitionMaintainer partitionMaintainer;

    /** 查 pg_class 里某个 schema 下、名字匹配某前缀的全部关系。 */
    private List<Map<String, Object>> relationsIn(String schema, String namePrefix) {
        return jdbcTemplate.queryForList(
                "SELECT c.relname, c.relkind FROM pg_class c"
                        + " JOIN pg_namespace n ON n.oid = c.relnamespace"
                        + " WHERE n.nspname = ? AND c.relname LIKE ?",
                schema,
                namePrefix + "%");
    }

    @Test
    @DisplayName("audit schema 下应有 audit_log 父表与 audit_archive_batch")
    void audit_schema下应有审计表() {
        List<Map<String, Object>> relations = relationsIn("audit", "audit_");

        List<String> names = relations.stream().map(r -> (String) r.get("relname")).toList();

        assertThat(names)
                .as("audit schema 下应有 audit_log 分区父表")
                .contains("audit_log");
        assertThat(names)
                .as("audit schema 下应有 audit_archive_batch")
                .contains("audit_archive_batch");

        // 父表必须是分区表（relkind = 'p'），不是普通表——
        // 若变成了 'r'，说明分区结构在迁移中被破坏了
        Object kind = relations.stream()
                .filter(r -> "audit_log".equals(r.get("relname")))
                .map(r -> r.get("relkind"))
                .findFirst()
                .orElse(null);
        assertThat(kind)
                .as("audit_log 必须仍是分区表（relkind = 'p'）")
                .isEqualTo("p");
    }

    @Test
    @DisplayName("core schema 下不得残留任何 audit_ 开头的对象（O-14 的核心断言）")
    void core_schema下不得残留审计对象() {
        List<String> leftovers = relationsIn("core", "audit_").stream()
                .map(r -> (String) r.get("relname"))
                .toList();

        assertThat(leftovers)
                .as("core schema 下仍有审计对象。O-14 要求 M05 的表全部迁到 audit schema；"
                        + "若这里出现的只是分区，说明 V503 的分区遍历没生效"
                        + "（PostgreSQL 的 SET SCHEMA 不会带走分区，必须逐分区迁移）")
                .isEmpty();
    }

    @Test
    @DisplayName("分区父表与它的每一个分区必须在同一 schema（防止只迁父表的静默错位）")
    void 分区必须与父表同schema() {
        List<Map<String, Object>> mixed = jdbcTemplate.queryForList(
                "SELECT cl.relname AS partition, cn.nspname AS partition_schema,"
                        + "       parent.relname AS parent, pn.nspname AS parent_schema"
                        + " FROM pg_inherits i"
                        + " JOIN pg_class parent ON parent.oid = i.inhparent"
                        + " JOIN pg_class cl ON cl.oid = i.inhrelid"
                        + " JOIN pg_namespace pn ON pn.oid = parent.relnamespace"
                        + " JOIN pg_namespace cn ON cn.oid = cl.relnamespace"
                        + " WHERE parent.relname = 'audit_log' AND pn.nspname <> cn.nspname");

        assertThat(mixed)
                .as("audit_log 存在「父表与分区不在同一 schema」的分区。"
                        + "这是静默故障：不报错、插入也正常，只是分区找不到了")
                .isEmpty();
    }

    @Test
    @DisplayName("DEFAULT 分区也必须在 audit schema（它最容易被漏掉）")
    void DEFAULT分区也必须在audit_schema() {
        List<String> defaultPartitions = relationsIn("audit", "audit_log_default").stream()
                .map(r -> (String) r.get("relname"))
                .toList();

        assertThat(defaultPartitions)
                .as("audit_log_default 是 DEFAULT 分区，它不是按月命名的，"
                        + "任何「按名字列举分区」的迁移都会漏掉它")
                .contains("audit_log_default");
    }

    @Test
    @DisplayName("分区数量应大于 0（防止分区在迁移中整体丢失）")
    void 分区数量应大于零() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM pg_inherits i"
                        + " JOIN pg_class parent ON parent.oid = i.inhparent"
                        + " WHERE parent.relname = 'audit_log'",
                Integer.class);

        assertThat(count)
                .as("audit_log 一个分区都没有——分区结构已损坏，审计将无法写入")
                .isNotNull()
                .isGreaterThan(0);
    }

    /**
     * O-40 守卫：DEFAULT 分区**不存在**时，分区维护器不得抛出异常。
     *
     * <p><strong>这条测试的由来</strong>：O-14 实施时，我为验证上面的守卫「不是假绿」，
     * 手工把 DEFAULT 分区挪到了别的 schema，结果**应用启动直接失败**，报
     * {@code BadSqlGrammarException: SELECT count(*) FROM audit.audit_log_default}。
     *
     * <p>而 {@code AuditPartitionMaintainer} 的类注释明确写着
     * 「DEFAULT 分区非空**只告警、不中断**……此时把平台拦在启动之外只会让补救更困难」。
     * 即：**实现与自己的设计意图相反**。
     *
     * <p><strong>触发条件（已核实，不含推断）</strong>：只有当 relation
     * {@code audit.audit_log_default} <strong>这个名字真的不存在</strong>时才会报错。
     * 单纯 {@code DETACH} <strong>不会</strong>触发——DETACH 后分区变成一张独立普通表，
     * 名字仍在（这正是「detach 可回滚、数据不丢」的实现方式）。
     * 因此构造条件用 {@code DROP}：
     * <ul>
     *   <li>DEFAULT 分区被误删且未重建（迁移/运维顺序异常）</li>
     *   <li>有人按告警文案「搬运数据」时，先 DROP 再打算重建，中途重启了平台</li>
     * </ul>
     * 这几条都属于「**你想让它降级，它偏要拦你**」，与 O-31 同源。
     *
     * <p><strong>测法</strong>：真的 DROP 掉 DEFAULT 分区，调用维护器公开入口，
     * 断言「不抛异常」；测完重建分区恢复到原始状态。
     */
    @Test
    @DisplayName("O-40：DEFAULT 分区不存在时，分区维护只告警不抛异常（不得让应用起不来）")
    void DEFAULT分区不存在时不抛异常() {
        jdbcTemplate.execute("ALTER TABLE audit.audit_log DETACH PARTITION audit.audit_log_default");
        jdbcTemplate.execute("DROP TABLE audit.audit_log_default");

        try {
            // 前置条件：这个名字真的不存在了（否则测的是别的东西）
            Integer exists = jdbcTemplate.queryForObject(
                    "SELECT count(*) FROM pg_class c"
                            + " JOIN pg_namespace n ON n.oid = c.relnamespace"
                            + " WHERE n.nspname = 'audit' AND c.relname = 'audit_log_default'",
                    Integer.class);
            assertThat(exists)
                    .as("前置条件：DEFAULT 分区应已不存在，测试才有意义")
                    .isZero();

            // 核心断言：维护器不得抛异常。
            // DEFAULT 分区缺失时它应当只打 warn 就返回，而不是把平台拦在启动之外。
            assertThatCode(() -> partitionMaintainer.ensurePartitions())
                    .as("DEFAULT 分区不存在时分区维护抛了异常——这会把「只告警」变成「启动失败」，"
                            + "与本类的设计意图相反（O-40）")
                    .doesNotThrowAnyException();

        } finally {
            // 无论断言成败都要恢复，否则污染后续测试
            jdbcTemplate.execute(
                    "CREATE TABLE IF NOT EXISTS audit.audit_log_default"
                            + " PARTITION OF audit.audit_log DEFAULT");
        }
    }

    @Test
    @DisplayName("O-40 自证：DEFAULT 分区正常存在时，维护器幂等执行不抛异常")
    void DEFAULT分区正常时维护器不抛异常() {
        assertThatCode(() -> partitionMaintainer.ensurePartitions())
                .as("DEFAULT 分区正常存在时，维护器应能幂等执行（预建分区 + 检查 DEFAULT）")
                .doesNotThrowAnyException();
    }
}
