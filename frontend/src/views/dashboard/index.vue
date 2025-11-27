<script setup lang="ts">
import { useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { UploadCloud, ChevronRight, Library, FileText, MoreVertical, BrainCircuit, Plus } from 'lucide-vue-next'

defineOptions({
  name: 'DashboardIndex',
})

const router = useRouter()
const authStore = useAuthStore()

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
  // TODO: Implement upload modal logic
  console.log('Open upload modal')
}
</script>

<template>
  <div class="max-w-6xl mx-auto pt-8 px-6 pb-20 animate-slide-up">
    <header class="mb-12">
      <h1 class="text-3xl font-bold text-slate-900 mb-2 tracking-tight">
        早上好, <span class="text-brand-600">{{ userNickname }}</span>
      </h1>
      <p class="text-slate-500">
        您的智能备课工作台已就绪。DeepSeek 智脑为您处理了
        <span class="font-medium text-slate-900">12</span> 道新试题。
      </p>
    </header>

    <!-- 快捷操作网格 -->
    <div class="grid grid-cols-1 md:grid-cols-3 gap-6 mb-12">
      <!-- 操作卡片 1: 上传 -->
      <button
        class="group relative h-64 bg-gradient-to-br from-brand-600 to-brand-700 rounded-3xl shadow-lg hover:shadow-xl hover:-translate-y-1 transition-all duration-300 text-left overflow-hidden p-8 flex flex-col justify-between border-none cursor-pointer"
        @click="openUploadModal"
      >
        <div
          class="absolute top-0 right-0 w-48 h-48 bg-white opacity-10 rounded-full -mr-16 -mt-16 blur-2xl group-hover:scale-150 transition-transform duration-700"
        ></div>
        <div class="relative z-10">
          <div
            class="w-12 h-12 bg-white/20 backdrop-blur-md rounded-2xl flex items-center justify-center text-white mb-4 shadow-inner"
          >
            <upload-cloud :size="24" />
          </div>
          <h3 class="text-2xl font-bold text-white mb-2">智能导入</h3>
          <p class="text-brand-100 text-sm font-medium leading-relaxed">
            拖拽上传整卷 PDF 或图片。<br />OCR + DeepSeek 批量解析。
          </p>
        </div>
        <div class="relative z-10 flex items-center text-white text-sm font-semibold group-hover:gap-2 transition-all">
          开始导入 <chevron-right :size="16" />
        </div>
      </button>

      <!-- 操作卡片 2: 题库 -->
      <button
        class="group relative h-64 bg-white rounded-3xl shadow-sm border border-slate-200 hover:border-blue-200 hover:shadow-xl hover:-translate-y-1 transition-all duration-300 text-left overflow-hidden p-8 flex flex-col justify-between cursor-pointer"
        @click="navigateTo('/bank')"
      >
        <div
          class="absolute top-0 right-0 w-32 h-32 bg-blue-50 rounded-full -mr-10 -mt-10 group-hover:scale-150 transition-transform duration-500 opacity-60"
        ></div>
        <div class="relative z-10">
          <div class="w-12 h-12 bg-blue-100 rounded-2xl flex items-center justify-center text-blue-600 mb-4">
            <library :size="24" />
          </div>
          <h3 class="text-2xl font-bold text-slate-900 mb-2">资源题库</h3>
          <p class="text-slate-500 text-sm leading-relaxed">
            管理您的 2,450+ 精选试题资源。<br />支持编辑、打标、查重。
          </p>
        </div>
        <div
          class="relative z-10 flex items-center text-blue-600 text-sm font-semibold group-hover:gap-2 transition-all"
        >
          进入题库 <chevron-right :size="16" />
        </div>
      </button>

      <!-- 操作卡片 3: 组卷 -->
      <button
        class="group relative h-64 bg-white rounded-3xl shadow-sm border border-slate-200 hover:border-green-200 hover:shadow-xl hover:-translate-y-1 transition-all duration-300 text-left overflow-hidden p-8 flex flex-col justify-between cursor-pointer"
        @click="navigateTo('/studio')"
      >
        <div
          class="absolute top-0 right-0 w-32 h-32 bg-green-50 rounded-full -mr-10 -mt-10 group-hover:scale-150 transition-transform duration-500 opacity-60"
        ></div>
        <div class="relative z-10">
          <div class="w-12 h-12 bg-green-100 rounded-2xl flex items-center justify-center text-green-600 mb-4">
            <file-text :size="24" />
          </div>
          <h3 class="text-2xl font-bold text-slate-900 mb-2">试卷工坊</h3>
          <p class="text-slate-500 text-sm leading-relaxed">可视化组卷。<br />拖拽排版，一键导出 Word/PDF。</p>
        </div>
        <div
          class="relative z-10 flex items-center text-green-600 text-sm font-semibold group-hover:gap-2 transition-all"
        >
          新建试卷 <chevron-right :size="16" />
        </div>
      </button>
    </div>

    <!-- 分析 / 动态区域 -->
    <div class="grid grid-cols-1 lg:grid-cols-3 gap-8">
      <div class="lg:col-span-2 bg-white rounded-3xl p-8 border border-slate-100 shadow-sm">
        <div class="flex items-center justify-between mb-6">
          <h3 class="text-lg font-bold text-slate-800">最近动态</h3>
          <button
            class="text-slate-400 hover:text-brand-600 transition-colors bg-transparent border-none cursor-pointer"
          >
            <more-vertical :size="20" />
          </button>
        </div>
        <div class="space-y-4">
          <div
            v-for="(item, i) in recentActivities"
            :key="i"
            class="flex items-start p-4 rounded-2xl hover:bg-slate-50 transition-colors cursor-pointer border border-transparent hover:border-slate-100"
          >
            <div
              class="w-10 h-10 rounded-xl flex items-center justify-center mr-4 shrink-0"
              :class="[item.bg, item.color]"
            >
              <component :is="item.icon" :size="20" />
            </div>
            <div class="flex-1">
              <h4 class="text-sm font-bold text-slate-900">{{ item.title }}</h4>
              <p class="text-sm text-slate-500">{{ item.desc }}</p>
            </div>
            <span class="text-xs text-slate-400 font-medium">{{ item.time }}</span>
          </div>
        </div>
      </div>

      <div class="bg-slate-900 rounded-3xl p-8 text-white flex flex-col justify-between relative overflow-hidden">
        <div class="absolute top-0 right-0 w-64 h-64 bg-brand-500 opacity-20 rounded-full blur-3xl -mr-16 -mt-16"></div>
        <div class="relative z-10">
          <h3 class="text-lg font-bold mb-1">系统状态</h3>
          <p class="text-slate-400 text-sm mb-6">所有服务运行正常</p>

          <div class="space-y-5">
            <div>
              <div class="flex justify-between text-xs mb-2 text-slate-300">
                <span class="flex items-center gap-1"><library :size="12" /> 存储空间</span>
                <span>75%</span>
              </div>
              <div class="w-full bg-slate-700 rounded-full h-1.5">
                <div class="bg-brand-400 h-1.5 rounded-full transition-all duration-1000" style="width: 75%"></div>
              </div>
            </div>
            <div>
              <div class="flex justify-between text-xs mb-2 text-slate-300">
                <span class="flex items-center gap-1"><brain-circuit :size="12" /> AI 算力配额</span>
                <span>90%</span>
              </div>
              <div class="w-full bg-slate-700 rounded-full h-1.5">
                <div class="bg-green-400 h-1.5 rounded-full transition-all duration-1000" style="width: 90%"></div>
              </div>
            </div>
          </div>
        </div>

        <button
          class="mt-8 w-full py-3 bg-white/10 hover:bg-white/20 backdrop-blur-md rounded-xl text-sm font-medium transition-colors border border-white/10 relative z-10 cursor-pointer text-white"
        >
          系统设置
        </button>
      </div>
    </div>
  </div>
</template>
