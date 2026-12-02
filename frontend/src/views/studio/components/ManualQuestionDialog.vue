<script setup lang="ts">
import { Plus, Trash2, X } from 'lucide-vue-next'
import { createQuestionV2 } from '@/api/question-bank'
import { DifficultyLevel, QuestionType } from '@/enums/modules/question'
import type { QuestionBankItem, QuestionOption, QuestionSavePayload } from '@/types/question'
import type { FormInstance, FormRules } from 'element-plus'

defineOptions({
  name: 'ManualQuestionDialog',
})

const props = defineProps<{
  modelValue: boolean
  defaultSubject?: string
  defaultGrade?: string
  sectionName?: string
}>()

const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void
  (e: 'created', payload: { question: QuestionBankItem; score: number }): void
}>()

const formRef = ref<FormInstance>()
const submitting = ref(false)

interface EditableOption {
  uid: number
  key: string
  content: string
}

let optCounter = 1

const buildDefaultOptions = (): EditableOption[] => [
  { uid: optCounter++, key: 'A', content: '' },
  { uid: optCounter++, key: 'B', content: '' },
  { uid: optCounter++, key: 'C', content: '' },
  { uid: optCounter++, key: 'D', content: '' },
]

/**
 * 按大题名称推断默认题型与默认分值
 */
const inferInitialDefaults = (sectionName?: string) => {
  const name = (sectionName || '').trim()
  if (name.includes('多选')) {
    return { questionType: 'MULTIPLE_CHOICE', score: 3 }
  }
  if (name.includes('单选') || name.includes('选择')) {
    return { questionType: 'SINGLE_CHOICE', score: 2 }
  }
  if (name.includes('判断')) {
    return { questionType: 'TRUE_FALSE', score: 2 }
  }
  if (name.includes('填空')) {
    return { questionType: 'FILL_IN_THE_BLANK', score: 2 }
  }
  return { questionType: 'ESSAY', score: 6 }
}

const form = reactive({
  questionType: 'ESSAY',
  score: 6,
  difficultyLevel: 'MEDIUM',
  stem: '',
  answer: '',
  analysis: '',
})

const options = ref<EditableOption[]>(buildDefaultOptions())

const rules = reactive<FormRules<typeof form>>({
  questionType: [{ required: true, message: '请选择题型', trigger: 'change' }],
  stem: [{ required: true, message: '请输入题干内容', trigger: 'blur' }],
})

// 仅在需要列举选项的选择题型下显示选项编辑器
const showOptionsEditor = computed(
  () => form.questionType === 'SINGLE_CHOICE' || form.questionType === 'MULTIPLE_CHOICE',
)

// 排除复合题枚举，独立手写题聚焦单题录入
const manualTypeOptions = computed(() => QuestionType.Options.filter((item) => item.value !== 'COMPOSITE'))

const resetForm = () => {
  const defaults = inferInitialDefaults(props.sectionName)
  form.questionType = defaults.questionType
  form.score = defaults.score
  form.difficultyLevel = 'MEDIUM'
  form.stem = ''
  form.answer = ''
  form.analysis = ''
  options.value = buildDefaultOptions()
  formRef.value?.clearValidate()
}

watch(
  () => props.modelValue,
  (visible) => {
    if (visible) {
      resetForm()
    }
  },
)

const addOption = () => {
  const nextChar = String.fromCharCode(65 + options.value.length)
  options.value.push({ uid: optCounter++, key: nextChar, content: '' })
}

const removeOption = (index: number) => {
  if (options.value.length <= 2) return
  options.value.splice(index, 1)
  // 删除后重排 A/B/C/D 选项编号
  options.value.forEach((opt, idx) => {
    opt.key = String.fromCharCode(65 + idx)
  })
}

const handleTypeChange = (type: string) => {
  if (type === 'SINGLE_CHOICE' || type === 'TRUE_FALSE' || type === 'FILL_IN_THE_BLANK') {
    form.score = 2
  } else if (type === 'MULTIPLE_CHOICE') {
    form.score = 3
  } else {
    form.score = 6
  }
}

const handleClose = () => {
  emit('update:modelValue', false)
}

const handleSubmit = async () => {
  if (!formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return

  let serializedOptions: string | undefined
  if (showOptionsEditor.value) {
    const validOpts: QuestionOption[] = options.value
      .map((opt) => ({ key: opt.key.trim(), content: opt.content.trim() }))
      .filter((opt) => opt.content.length > 0)
    if (validOpts.length < 2) {
      ElMessage.warning('选择题请至少填写 2 个有效选项')
      return
    }
    serializedOptions = JSON.stringify(validOpts)
  }

  const payload: QuestionSavePayload = {
    questionType: form.questionType,
    stem: form.stem.trim(),
    subject: props.defaultSubject || undefined,
    grade: props.defaultGrade || undefined,
    options: serializedOptions,
    answer: form.answer.trim() || undefined,
    analysis: form.analysis.trim() || undefined,
    difficultyLevel: form.difficultyLevel || undefined,
    recommendedScore: Number(form.score) > 0 ? Number(form.score) : undefined,
    status: 'APPROVED',
  }

  submitting.value = true
  try {
    const created = await createQuestionV2(payload)
    ElMessage.success('已创建新题并加入当前大题')
    emit('created', {
      question: created,
      score: Number(form.score) > 0 ? Number(form.score) : 2,
    })
    emit('update:modelValue', false)
  } catch (error) {
    console.error('创建新题失败:', error)
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <el-dialog
    :model-value="modelValue"
    class="max-h-[90vh]! w-[calc(100%-2rem)]! max-w-2xl!"
    header-class="p-0!"
    align-center
    append-to-body
    :show-close="false"
    @close="handleClose"
  >
    <template #header>
      <div class="flex items-center justify-between border-b border-slate-100 bg-slate-50 px-6 py-4">
        <div>
          <h3 class="text-base font-bold text-slate-800">手动编写新题</h3>
          <p v-if="sectionName" class="mt-0.5 text-xs text-slate-500">保存后将同步入库并加入「{{ sectionName }}」</p>
        </div>
        <button
          type="button"
          aria-label="关闭弹窗"
          class="cursor-pointer rounded-md border-none bg-transparent p-1 text-slate-500 transition-colors hover:text-slate-700 focus-visible:ring-2 focus-visible:ring-brand-500 focus-visible:outline-none"
          @click="handleClose"
        >
          <x :size="20" aria-hidden="true" />
        </button>
      </div>
    </template>

    <el-form ref="formRef" :model="form" :rules="rules" label-position="top" class="space-y-1">
      <div class="grid grid-cols-1 gap-3 sm:grid-cols-3">
        <el-form-item prop="questionType" label="题型">
          <el-select v-model="form.questionType" class="w-full" @change="handleTypeChange">
            <el-option v-for="item in manualTypeOptions" :key="item.uid" :label="item.label" :value="item.value" />
          </el-select>
        </el-form-item>

        <el-form-item prop="score" label="本题分值">
          <el-input-number v-model="form.score" :min="0" :max="100" :step="1" controls-position="right" class="w-full!" />
        </el-form-item>

        <el-form-item prop="difficultyLevel" label="难度等级">
          <el-select v-model="form.difficultyLevel" class="w-full">
            <el-option v-for="item in DifficultyLevel.Options" :key="item.uid" :label="item.label" :value="item.value" />
          </el-select>
        </el-form-item>
      </div>

      <el-form-item prop="stem" label="题干内容（支持 Markdown 与 $LaTeX$ 公式）">
        <el-input
          v-model="form.stem"
          type="textarea"
          :rows="4"
          placeholder="请输入题目正文..."
          resize="vertical"
        />
      </el-form-item>

      <!-- 选择题选项区 -->
      <div v-if="showOptionsEditor" class="mb-4 rounded-xl border border-slate-200 bg-slate-50/70 p-3">
        <div class="mb-2 flex items-center justify-between">
          <span class="text-xs font-semibold text-slate-700">选项设置</span>
          <el-button size="small" plain @click="addOption">
            <span class="flex items-center gap-1"><plus :size="13" aria-hidden="true" /> 添加选项</span>
          </el-button>
        </div>
        <div class="space-y-2">
          <div v-for="(opt, idx) in options" :key="opt.uid" class="flex items-center gap-2">
            <span class="w-6 shrink-0 text-center font-mono text-xs font-bold text-slate-600">{{ opt.key }}.</span>
            <el-input v-model="opt.content" size="small" :placeholder="`输入选项 ${opt.key} 内容`" class="flex-1" />
            <el-button
              size="small"
              text
              type="danger"
              :disabled="options.length <= 2"
              aria-label="删除选项"
              @click="removeOption(idx)"
            >
              <trash2 :size="14" aria-hidden="true" />
            </el-button>
          </div>
        </div>
      </div>

      <el-form-item prop="answer" label="参考答案（可选）">
        <el-input
          v-model="form.answer"
          type="textarea"
          :rows="2"
          placeholder="例如：A 或简要答案要点"
          resize="vertical"
        />
      </el-form-item>

      <!-- 次要字段折叠收纳，减少初始视觉负担 -->
      <details class="rounded-xl border border-slate-200 bg-slate-50/60 px-3.5 py-2.5 text-sm">
        <summary class="cursor-pointer font-medium text-slate-700 select-none">填写解析与评分说明（可选）</summary>
        <div class="pt-3">
          <el-input
            v-model="form.analysis"
            type="textarea"
            :rows="3"
            placeholder="请输入试题解析或得分要点..."
            resize="vertical"
          />
        </div>
      </details>
    </el-form>

    <template #footer>
      <div class="flex justify-end gap-2">
        <el-button @click="handleClose">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="handleSubmit">保存并加入大题</el-button>
      </div>
    </template>
  </el-dialog>
</template>
