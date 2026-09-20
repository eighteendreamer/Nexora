package com.nexora.project;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.AbstractIntegrationTest;
import com.nexora.project.domain.model.DepartmentRef;
import com.nexora.project.domain.model.Project;
import com.nexora.project.domain.model.ProjectCode;
import com.nexora.project.domain.model.ProjectMember;
import com.nexora.project.domain.model.ProjectName;
import com.nexora.project.domain.model.ProjectQuery;
import com.nexora.project.domain.model.ProjectRole;
import com.nexora.project.domain.model.ProjectVisibility;
import com.nexora.project.domain.repository.ProjectMemberRepository;
import com.nexora.project.domain.repository.ProjectRepository;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

/**
 * 部门子树可见性的集成测试（缺口 3 的落地验证）。
 *
 * <p>它验证的是「{@code project_member.department_path} 被填上之后，按路径前缀过滤
 * 真的能查到下级部门成员参与的项目」——这条链路有三段，任何一段断了都不会报错：
 *
 * <pre>
 * ① M02 的员工快照给出主部门物化路径
 * ② M06 入组时把 (department_id, department_path) 一起写进成员行
 * ③ 查询时把路径前缀拼成 LIKE '前缀%'（尾斜杠保证不误命中相邻编号）
 * </pre>
 *
 * <p><strong>为什么必须是集成测试</strong>：前缀匹配发生在 SQL 里，
 * 而「{@code likeLeft} 还是 {@code likeRight}」这类错误在纯单元测试里看不出来——
 * 写错方向只会让结果静默变成空集。
 *
 * <p>四条断言分别对应四个方向：下级命中、相邻编号不命中、跨租户不命中、路径为空时收窄。
 */
@Transactional
class ProjectDepartmentSubtreeIntegrationTest extends AbstractIntegrationTest {

    private static final long TENANT_ID = 9_500_301L;
    private static final long OTHER_TENANT_ID = 9_500_302L;
    private static final long ORGANIZATION_ID = 7_700_001L;
    private static final String OPERATOR = "system";

    /** 部门 5 的物化路径。 */
    private static final String DEPT_5_PATH = "/1/5/";

    /** 部门 5 的下级部门 9 的物化路径。 */
    private static final String DEPT_9_PATH = "/1/5/9/";

    /** 编号相邻的部门 50 的物化路径——前缀 {@code /1/5} 会误命中它，{@code /1/5/} 不会。 */
    private static final String DEPT_50_PATH = "/1/50/";

    @Autowired
    private ProjectRepository projectRepository;

    @Autowired
    private ProjectMemberRepository memberRepository;

    private long createProject(long tenantId, String code) {
        Project project = Project.create(
                tenantId, ORGANIZATION_ID, new ProjectCode(code), new ProjectName("项目 " + code),
                null, null, null, null, OPERATOR);
        return projectRepository.save(project).id();
    }

    private void addMember(
            long tenantId, long projectId, long employeeId, DepartmentRef department) {
        memberRepository.save(ProjectMember.join(
                tenantId, projectId, employeeId, null, ProjectRole.MEMBER, department, OPERATOR));
    }

    private static ProjectVisibility subtree(String... prefixes) {
        return ProjectVisibility.departmentPaths(List.of(prefixes));
    }

    @Test
    @DisplayName("路径前缀能查到下级部门成员参与的项目")
    void 子树前缀命中下级部门() {
        long projectId = createProject(TENANT_ID, "SUB1");
        addMember(TENANT_ID, projectId, 10_001L, new DepartmentRef(9L, DEPT_9_PATH));

        // 部门 5 的子树范围（前缀 /1/5/）应当包含下级部门 9 参与的项目
        assertThat(projectRepository.isVisible(TENANT_ID, projectId, subtree(DEPT_5_PATH))).isTrue();
        // 列表查询走的是同一组条件，条目数必须与 isVisible 一致
        assertThat(projectRepository.query(TENANT_ID, ProjectQuery.defaults(), subtree(DEPT_5_PATH)))
                .extracting(Project::id)
                .containsExactly(projectId);
        assertThat(projectRepository.count(TENANT_ID, ProjectQuery.defaults(), subtree(DEPT_5_PATH)))
                .isEqualTo(1L);
    }

    @Test
    @DisplayName("部门自身的项目也在子树范围内")
    void 子树前缀包含部门自身() {
        long projectId = createProject(TENANT_ID, "SUB2");
        addMember(TENANT_ID, projectId, 10_002L, new DepartmentRef(5L, DEPT_5_PATH));

        assertThat(projectRepository.isVisible(TENANT_ID, projectId, subtree(DEPT_5_PATH))).isTrue();
    }

    @Test
    @DisplayName("相邻编号的部门不被误命中")
    void 相邻编号部门不越权() {
        long projectId = createProject(TENANT_ID, "SUB3");
        // 部门 50 的路径是 /1/50/：若前缀少了尾斜杠（/1/5），它会被当成部门 5 的子树
        addMember(TENANT_ID, projectId, 10_003L, new DepartmentRef(50L, DEPT_50_PATH));

        assertThat(projectRepository.isVisible(TENANT_ID, projectId, subtree(DEPT_5_PATH))).isFalse();
    }

    @Test
    @DisplayName("跨租户的项目不因部门路径相同而被命中")
    void 跨租户不串() {
        long otherProjectId = createProject(OTHER_TENANT_ID, "SUB4");
        addMember(OTHER_TENANT_ID, otherProjectId, 10_004L, new DepartmentRef(9L, DEPT_9_PATH));

        // 同一份前缀在两个租户下取值，但租户条件把结果分开了
        assertThat(projectRepository.isVisible(
                TENANT_ID, otherProjectId, subtree(DEPT_5_PATH))).isFalse();
        assertThat(projectRepository.isVisible(
                OTHER_TENANT_ID, otherProjectId, subtree(DEPT_5_PATH))).isTrue();
    }

    @Test
    @DisplayName("路径为空的成员两种部门过滤都命不中（可见性收窄）")
    void 路径为空时收窄() {
        long projectId = createProject(TENANT_ID, "SUB5");
        // 部门不可解析时 (department_id, department_path) 一起为 NULL（库层 CHECK 保证）：
        // 该成员不参与任何部门维度的过滤，方向是可见性收窄——「看得少」而不是「看得多」。
        // 与之相对，调用方在**根部门**路径拿不到时会退化为按直接部门（见解析器单测），
        // 那是「查询条件」的退化，与「成员没有部门」是两回事
        addMember(TENANT_ID, projectId, 10_005L, null);

        assertThat(projectRepository.isVisible(TENANT_ID, projectId, subtree(DEPT_5_PATH))).isFalse();
        assertThat(projectRepository.isVisible(
                TENANT_ID, projectId, ProjectVisibility.departments(List.of(5L)))).isFalse();
    }

    @Test
    @DisplayName("按直接部门过滤命中有路径的成员")
    void 按直接部门过滤命中() {
        long projectId = createProject(TENANT_ID, "SUB6");
        addMember(TENANT_ID, projectId, 10_006L, new DepartmentRef(5L, DEPT_5_PATH));

        assertThat(projectRepository.isVisible(
                TENANT_ID, projectId, ProjectVisibility.departments(List.of(5L)))).isTrue();
    }
}
