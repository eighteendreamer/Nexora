package com.nexora.system.infrastructure;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.system.api.DictionaryFacade;
import com.nexora.system.api.DictionaryItemSnapshot;
import com.nexora.system.domain.model.DictionaryCode;
import com.nexora.system.domain.model.DictionaryItem;
import com.nexora.system.domain.repository.DictionaryRepository;
import com.nexora.system.infrastructure.SysRedisCache.Entry;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 字典读取门面实现。
 *
 * <p><strong>两级回落在这里只有一处实现</strong>：先查租户自己的字典，未命中回落平台内置。
 * 缓存按<strong>「各租户自己的那一份」</strong>分开存——租户键下绝不写入平台内置的内容，
 * 否则平台改一个内置字典就要遍历所有租户失效缓存，漏掉一个租户就会有人继续读到旧值
 * （{@code 06-event-contract.md} §5）。因此平台字典变更只失效租户 {@code 0} 那一个键。
 *
 * <p>实现放在 {@code infrastructure} 而非 {@code application}：它依赖 Redis 缓存，
 * 而各模块的 {@code application} 层都只依赖领域端口，不引用基础设施。
 *
 * <p><strong>返回全部字典项（含已停用）</strong>，由调用方按 {@code enabled} 过滤：
 * 门面是读接口，替调用方隐藏行会让「为什么下拉框少了一项」变成无法排查的问题。
 * 需要展示文案时用 {@link #labelOf}，它对停用项同样有效。
 */
@Service
@Transactional(readOnly = true)
public class DictionaryFacadeImpl implements DictionaryFacade {

    private final DictionaryRepository dictionaryRepository;
    private final SysRedisCache cache;

    /**
     * 构造门面实现。
     *
     * @param dictionaryRepository 字典仓储
     * @param cache                配置读缓存
     */
    public DictionaryFacadeImpl(DictionaryRepository dictionaryRepository, SysRedisCache cache) {
        this.dictionaryRepository = dictionaryRepository;
        this.cache = cache;
    }

    @Override
    public List<DictionaryItemSnapshot> items(long tenantId, String typeCode) {
        String code = normalize(typeCode);
        if (code == null) {
            return List.of();
        }
        Optional<List<DictionaryItemSnapshot>> own = loadOwn(tenantId, code);
        if (own.isPresent()) {
            return own.get();
        }
        // 平台自身没有「再往下回落」的一层，避免自我递归
        if (tenantId == SysCacheKeys.PLATFORM_TENANT_ID) {
            return List.of();
        }
        return loadOwn(SysCacheKeys.PLATFORM_TENANT_ID, code).orElse(List.of());
    }

    @Override
    public Optional<String> labelOf(long tenantId, String typeCode, String itemCode) {
        String code = normalize(itemCode);
        if (code == null) {
            return Optional.empty();
        }
        return items(tenantId, typeCode).stream()
                .filter(item -> code.equals(item.code()))
                .map(DictionaryItemSnapshot::label)
                .findFirst();
    }

    /**
     * 查某租户<strong>自己</strong>的字典（不回落）。
     *
     * @param tenantId 租户标识
     * @param typeCode 字典类型编码
     * @return 字典项列表；该租户没有这个类型时为空
     */
    private Optional<List<DictionaryItemSnapshot>> loadOwn(long tenantId, String typeCode) {
        String cacheKey = SysCacheKeys.dictionary(tenantId, typeCode);
        Optional<Entry<List<DictionaryItemSnapshot>>> cached =
                cache.getList(cacheKey, DictionaryItemSnapshot[].class);
        if (cached.isPresent()) {
            Entry<List<DictionaryItemSnapshot>> entry = cached.get();
            return entry.present() ? Optional.of(entry.value()) : Optional.empty();
        }
        Optional<List<DictionaryItemSnapshot>> loaded = readFromDatabase(tenantId, typeCode);
        loaded.ifPresentOrElse(
                value -> cache.put(cacheKey, value),
                // 空值缓存：没有这个类型是常态（多数租户用平台内置字典），
                // 不缓存它就意味着每次读下拉框都要打两次库
                () -> cache.putAbsent(cacheKey));
        return loaded;
    }

    private Optional<List<DictionaryItemSnapshot>> readFromDatabase(long tenantId, String typeCode) {
        DictionaryCode code;
        try {
            code = DictionaryCode.of(typeCode);
        } catch (NexoraException malformed) {
            // 格式非法的编码不可能存在于库中，按「没有这个字典」处理
            return Optional.empty();
        }
        return dictionaryRepository
                .findType(tenantId, code)
                .map(type -> toSnapshots(tenantId, type.id()));
    }

    private List<DictionaryItemSnapshot> toSnapshots(long tenantId, long typeId) {
        return dictionaryRepository.findItems(tenantId, typeId).stream()
                .map(DictionaryFacadeImpl::toSnapshot)
                .toList();
    }

    private static DictionaryItemSnapshot toSnapshot(DictionaryItem item) {
        return new DictionaryItemSnapshot(
                item.id(),
                item.code(),
                item.label(),
                item.value(),
                item.sortOrder(),
                item.enabled());
    }

    private static String normalize(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
