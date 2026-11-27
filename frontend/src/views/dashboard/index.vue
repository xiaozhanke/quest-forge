<script setup lang="ts">
import { useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import {
  UploadCloud,
  ChevronRight,
  Library,
  FileText,
  MoreVertical,
  BrainCircuit,
  Plus,
  Wallet,
  RefreshCw,
} from 'lucide-vue-next'
import PaperUpload from '@/views/paper/PaperUpload.vue'
import { getDeepSeekBalance } from '@/api/ai-credential'
import type { DeepSeekBalance } from '@/types/ai-credential'

defineOptions({
  name: 'DashboardIndex',
})

const router = useRouter()
const authStore = useAuthStore()
const paperUploadVisible = ref(false)
const balance = ref<DeepSeekBalance | null>(null)
const loadingBalance = ref(false)

// 注入打开用户中心的函数
const openUserCenter = inject<(tab: 'profile' | 'security' | 'api') => void>('OPEN_USER_CENTER')
const onUserCenterClosed = inject<(callback: () => void) => void>('ON_USER_CENTER_CLOSED')

const userNickname = computed(() => authStore.profile?.nickname || '用户')

const recentActivities = ref([
  {
    icon: BrainCircuit,
    color: 'text-brand-600',
    bg: 'bg-brand-50',
    title: 'AI 解析完成',
    desc: '高一数学期中复习卷.pdf (共12题)',
    time: '2小时前',
  },
  {
    icon: FileText,
    color: 'text-green-600',
    bg: 'bg-green-50',
    title: '试卷已导出',
    desc: '历史必修一单元测试导出为 PDF',
    time: '5小时前',
  },
  {
    icon: Plus,
    color: 'text-purple-600',
    bg: 'bg-purple-50',
    title: '试题已入库',
    desc: '5 道新题目添加到化学题库',
    time: '1天前',
  },
])

const navigateTo = async (path: string) => {
  await router.push(path)
}

const openUploadModal = () => {
  paperUploadVisible.value = true
}

// 打开用户中心的系统配置页签
const openApiKeySettings = () => {
  openUserCenter?.('api')
}

const handleUploadSuccess = () => {
  // TODO: 处理首页上传试卷成功事件
  console.log('File uploaded successfully')
}

// 加载余额
const loadBalance = async () => {
  loadingBalance.value = true
  try {
    const res = await getDeepSeekBalance()
    balance.value = res
  } catch {
    balance.value = null
  } finally {
    loadingBalance.value = false
  }
}

// 刷新余额
const handleRefreshBalance = async () => {
  await loadBalance()
}

// 动态问候语
const greeting = computed(() => {
  const hour = new Date().getHours()
  if (hour >= 5 && hour < 12) return '早上好'
  if (hour >= 12 && hour < 14) return '中午好'
  if (hour >= 14 && hour < 19) return '下午好'
  return '晚上好'
})

// 余额状态文本
const balanceStatusText = computed(() => {
  if (loadingBalance.value) return '加载中...'
  if (!balance.value) return '未配置 API Key'
  return balance.value.isAvailable ? 'DeepSeek 服务正常' : '余额不足'
})

// 初始化
onMounted(() => {
  void loadBalance()

  // 注册用户中心关闭时的回调，刷新余额
  onUserCenterClosed?.(() => {
    void loadBalance()
  })
})
</script>

<template>
  <div class="animate-slide-up mx-auto max-w-6xl px-6 pt-8 pb-20">
    <header class="mb-12">
      <h1 class="mb-2 text-3xl font-bold tracking-tight text-slate-900">
        {{ greeting }}, <span class="text-brand-600">{{ userNickname }}</span>
      </h1>
      <p class="text-slate-500">
        您的智能备课工作台已就绪。DeepSeek 智脑为您处理了
        <span class="font-medium text-slate-900 tabular-nums">12</span> 道新试题。
      </p>
    </header>

    <!-- 快捷操作网格 -->
    <div class="mb-12 grid grid-cols-1 gap-6 md:grid-cols-3">
      <!-- 操作卡片 1: 上传 -->
      <button
        type="button"
        aria-label="智能导入：拖拽上传 Word 试卷，AI 自动解析试题结构"
        class="group from-brand-600 to-brand-700 relative flex min-h-64 cursor-pointer flex-col justify-between overflow-hidden rounded-3xl border-none bg-linear-to-br p-8 text-left shadow-lg transition-all duration-300 hover:-translate-y-1 hover:shadow-xl motion-reduce:transition-none motion-reduce:hover:translate-y-0"
        @click="openUploadModal"
      >
        <div
          class="absolute top-0 right-0 -mt-16 -mr-16 h-48 w-48 rounded-full bg-white opacity-10 blur-2xl transition-transform duration-700 group-hover:scale-150 motion-reduce:transition-none"
        ></div>
        <div class="relative z-10">
          <div
            class="mb-4 flex h-12 w-12 items-center justify-center rounded-2xl bg-white/20 text-white shadow-inner backdrop-blur-md"
          >
            <upload-cloud :size="24" aria-hidden="true" />
          </div>
          <h3 class="mb-2 text-2xl font-bold text-white">智能导入</h3>
          <p class="text-brand-100 text-sm leading-relaxed font-medium">
            拖拽上传 Word (.docx) 试卷。<br />AI 自动解析试题结构。
          </p>
        </div>
        <div
          class="relative z-10 flex items-center text-sm font-semibold text-white transition-all group-hover:gap-2 motion-reduce:transition-none"
        >
          开始导入 <chevron-right :size="16" aria-hidden="true" />
        </div>
      </button>

      <!-- 操作卡片 2: 题库 -->
      <button
        type="button"
        aria-label="资源题库：管理精选试题资源，支持编辑、打标、查重"
        class="group hover:border-brand-200 relative flex min-h-64 cursor-pointer flex-col justify-between overflow-hidden rounded-3xl border border-slate-200 bg-white p-8 text-left shadow-sm transition-all duration-300 hover:-translate-y-1 hover:shadow-xl motion-reduce:transition-none motion-reduce:hover:translate-y-0"
        @click="navigateTo('/bank')"
      >
        <div
          class="bg-brand-50 absolute top-0 right-0 -mt-10 -mr-10 h-32 w-32 rounded-full opacity-60 transition-transform duration-500 group-hover:scale-150 motion-reduce:transition-none"
        ></div>
        <div class="relative z-10">
          <div class="bg-brand-100 text-brand-600 mb-4 flex h-12 w-12 items-center justify-center rounded-2xl">
            <library :size="24" aria-hidden="true" />
          </div>
          <h3 class="mb-2 text-2xl font-bold text-slate-900">资源题库</h3>
          <p class="text-sm leading-relaxed text-slate-500">
            管理您的 <span class="tabular-nums">2,450+</span> 精选试题资源。<br />支持编辑、打标、查重。
          </p>
        </div>
        <div
          class="text-brand-600 relative z-10 flex items-center text-sm font-semibold transition-all group-hover:gap-2 motion-reduce:transition-none"
        >
          进入题库 <chevron-right :size="16" aria-hidden="true" />
        </div>
      </button>

      <!-- 操作卡片 3: 组卷 -->
      <button
        type="button"
        aria-label="试卷工坊：可视化组卷，拖拽排版与一键导出"
        class="group relative flex min-h-64 cursor-pointer flex-col justify-between overflow-hidden rounded-3xl border border-slate-200 bg-white p-8 text-left shadow-sm transition-all duration-300 hover:-translate-y-1 hover:border-green-200 hover:shadow-xl motion-reduce:transition-none motion-reduce:hover:translate-y-0"
        @click="navigateTo('/studio')"
      >
        <div
          class="absolute top-0 right-0 -mt-10 -mr-10 h-32 w-32 rounded-full bg-green-50 opacity-60 transition-transform duration-500 group-hover:scale-150 motion-reduce:transition-none"
        ></div>
        <div class="relative z-10">
          <div class="mb-4 flex h-12 w-12 items-center justify-center rounded-2xl bg-green-100 text-green-600">
            <file-text :size="24" aria-hidden="true" />
          </div>
          <h3 class="mb-2 text-2xl font-bold text-slate-900">试卷工坊</h3>
          <p class="text-sm leading-relaxed text-slate-500">可视化组卷。<br />拖拽排版，一键导出 Word/PDF。</p>
        </div>
        <div
          class="relative z-10 flex items-center text-sm font-semibold text-green-600 transition-all group-hover:gap-2 motion-reduce:transition-none"
        >
          新建试卷 <chevron-right :size="16" aria-hidden="true" />
        </div>
      </button>
    </div>

    <!-- 分析 / 动态区域 -->
    <div class="grid grid-cols-1 gap-8 lg:grid-cols-3">
      <div class="rounded-3xl border border-slate-100 bg-white p-8 shadow-sm lg:col-span-2">
        <div class="mb-6 flex items-center justify-between">
          <h3 class="text-lg font-bold text-slate-800">最近动态</h3>
          <button
            type="button"
            aria-label="更多最近动态操作"
            class="hover:text-brand-600 cursor-pointer border-none bg-transparent text-slate-500 transition-colors"
          >
            <more-vertical :size="20" aria-hidden="true" />
          </button>
        </div>
        <div class="space-y-4">
          <div
            v-for="(item, i) in recentActivities"
            :key="i"
            class="flex cursor-pointer items-start rounded-2xl border border-transparent p-4 transition-colors hover:border-slate-100 hover:bg-slate-50"
          >
            <div
              class="mr-4 flex h-10 w-10 shrink-0 items-center justify-center rounded-xl"
              :class="[item.bg, item.color]"
            >
              <component :is="item.icon" :size="20" aria-hidden="true" />
            </div>
            <div class="flex-1">
              <h4 class="text-sm font-bold text-slate-900">{{ item.title }}</h4>
              <p class="text-sm text-slate-500">{{ item.desc }}</p>
            </div>
            <span class="text-xs font-medium text-slate-500">{{ item.time }}</span>
          </div>
        </div>
      </div>

      <!-- AI 余额卡片 -->
      <div class="relative flex flex-col overflow-hidden rounded-3xl bg-slate-900 p-8 text-white">
        <div class="bg-brand-500 absolute top-0 right-0 -mt-16 -mr-16 h-64 w-64 rounded-full opacity-20 blur-3xl"></div>

        <!-- 标题 -->
        <div class="relative z-10 mb-4">
          <div class="flex items-center justify-between">
            <h3 class="text-lg font-bold">AI 余额</h3>
            <button
              type="button"
              aria-label="刷新余额"
              class="flex cursor-pointer items-center gap-1 border-none bg-transparent text-xs text-slate-300 transition-colors hover:text-white"
              :disabled="loadingBalance"
              @click="handleRefreshBalance"
            >
              <refresh-cw :size="12" :class="{ 'animate-spin': loadingBalance }" aria-hidden="true" />
            </button>
          </div>
          <p class="text-sm text-slate-300">{{ balanceStatusText }}</p>
        </div>

        <!-- 余额显示（垂直居中） -->
        <div class="relative z-10 flex flex-1 items-center justify-center">
          <div v-if="balance" class="text-center">
            <div class="text-4xl font-bold tabular-nums">
              ¥{{ balance.totalBalance }} <span class="text-lg font-normal text-slate-300">{{ balance.currency }}</span>
            </div>
            <div class="mt-3 flex justify-center gap-6 text-xs text-slate-300 tabular-nums">
              <span>赠金余额: ¥{{ balance.grantedBalance }}</span>
              <span>充值余额: ¥{{ balance.toppedUpBalance }}</span>
            </div>
          </div>
          <div v-else class="text-center">
            <wallet :size="32" class="mx-auto mb-2 text-slate-400" aria-hidden="true" />
            <p class="text-sm text-slate-300">请先配置 API Key</p>
          </div>
        </div>

        <!-- 按钮 -->
        <button
          type="button"
          class="relative z-10 mt-6 w-full cursor-pointer rounded-xl border border-white/10 bg-white/10 py-3 text-sm font-medium text-white backdrop-blur-md transition-colors hover:bg-white/20"
          @click="openApiKeySettings"
        >
          配置 API Key
        </button>
      </div>
    </div>

    <paper-upload v-model="paperUploadVisible" @success="handleUploadSuccess" />
  </div>
</template>
