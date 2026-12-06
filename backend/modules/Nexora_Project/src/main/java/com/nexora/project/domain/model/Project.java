package com.nexora.project.domain.model;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.project.domain.ProjectErrorCode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.Set;

/**
 * 项目（聚合根，生命周期主体）。
 *
 * <p>它是 M06 的「主体」，其余六个聚合（成员 / 迭代 / 里程碑 / 标签 / 视图 / 文档链接）
 * 都挂在它上面，但<strong>刻意是独立聚合而不是一个巨型聚合</strong>：
 *
 * <table border="1">
 *   <caption>为什么拆成 7 个聚合</caption>
 *   <tr><th>理由</th><th>说明</th></tr>
 *   <tr><td>变更频率与并发冲突面不同</td>
 *       <td>改一个标签不该与「加成员」争同一把锁。全塞进本聚合的话，
 *           任何一次成员变更都要整体加载并写回，成员多的项目会显著变慢</td></tr>
 *   <tr><td>一致性边界不同</td>
 *       <td>「项目至少一个负责人」是强一致（必须与成员变更同事务）；
 *           「标签的颜色」是弱一致（改错不影响任何判定）</td></tr>
 * </table>
 *
 * <p><strong>刻意不在本聚合上的字段</strong>：{@code memberCount} / {@code cycleCount}
 * （派生计数会与真实数据漂移）、{@code progress}（来自 M08，依赖方向禁止）、
 * {@code customFields}（权威在 M04，复制会产生两套真相）、
 * {@code organizationName}（权威在 M02，只在列表 DTO 里按需解析）。
 *
 * <p><strong>{@code version} 的语义</strong>：它是<strong>加载时的版本</strong>，
 * 由仓储的 {@code update(project, expectedVersion)} 在 SQL 里做
 * {@code version = version + 1}。聚合本身不递增它——递增后如果事务回滚，
 * 内存里的版本与库里的不一致，而调用方通常还会继续用这个对象。
 *
 * @param id             主键，未持久化时为 {@code null}
 * @param tenantId       租户标识（隔离第一维）
 * @param organizationId 归属企业（隔离第二维，必须为正数）
 * @param code           项目编码（租户内唯一，不可变更）
 * @param name           项目名称
 * @param description    描述，可为 {@code null}，长度 ≤ 2000
 * @param status         生命周期状态
 * @param leadEmployeeId 项目负责人（员工标识），可为 {@code null}（历史数据 / 离职未转移）
 * @param startDate      计划开始，可为 {@code null}
 * @param targetDate     计划完成，可为 {@code null}
 * @param archivedAt     归档时间；{@code status = ARCHIVED} 时必有
 * @param archivedBy     归档人；{@code status = ARCHIVED} 时必有
 * @param createdAt      创建时间
 * @param createdBy      创建人
 * @param updatedAt      更新时间
 * @param updatedBy      更新人
 * @param version        乐观锁版本（加载时的值）
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record Project(
        Long id,
        long tenantId,
        long organizationId,
        ProjectCode code,
        ProjectName name,
        String description,
        ProjectStatus status,
        Long leadEmployeeId,
        LocalDate startDate,
        LocalDate targetDate,
        Instant archivedAt,
        String archivedBy,
        Instant createdAt,
        String createdBy,
        Instant updatedAt,
        String updatedBy,
        long version,
        String projectType,
        String healthStatus,
        String repoUrl) {

    /** 描述最大长度，与库层 {@code project.description varchar(2000)} 一致。 */
    public static final int MAX_DESCRIPTION_LENGTH = 2000;

    /** 代码仓库地址最大长度，与库层 {@code project.repo_url varchar(512)} 一致。 */
    public static final int MAX_REPO_URL_LENGTH = 512;

    /** 允许的项目研发模式。 */
    public static final Set<String> ALLOWED_PROJECT_TYPES = Set.of("SCRUM", "KANBAN", "WATERFALL");

    /** 允许的项目健康度状态。 */
    public static final Set<String> ALLOWED_HEALTH_STATUSES =
            Set.of("ON_TRACK", "AT_RISK", "OFF_TRACK");

    public static final String DEFAULT_PROJECT_TYPE = "SCRUM";
    public static final String DEFAULT_HEALTH_STATUS = "ON_TRACK";

    @SuppressWarnings("checkstyle:ParameterNumber")
    public Project(
            Long id,
            long tenantId,
            long organizationId,
            ProjectCode code,
            ProjectName name,
            String description,
            ProjectStatus status,
            Long leadEmployeeId,
            LocalDate startDate,
            LocalDate targetDate,
            Instant archivedAt,
            String archivedBy,
            Instant createdAt,
            String createdBy,
            Instant updatedAt,
            String updatedBy,
            long version) {
        this(id, tenantId, organizationId, code, name, description, status, leadEmployeeId,
                startDate, targetDate, archivedAt, archivedBy, createdAt, createdBy,
                updatedAt, updatedBy, version, DEFAULT_PROJECT_TYPE, DEFAULT_HEALTH_STATUS, null);
    }

    /**
     * 构造项目并校验不变式。
     *
     * <p>校验的都是<strong>单行内可判定</strong>的不变式；需要跨行（编码唯一、负责人数量）
     * 或需要跨聚合（项目已归档时不许改内容）的规则分别由仓储与领域服务承担。
     *
     * @throws NexoraException 归属企业非正数、起止日期颠倒，或归档状态与归档时间不一致
     */
    public Project {
        Objects.requireNonNull(code, "项目编码不能为空");
        Objects.requireNonNull(name, "项目名称不能为空");
        Objects.requireNonNull(status, "项目状态不能为空");

        if (organizationId <= 0) {
            // 不支持平台级项目：项目是研发协作单元，必然属于某个企业（决策 D46）
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_ORGANIZATION_REQUIRED,
                    "项目必须归属某个企业（organizationId > 0），实际：" + organizationId);
        }
        if (description != null && description.length() > MAX_DESCRIPTION_LENGTH) {
            // 契约里没有「描述非法」这一项错误码，这里用平台通用 400 而不是借用一个语义不符的
            // 业务码（借 PROJECT_NAME_INVALID 会让前端把描述问题提示成「名称不合法」）
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "项目描述长度不能超过 " + MAX_DESCRIPTION_LENGTH
                            + "，实际：" + description.length());
        }
        if (startDate != null && targetDate != null && startDate.isAfter(targetDate)) {
            // 同上：契约里没有「项目起止日期非法」这一项，用平台通用 400
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "项目计划开始日期不能晚于计划完成日期：" + startDate + " / " + targetDate);
        }
        if ((status == ProjectStatus.ARCHIVED) != (archivedAt != null)) {
            // 双向蕴含：两个字段必须一致，否则「读代码的人不知道该信哪个」
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_ARCHIVED,
                    "归档状态与归档时间必须同时成立或同时不成立，当前 status=" + status
                            + "、archivedAt=" + archivedAt);
        }
        projectType = (projectType == null || projectType.isBlank())
                ? DEFAULT_PROJECT_TYPE
                : projectType.trim().toUpperCase();
        if (!ALLOWED_PROJECT_TYPES.contains(projectType)) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "非法项目研发模式（允许 SCRUM/KANBAN/WATERFALL）：" + projectType);
        }
        healthStatus = (healthStatus == null || healthStatus.isBlank())
                ? DEFAULT_HEALTH_STATUS
                : healthStatus.trim().toUpperCase();
        if (!ALLOWED_HEALTH_STATUSES.contains(healthStatus)) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "非法项目健康度状态（允许 ON_TRACK/AT_RISK/OFF_TRACK）：" + healthStatus);
        }
        repoUrl = (repoUrl == null || repoUrl.isBlank()) ? null : repoUrl.trim();
        if (repoUrl != null && repoUrl.length() > MAX_REPO_URL_LENGTH) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "代码仓库地址长度不能超过 " + MAX_REPO_URL_LENGTH + "，实际：" + repoUrl.length());
        }
    }

    /**
     * 创建新项目（{@code ACTIVE}，版本 0）。
     *
     * @param tenantId       租户标识
     * @param organizationId 归属企业
     * @param code           项目编码
     * @param name           项目名称
     * @param description    描述，可为 {@code null}
     * @param leadEmployeeId 负责人，可为 {@code null}
     * @param startDate      计划开始，可为 {@code null}
     * @param targetDate     计划完成，可为 {@code null}
     * @param operator       操作人
     * @return 新项目
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public static Project create(
            long tenantId,
            long organizationId,
            ProjectCode code,
            ProjectName name,
            String description,
            Long leadEmployeeId,
            LocalDate startDate,
            LocalDate targetDate,
            String operator) {
        return create(tenantId, organizationId, code, name, description, leadEmployeeId,
                startDate, targetDate, DEFAULT_PROJECT_TYPE, DEFAULT_HEALTH_STATUS, null, operator);
    }

    @SuppressWarnings("checkstyle:ParameterNumber")
    public static Project create(
            long tenantId,
            long organizationId,
            ProjectCode code,
            ProjectName name,
            String description,
            Long leadEmployeeId,
            LocalDate startDate,
            LocalDate targetDate,
            String projectType,
            String healthStatus,
            String repoUrl,
            String operator) {
        Instant now = Instant.now();
        return new Project(
                null,
                tenantId,
                organizationId,
                code,
                name,
                description,
                ProjectStatus.ACTIVE,
                leadEmployeeId,
                startDate,
                targetDate,
                null,
                null,
                now,
                operator,
                now,
                operator,
                0L,
                projectType,
                healthStatus,
                repoUrl);
    }

    /**
     * 归档项目（{@code ACTIVE → ARCHIVED}）。
     *
     * <p><strong>归档时不做任何数据变更</strong>（决策 D25）：不删成员、不关迭代、
     * 不冻结里程碑。「归档时把进行中的迭代自动关闭」看起来贴心，但它会让归档这个动作
     * 带上不可见的副作用，而恢复归档时无法还原（迭代已经关了，不知道原来哪个是进行中）。
     *
     * @param operator 操作人
     * @return 归档后的项目
     * @throws NexoraException 项目已归档
     */
    public Project archive(String operator) {
        if (status == ProjectStatus.ARCHIVED) {
            throw new NexoraException(ProjectErrorCode.PROJECT_ARCHIVED, "项目已归档，不能重复归档");
        }
        return new Project(
                id, tenantId, organizationId, code, name, description,
                ProjectStatus.ARCHIVED, leadEmployeeId, startDate, targetDate,
                Instant.now(), operator, createdAt, createdBy, Instant.now(), operator, version,
                projectType, healthStatus, repoUrl);
    }

    /**
     * 恢复归档（{@code ARCHIVED → ACTIVE}）。
     *
     * <p>恢复归档<strong>可逆</strong>是刻意的（决策 D24）：误归档是常见操作，
     * 不可逆会把「误操作」变成「必须找 DBA」；而恢复不带来数据风险，
     * 它只是把只读改回可写。
     *
     * @param operator 操作人
     * @return 恢复后的项目
     * @throws NexoraException 项目未归档
     */
    public Project unarchive(String operator) {
        if (status != ProjectStatus.ARCHIVED) {
            throw new NexoraException(ProjectErrorCode.PROJECT_NOT_ARCHIVED, "项目未归档，无法恢复");
        }
        return new Project(
                id, tenantId, organizationId, code, name, description,
                ProjectStatus.ACTIVE, leadEmployeeId, startDate, targetDate,
                null, null, createdAt, createdBy, Instant.now(), operator, version,
                projectType, healthStatus, repoUrl);
    }

    /**
     * 转移项目负责人。
     *
     * <p><strong>{@code leadEmployeeId} 与「该项目的 OWNER」不要求一致</strong>：
     * 前者是「项目负责人」这个展示与通知用的单一指向（列表页要显示一行，
     * 不该为此聚合成员表），后者是权限判定用的集合。两者允许不一致（例如临时共同负责），
     * 但<strong>转移负责人</strong>这个动作会同时更新，避免出现「列表显示 A 是负责人、
     * 实际只有 B 能改设置」。
     *
     * <p>「新负责人必须是该项目 {@code ACTIVE} 成员」这条前置由应用层校验
     * （它需要读成员表），本方法只负责改变聚合状态。
     *
     * @param newLeadEmployeeId 新负责人，可为 {@code null}（清空）
     * @param operator          操作人
     * @return 变更后的项目
     */
    public Project changeLead(Long newLeadEmployeeId, String operator) {
        return new Project(
                id, tenantId, organizationId, code, name, description,
                status, newLeadEmployeeId, startDate, targetDate,
                archivedAt, archivedBy, createdAt, createdBy, Instant.now(), operator, version,
                projectType, healthStatus, repoUrl);
    }

    /**
     * 更新基本信息（名称 / 描述 / 计划起止日期）。
     *
     * <p>编码不在可改字段里：它一旦被外部系统引用，改名会断链（决策见
     * {@link ProjectCode} 的类注释）。
     *
     * @param newName       新名称
     * @param newDescription 新描述，可为 {@code null}
     * @param newStartDate  新计划开始，可为 {@code null}
     * @param newTargetDate 新计划完成，可为 {@code null}
     * @param operator      操作人
     * @return 变更后的项目
     */
    public Project updateBasicInfo(
            ProjectName newName,
            String newDescription,
            LocalDate newStartDate,
            LocalDate newTargetDate,
            String operator) {
        return updateBasicInfo(newName, newDescription, newStartDate, newTargetDate,
                projectType, healthStatus, repoUrl, operator);
    }

    @SuppressWarnings("checkstyle:ParameterNumber")
    public Project updateBasicInfo(
            ProjectName newName,
            String newDescription,
            LocalDate newStartDate,
            LocalDate newTargetDate,
            String newProjectType,
            String newHealthStatus,
            String newRepoUrl,
            String operator) {
        return new Project(
                id, tenantId, organizationId, code, newName, newDescription,
                status, leadEmployeeId, newStartDate, newTargetDate,
                archivedAt, archivedBy, createdAt, createdBy, Instant.now(), operator, version,
                newProjectType, newHealthStatus, newRepoUrl);
    }

    /**
     * 是否已归档。
     *
     * @return 已归档返回 {@code true}
     */
    public boolean isArchived() {
        return status == ProjectStatus.ARCHIVED;
    }

    /**
     * 内容是否可写。
     *
     * <p>调用方应优先使用 {@code ProjectLifecyclePolicy.requireWritable(project)}，
     * 由它抛出带错误码的异常；本方法用于「只需要一个布尔」的场景
     * （如 api 包的 {@code isProjectWritable}）。
     *
     * @return 未归档返回 {@code true}
     */
    public boolean isWritable() {
        return !isArchived();
    }
}
