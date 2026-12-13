<script setup lang="ts">
import { Check, Copy, FileText, Lock, Pencil, Plus, Sparkles, X } from 'lucide-vue-next'
import type { CascaderInstance } from 'element-plus'
import { Grade, Subject } from '@/enums/modules/common'
import { PaperType } from '@/enums/modules/paper'
import type { Paper } from '@/types/paper'
import type { RegionOption } from '@/types/region'
import { resolveRegionPath } from '@/utils/region'

defineOptions({
  name: 'PaperCanvasHeader',
})

const props = defineProps<{
  paper: Paper
  title: string
  region: string
  fullScore: number
  duration: number
  examNotice: string
  readonly: boolean
  readonlyReason: string
  cloning: boolean
  regionOptions: RegionOption[]
}>()

const emit = defineEmits<{
  (e: 'update:title', value: string): void
  (e: 'update:region', value: string): void
  (e: 'update:fullScore', value: number): void
  (e: 'update:duration', value: number): void
  (e: 'update:examNotice', value: string): void
  (e: 'dirty'): void
  (e: 'clone'): void
}>()

const editingMeta = ref(false)
const editingNotice = ref(false)
const regionCascaderRef = ref<CascaderInstance>()
const selectedRegionPath = ref<number[]>([])

watch(
  () => [props.paper.id, props.readonly] as const,
  () => {
    editingMeta.value = false
    editingNotice.value = false
  },
)

const openMetaEditor = () => {
  if (props.readonly) return
  selectedRegionPath.value = resolveRegionPath(props.regionOptions, props.region)
  editingMeta.value = !editingMeta.value
}

const handleRegionChange = () => {
  const [firstNode] = regionCascaderRef.value?.getCheckedNodes(false) ?? []
  const nextRegion = firstNode ? firstNode.pathLabels.join('·') : ''
  emit('update:region', nextRegion)
  emit('dirty')
}

const handleTitleInput = (event: Event) => {
  const val = (event.target as HTMLInputElement).value
  emit('update:title', val)
  emit('dirty')
}

const handleNoticeInput = (val: string) => {
  emit('update:examNotice', val)
  emit('dirty')
}

const noticeLines = computed(() =>
  props.examNotice
    .split(/\r?\n/)
    .map((line) => line.trim())
    .filter(Boolean),
)

const noticeHasExplicitHeading = computed(() => {
  const first = noticeLines.value[0]
  return Boolean(first && (first.startsWith('考生注意') || first.startsWith('注意事项')))
})

/**
 * 上海高频“考生注意”预设模板一键填充
 */
const applyNoticeTemplate = (templateKey: string) => {
  const scoreText = props.fullScore || 100
  const durationText = props.duration || 60

  if (templateKey === 'shanghai-grading') {
    emit(
      'update:examNotice',
      [
        '1. 本考试分设试卷和答题纸。作答必须涂或写在答题纸上，在试卷上作答一律不得分。',
        `2. 本试卷满分为 ${scoreText} 分，考试时间为 ${durationText} 分钟。`,
        '3. “单选”指每题只有一个选项为正确答案；“多选”指每题有两个或两个以上选项为正确答案；“编号选填”指每空有一个或多个选项为正确答案。',
      ].join('\n'),
    )
    emit('dirty')
    editingNotice.value = true
    return
  }

  if (templateKey === 'shanghai-qualifying') {
    emit(
      'update:examNotice',
      [
        '1. 本考试分设试卷和答题纸。作答必须涂或写在答题纸上，在试卷上作答一律不得分。',
        `2. 本考试为闭卷笔试，满分 ${scoreText} 分，考试时间 ${durationText} 分钟。`,
      ].join('\n'),
    )
    emit('dirty')
    editingNotice.value = true
    return
  }

  if (templateKey === 'custom') {
    if (!props.examNotice.trim()) {
      emit('update:examNotice', '1. ')
      emit('dirty')
    }
    editingNotice.value = true
    return
  }

  if (templateKey === 'clear') {
    emit('update:examNotice', '')
    emit('dirty')
    editingNotice.value = false
  }
}

const metaSubtitleItems = computed(() => {
  const parts: string[] = []
  if (props.region?.trim()) parts.push(props.region.trim())
  if (props.paper.grade) parts.push(Grade.Map[props.paper.grade]?.label || props.paper.grade)
  if (props.paper.subject) parts.push(Subject.Map[props.paper.subject]?.label || props.paper.subject)
  if (props.paper.paperType) parts.push(PaperType.Map[props.paper.paperType]?.label || props.paper.paperType)
  return parts
})
</script>

<template>
  <header class="border-b border-slate-200/80">
    <!-- 归档只读提示条（克制中性灰，仅在上传原卷或已归档发布卷时显示） -->
    <div
      v-if="readonly"
      class="flex flex-wrap items-center justify-between gap-2 border-b border-slate-200/80 bg-slate-50/90 px-5 py-2.5 text-xs text-slate-600 sm:px-7"
    >
      <div class="flex min-w-0 items-center gap-2">
        <lock :size="14" class="shrink-0 text-slate-500" aria-hidden="true" />
        <span>{{ readonlyReason }}</span>
      </div>
      <button
        type="button"
        :disabled="cloning"
        class="inline-flex shrink-0 cursor-pointer items-center gap-1 rounded-lg border border-slate-300 bg-white px-2.5 py-1 text-xs font-medium text-slate-700 transition-colors hover:border-brand-400 hover:text-brand-600 disabled:cursor-not-allowed disabled:opacity-50"
        @click="emit('clone')"
      >
        <copy :size="12" aria-hidden="true" />
        <span>{{ cloning ? '复制中...' : '另存为新组卷' }}</span>
      </button>
    </div>

    <!-- 纸质卷头区 -->
    <div class="px-5 pt-6 pb-5 sm:px-8">
      <!-- 试卷主标题：可编辑态支持直接点击无框编辑，失焦还原纯纸面 -->
      <div class="mx-auto max-w-2xl text-center">
        <input
          v-if="!readonly"
          :value="title"
          type="text"
          aria-label="试卷标题"
          placeholder="请输入试卷标题"
          class="w-full rounded-lg border border-transparent bg-transparent px-3 py-1 text-center text-xl font-bold tracking-tight text-slate-900 transition-colors hover:border-slate-200 hover:bg-slate-50/60 focus:border-brand-400 focus:bg-white focus:outline-none sm:text-[22px]"
          @input="handleTitleInput"
        />
        <h1 v-else class="text-xl font-bold tracking-tight text-slate-900 sm:text-[22px]">
          {{ title }}
        </h1>

        <!-- 副标题行（考试时间、满分、地区/学科） -->
        <div class="mt-2 flex flex-wrap items-center justify-center gap-x-2 gap-y-1 text-xs text-slate-500">
          <span class="font-medium text-slate-600 tabular-nums">
            （考试时间 {{ duration || 60 }} 分钟 · 满分 {{ fullScore || 100 }} 分）
          </span>
          <template v-if="metaSubtitleItems.length > 0">
            <span class="text-slate-300" aria-hidden="true">|</span>
            <span>{{ metaSubtitleItems.join(' · ') }}</span>
          </template>
          <button
            v-if="!readonly"
            type="button"
            :aria-expanded="editingMeta"
            class="inline-flex cursor-pointer items-center gap-0.5 rounded-md border-none bg-transparent px-1.5 py-0.5 text-xs text-slate-400 transition-colors hover:bg-slate-100 hover:text-slate-700"
            title="修改卷头时间、满分与适用地区"
            @click="openMetaEditor"
          >
            <pencil :size="12" aria-hidden="true" />
            <span>{{ editingMeta ? '收起' : '卷头设置' }}</span>
          </button>
        </div>

        <!-- 轻量折叠卷头元信息编辑条（按需展开，不占常规阅读视觉） -->
        <div
          v-if="!readonly && editingMeta"
          class="mt-3.5 flex flex-wrap items-center justify-center gap-3 rounded-xl border border-slate-200 bg-slate-50/80 px-4 py-3 text-left text-xs"
        >
          <label class="flex items-center gap-1.5 text-slate-600">
            <span class="shrink-0">适用地区</span>
            <el-cascader
              ref="regionCascaderRef"
              v-model="selectedRegionPath"
              :options="regionOptions"
              size="small"
              separator="·"
              clearable
              class="w-44!"
              :placeholder="region || '选择省市或区县'"
              :props="{ expandTrigger: 'hover', checkStrictly: true }"
              @change="handleRegionChange"
            />
          </label>

          <label class="flex items-center gap-1.5 text-slate-600">
            <span class="shrink-0">时长</span>
            <el-input-number
              :model-value="duration"
              size="small"
              :min="15"
              :max="240"
              controls-position="right"
              class="w-24!"
              @update:model-value="(val: number | undefined) => { emit('update:duration', Number(val ?? 60)); emit('dirty') }"
            />
            <span class="text-slate-400">分钟</span>
          </label>

          <label class="flex items-center gap-1.5 text-slate-600">
            <span class="shrink-0">目标满分</span>
            <el-input-number
              :model-value="fullScore"
              size="small"
              :min="10"
              :max="300"
              controls-position="right"
              class="w-24!"
              @update:model-value="(val: number | undefined) => { emit('update:fullScore', Number(val ?? 100)); emit('dirty') }"
            />
            <span class="text-slate-400">分</span>
          </label>
        </div>
      </div>

      <!-- 可选“考生注意 / 考试说明”区块 -->
      <div v-if="examNotice.trim() || editingNotice" class="mt-5 rounded-xl border border-slate-200/80 bg-slate-50/50 px-4 py-3">
        <div class="flex flex-wrap items-center justify-between gap-2">
          <div class="flex items-center gap-1.5 text-xs font-semibold text-slate-700">
            <file-text :size="13" class="text-slate-500" aria-hidden="true" />
            <span>考生注意</span>
          </div>

          <div v-if="!readonly" class="flex items-center gap-1.5">
            <el-dropdown trigger="click" @command="applyNoticeTemplate">
              <button
                type="button"
                class="inline-flex cursor-pointer items-center gap-1 rounded-md border border-slate-200 bg-white px-2 py-0.5 text-[11px] font-medium text-slate-600 transition-colors hover:border-slate-300 hover:text-slate-800"
              >
                <sparkles :size="11" aria-hidden="true" />
                <span>套用上海模板</span>
              </button>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item command="shanghai-grading">上海等级考 / 区模标准模板</el-dropdown-item>
                  <el-dropdown-item command="shanghai-qualifying">上海合格考标准模板</el-dropdown-item>
                  <el-dropdown-item divided command="clear">清空并隐藏考生注意</el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>

            <button
              type="button"
              class="inline-flex cursor-pointer items-center gap-0.5 rounded-md border-none bg-transparent px-1.5 py-0.5 text-[11px] text-slate-500 transition-colors hover:bg-slate-200/60 hover:text-slate-800"
              @click="editingNotice = !editingNotice"
            >
              <check v-if="editingNotice" :size="12" aria-hidden="true" />
              <pencil v-else :size="11" aria-hidden="true" />
              <span>{{ editingNotice ? '完成' : '编辑' }}</span>
            </button>

            <button
              type="button"
              title="移除考生注意"
              aria-label="移除考生注意"
              class="flex h-6 w-6 cursor-pointer items-center justify-center rounded-md border-none bg-transparent text-slate-400 transition-colors hover:bg-slate-200/60 hover:text-red-500"
              @click="applyNoticeTemplate('clear')"
            >
              <x :size="13" aria-hidden="true" />
            </button>
          </div>
        </div>

        <!-- 编辑态 -->
        <div v-if="!readonly && editingNotice" class="mt-2">
          <el-input
            :model-value="examNotice"
            type="textarea"
            :autosize="{ minRows: 3, maxRows: 8 }"
            placeholder="每行一条考生注意（例如：1. 本考试分设试卷和答题纸...），留空则在导出 Word 时不印刷"
            @update:model-value="handleNoticeInput"
          />
        </div>

        <!-- 纯纸面阅读态 -->
        <div
          v-else
          class="mt-1.5 space-y-1 text-[13px] leading-relaxed text-slate-700"
          :class="!readonly ? 'cursor-text' : ''"
          @click="!readonly && (editingNotice = true)"
        >
          <p
            v-for="(line, idx) in noticeLines"
            :key="idx"
            :class="idx === 0 && noticeHasExplicitHeading ? 'font-semibold text-slate-800' : 'pl-4'"
          >
            {{ line }}
          </p>
        </div>
      </div>

      <!-- 未启用考生注意时的克制可选入口（仅可编辑态） -->
      <div v-else-if="!readonly" class="mt-4 flex justify-center">
        <el-dropdown trigger="click" @command="applyNoticeTemplate">
          <button
            type="button"
            class="inline-flex cursor-pointer items-center gap-1 rounded-lg border border-dashed border-slate-200 bg-transparent px-3 py-1 text-xs text-slate-400 transition-colors hover:border-slate-300 hover:bg-slate-50 hover:text-slate-600"
          >
            <plus :size="12" aria-hidden="true" />
            <span>添加考生注意（可选，导出 Word 时同步印刷）</span>
          </button>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item command="shanghai-grading">套用：上海等级考 / 区模标准模板</el-dropdown-item>
              <el-dropdown-item command="shanghai-qualifying">套用：上海合格考标准模板</el-dropdown-item>
              <el-dropdown-item divided command="custom">自定义空白考生注意</el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
      </div>
    </div>
  </header>
</template>
