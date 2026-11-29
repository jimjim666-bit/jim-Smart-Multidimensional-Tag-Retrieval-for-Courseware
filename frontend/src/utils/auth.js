// 本地登录态仅用于界面快速跳转，权限依据一律以服务端 Session 校验为准。
import { ref } from 'vue'

const STORAGE_KEY = 'taglib_user'

function readStorage() {
  try {
    const raw = localStorage.getItem(STORAGE_KEY)
    return raw ? JSON.parse(raw) : null
  } catch {
    return null
  }
}

// 全局响应式登录态：导航栏、个人中心等组件共享同一份数据，
// 登录/登出后立刻更新界面，无需刷新页面。
export const currentUser = ref(readStorage())

export function getLocalUser() {
  return currentUser.value
}

export function setLocalUser(user) {
  currentUser.value = user
  localStorage.setItem(STORAGE_KEY, JSON.stringify(user))
}

export function clearLocalUser() {
  currentUser.value = null
  localStorage.removeItem(STORAGE_KEY)
}

export function isLoggedIn() {
  return !!currentUser.value
}
