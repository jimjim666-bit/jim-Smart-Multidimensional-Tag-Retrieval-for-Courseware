<template>
  <div class="tag-panel">
    <div class="panel-head">
      <span class="panel-title">标签筛选</span>
      <el-button v-if="modelValue.length" link type="primary" size="small" @click="$emit('update:modelValue', [])">
        清空
      </el-button>
    </div>

    <el-empty v-if="!tags.length" :image-size="56" description="暂无可用标签">
      <p class="empty-hint">{{ emptyHint }}</p>
    </el-empty>

    <div v-else class="groups">
      <div v-for="group in groups" :key="group.dimension" class="group">
        <div class="group-title" @click="toggleGroup(group.dimension)">
          <span class="caret">{{ open[group.dimension] ? '▾' : '▸' }}</span>
          <span class="group-name">{{ group.label }}</span>
          <span class="count">{{ group.tags.length }}</span>
        </div>
        <div v-show="open[group.dimension]" class="group-body">
          <el-check-tag
            v-for="tag in group.tags"
            :key="tag.tagId"
            :checked="modelValue.includes(tag.tagId)"
            class="tag-item"
            @change="toggleTag(tag.tagId)"
          >
            {{ tag.tagName }}
          </el-check-tag>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed, reactive } from 'vue'
import { DIMENSION_LABELS } from '@/api/tag'

const props = defineProps({
  /** 可选标签：[{ tagId, tagName, dimension, scope }] */
  tags: { type: Array, default: () => [] },
  /** 已选标签 id 数组 */
  modelValue: { type: Array, default: () => [] },
  /** 没有标签时的提示 */
  emptyHint: { type: String, default: '' }
})
const emit = defineEmits(['update:modelValue'])

// 分组顺序按 SRS 8.2.2：课程 → 考试 → 资料类型 → 年份 → 其它
const DIMENSION_ORDER = ['COURSE', 'EXAM', 'MATERIAL', 'YEAR', 'OTHER']

const open = reactive(
  DIMENSION_ORDER.reduce((acc, key) => {
    acc[key] = true
    return acc
  }, {})
)

const groups = computed(() => {
  const buckets = new Map()
  for (const tag of props.tags) {
    const dimension = DIMENSION_ORDER.includes(tag.dimension) ? tag.dimension : 'OTHER'
    if (!buckets.has(dimension)) buckets.set(dimension, [])
    buckets.get(dimension).push(tag)
  }
  return DIMENSION_ORDER.filter((d) => buckets.has(d)).map((dimension) => ({
    dimension,
    label: DIMENSION_LABELS[dimension],
    tags: buckets.get(dimension)
  }))
})

function toggleGroup(dimension) {
  open[dimension] = !open[dimension]
}

function toggleTag(tagId) {
  const next = props.modelValue.includes(tagId)
    ? props.modelValue.filter((id) => id !== tagId)
    : [...props.modelValue, tagId]
  emit('update:modelValue', next)
}
</script>

<style scoped>
.tag-panel {
  padding: 16px 16px 18px;
  background: #fff;
  border: 2.5px solid var(--tag-ink);
  border-radius: 20px;
  box-shadow: 8px 8px 0 var(--tag-ink);
}

.panel-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
}

.panel-title {
  font-size: 15px;
  font-weight: 800;
  letter-spacing: 0.3px;
}

.groups {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.group + .group {
  margin-top: 10px;
  padding-top: 10px;
  border-top: 2px dashed rgba(26, 26, 26, 0.18);
}

.group-title {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 2px 0;
  font-size: 13px;
  font-weight: 700;
  color: var(--tag-muted);
  cursor: pointer;
  user-select: none;
}

.group-title:hover .group-name {
  color: var(--tag-blue);
}

.caret {
  width: 12px;
  color: var(--tag-ink);
}

.count {
  margin-left: auto;
  padding: 0 7px;
  font-size: 11px;
  font-weight: 700;
  color: var(--tag-ink);
  background: var(--tag-yellow);
  border: 1.5px solid var(--tag-ink);
  border-radius: 999px;
}

.group-body {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 8px;
  padding-left: 18px;
}

.tag-item {
  margin: 0;
  padding: 2px 10px;
  font-size: 12px;
  font-weight: 700;
  color: var(--tag-ink);
  background: #fff;
  border: 2px solid var(--tag-ink);
  border-radius: 999px;
  box-shadow: 2px 2px 0 var(--tag-ink);
  transition: transform 0.1s ease, background 0.1s ease;
}

.tag-item:hover {
  transform: translate(-1px, -1px);
  background: #fdf4cf;
}

.tag-item.is-checked {
  color: #fff;
  background: var(--tag-blue);
}

.tag-item.is-checked:hover {
  background: #2f52c4;
}

.empty-hint {
  margin: 0;
  max-width: 190px;
  font-size: 12px;
  line-height: 1.7;
  color: var(--tag-muted);
}
</style>
