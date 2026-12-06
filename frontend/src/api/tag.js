import request from './request'

export const MAX_RESOURCE_TAGS = 20

export const DIMENSION_LABELS = {
  COURSE: '课程',
  EXAM: '考试',
  MATERIAL: '资料类型',
  YEAR: '年份',
  OTHER: '其他'
}

export function listVisibleTags() {
  return request.get('/tags/mine')
}

export function createTag(tag) {
  return request.post('/tags', tag)
}

export function appendResourceTags(resourceId, tagIds) {
  return request.post(`/resources/${resourceId}/tags`, { tagIds })
}

export function listResourceTags(resourceId) {
  return request.get(`/resources/${resourceId}/tags`)
}

export function replaceResourceTags(resourceId, tagIds) {
  return request.put(`/resources/${resourceId}/tags`, { tagIds })
}
