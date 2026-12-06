<template>
  <div class="page-card">
    <div class="page-toolbar">
      <el-input
        v-model="filters.keyword"
        placeholder="搜索标签名称"
        clearable
        style="width: 220px"
        @keyup.enter="handleSearch"
        @clear="handleSearch"
      />
      <el-select v-model="filters.dimension" placeholder="全部分类" clearable style="width: 140px" @change="handleSearch">
        <el-option
          v-for="(label, value) in TAG_DIMENSIONS"
          :key="value"
          :label="label"
          :value="value"
        />
      </el-select>
      <el-select v-model="filters.status" placeholder="全部状态" clearable style="width: 130px" @change="handleSearch">
        <el-option
          v-for="(item, value) in TAG_STATUS"
          :key="value"
          :label="item.label"
          :value="value"
        />
      </el-select>
      <el-button type="primary" @click="handleSearch">查询</el-button>
      <el-button @click="handleReset">重置</el-button>
      <div class="toolbar-spacer" />
      <el-button type="primary" plain @click="openCreate">新增公共标签</el-button>
    </div>

    <el-alert
      type="info"
      :closable="false"
      show-icon
      class="tag-hint"
      title="公共标签对所有用户可用；禁用后不再出现在检索候选里，但已绑定关系保留。"
    />

    <el-table v-loading="loading" :data="rows" border stripe>
      <el-table-column prop="tagId" label="ID" width="80" />
      <el-table-column prop="tagName" label="标签名称" min-width="180" show-overflow-tooltip />
      <el-table-column label="分类" width="120">
        <template #default="{ row }">{{ TAG_DIMENSIONS[row.dimension] || row.dimension }}</template>
      </el-table-column>
      <el-table-column label="状态" width="100">
        <template #default="{ row }">
          <el-tag size="small" :type="TAG_STATUS[row.status]?.type || 'info'">
            {{ TAG_STATUS[row.status]?.label || row.status }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="绑定资源" width="100" align="center">
        <template #default="{ row }">{{ formatNumber(row.bindCount) }}</template>
      </el-table-column>
      <el-table-column label="更新时间" width="150">
        <template #default="{ row }">{{ formatDateTime(row.updatedAt) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="170" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" :disabled="row.status === 'MERGED'" @click="openEdit(row)">
            编辑
          </el-button>
          <el-button
            v-if="row.status === 'DISABLED'"
            link
            type="success"
            @click="toggleStatus(row, true)"
          >
            启用
          </el-button>
          <el-button
            v-else
            link
            type="danger"
            :disabled="row.status === 'MERGED'"
            @click="toggleStatus(row, false)"
          >
            禁用
          </el-button>
        </template>
      </el-table-column>
      <template #empty>
        <EmptyState description="还没有公共标签，先新增一个吧" />
      </template>
    </el-table>

    <PaginationBar
      :total="total"
      :page="page"
      :page-size="pageSize"
      @change="handlePageChange"
    />

    <el-dialog
      v-model="formVisible"
      :title="editing ? '修改公共标签' : '新增公共标签'"
      width="460px"
      @closed="resetForm"
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-position="top">
        <el-form-item label="标签名称" prop="tagName">
          <el-input
            v-model="form.tagName"
            maxlength="50"
            show-word-limit
            placeholder="例如：数据结构"
          />
        </el-form-item>
        <el-form-item label="标签分类" prop="dimension">
          <el-select v-model="form.dimension" placeholder="请选择分类" style="width: 100%">
            <el-option
              v-for="(label, value) in TAG_DIMENSIONS"
              :key="value"
              :label="label"
              :value="value"
            />
          </el-select>
        </el-form-item>
      </el-form>
      <p class="form-tip">同一分类下不允许同名公共标签；名称会自动去除首尾空格并合并连续空格。</p>
      <template #footer>
        <el-button @click="formVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitForm">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { createTag, disableTag, enableTag, listTags, updateTag } from '@/api/admin'
import { formatDateTime } from '@/utils/format'
import { TAG_DIMENSIONS, TAG_STATUS, formatNumber } from '@/utils/admin'
import EmptyState from '@/components/EmptyState.vue'
import PaginationBar from '@/components/PaginationBar.vue'

const loading = ref(false)
const rows = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(20)

const filters = reactive({
  keyword: '',
  dimension: '',
  status: '',
})

const formVisible = ref(false)
const formRef = ref(null)
const saving = ref(false)
const editing = ref(null)
const form = reactive({ tagName: '', dimension: 'COURSE' })

const rules = {
  tagName: [
    { required: true, message: '请输入标签名称', trigger: 'blur' },
    { max: 50, message: '标签名称不能超过 50 个字符', trigger: 'blur' },
  ],
  dimension: [{ required: true, message: '请选择标签分类', trigger: 'change' }],
}

async function load() {
  loading.value = true
  try {
    const params = { page: page.value, page_size: pageSize.value }
    if (filters.keyword.trim()) {
      params.keyword = filters.keyword.trim()
    }
    if (filters.dimension) {
      params.dimension = filters.dimension
    }
    if (filters.status) {
      params.status = filters.status
    }
    const data = await listTags(params)
    rows.value = data.list || []
    total.value = Number(data.total) || 0
  } catch (error) {
    rows.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

function handleSearch() {
  page.value = 1
  load()
}

function handleReset() {
  filters.keyword = ''
  filters.dimension = ''
  filters.status = ''
  page.value = 1
  load()
}

function handlePageChange({ page: nextPage, pageSize: nextPageSize }) {
  page.value = nextPage
  pageSize.value = nextPageSize
  load()
}

function resetForm() {
  editing.value = null
  form.tagName = ''
  form.dimension = 'COURSE'
  formRef.value?.clearValidate()
}

function openCreate() {
  resetForm()
  formVisible.value = true
}

function openEdit(row) {
  editing.value = row
  form.tagName = row.tagName
  form.dimension = row.dimension
  formVisible.value = true
}

async function submitForm() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) {
    return
  }
  saving.value = true
  try {
    const payload = { tagName: form.tagName.trim(), dimension: form.dimension }
    if (editing.value) {
      const data = await updateTag(editing.value.tagId, payload)
      ElMessage.success(data?.changed === false ? '标签内容未变化' : '标签已更新')
    } else {
      await createTag(payload)
      ElMessage.success('公共标签已创建')
    }
    formVisible.value = false
    await load()
  } catch (error) {
    // 重复名称等业务错误已由 http 拦截器提示
  } finally {
    saving.value = false
  }
}

async function toggleStatus(row, enable) {
  const actionText = enable ? '启用' : '禁用'
  const extra = !enable && row.bindCount
    ? `\n该标签当前绑定 ${row.bindCount} 个资源，禁用后这些资源仍保留标签，但标签不再出现在候选列表中。`
    : ''
  try {
    await ElMessageBox.confirm(`确定${actionText}标签「${row.tagName}」吗？${extra}`, `${actionText}标签`, {
      type: enable ? 'info' : 'warning',
      confirmButtonText: `确认${actionText}`,
      cancelButtonText: '取消',
    })
  } catch (error) {
    return
  }
  try {
    const data = enable ? await enableTag(row.tagId) : await disableTag(row.tagId)
    if (data?.changed === false) {
      ElMessage.info(`标签已经是${enable ? '启用' : '禁用'}状态`)
    } else {
      ElMessage.success(`标签已${actionText}`)
    }
    await load()
  } catch (error) {
    // 已由拦截器提示
  }
}

onMounted(load)
</script>

<style scoped>
.tag-hint {
  margin-bottom: 16px;
}

.form-tip {
  margin: 0;
  color: #909399;
  font-size: 12px;
  line-height: 1.6;
}
</style>