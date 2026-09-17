/**
 * Nexora_System 前端类型。
 *
 * 与后端 DTO 一一对应（`docs/modules/Nexora_System/04-api-contract.md` 与
 * `backend/modules/Nexora_System/.../adapter/input/web/dto`）。字段名严格对齐后端
 * record 的组件名，不做改名——改名一次，联调时就要多对一次。
 *
 * 少数「显示元数据」常量（菜单类型文案、字段类型文案与全集、主题变量白名单）
 * 也放在本文件：它们被组件与页面共用，放在组件文件里会引入非组件的导出，
 * 触发 react-refresh/only-export-components 警告。本文件的定位就是
 * 「模块内共享的类型与定义」。
 */

// ------------------------------------------------------------ 菜单

/** 菜单类型全集。类型本身由它推导，避免「联合类型」与「下拉选项」两处各写一份而漂移。 */
export const MENU_TYPES = ["DIRECTORY", "MENU", "BUTTON"] as const;

/** 菜单类型。目录只是容器；MENU / BUTTON 必须绑定权限点。 */
export type MenuType = (typeof MENU_TYPES)[number];

/** 菜单类型文案。 */
export const MENU_TYPE_LABELS: Record<MenuType, string> = {
  DIRECTORY: "目录",
  MENU: "菜单",
  BUTTON: "按钮",
};

/** 菜单（扁平）。 */
export interface Menu {
  id: number;
  /** 上级菜单标识，根节点为 null。 */
  parentId: number | null;
  /**
   * 菜单编码。
   *
   * 它是跨模块引用的稳定标识（M03 的 `iam_role_menu` 按它关联），
   * 后端**不提供改码接口**——改码会静默打断已有角色配置，要改只能删了重建。
   */
  code: string;
  name: string;
  type: MenuType;
  path: string | null;
  icon: string | null;
  i18nKey: string | null;
  /** 绑定的权限点；目录类为 null。 */
  permissionCode: string | null;
  sortOrder: number;
  /** 是否在侧栏显示。 */
  visible: boolean;
}

/** 菜单树节点（后端已组装嵌套结构，前端不需要逐层递归）。 */
export interface MenuTreeNode extends Menu {
  children: MenuTreeNode[];
}

// ------------------------------------------------------------ 模块启停

/** 模块注册信息。 */
export interface SystemModule {
  /** 模块短名，与后端 ModuleRegistry 一致。 */
  moduleName: string;
  /** 对外名称 Nexora_XXX。 */
  artifact: string;
  displayName: string;
  sortOrder: number;
  enabled: boolean;
  builtIn: boolean;
  /** 核心模块不可停用（`SYS_MODULE_CORE_IMMUTABLE`）。 */
  coreModule: boolean;
}

// ------------------------------------------------------------ 系统参数

/** 配置值类型全集。类型本身由它推导，避免两处各写一份而漂移。 */
export const CONFIG_VALUE_TYPES = ["STRING", "NUMBER", "BOOLEAN", "JSON"] as const;

/** 配置值类型。 */
export type ConfigValueType = (typeof CONFIG_VALUE_TYPES)[number];

/**
 * 配置来源。
 *
 * - `TENANT`：租户已覆盖，`value` 是租户值，`platformValue` 是平台默认值；
 * - `PLATFORM_DEFAULT`：继承平台默认，`value === platformValue`。
 */
export type ConfigOrigin = "TENANT" | "PLATFORM_DEFAULT";

/** 敏感配置读取时返回的掩码。 */
export const SENSITIVE_MASK = "******";

/** 敏感配置写入时唯一接受的引用前缀。 */
export const VAULT_REFERENCE_PREFIX = "vault://";

/**
 * 系统参数（**带来源标记**）。
 *
 * `origin` 与 `platformValue` 不是装饰：没有它们，管理员改完配置无法判断哪些是
 * 覆盖、哪些是继承，也就无法安全地「恢复默认」（后端决策 D24）。
 */
export interface SystemConfig {
  key: string;
  /** 生效值；敏感项为掩码；「完全未配置」时为 null。 */
  value: string | null;
  valueType: ConfigValueType;
  description: string | null;
  /** 敏感项读取掩码、写入只接受 `vault://` 引用。 */
  sensitive: boolean;
  /** false 表示只允许通过配置文件注入，界面不可改。 */
  editable: boolean;
  origin: ConfigOrigin;
  /** 提供生效值的租户标识，平台默认为 0。 */
  sourceTenantId: number;
  /** 平台默认值；平台未定义时为 null（敏感项为掩码）。 */
  platformValue: string | null;
}

// ------------------------------------------------------------ 功能开关

/**
 * 功能开关（**含最终判定结果**）。
 *
 * `effective` 是本类型的重点：平台硬关时即使租户配了 `enabled = true`，
 * `effective` 也是 false。把「配置值」与「最终是否生效」分开返回，界面才能明确
 * 告诉管理员「你开了，但平台关了，所以不生效」（后端决策 D25）。
 */
export interface FeatureFlag {
  code: string;
  /** 租户级配置值；null 表示该租户未配置。 */
  enabled: boolean | null;
  origin: ConfigOrigin;
  platformEnabled: boolean;
  /** 最终是否生效。 */
  effective: boolean;
  /**
   * 说明（租户级优先，未配置时回落平台级），两处都没有时为 null。
   *
   * 取值规则与 `enabled` 同源：否则界面会出现「开关值来自租户、说明来自平台」
   * 这种自相矛盾的展示。
   */
  description: string | null;
}

// ------------------------------------------------------------ 字典

/** 字典类型。 */
export interface DictionaryType {
  id: number;
  /** 字典编码，租户内唯一且创建后不可变。 */
  code: string;
  name: string;
  description: string | null;
  /** 内置类型不可删除（`SYS_DICTIONARY_BUILT_IN_IMMUTABLE`）。 */
  builtIn: boolean;
}

/** 字典项。带 `typeId`：修改与删除字典项时后端要求同时给出所属类型。 */
export interface DictionaryItem {
  id: number;
  typeId: number;
  code: string;
  label: string;
  value: string | null;
  sortOrder: number;
  enabled: boolean;
}

// ------------------------------------------------------------ 自定义字段

/**
 * 字段类型全集（后端 `FieldType` 的小写外部名）。
 *
 * 类型本身由它推导：zod 的枚举校验与下拉选项都直接用它，不会出现
 * 「校验放行但下拉里没有」这类漂移。
 */
export const FIELD_TYPES = [
  "string",
  "text",
  "number",
  "decimal",
  "boolean",
  "date",
  "datetime",
  "select",
  "multi_select",
  "user",
  "department",
  "project",
  "server",
] as const;

/** 自定义字段类型。 */
export type CustomFieldType = (typeof FIELD_TYPES)[number];

/** 字段类型文案。 */
export const FIELD_TYPE_LABELS: Record<CustomFieldType, string> = {
  string: "短文本",
  text: "长文本",
  number: "整数",
  decimal: "小数",
  boolean: "布尔",
  date: "日期",
  datetime: "日期时间",
  select: "单选",
  multi_select: "多选",
  user: "用户",
  department: "部门",
  project: "项目",
  server: "服务器",
};

/** 需要选项编辑器的字段类型（后端要求 select / multi_select 必须有 options）。 */
export const OPTION_FIELD_TYPES: readonly CustomFieldType[] = ["select", "multi_select"];

/** 需要范围校验的字段类型。 */
export const NUMERIC_FIELD_TYPES: readonly CustomFieldType[] = ["number", "decimal"];

/** `select` / `multi_select` 的选项。 */
export interface CustomFieldOption {
  label: string;
  value: string;
}

/** 数值类字段的范围校验。 */
export interface CustomFieldValidation {
  min?: number;
  max?: number;
}

/**
 * 范围校验的**编辑态**。
 *
 * 输入框里的值始终是字符串（用户可能停在 `-`、`1.` 这类中间态），
 * 直接用 number 受控会让中间态被抹掉。提交前由页面转回
 * {@link CustomFieldValidation}。
 */
export interface ValidationDraft {
  min: string;
  max: string;
}

/** 自定义字段定义。 */
export interface CustomFieldDefinition {
  id: number;
  /** 挂载的业务对象类型（自由字符串，本模块只存不解释）。 */
  entityType: string;
  /** 字段编码，同一对象类型内唯一且创建后不可变。 */
  code: string;
  label: string;
  fieldType: CustomFieldType;
  required: boolean;
  defaultValue: string | null;
  options: CustomFieldOption[] | null;
  validation: CustomFieldValidation | null;
  sortOrder: number;
  enabled: boolean;
}

/** 删除字段定义的影响评估。 */
export interface CustomFieldImpact {
  fieldId: number;
  /** 将被连带删除的取值条数。 */
  valueCount: number;
  entityTypes: string[];
}

/**
 * 自定义字段可挂载的业务对象类型。
 *
 * 后端 `GET /custom-fields` 把 `entityType` 作为**必填**查询参数，且没有
 * 「列出全部 entityType」的接口（它是业务模块自定义的自由字符串）。
 * 这里列出文档中出现的对象类型，供界面选择与分组展示。
 */
export const CUSTOM_FIELD_ENTITY_TYPES: string[] = ["project", "requirement", "server"];

// ------------------------------------------------------------ 主题

/**
 * 主题变量白名单。
 *
 * **只允许这些键**，其余一律被后端拒绝（`SYS_THEME_VARIABLE_NOT_ALLOWED`）。
 * 界面不提供任意 CSS 输入——那是注入风险，也会让主题变成不可控的黑盒（决策 D42）。
 */
export const THEME_VARIABLE_KEYS = [
  "primaryColor",
  "textColorBase",
  "textColor2",
  "borderColor",
  "borderRadius",
] as const;

/** 主题变量键。 */
export type ThemeVariableKey = (typeof THEME_VARIABLE_KEYS)[number];

/** 主题变量 → 中文说明。 */
export const THEME_VARIABLE_LABELS: Record<ThemeVariableKey, string> = {
  primaryColor: "主色",
  textColorBase: "正文颜色",
  textColor2: "次要文字颜色",
  borderColor: "边框颜色",
  borderRadius: "圆角",
};

/** 主题变量取值（缺省键表示未设置，渲染时回落到设计基线）。 */
export type ThemeVariables = Partial<Record<ThemeVariableKey, string>>;

/** 设计基线取值（`07-ui-pages.md` §1），用于未设置变量的预览回落。 */
export const THEME_VARIABLE_FALLBACKS: Record<ThemeVariableKey, string> = {
  primaryColor: "#111827",
  textColorBase: "#1F2937",
  textColor2: "#6B7280",
  borderColor: "#E5E7EB",
  borderRadius: "6px",
};

/** 主题。 */
export interface Theme {
  themeCode: string;
  name: string;
  variables: ThemeVariables;
  isDefault: boolean;
}

// ------------------------------------------------------------ 请求入参

export interface CreateMenuPayload {
  parentId: number | null;
  code: string;
  name: string;
  type: MenuType;
  path?: string;
  icon?: string;
  i18nKey?: string;
  permissionCode?: string;
  sortOrder: number;
  visible: boolean;
}

/**
 * 修改菜单（部分更新）。
 *
 * 后端约定：字段为 null 表示「不修改」，因此这里用可选字段而不是 `string | null`，
 * 且空字符串一律不提交——「清空」在当前契约下无法表达。
 * 编码与类型不在请求里（后端不提供改码接口）。
 */
export interface UpdateMenuPayload {
  name?: string;
  path?: string;
  icon?: string;
  i18nKey?: string;
  permissionCode?: string;
  sortOrder?: number;
  visible?: boolean;
}

export interface DisableModulePayload {
  reason: string;
  confirmed: boolean;
}

export interface SetSystemConfigPayload {
  value: string;
  /** 已存在的配置键会沿用其已声明的类型，此处只做一致性校验。 */
  valueType?: ConfigValueType;
  description?: string;
}

export interface SetFeatureFlagPayload {
  enabled: boolean;
  description?: string;
}

export interface CreateDictionaryTypePayload {
  code: string;
  name: string;
  description?: string;
}

export interface UpdateDictionaryTypePayload {
  name?: string;
  description?: string;
}

export interface CreateDictionaryItemPayload {
  code: string;
  label: string;
  value?: string;
  sortOrder: number;
  enabled: boolean;
}

export interface UpdateDictionaryItemPayload {
  label?: string;
  value?: string;
  sortOrder?: number;
  enabled?: boolean;
}

export interface CreateCustomFieldPayload {
  entityType: string;
  code: string;
  label: string;
  fieldType: CustomFieldType;
  required: boolean;
  defaultValue?: string;
  options?: CustomFieldOption[] | null;
  validation?: CustomFieldValidation | null;
  sortOrder: number;
  enabled: boolean;
}

/** 修改字段定义（部分更新）；编码与字段类型不可修改。 */
export interface UpdateCustomFieldPayload {
  label?: string;
  required?: boolean;
  defaultValue?: string;
  options?: CustomFieldOption[] | null;
  validation?: CustomFieldValidation | null;
  sortOrder?: number;
  enabled?: boolean;
}

export interface UpdateThemePayload {
  name?: string;
  variables: ThemeVariables;
}
