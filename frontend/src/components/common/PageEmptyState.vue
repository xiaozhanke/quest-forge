<script setup lang="ts">
import type { Component } from 'vue'

defineOptions({
  name: 'PageEmptyState',
})

defineProps<{
  icon?: Component
  title: string
  description?: string
}>()
</script>

<template>
  <div
    class="flex min-h-[300px] flex-1 flex-col items-center justify-center rounded-2xl border border-dashed border-slate-200 bg-white px-6 py-12 text-center text-slate-500 shadow-2xs"
  >
    <div class="mb-4 flex h-14 w-14 items-center justify-center rounded-full bg-slate-50 text-slate-400">
      <slot name="icon">
        <component :is="icon" v-if="icon" :size="28" aria-hidden="true" />
      </slot>
    </div>
    <p class="text-base font-medium text-slate-700">{{ title }}</p>
    <p v-if="description" class="mt-1.5 max-w-md text-sm text-slate-500">{{ description }}</p>
    <div v-if="$slots.actions" class="mt-5 flex flex-wrap items-center justify-center gap-2.5">
      <slot name="actions" />
    </div>
  </div>
</template>
