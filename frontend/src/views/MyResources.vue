<script setup>
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { fetchMyResources } from '@/api/profile'
import { listResourceTags, listVisibleTags, replaceResourceTags } from '@/api/tag'
import TagPicker from '@/components/TagPicker.vue'
import {
  deleteResource,
  updateResource,
  updateResourceVisibility
} from '@/api/resource'
import {
  formatDateTime,
  MATERIAL_TYPE_MAP,
  VISIBILITY_MAP,
  RESOURCE_STATUS_MAP
} from '@/utils/format'

const MATERIAL_TYPE_OPTIONS = Object.entries(MATERIAL_TYPE_MAP).map(([value, label]) => ({
  value,
  label
}))

const VISIBILITY_OPTIONS = [
  { value: 'PRIVATE', label: '私有' },
  { value: 'PUBLIC', label: '公开' }
]

const router = useRouter()

const loading = ref(false)
const resources = ref({ list: [], total: 0, page: 1, pageSize: 20 })
const visibilityLoading = reactive({})

const editVisible = ref(false)
const editSubmitting = ref(false)
const editFormRef = ref()
const tagEditor = ref(null)
const editForm = reactive({
  resourceId: '',
  title: '',
  materialType: 'COURSEWARE',
  visibility: 'PRIVATE',
  description: ''
})

const editRules = {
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

const isActive = (row) => row?.status === 'ACTIVE'

function statusTagType(status) {
  if (status === 'ACTIVE') return 'success'
  if (status === 'BLOCKED' || status === 'FAILED') return 'danger'
  return 'info'
}

async function loadList(page = resources.value.page) {
  loading.value = true
  try {
    const data = await fetchMyResources({
      page,
      page_size: resources.value.pageSize
    })
    resources.value = {
      list: (data?.list || []).map((item) => ({
        ...item,
        resourceId: String(item.resourceId)
      })),
      total: data?.total ?? 0,
      page: data?.page ?? page,
      pageSize: data?.pageSize ?? resources.value.pageSize
    }
  } catch {
    resources.value = {
      list: [],
      total: 0,
      page: 1,
      pageSize: resources.value.pageSize
    }
  } finally {
    loading.value = false
  }
}

function handlePageChange(nextPage) {
  loadList(nextPage)
}

function handleSizeChange(nextSize) {
  resources.value.pageSize = nextSize
  loadList(1)
}

function goDetail(row) {
  router.push(`/resource/${String(row.resourceId)}`)
}

function openEdit(row) {
  if (!isActive(row)) return
  editForm.resourceId = String(row.resourceId)
  editForm.title = row.title || ''
  editForm.description = row.description || ''
  editForm.materialType = row.materialType || 'COURSEWARE'
  editForm.visibility = row.visibility === 'PUBLIC' ? 'PUBLIC' : 'PRIVATE'
  editVisible.value = true
  editFormRef.value?.clearValidate()
  loadEditTags()
}

async function loadEditTags() {
  const state = reactive({
    resourceId: editForm.resourceId,
    status: 'loading',
    options: [],
    unavailable: [],
    selected: []
  })
  tagEditor.value = state
  try {
    const [options, bound] = await Promise.all([
      listVisibleTags(),
      listResourceTags(state.resourceId)
    ])
    const availableIds = new Set(options.map(tag => tag.tagId))
    state.options = options
    state.selected = bound.map(tag => tag.tagId)
    state.unavailable = bound.filter(tag => !availableIds.has(tag.tagId))
    state.status = 'ready'
  } catch {
    state.status = 'load-error'
  }
}

async function saveEditTags() {
  const state = tagEditor.value
  state.status = 'saving'
  try {
    await replaceResourceTags(state.resourceId, state.selected)
    state.unavailable = state.unavailable.filter(tag => state.selected.includes(tag.tagId))
    state.status = 'saved'
  } catch {
    state.status = 'save-error'
  }
}

async function submitEdit() {
  const valid = await editFormRef.value?.validate().catch(() => false)
  if (!valid) return

  editSubmitting.value = true
  try {
    await updateResource(String(editForm.resourceId), {
      title: editForm.title.trim(),
      description: (editForm.description || '').trim(),
      materialType: editForm.materialType,
      visibility: editForm.visibility
    })
    const state = tagEditor.value
    if (state && state.status !== 'loading' && state.status !== 'load-error') {
      await replaceResourceTags(state.resourceId, state.selected)
    }
    ElMessage.success('资源信息与标签已更新')
    editVisible.value = false
    await loadList(resources.value.page)
  } catch {
    // 统一错误提示由 request.js 拦截器处理
  } finally {
    editSubmitting.value = false
  }
}

async function handleVisibilityToggle(row, checked) {
  if (!isActive(row)) return
  const key = String(row.resourceId)
  const nextVisibility = checked ? 'PUBLIC' : 'PRIVATE'
  if (row.visibility === nextVisibility) return

  visibilityLoading[key] = true
  try {
    await updateResourceVisibility(key, nextVisibility)
    row.visibility = nextVisibility
    ElMessage.success(`已切换为${VISIBILITY_MAP[nextVisibility] || nextVisibility}`)
  } catch {
    // 失败时不改动 row.visibility，错误由 request.js 统一提示
  } finally {
    visibilityLoading[key] = false
  }
}

async function handleDelete(row) {
  const key = String(row.resourceId)
  try {
    await ElMessageBox.confirm(
      `确定删除资源「${row.title || key}」吗？删除后将不再展示。`,
      '确认删除',
      {
        type: 'warning',
        confirmButtonText: '确认删除',
        cancelButtonText: '取消'
      }
    )
  } catch {
    return
  }

  try {
    // 删除接口返回 data 为 null，不读取返回对象属性
    await deleteResource(key)
    ElMessage.success('已删除')
    const nextPage =
      resources.value.list.length <= 1 && resources.value.page > 1
        ? resources.value.page - 1
        : resources.value.page
    await loadList(nextPage)
  } catch {
    // 统一错误提示由 request.js 拦截器处理
  }
}

onMounted(() => loadList(1))
</script>

<template>
  <div class="my-resources-page">
    <el-card>
      <template #header>
        <div class="card-head">
          <div>
            <h2 class="page-title">我的资源管理</h2>
            <p class="page-subtitle">管理自己上传的课件资料，支持编辑元数据、切换公开/私有与删除</p>
          </div>
          <div class="head-actions">
            <el-button :loading="loading" @click="loadList(resources.page)">刷新</el-button>
            <el-button type="primary" @click="router.push('/upload')">上传资源</el-button>
          </div>
        </div>
      </template>

      <div class="table-scroll">
        <el-table v-loading="loading" :data="resources.list" stripe empty-text="还没有上传任何资源">
          <el-table-column label="标题" min-width="220" show-overflow-tooltip>
            <template #default="{ row }">
              <el-link type="primary" :underline="false" class="title-link" @click="goDetail(row)">
                {{ row.title }}
              </el-link>
            </template>
          </el-table-column>

          <el-table-column label="类型" width="90">
            <template #default="{ row }">
              {{ MATERIAL_TYPE_MAP[row.materialType] || row.materialType }}
            </template>
          </el-table-column>

          <el-table-column label="状态" width="100">
            <template #default="{ row }">
              <el-tag :type="statusTagType(row.status)">
                {{ RESOURCE_STATUS_MAP[row.status] || row.status }}
              </el-tag>
            </template>
          </el-table-column>

          <el-table-column label="公开 / 私有" width="150">
            <template #default="{ row }">
              <div
                class="vis-cell"
                :title="isActive(row) ? '点击切换公开或私有' : '仅已发布状态资源可切换可见性'"
              >
                <el-switch
                  :model-value="row.visibility === 'PUBLIC'"
                  :loading="Boolean(visibilityLoading[String(row.resourceId)])"
                  :disabled="!isActive(row)"
                  @change="(val) => handleVisibilityToggle(row, val)"
                />
                <span class="vis-label">{{ VISIBILITY_MAP[row.visibility] || row.visibility }}</span>
              </div>
            </template>
          </el-table-column>

          <el-table-column prop="downloadCount" label="下载" width="75" />
          <el-table-column prop="likeCount" label="点赞" width="75" />

          <el-table-column label="上传时间" width="160">
            <template #default="{ row }">
              {{ formatDateTime(row.createdAt) }}
            </template>
          </el-table-column>

          <el-table-column label="操作" width="160" fixed="right">
            <template #default="{ row }">
              <div class="row-actions">
                <el-button
                  size="small"
                  :disabled="!isActive(row)"
                  :title="isActive(row) ? '编辑元数据' : '仅已发布状态资源可编辑'"
                  @click="openEdit(row)"
                >
                  编辑
                </el-button>
                <el-button size="small" type="danger" @click="handleDelete(row)">
                  删除
                </el-button>
              </div>
            </template>
          </el-table-column>
        </el-table>
      </div>

      <el-pagination
        class="pager"
        layout="total, sizes, prev, pager, next"
        :total="resources.total"
        :page-size="resources.pageSize"
        :page-sizes="[10, 20, 50]"
        :current-page="resources.page"
        @current-change="handlePageChange"
        @size-change="handleSizeChange"
      />
    </el-card>

    <el-dialog v-model="editVisible" title="编辑资源元数据" width="540px" destroy-on-close>
      <el-form ref="editFormRef" :model="editForm" :rules="editRules" label-position="top">
        <el-form-item label="资源标题" prop="title">
          <el-input v-model="editForm.title" maxlength="120" show-word-limit />
        </el-form-item>

        <el-form-item label="资料类型" prop="materialType">
          <el-select v-model="editForm.materialType" style="width: 100%">
            <el-option
              v-for="item in MATERIAL_TYPE_OPTIONS"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </el-form-item>

        <el-form-item label="可见性" prop="visibility">
          <el-radio-group v-model="editForm.visibility">
            <el-radio
              v-for="item in VISIBILITY_OPTIONS"
              :key="item.value"
              :value="item.value"
            >
              {{ item.label }}
            </el-radio>
          </el-radio-group>
        </el-form-item>

        <el-form-item label="资源描述" prop="description">
          <el-input
            v-model="editForm.description"
            type="textarea"
            :rows="4"
            maxlength="2000"
            show-word-limit
          />
        </el-form-item>
      </el-form>

      <section v-if="tagEditor" aria-label="管理资源标签">
        <p v-if="tagEditor.status === 'loading'" role="status">正在读取当前标签…</p>
        <div v-else-if="tagEditor.status === 'load-error'" role="alert">
          读取当前标签失败。<el-button link @click="loadEditTags">重新读取</el-button>
        </div>
        <template v-else>
          <TagPicker
            v-model="tagEditor.selected"
            :tags="tagEditor.options"
            :unavailable-tags="tagEditor.unavailable"
            :disabled="tagEditor.status === 'saving' || editSubmitting"
            @update:model-value="tagEditor.status = 'ready'"
          />
          <p v-if="tagEditor.status === 'saved'" role="status">标签已保存。</p>
          <p v-if="tagEditor.status === 'save-error'" role="alert">标签保存失败，当前选择已保留，可以重试。</p>
          <el-button :disabled="editSubmitting" :loading="tagEditor.status === 'saving'" @click="saveEditTags">
            保存标签
          </el-button>
        </template>
      </section>

      <template #footer>
        <el-button :disabled="editSubmitting" @click="editVisible = false">取消</el-button>
        <el-button type="primary" :loading="editSubmitting" :disabled="tagEditor?.status === 'saving'" @click="submitEdit">
          保存
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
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

.head-actions {
  display: flex;
  gap: 10px;
  align-items: center;
}

.title-link {
  font-weight: 700;
  text-decoration: underline;
  text-underline-offset: 3px;
}

.vis-cell {
  display: flex;
  align-items: center;
  gap: 8px;
}

.vis-label {
  font-size: 13px;
  font-weight: 600;
}

.row-actions {
  display: flex;
  gap: 8px;
}

.pager {
  margin-top: 20px;
  justify-content: flex-end;
}
</style>
