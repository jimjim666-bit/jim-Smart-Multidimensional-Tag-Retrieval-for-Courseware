<template>
  <div class="admin-layout">
    <aside class="admin-aside">
      <div class="aside-brand">
        <span class="aside-brand__mark">TAGLIB</span>
        <span class="aside-brand__sub">管理后台</span>
      </div>
      <el-menu router :default-active="route.path" class="aside-menu">
        <el-menu-item index="/admin/stats">数据统计</el-menu-item>
        <el-menu-item index="/admin/resources">资源审核</el-menu-item>
        <el-menu-item index="/admin/tags">公共标签</el-menu-item>
        <el-menu-item index="/admin/audit">审计日志</el-menu-item>
      </el-menu>
      <div class="aside-footer">课件资料多维智能标签检索 · E</div>
    </aside>

    <div class="admin-body">
      <div class="admin-header">
        <div class="header-title">{{ route.meta.title || '管理后台' }}</div>
        <div class="header-right">
          <el-tag size="small" type="success" effect="plain">管理员</el-tag>
          <el-dropdown trigger="click" @command="handleCommand">
            <span class="header-user">
              {{ user?.nickname || user?.username || '管理员' }}
              <span class="caret">▾</span>
            </span>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="home">返回前台</el-dropdown-item>
                <el-dropdown-item command="logout" divided>退出登录</el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </div>

      <main class="admin-main">
        <router-view />
      </main>
    </div>
  </div>
</template>

<script setup>
import { useRoute, useRouter } from 'vue-router'
import { logout } from '@/api/auth'
import { clearLocalUser, currentUser } from '@/utils/auth'
import '@/styles/admin.css'

const route = useRoute()
const router = useRouter()
const user = currentUser

async function handleCommand(command) {
  if (command === 'home') {
    router.push('/')
    return
  }
  if (command !== 'logout') {
    return
  }
  try {
    await logout()
  } catch {
    // 会话已过期也允许本地退出
  } finally {
    clearLocalUser()
    router.replace('/login')
  }
}
</script>