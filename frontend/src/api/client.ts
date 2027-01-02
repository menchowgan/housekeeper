import { account, reloadHousehold, familyId, familyRole, pendingInvites, type FamilyRole } from '../stores/account'
import { t } from '../i18n'

// crypto.randomUUID is unavailable on plain HTTP LAN origins.
export function operationId() {
  const bytes = crypto.getRandomValues(new Uint8Array(16))
  bytes[6] = (bytes[6] & 15) | 64
  bytes[8] = (bytes[8] & 63) | 128
  return Array.from(bytes, (b, i) =>
    ([4, 6, 8, 10].includes(i) ? '-' : '') + b.toString(16).padStart(2, '0'),
  ).join('')
}

export function stockPost<T = void>(path: string, data: object, key: string, owner?: number) {
  return request<T>(path, 'POST', data, owner, undefined, undefined, key)
}

export async function request<T = void>(
  path: string,
  method = 'GET',
  data?: object,
  accountId = account.value?.id,
  stream?: {
    delta: (text: string) => void
    signal: AbortSignal
    failure?: (stage: string, ms: number, status?: number) => void
  },
  signal?: AbortSignal,
  operation?: string,
): Promise<T> {
  const initialRole = account.value?.role
  const headers = new Headers({ Accept: 'application/json' })
  if (operation) headers.set('Idempotency-Key', operation)
  if (stream) {
    headers.set('Accept', 'application/x-ndjson, application/json')
    headers.set('X-Chat-Stream', 'true')
  }
  if (accountId != null) headers.set('X-Account-Id', String(accountId))
  if (accountId != null && familyId.value) headers.set('X-Family-Id', familyId.value)
  if (data && !(data instanceof FormData)) headers.set('Content-Type', 'application/json')
  const res = await fetch('/api' + path, {
    method,
    signal: stream?.signal ?? signal,
    headers,
    body: data instanceof FormData ? data : JSON.stringify(data),
    credentials: 'same-origin',
    cache: 'no-store',
  }).catch(() => {
    throw new Error(t('无法连接服务，请重试'))
  })
  if (!path.startsWith('/auth/') && accountId !== account.value?.id)
    throw new Error(t('会话已过期，请重新登录'))
  const home = res.headers.get('X-Family-Id')
  if (home && accountId === account.value?.id) {
    if (familyId.value && home !== familyId.value) {
      reloadHousehold()
      throw new Error(t('家庭信息已变化，请刷新'))
    }
    const invitations = res.headers.get('X-Family-Invitations')
    if (invitations != null) pendingInvites.value = Number(invitations)
    familyId.value = home
    familyRole.value = res.headers.get('X-Family-Role') as FamilyRole
  }
  const role = res.headers.get('X-Account-Role')
  const current = account.value
  if (
    current && current.id === accountId && current.role === initialRole &&
    (role === 'USER' || role === 'MEMBER' || role === 'ADMIN')
  ) current.role = role
  if (res.status === 403 && res.headers.get('X-Access-Denied') === 'role')
    throw new Error(t('没有操作权限'))
  if (!res.ok) {
    if (stream && res.headers.has('X-Chat-Stage'))
      stream.failure?.(
        res.headers.get('X-Chat-Stage')!,
        Number(res.headers.get('X-Chat-Ms')),
        res.status,
      )
    if (
      res.status === 401 &&
      (!path.startsWith('/auth/') ||
        path === '/auth/password' ||
        (path === '/auth/me' && accountId != null))
    ) {
      window.dispatchEvent(new Event('session-expired'))
      throw new Error(t('会话已过期，请重新登录'))
    }
    if (res.status === 401) throw new Error(t('请检查账号和密码'))
    if (res.status === 400 && path === '/auth/recover')
      throw new Error(t('用户名或找回码有误，或找回码已失效'))
    if (res.status === 400 && path === '/auth/password')
      throw new Error(t('请检查当前密码和新密码'))
    if (res.status === 400 && path === '/auth/register')
      throw new Error(t('密码须为 8 至 128 个字符，并包含大写字母、小写字母、数字和特殊字符'))
    if (path === '/assistant/chat' && res.status === 412)
      throw new Error(t('当前范围已失效，请解除范围或重新从平面图选择。'))
    if (path.startsWith('/assistant/photo/')) {
      if (res.status === 410) throw new Error(t('二维码已失效或账号不匹配，请重新扫码'))
      if (res.status === 429) throw new Error(t('请稍后重试'))
    }
    if (path.startsWith('/assistant/settings/vision')) {
      if (res.status === 409) throw new Error(t('模型选择已变化，请刷新后重试'))
      if (res.status === 400) throw new Error(t('请检查识别服务地址和模型名称'))
      if (path.endsWith('/models') && [404,502].includes(res.status)) throw new Error(t('无法获取模型列表，请检查服务地址或手动填写模型'))
      if (res.status === 502) throw new Error(t('图片识别测试失败，请检查模型能力、地址和密钥'))
    }
    if (path === '/assistant/scan') {
      if (res.status === 413) throw new Error(t('一次最多 30 项，请分开拍摄'))
      if (res.status === 400) throw new Error(t('请重新选择图片'))
      if (res.status === 409) throw new Error(t('模型选择已变化，请刷新后重试'))
      if (res.status === 502) throw new Error(t('识别失败，请检查图片清晰度和模型的图片输入能力'))
    }
    if (path === '/assistant/chat' || path === '/assistant/scan' || path.startsWith('/assistant/settings/vision/')) {
      if (res.status === 403) throw new Error(t('请核对服务商、密钥和模型权限'))
      if (res.status === 429) throw new Error(t('请检查服务商额度或稍后重试'))
      if (res.status === 404) throw new Error(t('该模型不可用，请选择其他模型'))
    }
    if (res.status === 403) throw new Error(t('没有操作权限'))
    if (
      res.status === 409 &&
      (path.startsWith('/assistant/sessions/') || path.startsWith('/assistant/memories/'))
    )
      throw new Error(t('会话已更改或删除，请刷新页面'))
    if (
      res.status === 409 &&
      (path.startsWith('/assistant/prompts') || path.startsWith('/assistant/presets'))
    )
      throw new Error(t('提示词或服务商已变更，请复制草稿后刷新。'))
    if (res.status === 409 && path.startsWith('/items') && path !== '/items/batch') throw new Error(t('库存已变化，请重新查询'))
    if (res.status === 409 && path === '/assistant/chat')
      throw new Error(t('模型选择已变化，请刷新后重试'))
    if (res.status === 409 && path.startsWith('/plugins/')) throw new Error(t('插件设置已变更，请刷新后重试。'))
    if (res.status === 409 && path === '/profile') throw new Error(t('个人资料已在其他页面更新，请刷新后重试'))
    if (res.status === 409 && path === '/auth/register') throw new Error(t('用户名已被使用'))
    if (res.status === 502 && !path.startsWith('/assistant/'))
      throw new Error(t('无法连接服务，请重试'))
    if (res.status === 422 && path.startsWith('/assistant/')) throw new Error(t('请先在模型设置中填写 API Key'))
    if (path === '/floor-plans/import') {
      if (res.status === 413) throw new Error(t('导入文件不能超过 5 MB。'))
      if ([400, 409].includes(res.status)) throw new Error(t('请选择有效的平面图 JSON 文件。'))
    }
    if (path === '/inventory/import') {
      if (res.status === 400) throw new Error(t('库存文件无效，请检查分区、数量、日期和图片地址。'))
      if (res.status === 409)
        throw new Error(t('库存数据冲突，未导入。请检查分区名称或刷新后重试。'))
      if (res.status === 413) throw new Error(t('导入文件不能超过 5 MB。'))
    }
    if (res.status === 413 && path === '/assistant/chat') throw new Error(t('内容过长，请缩短问题或增大上下文'))
    if (res.status === 502) throw new Error(t('模型请求失败，请检查密钥、额度和服务状态'))
    if (path.startsWith('/floor-plans') && res.status === 409)
      throw new Error(t('平面图已更新，请重新加载'))
    if (path.endsWith('/layout') && res.status === 400)
      throw new Error(t('请检查分区、图形边界及重叠'))
    if (path.startsWith('/family')) {
      if (res.status === 409) throw new Error(t('家庭关系冲突，请检查成员和待处理邀请'))
      if (res.status === 404 && path.startsWith('/family/search')) throw new Error(t('未找到该用户名'))
    }
    if (path === '/items/batch' && (res.status === 404 || res.status === 409))
      throw new Error(t('存放位置已变化，请刷新后重新选择'))
    if (res.status === 409) throw new Error(t('分区名称已存在'))
    if (res.status === 404) throw new Error(t('记录不存在，请刷新'))
    if (res.status === 400) throw new Error(t('请检查填写内容'))
    throw new Error(t('无法连接服务，请重试'))
  }
  if (stream && res.headers.get('content-type')?.includes('application/x-ndjson')) {
    const reader = res.body!.pipeThrough(new TextDecoderStream()).getReader()
    let buffer = ''
    try {
      while (true) {
        const { done, value } = await reader.read()
        if (done || accountId !== account.value?.id) break
        const lines = (buffer + value).split('\n')
        buffer = lines.pop()!
        for (const line of lines) {
          const event = JSON.parse(line)
          if (event.done) return event.done as T
          if (event.error && event.stage) stream.failure?.(event.stage, event.ms)
          if (typeof event.delta !== 'string') throw new Error()
          stream.delta(event.delta)
        }
      }
    } catch {
      throw new Error(t('模型请求失败，请检查密钥、额度和服务状态'))
    } finally {
      await reader.cancel().catch(() => {})
    }
    throw new Error(t('无法连接服务，请重试'))
  }
  return res.status === 204 ? (undefined as T) : await res.json()
}
