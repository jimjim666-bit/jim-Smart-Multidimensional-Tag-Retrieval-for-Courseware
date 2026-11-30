import request from './request'

// 注册：username 4~32 位字母数字下划线，password 8~64 字符，nickname 2~30 位
export function register(payload) {
  return request.post('/auth/register', payload)
}

// 登录：成功后后端写入 Session；失败返回的 body.data 可能带 lockedUntil
export function login(payload) {
  return request.post('/auth/login', payload)
}

export function logout() {
  return request.post('/auth/logout')
}

export function fetchMe() {
  return request.get('/auth/me')
}
