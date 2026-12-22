import { t } from '../i18n'

export async function request<T = void>(path: string, method = 'GET', data?: object): Promise<T> {
  const headers = new Headers({ Accept: 'application/json' })
  if (data) headers.set('Content-Type', 'application/json')
  const res = await fetch('/api' + path, {
    method,
    headers,
    body: JSON.stringify(data),
    credentials: 'omit',
    cache: 'no-store',
  }).catch(() => {
    throw new Error(t('无法连接服务，请重试'))
  })
  if (!res.ok) {
    if (path.startsWith('/floor-plans') && res.status === 409)
      throw new Error(t('平面图已更新，请重新加载'))
    if (path.endsWith('/layout') && res.status === 400)
      throw new Error(t('请检查分区、图形边界及重叠'))
    if (res.status === 409) throw new Error(t('分区名称已存在'))
    if (res.status === 404) throw new Error(t('记录不存在，请刷新'))
    if (res.status === 400) throw new Error(t('请检查填写内容'))
    throw new Error(t('无法连接服务，请重试'))
  }
  return res.status === 204 ? (undefined as T) : await res.json()
}
