<script setup lang="ts">
import { Edit3, X } from 'lucide-vue-next'
import { updatePaper } from '@/api/paper'
import type { Paper, PaperForm } from '@/types/paper'
import type { RegionOption } from '@/types/region'
import type { FormInstance, FormRules, CascaderInstance } from 'element-plus'
import { Grade, Subject, Semester } from '@/enums/modules/common'
import { ExamSpec, PaperType } from '@/enums/modules/paper'

defineOptions({
  name: 'PaperFormDialog',
})

const props = defineProps<{
  modelValue: boolean
  paper: Paper | null
  regionOptions: RegionOption[]
}>()

const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void
  (e: 'success'): void
}>()

const regionCascaderRef = ref<CascaderInstance>()
const selectedRegion = ref<number[]>([])

const formRef = ref<FormInstance>()
const form = ref<PaperForm>({} as PaperForm)
const formRules = reactive<FormRules<PaperForm>>({
  title: [{ required: true, message: '试卷标题不能为空', trigger: 'blur' }],
})

watch(
  () => props.modelValue,
  (val) => {
    if (val && props.paper) {
      // 直接复制属性，避免逐个字段赋值
      form.value = { ...props.paper }
      // 清空地区选中状态，等待用户操作
      selectedRegion.value = []
      // 这里的 nextTick 是为了确保表单数据更新后再清除校验
      void nextTick(() => {
        formRef.value?.clearValidate()
      })
    }
  },
  { immediate: true },
)

const handleClose = () => {
  emit('update:modelValue', false)
}

const handleSave = async () => {
  if (!formRef.value) return
  await formRef.value.validate(async (valid) => {
    if (valid) {
      if (form.value.id) {
        try {
          await updatePaper(form.value.id, form.value)
          ElMessage.success('保存成功')
          emit('success')
          handleClose()
        } catch {
          ElMessage.error('保存失败')
        }
      }
    }
  })
}

/**
 * 地区选择变化
 */
const handleRegionChange = () => {
  const [firstNode] = regionCascaderRef.value?.getCheckedNodes(false) ?? []
  if (firstNode) {
    // 使用中文间隔号拼接完整路径 label
    form.value.region = firstNode.pathLabels.join('·')
  } else {
    form.value.region = ''
  }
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
    :show-close="false"
    @close="handleClose"
  >
    <template #header>
      <div class="flex shrink-0 items-center justify-between border-b border-slate-100 bg-slate-50 px-6 py-4">
        <h3 class="flex items-center gap-2 text-base font-bold text-slate-800">
          <edit-3 :size="18" class="text-brand-600" />
          编辑试卷信息
        </h3>
        <button
          class="flex cursor-pointer border-none bg-transparent p-0 text-slate-400 transition-colors hover:text-slate-600"
          @click="handleClose"
        >
          <x :size="20" />
        </button>
      </div>
    </template>

    <el-form ref="formRef" :model="form" :rules="formRules" label-position="top" class="flex flex-col gap-4 p-6">
      <!-- 标题 -->
      <el-form-item prop="title" label="试卷标题">
        <el-input v-model="form.title" placeholder="试卷标题" />
      </el-form-item>

      <div class="grid grid-cols-2 gap-4">
        <!-- 学科 -->
        <el-form-item prop="subject" label="学科">
          <el-select v-model="form.subject" placeholder="学科" clearable>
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
          <el-select v-model="form.grade" placeholder="年级" clearable>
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
          <el-select v-model="form.semester" placeholder="学期" clearable>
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
            v-model="selectedRegion"
            separator="·"
            clearable
            class="w-full"
            :options="regionOptions"
            :placeholder="form.region || '地区'"
            :props="{ expandTrigger: 'hover' }"
            @change="handleRegionChange"
          />
        </el-form-item>

        <!-- 试卷类型 -->
        <el-form-item prop="paperType" label="试卷类型">
          <el-select v-model="form.paperType" placeholder="试卷类型" clearable>
            <el-option
              v-for="item in PaperType.Options"
              :key="item.uid"
              :label="item.label"
              :value="item.value"
              :disabled="item.disabled"
            />
          </el-select>
        </el-form-item>

        <!-- 考试规格 -->
        <el-form-item prop="examSpec" label="考试规格">
          <el-select v-model="form.examSpec" placeholder="考试规格" clearable>
            <el-option
              v-for="item in ExamSpec.Options"
              :key="item.uid"
              :label="item.label"
              :value="item.value"
              :disabled="item.disabled"
            />
          </el-select>
        </el-form-item>

        <!-- 满分 -->
        <el-form-item prop="fullScore" label="满分">
          <el-input-number v-model="form.fullScore" :min="0" :max="999" class="w-full!">
            <template #suffix>
              <span>分</span>
            </template>
          </el-input-number>
        </el-form-item>

        <!-- 考试时间 -->
        <el-form-item prop="duration" label="考试时间">
          <el-input-number v-model="form.duration" :min="0" :max="999" class="w-full!">
            <template #suffix>
              <span>分钟</span>
            </template>
          </el-input-number>
        </el-form-item>
      </div>

      <!-- 试卷描述 -->
      <el-form-item prop="description" label="试卷描述">
        <el-input
          v-model="form.description"
          type="textarea"
          placeholder="试卷描述"
          :autosize="{ minRows: 2 }"
          resize="none"
          clearable
        />
      </el-form-item>
    </el-form>

    <template #footer>
      <div class="flex w-full justify-end gap-2 border-t border-slate-100 bg-slate-50 px-6 py-4">
        <el-button text @click="handleClose">取消</el-button>
        <el-button type="primary" @click="handleSave">保存修改</el-button>
      </div>
    </template>
  </el-dialog>
</template>

<style lang="scss">
.paper-form-dialog {
  .el-cascader .el-input__inner::placeholder {
    color: var(--el-text-color-regular);
  }
}
</style>
