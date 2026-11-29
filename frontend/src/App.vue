<script setup>
import AppNavbar from '@/components/AppNavbar.vue'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
</script>

<template>
  <el-config-provider :locale="zhCn">
    <el-container class="app-root">
      <AppNavbar />
      <el-main class="app-main">
        <router-view />
      </el-main>
      <el-footer class="app-footer">TAGLIB · 课件资料多维智能标签检索</el-footer>
    </el-container>
  </el-config-provider>
</template>

<style>
.app-root {
  min-height: 100vh;
}

.app-main {
  width: 100%;
  max-width: 1200px;
  margin: 0 auto;
  padding: 32px 16px 48px;
  box-sizing: border-box;
}

.app-footer {
  height: auto;
  padding: 22px 16px 26px;
  text-align: center;
  font-size: 13px;
  font-weight: 600;
  letter-spacing: 0.5px;
  color: #6d675a;
}
</style>
