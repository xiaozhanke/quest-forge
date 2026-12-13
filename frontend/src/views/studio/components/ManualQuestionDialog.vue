<script setup lang="ts">
import { Eye, PencilLine, SquarePen, X } from 'lucide-vue-next'
import QuestionEditForm from '@/views/bank/QuestionEditForm.vue'
import type { QuestionBankItem, QuestionEditSaveResult } from '@/types/question'

defineOptions({
  name: 'ManualQuestionDialog',
})

interface QuestionEditFormInstance {
  isDirty: boolean
  uploadingField: string | null
  submit: () => Promise<QuestionEditSaveResult | null>
  resetCreateForm: () => void
}

const props = defineProps<{
  modelValue: boolean
  defaultSubject?: string
  defaultGrade?: string
  defaultRegion?: string
  defaultYear?: string
  defaultPaperType?: string
  sectionName?: string
}>()

const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void
  (e: 'created', payload: { question: QuestionBankItem; score: number }): void
}>()

const previewMode = ref(false)
const submitting = ref(false)
const editFormRef = ref<QuestionEditFormInstance | null>(null)

watch(
  () => props.modelValue,
  (visible) => {
    if (visible) {
      previewMode.value = false
      void nextTick(() => {
        editFormRef.value?.resetCreateForm()
      })
    }
  },
)

const confirmDiscardIfDirty = async (): Promise<boolean> => {
  if (!editFormRef.value?.isDirty) return true
  try {
    await ElMessageBox.confirm('当前新编试题尚未保存，确定放弃编写吗？', '放弃未保存的内容', {
      type: 'warning',
      confirmButtonText: '放弃编写',
      cancelButtonText: '继续编写',
      confirmButtonClass: 'el-button--danger',
    })
    return true
  } catch {
    return false
  }
}

const requestClose = async () => {
  if (submitting.value) return
  const ok = await confirmDiscardIfDirty()
  if (!ok) return
  emit('update:modelValue', false)
}

const handleBeforeClose = (done: () => void) => {
  if (submitting.value) return
  void confirmDiscardIfDirty().then((ok) => {
    if (ok) {
      done()
    }
  })
}

const handleSubmit = async () => {
  if (!editFormRef.value || submitting.value) return
  if (editFormRef.value.uploadingField) {
    ElMessage.warning('图片正在上传中，请稍候再保存')
    return
  }
  submitting.value = true
  try {
    const result = await editFormRef.value.submit()
    if (!result) return
    const created = result.question
    const score =
      created.recommendedScore != null && Number(created.recommendedScore) > 0
        ? Number(created.recommendedScore)
        : 2
    ElMessage.success('已创建新题并加入当前大题')
    emit('created', { question: created, score })
    emit('update:modelValue', false)
  } catch (error) {
    console.error('创建新题失败:', error)
    ElMessage.error('保存新题失败，请稍后重试')
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <el-dialog
    :model-value="modelValue"
    class="manual-question-dialog w-[calc(100%-2rem)]! max-w-5xl!"
    header-class="p-0!"
    body-class="p-0! overflow-hidden!"
    footer-class="p-0!"
    align-center
    append-to-body
    :show-close="false"
    :close-on-click-modal="false"
    :before-close="handleBeforeClose"
  >
    <template #header>
      <div class="flex items-center justify-between gap-4 border-b border-slate-100 bg-white px-6 py-4">
        <div class="flex min-w-0 items-center gap-2.5">
          <square-pen :size="18" class="shrink-0 text-slate-600" aria-hidden="true" />
          <div class="min-w-0">
            <h3 class="truncate text-base font-semibold text-slate-900">手动编写新题</h3>
            <p v-if="sectionName" class="mt-0.5 truncate text-xs text-slate-500">
              保存后同步入库并加入「{{ sectionName }}」
            </p>
          </div>
        </div>

        <div class="flex shrink-0 items-center gap-2">
          <!-- 编辑 / 实时预览切换 -->
          <div
            role="group"
            aria-label="编辑与预览切换"
            class="inline-flex items-center rounded-lg border border-slate-200 bg-slate-50 p-0.5 text-xs"
          >
            <button
              type="button"
              :aria-pressed="!previewMode"
              class="inline-flex cursor-pointer items-center gap-1 rounded-md border-none px-2.5 py-1 font-medium transition-colors"
              :class="!previewMode ? 'bg-white text-slate-900 shadow-2xs' : 'bg-transparent text-slate-500 hover:text-slate-700'"
              @click="previewMode = false"
            >
              <pencil-line :size="13" aria-hidden="true" />
              <span>编辑</span>
            </button>
            <button
              type="button"
              :aria-pressed="previewMode"
              class="inline-flex cursor-pointer items-center gap-1 rounded-md border-none px-2.5 py-1 font-medium transition-colors"
              :class="previewMode ? 'bg-white text-slate-900 shadow-2xs' : 'bg-transparent text-slate-500 hover:text-slate-700'"
              @click="previewMode = true"
            >
              <eye :size="13" aria-hidden="true" />
              <span>预览</span>
            </button>
          </div>

          <button
            type="button"
            aria-label="关闭弹窗"
            class="flex h-8 w-8 cursor-pointer items-center justify-center rounded-lg border-none bg-transparent text-slate-400 transition-colors hover:bg-slate-100 hover:text-slate-600"
            @click="requestClose"
          >
            <x :size="18" aria-hidden="true" />
          </button>
        </div>
      </div>
    </template>

    <!-- 双栏命题编辑主体（完全复用 QuestionEditForm，无多余外框，支持图文表格与多维细目表属性） -->
    <div class="h-[min(76dvh,720px)] overflow-hidden bg-white">
      <question-edit-form
        ref="editFormRef"
        mode="create"
        :preview-mode="previewMode"
        :default-subject="defaultSubject"
        :default-grade="defaultGrade"
        :default-region="defaultRegion"
        :default-year="defaultYear"
        :default-paper-type="defaultPaperType"
      />
    </div>

    <template #footer>
      <div class="flex items-center justify-between gap-4 border-t border-slate-100 bg-white px-6 py-3.5">
        <span class="truncate text-xs text-slate-400">
          除题型与题干外其余命题属性均可选；支持粘贴截图与一键插入表格
        </span>
        <div class="flex shrink-0 items-center gap-2.5">
          <el-button class="manual-footer-btn" :disabled="submitting" @click="requestClose">取消</el-button>
          <el-button
            class="manual-footer-btn"
            type="primary"
            :loading="submitting"
            :disabled="Boolean(editFormRef?.uploadingField)"
            @click="handleSubmit"
          >
            保存并加入大题
          </el-button>
        </div>
      </div>
    </template>
  </el-dialog>
</template>

<style lang="scss">
.manual-question-dialog {
  display: flex !important;
  flex-direction: column;
  max-height: min(88dvh, 860px);

  .el-dialog__body {
    display: flex;
    flex-direction: column;
  }

  .manual-footer-btn {
    height: 36px !important;
    padding-top: 0 !important;
    padding-bottom: 0 !important;
  }
}
</style>
