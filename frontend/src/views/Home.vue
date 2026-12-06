<template>
  <section class="home">
    <!-- 检索条：关键词 + 排序 + 搜索 -->
    <div class="search-bar">
      <el-input
        v-model="keyword"
        class="keyword"
        placeholder="搜索资源名称或描述，例如：计组 期末"
        clearable
        maxlength="100"
        @keyup.enter="runSearch(1)"
        @clear="runSearch(1)"
      />
      <el-select v-model="sortBy" class="sorter" @change="runSearch(1)">
        <el-option label="最新上传" value="UPLOAD_TIME" />
        <el-option label="下载最多" value="DOWNLOAD_COUNT" />
      </el-select>
      <el-button type="primary" @click="runSearch(1)">搜索</el-button>
    </div>

    <div class="layout">
      <!-- 左侧：标签筛选面板 -->
      <aside class="side">
        <TagFilterPanel v-model="selectedTagIds" :tags="tags" :empty-hint="tagHint" />
      </aside>

      <!-- 右侧：结果区 -->
      <div class="main">
        <!-- 已选标签，可单个移除 -->
        <div v-if="selectedTags.length" class="selected-bar">
          <span class="selected-label">已选：</span>
          <el-tag
            v-for="tag in selectedTags"
            :key="tag.tagId"
            closable
            size="small"
            @close="removeTag(tag.tagId)"
          >
            {{ tag.tagName }}
          </el-tag>
          <el-button link type="primary" size="small" @click="clearTags">清空全部</el-button>
        </div>

        <div class="result-head">
          <span class="tag-hl">共 {{ total }} 条</span>
          <span v-if="loading" class="loading-text">检索中…</span>
        </div>

        <!-- 空状态：给出下一步引导，不留白 -->
        <el-empty v-if="!loading && !items.length" description="没有找到符合条件的资源">
          <p class="empty-tip">试试减少已选标签，或者换一个关键词</p>
          <el-button @click="resetAll">清空筛选条件</el-button>
        </el-empty>

        <ul v-else class="cards">
          <li v-for="item in items" :key="item.resourceId" class="card">
            <div class="card-head">
              <h3 class="card-title" @click="openDetail(item.resourceId)">{{ item.title }}</h3>
              <el-tag size="small" type="info">{{ typeLabel(item.materialType) }}</el-tag>
              <el-tag v-if="item.visibility === 'PRIVATE'" size="small" type="warning">私有</el-tag>
            </div>

            <p class="card-desc">{{ item.description || '上传者没有填写描述' }}</p>

            <div v-if="item.tags && item.tags.length" class="card-tags">
              <el-tag
                v-for="tag in item.tags"
                :key="tag.tagId"
                size="small"
                effect="plain"
                class="clickable-tag"
                @click="addTag(tag)"
              >
                #{{ tag.tagName }}
              </el-tag>
            </div>

            <div class="card-foot">
              <span class="foot-item">{{ item.ownerName }}</span>
              <span class="foot-item">{{ formatDateTime(item.createdAt) }}</span>
              <span class="foot-item">下载 {{ item.downloadCount }}</span>
              <span class="foot-item">赞 {{ item.likeCount }}</span>
              <span class="foot-item">踩 {{ item.dislikeCount }}</span>
              <el-button link type="primary" size="small" class="detail-link" @click="openDetail(item.resourceId)">
                查看详情
              </el-button>
            </div>
          </li>
        </ul>

        <div v-if="total > 0" class="pager">
          <el-pagination
            :current-page="page"
            :page-size="pageSize"
            :page-sizes="[10, 20, 50]"
            :total="total"
            layout="total, sizes, prev, pager, next, jumper"
            background
            @current-change="runSearch"
            @size-change="onSizeChange"
          />
        </div>
      </div>
    </div>
  </section>
</template>

<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { searchResources } from '@/api/search'
import { listVisibleTags } from '@/api/tag'
import TagFilterPanel from '@/components/TagFilterPanel.vue'
import { MATERIAL_TYPE_MAP, formatDateTime } from '@/utils/format'

const router = useRouter()
const route = useRoute()

const keyword = ref('')
const sortBy = ref('UPLOAD_TIME')
const page = ref(1)
const pageSize = ref(20)
const total = ref(0)
const items = ref([])
const loading = ref(false)

const tags = ref([])
const tagHint = ref('标签接口由 C 负责，尚未就绪；当前可以先用关键词检索。')
const selectedTagIds = ref([])
const initialized = ref(false)

const selectedTags = computed(() =>
  tags.value.filter((tag) => selectedTagIds.value.includes(tag.tagId))
)

function typeLabel(materialType) {
  return MATERIAL_TYPE_MAP[materialType] || materialType || '其他'
}

async function loadTags() {
  try {
    tags.value = await listVisibleTags()
  } catch {
    tags.value = []
  }
  if (!tags.value.length) {
    tagHint.value = '标签接口（C 负责）尚未就绪，或库里还没有标签；可以用关键词检索。'
  }
}

async function runSearch(targetPage = 1) {
  loading.value = true
  page.value = targetPage
  try {
    const data = await searchResources({
      tagIds: selectedTagIds.value,
      keyword: keyword.value,
      sortBy: sortBy.value,
      page: page.value,
      pageSize: pageSize.value
    })
    items.value = (data && data.list) || []
    total.value = (data && data.total) || 0
    if (data && data.page) page.value = data.page
    if (data && data.pageSize) pageSize.value = data.pageSize
  } catch {
    // 错误提示由 request.js 统一弹出，这里只清空列表，避免展示上一次的旧数据
    items.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

// 标签变化（勾选/移除/清空）都回到第 1 页
watch(selectedTagIds, () => {
  if (initialized.value) runSearch(1)
})

function addTag(tag) {
  if (!selectedTagIds.value.includes(tag.tagId)) {
    selectedTagIds.value = [...selectedTagIds.value, tag.tagId]
  }
}

function removeTag(tagId) {
  selectedTagIds.value = selectedTagIds.value.filter((id) => id !== tagId)
}

function clearTags() {
  selectedTagIds.value = []
}

function resetAll() {
  keyword.value = ''
  sortBy.value = 'UPLOAD_TIME'
  if (selectedTagIds.value.length) {
    selectedTagIds.value = []
  } else {
    runSearch(1)
  }
}

function onSizeChange(size) {
  pageSize.value = size
  runSearch(1)
}

function openDetail(resourceId) {
  router.push(`/resource/${resourceId}`)
}

onMounted(async () => {
  await loadTags()
  // 支持从详情页点标签跳回来：/?tag_ids=3
  const queryTagIds = route.query.tag_ids
  if (queryTagIds) {
    const parsed = String(queryTagIds)
      .split(',')
      .map((v) => Number(v))
      .filter((v) => Number.isInteger(v) && v > 0)
    if (parsed.length) selectedTagIds.value = parsed
  }
  await runSearch(1)
  initialized.value = true
})
</script>

<style scoped>
.home {
  display: flex;
  flex-direction: column;
  gap: 22px;
}

/* 检索条 */
.search-bar {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 16px 18px;
  background: #fff;
  border: 2.5px solid var(--tag-ink);
  border-radius: 20px;
  box-shadow: 8px 8px 0 var(--tag-ink);
}

.keyword {
  flex: 1;
}

.sorter {
  width: 150px;
}

/* 两栏布局 */
.layout {
  display: flex;
  align-items: flex-start;
  gap: 22px;
}

.side {
  flex: 0 0 250px;
  width: 250px;
}

.main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 14px;
}

/* 已选标签条 */
.selected-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  padding: 10px 14px;
  background: #fff;
  border: 2px solid var(--tag-ink);
  border-radius: 999px;
  box-shadow: 3px 3px 0 var(--tag-ink);
}

.selected-label {
  font-size: 13px;
  font-weight: 700;
  color: var(--tag-muted);
}

/* 结果头部 */
.result-head {
  display: flex;
  align-items: center;
  gap: 12px;
  font-size: 13px;
  font-weight: 600;
  color: var(--tag-muted);
}

.loading-text {
  color: var(--tag-blue);
}

/* 结果卡片 */
.cards {
  display: flex;
  flex-direction: column;
  gap: 14px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.card {
  padding: 16px 18px;
  background: #fff;
  border: 2.5px solid var(--tag-ink);
  border-radius: 20px;
  box-shadow: 8px 8px 0 var(--tag-ink);
  transition: transform 0.12s ease, box-shadow 0.12s ease;
}

.card:hover {
  transform: translate(-2px, -2px);
  box-shadow: 10px 10px 0 var(--tag-ink);
}

.card-head {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.card-title {
  margin: 0;
  font-size: 17px;
  font-weight: 800;
  letter-spacing: 0.2px;
  color: var(--tag-ink);
  cursor: pointer;
}

.card-title:hover {
  color: var(--tag-blue);
  text-decoration: underline;
  text-underline-offset: 4px;
}

.card-desc {
  margin: 8px 0 10px;
  font-size: 13px;
  line-height: 1.7;
  color: var(--tag-muted);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.card-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-bottom: 12px;
}

.clickable-tag {
  cursor: pointer;
}

.card-foot {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 16px;
  padding-top: 10px;
  border-top: 2px dashed rgba(26, 26, 26, 0.15);
  font-size: 12px;
  font-weight: 600;
  color: var(--tag-muted);
}

.detail-link {
  margin-left: auto;
}

.pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 6px;
}

.empty-tip {
  margin: 0 0 12px;
  font-size: 13px;
  color: var(--tag-muted);
}

@media (max-width: 900px) {
  .layout {
    flex-direction: column;
  }

  .side {
    flex: none;
    width: 100%;
  }

  .search-bar {
    flex-wrap: wrap;
  }
}
</style>
