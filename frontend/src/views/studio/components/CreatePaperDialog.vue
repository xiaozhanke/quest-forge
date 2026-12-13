<script setup lang="ts">
import { FilePlus2, X } from 'lucide-vue-next'
import type { CascaderInstance, FormInstance, FormRules } from 'element-plus'
import { Grade, Semester, Subject } from '@/enums/modules/common'
import { PaperType } from '@/enums/modules/paper'
import type { PaperForm } from '@/types/paper'
import type { RegionOption } from '@/types/region'
import { resolveRegionPath } from '@/utils/region'

defineOptions({
  name: 'CreatePaperDialog',
})

const props = defineProps<{
  modelValue: boolean
  loading: boolean
  basketCount: number
  defaultIncludeBasket: boolean
  regionOptions: RegionOption[]
}>()

const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void
  (e: 'submit', payload: { form: PaperForm; includeBasket: boolean }): void
}>()

const formRef = ref<FormInstance>()
const regionCascaderRef = ref<CascaderInstance>()
const selectedRegionPath = ref<number[]>([])
const includeBasket = ref(true)

const form = reactive<PaperForm>({
  title: '',
  subject: 'BIOLOGY',
  grade: 'GRADE_12',
  year: String(new Date().getFullYear()),
  semester: '',
  region: '上海市',
  paperType: 'MOCK',
  fullScore: 100,
  duration: 60,
  sourceType: 'COMPOSED',
})

const formRules = reactive<FormRules<PaperForm>>({
  title: [{ required: true, message: '请输入试卷标题', trigger: 'blur' }],
  subject: [{ required: true, message: '请选择学科', trigger: 'change' }],
})

watch(
  () => props.modelValue,
  (visible) => {
    if (!visible) return
    form.title = `${new Date().getFullYear()}年上海高中教学质量检测卷`
    form.year = String(new Date().getFullYear())
    form.semester = ''
    form.region = '上海市'
    includeBasket.value = props.defaultIncludeBasket && props.basketCount > 0
    selectedRegionPath.value = resolveRegionPath(props.regionOptions, form.region)
    void nextTick(() => {
      formRef.value?.clearValidate()
    })
  },
)

watch(
  () => props.regionOptions,
  (options) => {
    if (props.modelValue && selectedRegionPath.value.length === 0 && form.region) {
      selectedRegionPath.value = resolveRegionPath(options, form.region)
    }
  },
)

const handleRegionChange = () => {
  const [firstNode] = regionCascaderRef.value?.getCheckedNodes(false) ?? []
  form.region = firstNode ? firstNode.pathLabels.join('·') : ''
}

const handleClose = () => {
  emit('update:modelValue', false)
}

const handleSubmit = async () => {
  if (!formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return
  emit('submit', {
    form: {
      ...form,
      semester: form.semester || undefined,
      paperType: form.paperType || undefined,
      year: form.year || undefined,
      sourceType: 'COMPOSED',
    },
    includeBasket: includeBasket.value && props.basketCount > 0,
  })
}
</script>

<template>
  <el-dialog
    :model-value="modelValue"
    class="paper-form-dialog max-h-[90vh]! w-[calc(100%-2rem)]! max-w-2xl!"
    header-class="p-0!"
    body-class="p-0!"
    footer-class="p-0!"
    align-center
    append-to-body
    :show-close="false"
    @close="handleClose"
  >
    <template #header>
      <div class="flex shrink-0 items-center justify-between border-b border-slate-100 bg-slate-50 px-6 py-4">
        <h3 class="flex items-center gap-2 text-base font-bold text-slate-800">
          <file-plus2 :size="18" class="text-brand-600" aria-hidden="true" />
          新建组卷
        </h3>
        <button
          type="button"
          aria-label="关闭弹窗"
          class="flex cursor-pointer border-none bg-transparent p-0 text-slate-400 transition-colors hover:text-slate-600"
          @click="handleClose"
        >
          <x :size="20" aria-hidden="true" />
        </button>
      </div>
    </template>

    <el-form ref="formRef" :model="form" :rules="formRules" label-position="top" class="flex flex-col gap-5 p-6">
      <!-- 试卷标题 -->
      <el-form-item prop="title" label="试卷标题">
        <el-input v-model="form.title" placeholder="请输入试卷标题" />
      </el-form-item>

      <div class="grid grid-cols-2 gap-x-4 gap-y-5">
        <!-- 学科 -->
        <el-form-item prop="subject" label="学科">
          <el-select v-model="form.subject" placeholder="学科" class="w-full">
            <el-option
              v-for="item in Subject.Options"
              :key="item.uid"
              :label="item.label"
              :value="item.value"
              :disabled="item.disabled"
            />
          </el-select>
        </el-form-item>

        <!-- 年级 -->
        <el-form-item prop="grade" label="年级">
          <el-select v-model="form.grade" placeholder="年级" clearable class="w-full">
            <el-option
              v-for="item in Grade.Options"
              :key="item.uid"
              :label="item.label"
              :value="item.value"
              :disabled="item.disabled"
            />
          </el-select>
        </el-form-item>

        <!-- 年份 -->
        <el-form-item prop="year" label="年份">
          <el-date-picker
            v-model="form.year"
            type="year"
            placeholder="年份"
            class="w-full!"
            value-format="YYYY"
            format="YYYY年"
            clearable
            :disabled-date="(time: Date) => time.getTime() > Date.now()"
          />
        </el-form-item>

        <!-- 学期 -->
        <el-form-item prop="semester" label="学期">
          <el-select v-model="form.semester" placeholder="学期" clearable class="w-full">
            <el-option
              v-for="item in Semester.Options"
              :key="item.uid"
              :label="item.label"
              :value="item.value"
              :disabled="item.disabled"
            />
          </el-select>
        </el-form-item>

        <!-- 地区 -->
        <el-form-item prop="region" label="地区">
          <el-cascader
            ref="regionCascaderRef"
            v-model="selectedRegionPath"
            :options="regionOptions"
            separator="·"
            clearable
            class="w-full"
            :placeholder="form.region || '地区'"
            :props="{ expandTrigger: 'hover', checkStrictly: true }"
            @change="handleRegionChange"
          />
        </el-form-item>

        <!-- 试卷类型 -->
        <el-form-item prop="paperType" label="试卷类型">
          <el-select v-model="form.paperType" placeholder="试卷类型" clearable class="w-full">
            <el-option
              v-for="item in PaperType.Options"
              :key="item.uid"
              :label="item.label"
              :value="item.value"
              :disabled="item.disabled"
            />
          </el-select>
        </el-form-item>

        <!-- 满分 -->
        <el-form-item prop="fullScore" label="满分">
          <el-input-number v-model="form.fullScore" :min="10" :max="300" class="w-full!">
            <template #suffix>
              <span>分</span>
            </template>
          </el-input-number>
        </el-form-item>

        <!-- 考试时间 -->
        <el-form-item prop="duration" label="考试时间">
          <el-input-number v-model="form.duration" :min="15" :max="240" class="w-full!">
            <template #suffix>
              <span>分钟</span>
            </template>
          </el-input-number>
        </el-form-item>
      </div>

      <div v-if="basketCount > 0">
        <el-checkbox v-model="includeBasket">
          同时导入左侧已选的 {{ basketCount }} 项原题到新试卷
        </el-checkbox>
      </div>
    </el-form>

    <template #footer>
      <div class="flex w-full justify-end gap-2 border-t border-slate-100 bg-slate-50 px-6 py-4">
        <el-button text @click="handleClose">取消</el-button>
        <el-button type="primary" :loading="loading" @click="handleSubmit">
          创建并编排{{ includeBasket && basketCount > 0 ? ` (${basketCount} 项入卷)` : '' }}
        </el-button>
      </div>
    </template>
  </el-dialog>
</template>
