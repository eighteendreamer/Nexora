package com.nexora.organization.domain.model;

/**
 * 团队状态。
 *
 * <p>团队是扁平结构（设计决策 D10），不构成树，因此状态机同样只有两态。
 */
public enum TeamStatus {

    /** 正常可用。 */
    ACTIVE,

    /** 已停用。 */
    DISABLED
}
