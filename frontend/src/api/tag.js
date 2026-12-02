import axios from 'axios'

/**
 * 标签接口（SRS 3.1.0，负责人 C）。
 *
 * 这里刻意**不用** @/api/request：C 的 /api/tags/mine 目前还没有实现，
 * 直接用全局 request 会因为 404 弹出 "Request failed with status code 404" 的红条，
 * 每次进首页都弹一次很干扰。所以单独用一个不带拦截器的实例，失败就静默返回空数组。
 *
 * C 交付后如果返回结构不同（例如 { list: [...] }），只需要改本文件的 normalizeTags 一处。
 */
const silent = axios.create({
  baseURL: '/api',
  timeout: 8000,
  withCredentials: true
})

function normalizeTags(payload) {
  if (!payload || payload.code !== 'OK') return []
  const data = payload.data
  if (Array.isArray(data)) return data
  if (data && Array.isArray(data.list)) return data.list
  return []
}

export async function listVisibleTags() {
  try {
    const { data } = await silent.get('/tags/mine')
    return normalizeTags(data)
  } catch {
    return []
  }
}

/** 维度中文名，与 SRS 4.1.5 的维度枚举一一对应 */
export const DIMENSION_LABELS = {
  COURSE: '课程',
  EXAM: '考试',
  MATERIAL: '资料类型',
  YEAR: '年份',
  OTHER: '其它'
}
