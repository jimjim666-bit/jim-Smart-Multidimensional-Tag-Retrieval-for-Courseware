<template>
  <div class="detail">
    <el-button link type="primary" class="back" @click="router.push('/')">← 返回检索</el-button>

    <el-skeleton v-if="loading" :rows="6" animated class="skeleton-card" />

    <el-card v-else-if="errorMsg" class="page-shell">
      <el-result icon="warning" title="无法打开该资源" :sub-title="errorMsg">
        <template #extra>
          <el-button type="primary" @click="router.push('/')">回到检索页</el-button>
        </template>
      </el-result>
    </el-card>

    <template v-else-if="detail">
      <el-alert
        v-if="detail.status !== 'ACTIVE'"
        :title="`该资源当前状态：${statusLabel(detail.status)}`"
        type="warning"
        :closable="false"
        show-icon
        class="status-alert"
      />

      <div class="head-card">
        <div class="head-top">
          <h1 class="title">{{ detail.title }}</h1>
          <div class="badges">
            <el-tag size="small" type="info">{{ typeLabel(detail.materialType) }}</el-tag>
            <el-tag v-if="detail.visibility === 'PRIVATE'" size="small" type="warning">私有</el-tag>
            <el-tag v-if="detail.owner" size="small" type="success">我上传的</el-tag>
          </div>
        </div>

        <div class="meta">
          <span class="meta-item">上传者：{{ detail.ownerName }}</span>
          <span class="meta-item">上传时间：{{ formatDateTime(detail.createdAt) }}</span>
          <span class="meta-item">下载 {{ detail.downloadCount }} 次</span>
          <span class="meta-item">赞 {{ detail.likeCount }}</span>
          <span class="meta-item">踩 {{ detail.dislikeCount }}</span>
        </div>

        <!-- 操作区 -->
        <div class="actions">
          <el-button
            v-if="detail.fileName"
            type="primary"
            tag="a"
            :href="downloadUrl(detail.resourceId)"
          >
            下载文件
          </el-button>
          <el-button v-else disabled>暂无可用文件</el-button>

          <el-button
            :type="detail.myRating === 'LIKE' ? 'primary' : 'default'"
            :loading="ratingBusy"
            @click="rate('LIKE')"
          >
            👍 赞 {{ detail.likeCount }}
          </el-button>
          <el-button
            :type="detail.myRating === 'DISLIKE' ? 'danger' : 'default'"
            :loading="ratingBusy"
            @click="rate('DISLIKE')"
          >
            👎 踩 {{ detail.dislikeCount }}
          </el-button>
          <el-button :type="detail.favorited ? 'warning' : 'default'" :loading="favoriting" @click="toggleFavorite">
            {{ detail.favorited ? '★ 已收藏' : '☆ 收藏' }}
          </el-button>
        </div>

        <!-- 作者专属入口：编辑与删除在「我的资源」列表中操作 -->
        <div v-if="detail.owner" class="owner-tip">
          该资源由你上传，编辑与删除请前往
          <el-button link type="primary" @click="router.push('/my')">我的资源</el-button>
        </div>
      </div>

      <div v-if="previewKind" class="block">
        <h2 class="block-title">文件预览</h2>
        <iframe v-if="previewKind === 'pdf'" :src="previewUrl(detail.resourceId)" class="preview-frame" title="PDF 预览" />
        <img v-else-if="previewKind === 'image'" :src="previewUrl(detail.resourceId)" class="preview-image" alt="图片预览" />
        <video v-else-if="previewKind === 'video'" :src="previewUrl(detail.resourceId)" class="preview-video" controls />
        <pre v-else-if="previewKind === 'text'" class="preview-text">{{ textContent }}</pre>
      </div>

      <div v-if="detail.tags && detail.tags.length" class="block">
        <h2 class="block-title">标签</h2>
        <div class="tags">
          <el-tag
            v-for="tag in detail.tags"
            :key="tag.tagId"
            effect="plain"
            class="clickable-tag"
            @click="searchByTag(tag)"
          >
            #{{ tag.tagName }}
          </el-tag>
        </div>
      </div>

      <div class="block">
        <h2 class="block-title">资源描述</h2>
        <p class="description">{{ detail.description || '上传者没有填写描述' }}</p>
      </div>

      <div class="block">
        <h2 class="block-title">文件信息</h2>
        <div class="file-info">
          <span>文件名：{{ detail.fileName || '-' }}</span>
          <span>大小：{{ formatBytes(detail.fileSize) }}</span>
          <span>类型：{{ detail.fileExtension || '-' }}</span>
        </div>
      </div>
    </template>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { getResourceDetail } from '@/api/search'
import { downloadUrl, previewUrl, fetchPreviewText, favoriteResource, rateResource } from '@/api/interaction'
import { MATERIAL_TYPE_MAP, RESOURCE_STATUS_MAP, formatBytes, formatDateTime } from '@/utils/format'

const route = useRoute()
const router = useRouter()

const detail = ref(null)
const loading = ref(true)
const errorMsg = ref('')
const ratingBusy = ref(false)
const favoriting = ref(false)
const textContent = ref('')

const PREVIEW_BY_EXTENSION = {
  pdf: 'pdf', jpg: 'image', jpeg: 'image', png: 'image', mp4: 'video', txt: 'text'
}

// 浏览器可原生内联渲染的类型；其余类型只提供下载
const previewKind = computed(() => {
  if (!detail.value?.fileName) return null
  const ext = (detail.value.fileExtension || '').toLowerCase()
  const mime = (detail.value.mimeType || '').toLowerCase()
  if (PREVIEW_BY_EXTENSION[ext]) return PREVIEW_BY_EXTENSION[ext]
  if (mime === 'application/pdf') return 'pdf'
  if (mime.startsWith('image/')) return 'image'
  if (mime.startsWith('video/')) return 'video'
  if (mime === 'text/plain') return 'text'
  return null
})

function typeLabel(materialType) {
  return MATERIAL_TYPE_MAP[materialType] || materialType || '其他'
}

function statusLabel(status) {
  return RESOURCE_STATUS_MAP[status] || status || '未知'
}

async function loadText() {
  textContent.value = ''
  try {
    const res = await fetchPreviewText(detail.value.resourceId)
    textContent.value = typeof res?.data === 'string' ? res.data : (res?.data || '')
  } catch {
    textContent.value = '文本内容读取失败'
  }
}

async function load() {
  loading.value = true
  errorMsg.value = ''
  try {
    detail.value = await getResourceDetail(route.params.id)
    if (previewKind.value === 'text') await loadText()
  } catch (err) {
    // 403（无权或不存在）与 404 都走这里，文案与后端一致，不区分"不存在"和"无权"
    errorMsg.value = err?.message || '资源不存在或无权访问'
    detail.value = null
  } finally {
    loading.value = false
  }
}

async function rate(rating) {
  ratingBusy.value = true
  try {
    // 再点同一个 = 取消，后端也做了同样的兜底
    const data = await rateResource(detail.value.resourceId, rating)
    detail.value.likeCount = data.likeCount
    detail.value.dislikeCount = data.dislikeCount
    detail.value.myRating = data.myRating
  } catch {
    // 提示已由 request.js 统一处理
  } finally {
    ratingBusy.value = false
  }
}

async function toggleFavorite() {
  favoriting.value = true
  try {
    const data = await favoriteResource(detail.value.resourceId, !detail.value.favorited)
    detail.value.favorited = data.favorited
  } catch {
    // 同上
  } finally {
    favoriting.value = false
  }
}

function searchByTag(tag) {
  router.push({ path: '/', query: { tag_ids: tag.tagId } })
}

onMounted(load)
</script>

<style scoped>
.detail {
  display: flex;
  flex-direction: column;
  gap: 18px;
  max-width: 920px;
}

.back {
  align-self: flex-start;
}

.skeleton-card {
  padding: 20px;
  background: #fff;
  border: 2.5px solid var(--tag-ink);
  border-radius: 20px;
  box-shadow: 8px 8px 0 var(--tag-ink);
}

.status-alert {
  margin-bottom: 2px;
}

.head-card {
  padding: 20px 22px;
  background: #fff;
  border: 2.5px solid var(--tag-ink);
  border-radius: 20px;
  box-shadow: 8px 8px 0 var(--tag-ink);
}

.head-top {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
}

.title {
  margin: 0;
  font-size: 24px;
  font-weight: 800;
  letter-spacing: 0.2px;
}

.badges {
  display: flex;
  gap: 6px;
}

.meta {
  display: flex;
  flex-wrap: wrap;
  gap: 18px;
  margin: 14px 0 18px;
  font-size: 13px;
  font-weight: 600;
  color: var(--tag-muted);
}

.actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  padding-top: 16px;
  border-top: 2px dashed rgba(26, 26, 26, 0.18);
}

.owner-tip {
  margin-top: 12px;
  font-size: 12px;
  color: var(--tag-muted);
}

.preview-frame {
  width: 100%;
  height: 480px;
  border: 2px solid var(--tag-ink);
  border-radius: 12px;
  background: #fff;
}

.preview-image {
  max-width: 100%;
  border-radius: 12px;
}

.preview-video {
  width: 100%;
  max-height: 480px;
  border-radius: 12px;
}

.preview-text {
  white-space: pre-wrap;
  background: var(--tag-bg);
  padding: 12px;
  border-radius: 12px;
  max-height: 320px;
  overflow: auto;
  font-size: 13px;
  line-height: 1.7;
}

.block {
  padding: 18px 22px;
  background: #fff;
  border: 2.5px solid var(--tag-ink);
  border-radius: 20px;
  box-shadow: 8px 8px 0 var(--tag-ink);
}

.block-title {
  margin: 0 0 12px;
  font-size: 15px;
  font-weight: 800;
}

.tags {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.clickable-tag {
  cursor: pointer;
}

.description {
  margin: 0;
  font-size: 14px;
  line-height: 1.9;
  color: var(--tag-ink);
  white-space: pre-wrap;
}

.file-info {
  display: flex;
  flex-wrap: wrap;
  gap: 20px;
  font-size: 13px;
  font-weight: 600;
  color: var(--tag-muted);
}

@media (max-width: 640px) {
  .head-card,
  .block {
    box-shadow: 5px 5px 0 var(--tag-ink);
  }
}
</style>
