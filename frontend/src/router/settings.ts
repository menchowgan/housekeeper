export const aiTabs = ['model', 'tasks', 'assistant', 'context', 'prompts', 'plugins'] as const
export type SettingsTab = 'profile' | (typeof aiTabs)[number]
export const labels = {
  profile: '个人资料',
  model: '模型设置',
  tasks: 'AI 模型任务分工',
  assistant: 'AI 助手设置',
  context: '检索与预算',
  prompts: '提示词管理',
  plugins: '插件管理',
} as const

export function settingsPath(tab: SettingsTab) {
  return '/settings/' + (tab === 'model' ? 'models' : tab)
}

export const settingsTabs: SettingsTab[] = ['profile', ...aiTabs]

export function currentTab(path: string, legacy?: unknown): SettingsTab {
  return settingsTabs.find(tab => settingsPath(tab) === path || (path === '/settings' && tab === legacy)) ?? 'profile'
}
