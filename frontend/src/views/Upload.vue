<script setup>
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { uploadResource } from '@/api/resource'
import {
  formatDateTime,
  MATERIAL_TYPE_MAP,
  VISIBILITY_MAP,
  RESOURCE_STATUS_MAP
} from '@/utils/format'

const MAX_FILE_SIZE = 100 * 1024 * 1024
const ALLOWED_EXTENSIONS = [
  'pdf', 'doc', 'docx', 'ppt', 'pptx',
  'xls', 'xlsx', 'txt', 'zip', 'jpg', 'png', 'mp4'
]
const ACCEPT_ATTR = ALLOWED_EXTENSIONS.map((ext) => `.${ext}`).join(',')

const MATERIAL_TYPE_OPTIONS = Object.entries(MATERIAL_TYPE_MAP).map(([value, label]) => ({
  value,
  label
}))

const VISIBILITY_OPTIONS = [
  { value: 'PRIVATE', label: '私有（仅自己可见）' },
  { value: 'PUBLIC', label: '公开（全站检索可见）' }
]

const router = useRouter()
const formRef = ref()
const uploadRef = ref()

const selectedFile = ref(null)
const uploading = ref(false)
const uploadPercent = ref(0)
const uploadedResult = ref(null)

const form = reactive({
  title: '',
  materialType: 'COURSEWARE',
  visibility: 'PRIVATE',
  description: ''
})

const rules = {
  title: [
    { required: true, message: '请输入资源标题', trigger: 'blur' },
    {
      validator: (_rule, value, callback) => {
        const trimmed = (value || '').trim()
        if (!trimmed) {
          callback(new Error('请输入资源标题'))
        } else if (trimmed.length > 120) {
          callback(new Error('标题不能超过 120 个字符'))
        } else {
          callback()
        }
      },
      trigger: 'blur'
    }
  ],
  materialType: [{ required: true, message: '请选择资料类型', trigger: 'change' }],
  visibility: [{ required: true, message: '请选择可见性', trigger: 'change' }],
  description: [
    {
      validator: (_rule, value, callback) => {
        if ((value || '').trim().length > 2000) {
          callback(new Error('资源描述不能超过 2000 个字符'))
        } else {
          callback()
        }
      },
      trigger: 'blur'
    }
  ]
}

function getExtension(filename) {
  const idx = filename.lastIndexOf('.')
  if (idx <= 0 || idx === filename.length - 1) return ''
  return filename.slice(idx + 1).toLowerCase()
}

function stripExtension(filename) {
  const idx = filename.lastIndexOf('.')
  return idx > 0 ? filename.slice(0, idx) : filename
}

function formatSize(bytes) {
  if (bytes == null || Number.isNaN(Number(bytes))) return '-'
  const num = Number(bytes)
  if (num < 1024) return `${num} B`
  if (num < 1024 * 1024) return `${(num / 1024).toFixed(1)} KB`
  return `${(num / (1024 * 1024)).toFixed(2)} MB`
}

function handleFileChange(uploadFile) {
  const raw = uploadFile?.raw
  if (!raw) return

  const ext = getExtension(raw.name || '')
  if (!ALLOWED_EXTENSIONS.includes(ext)) {
    ElMessage.warning(`不支持的文件格式，仅支持：${ALLOWED_EXTENSIONS.join(', ')}`)
    clearSelectedFile()
    return
  }
  if (raw.size <= 0) {
    ElMessage.warning('上传文件不能为空')
    clearSelectedFile()
    return
  }
  if (raw.size > MAX_FILE_SIZE) {
    ElMessage.warning('文件大小不能超过 100MB')
    clearSelectedFile()
    return
  }

  selectedFile.value = raw
  if (!form.title.trim()) {
    form.title = stripExtension(raw.name).trim().slice(0, 120)
  }
}

function handleExceed() {
  ElMessage.warning('一次只能上传一个文件，请先移除当前文件')
}

function handleFileRemove() {
  selectedFile.value = null
}

function clearSelectedFile() {
  selectedFile.value = null
  uploadRef.value?.clearFiles()
}

async function handleSubmit() {
  if (!selectedFile.value) {
    ElMessage.warning('请先选择要上传的文件')
    return
  }
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return

  const formData = new FormData()
  formData.append('file', selectedFile.value)
  formData.append('title', form.title.trim())
  formData.append('description', (form.description || '').trim())
  formData.append('materialType', form.materialType)
  formData.append('visibility', form.visibility)

  uploading.value = true
  uploadPercent.value = 0
  try {
    const data = await uploadResource(formData, (event) => {
      if (event?.total) {
        uploadPercent.value = Math.min(99, Math.round((event.loaded * 100) / event.total))
      }
    })
    uploadPercent.value = 100
    uploadedResult.value = {
      ...data,
      resourceId: String(data.resourceId)
    }
    ElMessage.success('上传成功')
  } catch {
    // 统一错误提示由 request.js 拦截器处理
  } finally {
    uploading.value = false
  }
}

function resetUpload() {
  uploadedResult.value = null
  uploadPercent.value = 0
  form.title = ''
  form.description = ''
  form.materialType = 'COURSEWARE'
  form.visibility = 'PRIVATE'
  clearSelectedFile()
  formRef.value?.clearValidate()
}
</script>

<template>
  <div class="upload-page">
    <el-card class="upload-card">
      <template #header>
        <div class="card-head">
          <div>
            <h2 class="page-title">上传课件资源</h2>
            <p class="page-subtitle">
              支持 {{ ALLOWED_EXTENSIONS.join(' / ') }}，单文件不超过 100MB
            </p>
          </div>
          <el-button @click="router.push('/my')">查看我的资源</el-button>
        </div>
      </template>

      <div v-if="uploadedResult" class="result-panel">
        <el-result
          icon="success"
          title="资源上传成功"
          :sub-title="`资源编号：${String(uploadedResult.resourceId)}`"
        >
          <template #extra>
            <div class="result-actions">
              <el-button type="primary" @click="router.push('/my')">前往我的资源</el-button>
              <el-button @click="resetUpload">继续上传</el-button>
            </div>
          </template>
        </el-result>

        <el-descriptions :column="2" border class="result-desc">
          <el-descriptions-item label="标题">{{ uploadedResult.title }}</el-descriptions-item>
          <el-descriptions-item label="状态">
            <el-tag type="success">
              {{ RESOURCE_STATUS_MAP[uploadedResult.status] || uploadedResult.status }}
            </el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="资料类型">
            {{ MATERIAL_TYPE_MAP[uploadedResult.materialType] || uploadedResult.materialType }}
          </el-descriptions-item>
          <el-descriptions-item label="可见性">
            {{ VISIBILITY_MAP[uploadedResult.visibility] || uploadedResult.visibility }}
          </el-descriptions-item>
          <el-descriptions-item label="原始文件名">{{ uploadedResult.originalName }}</el-descriptions-item>
          <el-descriptions-item label="文件大小">{{ formatSize(uploadedResult.sizeBytes) }}</el-descriptions-item>
          <el-descriptions-item label="上传时间" :span="2">
            {{ formatDateTime(uploadedResult.createdAt) }}
          </el-descriptions-item>
        </el-descriptions>

        <!-- TODO(C): 上传成功后可在此接入 TagPicker.vue，传入 :resource-id="String(uploadedResult.resourceId)" -->
      </div>

      <el-form
        v-else
        ref="formRef"
        :model="form"
        :rules="rules"
        label-position="top"
        class="upload-form"
      >
        <el-form-item label="选择文件" required>
          <el-upload
            ref="uploadRef"
            class="drop-zone"
            drag
            action="#"
            :auto-upload="false"
            :limit="1"
            :accept="ACCEPT_ATTR"
            :disabled="uploading"
            :on-change="handleFileChange"
            :on-remove="handleFileRemove"
            :on-exceed="handleExceed"
          >
            <div class="drop-inner">
              <svg class="drop-svg" viewBox="0 0 48 48" width="44" height="44" aria-hidden="true">
                <path
                  d="M24 8v22m0-22-9 9m9-9 9 9M10 32v6a2 2 0 0 0 2 2h24a2 2 0 0 0 2-2v-6"
                  fill="none"
                  stroke="currentColor"
                  stroke-width="3"
                  stroke-linecap="round"
                  stroke-linejoin="round"
                />
              </svg>
              <div class="drop-text">
                将文件拖到此处，或 <span class="drop-link">点击选择文件</span>
              </div>
              <div class="drop-hint">
                {{ selectedFile ? `已选：${selectedFile.name}（${formatSize(selectedFile.size)}）` : '单文件上限 100MB，服务端会校验真实文件头' }}
              </div>
            </div>
          </el-upload>
        </el-form-item>

        <el-form-item label="资源标题" prop="title">
          <el-input
            v-model="form.title"
            maxlength="120"
            show-word-limit
            placeholder="例如：2024 操作系统期末试卷（含参考答案）"
            :disabled="uploading"
          />
        </el-form-item>

        <div class="two-col">
          <el-form-item label="资料类型" prop="materialType">
            <el-select v-model="form.materialType" style="width: 100%" :disabled="uploading">
              <el-option
                v-for="item in MATERIAL_TYPE_OPTIONS"
                :key="item.value"
                :label="item.label"
                :value="item.value"
              />
            </el-select>
          </el-form-item>

          <el-form-item label="可见性" prop="visibility">
            <el-radio-group v-model="form.visibility" :disabled="uploading">
              <el-radio
                v-for="item in VISIBILITY_OPTIONS"
                :key="item.value"
                :value="item.value"
              >
                {{ item.label }}
              </el-radio>
            </el-radio-group>
          </el-form-item>
        </div>

        <el-form-item label="资源描述" prop="description">
          <el-input
            v-model="form.description"
            type="textarea"
            :rows="4"
            maxlength="2000"
            show-word-limit
            placeholder="补充适用课程、年份、章节范围或使用说明（选填）"
            :disabled="uploading"
          />
        </el-form-item>

        <el-progress
          v-if="uploading"
          :percentage="uploadPercent"
          :stroke-width="14"
          class="upload-progress"
        />

        <div class="submit-row">
          <el-button type="primary" size="large" :loading="uploading" @click="handleSubmit">
            {{ uploading ? '正在上传校验...' : '确认上传' }}
          </el-button>
          <el-button size="large" :disabled="uploading" @click="resetUpload">重置</el-button>
        </div>
      </el-form>
    </el-card>
  </div>
</template>

<style scoped>
.upload-page {
  max-width: 820px;
  margin: 0 auto;
}

.card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.page-title {
  margin: 0;
  font-size: 20px;
  font-weight: 800;
}

.page-subtitle {
  margin: 6px 0 0;
  font-size: 13px;
  color: var(--tag-muted);
}

.drop-zone {
  width: 100%;
}

.drop-inner {
  padding: 16px 12px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
}

.drop-svg {
  color: var(--tag-blue);
}

.drop-text {
  font-size: 15px;
  font-weight: 700;
}

.drop-link {
  color: var(--tag-blue);
  text-decoration: underline;
}

.drop-hint {
  font-size: 12px;
  color: var(--tag-muted);
}

.two-col {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 16px;
}

.upload-progress {
  margin-bottom: 18px;
}

.submit-row {
  display: flex;
  gap: 12px;
  margin-top: 8px;
}

.result-actions {
  display: flex;
  gap: 12px;
  justify-content: center;
}

.result-desc {
  margin-top: 16px;
}

@media (max-width: 720px) {
  .two-col {
    grid-template-columns: 1fr;
  }
}
</style>
