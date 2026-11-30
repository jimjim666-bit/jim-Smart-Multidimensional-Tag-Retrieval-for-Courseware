import axios from 'axios'
import { ElMessage } from 'element-plus'
import { clearLocalUser } from '@/utils/auth'
import router from '@/router'

const request = axios.create({
  baseURL: '/api',
  timeout: 30000,
  withCredentials: true
})

// 响应拦截：统一解包 Result 体；业务失败按 code 分支提示；401 清态跳登录
request.interceptors.response.use(
  (response) => {
    const body = response.data
    // 文件流（下载）等非 JSON 响应直接放行
    if (body == null || typeof body !== 'object' || body.code == null) {
      return response
    }
    if (body.code === 'OK') {
      return body.data
    }
    handleBizError(body)
    return Promise.reject(body)
  },
  (error) => {
    const status = error.response?.status
    const body = error.response?.data
    if (status === 401) {
      clearLocalUser()
      ElMessage.error(body?.message || '未登录或登录已过期')
      if (router.currentRoute.value.path !== '/login') {
        router.push('/login')
      }
      return Promise.reject(body || error)
    }
    handleBizError(body, error.message)
    return Promise.reject(body || error)
  }
)

function handleBizError(body, fallbackMsg) {
  // 登录锁定等附带数据的错误，交给调用方按需读取 data，这里只弹通用文案
  const message = body?.message || fallbackMsg || '操作失败，请稍后重试'
  ElMessage.error(message)
}

export default request
