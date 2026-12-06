<script setup>
import { computed } from 'vue'
import { DIMENSION_LABELS, MAX_RESOURCE_TAGS as limit } from '@/api/tag'

const props = defineProps({
  tags: { type: Array, required: true },
  modelValue: { type: Array, required: true },
  unavailableTags: { type: Array, default: () => [] },
  disabled: Boolean
})
const emit = defineEmits(['update:modelValue'])
const names = computed(() => new Map([
  ...props.tags.map(tag => [String(tag.tagId), tag.tagName]),
  ...props.unavailableTags.map(tag => [
    String(tag.tagId), `${tag.tagName || '标签 #' + tag.tagId}（已不可选）`
  ])
]))
const groups = computed(() => Object.entries(DIMENSION_LABELS).map(([dimension, label]) => ({
  dimension, label, tags: props.tags.filter(tag => tag.dimension === dimension)
})))

function remove(id) {
  emit('update:modelValue', props.modelValue.filter(value => value !== id))
}

function toggle(id, checked) {
  if (checked) emit('update:modelValue', [...props.modelValue, id])
  else remove(id)
}
</script>

<template>
  <fieldset class="picker" :disabled="disabled">
    <legend>选择标签</legend>
    <div class="selection">
      <span aria-live="polite">已选 {{ modelValue.length }} / {{ limit }}</span>
      <button v-if="modelValue.length" type="button" class="clear" @click="emit('update:modelValue', [])">清空已选</button>
    </div>
    <div v-if="modelValue.length" class="chips">
      <button v-for="id in modelValue" :key="id" type="button" class="chip"
        :aria-label="`移除 ${names.get(id) || id}`" @click="remove(id)">
        {{ names.get(id) || id }} ×
      </button>
    </div>
    <p v-if="!tags.length" class="empty">暂无可选标签。</p>
    <details v-for="group in groups.filter(item => item.tags.length)" :key="group.dimension" open>
      <summary>{{ group.label }} <small>{{ group.tags.length }}</small></summary>
      <div class="choices">
        <label v-for="tag in group.tags" :key="tag.tagId">
          <input type="checkbox" :value="String(tag.tagId)"
            :checked="modelValue.includes(String(tag.tagId))"
            :disabled="modelValue.length >= limit && !modelValue.includes(String(tag.tagId))"
            @change="toggle($event.target.value, $event.target.checked)">
          {{ tag.tagName }} <small>{{ tag.scope === 'PRIVATE' ? '私有' : '公共' }}</small>
        </label>
      </div>
    </details>
  </fieldset>
</template>

<style scoped>
.picker { min-width: 0; padding: 12px 16px; margin: 16px 0; border: 2px solid var(--tag-ink); border-radius: 12px; }
legend, summary { font-weight: 700; }
.selection, .choices, .chips { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; }
.selection { justify-content: space-between; }
.chips, .choices { margin: 10px 0; }
details { border-top: 1px solid var(--el-border-color-light); padding: 8px 0; }
details:first-of-type { margin-top: 10px; }
summary, button, label { cursor: pointer; }
button { font: inherit; }
.clear { background: transparent; border: 0; color: var(--tag-blue); text-decoration: underline; }
.chip { border: 1px solid var(--tag-ink); background: var(--tag-yellow); border-radius: 16px; padding: 2px 10px; overflow-wrap: anywhere; }
.choices label { padding: 4px 8px; background: var(--tag-bg); border-radius: 6px; overflow-wrap: anywhere; }
input { accent-color: var(--tag-blue); }
small, .empty { color: var(--tag-muted); }
</style>
