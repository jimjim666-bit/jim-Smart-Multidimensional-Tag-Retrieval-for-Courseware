import request from './request'

export function uploadResource(formData, onUploadProgress) {
  return request.post('/resources', formData, {
    timeout: 300000,
    headers: { 'Content-Type': 'multipart/form-data' },
    onUploadProgress
  })
}

export function updateResource(resourceId, data) {
  return request.put(`/resources/${String(resourceId)}`, data)
}

export function deleteResource(resourceId) {
  return request.delete(`/resources/${String(resourceId)}`)
}

export function updateResourceVisibility(resourceId, visibility) {
  return request.patch(`/resources/${String(resourceId)}/visibility`, { visibility })
}
