<script setup>
import { ref } from 'vue'
import { ElMessage } from 'element-plus'
import { createTag, DIMENSION_LABELS } from '@/api/tag'

defineProps({ disabled: Boolean })
const emit = defineEmits(['created'])
const expanded = ref(false)
const name = ref('')
const dimension = ref('COURSE')
const scope = ref('PRIVATE')
const submitting = defineModel('submitting', { type: Boolean, default: false })

async function submit() {
  const tagName = name.value.normalize('NFKC').replace(/\s+/gu, ' ').trim()
  if (!tagName || [...tagName].length > 50) {
    ElMessage.warning('请输入 1～50 个字符的标签名称')
    return
  }
  const tag = { tagName, dimension: dimension.value, scope: scope.value }
  submitting.value = true
  try {
    const { tagId } = await createTag(tag)
    emit('created', { ...tag, tagId })
    name.value = ''
    scope.value = 'PRIVATE'
    expanded.value = false
  } catch {
    // request.js 展示服务端错误，保留输入供用户修改。
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <div class="create-tag">
    <el-button :aria-expanded="expanded" :disabled="disabled || submitting" @click="expanded = !expanded">
      {{ expanded ? '收起创建表单' : '创建标签' }}
    </el-button>
    <form v-if="expanded" @submit.prevent="submit">
      <fieldset :disabled="disabled || submitting">
        <label>标签名称<input v-model="name" required placeholder="例如：线性代数"></label>
        <label>维度<select v-model="dimension">
          <option v-for="(label, value) in DIMENSION_LABELS" :key="value" :value="value">{{ label }}</option>
        </select></label>
        <label>可见范围<select v-model="scope">
          <option value="PRIVATE">私有（仅自己）</option>
          <option value="PUBLIC">公共（所有用户可见）</option>
        </select></label>
        <el-button native-type="submit" type="primary" :loading="submitting">确认创建</el-button>
      </fieldset>
    </form>
  </div>
</template>

<style scoped>
.create-tag { margin-top: 16px; }
fieldset { display: flex; flex-wrap: wrap; align-items: end; gap: 12px; border: 0; padding: 14px 0 0; margin: 0; min-width: 0; }
label { display: grid; gap: 4px; max-width: 100%; font-weight: 600; }
input, select { padding: 6px 10px; font: inherit; min-width: 0; color: var(--tag-ink); background: var(--tag-bg); border: 1px solid var(--tag-ink); border-radius: 8px; }
</style>
