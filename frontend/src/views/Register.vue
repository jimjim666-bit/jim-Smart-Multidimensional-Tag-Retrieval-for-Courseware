<script setup>
import { reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { register } from '@/api/auth'

const router = useRouter()
const formRef = ref()
const loading = ref(false)

const form = reactive({
  username: '',
  password: '',
  confirmPassword: '',
  nickname: ''
})

const validateConfirm = (rule, value, callback) => {
  if (value !== form.password) {
    callback(new Error('两次输入的密码不一致'))
  } else {
    callback()
  }
}

const rules = {
  username: [
    { required: true, message: '请输入账号', trigger: 'blur' },
    { pattern: /^[a-zA-Z0-9_]{4,32}$/, message: '4~32 位字母、数字或下划线', trigger: 'blur' }
  ],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    { min: 8, max: 64, message: '密码需为 8~64 个字符', trigger: 'blur' }
  ],
  confirmPassword: [
    { required: true, message: '请再次输入密码', trigger: 'blur' },
    { validator: validateConfirm, trigger: 'blur' }
  ],
  nickname: [
    { required: true, message: '请输入昵称', trigger: 'blur' },
    { min: 2, max: 30, message: '昵称需为 2~30 个字符', trigger: 'blur' }
  ]
}

// 密码变更后，若已填确认密码，重新校验一致性，避免旧的「两次不一致」提示残留
watch(() => form.password, () => {
  if (form.confirmPassword) formRef.value?.validateField('confirmPassword')
})

async function onSubmit() {
  if (loading.value) return
  try {
    await formRef.value.validate()
  } catch {
    return
  }
  loading.value = true
  try {
    await register({
      username: form.username.trim(),
      password: form.password,
      nickname: form.nickname.trim()
    })
    ElMessage.success('注册成功，请登录')
    router.push('/login')
  } catch {
    // 错误提示已由拦截器统一弹出
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="auth-page">
    <el-card class="auth-card">
      <span class="auth-sticker">TAGLIB</span>
      <h2 class="title">创建<span class="hl">账号</span></h2>
      <el-form ref="formRef" :model="form" :rules="rules" label-position="top" @submit.prevent="onSubmit">
        <el-form-item label="账号" prop="username">
          <el-input v-model.trim="form.username" placeholder="4~32 位字母、数字或下划线" />
        </el-form-item>
        <el-form-item label="密码" prop="password">
          <el-input v-model="form.password" type="password" show-password placeholder="8~64 个字符" />
        </el-form-item>
        <el-form-item label="确认密码" prop="confirmPassword">
          <el-input v-model="form.confirmPassword" type="password" show-password placeholder="再次输入密码" />
        </el-form-item>
        <el-form-item label="昵称" prop="nickname">
          <el-input v-model.trim="form.nickname" placeholder="2~30 个字符" />
        </el-form-item>
        <el-button type="primary" class="submit" :loading="loading" @click="onSubmit">注册</el-button>
      </el-form>
      <div class="switch">
        已有账号？<el-link underline="never" @click="router.push('/login')">返回登录</el-link>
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

.switch {
  margin-top: 20px;
  text-align: center;
  color: var(--tag-muted);
  font-size: 14px;
  font-weight: 600;
}
</style>
