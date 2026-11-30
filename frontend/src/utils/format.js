// 时间字段一律为后端输出的 UTC ISO 8601（带 Z），这里按浏览器本地时区展示；
// 禁止在前端手工 ±8 小时。
export function formatDateTime(iso) {
  if (!iso) return '-'
  const d = new Date(iso)
  if (Number.isNaN(d.getTime())) return iso
  const pad = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}`
}

export const MATERIAL_TYPE_MAP = {
  COURSEWARE: '课件',
  EXAM: '试卷',
  EXERCISE: '习题',
  NOTE: '笔记'
}

export const VISIBILITY_MAP = {
  PUBLIC: '公开',
  PRIVATE: '私有'
}

export const RESOURCE_STATUS_MAP = {
  UPLOADING: '上传中',
  PROCESSING: '处理中',
  ACTIVE: '已发布',
  FAILED: '上传失败',
  DELETED: '已删除',
  BLOCKED: '已下架'
}
