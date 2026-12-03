import { createRouter, createWebHistory } from 'vue-router'
import { ElMessage } from 'element-plus'
import { getLocalUser, isLoggedIn } from '@/utils/auth'

const routes = [
  { path: '/login', name: 'login', component: () => import('@/views/Login.vue'), meta: { public: true } },
  { path: '/register', name: 'register', component: () => import('@/views/Register.vue'), meta: { public: true } },
  { path: '/profile', name: 'profile', component: () => import('@/views/Profile.vue'), meta: { requiresAuth: true } },
  // 以下页面由 B/C/D/E 负责，先占位，避免路由空指针
  { path: '/', name: 'home', component: () => import('@/views/Home.vue'), meta: { requiresAuth: true } },
  { path: '/upload', name: 'upload', component: () => import('@/views/Upload.vue'), meta: { requiresAuth: true } },
  { path: '/my', name: 'my-resources', component: () => import('@/views/MyResources.vue'), meta: { requiresAuth: true } },
  { path: '/resource/:id', name: 'resource-detail', component: () => import('@/views/ResourceDetail.vue'), meta: { requiresAuth: true } },
  // 管理后台（E）：父路由持有管理员守卫，子路由共用侧栏布局
  {
    path: '/admin',
    component: () => import('@/views/admin/AdminLayout.vue'),
    redirect: '/admin/stats',
    meta: { requiresAuth: true, admin: true },
    children: [
      { path: 'stats', name: 'admin-stats', component: () => import('@/views/admin/Stats.vue'), meta: { title: '数据统计' } },
      { path: 'resources', name: 'admin-resources', component: () => import('@/views/admin/ResourceAudit.vue'), meta: { title: '资源审核' } },
      { path: 'tags', name: 'admin-tags', component: () => import('@/views/admin/TagAdmin.vue'), meta: { title: '公共标签' } },
      { path: 'audit', name: 'admin-audit', component: () => import('@/views/admin/Audit.vue'), meta: { title: '审计日志' } }
    ]
  },
  { path: '/:pathMatch(.*)*', redirect: '/' }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

// 除登录/注册外均需登录；/admin 还要求本地角色为 ADMIN（最终以服务端 Session 为准）
router.beforeEach((to) => {
  if (to.meta.requiresAuth && !isLoggedIn()) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }
  if (to.meta.admin && getLocalUser()?.role !== 'ADMIN') {
    ElMessage.error('需要管理员权限')
    return { path: '/' }
  }
  return true
})

export default router
