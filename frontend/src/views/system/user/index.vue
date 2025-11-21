<script setup lang="ts">
import { Plus, Delete, Edit, Search, Refresh, User, View } from '@element-plus/icons-vue'
import type { FormInstance, FormRules, Sort } from 'element-plus'
import TablePagination from '@/components/table-pagination/index.vue'
import { userQueryPage, userAdd, userUpdate, userDelete, userAssignRoles, roleQueryList } from '@/api/system'
import type { UserDTO, UserVO, RoleVO } from '@/types/system'
import type { PageParams } from '@/types/api'

defineOptions({
  name: 'UserManagement',
})

// 搜索表单引用
const searchFormRef = ref<FormInstance>()
// 搜索表单
const searchForm = reactive<Partial<UserDTO>>({})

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
const dataForm = reactive<UserDTO>({} as UserDTO)
// 数据表单校验规则
const dataFormRules = reactive<FormRules<UserDTO>>({
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }],
  nickname: [{ required: true, message: '请输入用户昵称', trigger: 'blur' }],
  password: [
    {
      validator: (rule, value, callback) => {
        if (!dataEditMode.value && !value) {
          callback(new Error('创建用户时密码不能为空'))
        } else {
          callback()
        }
      },
      trigger: 'blur',
    },
  ],
  email: [{ type: 'email', message: '邮箱格式不正确', trigger: 'blur' }],
  phone: [{ pattern: /^1[3-9]\d{9}$/, message: '手机号格式不正确', trigger: 'blur' }],
})
// 数据表单弹窗控制
const dataDialogVisible = ref(false)
const dataDialogTitle = ref('')
const dataEditMode = ref(false)

// 详情弹窗控制
const detailDialogVisible = ref(false)
// 详情数据
const detailData = ref<UserVO | null>(null)

// 角色分配弹窗控制
const roleAssignDialogVisible = ref(false)
const roleAssignLoading = ref(false)
const currentAssignUserId = ref<number | null>(null)
// 所有可用角色列表
const roleList = ref<RoleVO[]>([])
// 选中的角色编码列表
const selectedRoleCodes = ref<string[]>([])

/**
 * 分页列表组件的查询方法
 */
const queryMethod = async (queryParams: Partial<UserDTO>, pageParams: PageParams) => {
  return userQueryPage(queryParams, pageParams)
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
 * 新增用户
 */
const handleUserAdd = async () => {
  dataEditMode.value = false
  dataDialogTitle.value = '新增用户'
  // 重置表单
  Object.assign(dataForm, {
    id: undefined,
    username: '',
    nickname: '',
    email: '',
    phone: '',
    password: '',
  })
  dataDialogVisible.value = true
  await nextTick(() => {
    dataFormRef.value?.clearValidate()
  })
}

/**
 * 编辑用户
 */
const handleUserEdit = async (row: UserVO) => {
  dataEditMode.value = true
  dataDialogTitle.value = '编辑用户'
  // 填充表单
  Object.assign(dataForm, { ...row })
  // 编辑时不回显密码
  dataForm.password = ''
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
        // 更新时如果密码为空则移除该字段(防止覆盖)
        const updateData = { ...toRaw(dataForm) }
        if (!updateData.password) delete updateData.password

        await userUpdate(dataForm.id, updateData)
        ElMessage.success('更新成功')
      } else {
        await userAdd(toRaw(dataForm))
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
 * 删除用户
 */
const handleUserDelete = async (row: UserVO) => {
  await ElMessageBox.confirm(`确认要删除用户 [${row.username}] 吗？`, '警告', {
    confirmButtonText: '确定',
    cancelButtonText: '取消',
    type: 'warning',
  }).then(async () => {
    await userDelete(row.id)
    ElMessage.success('删除成功')
    await handleSearch()
  })
}

/**
 * 查看详情
 */
const handleUserView = (row: UserVO) => {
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
 * 加载所有角色列表
 */
const loadAllRoles = async () => {
  roleAssignLoading.value = true
  try {
    // 获取所有角色列表
    roleList.value = await roleQueryList({})
  } finally {
    roleAssignLoading.value = false
  }
}

/**
 * 打开角色分配弹窗
 */
const handleRoleAssign = async (row: UserVO) => {
  currentAssignUserId.value = row.id
  selectedRoleCodes.value = []

  // 如果角色列表为空，则加载
  if (roleList.value.length === 0) {
    await loadAllRoles()
  }

  // 回显用户当前角色
  if (row.roles) {
    selectedRoleCodes.value = row.roles.map((role) => role.code)
  }

  roleAssignDialogVisible.value = true
}

/**
 * 提交角色分配
 */
const handleRoleAssignSubmit = async () => {
  if (!currentAssignUserId.value) return

  await userAssignRoles(currentAssignUserId.value, selectedRoleCodes.value)
  ElMessage.success('角色分配成功')
  roleAssignDialogVisible.value = false
  // 刷新列表以更新角色信息
  await handleSearch()
}

/**
 * 关闭角色分配弹窗
 */
const handleRoleAssignClose = () => {
  roleAssignDialogVisible.value = false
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
  <section class="user-management-section common-page-container">
    <!-- 搜索栏 -->
    <el-form ref="searchFormRef" :model="searchForm" class="search-panel-inline" inline>
      <el-row :gutter="16">
        <el-col :xs="24" :sm="12" :md="8" :lg="6" :xl="4">
          <el-form-item label="用户名" prop="username">
            <el-input v-model="searchForm.username" placeholder="请输入用户名" clearable @keyup.enter="handleSearch" />
          </el-form-item>
        </el-col>
        <el-col :xs="24" :sm="12" :md="8" :lg="6" :xl="4">
          <el-form-item label="用户昵称" prop="nickname">
            <el-input
              v-model="searchForm.nickname"
              placeholder="请输入用户昵称"
              clearable
              @keyup.enter="handleSearch"
            />
          </el-form-item>
        </el-col>
        <el-col :xs="24" :sm="24" :md="16" :lg="12" :xl="6">
          <el-form-item>
            <el-button type="primary" :icon="Search" @click="handleSearch">查询</el-button>
            <el-button type="info" plain :icon="Refresh" @click="handleReset">重置</el-button>
            <el-button type="primary" plain :icon="Plus" @click="handleUserAdd">新增用户</el-button>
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
      <el-table-column prop="username" label="用户名" min-width="120" />
      <el-table-column prop="nickname" label="用户昵称" min-width="120" />
      <el-table-column prop="email" label="邮箱" min-width="160" />
      <el-table-column prop="phone" label="手机号" width="120" />
      <el-table-column prop="createTime" label="创建时间" width="164" sortable>
        <template #default="{ row }">
          <el-tooltip :content="`创建人: ${row.createUser}`" placement="top">
            {{ $formatDateTime(row.createTime) }}
          </el-tooltip>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="306" fixed="right" align="center">
        <template #default="{ row }">
          <el-button link type="info" :icon="View" @click="handleUserView(row)">查看</el-button>
          <el-button link type="primary" :icon="Edit" @click="handleUserEdit(row)">编辑</el-button>
          <el-button link type="warning" :icon="User" @click="handleRoleAssign(row)">分配角色</el-button>
          <el-button link type="danger" :icon="Delete" @click="handleUserDelete(row)">删除</el-button>
        </template>
      </el-table-column>
    </table-pagination>

    <!-- 新增/编辑弹窗 -->
    <el-dialog v-model="dataDialogVisible" :title="dataDialogTitle" width="500px">
      <el-form ref="dataFormRef" :model="dataForm" :rules="dataFormRules" label-width="80px">
        <el-form-item label="用户名" prop="username">
          <el-input v-model="dataForm.username" :disabled="dataEditMode" placeholder="请输入用户名" />
        </el-form-item>
        <el-form-item label="用户昵称" prop="nickname">
          <el-input v-model="dataForm.nickname" placeholder="请输入用户昵称" />
        </el-form-item>
        <el-form-item v-if="!dataEditMode" label="密码" prop="password">
          <el-input v-model="dataForm.password" type="password" show-password placeholder="请输入登录密码" />
        </el-form-item>
        <el-form-item label="邮箱" prop="email">
          <el-input v-model="dataForm.email" placeholder="请输入邮箱" />
        </el-form-item>
        <el-form-item label="手机号" prop="phone">
          <el-input v-model="dataForm.phone" placeholder="请输入手机号" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="handleDataDialogClose">取消</el-button>
        <el-button type="primary" @click="handleDataFormSubmit">确定</el-button>
      </template>
    </el-dialog>

    <!-- 查看详情弹窗 -->
    <el-dialog v-model="detailDialogVisible" title="用户详情" width="600px">
      <el-descriptions v-if="detailData" :column="1" :label-width="120" border>
        <el-descriptions-item label="用户 ID">
          {{ detailData.id }}
        </el-descriptions-item>
        <el-descriptions-item label="用户名">
          {{ detailData.username }}
        </el-descriptions-item>
        <el-descriptions-item label="用户昵称">
          {{ detailData.nickname }}
        </el-descriptions-item>
        <el-descriptions-item label="手机号码">
          {{ detailData.phone }}
        </el-descriptions-item>
        <el-descriptions-item label="电子邮箱">
          {{ detailData.email }}
        </el-descriptions-item>
        <el-descriptions-item label="用户角色">
          <template v-if="detailData.roles && detailData.roles.length">
            <el-tag v-for="role in detailData.roles" :key="role.code" size="small" class="mr-2">
              {{ role.name }}
            </el-tag>
          </template>
          <span v-else>无</span>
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

    <!-- 分配角色弹窗 -->
    <el-dialog v-model="roleAssignDialogVisible" title="分配角色" width="500px">
      <div v-loading="roleAssignLoading">
        <el-alert title="注意：这将覆盖用户当前拥有的所有角色" type="warning" :closable="false" class="mb-4" />
        <el-form label-width="80px">
          <el-form-item label="选择角色">
            <el-select v-model="selectedRoleCodes" multiple placeholder="请选择角色" style="width: 100%">
              <el-option
                v-for="role in roleList"
                :key="role.id"
                :label="`${role.name} (${role.code})`"
                :value="role.code"
              />
            </el-select>
          </el-form-item>
        </el-form>
      </div>
      <template #footer>
        <el-button @click="handleRoleAssignClose">取消</el-button>
        <el-button type="primary" @click="handleRoleAssignSubmit">保存分配</el-button>
      </template>
    </el-dialog>
  </section>
</template>

<style lang="scss" scoped>
.mb-4 {
  margin-bottom: 16px;
}
.mr-2 {
  margin-right: 8px;
}
</style>
