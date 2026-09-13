package com.nexora.organization.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.organization.domain.OrganizationErrorCode;
import com.nexora.organization.domain.event.DepartmentCreatedEvent;
import com.nexora.organization.domain.event.DepartmentDisabledEvent;
import com.nexora.organization.domain.event.DepartmentLeaderChangedEvent;
import com.nexora.organization.domain.event.DepartmentMovedEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * 部门聚合测试。
 *
 * <p>对应设计文档 {@code 09-test-plan.md} §2.2。重点覆盖两处「错了也不报错、
 * 只是静默错数据」的风险点：物化路径与自身主键的一致性、以及层级与
 * 是否有上级的一致性。
 */
class DepartmentTest {

    private static final long TENANT_ID = 1L;
    private static final long ORG_ID = 100L;
    private static final String OPERATOR = "tester";

    private static Department 新建根部门() {
        return Department.create(
                TENANT_ID,
                ORG_ID,
                null,
                1,
                DepartmentCode.of("tech"),
                DepartmentName.of("技术中心"),
                null,
                0,
                OPERATOR);
    }

    private static Department 已落库根部门() {
        Department department = 新建根部门();
        department.assignId(1L);
        department.finalizePath(DepartmentPath.root(1L));
        department.pullDomainEvents();
        return department;
    }

    @Nested
    @DisplayName("创建")
    class 创建 {

        @Test
        void 根部门创建后层级为1且无上级() {
            Department department = 新建根部门();
            assertThat(department.getLevel()).isEqualTo(1);
            assertThat(department.isRoot()).isTrue();
            assertThat(department.getStatus()).isEqualTo(DepartmentStatus.ACTIVE);
        }

        @Test
        void 根部门与层级不匹配应被拒绝() {
            assertThatThrownBy(() -> Department.create(
                            TENANT_ID,
                            ORG_ID,
                            null,
                            2,
                            DepartmentCode.of("tech"),
                            DepartmentName.of("技术中心"),
                            null,
                            0,
                            OPERATOR))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("根部门")
                    .extracting(ex -> ((NexoraException) ex).getErrorCode())
                    .isEqualTo(OrganizationErrorCode.DEPARTMENT_PATH_INVALID);
        }

        @Test
        void 非根部门层级为1应被拒绝() {
            assertThatThrownBy(() -> Department.create(
                            TENANT_ID,
                            ORG_ID,
                            1L,
                            1,
                            DepartmentCode.of("backend"),
                            DepartmentName.of("后端组"),
                            null,
                            0,
                            OPERATOR))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("非根部门")
                    .extracting(ex -> ((NexoraException) ex).getErrorCode())
                    .isEqualTo(OrganizationErrorCode.DEPARTMENT_PATH_INVALID);
        }

        @Test
        void 创建事件应携带上级标识() {
            Department child = Department.create(
                    TENANT_ID,
                    ORG_ID,
                    1L,
                    2,
                    DepartmentCode.of("backend"),
                    DepartmentName.of("后端组"),
                    null,
                    0,
                    OPERATOR);

            assertThat(child.peekDomainEvents())
                    .first()
                    .isInstanceOf(DepartmentCreatedEvent.class)
                    .extracting(event -> ((DepartmentCreatedEvent) event).parentId())
                    .isEqualTo(1L);
        }
    }

    @Nested
    @DisplayName("物化路径")
    class 物化路径 {

        @Test
        void 补全路径应成功() {
            Department department = 新建根部门();
            department.assignId(1L);
            department.finalizePath(DepartmentPath.root(1L));

            assertThat(department.getPath().value()).isEqualTo("/1/");
        }

        @Test
        void 路径与自身主键不一致应被拒绝() {
            Department department = 新建根部门();
            department.assignId(1L);

            assertThatThrownBy(() -> department.finalizePath(DepartmentPath.root(2L)))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("不一致")
                    .extracting(ex -> ((NexoraException) ex).getErrorCode())
                    .isEqualTo(OrganizationErrorCode.DEPARTMENT_PATH_INVALID);
        }

        @Test
        void 未持久化时补全路径应失败() {
            assertThatThrownBy(() -> 新建根部门().finalizePath(DepartmentPath.root(1L)))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("尚未持久化");
        }

        @Test
        void 子树重建应更新路径与层级且不产生事件() {
            Department department = 已落库根部门();

            department.relocateSubtree(DepartmentPath.of("/9/8/"), 3, OPERATOR);

            assertThat(department.getPath().value()).isEqualTo("/9/8/");
            assertThat(department.getLevel()).isEqualTo(3);
            assertThat(department.peekDomainEvents()).isEmpty();
        }
    }

    @Nested
    @DisplayName("移动")
    class 移动 {

        @Test
        void 移动到新上级应产生移动事件并更新父标识() {
            Department department = 已落库根部门();

            department.moveTo(7L, DepartmentPath.of("/7/1/"), 2, OPERATOR);

            assertThat(department.getParentId()).isEqualTo(7L);
            assertThat(department.getPath().value()).isEqualTo("/7/1/");
            assertThat(department.getLevel()).isEqualTo(2);
            assertThat(department.peekDomainEvents())
                    .first()
                    .isInstanceOf(DepartmentMovedEvent.class);
        }

        @Test
        void 移动到根层级应允许() {
            Department department = 已落库根部门();
            department.moveTo(7L, DepartmentPath.of("/7/1/"), 2, OPERATOR);
            department.pullDomainEvents();

            department.moveTo(null, DepartmentPath.root(1L), 1, OPERATOR);

            assertThat(department.isRoot()).isTrue();
            assertThat(department.getLevel()).isEqualTo(1);
        }

        @Test
        void 移动到自身之下应被拒绝() {
            Department department = 已落库根部门();

            assertThatThrownBy(() -> department.moveTo(1L, DepartmentPath.of("/1/"), 1, OPERATOR))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("自身")
                    .extracting(ex -> ((NexoraException) ex).getErrorCode())
                    .isEqualTo(OrganizationErrorCode.DEPARTMENT_CYCLE);
        }

        @Test
        void 路径与自身主键不一致应被拒绝() {
            Department department = 已落库根部门();

            assertThatThrownBy(() -> department.moveTo(7L, DepartmentPath.of("/7/2/"), 2, OPERATOR))
                    .isInstanceOf(NexoraException.class)
                    .extracting(ex -> ((NexoraException) ex).getErrorCode())
                    .isEqualTo(OrganizationErrorCode.DEPARTMENT_PATH_INVALID);
        }

        @Test
        void 移动到非根层级却给1应被拒绝() {
            Department department = 已落库根部门();

            assertThatThrownBy(() -> department.moveTo(7L, DepartmentPath.of("/7/1/"), 1, OPERATOR))
                    .isInstanceOf(NexoraException.class)
                    .extracting(ex -> ((NexoraException) ex).getErrorCode())
                    .isEqualTo(OrganizationErrorCode.DEPARTMENT_PATH_INVALID);
        }
    }

    @Nested
    @DisplayName("负责人与排序")
    class 负责人与排序 {

        @Test
        void 变更负责人应产生带新旧标识的事件() {
            Department department = 已落库根部门();

            department.changeLeader(20L, OPERATOR);

            assertThat(department.getLeaderEmployeeId()).isEqualTo(20L);
            assertThat(department.peekDomainEvents())
                    .first()
                    .isInstanceOf(DepartmentLeaderChangedEvent.class)
                    .satisfies(event -> {
                        DepartmentLeaderChangedEvent changed = (DepartmentLeaderChangedEvent) event;
                        assertThat(changed.oldLeaderId()).isNull();
                        assertThat(changed.newLeaderId()).isEqualTo(20L);
                    });
        }

        @Test
        void 清除负责人应产生事件() {
            Department department = 已落库根部门();
            department.changeLeader(20L, OPERATOR);
            department.pullDomainEvents();

            department.changeLeader(null, OPERATOR);

            assertThat(department.getLeaderEmployeeId()).isNull();
            assertThat(department.peekDomainEvents()).hasSize(1);
        }

        @Test
        void 负责人未变化时不产生事件() {
            Department department = 已落库根部门();
            department.changeLeader(null, OPERATOR);

            assertThat(department.peekDomainEvents()).isEmpty();
        }

        @Test
        void 排序未变化时不产生事件() {
            Department department = 已落库根部门();
            department.changeSortOrder(0, OPERATOR);

            assertThat(department.peekDomainEvents()).isEmpty();
        }

        @Test
        void 改名应更新名称但不产生事件() {
            Department department = 已落库根部门();
            department.rename(DepartmentName.of("技术中心（新）"), OPERATOR);

            assertThat(department.getName().value()).isEqualTo("技术中心（新）");
            assertThat(department.peekDomainEvents()).isEmpty();
        }
    }

    @Nested
    @DisplayName("停用")
    class 停用 {

        @Test
        void 停用应产生事件且后续新增下级被拒() {
            Department department = 已落库根部门();

            department.disable("部门撤销", OPERATOR);

            assertThat(department.getStatus()).isEqualTo(DepartmentStatus.DISABLED);
            assertThat(department.peekDomainEvents())
                    .first()
                    .isInstanceOf(DepartmentDisabledEvent.class);
            assertThatThrownBy(() -> department.assertActive("新增下级部门"))
                    .isInstanceOf(NexoraException.class)
                    .extracting(ex -> ((NexoraException) ex).getErrorCode())
                    .isEqualTo(OrganizationErrorCode.ILLEGAL_STATUS_TRANSITION);
        }

        @Test
        void 重复停用应被拒绝() {
            Department department = 已落库根部门();
            department.disable("首次", OPERATOR);

            assertThatThrownBy(() -> department.disable("重复", OPERATOR))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("无法重复停用");
        }

        @Test
        void 未持久化时停用应失败() {
            assertThatThrownBy(() -> 新建根部门().disable("测试", OPERATOR))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("尚未持久化");
        }
    }
}
