<script setup lang="ts">
import { useRoute, useRouter } from 'vue-router'
import { FileEdit, TableProperties } from 'lucide-vue-next'
import ImportProofreadPane from './components/ImportProofreadPane.vue'
import SpecComposePane from './components/SpecComposePane.vue'
import { usePaperStore } from '@/stores/paper'

defineOptions({
  name: 'StudioIndex',
})

type StudioTab = 'proofread' | 'compose'

const route = useRoute()
const router = useRouter()
const paperStore = usePaperStore()

const jobId = computed(() => {
  const raw = route.query.jobId
  if (Array.isArray(raw)) return raw[0] ?? ''
  return typeof raw === 'string' ? raw.trim() : ''
})

const paperId = computed(() => {
  const raw = route.query.paperId
  if (Array.isArray(raw)) return raw[0] ?? ''
  return typeof raw === 'string' ? raw.trim() : ''
})

const resolveInitialTab = (): StudioTab => {
  const rawTab = route.query.tab
  const tab = Array.isArray(rawTab) ? rawTab[0] : rawTab
  if (tab === 'compose' || (!jobId.value && paperId.value)) {
    return 'compose'
  }
  if (!jobId.value && !tab && paperStore.count > 0) {
    return 'compose'
  }
  return 'proofread'
}

const activeTab = ref<StudioTab>(resolveInitialTab())

const switchTab = async (tab: StudioTab) => {
  activeTab.value = tab
  await router.replace({
    path: '/studio',
    query: {
      ...route.query,
      tab,
    },
  })
}

const handleSelectJob = async (id: string) => {
  await router.replace({
    path: '/studio',
    query: {
      ...route.query,
      tab: 'proofread',
      jobId: id,
    },
  })
}

const handleSelectPaper = async (id: string) => {
  await router.replace({
    path: '/studio',
    query: {
      ...route.query,
      tab: 'compose',
      paperId: id,
    },
  })
}

const handleOpenCompose = async (targetPaperId: string) => {
  activeTab.value = 'compose'
  await router.replace({
    path: '/studio',
    query: {
      ...route.query,
      tab: 'compose',
      paperId: targetPaperId,
    },
  })
}

watch(
  () => [route.query.tab, route.query.jobId, route.query.paperId],
  ([tabVal, jId, pId]) => {
    const t = Array.isArray(tabVal) ? tabVal[0] : tabVal
    if (t === 'proofread' || t === 'compose') {
      activeTab.value = t
    } else if (jId) {
      activeTab.value = 'proofread'
    } else if (pId) {
      activeTab.value = 'compose'
    }
  },
)
</script>

<template>
  <div class="animate-slide-up mx-auto flex w-full flex-1 flex-col gap-3 pt-6 pb-4">
    <!-- 顶部胶囊标签切换 -->
    <div class="flex flex-wrap items-center justify-between gap-3">
      <div class="inline-flex rounded-xl border border-slate-200 bg-white p-1 shadow-2xs">
        <button
          type="button"
          :aria-pressed="activeTab === 'proofread'"
          class="flex cursor-pointer items-center gap-1.5 rounded-lg border-none px-4 py-2 text-sm font-medium transition-all"
          :class="
            activeTab === 'proofread'
              ? 'bg-brand-600 text-white shadow-sm'
              : 'bg-transparent text-slate-600 hover:bg-slate-50'
          "
          @click="switchTab('proofread')"
        >
          <file-edit :size="15" aria-hidden="true" />
          <span>导入校对</span>
        </button>
        <button
          type="button"
          :aria-pressed="activeTab === 'compose'"
          class="flex cursor-pointer items-center gap-1.5 rounded-lg border-none px-4 py-2 text-sm font-medium transition-all"
          :class="
            activeTab === 'compose'
              ? 'bg-brand-600 text-white shadow-sm'
              : 'bg-transparent text-slate-600 hover:bg-slate-50'
          "
          @click="switchTab('compose')"
        >
          <table-properties :size="15" aria-hidden="true" />
          <span>细目表组卷</span>
          <el-badge v-if="paperStore.count > 0" :value="paperStore.count" type="primary" class="ml-1" />
        </button>
      </div>
    </div>

    <!-- 双工作台内容区 -->
    <import-proofread-pane
      v-if="activeTab === 'proofread'"
      :job-id="jobId"
      @select-job="handleSelectJob"
      @open-compose="handleOpenCompose"
    />

    <spec-compose-pane
      v-else
      :paper-id="paperId"
      @select-paper="handleSelectPaper"
    />
  </div>
</template>
