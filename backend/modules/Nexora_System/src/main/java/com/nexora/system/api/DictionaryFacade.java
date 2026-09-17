package com.nexora.system.api;

import java.util.List;
import java.util.Optional;

/**
 * 字典读取门面。
 *
 * <p>各模块的枚举展示统一走字典，避免每个模块各自硬编码下拉项
 * （{@code 02-domain-model.md} §7）。
 *
 * <p>字典是<strong>两级配置</strong>：{@code tenantId = 0} 为平台内置，
 * 租户可自建同编码的字典覆盖平台的那一份。回落语义只在本门面的实现里有一处
 * ——调用方拿到的永远是「这个租户最终该看到的那份字典」，不需要自己判断
 * 该读租户级还是平台级。
 *
 * <p>字典类型不存在时返回空列表而不是抛异常：下拉框拿不到选项是「这个租户
 * 还没配」，不是故障；把它变成异常只会让每个调用方都写一遍 try/catch。
 */
public interface DictionaryFacade {

    /**
     * 查某字典类型下的全部字典项（租户级优先，未命中回落平台内置）。
     *
     * @param tenantId 租户标识，{@code 0} 表示平台内置
     * @param typeCode 字典类型编码
     * @return 字典项快照列表，类型不存在时为空列表
     */
    List<DictionaryItemSnapshot> items(long tenantId, String typeCode);

    /**
     * 查某字典项的展示文案。
     *
     * <p>给「只知道编码、要显示中文」的场景用：调用方不该为了拿一个文案
     * 把整个字典拉下来再自己找一遍。
     *
     * @param tenantId 租户标识，{@code 0} 表示平台内置
     * @param typeCode 字典类型编码
     * @param itemCode 字典项编码
     * @return 展示文案，字典类型或项不存在时为空
     */
    Optional<String> labelOf(long tenantId, String typeCode, String itemCode);
}
