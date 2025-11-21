<script setup lang="ts">
import { Plus, Delete, Edit, Search, Refresh, View } from '@element-plus/icons-vue'
import type { FormInstance, FormRules, Sort } from 'element-plus'
import TablePagination from '@/components/table-pagination/index.vue'
import { roleQueryPage, roleAdd, roleUpdate, roleDelete } from '@/api/system'
import type { RoleDTO, RoleVO } from '@/types/system'
import type { PageParams } from '@/types/api'

defineOptions({
  name: 'RoleManagement',
})

// 搜索表单引用
const searchFormRef = ref<FormInstance>()
// 搜索表单
const searchForm = reactive<Partial<RoleDTO>>({})

// 分页列表组件引用
const tablePaginationRef = ref<InstanceType<typeof TablePagination>>()
// 分页列表排序
const tableSort = ref<Sort>({
  prop: 'createTime',
  order: 'descending',
})

// 数据表单引用
const dataFormRef = ref<FormInstance>()
// 数据表单
const dataForm = reactive<RoleDTO>({} as RoleDTO)
// 数据表单校验规则
const dataFormRules = reactive<FormRules<RoleDTO>>({
  name: [{ required: true, message: '请输入角色名称', trigger: 'blur' }],
  code: [{ required: true, message: '请输入角色编码', trigger: 'blur' }],
})
// 数据表单弹窗控制
const dataDialogVisible = ref(false)
const dataDialogTitle = ref('')
const dataEditMode = ref(false)

// 详情弹窗控制
const detailDialogVisible = ref(false)
// 详情数据
const detailData = ref<RoleVO | null>(null)

/**
 * 分页列表组件的查询方法
 */
const queryMethod = async (queryParams: Partial<RoleDTO>, pageParams: PageParams) => {
  return roleQueryPage(queryParams, pageParams)
}

/**
 * 搜索查询
 */
const handleSearch = async () => {
  await searchFormRef.value?.validate((valid) => {
    if (valid) {
      tablePaginationRef.value?.queryPage(searchForm)
    }
  })
}

/**
 * 重置搜索
 */
const handleReset = async () => {
  searchFormRef.value?.resetFields()
  await handleSearch()
}

/**
 * 新增角色
 */
const handleRoleAdd = async () => {
  dataEditMode.value = false
  dataDialogTitle.value = '新增角色'
  // 重置表单
  Object.assign(dataForm, {
    id: undefined,
    name: '',
    code: '',
    description: '',
  })
  dataDialogVisible.value = true
  await nextTick(() => {
    dataFormRef.value?.clearValidate()
  })
}

/**
 * 编辑角色
 */
const handleRoleEdit = async (row: RoleVO) => {
  dataEditMode.value = true
  dataDialogTitle.value = '编辑角色'
  // 填充表单
  Object.assign(dataForm, { ...row })
  dataDialogVisible.value = true
  await nextTick(() => {
    dataFormRef.value?.clearValidate()
  })
}

/**
 * 数据表单提交
 */
const handleDataFormSubmit = async () => {
  await dataFormRef.value?.validate(async (valid) => {
    if (valid) {
      if (dataEditMode.value && dataForm.id) {
        await roleUpdate(dataForm.id, toRaw(dataForm))
        ElMessage.success('更新成功')
      } else {
        await roleAdd(toRaw(dataForm))
        ElMessage.success('创建成功')
      }
      dataDialogVisible.value = false
      // 刷新列表
      await handleSearch()
    }
  })
}

/**
 * 关闭数据表单弹窗
 */
const handleDataDialogClose = () => {
  dataDialogVisible.value = false
}

/**
 * 删除角色
 */
const handleRoleDelete = async (row: RoleVO) => {
  await ElMessageBox.confirm(`确认要删除角色 [${row.name}] 吗？`, '警告', {
    confirmButtonText: '确定',
    cancelButtonText: '取消',
    type: 'warning',
  }).then(async () => {
    await roleDelete(row.id)
    ElMessage.success('删除成功')
    await handleSearch()
  })
}

/**
 * 查看详情
 */
const handleRoleView = (row: RoleVO) => {
  detailData.value = { ...row }
  detailDialogVisible.value = true
}

/**
 * 关闭详情弹窗
 */
const handleDetailDialogClose = () => {
  detailDialogVisible.value = false
}

/**
 * 组件挂载完成执行搜索
 */
onMounted(async () => {
  await nextTick(async () => {
    await handleSearch()
  })
})
</script>

<template>
  <section class="role-management-section common-page-container">
    <!-- 搜索栏 -->
    <el-form ref="searchFormRef" :model="searchForm" class="search-panel-inline" inline>
      <el-row :gutter="16">
        <el-col :xs="24" :sm="12" :md="8" :lg="6" :xl="4">
          <el-form-item label="角色名称" prop="name">
            <el-input v-model="searchForm.name" placeholder="请输入角色名称" clearable @keyup.enter="handleSearch" />
          </el-form-item>
        </el-col>
        <el-col :xs="24" :sm="12" :md="8" :lg="6" :xl="4">
          <el-form-item label="角色编码" prop="code">
            <el-input v-model="searchForm.code" placeholder="请输入角色编码" clearable @keyup.enter="handleSearch" />
          </el-form-item>
        </el-col>
        <el-col :xs="24" :sm="24" :md="16" :lg="12" :xl="6">
          <el-form-item>
            <el-button type="primary" :icon="Search" @click="handleSearch">查询</el-button>
            <el-button type="info" plain :icon="Refresh" @click="handleReset">重置</el-button>
            <el-button type="primary" plain :icon="Plus" @click="handleRoleAdd">新增角色</el-button>
          </el-form-item>
        </el-col>
      </el-row>
    </el-form>

    <!-- 分页列表 -->
    <table-pagination
      ref="tablePaginationRef"
      border
      stripe
      highlight-current-row
      show-overflow-tooltip
      :default-sort="tableSort"
      :query-method="queryMethod"
    >
      <el-table-column prop="id" label="ID" width="54" fixed="left" align="center" />
      <el-table-column prop="name" label="角色名称" min-width="120" />
      <el-table-column prop="code" label="角色编码" min-width="120">
        <template #default="{ row }">
          <el-tag>{{ row.code }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="description" label="角色描述" min-width="140" />
      <el-table-column prop="createTime" label="创建时间" width="164" sortable>
        <template #default="{ row }">
          <el-tooltip :content="`创建人: ${row.createUser}`" placement="top">
            {{ $formatDateTime(row.createTime) }}
          </el-tooltip>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="212" fixed="right" align="center">
        <template #default="{ row }">
          <el-button link type="info" :icon="View" @click="handleRoleView(row)">查看</el-button>
          <el-button link type="primary" :icon="Edit" @click="handleRoleEdit(row)">编辑</el-button>
          <el-button link type="danger" :icon="Delete" @click="handleRoleDelete(row)">删除</el-button>
        </template>
      </el-table-column>
    </table-pagination>

    <!-- 新增/编辑弹窗 -->
    <el-dialog v-model="dataDialogVisible" :title="dataDialogTitle" width="500px">
      <el-form ref="dataFormRef" :model="dataForm" :rules="dataFormRules" label-width="80px">
        <el-form-item label="角色名称" prop="name">
          <el-input v-model="dataForm.name" placeholder="请输入角色名称" />
        </el-form-item>
        <el-form-item label="角色编码" prop="code">
          <el-input v-model="dataForm.code" placeholder="请输入角色编码 (例如: ADMIN)" />
        </el-form-item>
        <el-form-item label="角色描述" prop="description">
          <el-input
            v-model="dataForm.description"
            type="textarea"
            :autosize="{ minRows: 3 }"
            placeholder="请输入角色描述"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="handleDataDialogClose">取消</el-button>
        <el-button type="primary" @click="handleDataFormSubmit">确定</el-button>
      </template>
    </el-dialog>

    <!-- 查看详情弹窗 -->
    <el-dialog v-model="detailDialogVisible" title="角色详情" width="600px">
      <el-descriptions v-if="detailData" :column="1" :label-width="120" border>
        <el-descriptions-item label="角色 ID">
          {{ detailData.id }}
        </el-descriptions-item>
        <el-descriptions-item label="角色名称">
          {{ detailData.name }}
        </el-descriptions-item>
        <el-descriptions-item label="角色编码">
          <el-tag>{{ detailData.code }}</el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="角色描述">
          {{ detailData.description }}
        </el-descriptions-item>
        <el-descriptions-item label="创建用户">
          <el-tag type="info" size="small">{{ detailData.createUser }}</el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="创建时间">
          {{ $formatDateTime(detailData.createTime) }}
        </el-descriptions-item>
        <el-descriptions-item label="更新用户">
          <el-tag type="info" size="small">{{ detailData.updateUser }}</el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="更新时间">
          {{ $formatDateTime(detailData.updateTime) }}
        </el-descriptions-item>
      </el-descriptions>
      <template #footer>
        <el-button @click="handleDetailDialogClose">关闭</el-button>
      </template>
    </el-dialog>
  </section>
</template>
