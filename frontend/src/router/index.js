import { createRouter, createWebHistory } from 'vue-router'
import { isLoggedIn } from '@/utils/auth'

const routes = [
  { path: '/login', name: 'login', component: () => import('@/views/Login.vue'), meta: { public: true } },
  { path: '/register', name: 'register', component: () => import('@/views/Register.vue'), meta: { public: true } },
  { path: '/profile', name: 'profile', component: () => import('@/views/Profile.vue'), meta: { requiresAuth: true } },
  // 以下页面由 B/C/D/E 负责，先占位，避免路由空指针
  { path: '/', name: 'home', component: () => import('@/views/Home.vue'), meta: { requiresAuth: true } },
  { path: '/upload', name: 'upload', component: () => import('@/views/Upload.vue'), meta: { requiresAuth: true } },
  { path: '/my', name: 'my-resources', component: () => import('@/views/MyResources.vue'), meta: { requiresAuth: true } },
  { path: '/resource/:id', name: 'resource-detail', component: () => import('@/views/ResourceDetail.vue'), meta: { requiresAuth: true } },
  { path: '/:pathMatch(.*)*', redirect: '/' }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

// 除登录/注册外均需登录；localStorage 仅做界面跳转，接口仍以服务端 Session 为准
router.beforeEach((to) => {
  if (to.meta.requiresAuth && !isLoggedIn()) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }
  return true
})

export default router
