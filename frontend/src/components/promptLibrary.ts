export interface Entry {
  title: string
  text: string
  task: keyof typeof tasks
  trigger: keyof typeof triggers
  keywords: string
  enabled: boolean
}
export interface Group {
  name: string
  enabled: boolean
  entries: Entry[]
}
export interface Preset {
  id: string
  name: string
  groups: Group[]
}
export interface Book {
  revision: number
  defaultId: string
  presets: Preset[]
}
export const tasks = {
  chat: '日常对话',
  stock: '库存操作',
  summary: '上下文总结',
  fact: '记忆提取',
} as const
export const triggers = {
  always: '始终启用',
  keyword: '包含关键词',
  inventory: '库存访问开启',
  memory: '记忆召回开启',
  retry: '重新生成',
  add: '物品入库',
  batch: '批量入库',
  query: '库存查询',
  expiry: '临期分析',
  shopping: '采购建议',
} as const
export const variables = {
  'user.name': '用户名',
  'user.nickname': '用户昵称',
  'assistant.name': '预设名称',
  date: '日期',
  time: '时间',
  weekday: '星期',
  model: '模型名称',
  'session.id': '会话 ID',
  'room.count': '分区数量',
  'room.list': '分区列表',
  'inventory.count': '库存记录数',
  'inventory.expiring': '七天内到期',
  'inventory.expired': '已过期',
  'memory.count': '有效记忆数',
} as const
export function valid(p: Preset) {
  return (
    p.name.trim() &&
    p.groups.flatMap((g) => g.entries).length <= 80 &&
    p.groups.every(
      (g) =>
        g.name.trim() &&
        g.entries.every(
          (e) =>
            e.title.trim() &&
            e.text.trim() &&
            (e.trigger !== 'keyword' || /[^,，\s]/.test(e.keywords)),
        ),
    )
  )
}
