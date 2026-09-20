package com.nexora.system.infrastructure;

import com.nexora.system.api.CustomFieldWriteFacade;
import com.nexora.system.application.CustomFieldCommandService;
import com.nexora.system.application.command.ReplaceCustomFieldValuesCommand;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * 自定义字段写入门面实现。
 *
 * <p><strong>刻意只是一层转发</strong>：写入的校验（字段定义存在、属于同一业务对象类型、
 * 取值格式与必填）与审计全部复用 {@link CustomFieldCommandService}，
 * 本类不复制任何一条规则——「同一规则只能有一个可信实现」。
 * 若这里再写一遍校验，HTTP 入口与跨模块门面迟早会分叉，
 * 而分叉的表现是「同一个值从某个入口能写进去、从另一个入口写不进去」，
 * 且不报错、只留脏数据。
 *
 * <p>实现放在 {@code infrastructure} 而非 {@code application}：它是对外契约的适配器，
 * 与 HTTP 控制器同属「输入适配」层，只是调用方从 HTTP 换成了另一个模块
 * （与 {@code CustomFieldFacadeImpl} 同一取舍）。这样 {@code application}
 * 保持「只服务本模块的用例」，不必为跨模块调用者操心。
 *
 * <p>不加 {@code @Transactional}：{@link CustomFieldCommandService#replaceValues} 自带事务，
 * 而调用方（如 M06 创建项目）本身已在事务中——这里再声明一次只会让人误以为
 * 「本门面自成事务、失败不影响调用方」，而事实相反：调用方的事务必须一起回滚。
 */
@Service
public class CustomFieldWriteFacadeImpl implements CustomFieldWriteFacade {

    private final CustomFieldCommandService commandService;

    /**
     * 构造门面实现。
     *
     * @param commandService 自定义字段写用例
     */
    public CustomFieldWriteFacadeImpl(CustomFieldCommandService commandService) {
        this.commandService = commandService;
    }

    @Override
    public void replaceValues(
            long tenantId, String entityType, long entityId, Map<Long, String> values) {
        commandService.replaceValues(
                tenantId, new ReplaceCustomFieldValuesCommand(entityType, entityId, values));
    }
}
