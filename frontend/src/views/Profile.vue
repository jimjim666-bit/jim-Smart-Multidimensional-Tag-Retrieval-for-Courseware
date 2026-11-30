<script setup>
import { onMounted, ref } from 'vue'
import { fetchMyResources, fetchMyFavorites } from '@/api/profile'
import { currentUser } from '@/utils/auth'
import {
  formatDateTime,
  MATERIAL_TYPE_MAP,
  VISIBILITY_MAP,
  RESOURCE_STATUS_MAP
} from '@/utils/format'

const activeTab = ref('resources')
const user = currentUser

const resources = ref({ list: [], total: 0, page: 1, pageSize: 20 })
const favorites = ref({ list: [], total: 0, page: 1, pageSize: 20 })
// 两个 tab 各自维护加载态与是否已加载，避免共用 loading 时互相干扰/重复请求
const resourcesLoading = ref(false)
const favoritesLoading = ref(false)
const resourcesLoaded = ref(false)
const favoritesLoaded = ref(false)

async function loadResources(page = 1) {
  resourcesLoading.value = true
  try {
    const data = await fetchMyResources({ page, page_size: resources.value.pageSize })
    resources.value = { list: data.list || [], total: data.total || 0, page: data.page || 1, pageSize: data.pageSize || 20 }
    resourcesLoaded.value = true
  } catch {
    resources.value = { list: [], total: 0, page: 1, pageSize: 20 }
  } finally {
    resourcesLoading.value = false
  }
}

async function loadFavorites(page = 1) {
  favoritesLoading.value = true
  try {
    const data = await fetchMyFavorites({ page, page_size: favorites.value.pageSize })
    favorites.value = { list: data.list || [], total: data.total || 0, page: data.page || 1, pageSize: data.pageSize || 20 }
    favoritesLoaded.value = true
  } catch {
    favorites.value = { list: [], total: 0, page: 1, pageSize: 20 }
  } finally {
    favoritesLoading.value = false
  }
}

function onTabChange(name) {
  if (name === 'resources' && !resourcesLoaded.value) loadResources()
  if (name === 'favorites' && !favoritesLoaded.value) loadFavorites()
}

onMounted(() => loadResources())
</script>

<template>
  <div class="profile">
    <el-card>
      <template #header>
        <div class="profile-header">
          <span class="avatar-badge">{{ (user?.nickname || user?.username || '?').slice(0, 1) }}</span>
          <span class="nickname">{{ user?.nickname || user?.username }}</span>
          <span class="username">账号：{{ user?.username }}</span>
          <el-tag v-if="user?.role === 'ADMIN'" type="danger">管理员</el-tag>
        </div>
      </template>

      <el-tabs v-model="activeTab" @tab-change="onTabChange">
        <el-tab-pane label="我的资源" name="resources">
          <div class="table-scroll">
          <el-table v-loading="resourcesLoading" :data="resources.list" stripe empty-text="暂无资源">
            <el-table-column prop="title" label="标题" min-width="220" show-overflow-tooltip />
            <el-table-column label="类型" width="90">
              <template #default="{ row }">{{ MATERIAL_TYPE_MAP[row.materialType] || row.materialType }}</template>
            </el-table-column>
            <el-table-column label="可见性" width="90">
              <template #default="{ row }">{{ VISIBILITY_MAP[row.visibility] || row.visibility }}</template>
            </el-table-column>
            <el-table-column label="状态" width="90">
              <template #default="{ row }">
                <el-tag :type="row.status === 'BLOCKED' ? 'danger' : row.status === 'ACTIVE' ? 'success' : 'info'">
                  {{ RESOURCE_STATUS_MAP[row.status] || row.status }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="downloadCount" label="下载" width="80" />
            <el-table-column prop="likeCount" label="点赞" width="80" />
            <el-table-column label="上传时间" width="160">
              <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
            </el-table-column>
          </el-table>
          </div>
          <el-pagination
            class="pager"
            layout="total, prev, pager, next"
            :total="resources.total"
            :page-size="resources.pageSize"
            :current-page="resources.page"
            @current-change="loadResources"
          />
        </el-tab-pane>

        <el-tab-pane label="我的收藏" name="favorites">
          <div class="table-scroll">
          <el-table v-loading="favoritesLoading" :data="favorites.list" stripe empty-text="暂无收藏">
            <el-table-column prop="title" label="标题" min-width="220" show-overflow-tooltip />
            <el-table-column label="类型" width="90">
              <template #default="{ row }">{{ MATERIAL_TYPE_MAP[row.materialType] || row.materialType }}</template>
            </el-table-column>
            <el-table-column label="可见性" width="90">
              <template #default="{ row }">{{ VISIBILITY_MAP[row.visibility] || row.visibility }}</template>
            </el-table-column>
            <el-table-column label="状态" width="90">
              <template #default="{ row }">
                <el-tag :type="row.status === 'BLOCKED' ? 'danger' : row.status === 'ACTIVE' ? 'success' : 'info'">
                  {{ RESOURCE_STATUS_MAP[row.status] || row.status }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="downloadCount" label="下载" width="80" />
            <el-table-column prop="likeCount" label="点赞" width="80" />
            <el-table-column label="收藏时间" width="160">
              <template #default="{ row }">{{ formatDateTime(row.favoritedAt) }}</template>
            </el-table-column>
          </el-table>
          </div>
          <el-pagination
            class="pager"
            layout="total, prev, pager, next"
            :total="favorites.total"
            :page-size="favorites.pageSize"
            :current-page="favorites.page"
            @current-change="loadFavorites"
          />
        </el-tab-pane>
      </el-tabs>
    </el-card>
  </div>
</template>

<style scoped>
.profile-header {
  display: flex;
  align-items: center;
  gap: 14px;
  flex-wrap: wrap;
}

.avatar-badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 46px;
  height: 46px;
  flex: none;
  border-radius: 50%;
  background: var(--tag-blue-2);
  color: #fff;
  border: 2.5px solid var(--tag-ink);
  box-shadow: 3px 3px 0 var(--tag-ink);
  font-size: 20px;
  font-weight: 800;
}

.nickname {
  font-size: 20px;
  font-weight: 800;
}

.username {
  color: var(--tag-muted);
  font-size: 13px;
  font-weight: 600;
}

.pager {
  margin-top: 20px;
  justify-content: flex-end;
}
</style>
