<template>
  <div v-if="total > 0" class="pagination-bar">
    <el-pagination
      background
      layout="total, sizes, prev, pager, next, jumper"
      :total="total"
      :current-page="page"
      :page-size="pageSize"
      :page-sizes="[10, 20, 50]"
      @current-change="handlePageChange"
      @size-change="handleSizeChange"
    />
  </div>
</template>

<script setup>
/**
 * 公共分页组件（E 分工：前端公共组件）。
 * 页码/每页条数变化都只抛一个 change 事件，由页面统一重新请求，
 * 避免各页面各自维护两套状态导致 page 与 pageSize 不同步。
 */
const props = defineProps({
  total: { type: Number, default: 0 },
  page: { type: Number, default: 1 },
  pageSize: { type: Number, default: 20 },
})

const emit = defineEmits(['change'])

function handlePageChange(page) {
  emit('change', { page, pageSize: props.pageSize })
}

function handleSizeChange(pageSize) {
  emit('change', { page: 1, pageSize })
}
</script>

<style scoped>
.pagination-bar {
  display: flex;
  justify-content: flex-end;
  padding-top: 16px;
}
</style>