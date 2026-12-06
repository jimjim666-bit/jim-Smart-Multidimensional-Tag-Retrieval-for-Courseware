// 管理后台专用枚举与格式化工具。
// 资源类型/可见性的文案复用 utils/format.js，避免同一枚举出现两套中文；
// 这里补充管理端独有的状态色、标签分类、审计动作与数字/字节格式化。
import { MATERIAL_TYPE_MAP, VISIBILITY_MAP } from './format'

export const MATERIAL_TYPE_LABELS = MATERIAL_TYPE_MAP
export const VISIBILITY_LABELS = VISIBILITY_MAP

// 资源状态：label 用于展示，type 对应 el-tag 的语义色
export const RESOURCE_STATUS = {
  UPLOADING: { label: '上传中', type: 'info' },
  PROCESSING: { label: '处理中', type: 'warning' },
  ACTIVE: { label: '已发布', type: 'success' },
  FAILED: { label: '上传失败', type: 'danger' },
  DELETED: { label: '已删除', type: 'info' },
  BLOCKED: { label: '已下架', type: 'danger' }
}

// 与后端 AdminService.TAG_DIMENSIONS 保持一致
export const TAG_DIMENSIONS = {
  COURSE: '课程',
  EXAM: '考试',
  MATERIAL: '资料类型',
  YEAR: '年份',
  OTHER: '其他'
}

export const TAG_STATUS = {
  ACTIVE: { label: '启用', type: 'success' },
  DISABLED: { label: '已禁用', type: 'info' },
  MERGED: { label: '已合并', type: 'warning' }
}

// 与 com.taglib.admin.AuditActions 的操作码一一对应
export const AUDIT_ACTIONS = {
  DELETE_RESOURCE: '下架资源',
  CREATE_TAG: '新增公共标签',
  UPDATE_TAG: '修改公共标签',
  DISABLE_TAG: '禁用公共标签',
  ENABLE_TAG: '启用公共标签',
  CLEANUP_TEMP_FILES: '清理临时文件',
  REBUILD_STATISTICS: '重算统计',
  AGGREGATE_STATISTICS: '每日统计聚合',
  STATS_DEVIATION: '统计偏差告警',
  DISK_USAGE_ALERT: '磁盘占用告警'
}

export const AUDIT_RESULTS = {
  SUCCESS: { label: '成功', type: 'success' },
  FAILURE: { label: '失败', type: 'danger' }
}

export function formatNumber(value) {
  const num = Number(value)
  if (!Number.isFinite(num)) return '-'
  return num.toLocaleString('zh-CN')
}

export function formatBytes(bytes) {
  const num = Number(bytes)
  if (!Number.isFinite(num) || num <= 0) return '-'
  const units = ['B', 'KB', 'MB', 'GB', 'TB']
  let index = 0
  let size = num
  while (size >= 1024 && index < units.length - 1) {
    size /= 1024
    index += 1
  }
  const digits = index === 0 || size >= 100 ? 0 : 1
  return `${size.toFixed(digits)} ${units[index]}`
}

// stat_date 是北京时间自然日的 YYYY-MM-DD 字符串，不需要再按 UTC 转换
export function formatDate(dateText) {
  return dateText || '-'
}