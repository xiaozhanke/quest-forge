<script setup lang="ts">
import {
  ImagePlus,
  Table2,
  Lock,
  LockOpen,
  Plus,
  Trash2,
  ArrowUp,
  ArrowDown,
  AlertCircle,
  Loader2,
} from 'lucide-vue-next'
import MarkdownRender from '@/components/markdown/MarkdownRender.vue'
import { fileUpload } from '@/api/file'
import {
  createQuestionV2,
  getCoreCompetencies,
  getKnowledgePointTree,
  getQuestionGroup,
  updateQuestionGroup,
  updateQuestionV2,
} from '@/api/question-bank'
import { getRegionTree } from '@/api/system'
import type { CascaderInstance } from 'element-plus'
import type { RegionOption } from '@/types/region'
import { resolveRegionPath } from '@/utils/region'
import { Grade, Subject } from '@/enums/modules/common'
import {
  CognitiveLevel,
  ContextType,
  DifficultyLevel,
  QuestionType,
  ThinkingLevel,
} from '@/enums/modules/question'
import { PaperType } from '@/enums/modules/paper'
import type {
  CoreCompetency,
  KnowledgePointNode,
  QuestionBankItem,
  QuestionEditSaveResult,
  QuestionGroupSavePayload,
  QuestionSavePayload,
} from '@/types/question'
import {
  inferDifficultyLevelByP,
  normalizeCognitiveLevel,
  parseCoreCompetencies,
  parseQuestionOptions,
  parseScoringRubric,
} from '@/utils/question'

defineOptions({
  name: 'QuestionEditForm',
})

type MarkdownFieldKey = 'sharedMaterial' | 'localMaterial' | 'stem' | 'answer' | 'analysis'

interface EditableOption {
  key: string
  content: string
}

interface EditableRubricRow {
  point: string
  score: number
}

const props = withDefaults(
  defineProps<{
    mode?: 'edit' | 'create'
    question?: QuestionBankItem | null
    previewMode: boolean
    defaultSubject?: string
    defaultGrade?: string
    defaultRegion?: string
    defaultYear?: string
    defaultPaperType?: string
  }>(),
  {
    mode: 'edit',
    question: null,
    defaultSubject: '',
    defaultGrade: '',
    defaultRegion: '',
    defaultYear: '',
    defaultPaperType: '',
  },
)

const isCreateMode = computed(() => props.mode === 'create')
const editableQuestionTypes = computed(() =>
  isCreateMode.value
    ? QuestionType.Options.filter((item) => item.value !== 'COMPOSITE')
    : QuestionType.Options,
)

const MAX_IMAGE_SIZE_BYTES = 5 * 1024 * 1024
const OPTION_TYPE_SET = new Set(['SINGLE_CHOICE', 'MULTIPLE_CHOICE', 'TRUE_FALSE', 'NUMBER_SELECTION'])

const form = reactive({
  // 所属大题（解锁后可改）
  groupTitle: '',
  sharedMaterial: '',
  // 单题内容
  localMaterial: '',
  stem: '',
  answer: '',
  analysis: '',
  // 结构化选项与采分点
  options: [] as EditableOption[],
  rubric: [] as EditableRubricRow[],
  // 右侧多维命题属性
  questionType: '',
  subject: '',
  grade: '',
  difficultyLevel: '',
  difficultyValue: null as number | null,
  cognitiveLevel: '',
  thinkingLevel: '',
  contextType: '',
  recommendedScore: null as number | null,
  sourceYear: '',
  sourceRegion: '',
  sourcePaperType: '',
  coreCompetencies: [] as string[],
  knowledgePointIds: [] as string[],
})

/** 是否解锁编辑所属大题 */
const groupUnlocked = ref(false)
/** 是否展开阶段性补充材料 */
const showLocalMaterial = ref(false)
/** 是否展示选项编辑区（当非选择题但用户手动点击添加选项时开启） */
const forceShowOptions = ref(false)
/** 学科核心素养字典 */
const competencyOptions = ref<CoreCompetency[]>([])
/** 学科知识点树 */
const knowledgeTree = ref<KnowledgePointNode[]>([])
/** 行政区划地区树 */
const regionOptions = ref<RegionOption[]>([])
const selectedRegionPath = ref<number[]>([])
const regionCascaderRef = ref<CascaderInstance>()
const loadingDict = ref(false)

const handleRegionChange = () => {
  const [firstNode] = regionCascaderRef.value?.getCheckedNodes(false) ?? []
  form.sourceRegion = firstNode ? firstNode.pathLabels.join('·') : ''
}

const syncSelectedRegionPath = () => {
  selectedRegionPath.value = resolveRegionPath(regionOptions.value, form.sourceRegion)
}

onMounted(async () => {
  try {
    regionOptions.value = await getRegionTree()
    syncSelectedRegionPath()
  } catch {
    regionOptions.value = []
  }
})
/** 图片上传状态 */
const uploadingField = ref<MarkdownFieldKey | null>(null)
const pendingUploadField = ref<MarkdownFieldKey>('stem')
const imageInputRef = ref<HTMLInputElement | null>(null)

/** 各 Markdown 文本域 DOM 引用，用于光标位置插入图片与表格 */
const textareaRefs = reactive<Record<MarkdownFieldKey, HTMLTextAreaElement | null>>({
  sharedMaterial: null,
  localMaterial: null,
  stem: null,
  answer: null,
  analysis: null,
})

const setTextareaRef = (field: MarkdownFieldKey, el: unknown) => {
  textareaRefs[field] = el instanceof HTMLTextAreaElement ? el : null
}

/** 初始表单快照，用于精确判断未保存改动（isDirty） */
const initialSnapshot = ref('')

const buildSnapshot = () =>
  JSON.stringify({
    groupUnlocked: groupUnlocked.value,
    groupTitle: form.groupTitle,
    sharedMaterial: form.sharedMaterial,
    localMaterial: form.localMaterial,
    stem: form.stem,
    answer: form.answer,
    analysis: form.analysis,
    options: form.options,
    rubric: form.rubric,
    questionType: form.questionType,
    subject: form.subject,
    grade: form.grade,
    difficultyLevel: form.difficultyLevel,
    difficultyValue: form.difficultyValue,
    cognitiveLevel: form.cognitiveLevel,
    thinkingLevel: form.thinkingLevel,
    contextType: form.contextType,
    recommendedScore: form.recommendedScore,
    sourceYear: form.sourceYear,
    sourceRegion: form.sourceRegion,
    sourcePaperType: form.sourcePaperType,
    coreCompetencies: form.coreCompetencies,
    knowledgePointIds: form.knowledgePointIds,
  })

const isDirty = computed(() => initialSnapshot.value !== '' && buildSnapshot() !== initialSnapshot.value)

const hasGroup = computed(() => !isCreateMode.value && Boolean(props.question?.groupId))

const shouldShowOptionsEditor = computed(
  () => OPTION_TYPE_SET.has(form.questionType) || form.options.length > 0 || forceShowOptions.value,
)

/** 合并学科字典与题目已有的自定义核心素养，防止丢失非标准项 */
const mergedCompetencyNames = computed(() => {
  const names = competencyOptions.value.map((item) => item.name)
  const set = new Set(names)
  for (const existing of form.coreCompetencies) {
    if (!set.has(existing)) {
      names.push(existing)
      set.add(existing)
    }
  }
  return names
})

/** 按索引生成默认选项字母（A, B, C...） */
const indexToOptionKey = (idx: number) => String.fromCharCode(65 + idx)

/** 将外部题目对象灌入表单 */
const initFormFromQuestion = (q: QuestionBankItem) => {
  groupUnlocked.value = false
  form.groupTitle = q.groupTitle ?? ''
  form.sharedMaterial = q.sharedMaterial ?? ''
  form.localMaterial = q.localMaterial ?? ''
  showLocalMaterial.value = Boolean(q.localMaterial && q.localMaterial.trim())
  form.stem = q.stem ?? ''
  form.answer = q.answer ?? ''
  form.analysis = q.analysis ?? ''

  const parsedOptions = parseQuestionOptions(q.options)
  form.options = parsedOptions.map((opt, idx) => ({
    key: opt.key?.trim() || indexToOptionKey(idx),
    content: opt.content ?? '',
  }))
  forceShowOptions.value = false

  const parsedRubric = parseScoringRubric(q.scoringRubric)
  form.rubric = parsedRubric.map((row) => ({
    point: row.point,
    score: Number.isFinite(row.score) ? row.score : 1,
  }))

  form.questionType = q.questionType || 'SINGLE_CHOICE'
  form.subject = q.subject || ''
  form.grade = q.grade || ''
  form.difficultyLevel = q.difficultyLevel || ''
  const numericP = q.difficultyValue != null && q.difficultyValue !== '' ? Number(q.difficultyValue) : null
  form.difficultyValue = numericP != null && Number.isFinite(numericP) ? numericP : null
  form.cognitiveLevel = normalizeCognitiveLevel(q.cognitiveLevel)
  form.thinkingLevel = q.thinkingLevel || ''
  form.contextType = q.contextType || ''
  form.recommendedScore =
    q.recommendedScore != null && Number.isFinite(Number(q.recommendedScore)) ? Number(q.recommendedScore) : null
  form.sourceYear = q.sourceYear ?? ''
  form.sourceRegion = q.sourceRegion ?? ''
  syncSelectedRegionPath()
  form.sourcePaperType = q.sourcePaperType || ''
  form.coreCompetencies = parseCoreCompetencies(q.coreCompetencies)
  form.knowledgePointIds = (q.knowledgePointIds ?? []).map((id) => String(id))

  initialSnapshot.value = buildSnapshot()
}

/** 按题型推断默认分值（新建模式使用） */
const inferDefaultScoreByType = (type: string): number => {
  if (type === 'SINGLE_CHOICE' || type === 'TRUE_FALSE' || type === 'FILL_IN_THE_BLANK') return 2
  if (type === 'MULTIPLE_CHOICE' || type === 'NUMBER_SELECTION') return 3
  return 6
}

/** 初始化新建试题空白表单（自动带入当前试卷的学科、年级与来源） */
const initEmptyForm = () => {
  groupUnlocked.value = false
  form.groupTitle = ''
  form.sharedMaterial = ''
  form.localMaterial = ''
  showLocalMaterial.value = false
  form.stem = ''
  form.answer = ''
  form.analysis = ''
  form.questionType = 'SINGLE_CHOICE'
  form.options = [
    { key: 'A', content: '' },
    { key: 'B', content: '' },
    { key: 'C', content: '' },
    { key: 'D', content: '' },
  ]
  forceShowOptions.value = false
  form.rubric = []
  form.subject = props.defaultSubject || ''
  form.grade = props.defaultGrade || ''
  form.difficultyLevel = 'MEDIUM'
  form.difficultyValue = null
  form.cognitiveLevel = ''
  form.thinkingLevel = ''
  form.contextType = ''
  form.recommendedScore = inferDefaultScoreByType(form.questionType)
  form.sourceYear = props.defaultYear || String(new Date().getFullYear())
  form.sourceRegion = props.defaultRegion || ''
  syncSelectedRegionPath()
  form.sourcePaperType = props.defaultPaperType || ''
  form.coreCompetencies = []
  form.knowledgePointIds = []
  initialSnapshot.value = buildSnapshot()
}

/** 新建模式下切换题型时联动默认分值与默认选项 */
const handleQuestionTypeChange = (nextType: string) => {
  if (!isCreateMode.value) return
  form.recommendedScore = inferDefaultScoreByType(nextType)
  if ((nextType === 'SINGLE_CHOICE' || nextType === 'MULTIPLE_CHOICE') && form.options.length === 0) {
    form.options = [
      { key: 'A', content: '' },
      { key: 'B', content: '' },
      { key: 'C', content: '' },
      { key: 'D', content: '' },
    ]
  }
}

/** 对外暴露：重置为新建空白态并加载默认学科字典 */
const resetCreateForm = () => {
  initEmptyForm()
  void loadSubjectDictionaries(form.subject)
}

/** 按学科加载核心素养与知识点树 */
const loadSubjectDictionaries = async (subject: string) => {
  if (!subject) {
    competencyOptions.value = []
    knowledgeTree.value = []
    return
  }
  loadingDict.value = true
  try {
    const [comps, tree] = await Promise.all([getCoreCompetencies(subject), getKnowledgePointTree(subject)])
    competencyOptions.value = comps || []
    knowledgeTree.value = tree || []
  } catch {
    competencyOptions.value = []
    knowledgeTree.value = []
  } finally {
    loadingDict.value = false
  }
}

watch(
  () => [props.mode, props.question] as const,
  ([mode, q]) => {
    if (mode === 'create') {
      initEmptyForm()
      void loadSubjectDictionaries(form.subject)
      return
    }
    if (!q) return
    initFormFromQuestion(q)
    void loadSubjectDictionaries(q.subject || '')
  },
  { immediate: true },
)

/** 切换学科时刷新字典并清理跨学科残留关联 */
const handleSubjectChange = (newSubject: string) => {
  const prevSubject = isCreateMode.value ? '' : (props.question?.subject ?? '')
  if (newSubject !== prevSubject) {
    if (form.knowledgePointIds.length > 0 || form.coreCompetencies.length > 0) {
      form.knowledgePointIds = []
      form.coreCompetencies = []
      ElMessage.info('已切换学科，请重新选择对应的核心素养与关联知识点')
    }
  }
  void loadSubjectDictionaries(newSubject)
}

/** 修改难度系数 P 值时自动联动推荐难度等级 */
const handleDifficultyValueChange = (val: number | undefined) => {
  if (val == null || !Number.isFinite(val)) {
    form.difficultyValue = null
    return
  }
  const clamped = Math.min(1, Math.max(0, Number(val.toFixed(2))))
  form.difficultyValue = clamped
  form.difficultyLevel = inferDifficultyLevelByP(clamped)
}

/** 解锁 / 恢复锁定所属大题编辑 */
const handleToggleGroupLock = () => {
  if (groupUnlocked.value) {
    // 恢复锁定时还原所属大题原值，避免无意提交脏数据
    form.groupTitle = props.question?.groupTitle ?? ''
    form.sharedMaterial = props.question?.sharedMaterial ?? ''
    groupUnlocked.value = false
  } else {
    groupUnlocked.value = true
  }
}

/** 切换某个核心素养选中态 */
const toggleCompetency = (name: string) => {
  const idx = form.coreCompetencies.indexOf(name)
  if (idx > -1) {
    form.coreCompetencies.splice(idx, 1)
  } else {
    form.coreCompetencies.push(name)
  }
}

/** 在对应文本框光标位置插入文本片段 */
const insertSnippetAtCursor = (field: MarkdownFieldKey, snippet: string) => {
  const el = textareaRefs[field]
  const current = form[field] || ''
  if (!el) {
    form[field] = current ? `${current}\n${snippet}` : snippet
    return
  }
  const start = el.selectionStart ?? current.length
  const end = el.selectionEnd ?? current.length
  const before = current.slice(0, start)
  const after = current.slice(end)
  const needLeadingBreak = before.length > 0 && !before.endsWith('\n')
  const needTrailingBreak = after.length > 0 && !after.startsWith('\n')
  const wrapped = `${needLeadingBreak ? '\n' : ''}${snippet}${needTrailingBreak ? '\n' : ''}`
  form[field] = `${before}${wrapped}${after}`
  void nextTick(() => {
    const caret = before.length + wrapped.length
    el.focus()
    el.setSelectionRange(caret, caret)
  })
}

/** 触发对应字段的本地图片选择 */
const triggerImageUpload = (field: MarkdownFieldKey) => {
  if (uploadingField.value) return
  pendingUploadField.value = field
  if (imageInputRef.value) {
    imageInputRef.value.value = ''
    imageInputRef.value.click()
  }
}

/** 上传图片并插入 Markdown 语法 */
const uploadAndInsertImage = async (field: MarkdownFieldKey, file: File) => {
  if (!file.type.startsWith('image/')) {
    ElMessage.warning('仅支持上传 PNG、JPG、GIF、WebP 等图片文件')
    return
  }
  if (file.size > MAX_IMAGE_SIZE_BYTES) {
    ElMessage.warning('单张配图大小不能超过 5MB')
    return
  }
  uploadingField.value = field
  try {
    const result = await fileUpload(file)
    const imageUrl = result?.url || (result?.id ? `/api/files/${result.id}` : '')
    if (!imageUrl) {
      ElMessage.error('图片上传未返回访问路径，请稍后重试')
      return
    }
    insertSnippetAtCursor(field, `![配图](${imageUrl})`)
    ElMessage.success('配图已插入')
  } catch {
    // 统一错误拦截器已提示
  } finally {
    uploadingField.value = null
  }
}

const handleImageFileChange = async (event: Event) => {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file) return
  await uploadAndInsertImage(pendingUploadField.value, file)
}

/** 文本域支持直接 Ctrl+V / Cmd+V 粘贴截图自动上传 */
const handleTextareaPaste = async (field: MarkdownFieldKey, event: ClipboardEvent) => {
  const items = event.clipboardData?.items
  if (!items) return
  for (const item of Array.from(items)) {
    if (item.kind === 'file' && item.type.startsWith('image/')) {
      const file = item.getAsFile()
      if (file) {
        event.preventDefault()
        await uploadAndInsertImage(field, file)
        return
      }
    }
  }
}

/** 插入标准 3×3 Markdown 表格骨架 */
const handleInsertTable = (field: MarkdownFieldKey) => {
  const template = [
    '| 项目 | 条件 1 | 条件 2 |',
    '| --- | --- | --- |',
    '| 数据 1 |  |  |',
    '| 数据 2 |  |  |',
  ].join('\n')
  insertSnippetAtCursor(field, template)
}

// ================= 选项结构化编辑 =================

/** 重排标准字母选项编号（保留编号选填等自定义符号） */
const reindexStandardOptions = () => {
  const isAllLetterKeys = form.options.every((opt) => /^[A-Z]$/.test(opt.key.trim()))
  if (!isAllLetterKeys) return
  form.options.forEach((opt, idx) => {
    opt.key = indexToOptionKey(idx)
  })
}

const handleAddOption = () => {
  forceShowOptions.value = true
  form.options.push({
    key: indexToOptionKey(form.options.length),
    content: '',
  })
}

const handleInitFourOptions = () => {
  forceShowOptions.value = true
  form.options = ['A', 'B', 'C', 'D'].map((key) => ({ key, content: '' }))
}

const handleRemoveOption = (idx: number) => {
  form.options.splice(idx, 1)
  reindexStandardOptions()
}

const handleMoveOption = (idx: number, delta: -1 | 1) => {
  const target = idx + delta
  if (target < 0 || target >= form.options.length) return
  const current = form.options[idx]!
  form.options[idx] = form.options[target]!
  form.options[target] = current
  reindexStandardOptions()
}

// ================= 评分标准 / 采分点结构化编辑 =================

const handleAddRubricRow = () => {
  form.rubric.push({ point: '', score: 1 })
}

const handleRemoveRubricRow = (idx: number) => {
  form.rubric.splice(idx, 1)
}

// ================= 实时预览用派生数据 =================

const previewOptions = computed(() =>
  form.options
    .map((opt, idx) => ({
      key: opt.key.trim() || indexToOptionKey(idx),
      content: opt.content.trim(),
    }))
    .filter((opt) => opt.content.length > 0),
)

const previewRubric = computed(() =>
  form.rubric.filter((row) => row.point.trim().length > 0),
)

// ================= 校验与提交保存 =================

const submit = async (strategy: 'in-place' | 'clone' = 'in-place'): Promise<QuestionEditSaveResult | null> => {
  if (!form.questionType) {
    ElMessage.warning('请选择题型')
    return null
  }
  if (!form.stem.trim()) {
    ElMessage.warning('题干内容不能为空')
    return null
  }

  let groupPatch: QuestionEditSaveResult['groupPatch'] = null
  const groupChanged =
    !isCreateMode.value &&
    hasGroup.value &&
    groupUnlocked.value &&
    Boolean(props.question) &&
    (form.groupTitle.trim() !== (props.question?.groupTitle ?? '').trim() ||
      form.sharedMaterial.trim() !== (props.question?.sharedMaterial ?? '').trim())

  if (groupChanged) {
    if (!form.groupTitle.trim()) {
      ElMessage.warning('所属大题标题不能为空')
      return null
    }
    if (!form.sharedMaterial.trim()) {
      ElMessage.warning('所属大题共享背景材料不能为空')
      return null
    }
  }

  // 1. 序列化选项、评分标准与核心素养
  const validOptions = form.options
    .map((opt, idx) => ({
      key: opt.key.trim() || indexToOptionKey(idx),
      content: opt.content.trim(),
    }))
    .filter((opt) => opt.content.length > 0)

  if (
    isCreateMode.value &&
    (form.questionType === 'SINGLE_CHOICE' || form.questionType === 'MULTIPLE_CHOICE') &&
    validOptions.length < 2
  ) {
    ElMessage.warning('选择题请至少填写 2 个有效选项')
    return null
  }

  const validRubric = form.rubric
    .map((row) => ({
      point: row.point.trim(),
      score: Number(row.score) || 0,
    }))
    .filter((row) => row.point.length > 0)

  const questionPayload: QuestionSavePayload = {
    groupId: isCreateMode.value ? null : (props.question?.groupId ?? null),
    subOrder: isCreateMode.value ? 0 : (props.question?.subOrder ?? 0),
    localMaterial: form.localMaterial.trim() || null,
    subject: form.subject || null,
    grade: form.grade || null,
    questionType: form.questionType,
    stem: form.stem.trim(),
    options: validOptions.length > 0 ? JSON.stringify(validOptions) : null,
    answer: form.answer.trim() || null,
    scoringRubric: validRubric.length > 0 ? JSON.stringify(validRubric) : null,
    analysis: form.analysis.trim() || null,
    difficultyValue: form.difficultyValue,
    difficultyLevel: form.difficultyLevel || null,
    cognitiveLevel: form.cognitiveLevel || null,
    thinkingLevel: form.thinkingLevel || null,
    contextType: form.contextType || null,
    coreCompetencies: form.coreCompetencies.length > 0 ? JSON.stringify(form.coreCompetencies) : null,
    recommendedScore: form.recommendedScore,
    sourceYear: form.sourceYear.trim() || null,
    sourceRegion: form.sourceRegion.trim() || null,
    sourcePaperType: form.sourcePaperType || null,
    status: isCreateMode.value ? 'APPROVED' : props.question?.status,
    knowledgePointIds: form.knowledgePointIds,
  }

  if (isCreateMode.value) {
    const createdQuestion = await createQuestionV2(questionPayload)
    initialSnapshot.value = buildSnapshot()
    return {
      question: createdQuestion,
      strategy: 'in-place',
      groupPatch: null,
    }
  }

  if (!props.question) {
    return null
  }

  // 2. 写时复制：仅把被修改的这一道题另存为新题（不复制所属大题的其他未修改小题）
  if (strategy === 'clone') {
    const createdCopy = await createQuestionV2({
      ...questionPayload,
      groupId: null,
      subOrder: 0,
      status: 'APPROVED',
    })
    const localGroupPatch =
      groupChanged && props.question.groupId
        ? {
            groupId: props.question.groupId,
            groupTitle: form.groupTitle.trim(),
            sharedMaterial: form.sharedMaterial.trim(),
          }
        : null
    const enrichedCopy: QuestionBankItem = {
      ...createdCopy,
      originalSubQuestionId: props.question.originalSubQuestionId ?? (props.question.groupId ? props.question.id : null),
      subOrder: props.question.subOrder ?? createdCopy.subOrder,
      groupTitle: localGroupPatch?.groupTitle ?? props.question.groupTitle ?? null,
      sharedMaterial: localGroupPatch?.sharedMaterial ?? props.question.sharedMaterial ?? null,
    }
    initFormFromQuestion(enrichedCopy)
    return {
      question: enrichedCopy,
      strategy: 'clone',
      replacedQuestionId: props.question.id,
      clonedGroup: null,
      localGroupPatch,
      groupPatch: null,
    }
  }

  // 3. 原地勘误：如解锁并修改了所属大题，先拉取完整大题信息并仅更新标题与共享材料（不传 subQuestions）
  if (groupChanged && props.question.groupId) {
    const existingGroup = await getQuestionGroup(props.question.groupId)
    const groupPayload: QuestionGroupSavePayload = {
      subject: existingGroup.subject || form.subject || props.question.subject,
      grade: existingGroup.grade ?? (form.grade || null),
      title: form.groupTitle.trim(),
      sharedMaterial: form.sharedMaterial.trim(),
      contextType: existingGroup.contextType ?? (form.contextType || null),
      sourceYear: existingGroup.sourceYear ?? (form.sourceYear.trim() || null),
      sourceRegion: existingGroup.sourceRegion ?? (form.sourceRegion.trim() || null),
      sourcePaperType: existingGroup.sourcePaperType ?? (form.sourcePaperType || null),
      status: existingGroup.status ?? props.question.status,
    }
    const updatedGroup = await updateQuestionGroup(props.question.groupId, groupPayload)
    groupPatch = {
      groupId: updatedGroup.id,
      groupTitle: updatedGroup.title,
      sharedMaterial: updatedGroup.sharedMaterial,
    }
  }

  const updatedQuestion = await updateQuestionV2(props.question.id, questionPayload)
  // 刷新初始快照，清除脏状态
  initFormFromQuestion(updatedQuestion)
  return {
    question: updatedQuestion,
    strategy: 'in-place',
    groupPatch,
  }
}

defineExpose({
  isDirty,
  uploadingField,
  submit,
  resetCreateForm,
})
</script>

<template>
  <div class="question-edit-form flex h-full min-h-0 flex-col overflow-y-auto md:flex-row md:overflow-hidden">
    <!-- 隐藏图片选择器 -->
    <input
      ref="imageInputRef"
      type="file"
      accept="image/*"
      class="sr-only"
      @change="handleImageFileChange"
    />

    <!-- 左侧内容编辑 / 实时预览主区 -->
    <div class="min-w-0 flex-1 bg-white px-6 py-5 md:overflow-y-auto md:px-8">
      <!-- 实时预览态 -->
      <template v-if="previewMode">
        <section v-if="form.sharedMaterial.trim()" class="mb-6">
          <div class="flex flex-wrap items-center gap-1.5 text-sm font-semibold text-slate-800">
            <span>所属大题：{{ form.groupTitle || '综合大题' }}</span>
            <span v-if="question?.subOrder" class="font-mono text-xs font-medium text-slate-600 tabular-nums">
              第({{ question?.subOrder }})问
            </span>
          </div>
          <div class="shared-material-prose mt-2.5 text-[15px] leading-relaxed text-slate-800">
            <markdown-render :content="form.sharedMaterial" />
          </div>
        </section>

        <section
          class="space-y-3"
          :class="form.sharedMaterial.trim() ? 'border-t border-slate-100 pt-5' : ''"
        >
          <h4 v-if="form.sharedMaterial.trim()" class="text-xs font-semibold tracking-wide text-slate-700">题干</h4>
          <div v-if="form.localMaterial.trim()" class="text-[15px] leading-relaxed text-slate-900">
            <markdown-render :content="form.localMaterial" />
          </div>
          <div class="text-[15px] leading-relaxed text-slate-900">
            <markdown-render :content="form.stem || '*（尚未填写题干）*'" />
          </div>
          <div v-if="previewOptions.length > 0" class="flex flex-col gap-2 pt-1">
            <div
              v-for="(opt, idx) in previewOptions"
              :key="idx"
              class="pl-[1.25em] -indent-[1.25em] text-sm text-slate-900"
            >
              <markdown-render :content="`${opt.key}. ${opt.content}`" disable-list />
            </div>
          </div>
        </section>

        <section
          v-if="form.answer.trim() || previewRubric.length > 0 || form.analysis.trim()"
          class="mt-7 space-y-5 border-t border-slate-100 pt-6"
        >
          <div v-if="form.answer.trim()">
            <h4 class="mb-1.5 text-xs font-semibold tracking-wide text-slate-700">参考答案</h4>
            <div class="text-sm text-slate-900">
              <markdown-render :content="form.answer" />
            </div>
          </div>
          <div v-if="previewRubric.length > 0">
            <h4 class="mb-2 text-xs font-semibold tracking-wide text-slate-700">评分标准</h4>
            <div class="divide-y divide-slate-100 border-y border-slate-100">
              <div
                v-for="(sp, idx) in previewRubric"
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
          <div v-if="form.analysis.trim()">
            <h4 class="mb-1.5 text-xs font-semibold tracking-wide text-slate-700">试题解析</h4>
            <div class="text-sm leading-relaxed text-slate-800">
              <markdown-render :content="form.analysis" />
            </div>
          </div>
        </section>
      </template>

      <!-- 编辑态 -->
      <template v-else>
        <!-- 1. 所属大题（默认锁定，可按需解锁修改） -->
        <section v-if="hasGroup" class="mb-6 border-b border-slate-100 pb-5">
          <div class="flex flex-wrap items-center justify-between gap-2">
            <div class="flex flex-wrap items-center gap-1.5 text-sm font-semibold text-slate-800">
              <span>所属大题：{{ form.groupTitle || '综合大题' }}</span>
              <span v-if="question?.subOrder" class="font-mono text-xs font-medium text-slate-500 tabular-nums">
                第({{ question?.subOrder }})问
              </span>
            </div>
            <button
              type="button"
              class="inline-flex cursor-pointer items-center gap-1 rounded-md border border-slate-200 bg-white px-2.5 py-1 text-xs font-medium text-slate-700 transition-colors hover:bg-slate-50 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-600"
              @click="handleToggleGroupLock"
            >
              <lock-open v-if="groupUnlocked" :size="13" aria-hidden="true" />
              <lock v-else :size="13" aria-hidden="true" />
              {{ groupUnlocked ? '放弃大题修改并锁定' : '解锁编辑大题' }}
            </button>
          </div>

          <template v-if="groupUnlocked">
            <div class="mt-3 flex items-center gap-2 rounded-md border border-slate-200 bg-slate-50 px-3 py-2 text-xs text-slate-700">
              <alert-circle :size="14" class="shrink-0 text-slate-500" aria-hidden="true" />
              <span>已解锁所属大题编辑：保存后将同步更新本大题下的全部子问标题与共享背景材料。</span>
            </div>

            <div class="mt-3 space-y-3">
              <div>
                <label class="mb-1 block text-xs font-medium text-slate-700">大题标题 <span class="text-rose-500">*</span></label>
                <el-input v-model="form.groupTitle" placeholder="请输入所属大题标题" maxlength="120" />
              </div>
              <div>
                <div class="mb-1 flex items-center justify-between gap-2">
                  <label class="text-xs font-medium text-slate-700">共享背景材料 <span class="text-rose-500">*</span></label>
                  <div class="flex items-center gap-1.5">
                    <button
                      type="button"
                      class="edit-toolbar-btn"
                      :disabled="uploadingField !== null"
                      @click="triggerImageUpload('sharedMaterial')"
                    >
                      <loader2 v-if="uploadingField === 'sharedMaterial'" :size="13" class="animate-spin" aria-hidden="true" />
                      <image-plus v-else :size="13" aria-hidden="true" />
                      <span>插入图片</span>
                    </button>
                    <button type="button" class="edit-toolbar-btn" @click="handleInsertTable('sharedMaterial')">
                      <table2 :size="13" aria-hidden="true" />
                      <span>插入表格</span>
                    </button>
                  </div>
                </div>
                <textarea
                  :ref="(el) => setTextareaRef('sharedMaterial', el)"
                  v-model="form.sharedMaterial"
                  rows="5"
                  placeholder="支持 Markdown、表格、LaTeX 公式（如 $CO_2$），也可直接 Ctrl+V 粘贴截图"
                  class="edit-markdown-textarea"
                  @paste="handleTextareaPaste('sharedMaterial', $event)"
                />
              </div>
            </div>
          </template>
          <p v-else-if="form.sharedMaterial" class="mt-2 line-clamp-2 text-xs leading-relaxed text-slate-500">
            {{ form.sharedMaterial }}
          </p>
        </section>

        <!-- 2. 本问阶段性补充材料（按需展开） -->
        <section class="mb-5">
          <div v-if="showLocalMaterial" class="space-y-1.5">
            <div class="flex items-center justify-between gap-2">
              <label class="text-xs font-semibold text-slate-700">本问补充材料（可选）</label>
              <div class="flex items-center gap-1.5">
                <button
                  type="button"
                  class="edit-toolbar-btn"
                  :disabled="uploadingField !== null"
                  @click="triggerImageUpload('localMaterial')"
                >
                  <loader2 v-if="uploadingField === 'localMaterial'" :size="13" class="animate-spin" aria-hidden="true" />
                  <image-plus v-else :size="13" aria-hidden="true" />
                  <span>插入图片</span>
                </button>
                <button type="button" class="edit-toolbar-btn" @click="handleInsertTable('localMaterial')">
                  <table2 :size="13" aria-hidden="true" />
                  <span>插入表格</span>
                </button>
              </div>
            </div>
            <textarea
              :ref="(el) => setTextareaRef('localMaterial', el)"
              v-model="form.localMaterial"
              rows="3"
              placeholder="仅当前小题独有的实验图/补充说明，留空则不展示"
              class="edit-markdown-textarea"
              @paste="handleTextareaPaste('localMaterial', $event)"
            />
          </div>
          <button
            v-else
            type="button"
            class="inline-flex cursor-pointer items-center gap-1 rounded-md border border-dashed border-slate-200 px-2.5 py-1 text-xs text-slate-500 transition-colors hover:border-slate-300 hover:text-slate-700 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-600"
            @click="showLocalMaterial = true"
          >
            <plus :size="13" aria-hidden="true" />
            <span>添加本问补充材料（可选）</span>
          </button>
        </section>

        <!-- 3. 题干 -->
        <section class="mb-5">
          <div class="mb-1.5 flex flex-wrap items-center justify-between gap-2">
            <div class="flex items-baseline gap-2">
              <label class="text-xs font-semibold tracking-wide text-slate-800">
                题干 <span class="text-rose-500">*</span>
              </label>
              <span class="text-[11px] text-slate-400">支持 Markdown、表格、$公式$ 及直接粘贴截图</span>
            </div>
            <div class="flex items-center gap-1.5">
              <button
                type="button"
                class="edit-toolbar-btn"
                :disabled="uploadingField !== null"
                @click="triggerImageUpload('stem')"
              >
                <loader2 v-if="uploadingField === 'stem'" :size="13" class="animate-spin" aria-hidden="true" />
                <image-plus v-else :size="13" aria-hidden="true" />
                <span>插入图片</span>
              </button>
              <button type="button" class="edit-toolbar-btn" @click="handleInsertTable('stem')">
                <table2 :size="13" aria-hidden="true" />
                <span>插入表格</span>
              </button>
            </div>
          </div>
          <textarea
            :ref="(el) => setTextareaRef('stem', el)"
            v-model="form.stem"
            rows="5"
            placeholder="请输入题干正文..."
            class="edit-markdown-textarea"
            @paste="handleTextareaPaste('stem', $event)"
          />
        </section>

        <!-- 4. 结构化选项编辑 -->
        <section class="mb-6">
          <template v-if="shouldShowOptionsEditor">
            <div class="mb-2 flex items-center justify-between gap-2">
              <label class="text-xs font-semibold tracking-wide text-slate-800">选项列表</label>
              <div class="flex items-center gap-2">
                <button
                  v-if="form.options.length === 0"
                  type="button"
                  class="edit-toolbar-btn"
                  @click="handleInitFourOptions"
                >
                  一键生成 A-D
                </button>
                <button type="button" class="edit-toolbar-btn" @click="handleAddOption">
                  <plus :size="13" aria-hidden="true" />
                  <span>新增选项</span>
                </button>
              </div>
            </div>

            <div v-if="form.options.length > 0" class="space-y-2">
              <div v-for="(opt, idx) in form.options" :key="idx" class="flex items-center gap-2">
                <el-input
                  v-model="opt.key"
                  class="w-14! shrink-0"
                  input-style="text-align: center; font-weight: 600;"
                  placeholder="A"
                />
                <el-input v-model="opt.content" class="flex-1" placeholder="请输入选项内容（支持 $公式$）" />
                <div class="flex shrink-0 items-center gap-0.5">
                  <button
                    type="button"
                    aria-label="上移选项"
                    :disabled="idx === 0"
                    class="edit-icon-btn"
                    @click="handleMoveOption(idx, -1)"
                  >
                    <arrow-up :size="14" aria-hidden="true" />
                  </button>
                  <button
                    type="button"
                    aria-label="下移选项"
                    :disabled="idx === form.options.length - 1"
                    class="edit-icon-btn"
                    @click="handleMoveOption(idx, 1)"
                  >
                    <arrow-down :size="14" aria-hidden="true" />
                  </button>
                  <button
                    type="button"
                    aria-label="删除选项"
                    class="edit-icon-btn hover:text-rose-600!"
                    @click="handleRemoveOption(idx)"
                  >
                    <trash2 :size="14" aria-hidden="true" />
                  </button>
                </div>
              </div>
            </div>
            <p v-else class="text-xs text-slate-400">当前暂无选项，可点击右上角新增或一键生成 A-D。</p>
          </template>
          <button
            v-else
            type="button"
            class="inline-flex cursor-pointer items-center gap-1 rounded-md border border-dashed border-slate-200 px-2.5 py-1 text-xs text-slate-500 transition-colors hover:border-slate-300 hover:text-slate-700 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-600"
            @click="handleAddOption"
          >
            <plus :size="13" aria-hidden="true" />
            <span>添加选项（可选）</span>
          </button>
        </section>

        <!-- 5. 参考答案、评分标准与解析 -->
        <section class="space-y-5 border-t border-slate-100 pt-5">
          <div>
            <div class="mb-1.5 flex items-center justify-between gap-2">
              <label class="text-xs font-semibold tracking-wide text-slate-800">参考答案</label>
              <div class="flex items-center gap-1.5">
                <button
                  type="button"
                  class="edit-toolbar-btn"
                  :disabled="uploadingField !== null"
                  @click="triggerImageUpload('answer')"
                >
                  <loader2 v-if="uploadingField === 'answer'" :size="13" class="animate-spin" aria-hidden="true" />
                  <image-plus v-else :size="13" aria-hidden="true" />
                  <span>插入图片</span>
                </button>
                <button type="button" class="edit-toolbar-btn" @click="handleInsertTable('answer')">
                  <table2 :size="13" aria-hidden="true" />
                  <span>插入表格</span>
                </button>
              </div>
            </div>
            <textarea
              :ref="(el) => setTextareaRef('answer', el)"
              v-model="form.answer"
              rows="3"
              placeholder="请输入标准参考答案..."
              class="edit-markdown-textarea"
              @paste="handleTextareaPaste('answer', $event)"
            />
          </div>

          <div>
            <div class="mb-2 flex items-center justify-between gap-2">
              <label class="text-xs font-semibold tracking-wide text-slate-800">评分标准（分步采分点）</label>
              <button type="button" class="edit-toolbar-btn" @click="handleAddRubricRow">
                <plus :size="13" aria-hidden="true" />
                <span>添加采分点</span>
              </button>
            </div>
            <div v-if="form.rubric.length > 0" class="space-y-2">
              <div v-for="(row, idx) in form.rubric" :key="idx" class="flex items-center gap-2">
                <span class="w-5 shrink-0 text-center font-mono text-xs text-slate-400 tabular-nums">{{ idx + 1 }}.</span>
                <el-input v-model="row.point" class="flex-1" placeholder="描述得分要点，如：正确写出代谢产物名称" />
                <el-input-number
                  v-model="row.score"
                  :min="0"
                  :max="100"
                  :step="0.5"
                  :precision="1"
                  controls-position="right"
                  class="w-24! shrink-0"
                />
                <span class="shrink-0 text-xs text-slate-500">分</span>
                <button
                  type="button"
                  aria-label="删除采分点"
                  class="edit-icon-btn hover:text-rose-600!"
                  @click="handleRemoveRubricRow(idx)"
                >
                  <trash2 :size="14" aria-hidden="true" />
                </button>
              </div>
            </div>
            <p v-else class="text-xs text-slate-400">暂无分步采分点，简答或综合题可按需添加。</p>
          </div>

          <div>
            <div class="mb-1.5 flex items-center justify-between gap-2">
              <label class="text-xs font-semibold tracking-wide text-slate-800">试题解析</label>
              <div class="flex items-center gap-1.5">
                <button
                  type="button"
                  class="edit-toolbar-btn"
                  :disabled="uploadingField !== null"
                  @click="triggerImageUpload('analysis')"
                >
                  <loader2 v-if="uploadingField === 'analysis'" :size="13" class="animate-spin" aria-hidden="true" />
                  <image-plus v-else :size="13" aria-hidden="true" />
                  <span>插入图片</span>
                </button>
                <button type="button" class="edit-toolbar-btn" @click="handleInsertTable('analysis')">
                  <table2 :size="13" aria-hidden="true" />
                  <span>插入表格</span>
                </button>
              </div>
            </div>
            <textarea
              :ref="(el) => setTextareaRef('analysis', el)"
              v-model="form.analysis"
              rows="4"
              placeholder="请输入解题思路、易错点提示与拓展分析..."
              class="edit-markdown-textarea"
              @paste="handleTextareaPaste('analysis', $event)"
            />
          </div>
        </section>
      </template>
    </div>

    <!-- 右侧多维命题属性表单侧栏 -->
    <aside
      aria-label="编辑命题属性"
      class="w-full shrink-0 border-t border-slate-100 bg-slate-50/70 px-6 py-5 md:w-76 md:overflow-y-auto md:border-t-0 md:border-l lg:w-84"
    >
      <h4 class="text-xs font-semibold tracking-wide text-slate-800">命题属性</h4>

      <div class="mt-4 space-y-3.5 text-xs">
        <div>
          <label class="edit-attr-label">题型 <span class="text-rose-500">*</span></label>
          <el-select
            v-model="form.questionType"
            class="w-full"
            placeholder="请选择题型"
            @change="handleQuestionTypeChange"
          >
            <el-option v-for="item in editableQuestionTypes" :key="item.uid" :label="item.label" :value="item.value" />
          </el-select>
        </div>

        <div class="grid grid-cols-2 gap-2.5">
          <div>
            <label class="edit-attr-label">学科</label>
            <el-select
              v-model="form.subject"
              class="w-full"
              placeholder="选择学科"
              clearable
              @change="handleSubjectChange"
            >
              <el-option v-for="item in Subject.Options" :key="item.uid" :label="item.label" :value="item.value" />
            </el-select>
          </div>
          <div>
            <label class="edit-attr-label">年级</label>
            <el-select v-model="form.grade" class="w-full" placeholder="选择年级" clearable>
              <el-option v-for="item in Grade.Options" :key="item.uid" :label="item.label" :value="item.value" />
            </el-select>
          </div>
        </div>

        <div class="grid grid-cols-2 gap-2.5">
          <div>
            <label class="edit-attr-label">难度等级</label>
            <el-select v-model="form.difficultyLevel" class="w-full" placeholder="选择难度" clearable>
              <el-option
                v-for="item in DifficultyLevel.Options"
                :key="item.uid"
                :label="item.label"
                :value="item.value"
              />
            </el-select>
          </div>
          <div>
            <label class="edit-attr-label">难度 P 值（0-1）</label>
            <el-input-number
              :model-value="form.difficultyValue ?? undefined"
              :min="0"
              :max="1"
              :step="0.05"
              :precision="2"
              controls-position="right"
              placeholder="如 0.65"
              class="w-full!"
              @update:model-value="handleDifficultyValueChange"
            />
          </div>
        </div>

        <div>
          <label class="edit-attr-label">认知水平</label>
          <el-select v-model="form.cognitiveLevel" class="w-full" placeholder="选择认知水平" clearable>
            <el-option
              v-for="item in CognitiveLevel.Options"
              :key="item.uid"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </div>

        <div>
          <label class="edit-attr-label">思维层级</label>
          <el-select v-model="form.thinkingLevel" class="w-full" placeholder="选择思维层级" clearable>
            <el-option
              v-for="item in ThinkingLevel.Options"
              :key="item.uid"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </div>

        <div>
          <label class="edit-attr-label">情境类型</label>
          <el-select v-model="form.contextType" class="w-full" placeholder="选择情境类型" clearable>
            <el-option v-for="item in ContextType.Options" :key="item.uid" :label="item.label" :value="item.value" />
          </el-select>
        </div>

        <div>
          <label class="edit-attr-label">{{ isCreateMode ? '本题分值' : '建议分值' }}</label>
          <el-input-number
            v-model="form.recommendedScore"
            :min="0"
            :max="100"
            :step="0.5"
            :precision="1"
            controls-position="right"
            :placeholder="isCreateMode ? '本题分值' : '建议分值'"
            class="w-full!"
          />
        </div>

        <!-- 来源信息 -->
        <div class="border-t border-slate-200/70 pt-3.5">
          <div class="mb-2.5 text-xs font-semibold tracking-wide text-slate-800">来源信息</div>
          <div class="grid grid-cols-2 gap-2.5">
            <div>
              <label class="edit-attr-label">年份/学年</label>
              <el-input v-model="form.sourceYear" placeholder="如 2024-2025" clearable />
            </div>
            <div>
              <label class="edit-attr-label">地区</label>
              <el-cascader
                ref="regionCascaderRef"
                v-model="selectedRegionPath"
                :options="regionOptions"
                :props="{ expandTrigger: 'hover', checkStrictly: true }"
                separator="·"
                placeholder="选择地区"
                clearable
                class="w-full!"
                @change="handleRegionChange"
              />
            </div>
          </div>
          <div class="mt-2.5">
            <label class="edit-attr-label">试卷类型</label>
            <el-select v-model="form.sourcePaperType" class="w-full" placeholder="选择试卷类型" clearable>
              <el-option v-for="item in PaperType.Options" :key="item.uid" :label="item.label" :value="item.value" />
            </el-select>
          </div>
        </div>

        <!-- 核心素养 -->
        <div class="border-t border-slate-200/70 pt-3.5">
          <div class="mb-2 flex items-center justify-between">
            <span class="text-xs font-semibold tracking-wide text-slate-800">核心素养</span>
            <span v-if="loadingDict" class="text-[11px] text-slate-400">加载中...</span>
          </div>
          <div v-if="mergedCompetencyNames.length > 0" class="flex flex-wrap gap-1.5">
            <button
              v-for="name in mergedCompetencyNames"
              :key="name"
              type="button"
              :aria-pressed="form.coreCompetencies.includes(name)"
              class="cursor-pointer rounded-md border px-2 py-1 text-xs transition-colors focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-600"
              :class="
                form.coreCompetencies.includes(name)
                  ? 'border-slate-800 bg-slate-800 font-medium text-white'
                  : 'border-slate-200 bg-white text-slate-700 hover:border-slate-300 hover:bg-slate-100/70'
              "
              @click="toggleCompetency(name)"
            >
              {{ name }}
            </button>
          </div>
          <p v-else class="text-[11px] text-slate-400">
            {{ form.subject ? '当前学科暂无预设核心素养字典' : '请先选择学科以加载核心素养' }}
          </p>
        </div>

        <!-- 关联知识点 -->
        <div class="border-t border-slate-200/70 pt-3.5">
          <label class="mb-2 block text-xs font-semibold tracking-wide text-slate-800">关联知识点</label>
          <el-tree-select
            v-model="form.knowledgePointIds"
            :data="knowledgeTree"
            :props="{ label: 'name', children: 'children', value: 'id' }"
            node-key="id"
            multiple
            show-checkbox
            check-strictly
            filterable
            clearable
            collapse-tags
            collapse-tags-tooltip
            :max-collapse-tags="3"
            :disabled="!form.subject"
            :placeholder="form.subject ? '搜索并勾选关联知识点' : '请先选择学科'"
            class="w-full"
          />
        </div>
      </div>
    </aside>
  </div>
</template>

<style scoped lang="scss">
.edit-toolbar-btn {
  display: inline-flex;
  align-items: center;
  gap: 0.25rem;
  border-radius: 0.375rem;
  border: 1px solid #e2e8f0;
  background-color: #ffffff;
  padding: 0.2rem 0.5rem;
  font-size: 11px;
  font-weight: 500;
  color: #475569;
  cursor: pointer;
  transition: background-color 120ms ease, color 120ms ease, border-color 120ms ease;

  &:hover:not(:disabled) {
    border-color: #cbd5e1;
    background-color: #f8fafc;
    color: #0f172a;
  }

  &:disabled {
    opacity: 0.55;
    cursor: not-allowed;
  }

  &:focus-visible {
    outline: 2px solid var(--color-brand-600, #2563eb);
    outline-offset: 2px;
  }
}

.edit-icon-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 26px;
  height: 26px;
  border-radius: 0.375rem;
  border: none;
  background: transparent;
  color: #64748b;
  cursor: pointer;
  transition: background-color 120ms ease, color 120ms ease;

  &:hover:not(:disabled) {
    background-color: #f1f5f9;
    color: #0f172a;
  }

  &:disabled {
    opacity: 0.35;
    cursor: not-allowed;
  }

  &:focus-visible {
    outline: 2px solid var(--color-brand-600, #2563eb);
    outline-offset: 2px;
  }
}

.edit-markdown-textarea {
  display: block;
  width: 100%;
  resize: vertical;
  border-radius: 0.5rem;
  border: 1px solid #e2e8f0;
  background-color: #ffffff;
  padding: 0.625rem 0.75rem;
  font-family: ui-sans-serif, system-ui, -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif;
  font-size: 0.875rem;
  line-height: 1.65;
  color: #0f172a;
  transition: border-color 150ms ease, box-shadow 150ms ease;

  &::placeholder {
    color: #94a3b8;
  }

  &:hover {
    border-color: #cbd5e1;
  }

  &:focus {
    outline: none;
    border-color: var(--color-brand-600, #2563eb);
    box-shadow: 0 0 0 2px rgb(37 99 235 / 0.12);
  }
}

.edit-attr-label {
  display: block;
  margin-bottom: 0.25rem;
  font-size: 11px;
  font-weight: 500;
  color: #64748b;
}
</style>
