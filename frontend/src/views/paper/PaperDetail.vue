<script setup lang="ts">
import { X, Loader2 } from 'lucide-vue-next'
import type { Paper, PaperStructure } from '@/types/paper'
import { getPaperStructure } from '@/api/paper'
import MarkdownRender from '@/components/markdown/MarkdownRender.vue'
import { Grade, Subject } from '@/enums/modules/common'
import { PaperType } from '@/enums/modules/paper'

defineOptions({
  name: 'PaperDetail',
})

const props = defineProps<{
  modelValue: boolean
  paper: Paper | null
}>()

const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void
}>()

const structure = ref<PaperStructure | null>(null)
const loading = ref(false)
const error = ref(false)

const handleClose = () => {
  emit('update:modelValue', false)
}

// 获取某个章节下的试题
const getQuestionsBySection = (sectionId: string | null) => {
  if (!structure.value?.questions) return []
  return structure.value.questions.filter((q) => {
    if (sectionId === null) {
      return !q.sectionId
    }
    return q.sectionId === sectionId
  })
}

// 解析选项 JSON
const parseOptions = (jsonStr?: string) => {
  if (!jsonStr) return []
  try {
    const parsed = JSON.parse(jsonStr)
    return Array.isArray(parsed) ? parsed : []
  } catch {
    return []
  }
}

watch(
  () => props.paper,
  async (val) => {
    if (val && val.id) {
      loading.value = true
      error.value = false
      structure.value = null
      try {
        const res = await getPaperStructure(val.id)
        structure.value = res as unknown as PaperStructure
      } catch (err) {
        console.error(err)
        error.value = true
        ElMessage.error('加载试卷详情失败')
      } finally {
        loading.value = false
      }
    } else {
      structure.value = null
    }
  },
  { immediate: true },
)
</script>

<template>
  <el-dialog
    :model-value="modelValue"
    class="paper-detail-dialog max-h-[90vh]! w-[calc(100%-2rem)]! max-w-5xl!"
    header-class="p-0!"
    body-class="p-0!"
    align-center
    :show-close="false"
    @close="handleClose"
  >
    <!-- 头部 -->
    <template #header>
      <div class="flex shrink-0 items-center justify-between border-b border-slate-100 bg-slate-50 px-6 py-4">
        <div>
          <h3 class="text-lg font-bold text-slate-800">{{ paper?.title }}</h3>
          <p class="text-xs text-slate-500">
            <span v-if="structure?.paper?.year">{{ structure.paper.year }}年</span>
            <span v-if="structure?.paper?.region"> · {{ structure.paper.region }}</span>
            <span v-if="structure?.paper?.grade"> · {{ $formatEnumLabel(Grade.Map, structure.paper.grade) }}</span>
            <span v-if="structure?.paper?.subject">
              · {{ $formatEnumLabel(Subject.Map, structure.paper.subject) }}
            </span>
            <span v-if="structure?.paper?.paperType">
              · {{ $formatEnumLabel(PaperType.Map, structure.paper.paperType) }}
            </span>
          </p>
        </div>
        <button
          class="cursor-pointer border-none bg-transparent text-slate-400 hover:text-slate-600"
          @click="handleClose"
        >
          <x :size="20" />
        </button>
      </div>
    </template>

    <!-- 内容区域 -->
    <div class="relative h-[80vh] overflow-y-auto bg-slate-100 p-4 text-black md:p-8">
      <!-- 加载状态 -->
      <div v-if="loading" class="absolute inset-0 z-10 flex items-center justify-center bg-white/80">
        <div class="flex flex-col items-center gap-2">
          <loader2 :size="32" class="text-brand-600 animate-spin" />
          <span class="text-sm text-slate-500">正在加载试卷...</span>
        </div>
      </div>

      <!-- 错误状态 -->
      <div v-else-if="error" class="flex h-full items-center justify-center text-slate-400">
        <div class="text-center">
          <p class="mb-2">加载失败</p>
          <el-button text type="primary" @click="handleClose">关闭</el-button>
        </div>
      </div>

      <!-- 试卷预览 (A4 样式) -->
      <div
        v-else-if="structure"
        class="mx-auto min-h-[1000px] w-full max-w-[210mm] bg-white p-8 text-base leading-relaxed text-black shadow-lg md:p-[20mm]"
      >
        <!-- 整体内容容器 -->
        <div class="paper-body flex flex-col gap-2">
          <!-- 试卷头部信息 -->
          <div class="flex flex-col gap-4">
            <!-- 试卷主标题 -->
            <h1 class="text-center font-sans text-2xl font-bold">{{ structure.paper.title }}</h1>

            <!-- 试卷副标题/信息 -->
            <div v-if="structure.paper.duration || structure.paper.fullScore" class="text-center">
              （<span v-if="structure.paper.duration">考试时间 {{ structure.paper.duration }} 分钟</span>
              <span v-if="structure.paper.duration && structure.paper.fullScore">&nbsp;&nbsp;</span>
              <span v-if="structure.paper.fullScore">满分 {{ structure.paper.fullScore }} 分</span>）
            </div>
          </div>

          <!-- 遍历章节 -->
          <div v-for="section in structure.sections" :key="section.id" class="flex flex-col gap-2">
            <!-- 章节标题 -->
            <h2 v-if="section.name">{{ section.name }}</h2>

            <!-- 章节材料 -->
            <div v-if="section.material">
              <markdown-render
                :content="section.material"
                theme="black"
                class="prose-p:my-0 prose-table:my-0 prose-img:my-0 indent-8"
              />
            </div>

            <!-- 章节题目 -->
            <div class="flex flex-col gap-2">
              <div v-for="question in getQuestionsBySection(section.id)" :key="question.id" class="group relative">
                <div class="flex items-start">
                  <!-- 题号 -->
                  <span v-if="question.questionNo" class="shrink-0 text-base leading-relaxed">
                    {{ question.questionNo }}.
                  </span>
                  <div class="flex grow flex-col">
                    <!-- 题干（分值拼在前面） -->
                    <markdown-render
                      :content="question.score ? `（${question.score}分）${question.stem}` : question.stem"
                      theme="black"
                      class="prose-p:my-0 prose-table:my-0 prose-img:my-0"
                    />
                    <!-- 选项 -->
                    <div v-if="question.options" class="grid grid-cols-1 gap-x-8 sm:grid-cols-2 lg:grid-cols-4">
                      <div v-for="(opt, optIndex) in parseOptions(question.options)" :key="optIndex">
                        <div class="block w-full pl-[1.25em] -indent-[1.25em] wrap-break-word">
                          <markdown-render
                            :content="opt.key ? `${opt.key}. ${opt.content}` : opt.content"
                            disable-list
                            theme="black"
                          />
                        </div>
                      </div>
                    </div>
                  </div>
                </div>
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>
  </el-dialog>
</template>

<style lang="scss" scoped>
// 试卷正文字体：英文 Times New Roman，中文宋体（跨平台 fallback）
.paper-body {
  font-family:
    'Times New Roman',
    Times,
    'Songti SC',
    // macOS 宋体
    'STSong',
    // macOS 华文宋体
    SimSun,
    // Windows 宋体
    'Noto Serif CJK SC',
    // Linux 思源宋体
    serif;
}

// 试卷主标题：黑体
.paper-title {
  font-family:
    'Heiti SC',
    // macOS 黑体
    'STHeiti',
    // macOS 华文黑体
    SimHei,
    // Windows 黑体
    'Noto Sans CJK SC',
    // Linux 思源黑体
    sans-serif;
}
</style>
