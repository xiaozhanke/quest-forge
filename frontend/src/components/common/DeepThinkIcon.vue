<script setup lang="ts">
defineOptions({
  name: 'DeepThinkIcon',
})

withDefaults(
  defineProps<{
    /** 图标尺寸（像素） */
    size?: number | string
  }>(),
  {
    size: 15,
  },
)
</script>

<template>
  <!-- DeepSeek 网页版同款“深度思考”原子轨道图标 -->
  <svg
    xmlns="http://www.w3.org/2000/svg"
    viewBox="0 0 20 20"
    :width="size"
    :height="size"
    fill="none"
    class="inline-block shrink-0"
    aria-hidden="true"
  >
    <ellipse
      cx="10"
      cy="10"
      rx="7.5"
      ry="3.6"
      transform="rotate(45 10 10)"
      stroke="currentColor"
      stroke-width="1.55"
    />
    <ellipse
      cx="10"
      cy="10"
      rx="7.5"
      ry="3.6"
      transform="rotate(-45 10 10)"
      stroke="currentColor"
      stroke-width="1.55"
    />
    <circle cx="10" cy="10" r="1.45" fill="currentColor" />
  </svg>
</template>
