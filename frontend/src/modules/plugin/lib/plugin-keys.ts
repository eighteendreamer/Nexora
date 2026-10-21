/** M23 的查询 key（参数进 key）。 */
export const pluginKeys = {
  all: ["plugin"] as const,
  extensionPoints: () => [...pluginKeys.all, "extension-points"] as const,
  plugins: (extensionPoint: string | null, enabled: boolean | null, page: number) =>
    [...pluginKeys.all, "registrations", extensionPoint, enabled, page] as const,
  plugin: (id: number) => [...pluginKeys.all, "registrations", "detail", id] as const,
};
