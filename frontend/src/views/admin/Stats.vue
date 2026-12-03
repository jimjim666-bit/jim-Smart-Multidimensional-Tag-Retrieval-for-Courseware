<template>
  <div class="stats-page">
    <div class="page-toolbar">
      <el-select v-model="days" style="width: 140px" @change="loadAll">
        <el-option label="近 7 天" :value="7" />
        <el-option label="近 14 天" :value="14" />
        <el-option label="近 30 天" :value="30" />
        <el-option label="近 60 天" :value="60" />
      </el-select>
      <el-button :loading="loading" @click="loadAll">刷新</el-button>
      <el-button type="primary" plain :loading="rebuilding" @click="handleRebuild">
        重算统计
      </el-button>
      <div class="toolbar-spacer" />
      <span class="toolbar-meta">统计按北京时间自然日聚合</span>
    </div>

    <div class="stat-grid">
      <div class="stat-card">
        <div class="stat-card__label">累计上传</div>
        <div class="stat-card__value">{{ formatNumber(overview.uploadTotal) }}</div>
        <div class="stat-card__extra">今日 {{ formatNumber(overview.todayUploadTotal) }}</div>
      </div>
      <div class="stat-card">
        <div class="stat-card__label">累计下载</div>
        <div class="stat-card__value">{{ formatNumber(overview.downloadTotal) }}</div>
        <div class="stat-card__extra">今日 {{ formatNumber(overview.todayDownloadTotal) }}</div>
      </div>
      <div class="stat-card">
        <div class="stat-card__label">资源总数</div>
        <div class="stat-card__value">{{ formatNumber(overview.resourceTotal) }}</div>
        <div class="stat-card__extra">
          正常 {{ formatNumber(overview.activeResourceTotal) }} · 下架
          {{ formatNumber(overview.blockedResourceTotal) }}
        </div>
      </div>
      <div class="stat-card">
        <div class="stat-card__label">注册用户 / 公共标签</div>
        <div class="stat-card__value">
          {{ formatNumber(overview.userTotal) }}
          <span class="stat-card__divider">/</span>
          {{ formatNumber(overview.publicTagTotal) }}
        </div>
        <div class="stat-card__extra">公共标签仅统计启用状态</div>
      </div>
    </div>

    <div class="page-card chart-card">
      <div class="card-head">
        <h3>上传 / 下载 / 活跃资源趋势</h3>
        <span class="card-sub">活跃资源为截至当日仍处于 ACTIVE 的存量</span>
      </div>
      <div ref="chartRef" v-loading="loading" class="chart-box" />
    </div>

    <div class="page-card">
      <div class="card-head">
        <h3>每日明细</h3>
        <span class="card-sub">最近 {{ days }} 天，数据来自 daily_statistics</span>
      </div>
      <el-table :data="dailyRows" border stripe max-height="360">
        <el-table-column label="日期" width="130">
          <template #default="{ row }">{{ formatDate(row.statDate) }}</template>
        </el-table-column>
        <el-table-column label="上传数" width="120" align="right">
          <template #default="{ row }">{{ formatNumber(row.uploadCount) }}</template>
        </el-table-column>
        <el-table-column label="下载数" width="120" align="right">
          <template #default="{ row }">{{ formatNumber(row.downloadCount) }}</template>
        </el-table-column>
        <el-table-column label="活跃资源数" width="140" align="right">
          <template #default="{ row }">{{ formatNumber(row.activeResources) }}</template>
        </el-table-column>
        <template #empty>
          <EmptyState description="暂无统计数据" />
        </template>
      </el-table>
    </div>

    <div class="page-card">
      <div class="card-head">
        <h3>维护操作</h3>
        <span class="card-sub">EXT-03 清理任务支持试运行、影响面输出与分批执行</span>
      </div>
      <div class="maintenance-actions">
        <el-button :loading="cleaning" @click="handleCleanup(true)">清理试运行</el-button>
        <el-button type="danger" plain :loading="cleaning" @click="handleCleanup(false)">
          执行清理
        </el-button>
        <span class="maintenance-tip">
          试运行只统计影响文件数，不删除任何文件；正式执行会删除超期临时文件与已删除资源的物理文件。
        </span>
      </div>
      <el-descriptions v-if="cleanupResult" :column="3" border class="cleanup-result">
        <el-descriptions-item label="模式">
          {{ cleanupResult.dryRun ? '试运行' : '正式执行' }}
        </el-descriptions-item>
        <el-descriptions-item label="影响文件总数">
          {{ formatNumber(cleanupResult.affectedTotal) }}
        </el-descriptions-item>
        <el-descriptions-item label="执行批次">
          {{ formatNumber(cleanupResult.batches) }}
        </el-descriptions-item>
        <el-descriptions-item label="孤儿文件">
          {{ formatNumber(cleanupResult.orphanFiles) }}
        </el-descriptions-item>
        <el-descriptions-item label="超期未完成资源">
          {{ formatNumber(cleanupResult.staleResources) }}
        </el-descriptions-item>
        <el-descriptions-item label="已删除资源文件">
          {{ formatNumber(cleanupResult.expiredFiles) }}
        </el-descriptions-item>
        <el-descriptions-item label="临时文件保留">
          {{ cleanupResult.tempRetentionDays }} 天
        </el-descriptions-item>
        <el-descriptions-item label="删除资源保留">
          {{ cleanupResult.deletedRetentionDays }} 天
        </el-descriptions-item>
        <el-descriptions-item label="耗时">
          {{ formatNumber(cleanupResult.durationMs) }} ms
        </el-descriptions-item>
      </el-descriptions>
    </div>
  </div>
</template>

<script setup>
import { nextTick, onBeforeUnmount, onMounted, ref, shallowRef } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import * as echarts from 'echarts/core'
import { LineChart } from 'echarts/charts'
import { GridComponent, LegendComponent, TooltipComponent } from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'
import { cleanupFiles, fetchDaily, fetchOverview, rebuildStatistics } from '@/api/admin'
import { formatDate, formatNumber } from '@/utils/admin'
import EmptyState from '@/components/EmptyState.vue'

// 按需注册，避免把 echarts 全量（约 1MB）打进统计页 chunk
echarts.use([LineChart, GridComponent, LegendComponent, TooltipComponent, CanvasRenderer])

const days = ref(30)
const loading = ref(false)
const rebuilding = ref(false)
const cleaning = ref(false)
const overview = ref({})
const dailyRows = ref([])
const cleanupResult = ref(null)

const chartRef = ref(null)
const chart = shallowRef(null)

function resizeChart() {
  chart.value?.resize()
}

function buildOption() {
  const dates = dailyRows.value.map((row) => formatDate(row.statDate).slice(5))
  return {
    color: ['#2544a8', '#27ae60', '#f472b6'],
    tooltip: { trigger: 'axis' },
    legend: { data: ['上传数', '下载数', '活跃资源数'], top: 0 },
    grid: { left: 8, right: 8, top: 40, bottom: 8, containLabel: true },
    xAxis: {
      type: 'category',
      boundaryGap: false,
      data: dates,
      axisLine: { lineStyle: { color: '#1a1a1a' } },
      axisLabel: { color: '#6d675a' },
    },
    yAxis: [
      {
        type: 'value',
        name: '上传/下载',
        splitLine: { lineStyle: { color: '#e2ddd0' } },
        axisLabel: { color: '#6d675a' },
        minInterval: 1,
      },
      {
        type: 'value',
        name: '活跃资源',
        splitLine: { show: false },
        axisLabel: { color: '#6d675a' },
        minInterval: 1,
      },
    ],
    series: [
      {
        name: '上传数',
        type: 'line',
        smooth: true,
        symbol: 'circle',
        symbolSize: 5,
        data: dailyRows.value.map((row) => Number(row.uploadCount) || 0),
      },
      {
        name: '下载数',
        type: 'line',
        smooth: true,
        symbol: 'circle',
        symbolSize: 5,
        data: dailyRows.value.map((row) => Number(row.downloadCount) || 0),
      },
      {
        name: '活跃资源数',
        type: 'line',
        smooth: true,
        yAxisIndex: 1,
        symbol: 'circle',
        symbolSize: 5,
        areaStyle: { opacity: 0.08 },
        data: dailyRows.value.map((row) => Number(row.activeResources) || 0),
      },
    ],
  }
}

function renderChart() {
  if (!chartRef.value) {
    return
  }
  if (!chart.value) {
    chart.value = echarts.init(chartRef.value)
  }
  chart.value.setOption(buildOption(), true)
}

async function loadAll() {
  loading.value = true
  try {
    const [overviewData, dailyData] = await Promise.all([fetchOverview(), fetchDaily(days.value)])
    overview.value = overviewData || {}
    dailyRows.value = dailyData?.list || []
    await nextTick()
    renderChart()
  } catch (error) {
    // 拦截器已提示
  } finally {
    loading.value = false
  }
}

async function handleRebuild() {
  rebuilding.value = true
  try {
    const data = await rebuildStatistics(days.value)
    ElMessage.success(`已重算 ${data?.days ?? days.value} 天统计`)
    await loadAll()
  } catch (error) {
    // 拦截器已提示
  } finally {
    rebuilding.value = false
  }
}

async function handleCleanup(dryRun) {
  if (!dryRun) {
    try {
      await ElMessageBox.confirm(
        '正式执行会物理删除超期文件，操作不可撤销，是否继续？建议先执行一次试运行确认影响面。',
        '执行清理',
        { type: 'warning', confirmButtonText: '确认执行', cancelButtonText: '取消' },
      )
    } catch (error) {
      return
    }
  }
  cleaning.value = true
  try {
    const data = await cleanupFiles(dryRun)
    cleanupResult.value = data
    const total = Number(data?.affectedTotal) || 0
    ElMessage.success(
      dryRun ? `试运行完成，预计影响 ${total} 个文件` : `清理完成，共处理 ${total} 个文件`,
    )
  } catch (error) {
    // 拦截器已提示
  } finally {
    cleaning.value = false
  }
}

onMounted(() => {
  loadAll()
  window.addEventListener('resize', resizeChart)
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', resizeChart)
  chart.value?.dispose()
  chart.value = null
})
</script>

<style scoped>
.stats-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.chart-card {
  padding-bottom: 8px;
}

.card-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  margin-bottom: 12px;
}

.card-head h3 {
  margin: 0;
  font-size: 15px;
}

.card-sub {
  color: var(--tag-muted);
  font-size: 12px;
}

.stat-card__divider {
  color: #cfcabb;
  margin: 0 4px;
}

.maintenance-actions {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.maintenance-tip {
  color: var(--tag-muted);
  font-size: 12px;
  line-height: 1.6;
}

.cleanup-result {
  margin-top: 16px;
}
</style>