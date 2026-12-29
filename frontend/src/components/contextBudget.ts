import type { ContextPolicy } from '../stores/session'
export const parts = {
  system: '系统提示词',
  history: '历史对话',
  summary: '上下文总结',
  memory: '召回记忆',
  question: '当前问题',
  tools: '工具定义',
} as const
export const reasons = {
  included: '已采用',
  budget: '预算不足',
  threshold: '低于阈值',
  rank: '超出 Top K',
  changed: '来源已更新',
} as const

export interface BudgetReport {
  tokens: Record<keyof typeof parts, number>
  policy: ContextPolicy
  replyReserve: number
  encoding: string
  limit: number
  toolHistoryDropped?: number
}
