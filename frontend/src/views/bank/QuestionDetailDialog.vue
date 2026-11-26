<script setup lang="ts">
import { X, CheckCircle2, Layers, BookOpen, Award, Sparkles } from 'lucide-vue-next'
import MarkdownRender from '@/components/markdown/MarkdownRender.vue'
import type { QuestionBankItem, QuestionGroup } from '@/types/question'
import { Grade, ReviewStatus, Subject } from '@/enums/modules/common'
import { ContextType, DifficultyLevel, QuestionType, ThinkingLevel } from '@/enums/modules/question'
import { PaperType } from '@/enums/modules/paper'
import {
  formatCognitiveLabel,
  getCognitiveBadgeClass,
  getDifficultyBadgeClass,
  parseCoreCompetencies,
  parseQuestionOptions,
  parseScoringRubric,
} from '@/utils/question'

defineOptions({
  name: 'QuestionDetailDialog',
})

defineProps<{
  modelValue: boolean
  question?: QuestionBankItem | null
  group?: QuestionGroup | null
}>()

const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void
  (e: 'statusChange', payload: { kind: 'question' | 'group'; id: string; status: string }): void
}>()

const handleClose = () => {
  emit('update:modelValue', false)
}

const getStatusTagType = (status?: string) => {
  const mapped = status ? ReviewStatus.Map[status]?.color : undefined
  if (mapped === 'info' || mapped === 'warning' || mapped === 'success' || mapped === 'primary') {
    return mapped
  }
  return 'info'
}
</script>

<template>
  <el-dialog
    :model-value="modelValue"
    class="max-h-[90vh]! w-[calc(100%-2rem)]! max-w-4xl!"
    header-class="p-0!"
    body-class="p-0!"
    align-center
    :show-close="false"
    @close="handleClose"
  >
    <template #header>
      <div class="flex items-center justify-between border-b border-slate-100 bg-slate-50 px-6 py-4">
        <div class="flex flex-wrap items-center gap-2">
          <layers v-if="group" :size="18" class="text-brand-600" />
          <book-open v-else :size="18" class="text-brand-600" />
          <h3 class="text-base font-bold text-slate-800">
            {{ group ? `情境题组：${group.title}` : '母题详情与多维标注' }}
          </h3>
          <el-tag
            v-if="(group?.status || question?.status)"
            size="small"
            :type="getStatusTagType(group?.status || question?.status)"
          >
            {{ $formatEnumLabel(ReviewStatus.Map, group?.status || question?.status) }}
          </el-tag>
          <el-tag v-if="question?.aiAnnotated" size="small" type="info" effect="plain">
            <span class="flex items-center gap-1"><sparkles :size="12" /> AI 预标注</span>
          </el-tag>
        </div>

        <button
          class="cursor-pointer border-none bg-transparent text-slate-400 transition-colors hover:text-slate-600"
          @click="handleClose"
        >
          <x :size="20" />
        </button>
      </div>
    </template>

    <div class="max-h-[75vh] space-y-5 overflow-y-auto p-6">
      <!-- 情境题组详情视图 -->
      <template v-if="group">
        <div class="flex flex-wrap items-center gap-2 text-xs text-slate-600">
          <el-tag v-if="group.subject" size="small" effect="plain">
            {{ $formatEnumLabel(Subject.Map, group.subject) }}
          </el-tag>
          <el-tag v-if="group.grade" size="small" effect="plain">
            {{ $formatEnumLabel(Grade.Map, group.grade) }}
          </el-tag>
          <el-tag v-if="group.contextType" size="small" type="warning" effect="light">
            {{ $formatEnumLabel(ContextType.Map, group.contextType) }}
          </el-tag>
          <span v-if="[group.sourceYear, group.sourceRegion, group.sourcePaperType].some(Boolean)" class="text-slate-500">
            来源：{{
              [group.sourceYear, group.sourceRegion, $formatEnumLabel(PaperType.Map, group.sourcePaperType)]
                .filter((v) => v && v !== '-')
                .join(' · ')
            }}
          </span>
        </div>

        <div class="rounded-xl border border-slate-200 bg-slate-50/70 p-4">
          <div class="mb-2 text-xs font-semibold tracking-wider text-slate-500 uppercase">共享情境背景材料</div>
          <markdown-render :content="group.sharedMaterial" class="text-sm text-slate-800" />
        </div>

        <div class="space-y-4">
          <div class="flex items-center justify-between">
            <h4 class="text-sm font-bold text-slate-700">递进子题列表（共 {{ group.subQuestions?.length || 0 }} 问）</h4>
          </div>

          <div
            v-for="(sub, idx) in group.subQuestions"
            :key="sub.id"
            class="space-y-3 rounded-xl border border-slate-200 bg-white p-4 shadow-2xs"
          >
            <div class="flex flex-wrap items-center justify-between gap-2 border-b border-slate-100 pb-2">
              <div class="flex flex-wrap items-center gap-2">
                <span class="font-mono text-sm font-bold text-brand-600">（{{ sub.subOrder ?? idx + 1 }}）</span>
                <el-tag size="small">{{ $formatEnumLabel(QuestionType.Map, sub.questionType) }}</el-tag>
                <span v-if="sub.recommendedScore" class="text-xs font-medium text-slate-500">
                  （{{ sub.recommendedScore }} 分）
                </span>
                <span
                  v-if="sub.difficultyLevel"
                  class="rounded border px-2 py-0.5 text-[10px] font-bold"
                  :class="getDifficultyBadgeClass(sub.difficultyLevel)"
                >
                  {{ $formatEnumLabel(DifficultyLevel.Map, sub.difficultyLevel) }}
                  <template v-if="sub.difficultyValue != null"> (P={{ sub.difficultyValue }})</template>
                </span>
                <span
                  v-if="sub.cognitiveLevel"
                  class="rounded border px-2 py-0.5 text-[10px] font-bold"
                  :class="getCognitiveBadgeClass(sub.cognitiveLevel)"
                >
                  {{ formatCognitiveLabel(sub.cognitiveLevel) }}
                </span>
              </div>
              <el-tag size="small" :type="getStatusTagType(sub.status)" effect="plain">
                {{ $formatEnumLabel(ReviewStatus.Map, sub.status) }}
              </el-tag>
            </div>

            <div v-if="sub.localMaterial" class="rounded-lg border border-amber-100 bg-amber-50/50 p-3 text-xs">
              <div class="mb-1 font-semibold text-amber-800">阶段性补充材料</div>
              <markdown-render :content="sub.localMaterial" />
            </div>

            <markdown-render :content="sub.stem" class="text-sm text-slate-800" />

            <div
              v-if="parseQuestionOptions(sub.options).length > 0"
              class="grid grid-cols-1 gap-2 pl-2 sm:grid-cols-2"
            >
              <div v-for="(opt, oIdx) in parseQuestionOptions(sub.options)" :key="oIdx" class="text-sm">
                <markdown-render :content="opt.key ? `${opt.key}. ${opt.content}` : opt.content" disable-list />
              </div>
            </div>

            <!-- 答案与采分点 -->
            <div class="space-y-2 rounded-lg bg-slate-50 p-3 text-xs">
              <div v-if="sub.answer">
                <span class="font-bold text-slate-700">参考答案：</span>
                <span class="text-slate-800">{{ sub.answer }}</span>
              </div>
              <div v-if="parseScoringRubric(sub.scoringRubric).length > 0" class="space-y-1">
                <div class="font-bold text-slate-700">分步采分点：</div>
                <div
                  v-for="(sp, spIdx) in parseScoringRubric(sub.scoringRubric)"
                  :key="spIdx"
                  class="flex items-start justify-between gap-2 rounded border border-slate-200 bg-white px-2.5 py-1.5"
                >
                  <span class="text-slate-700">{{ spIdx + 1 }}. {{ sp.point }}</span>
                  <span class="shrink-0 font-mono font-bold text-green-700">+{{ sp.score }} 分</span>
                </div>
              </div>
              <div v-if="sub.analysis" class="text-slate-600">
                <span class="font-bold text-slate-700">解析：</span>{{ sub.analysis }}
              </div>
            </div>

            <div class="flex flex-wrap gap-1.5">
              <el-tag
                v-for="comp in parseCoreCompetencies(sub.coreCompetencies)"
                :key="comp"
                size="small"
                type="success"
                effect="plain"
              >
                <span class="flex items-center gap-1"><award :size="11" /> {{ comp }}</span>
              </el-tag>
              <el-tag
                v-for="kp in sub.knowledgePointNames || []"
                :key="kp"
                size="small"
                type="info"
                effect="plain"
              >
                {{ kp }}
              </el-tag>
            </div>
          </div>
        </div>
      </template>

      <!-- 单题详情视图 -->
      <template v-else-if="question">
        <div class="flex flex-wrap items-center gap-2">
          <el-tag size="small">{{ $formatEnumLabel(QuestionType.Map, question.questionType) }}</el-tag>
          <el-tag v-if="question.subject" size="small" effect="plain">
            {{ $formatEnumLabel(Subject.Map, question.subject) }}
          </el-tag>
          <el-tag v-if="question.grade" size="small" effect="plain">
            {{ $formatEnumLabel(Grade.Map, question.grade) }}
          </el-tag>
          <el-tag v-if="question.contextType" size="small" type="warning" effect="light">
            {{ $formatEnumLabel(ContextType.Map, question.contextType) }}
          </el-tag>
          <span
            v-if="question.difficultyLevel"
            class="rounded border px-2 py-0.5 text-[11px] font-bold"
            :class="getDifficultyBadgeClass(question.difficultyLevel)"
          >
            {{ $formatEnumLabel(DifficultyLevel.Map, question.difficultyLevel) }}
            <template v-if="question.difficultyValue != null"> · P={{ question.difficultyValue }}</template>
          </span>
          <span
            v-if="question.cognitiveLevel"
            class="rounded border px-2 py-0.5 text-[11px] font-bold"
            :class="getCognitiveBadgeClass(question.cognitiveLevel)"
          >
            {{ formatCognitiveLabel(question.cognitiveLevel) }}
          </span>
          <el-tag v-if="question.thinkingLevel" size="small" effect="plain">
            {{ $formatEnumLabel(ThinkingLevel.Map, question.thinkingLevel) }}
          </el-tag>
        </div>

        <!-- 所属题组共享背景 -->
        <div v-if="question.sharedMaterial" class="rounded-xl border border-slate-200 bg-slate-50/70 p-4">
          <div class="mb-2 flex items-center justify-between text-xs">
            <span class="font-bold text-slate-700">所属情境：{{ question.groupTitle || '综合大题' }}</span>
            <span v-if="question.subOrder" class="font-mono text-slate-500">第 ({{ question.subOrder }}) 问</span>
          </div>
          <markdown-render :content="question.sharedMaterial" class="text-sm text-slate-700" />
        </div>

        <div v-if="question.localMaterial" class="rounded-lg border border-amber-100 bg-amber-50/50 p-3 text-xs">
          <div class="mb-1 font-semibold text-amber-800">阶段性补充材料</div>
          <markdown-render :content="question.localMaterial" />
        </div>

        <div class="rounded-xl border border-slate-200 bg-white p-4">
          <div class="mb-2 text-xs font-semibold text-slate-400">题干内容</div>
          <markdown-render :content="question.stem" class="text-sm text-slate-800" />

          <div
            v-if="parseQuestionOptions(question.options).length > 0"
            class="mt-4 grid grid-cols-1 gap-2 sm:grid-cols-2"
          >
            <div v-for="(opt, idx) in parseQuestionOptions(question.options)" :key="idx" class="text-sm">
              <markdown-render :content="opt.key ? `${opt.key}. ${opt.content}` : opt.content" disable-list />
            </div>
          </div>
        </div>

        <div class="space-y-3 rounded-xl border border-slate-200 bg-slate-50 p-4 text-sm">
          <div v-if="question.answer">
            <div class="mb-1 text-xs font-bold text-slate-600">参考答案</div>
            <markdown-render :content="question.answer" />
          </div>

          <div v-if="parseScoringRubric(question.scoringRubric).length > 0">
            <div class="mb-1.5 text-xs font-bold text-slate-600">分步采分点（评分标准）</div>
            <div class="space-y-1.5">
              <div
                v-for="(sp, idx) in parseScoringRubric(question.scoringRubric)"
                :key="idx"
                class="flex items-start justify-between gap-2 rounded-lg border border-slate-200 bg-white px-3 py-2 text-xs"
              >
                <span class="text-slate-700">{{ idx + 1 }}. {{ sp.point }}</span>
                <span class="shrink-0 font-mono font-bold text-green-700">+{{ sp.score }} 分</span>
              </div>
            </div>
          </div>

          <div v-if="question.analysis">
            <div class="mb-1 text-xs font-bold text-slate-600">试题解析</div>
            <markdown-render :content="question.analysis" class="text-slate-700" />
          </div>
        </div>

        <div class="flex flex-wrap items-center justify-between gap-3 border-t border-slate-100 pt-3">
          <div class="flex flex-wrap gap-1.5">
            <el-tag
              v-for="comp in parseCoreCompetencies(question.coreCompetencies)"
              :key="comp"
              size="small"
              type="success"
              effect="plain"
            >
              <span class="flex items-center gap-1"><award :size="11" /> {{ comp }}</span>
            </el-tag>
            <el-tag
              v-for="kp in question.knowledgePointNames || []"
              :key="kp"
              size="small"
              type="info"
              effect="plain"
            >
              {{ kp }}
            </el-tag>
          </div>
          <div v-if="question.reviewedBy" class="text-xs text-slate-400">
            审核人：{{ question.reviewedBy }}
            <span v-if="question.reviewedTime"> · {{ $formatDateTime(question.reviewedTime) }}</span>
          </div>
        </div>
      </template>
    </div>

    <template #footer>
      <div class="flex items-center justify-between border-t border-slate-100 bg-slate-50 px-6 py-3">
        <div class="flex flex-wrap items-center gap-2">
          <template v-if="group">
            <el-button
              v-if="group.status === 'DRAFT'"
              size="small"
              type="warning"
              plain
              @click="emit('statusChange', { kind: 'group', id: group.id, status: 'PENDING_REVIEW' })"
            >
              提交审核
            </el-button>
            <el-button
              v-if="group.status === 'DRAFT' || group.status === 'PENDING_REVIEW'"
              size="small"
              type="success"
              @click="emit('statusChange', { kind: 'group', id: group.id, status: 'APPROVED' })"
            >
              <span class="flex items-center gap-1"><check-circle2 :size="14" /> 通过入库</span>
            </el-button>
          </template>
          <template v-else-if="question">
            <el-button
              v-if="question.status === 'DRAFT'"
              size="small"
              type="warning"
              plain
              @click="emit('statusChange', { kind: 'question', id: question.id, status: 'PENDING_REVIEW' })"
            >
              提交审核
            </el-button>
            <el-button
              v-if="question.status === 'DRAFT' || question.status === 'PENDING_REVIEW'"
              size="small"
              type="success"
              @click="emit('statusChange', { kind: 'question', id: question.id, status: 'APPROVED' })"
            >
              <span class="flex items-center gap-1"><check-circle2 :size="14" /> 通过入库</span>
            </el-button>
          </template>
        </div>
        <el-button @click="handleClose">关闭</el-button>
      </div>
    </template>
  </el-dialog>
</template>
