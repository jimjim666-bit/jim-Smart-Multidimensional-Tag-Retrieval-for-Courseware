<template>
  <el-empty :description="description" :image-size="imageSize">
    <slot />
  </el-empty>
</template>

<script setup>
/**
 * 公共空状态组件（E 分工：前端公共组件）。
 * 统一列表/图表的“无数据”展示，避免各页面文案与留白不一致。
 */
defineProps({
  description: { type: String, default: '暂无数据' },
  imageSize: { type: Number, default: 96 },
})
</script>