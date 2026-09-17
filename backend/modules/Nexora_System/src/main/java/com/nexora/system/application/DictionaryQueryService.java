package com.nexora.system.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.system.domain.SystemErrorCode;
import com.nexora.system.domain.model.DictionaryItem;
import com.nexora.system.domain.model.DictionaryType;
import com.nexora.system.domain.repository.DictionaryRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 字典读用例。
 *
 * <p>对应 {@code 04-api-contract.md} §6。字典是两级配置，所有方法显式带 {@code tenantId}。
 */
@Service
@Transactional(readOnly = true)
public class DictionaryQueryService {

    private final DictionaryRepository dictionaryRepository;

    /**
     * 构造服务。
     *
     * @param dictionaryRepository 字典仓储
     */
    public DictionaryQueryService(DictionaryRepository dictionaryRepository) {
        this.dictionaryRepository = dictionaryRepository;
    }

    /**
     * 查某租户的字典类型列表。
     *
     * @param tenantId 租户标识
     * @return 字典类型列表
     */
    public List<DictionaryType> listTypes(long tenantId) {
        return dictionaryRepository.findAllTypes(tenantId);
    }

    /**
     * 查某字典类型下的字典项。
     *
     * <p>先确认类型存在：直接返回空列表会让「类型 id 写错」和「类型下确实没有项」
     * 无法区分，前端只能显示一个空下拉框，管理员不知道是自己配错了还是数据没了。
     *
     * @param tenantId 租户标识
     * @param typeId   类型标识
     * @return 字典项列表
     * @throws NexoraException 字典类型不存在
     */
    public List<DictionaryItem> listItems(long tenantId, long typeId) {
        dictionaryRepository
                .findTypeById(tenantId, typeId)
                .orElseThrow(() -> new NexoraException(
                        SystemErrorCode.DICTIONARY_NOT_FOUND, "字典类型不存在，id=" + typeId));
        return dictionaryRepository.findItems(tenantId, typeId);
    }
}
