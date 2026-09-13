package com.nexora.organization.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.organization.domain.OrganizationErrorCode;
import com.nexora.organization.domain.model.Department;
import com.nexora.organization.domain.model.DepartmentCode;
import com.nexora.organization.domain.model.DepartmentName;
import com.nexora.organization.domain.model.DepartmentPath;
import com.nexora.organization.domain.repository.DepartmentRepository;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * 部门树领域服务测试。
 *
 * <p>对应设计文档 {@code 09-test-plan.md} §2.2 与 §3.1。这里的核心断言是
 * <strong>整棵子树</strong>的路径与层级都被重建——只验证被移动的部门
 * 会让「后代路径没跟着改」这类缺陷漏网，而它正是物化路径方案的主要风险。
 */
class DepartmentTreeServiceTest {

    private static final long TENANT_ID = 1L;
    private static final long ORG_ID = 100L;
    private static final String OPERATOR = "tester";

    private DepartmentRepository departmentRepository;
    private DepartmentCyclePolicy cyclePolicy;
    private DepartmentTreeService treeService;

    @BeforeEach
    void 初始化() {
        departmentRepository = mock(DepartmentRepository.class);
        cyclePolicy = new DepartmentCyclePolicy(departmentRepository);
        treeService = new DepartmentTreeService(departmentRepository, cyclePolicy);
    }

    /** 构造一个已落库的部门，路径与层级由调用方指定。 */
    private static Department 部门(long id, Long parentId, String path, int level, String code) {
        Department department = Department.create(
                TENANT_ID,
                ORG_ID,
                parentId,
                level,
                DepartmentCode.of(code),
                DepartmentName.of(code),
                null,
                0,
                OPERATOR);
        department.assignId(id);
        department.finalizePath(DepartmentPath.of(path));
        department.pullDomainEvents();
        return department;
    }

    @Nested
    @DisplayName("路径与层级计算")
    class 路径与层级计算 {

        @Test
        void 根部门路径为自身主键且层级为1() {
            assertThat(treeService.pathFor(null, 7L).value()).isEqualTo("/7/");
            assertThat(treeService.levelFor(null)).isEqualTo(1);
        }

        @Test
        void 子部门路径为父路径加自身主键且层级为父加一() {
            Department parent = 部门(1L, null, "/1/", 1, "tech");

            assertThat(treeService.pathFor(parent, 5L).value()).isEqualTo("/1/5/");
            assertThat(treeService.levelFor(parent)).isEqualTo(2);
        }
    }

    @Nested
    @DisplayName("移动与子树重建")
    class 移动与子树重建 {

        @Test
        void 移动整棵子树时所有后代路径与层级都应被重建() {
            Department root = 部门(1L, null, "/1/", 1, "tech");
            Department child = 部门(5L, 1L, "/1/5/", 2, "backend");
            Department grandChild = 部门(12L, 5L, "/1/5/12/", 3, "infra");
            Department newParent = 部门(9L, null, "/9/", 1, "ops");

            when(departmentRepository.findSubtree(TENANT_ID, ORG_ID, DepartmentPath.of("/1/")))
                    .thenReturn(List.of(root, child, grandChild));

            treeService.moveTo(root, newParent, OPERATOR);

            assertThat(root.getParentId()).isEqualTo(9L);
            assertThat(root.getPath().value()).isEqualTo("/9/1/");
            assertThat(root.getLevel()).isEqualTo(2);

            assertThat(child.getPath().value()).isEqualTo("/9/1/5/");
            assertThat(child.getLevel()).isEqualTo(3);

            assertThat(grandChild.getPath().value()).isEqualTo("/9/1/5/12/");
            assertThat(grandChild.getLevel()).isEqualTo(4);
        }

        @Test
        void 每个受影响的节点都应被持久化() {
            Department root = 部门(1L, null, "/1/", 1, "tech");
            Department child = 部门(5L, 1L, "/1/5/", 2, "backend");
            Department newParent = 部门(9L, null, "/9/", 1, "ops");

            when(departmentRepository.findSubtree(TENANT_ID, ORG_ID, DepartmentPath.of("/1/")))
                    .thenReturn(List.of(root, child));

            treeService.moveTo(root, newParent, OPERATOR);

            verify(departmentRepository).save(child);
            verify(departmentRepository).save(root);
        }

        @Test
        void 移动到根层级时应重建为一级() {
            Department child = 部门(5L, 1L, "/1/5/", 2, "backend");
            Department grandChild = 部门(12L, 5L, "/1/5/12/", 3, "infra");

            when(departmentRepository.findSubtree(TENANT_ID, ORG_ID, DepartmentPath.of("/1/5/")))
                    .thenReturn(List.of(child, grandChild));

            treeService.moveTo(child, null, OPERATOR);

            assertThat(child.isRoot()).isTrue();
            assertThat(child.getPath().value()).isEqualTo("/5/");
            assertThat(child.getLevel()).isEqualTo(1);
            assertThat(grandChild.getPath().value()).isEqualTo("/5/12/");
            assertThat(grandChild.getLevel()).isEqualTo(2);
        }

        @Test
        void 未持久化的部门不可移动() {
            Department unsaved = Department.create(
                    TENANT_ID,
                    ORG_ID,
                    null,
                    1,
                    DepartmentCode.of("tech"),
                    DepartmentName.of("技术中心"),
                    null,
                    0,
                    OPERATOR);

            assertThatThrownBy(() -> treeService.moveTo(unsaved, null, OPERATOR))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("尚未持久化");
        }

        @Test
        void 移动到自身后代应被拒绝且不落库() {
            Department root = 部门(1L, null, "/1/", 1, "tech");
            Department child = 部门(5L, 1L, "/1/5/", 2, "backend");

            when(departmentRepository.findSubtree(TENANT_ID, ORG_ID, DepartmentPath.of("/1/")))
                    .thenReturn(List.of(root, child));

            assertThatThrownBy(() -> treeService.moveTo(root, child, OPERATOR))
                    .isInstanceOf(NexoraException.class)
                    .extracting(ex -> ((NexoraException) ex).getErrorCode())
                    .isEqualTo(OrganizationErrorCode.DEPARTMENT_CYCLE);

            verify(departmentRepository, never()).save(any(Department.class));
        }
    }

    @Nested
    @DisplayName("成环防护")
    class 成环防护 {

        @Test
        void 移动到自身应被拒绝() {
            Department root = 部门(1L, null, "/1/", 1, "tech");

            assertThatThrownBy(() -> cyclePolicy.assertMovable(root, 1L))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("自身")
                    .extracting(ex -> ((NexoraException) ex).getErrorCode())
                    .isEqualTo(OrganizationErrorCode.DEPARTMENT_CYCLE);
        }

        @Test
        void 移动到自身后代应被拒绝() {
            Department root = 部门(1L, null, "/1/", 1, "tech");
            Department grandChild = 部门(12L, 5L, "/1/5/12/", 3, "infra");

            when(departmentRepository.findSubtree(TENANT_ID, ORG_ID, DepartmentPath.of("/1/")))
                    .thenReturn(List.of(root, grandChild));

            assertThatThrownBy(() -> cyclePolicy.assertMovable(root, 12L))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("成环")
                    .extracting(ex -> ((NexoraException) ex).getErrorCode())
                    .isEqualTo(OrganizationErrorCode.DEPARTMENT_CYCLE);
        }

        @Test
        void 移动到无关部门应放行() {
            Department root = 部门(1L, null, "/1/", 1, "tech");

            when(departmentRepository.findSubtree(TENANT_ID, ORG_ID, DepartmentPath.of("/1/")))
                    .thenReturn(List.of(root));

            cyclePolicy.assertMovable(root, 9L);
        }

        @Test
        void 移动到根层级无需校验() {
            cyclePolicy.assertMovable(部门(1L, null, "/1/", 1, "tech"), null);

            verify(departmentRepository, never()).findSubtree(anyLong(), anyLong(), any());
        }

        @Test
        void 未持久化的部门无法校验成环() {
            Department unsaved = Department.create(
                    TENANT_ID,
                    ORG_ID,
                    null,
                    1,
                    DepartmentCode.of("tech"),
                    DepartmentName.of("技术中心"),
                    null,
                    0,
                    OPERATOR);

            assertThatThrownBy(() -> cyclePolicy.assertMovable(unsaved, 9L))
                    .isInstanceOf(IllegalStateException.class);
        }
    }
}
