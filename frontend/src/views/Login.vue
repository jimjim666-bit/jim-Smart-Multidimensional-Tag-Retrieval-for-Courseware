<script setup>
import { onUnmounted, reactive, ref } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { login } from '@/api/auth'
import { setLocalUser } from '@/utils/auth'

const router = useRouter()
const route = useRoute()
const formRef = ref()
const loading = ref(false)

const form = reactive({
  username: '',
  password: ''
})

const rules = {
  username: [{ required: true, message: '请输入账号', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }]
}

// 锁定倒计时：AUTH_ACCOUNT_LOCKED 附带 lockedUntil（UTC ISO 8601）
const lockedRemain = ref(0)
let timer = null

function startCountdown(lockedUntil) {
  if (!lockedUntil) return
  const end = new Date(lockedUntil).getTime()
  const tick = () => {
    const remain = Math.max(0, Math.ceil((end - Date.now()) / 1000))
    lockedRemain.value = remain
    if (remain <= 0) {
      timer = null
    } else {
      timer = setTimeout(tick, 1000)
    }
  }
  clearTimeout(timer)
  tick()
}

// 离开登录页时清掉倒计时，避免定时器在组件卸载后继续运行
onUnmounted(() => clearTimeout(timer))

async function onSubmit() {
  if (loading.value) return
  try {
    await formRef.value.validate()
  } catch {
    return
  }
  loading.value = true
  try {
    const data = await login({ username: form.username.trim(), password: form.password })
    setLocalUser(data)
    ElMessage.success('登录成功')
    const redirect = route.query.redirect
    router.push(typeof redirect === 'string' && redirect.startsWith('/') ? redirect : '/')
  } catch (err) {
    // 锁定：读取服务端返回的 lockedUntil 显示剩余等待时间
    if (err?.code === 'AUTH_ACCOUNT_LOCKED' && err?.data?.lockedUntil) {
      startCountdown(err.data.lockedUntil)
    }
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="auth-page">
    <el-card class="auth-card">
      <span class="auth-sticker">TAGLIB</span>
      <h2 class="title">账号<span class="hl">登录</span></h2>
      <el-form ref="formRef" :model="form" :rules="rules" label-position="top" @submit.prevent="onSubmit">
        <el-form-item label="账号" prop="username">
          <el-input v-model.trim="form.username" placeholder="4~32 位字母、数字或下划线" :disabled="lockedRemain > 0" />
        </el-form-item>
        <el-form-item label="密码" prop="password">
          <el-input v-model="form.password" type="password" show-password placeholder="请输入密码" :disabled="lockedRemain > 0" @keyup.enter="onSubmit" />
        </el-form-item>
        <el-alert v-if="lockedRemain > 0" type="warning" :closable="false" class="lock-tip"
          :title="`账号已临时锁定，请 ${lockedRemain} 秒后重试`" />
        <el-button type="primary" class="submit" :loading="loading" :disabled="lockedRemain > 0" @click="onSubmit">
          登录
        </el-button>
      </el-form>
      <div class="switch">
        还没有账号？<el-link underline="never" @click="router.push('/register')">立即注册</el-link>
      </div>
    </el-card>
  </div>
</template>

<style scoped>
.auth-page {
  display: flex;
  justify-content: center;
  align-items: flex-start;
  padding: 24px 0 24px;
}

.auth-card {
  position: relative;
  width: min(400px, 100%);
}

.auth-sticker {
  position: absolute;
  top: 16px;
  right: 24px;
  z-index: 1;
  padding: 4px 12px;
  background: var(--tag-pink);
  color: #fff;
  border: 2.5px solid var(--tag-ink);
  border-radius: 10px;
  font-size: 12px;
  font-weight: 800;
  letter-spacing: 0.5px;
  transform: rotate(4deg);
  box-shadow: 3px 3px 0 var(--tag-ink);
}

.title {
  margin: 24px 0 26px;
  text-align: center;
  font-size: 26px;
  font-weight: 800;
  letter-spacing: 1px;
}

.title .hl {
  display: inline-block;
  padding: 0 10px;
  background: var(--tag-yellow);
  border: 2.5px solid var(--tag-ink);
  border-radius: 8px;
}

.submit {
  width: 100%;
  height: 46px;
  font-size: 16px;
}

.lock-tip {
  margin-bottom: 18px;
}

.switch {
  margin-top: 20px;
  text-align: center;
  color: var(--tag-muted);
  font-size: 14px;
  font-weight: 600;
}
</style>
