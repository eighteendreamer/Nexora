package com.nexora.system.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.system.application.command.CreateDictionaryItemCommand;
import com.nexora.system.domain.model.DictionaryCode;
import com.nexora.system.domain.model.DictionaryItem;
import com.nexora.system.domain.model.DictionaryType;
import com.nexora.system.domain.repository.DictionaryRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

/**
 * 字典项「{@code value} 缺省」的守卫（{@link DictionaryCommandService#createItem}）。
 *
 * <h2>⚠️⚠️ 它守的是一个真实发生过的 500（2026-10-21 全链路冒烟）</h2>
 * <p>症状：{@code POST /system/dictionaries/{typeId}/items} **不带 {@code value}** 时返回
 * <strong>500 INTERNAL_ERROR</strong>。
 *
 * <p>根因：{@code CreateDictionaryItemRequest.value} 的 javadoc 写着「实际值，**可为 null**」，
 * 而库里 {@code core.sys_dictionary_item.value} 是 <strong>{@code NOT NULL}</strong>。
 * ORM 会把「字段为 null 的列」**以显式 NULL 写进 INSERT**（`MEMORY.md` 六），
 * 于是库的默认值也救不了 → 撞 NOT NULL。
 *
 * <p>处置：**未给就取编码**。⚠️ 选它而不是「改成必填 400」的理由：
 * 字典的通行约定是 {@code code} 是键、{@code value} 是落库值，绝大多数场景两者相同；
 * 而 DTO 已经**对外承诺了可选**，改成必填是**收紧契约**（会让现有调用方失败）。
 */
class DictionaryCommandServiceItemValueTest {

    private static final long TENANT = 1L;
    private static final long TYPE_ID = 9L;

    private final DictionaryRepository repository = mock(DictionaryRepository.class);
    private final DictionaryCommandService service = new DictionaryCommandService(
            repository, mock(ApplicationEventPublisher.class), mock(AuditEventPublisher.class));

    private void arrangeEmptyType() {
        when(repository.findTypeById(TENANT, TYPE_ID)).thenReturn(Optional.of(
                DictionaryType.of(TYPE_ID, TENANT, DictionaryCode.of("PRIORITY"), "优先级", null, false)));
        when(repository.findItems(anyLong(), anyLong())).thenReturn(List.of());
        when(repository.saveItem(any())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    @DisplayName("⚠️ 不传 value → 用 code 兜底（不是 500，也不是空串）")
    void 未给取值时用编码兜底() {
        arrangeEmptyType();

        DictionaryItem saved = service.createItem(
                TENANT, TYPE_ID, new CreateDictionaryItemCommand("HIGH", "高", null, 1, true));

        assertThat(saved.value())
                .as("库里是 NOT NULL：这里给 null 就会 500")
                .isEqualTo("HIGH");
    }

    @Test
    @DisplayName("空白 value 与不传同义（都兜底成 code）")
    void 空白取值也兜底() {
        arrangeEmptyType();

        DictionaryItem saved = service.createItem(
                TENANT, TYPE_ID, new CreateDictionaryItemCommand("LOW", "低", "   ", 2, true));

        assertThat(saved.value()).isEqualTo("LOW");
    }

    @Test
    @DisplayName("显式给 value → 原样保留（兜底不能覆盖调用方的选择）")
    void 显式取值原样保留() {
        arrangeEmptyType();

        DictionaryItem saved = service.createItem(
                TENANT, TYPE_ID, new CreateDictionaryItemCommand("P1", "最高", "10", 0, true));

        assertThat(saved.value())
                .as("字典的 value 与 code 可以不同（例如 code=P1、value=10）")
                .isEqualTo("10");
    }
}
