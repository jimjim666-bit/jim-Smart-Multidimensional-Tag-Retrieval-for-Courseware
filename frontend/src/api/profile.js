import request from './request'

export function fetchMyResources(params) {
  return request.get('/profile/my-resources', { params })
}

export function fetchMyFavorites(params) {
  return request.get('/profile/my-favorites', { params })
}
