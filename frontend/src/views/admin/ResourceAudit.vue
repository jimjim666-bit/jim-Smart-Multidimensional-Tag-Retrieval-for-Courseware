<template>
  <div class="page-card">
    <div class="page-toolbar">
      <el-input
        v-model="filters.keyword"
        placeholder="搜索标题 / 描述 / 上传者"
        clearable
        style="width: 240px"
        @keyup.enter="handleSearch"
        @clear="handleSearch"
      />
      <el-select v-model="filters.status" placeholder="全部状态" clearable style="width: 130px" @change="handleSearch">
        <el-option
          v-for="item in statusOptions"
          :key="item.value"
          :label="item.label"
          :value="item.value"
        />
      </el-select>
      <el-select v-model="filters.visibility" placeholder="全部可见性" clearable style="width: 130px" @change="handleSearch">
        <el-option v-for="(label, value) in VISIBILITY_LABELS" :key="value" :label="label" :value="value" />
      </el-select>
      <el-select v-model="filters.materialType" placeholder="全部类型" clearable style="width: 120px" @change="handleSearch">
        <el-option
          v-for="(label, value) in MATERIAL_TYPE_LABELS"
          :key="value"
          :label="label"
          :value="value"
        />
      </el-select>
      <el-button type="primary" @click="handleSearch">查询</el-button>
      <el-button @click="handleReset">重置</el-button>
      <div class="toolbar-spacer" />
      <span class="toolbar-meta">共 {{ total }} 条资源</span>
    </div>

    <el-table v-loading="loading" :data="rows" border stripe>
      <el-table-column prop="resourceId" label="ID" width="80" />
      <el-table-column prop="title" label="标题" min-width="200" show-overflow-tooltip />
      <el-table-column label="类型" width="90">
        <template #default="{ row }">
          {{ MATERIAL_TYPE_LABELS[row.materialType] || row.materialType || '-' }}
        </template>
      </el-table-column>
      <el-table-column label="可见性" width="90">
        <template #default="{ row }">
          <el-tag size="small" :type="row.visibility === 'PUBLIC' ? 'success' : 'info'" effect="plain">
            {{ VISIBILITY_LABELS[row.visibility] || row.visibility }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="100">
        <template #default="{ row }">
          <el-tag size="small" :type="statusType(row.status)">
            {{ statusLabel(row.status) }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="上传者" width="140" show-overflow-tooltip>
        <template #default="{ row }">
          {{ row.ownerName || row.ownerUsername || `用户 ${row.ownerId}` }}
        </template>
      </el-table-column>
      <el-table-column label="下载 / 赞 / 踩" width="130" align="center">
        <template #default="{ row }">
          {{ formatNumber(row.downloadCount) }} / {{ formatNumber(row.likeCount) }} /
          {{ formatNumber(row.dislikeCount) }}
        </template>
      </el-table-column>
      <el-table-column label="创建时间" width="150">
        <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="150" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="openDetail(row)">详情</el-button>
          <el-button
            link
            type="danger"
            :disabled="row.status === 'BLOCKED'"
            @click="openBlock(row)"
          >
            下架
          </el-button>
        </template>
      </el-table-column>
      <template #empty>
        <EmptyState description="没有符合条件的资源" />
      </template>
    </el-table>

    <PaginationBar
      :total="total"
      :page="page"
      :page-size="pageSize"
      @change="handlePageChange"
    />

    <el-dialog v-model="detailVisible" title="资源详情" width="760px">
      <el-descriptions v-if="detail" :column="2" border>
        <el-descriptions-item label="资源 ID">{{ detail.resourceId }}</el-descriptions-item>
        <el-descriptions-item label="状态">{{ statusLabel(detail.status) }}</el-descriptions-item>
        <el-descriptions-item label="标题" :span="2">{{ detail.title }}</el-descriptions-item>
        <el-descriptions-item label="类型">
          {{ MATERIAL_TYPE_LABELS[detail.materialType] || detail.materialType }}
        </el-descriptions-item>
        <el-descriptions-item label="可见性">
          {{ VISIBILITY_LABELS[detail.visibility] || detail.visibility }}
        </el-descriptions-item>
        <el-descriptions-item label="上传者">
          {{ detail.ownerName || detail.ownerUsername || `用户 ${detail.ownerId}` }}
        </el-descriptions-item>
        <el-descriptions-item label="文件名">{{ detail.fileName || '-' }}</el-descriptions-item>
        <el-descriptions-item label="文件大小">{{ formatBytes(detail.fileSize) }}</el-descriptions-item>
        <el-descriptions-item label="下载 / 赞 / 踩">
          {{ formatNumber(detail.downloadCount) }} / {{ formatNumber(detail.likeCount) }} /
          {{ formatNumber(detail.dislikeCount) }}
        </el-descriptions-item>
        <el-descriptions-item label="创建时间">{{ formatDateTime(detail.createdAt) }}</el-descriptions-item>
        <el-descriptions-item label="更新时间">{{ formatDateTime(detail.updatedAt) }}</el-descriptions-item>
        <el-descriptions-item label="描述" :span="2">
          <span class="detail-desc">{{ detail.description || '（无描述）' }}</span>
        </el-descriptions-item>
      </el-descriptions>
      <template #footer>
        <el-button @click="detailVisible = false">关闭</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="blockVisible" title="下架违规资源" width="480px">
      <p class="block-tip">
        即将下架《{{ blockTarget?.title }}》。下架后资源状态变为 BLOCKED，用户端不再可见，操作会写入审计日志。
      </p>
      <el-form label-position="top">
        <el-form-item label="下架原因（必填，最多 200 字）" required>
          <el-input
            v-model="blockReason"
            type="textarea"
            :rows="3"
            maxlength="200"
            show-word-limit
            placeholder="例如：包含与课程无关的广告内容"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="blockVisible = false">取消</el-button>
        <el-button type="danger" :loading="blocking" @click="confirmBlock">确认下架</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { blockResource, listResources } from '@/api/admin'
import { formatDateTime } from '@/utils/format'
import {
  MATERIAL_TYPE_LABELS,
  RESOURCE_STATUS,
  VISIBILITY_LABELS,
  formatBytes,
  formatNumber,
} from '@/utils/admin'
import EmptyState from '@/components/EmptyState.vue'
import PaginationBar from '@/components/PaginationBar.vue'

const loading = ref(false)
const rows = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(20)

const filters = reactive({
  keyword: '',
  status: '',
  visibility: '',
  materialType: '',
})

// 后端列表只返回未逻辑删除的资源，DELETED 不在筛选项里，避免选了永远是空列表
const statusOptions = computed(() =>
  Object.entries(RESOURCE_STATUS)
    .filter(([value]) => value !== 'DELETED')
    .map(([value, item]) => ({ value, label: item.label })),
)

const detailVisible = ref(false)
const detail = ref(null)
const blockVisible = ref(false)
const blockTarget = ref(null)
const blockReason = ref('')
const blocking = ref(false)

function statusLabel(status) {
  return RESOURCE_STATUS[status]?.label || status || '-'
}

function statusType(status) {
  return RESOURCE_STATUS[status]?.type || 'info'
}

async function load() {
  loading.value = true
  try {
    const params = { page: page.value, page_size: pageSize.value }
    if (filters.keyword.trim()) {
      params.keyword = filters.keyword.trim()
    }
    if (filters.status) {
      params.status = filters.status
    }
    if (filters.visibility) {
      params.visibility = filters.visibility
    }
    if (filters.materialType) {
      params.material_type = filters.materialType
    }
    const data = await listResources(params)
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
  filters.status = ''
  filters.visibility = ''
  filters.materialType = ''
  page.value = 1
  load()
}

function handlePageChange({ page: nextPage, pageSize: nextPageSize }) {
  page.value = nextPage
  pageSize.value = nextPageSize
  load()
}

function openDetail(row) {
  detail.value = row
  detailVisible.value = true
}

function openBlock(row) {
  blockTarget.value = row
  blockReason.value = ''
  blockVisible.value = true
}

async function confirmBlock() {
  const reason = blockReason.value.trim()
  if (!reason) {
    ElMessage.warning('请填写下架原因')
    return
  }
  blocking.value = true
  try {
    const data = await blockResource(blockTarget.value.resourceId, reason)
    if (data?.changed === false) {
      ElMessage.info('该资源已处于下架状态')
    } else {
      ElMessage.success('资源已下架')
    }
    blockVisible.value = false
    await load()
  } catch (error) {
    // 错误提示已由 http 拦截器统一处理
  } finally {
    blocking.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.block-tip {
  margin: 0 0 16px;
  color: #5b6472;
  line-height: 1.7;
  font-size: 13px;
}

.detail-desc {
  white-space: pre-wrap;
  line-height: 1.7;
}
</style>