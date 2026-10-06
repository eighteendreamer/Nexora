package com.nexora.testcase.api;

import java.time.Instant;

/**
 * 测试用例只读快照（跨模块契约）。
 *
 * <p>对应 {@code 04-api-contract.md} §10.2。供 M13（覆盖率报表）/ M19（通知）
 * 引用用例，是<strong>本模块唯一对外暴露的用例数据形态</strong>——
 * 领域聚合 {@code domain.model.TestCase} 不出模块。
 *
 * <p><strong>刻意不含的字段</strong>（逐条照抄 M07 的 {@code RequirementSnapshot}
 * 与 M08 的 {@code TaskSnapshot} 的判断）：
 *
 * <table border="1">
 *   <caption>为什么不带这些字段</caption>
 *   <tr><th>字段</th><th>理由</th></tr>
 *   <tr><td>{@code description} / {@code precondition} / {@code expectedResult}</td>
 *       <td>长文本（各上限 20 000）会让快照变成实体搬运。⚠️ 且
 *           {@code precondition} <strong>经常写着测试账号与密码</strong>
 *           （{@code 01-module-design.md} §10.4 的同一禁令）</td></tr>
 *   <tr><td><strong>{@code steps}</strong></td>
 *       <td>步骤是<strong>内嵌集合</strong>；它会让快照的查询变重（一次 JOIN）。
 *           需要步骤的一方<strong>回查详情接口</strong>（那里走可见性校验）</td></tr>
 *   <tr><td>自定义字段取值</td>
 *       <td>权威在 M04，需要的一方走 M04 的 {@code CustomFieldFacade}。
 *           M09 代理会多一条<strong>无权限校验</strong>的读路径。
 *           （⚠️ M09 <strong>根本没有自定义字段</strong>，这一条是为将来的改动立的界碑）</td></tr>
 *   <tr><td><strong>{@code snapshot}（版本 jsonb）</strong></td>
 *       <td>它是<strong>历史内容</strong>，可能含测试账号密码（禁令 2）</td></tr>
 *   <tr><td>套件的 {@code path} / {@code depth}</td>
 *       <td>物化路径是<strong>本模块的实现细节</strong>。暴露它会让调用方开始依赖
 *           路径格式，从而把「本模块换一种树实现」变成跨模块破坏性变更</td></tr>
 *   <tr><td>{@code labelIds}</td>
 *       <td>关联是<strong>另一张表</strong>；快照带集合会让它的查询变重</td></tr>
 *   <tr><td>附件 / 版本计数</td>
 *       <td>派生数据会随调用时机漂移，且会让快照的查询变重</td></tr>
 * </table>
 *
 * <p>⚠️ <strong>{@code testProjectId} 与 {@code testSuiteId} 在，而
 * {@code TaskSnapshot} 不含层级信息</strong>——这不矛盾：
 * <strong>套件是「归属容器」（用于筛选与分组），而任务的 {@code path}/{@code depth}
 * 是「树的实现」</strong>。判据是<strong>「调用方需不需要用它做判定」</strong>
 * （M13 要按测试项目区分覆盖率口径），而不是「它是不是实现细节」。
 *
 * <p><strong>{@code status} 与 {@code priority} 为什么用 {@code String}</strong>
 * （与 M06 的 D61、M07、M08 同一决策）：状态与优先级是<strong>演进中的概念</strong>，
 * 而「M13 因为 M09 加了一个状态值而编译失败」是不必要的耦合。
 * <strong>调用方必须自行处理未知值</strong>——若用 {@code switch} 则要写 {@code default}。
 *
 * <p><strong>已知取值清单</strong>（只是清单，不是契约）：
 *
 * <table border="1">
 *   <caption>枚举取值</caption>
 *   <tr><th>字段</th><th>已知取值</th></tr>
 *   <tr><td>{@code status}</td>
 *       <td>{@code DRAFT} / {@code ACTIVE} / {@code DEPRECATED} / {@code ARCHIVED}</td></tr>
 *   <tr><td>{@code priority}</td>
 *       <td>M04 {@code PRIORITY} 字典的 item code（如 {@code P0} / {@code P1}），可为 {@code null}</td></tr>
 * </table>
 *
 * <p><strong>日期字段用 {@code String}（ISO-8601）</strong>，与 M06 / M07 / M08 同：
 * 跨模块快照的字段类型越简单越好；用 {@code Instant} 会迫使调用方引入同样的类型约定。
 *
 * @param id            用例标识
 * @param tenantId      租户标识
 * @param projectId     所属 M06 项目
 * @param testProjectId 所属 M09 测试项目
 * @param testSuiteId   所属套件，{@code null} 表示未分组
 * @param code          用例编码（{@code TC} + 6 位起，租户内唯一）
 * @param title         用例标题
 * @param status        状态（4 个已知取值，见上表；调用方须处理未知值）
 * @param priority      优先级（M04 字典 item code），可为 {@code null}
 * @param requirementId 关联的 M07 需求，可为 {@code null}
 * @param taskId        关联的 M08 任务，可为 {@code null}
 * @param versionNo     业务版本号（**不是乐观锁 {@code version}**；从未生成过版本时为 0）
 * @param createdAt     创建时间（ISO-8601）
 * @param updatedAt     更新时间（ISO-8601）
 */
public record TestCaseSnapshot(
        long id,
        long tenantId,
        long projectId,
        long testProjectId,
        Long testSuiteId,
        String code,
        String title,
        String status,
        String priority,
        Long requirementId,
        Long taskId,
        int versionNo,
        String createdAt,
        String updatedAt) {

    /**
     * 把可空时间转成 ISO-8601 字符串。
     *
     * <p>集中在这里而不是让每个调用点各写一次：{@code null} 与空字符串在
     * 跨模块契约里必须只有一种表达（{@code null}），否则调用方要判两种。
     * 与 M06 的 {@code ProjectSnapshot.iso}、M07 的 {@code RequirementSnapshot.iso}、
     * M08 的 {@code TaskSnapshot.iso} 同名同义，方便四个模块的调用方共用直觉。
     *
     * @param instant 时间，可为 {@code null}
     * @return ISO-8601 字符串，入参为 {@code null} 时返回 {@code null}
     */
    public static String iso(Instant instant) {
        return instant == null ? null : instant.toString();
    }
}
