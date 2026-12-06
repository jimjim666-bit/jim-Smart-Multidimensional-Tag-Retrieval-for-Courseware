<script setup>
import { computed, onMounted } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { fetchMe, logout } from '@/api/auth'
import { currentUser, setLocalUser, clearLocalUser } from '@/utils/auth'

const router = useRouter()
const route = useRoute()
const user = currentUser

const nickname = computed(() => user.value?.nickname || user.value?.username || '')

const navItems = computed(() => {
  const items = [
    { path: '/', label: '首页' },
    { path: '/upload', label: '上传资料' },
    { path: '/my', label: '我的资源' }
  ]
  if (user.value?.role === 'ADMIN') {
    items.push({ path: '/admin', label: '管理后台' })
  }
  return items
})

function isActive(path) {
  if (path === '/admin') return route.path.startsWith('/admin')
  return route.path === path
}

onMounted(async () => {
  // 没有本地登录态时不要请求 /auth/me：否则匿名访问任一页面都会收到 401，
  // 被全局拦截器弹「未登录或登录已过期」并强制跳转到登录页。
  if (!user.value) return
  // 有本地登录态时再用服务端 Session 校正，Session 过期则清掉本地缓存
  try {
    const me = await fetchMe()
    setLocalUser(me)
  } catch {
    // 拦截器已处理 401 清态与跳转，这里兜底
    clearLocalUser()
  }
})

async function onLogout() {
  try {
    await ElMessageBox.confirm('确定要退出登录吗？', '提示', { type: 'warning' })
  } catch {
    return
  }
  try {
    await logout()
  } finally {
    clearLocalUser()
    ElMessage.success('已退出登录')
    router.push('/login')
  }
}
</script>

<template>
  <el-header class="navbar">
    <div class="brand" @click="router.push('/')">
      <span class="brand-dot" aria-hidden="true"></span>
      <span class="brand-text">
        <span class="brand-name">TAGLIB</span>
        <span class="brand-sub"> <span class="brand-sep">·</span> 课件资料检索</span>
      </span>
    </div>
    <nav class="nav-links" v-if="user">
      <el-link
        v-for="item in navItems"
        :key="item.path"
        underline="never"
        :class="{ active: isActive(item.path) }"
        @click="router.push(item.path)"
      >
        {{ item.label }}
      </el-link>
    </nav>
    <div class="nav-right">
      <template v-if="user">
        <el-link underline="never" @click="router.push('/profile')">{{ nickname }}</el-link>
        <el-button size="small" @click="onLogout">退出</el-button>
      </template>
      <template v-else>
        <el-button size="small" :type="route.path === '/register' ? 'default' : 'primary'" @click="router.push('/login')">登录</el-button>
        <el-button size="small" @click="router.push('/register')">注册</el-button>
      </template>
    </div>
  </el-header>
</template>

<style scoped>
.navbar {
  position: sticky;
  top: 16px;
  z-index: 100;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  width: min(1200px, calc(100% - 32px));
  height: auto;
  margin: 16px auto 0;
  padding: 10px 18px;
  box-sizing: border-box;
  background: #fff;
  border: 2.5px solid var(--tag-ink);
  border-radius: 999px;
  box-shadow: 4px 4px 0 var(--tag-ink);
}

.brand {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 16px;
  font-weight: 800;
  letter-spacing: 0.3px;
  cursor: pointer;
  color: var(--tag-ink);
  user-select: none;
}

.brand-dot {
  flex: none;
  width: 18px;
  height: 18px;
  border-radius: 50%;
  background: var(--tag-blue-2);
  border: 2.5px solid var(--tag-ink);
  transition: background 0.15s ease;
}

.brand:hover .brand-dot {
  background: var(--tag-yellow);
}

.brand-sep {
  color: var(--tag-blue-2);
}

.brand-text {
  white-space: nowrap;
}

.nav-links {
  display: flex;
  align-items: center;
  gap: 18px;
}

.nav-links :deep(.el-link) {
  color: var(--tag-ink);
  font-weight: 700;
}

.nav-links :deep(.el-link.active) {
  color: var(--tag-blue);
  text-decoration: underline;
  text-underline-offset: 4px;
}

.nav-right {
  display: flex;
  align-items: center;
  gap: 12px;
}

@media (max-width: 640px) {
  .navbar {
    padding: 8px 14px;
  }

  .brand {
    gap: 8px;
    font-size: 15px;
  }

  .brand-sub {
    display: none;
  }

  .nav-links {
    gap: 12px;
  }
}

.nav-right :deep(.el-link) {
  color: var(--tag-ink);
}
</style>
