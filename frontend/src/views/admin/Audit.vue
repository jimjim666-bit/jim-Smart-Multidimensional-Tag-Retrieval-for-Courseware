<template>
  <div class="page-card">
    <div class="page-toolbar">
      <el-input
        v-model="filters.actorId"
        placeholder="操作者 ID"
        clearable
        style="width: 120px"
        @keyup.enter="handleSearch"
      />
      <el-select v-model="filters.action" placeholder="全部操作类型" clearable style="width: 160px" @change="handleSearch">
        <el-option
          v-for="(label, value) in AUDIT_ACTIONS"
          :key="value"
          :label="label"
          :value="value"
        />
      </el-select>
      <el-select
        v-model="filters.targetType"
        placeholder="全部对象类型"
        clearable
        filterable
        allow-create
        default-first-option
        style="width: 150px"
        @change="handleSearch"
      >
        <el-option label="资源" value="RESOURCE" />
        <el-option label="标签" value="TAG" />
        <el-option label="用户" value="USER" />
        <el-option label="文件" value="FILE" />
        <el-option label="任务" value="TASK" />
        <el-option label="系统" value="SYSTEM" />
      </el-select>
      <el-input
        v-model="filters.targetId"
        placeholder="对象 ID"
        clearable
        style="width: 110px"
        @keyup.enter="handleSearch"
      />
      <el-date-picker
        v-model="filters.dateRange"
        type="daterange"
        value-format="YYYY-MM-DD"
        range-separator="至"
        start-placeholder="开始日期"
        end-placeholder="结束日期"
        style="width: 260px"
        @change="handleSearch"
      />
      <el-button type="primary" @click="handleSearch">查询</el-button>
      <el-button @click="handleReset">重置</el-button>
      <div class="toolbar-spacer" />
      <span class="toolbar-meta">共 {{ total }} 条</span>
    </div>

    <el-alert
      type="info"
      :closable="false"
      show-icon
      class="audit-hint"
      title="审计日志只追加、不可修改；记录操作者、动作、对象与结果，但不保存密码与会话令牌。"
    />

    <el-table v-loading="loading" :data="rows" border stripe row-key="auditId">
      <el-table-column type="expand">
        <template #default="{ row }">
          <div class="audit-detail">
            <div class="audit-detail__meta">
              <span>日志 ID：{{ row.auditId }}</span>
              <span>对象：{{ row.targetType || '-' }} #{{ row.targetId ?? '-' }}</span>
            </div>
            <pre class="audit-detail__json">{{ prettyDetail(row.detail) }}</pre>
          </div>
        </template>
      </el-table-column>
      <el-table-column label="时间" width="160">
        <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
      </el-table-column>
      <el-table-column label="操作者" width="150">
        <template #default="{ row }">
          {{ row.actorId ? `用户 ${row.actorId}` : '系统' }}
        </template>
      </el-table-column>
      <el-table-column label="操作类型" width="150">
        <template #default="{ row }">
          {{ AUDIT_ACTIONS[row.action] || row.action }}
        </template>
      </el-table-column>
      <el-table-column prop="action" label="操作码" width="180" show-overflow-tooltip />
      <el-table-column label="对象" width="130">
        <template #default="{ row }">
          {{ row.targetType || '-' }}{{ row.targetId != null ? ` #${row.targetId}` : '' }}
        </template>
      </el-table-column>
      <el-table-column label="结果" width="90">
        <template #default="{ row }">
          <el-tag size="small" :type="AUDIT_RESULTS[row.result]?.type || 'info'">
            {{ AUDIT_RESULTS[row.result]?.label || row.result || '-' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="详情摘要" min-width="220" show-overflow-tooltip>
        <template #default="{ row }">{{ summary(row.detail) }}</template>
      </el-table-column>
      <template #empty>
        <EmptyState description="没有匹配的审计记录，试试放宽时间范围" />
      </template>
    </el-table>

    <PaginationBar
      :total="total"
      :page="page"
      :page-size="pageSize"
      @change="handlePageChange"
    />
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { listAuditLogs } from '@/api/admin'
import { formatDateTime } from '@/utils/format'
import { AUDIT_ACTIONS, AUDIT_RESULTS } from '@/utils/admin'
import EmptyState from '@/components/EmptyState.vue'
import PaginationBar from '@/components/PaginationBar.vue'

const loading = ref(false)
const rows = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(20)

const filters = reactive({
  actorId: '',
  action: '',
  targetType: '',
  targetId: '',
  dateRange: [],
})

function prettyDetail(detail) {
  if (!detail) {
    return '（无详情）'
  }
  try {
    const parsed = typeof detail === 'string' ? JSON.parse(detail) : detail
    return JSON.stringify(parsed, null, 2)
  } catch (error) {
    return String(detail)
  }
}

function summary(detail) {
  if (!detail) {
    return '-'
  }
  if (typeof detail !== 'string') {
    return JSON.stringify(detail)
  }
  return detail
}

async function load() {
  loading.value = true
  try {
    const params = { page: page.value, page_size: pageSize.value }
    if (String(filters.actorId).trim()) {
      params.actor_id = String(filters.actorId).trim()
    }
    if (filters.action) {
      params.action = filters.action
    }
    if (filters.targetType) {
      params.target_type = filters.targetType
    }
    if (String(filters.targetId).trim()) {
      params.target_id = String(filters.targetId).trim()
    }
    if (Array.isArray(filters.dateRange) && filters.dateRange.length === 2) {
      params.from = filters.dateRange[0]
      params.to = filters.dateRange[1]
    }
    const data = await listAuditLogs(params)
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
  filters.actorId = ''
  filters.action = ''
  filters.targetType = ''
  filters.targetId = ''
  filters.dateRange = []
  page.value = 1
  load()
}

function handlePageChange({ page: nextPage, pageSize: nextPageSize }) {
  page.value = nextPage
  pageSize.value = nextPageSize
  load()
}

onMounted(load)
</script>

<style scoped>
.audit-hint {
  margin-bottom: 16px;
}

.audit-detail {
  padding: 4px 16px 12px 48px;
}

.audit-detail__meta {
  display: flex;
  gap: 24px;
  color: #8a919f;
  font-size: 12px;
  margin-bottom: 8px;
}

.audit-detail__json {
  margin: 0;
  padding: 12px 14px;
  background: #f7f8fb;
  border: 1px solid #eaedf3;
  border-radius: 6px;
  color: #303133;
  font-size: 12px;
  line-height: 1.6;
  max-height: 260px;
  overflow: auto;
  white-space: pre-wrap;
  word-break: break-all;
}
</style>