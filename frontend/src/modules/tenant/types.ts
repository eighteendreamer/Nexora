/**
 * Nexora_Tenant 前端类型。
 *
 * 与后端 DTO 一一对应，命名对齐 docs/modules/Nexora_Tenant/04-api-contract.md。
 */

/** 租户状态。与后端 TenantStatus 枚举一致。 */
export type TenantStatus = "ACTIVE" | "DISABLED" | "ARCHIVED";

/** 租户成员类型。 */
export type MemberType = "OWNER" | "ADMIN" | "MEMBER";

/** 租户成员状态。 */
export type MemberStatus = "ACTIVE" | "REMOVED";

/**
 * 配置值 / 开关状态的来源。
 *
 * 后端不落库默认值，读取时动态解析（见 03-database-design.md 第 6 节），
 * 因此这个字段是判断「该租户是否显式覆盖过」的唯一依据。
 */
export type ValueSource = "TENANT" | "PLATFORM" | "CODE";

/** 配置值类型。 */
export type SettingValueType = "STRING" | "NUMBER" | "BOOLEAN" | "JSON";

/** 租户摘要。 */
export interface Tenant {
  id: number;
  code: string;
  name: string;
  status: TenantStatus;
  expiredAt: string | null;
  expired: boolean;
  createdAt: string;
  updatedAt: string;
  contactName?: string | null;
  contactEmail?: string | null;
  contactPhone?: string | null;
  industry?: string | null;
  remark?: string | null;
}

/** 租户详情，含统计。 */
export interface TenantDetail extends Tenant {
  memberCount: number;
  ownerCount: number;
  settingCount: number;
  enabledFeatureCount: number;
}

/** 租户成员。 */
export interface TenantMember {
  userId: string;
  memberType: MemberType;
  status: MemberStatus;
  joinedAt: string;
}

/** 配置项（已解析，含来源）。 */
export interface TenantSetting {
  key: string;
  value: string;
  type: SettingValueType;
  source: ValueSource;
}

/** 功能开关（已解析，含来源）。 */
export interface TenantFeature {
  featureKey: string;
  enabled: boolean;
  config: string | null;
  source: ValueSource;
}

/** 创建租户入参。 */
export interface CreateTenantPayload {
  code: string;
  name: string;
  ownerUserId: string;
  expiredAt?: string | null;
  contactName?: string;
  contactEmail?: string;
  contactPhone?: string;
  industry?: string;
  remark?: string;
}

/** 修改租户入参。编码不可修改，故不在其中。 */
export interface UpdateTenantPayload {
  name?: string;
  expiredAt?: string | null;
  clearExpiredAt?: boolean;
  contactName?: string;
  contactEmail?: string;
  contactPhone?: string;
  industry?: string;
  remark?: string;
}

/** 租户状态变更动作。 */
export type TenantStatusAction = "enable" | "disable" | "archive";

/** 租户列表查询参数。 */
export interface TenantListParams {
  status?: TenantStatus | "";
  keyword?: string;
  page?: number;
  pageSize?: number;
}
