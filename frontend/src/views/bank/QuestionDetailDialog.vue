<script setup lang="ts">
import {
  X,
  CheckCircle2,
  Layers,
  BookOpen,
  ShoppingBag,
  SquarePen,
  Eye,
  Info,
  PencilLine,
} from 'lucide-vue-next'
import MarkdownRender from '@/components/markdown/MarkdownRender.vue'
import QuestionEditForm from './QuestionEditForm.vue'
import type { QuestionBankItem, QuestionEditSaveResult, QuestionGroup, QuestionUsage } from '@/types/question'

interface QuestionEditFormInstance {
  isDirty: boolean
  uploadingField: string | null
  submit: (strategy?: 'in-place' | 'clone') => Promise<QuestionEditSaveResult | null>
}
import { Grade, Subject } from '@/enums/modules/common'
import { ContextType, DifficultyLevel, QuestionType, ThinkingLevel } from '@/enums/modules/question'
import { PaperType } from '@/enums/modules/paper'
import { usePaperStore } from '@/stores/paper'
import { getQuestionGroup, getQuestionUsage } from '@/api/question-bank'
import {
  formatCognitiveLabel,
  parseCoreCompetencies,
  parseQuestionOptions,
  parseScoringRubric,
} from '@/utils/question'

defineOptions({
  name: 'QuestionDetailDialog',
})

const props = withDefaults(
  defineProps<{
    modelValue: boolean
    question?: QuestionBankItem | null
    group?: QuestionGroup | null
    initialMode?: 'view' | 'edit'
    /** 组卷页传入当前可编辑试卷 ID，用于检测此题是否还被其他试卷共享引用 */
    composePaperId?: string
    /** 是否展示底部入篮按钮（题库页展示，组卷页隐藏） */
    showBasketActions?: boolean
  }>(),
  {
    question: null,
    group: null,
    initialMode: 'view',
    composePaperId: '',
    showBasketActions: true,
  },
)

const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void
  (e: 'updated', result: QuestionEditSaveResult): void
}>()

const paperStore = usePaperStore()

const isEditing = ref(false)
const previewMode = ref(false)
const savingStrategy = ref<'in-place' | 'clone' | null>(null)
const saving = computed(() => savingStrategy.value !== null)
const togglingGroupBasket = ref(false)
const questionUsage = ref<QuestionUsage | null>(null)
const editFormRef = ref<QuestionEditFormInstance | null>(null)

const isSharedWithOtherPapers = computed(
  () => Boolean(props.composePaperId && questionUsage.value && questionUsage.value.otherPaperCount > 0),
)

const loadQuestionUsage = async () => {
  if (!props.composePaperId || !props.question?.id || props.group) {
    questionUsage.value = null
    return
  }
  try {
    questionUsage.value = await getQuestionUsage(props.question.id, props.composePaperId)
  } catch {
    questionUsage.value = null
  }
}

const handleToggleGroupBasket = async () => {
  const groupId = props.question?.groupId
  if (!groupId || togglingGroupBasket.value) return
  if (paperStore.hasGroup(groupId)) {
    paperStore.removeGroup(groupId)
    ElMessage.info('已将整道情境大题移出试题篮')
    return
  }
  togglingGroupBasket.value = true
  try {
    const groupData = await getQuestionGroup(groupId)
    paperStore.addGroup(groupData)
  } catch {
    ElMessage.error('加载完整大题信息失败')
  } finally {
    togglingGroupBasket.value = false
  }
}

const canEditQuestion = computed(() => Boolean(props.question && !props.group))
const isFormDirty = computed(() => Boolean(isEditing.value && editFormRef.value?.isDirty))

watch(
  () => [props.modelValue, props.question?.id, props.initialMode] as const,
  ([visible]) => {
    if (visible) {
      isEditing.value = Boolean(props.question && !props.group && props.initialMode === 'edit')
      previewMode.value = false
      if (isEditing.value) {
        void loadQuestionUsage()
      } else {
        questionUsage.value = null
      }
    } else {
      isEditing.value = false
      previewMode.value = false
      questionUsage.value = null
    }
  },
)

watch(isEditing, (editing) => {
  if (editing && props.modelValue) {
    void loadQuestionUsage()
  }
})

const confirmDiscardIfDirty = async (): Promise<boolean> => {
  if (!isFormDirty.value) return true
  try {
    await ElMessageBox.confirm('当前试题有尚未保存的修改，确定放弃更改吗？', '放弃未保存的修改', {
      type: 'warning',
      confirmButtonText: '放弃修改',
      cancelButtonText: '继续编辑',
      confirmButtonClass: 'el-button--danger',
    })
    return true
  } catch {
    return false
  }
}

const requestClose = async () => {
  if (saving.value) return
  const ok = await confirmDiscardIfDirty()
  if (!ok) return
  emit('update:modelValue', false)
}

const handleBeforeClose = (done: () => void) => {
  if (saving.value) return
  void confirmDiscardIfDirty().then((ok) => {
    if (ok) {
      done()
    }
  })
}

const handleEnterEdit = () => {
  if (!canEditQuestion.value) return
  isEditing.value = true
  previewMode.value = false
}

const handleCancelEdit = async () => {
  if (saving.value) return
  const ok = await confirmDiscardIfDirty()
  if (!ok) return
  isEditing.value = false
  previewMode.value = false
}

const handleSaveEdit = async (strategy: 'in-place' | 'clone' = 'in-place') => {
  if (!editFormRef.value || saving.value) return
  savingStrategy.value = strategy
  try {
    const result = await editFormRef.value.submit(strategy)
    if (!result) return
    if (result.strategy === 'clone') {
      ElMessage.success('已仅将本题另存为新题并替换本卷，原卷与其他小题不受影响')
    } else {
      ElMessage.success(result.groupPatch ? '已同步勘误试题及所属大题' : '试题修改已保存')
    }
    emit('updated', result)
    isEditing.value = false
    previewMode.value = false
  } catch {
    // 统一请求拦截器已给出错误提示
  } finally {
    savingStrategy.value = null
  }
}

const questionRubric = computed(() => parseScoringRubric(props.question?.scoringRubric))
const questionOptions = computed(() => parseQuestionOptions(props.question?.options))
const questionCompetencies = computed(() => parseCoreCompetencies(props.question?.coreCompetencies))
const hasAnswerSection = computed(() => {
  const q = props.question
  if (!q) return false
  return Boolean(q.answer || questionRubric.value.length > 0 || q.analysis)
})

const questionMetaRows = computed(() => {
  const q = props.question
  if (!q) return []
  const rows: Array<{ label: string; value: string; mono?: boolean }> = []
  if (q.questionType) {
    rows.push({ label: '题型', value: QuestionType.Map[q.questionType]?.label || q.questionType })
  }
  const subjectGrade = [
    q.subject ? Subject.Map[q.subject]?.label : '',
    q.grade ? Grade.Map[q.grade]?.label : '',
  ]
    .filter(Boolean)
    .join(' · ')
  if (subjectGrade) {
    rows.push({ label: '学科年级', value: subjectGrade })
  }
  if (q.difficultyLevel || q.difficultyValue != null) {
    const diffLabel = q.difficultyLevel ? DifficultyLevel.Map[q.difficultyLevel]?.label || q.difficultyLevel : ''
    const pText = q.difficultyValue != null ? `P=${q.difficultyValue}` : ''
    rows.push({ label: '难度', value: [diffLabel, pText].filter(Boolean).join(' · '), mono: q.difficultyValue != null })
  }
  if (q.cognitiveLevel) {
    rows.push({ label: '认知水平', value: formatCognitiveLabel(q.cognitiveLevel) })
  }
  if (q.thinkingLevel) {
    rows.push({ label: '思维层级', value: ThinkingLevel.Map[q.thinkingLevel]?.label || q.thinkingLevel })
  }
  if (q.contextType) {
    rows.push({ label: '情境类型', value: ContextType.Map[q.contextType]?.label || q.contextType })
  }
  if (q.recommendedScore != null) {
    rows.push({ label: '建议分值', value: `${q.recommendedScore} 分`, mono: true })
  }
  const source = [
    q.sourceYear,
    q.sourceRegion,
    q.sourcePaperType ? PaperType.Map[q.sourcePaperType]?.label : '',
  ]
    .filter((v): v is string => Boolean(v && v !== '-'))
    .join(' · ')
  if (source) {
    rows.push({ label: '来源', value: source })
  }
  return rows
})

const groupMetaRows = computed(() => {
  const g = props.group
  if (!g) return []
  const rows: Array<{ label: string; value: string }> = []
  const subjectGrade = [
    g.subject ? Subject.Map[g.subject]?.label : '',
    g.grade ? Grade.Map[g.grade]?.label : '',
  ]
    .filter(Boolean)
    .join(' · ')
  if (subjectGrade) {
    rows.push({ label: '学科年级', value: subjectGrade })
  }
  if (g.contextType) {
    rows.push({ label: '情境类型', value: ContextType.Map[g.contextType]?.label || g.contextType })
  }
  rows.push({ label: '包含子题', value: `${g.subQuestions?.length || 0} 问` })
  const source = [
    g.sourceYear,
    g.sourceRegion,
    g.sourcePaperType ? PaperType.Map[g.sourcePaperType]?.label : '',
  ]
    .filter((v): v is string => Boolean(v && v !== '-'))
    .join(' · ')
  if (source) {
    rows.push({ label: '来源', value: source })
  }
  return rows
})
</script>

<template>
  <el-dialog
    :model-value="modelValue"
    class="question-detail-dialog w-[calc(100%-2rem)]! max-w-5xl!"
    header-class="p-0! shrink-0"
    body-class="p-0! flex-1 min-h-0 overflow-hidden"
    footer-class="p-0! shrink-0"
    align-center
    append-to-body
    :show-close="false"
    :close-on-click-modal="!isEditing"
    :before-close="handleBeforeClose"
    @update:model-value="(val: boolean) => emit('update:modelValue', val)"
  >
    <template #header>
      <div class="flex items-center justify-between gap-4 border-b border-slate-100 bg-white px-6 py-4">
        <div class="flex min-w-0 items-center gap-2">
          <layers v-if="group" :size="17" class="shrink-0 text-slate-500" aria-hidden="true" />
          <pencil-line v-else-if="isEditing" :size="17" class="shrink-0 text-slate-600" aria-hidden="true" />
          <book-open v-else :size="17" class="shrink-0 text-slate-500" aria-hidden="true" />
          <h3 class="truncate text-base font-semibold text-slate-900">
            {{ group ? `大题详情 · ${group.title}` : isEditing ? '编辑试题' : '试题详情' }}
          </h3>
        </div>

        <div class="flex shrink-0 items-center gap-2.5">
          <!-- 编辑态顶部：编辑 / 实时预览分段切换 -->
          <div
            v-if="isEditing"
            role="tablist"
            aria-label="编辑模式切换"
            class="inline-flex items-center rounded-lg border border-slate-200 bg-slate-50 p-0.5 text-xs"
          >
            <button
              type="button"
              role="tab"
              :aria-selected="!previewMode"
              class="inline-flex cursor-pointer items-center gap-1 rounded-md border-none px-2.5 py-1 font-medium transition-colors focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-600"
              :class="!previewMode ? 'bg-white text-slate-900 shadow-2xs' : 'bg-transparent text-slate-500 hover:text-slate-700'"
              @click="previewMode = false"
            >
              <pencil-line :size="12" aria-hidden="true" />
              <span>编辑</span>
            </button>
            <button
              type="button"
              role="tab"
              :aria-selected="previewMode"
              class="inline-flex cursor-pointer items-center gap-1 rounded-md border-none px-2.5 py-1 font-medium transition-colors focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-600"
              :class="previewMode ? 'bg-white text-slate-900 shadow-2xs' : 'bg-transparent text-slate-500 hover:text-slate-700'"
              @click="previewMode = true"
            >
              <eye :size="12" aria-hidden="true" />
              <span>实时预览</span>
            </button>
          </div>

          <button
            type="button"
            aria-label="关闭弹窗"
            class="flex min-h-7 min-w-7 shrink-0 cursor-pointer items-center justify-center rounded-md border-none bg-transparent text-slate-400 transition-colors hover:bg-slate-100 hover:text-slate-600 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-600"
            @click="requestClose"
          >
            <x :size="18" aria-hidden="true" />
          </button>
        </div>
      </div>
    </template>

    <!-- 编辑态：原地双栏表单 -->
    <question-edit-form
      v-if="isEditing && question && !group"
      ref="editFormRef"
      :question="question"
      :preview-mode="previewMode"
    />

    <!-- 阅读态：双栏主体（左纯白文档阅读流 + 右浅灰属性侧栏） -->
    <div v-else class="flex h-full min-h-0 flex-col overflow-y-auto md:flex-row md:overflow-hidden">
      <!-- 情境大题视图 -->
      <template v-if="group">
        <div class="min-w-0 flex-1 bg-white px-6 py-6 md:overflow-y-auto md:px-8">
          <section v-if="group.sharedMaterial">
            <h4 class="text-sm font-semibold text-slate-800">共享背景材料</h4>
            <div class="shared-material-prose mt-2.5 text-[15px] leading-relaxed text-slate-800">
              <markdown-render :content="group.sharedMaterial" />
            </div>
          </section>

          <section class="mt-7 divide-y divide-slate-100 border-t border-slate-100">
            <article v-for="(sub, idx) in group.subQuestions" :key="sub.id" class="space-y-3 py-5 first:pt-5">
              <div class="flex flex-wrap items-center gap-2 text-xs">
                <span class="font-mono text-sm font-semibold text-slate-900 tabular-nums">
                  第({{ sub.subOrder ?? idx + 1 }})问
                </span>
                <span class="rounded-md bg-slate-100 px-2 py-0.5 font-medium text-slate-800">
                  {{ $formatEnumLabel(QuestionType.Map, sub.questionType) }}
                </span>
                <span v-if="sub.recommendedScore" class="text-slate-600 tabular-nums">
                  {{ sub.recommendedScore }} 分
                </span>
                <span v-if="sub.difficultyLevel" class="text-slate-600">
                  · {{ $formatEnumLabel(DifficultyLevel.Map, sub.difficultyLevel) }}
                </span>
                <span v-if="sub.cognitiveLevel" class="text-slate-600">
                  · {{ formatCognitiveLabel(sub.cognitiveLevel) }}
                </span>
              </div>

              <div v-if="sub.localMaterial" class="text-[15px] leading-relaxed text-slate-900">
                <markdown-render :content="sub.localMaterial" />
              </div>

              <div class="text-[15px] leading-relaxed text-slate-900">
                <markdown-render :content="sub.stem" />
              </div>

              <div v-if="parseQuestionOptions(sub.options).length > 0" class="flex flex-col gap-1.5">
                <div v-for="(opt, oIdx) in parseQuestionOptions(sub.options)" :key="oIdx" class="text-sm text-slate-800">
                  <markdown-render :content="opt.key ? `${opt.key}. ${opt.content}` : opt.content" disable-list />
                </div>
              </div>

              <div
                v-if="sub.answer || parseScoringRubric(sub.scoringRubric).length > 0 || sub.analysis"
                class="space-y-3 border-t border-slate-100 pt-3 text-sm"
              >
                <div v-if="sub.answer">
                  <div class="mb-1 text-xs font-semibold text-slate-700">参考答案</div>
                  <markdown-render :content="sub.answer" class="text-slate-900" />
                </div>
                <div v-if="parseScoringRubric(sub.scoringRubric).length > 0">
                  <div class="mb-1 text-xs font-semibold text-slate-700">评分标准</div>
                  <div class="divide-y divide-slate-100 border-y border-slate-100">
                    <div
                      v-for="(sp, spIdx) in parseScoringRubric(sub.scoringRubric)"
                      :key="spIdx"
                      class="flex items-start justify-between gap-4 py-2 text-xs"
                    >
                      <span class="text-slate-800">{{ spIdx + 1 }}. {{ sp.point }}</span>
                      <span class="shrink-0 font-mono font-semibold text-slate-800 tabular-nums">+{{ sp.score }} 分</span>
                    </div>
                  </div>
                </div>
                <div v-if="sub.analysis">
                  <div class="mb-1 text-xs font-semibold text-slate-700">试题解析</div>
                  <markdown-render :content="sub.analysis" class="text-slate-800" />
                </div>
              </div>
            </article>
          </section>
        </div>

        <aside
          aria-label="大题命题属性"
          class="w-full shrink-0 border-t border-slate-100 bg-slate-50/70 px-6 py-6 md:w-72 md:overflow-y-auto md:border-t-0 md:border-l lg:w-80"
        >
          <h4 class="text-xs font-semibold tracking-wide text-slate-800">命题属性</h4>
          <dl class="mt-4 space-y-3 text-xs">
            <div v-for="row in groupMetaRows" :key="row.label" class="flex items-baseline justify-between gap-4">
              <dt class="shrink-0 text-slate-500">{{ row.label }}</dt>
              <dd class="text-right font-medium text-slate-900">{{ row.value }}</dd>
            </div>
          </dl>
        </aside>
      </template>

      <!-- 单题详情视图 -->
      <template v-else-if="question">
        <div class="min-w-0 flex-1 bg-white px-6 py-6 md:overflow-y-auto md:px-8">
          <!-- 所属大题背景材料：无左边框，首行缩进两字，与题库卡片标题格式保持一致 -->
          <section v-if="question.sharedMaterial" class="mb-6">
            <div class="flex flex-wrap items-center gap-1.5 text-sm font-semibold text-slate-800">
              <span>所属大题：{{ question.groupTitle || '综合大题' }}</span>
              <span v-if="question.subOrder" class="font-mono text-xs font-medium text-slate-600 tabular-nums">
                第({{ question.subOrder }})问
              </span>
            </div>
            <div class="shared-material-prose mt-2.5 text-[15px] leading-relaxed text-slate-800">
              <markdown-render :content="question.sharedMaterial" />
            </div>
          </section>

          <!-- 题干与选项：存在大题材料时明确标明「题干」并分隔，避免混淆 -->
          <section class="space-y-3" :class="question.sharedMaterial ? 'border-t border-slate-100 pt-5' : ''">
            <h4 v-if="question.sharedMaterial" class="text-xs font-semibold tracking-wide text-slate-700">题干</h4>

            <div v-if="question.localMaterial" class="text-[15px] leading-relaxed text-slate-900">
              <markdown-render :content="question.localMaterial" />
            </div>

            <div class="text-[15px] leading-relaxed text-slate-900">
              <markdown-render :content="question.stem" />
            </div>

            <div v-if="questionOptions.length > 0" class="flex flex-col gap-2 pt-1">
              <div v-for="(opt, idx) in questionOptions" :key="idx" class="pl-[1.25em] -indent-[1.25em] text-sm text-slate-900">
                <markdown-render :content="opt.key ? `${opt.key}. ${opt.content}` : opt.content" disable-list />
              </div>
            </div>
          </section>

          <!-- 参考答案、评分标准与解析：极细分割线 + 清晰小标题 -->
          <section v-if="hasAnswerSection" class="mt-7 space-y-5 border-t border-slate-100 pt-6">
            <div v-if="question.answer">
              <h4 class="mb-1.5 text-xs font-semibold tracking-wide text-slate-700">参考答案</h4>
              <div class="text-sm text-slate-900">
                <markdown-render :content="question.answer" />
              </div>
            </div>

            <div v-if="questionRubric.length > 0">
              <h4 class="mb-2 text-xs font-semibold tracking-wide text-slate-700">评分标准</h4>
              <div class="divide-y divide-slate-100 border-y border-slate-100">
                <div
                  v-for="(sp, idx) in questionRubric"
                  :key="idx"
                  class="flex items-start justify-between gap-4 py-2 text-sm"
                >
                  <span class="text-slate-800">{{ idx + 1 }}. {{ sp.point }}</span>
                  <span class="shrink-0 font-mono text-xs font-semibold text-slate-800 tabular-nums">
                    +{{ sp.score }} 分
                  </span>
                </div>
              </div>
            </div>

            <div v-if="question.analysis">
              <h4 class="mb-1.5 text-xs font-semibold tracking-wide text-slate-700">试题解析</h4>
              <div class="text-sm leading-relaxed text-slate-800">
                <markdown-render :content="question.analysis" />
              </div>
            </div>
          </section>
        </div>

        <!-- 右侧多维命题属性侧栏 -->
        <aside
          aria-label="单题命题属性"
          class="w-full shrink-0 border-t border-slate-100 bg-slate-50/70 px-6 py-6 md:w-72 md:overflow-y-auto md:border-t-0 md:border-l lg:w-80"
        >
          <h4 class="text-xs font-semibold tracking-wide text-slate-800">命题属性</h4>
          <dl class="mt-4 space-y-3 text-xs">
            <div v-for="row in questionMetaRows" :key="row.label" class="flex items-baseline justify-between gap-4">
              <dt class="shrink-0 text-slate-500">{{ row.label }}</dt>
              <dd class="text-right font-medium text-slate-900" :class="row.mono ? 'tabular-nums' : ''">
                {{ row.value }}
              </dd>
            </div>
          </dl>

          <div v-if="questionCompetencies.length > 0" class="mt-5 border-t border-slate-200/70 pt-4">
            <h4 class="text-xs font-semibold tracking-wide text-slate-800">核心素养</h4>
            <div class="mt-2.5 flex flex-wrap gap-1.5">
              <span
                v-for="comp in questionCompetencies"
                :key="comp"
                class="inline-flex items-center rounded-md border border-slate-200/80 bg-white px-2 py-0.5 text-xs text-slate-700"
              >
                {{ comp }}
              </span>
            </div>
          </div>

          <div v-if="(question.knowledgePointNames?.length ?? 0) > 0" class="mt-5 border-t border-slate-200/70 pt-4">
            <h4 class="text-xs font-semibold tracking-wide text-slate-800">关联知识点</h4>
            <div class="mt-2.5 flex flex-wrap gap-1.5">
              <span
                v-for="kp in question.knowledgePointNames || []"
                :key="kp"
                class="inline-flex items-center rounded-md bg-slate-200/70 px-2 py-0.5 text-xs text-slate-800"
              >
                {{ kp }}
              </span>
            </div>
          </div>
        </aside>
      </template>
    </div>

    <template #footer>
      <div class="flex w-full flex-wrap items-center justify-between gap-3 border-t border-slate-100 bg-white px-6 py-3.5">
        <div class="min-w-0 flex-1 text-xs text-slate-500">
          <span v-if="isEditing && isSharedWithOtherPapers" class="inline-flex items-center gap-1.5 text-slate-600">
            <info :size="14" class="shrink-0 text-slate-400" aria-hidden="true" />
            <span class="truncate">
              {{
                questionUsage?.referencedByUploadPaper
                  ? `关联历史上传原卷（另被 ${questionUsage.otherPaperCount} 份试卷引用），默认另存为新题以保护原卷`
                  : `另被 ${questionUsage?.otherPaperCount} 份试卷引用，可另存为新题替换本卷，或同步勘误原题`
              }}
            </span>
          </span>
          <span v-else-if="isEditing && isFormDirty" class="text-slate-400">有尚未保存的修改</span>
        </div>

        <div v-if="isEditing" class="flex shrink-0 items-center gap-2.5">
          <el-button class="detail-footer-btn" :disabled="saving" @click="handleCancelEdit">取消</el-button>
          <template v-if="isSharedWithOtherPapers">
            <el-button
              class="detail-footer-btn"
              plain
              :loading="savingStrategy === 'in-place'"
              :disabled="saving || Boolean(editFormRef?.uploadingField)"
              @click="handleSaveEdit('in-place')"
            >
              同步勘误原题
            </el-button>
            <el-button
              class="detail-footer-btn"
              type="primary"
              :loading="savingStrategy === 'clone'"
              :disabled="saving || Boolean(editFormRef?.uploadingField)"
              @click="handleSaveEdit('clone')"
            >
              另存为新题并替换本卷
            </el-button>
          </template>
          <el-button
            v-else
            class="detail-footer-btn"
            type="primary"
            :loading="saving"
            :disabled="Boolean(editFormRef?.uploadingField)"
            @click="handleSaveEdit('in-place')"
          >
            保存修改
          </el-button>
        </div>

        <div v-else class="flex items-center gap-2.5">
          <el-button class="detail-footer-btn" @click="requestClose">关闭</el-button>
          <el-button v-if="canEditQuestion" class="detail-footer-btn" plain @click="handleEnterEdit">
            <span class="flex items-center gap-1">
              <square-pen :size="15" aria-hidden="true" /> 编辑试题
            </span>
          </el-button>
          <el-button
            v-if="showBasketActions && question && !group && question.groupId"
            class="detail-footer-btn"
            :type="paperStore.hasGroup(question.groupId) ? 'success' : 'primary'"
            :plain="!paperStore.hasGroup(question.groupId)"
            :loading="togglingGroupBasket"
            @click="handleToggleGroupBasket"
          >
            <span v-if="paperStore.hasGroup(question.groupId)" class="flex items-center gap-1">
              <check-circle2 :size="15" aria-hidden="true" /> 整组已入篮
            </span>
            <span v-else class="flex items-center gap-1">
              <layers :size="15" aria-hidden="true" /> 整组入篮
            </span>
          </el-button>
          <el-button
            v-if="showBasketActions && question && !group"
            class="detail-footer-btn"
            :type="paperStore.hasQuestion(question.id) ? 'success' : question.groupId ? 'default' : 'primary'"
            :plain="!paperStore.hasQuestion(question.id)"
            @click="paperStore.toggleQuestion(question)"
          >
            <span v-if="paperStore.hasQuestion(question.id)" class="flex items-center gap-1">
              <check-circle2 :size="15" aria-hidden="true" /> {{ question.groupId ? '单题已入篮' : '已入篮' }}
            </span>
            <span v-else class="flex items-center gap-1">
              <shopping-bag :size="15" aria-hidden="true" /> {{ question.groupId ? '仅加此题' : '加入试题篮' }}
            </span>
          </el-button>
        </div>
      </div>
    </template>
  </el-dialog>
</template>

<style lang="scss">
.question-detail-dialog {
  display: flex !important;
  flex-direction: column;
  max-height: min(88dvh, 860px);

  .el-dialog__body {
    display: flex;
    flex-direction: column;
  }

  /* 仅对纯文字段落应用首行缩进两字符，避免图片段落发生偏移 */
  .shared-material-prose p:not(:has(img)) {
    text-indent: 2em;
  }

  .detail-footer-btn {
    height: 36px !important;
    padding-top: 0 !important;
    padding-bottom: 0 !important;
  }
}
</style>
