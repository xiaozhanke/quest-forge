<script setup lang="ts">
import { useRoute, useRouter } from 'vue-router'
import SpecComposePane from './components/SpecComposePane.vue'

defineOptions({
  name: 'StudioIndex',
})

const route = useRoute()
const router = useRouter()

const paperId = computed(() => {
  const raw = route.query.paperId
  if (Array.isArray(raw)) return raw[0] ?? ''
  return typeof raw === 'string' ? raw.trim() : ''
})

const handleSelectPaper = async (id: string) => {
  await router.replace({
    path: '/studio',
    query: { paperId: id },
  })
}
</script>

<template>
  <div class="animate-slide-up mx-auto flex w-full flex-1 flex-col gap-3 pt-6 pb-4">
    <spec-compose-pane :paper-id="paperId" @select-paper="handleSelectPaper" />
  </div>
</template>
