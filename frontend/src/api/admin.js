import request from './request'

// 管理后台接口封装：请求/响应拦截、401 清态、错误提示由 api/request.js 统一处理，
// 这里的函数只负责路径与参数，返回值即后端 Result.data。

// ---------------------------------------------------------------- 资源审核

export function listResources(params) {
  return request.get('/admin/resources', { params })
}

/** 下架资源：DELETE 的 body 携带必填原因，后端置 BLOCKED 并写审计 */
export function blockResource(resourceId, reason) {
  return request.delete(`/admin/resources/${resourceId}`, { data: { reason } })
}

// ---------------------------------------------------------------- 公共标签

export function listTags(params) {
  return request.get('/admin/tags', { params })
}

export function createTag(payload) {
  return request.post('/admin/tags', payload)
}

export function updateTag(tagId, payload) {
  return request.put(`/admin/tags/${tagId}`, payload)
}

export function disableTag(tagId) {
  return request.patch(`/admin/tags/${tagId}/disable`)
}

export function enableTag(tagId) {
  return request.patch(`/admin/tags/${tagId}/enable`)
}

// ---------------------------------------------------------------- 统计

export function fetchOverview() {
  return request.get('/admin/stats/overview')
}

export function fetchDaily(days = 30) {
  return request.get('/admin/stats/daily', { params: { days } })
}

export function rebuildStatistics(days = 30) {
  return request.post('/admin/stats/rebuild', null, { params: { days } })
}

// ---------------------------------------------------------------- 审计与维护

export function listAuditLogs(params) {
  return request.get('/admin/audit-logs', { params })
}

/** dryRun=true 只统计影响面，不删除文件（SRS EXT-03 试运行） */
export function cleanupFiles(dryRun = true) {
  return request.post('/admin/maintenance/cleanup', null, { params: { dry_run: dryRun } })
}