<script setup lang="ts">
import { Download, Loader2, X } from 'lucide-vue-next'
import type { Paper, PaperItemView, SubItemOverride } from '@/types/paper'
import { exportPaperDocument, getPaper } from '@/api/paper'
import { saveBlobResponse } from '@/utils/file'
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

const structure = ref<Paper | null>(null)
const loading = ref(false)
const error = ref(false)
const exportingPdf = ref(false)

const handleClose = () => {
  emit('update:modelValue', false)
}

const handleExportPdf = async () => {
  const targetId = structure.value?.id || props.paper?.id
  if (!targetId || exportingPdf.value) return
  const title = structure.value?.title || props.paper?.title || `paper_${targetId}`
  const fallbackName = `${title}-规范试卷.pdf`
  exportingPdf.value = true
  try {
    const response = await exportPaperDocument(targetId, 'paper-pdf')
    saveBlobResponse(response, fallbackName)
    ElMessage.success(`已导出：${fallbackName}`)
  } catch (err) {
    console.error('导出试卷 PDF 失败:', err)
  } finally {
    exportingPdf.value = false
  }
}

// 获取某个章节下的旧版试题
const getQuestionsBySection = (sectionId: string | null) => {
  if (!structure.value?.questions) return []
  return structure.value.questions.filter((q) => {
    if (sectionId === null) {
      return !q.sectionId
    }
    return q.sectionId === sectionId
  })
}

// 获取某个章节下的新版编排项（独立母题与情境题组）
const getItemsBySection = (sectionId: string | null) => {
  if (!structure.value?.items) return []
  return structure.value.items.filter((item) => {
    if (sectionId === null) {
      return !item.sectionId
    }
    return item.sectionId === sectionId
  })
}

// 解析子题微调配置
const parseSubItemOverrides = (
  raw?: PaperItemView['subItemOverrides'],
): Record<string, SubItemOverride | number> => {
  if (!raw) return {}
  if (typeof raw === 'string') {
    try {
      const parsed = JSON.parse(raw)
      return parsed && typeof parsed === 'object' ? parsed : {}
    } catch {
      return {}
    }
  }
  return raw
}

// 过滤掉在试卷中被隐藏的情境题组子题
const getVisibleSubQuestions = (item: PaperItemView) => {
  const subs = item.group?.subQuestions ?? []
  if (subs.length === 0) return []
  const overrides = parseSubItemOverrides(item.subItemOverrides)
  return subs.filter((sub) => {
    const ov = overrides[String(sub.originalSubQuestionId ?? sub.id)]
    return !(ov && typeof ov === 'object' && ov.hidden === true)
  })
}

const getStandaloneKey = (item: PaperItemView, fallbackIdx?: number) =>
  `standalone:${item.id ?? item.questionId ?? item.sortOrder ?? fallbackIdx ?? ''}`

const getSubKey = (item: PaperItemView, subId: string) =>
  `sub:${item.id ?? item.groupId ?? item.sortOrder ?? ''}:${subId}`

// 整卷全局连续题号映射（独立题与题组可见子题统一按 1, 2, 3... 顺延）
const questionNumberMap = computed(() => {
  const map = new Map<string, number>()
  const paper = structure.value
  if (!paper?.items?.length) return map

  let seq = 1
  const orderedItems: PaperItemView[] = []
  const sections = paper.sections ?? []
  for (const section of sections) {
    orderedItems.push(...getItemsBySection(section.id))
  }
  orderedItems.push(...getItemsBySection(null))

  orderedItems.forEach((item, idx) => {
    if (item.itemType === 'GROUP' && item.group) {
      for (const sub of getVisibleSubQuestions(item)) {
        map.set(getSubKey(item, sub.id), seq++)
      }
    } else if (item.question) {
      map.set(getStandaloneKey(item, idx), seq++)
    }
  })

  return map
})

const getStandaloneQuestionNo = (item: PaperItemView, fallbackIdx?: number) =>
  questionNumberMap.value.get(getStandaloneKey(item, fallbackIdx))

const getSubQuestionNo = (item: PaperItemView, subId: string) =>
  questionNumberMap.value.get(getSubKey(item, subId))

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

// 解析卷首“考生注意”多行文本
const examNoticeLines = computed(() => {
  const raw = structure.value?.examNotice
  if (!raw?.trim()) return []
  return raw
    .split(/\r?\n/)
    .map((line) => line.trim())
    .filter(Boolean)
})

const examNoticeHasHeading = computed(() => {
  const first = examNoticeLines.value[0]
  return Boolean(first && (first.startsWith('考生注意') || first.startsWith('注意事项')))
})

watch(
  () => [props.modelValue, props.paper?.id] as const,
  async ([visible, paperId]) => {
    if (!visible) return
    if (paperId) {
      loading.value = true
      error.value = false
      structure.value = null
      try {
        const res = await getPaper(paperId)
        structure.value = res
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
      <div class="flex shrink-0 items-center justify-between gap-3 border-b border-slate-100 bg-slate-50 px-6 py-4">
        <div class="min-w-0">
          <h3 class="truncate text-lg font-bold text-slate-800">{{ structure?.title || paper?.title }}</h3>
          <p class="text-xs text-slate-500">
            <span v-if="structure?.year">{{ structure.year }}年</span>
            <span v-if="structure?.region"> · {{ structure.region }}</span>
            <span v-if="structure?.grade"> · {{ $formatEnumLabel(Grade.Map, structure.grade) }}</span>
            <span v-if="structure?.subject"> · {{ $formatEnumLabel(Subject.Map, structure.subject) }} </span>
            <span v-if="structure?.paperType"> · {{ $formatEnumLabel(PaperType.Map, structure.paperType) }} </span>
          </p>
        </div>
        <div class="flex shrink-0 items-center gap-2.5">
          <el-button
            v-if="structure && !loading && !error"
            type="primary"
            size="small"
            :loading="exportingPdf"
            @click="handleExportPdf"
          >
            <span class="flex items-center gap-1">
              <download :size="14" aria-hidden="true" /> 导出 PDF
            </span>
          </el-button>
          <button
            type="button"
            aria-label="关闭预览"
            class="cursor-pointer border-none bg-transparent text-slate-400 hover:text-slate-600"
            @click="handleClose"
          >
            <x :size="20" aria-hidden="true" />
          </button>
        </div>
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
            <h1 class="text-center font-sans text-2xl font-bold">{{ structure.title }}</h1>

            <!-- 试卷副标题/信息 -->
            <div v-if="structure.duration || structure.fullScore" class="text-center">
              （<span v-if="structure.duration">考试时间 {{ structure.duration }} 分钟</span>
              <span v-if="structure.duration && structure.fullScore">&nbsp;&nbsp;</span>
              <span v-if="structure.fullScore">满分 {{ structure.fullScore }} 分</span>）
            </div>

            <!-- 可选卷首“考生注意” -->
            <div v-if="examNoticeLines.length > 0" class="mt-1 space-y-1 text-sm leading-relaxed text-black">
              <p v-if="!examNoticeHasHeading" class="font-bold">考生注意：</p>
              <p
                v-for="(line, idx) in examNoticeLines"
                :key="idx"
                :class="idx === 0 && examNoticeHasHeading ? 'font-bold' : 'pl-6'"
              >
                {{ line }}
              </p>
            </div>
          </div>

          <!-- 遍历章节 -->
          <div v-for="section in structure.sections" :key="section.id" class="flex flex-col gap-2">
            <!-- 章节标题 -->
            <h2 v-if="section.name">{{ section.name }}</h2>

            <!-- 章节材料 -->
            <div v-if="section.material || section.description">
              <markdown-render
                :content="section.material || section.description || ''"
                theme="black"
                class="prose-p:my-0 prose-p:indent-8 prose-table:my-0 prose-img:my-0"
              />
            </div>

            <!-- 章节题目（优先展示新版 PaperItemView，兼容旧版 PaperQuestion） -->
            <div v-if="getItemsBySection(section.id).length > 0" class="flex flex-col gap-3">
              <div v-for="(item, itemIdx) in getItemsBySection(section.id)" :key="item.id ?? item.sortOrder ?? itemIdx">
                <!-- 情境题组 -->
                <div v-if="item.itemType === 'GROUP' && item.group" class="flex flex-col gap-2">
                  <div v-if="item.group.sharedMaterial || item.group.title" class="min-w-0">
                    <markdown-render
                      :content="item.group.sharedMaterial || item.group.title"
                      theme="black"
                      class="prose-p:my-0 prose-p:indent-8 prose-table:my-0 prose-img:my-0"
                    />
                  </div>
                  <div
                    v-for="sub in getVisibleSubQuestions(item)"
                    :key="sub.id"
                    class="flex flex-col gap-2"
                  >
                    <markdown-render
                      v-if="sub.localMaterial"
                      :content="sub.localMaterial"
                      theme="black"
                      class="prose-p:my-0 prose-p:indent-8 prose-table:my-0 prose-img:my-0"
                    />
                    <div class="flex items-start">
                      <span class="mr-1 shrink-0 text-base leading-relaxed tabular-nums">
                        {{ getSubQuestionNo(item, sub.id) }}.
                      </span>
                      <div class="flex min-w-0 grow flex-col overflow-hidden">
                        <markdown-render
                          :content="sub.stem"
                          theme="black"
                          class="prose-p:my-0 prose-table:my-0 prose-img:my-0"
                        />
                        <div v-if="sub.options" class="flex flex-col">
                          <div v-for="(opt, optIndex) in parseOptions(sub.options)" :key="optIndex">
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

                <!-- 独立母题 -->
                <div v-else-if="item.question" class="flex flex-col gap-2">
                  <markdown-render
                    v-if="item.question.localMaterial"
                    :content="item.question.localMaterial"
                    theme="black"
                    class="prose-p:my-0 prose-p:indent-8 prose-table:my-0 prose-img:my-0"
                  />
                  <div class="flex items-start">
                    <span class="mr-1 shrink-0 text-base leading-relaxed tabular-nums">
                      {{ getStandaloneQuestionNo(item, itemIdx) }}.
                    </span>
                    <div class="flex min-w-0 grow flex-col overflow-hidden">
                      <markdown-render
                        :content="item.question.stem"
                        theme="black"
                        class="prose-p:my-0 prose-table:my-0 prose-img:my-0"
                      />
                      <div v-if="item.question.options" class="flex flex-col">
                        <div v-for="(opt, optIndex) in parseOptions(item.question.options)" :key="optIndex">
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

            <div v-else class="flex flex-col gap-2">
              <div v-for="question in getQuestionsBySection(section.id)" :key="question.id" class="group relative">
                <div class="flex items-start">
                  <!-- 题号 -->
                  <span v-if="question.questionNo" class="shrink-0 text-base leading-relaxed">
                    {{ question.questionNo }}.
                  </span>
                  <div class="flex min-w-0 grow flex-col overflow-hidden">
                    <!-- 题干 -->
                    <markdown-render
                      :content="question.stem"
                      theme="black"
                      class="prose-p:my-0 prose-table:my-0 prose-img:my-0"
                    />
                    <!-- 选项 -->
                    <div v-if="question.options" class="flex flex-col">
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
