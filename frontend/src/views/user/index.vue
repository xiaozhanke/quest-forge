<script setup lang="ts">
import { Settings, X, User as UserIcon, Lock, BrainCircuit } from 'lucide-vue-next'
import UserProfile from './UserProfile.vue'
import UserPassword from './UserPassword.vue'
import UserKey from './UserKey.vue'

defineOptions({
  name: 'UserCenter',
})

const props = withDefaults(
  defineProps<{
    initialTab?: 'profile' | 'security' | 'api'
  }>(),
  {
    initialTab: 'profile',
  },
)

const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void
}>()

const activeTab = ref<'profile' | 'security' | 'api'>('profile')

const tabs = [
  { id: 'profile', label: '个人资料', icon: UserIcon },
  { id: 'security', label: '安全设置', icon: Lock },
  { id: 'api', label: '系统配置', icon: BrainCircuit },
] as const

const handleClose = () => {
  emit('update:modelValue', false)
}

// 监听 initialTab 变化，在打开时设置初始页签
watch(
  () => props.initialTab,
  (newTab) => {
    activeTab.value = newTab
  },
  { immediate: true },
)
</script>

<template>
  <el-dialog
    class="max-h-[90vh]! w-[calc(100%-2rem)]! max-w-2xl!"
    header-class="p-0!"
    body-class="p-0!"
    align-center
    destroy-on-close
    :show-close="false"
    @close="handleClose"
  >
    <template #header>
      <div class="flex shrink-0 items-center justify-between border-b border-slate-100 bg-slate-50 p-6">
        <h3 class="flex items-center gap-2 font-bold text-slate-800">
          <settings :size="18" class="text-slate-500" />
          个人设置
        </h3>
        <button
          class="flex cursor-pointer border-none bg-transparent p-0 text-slate-400 transition-colors hover:text-slate-600"
          @click="handleClose"
        >
          <x :size="20" />
        </button>
      </div>
    </template>

    <div class="flex flex-1 flex-col md:flex-row">
      <div
        class="flex w-full shrink-0 gap-1 overflow-x-auto border-b border-slate-100 bg-slate-50 p-2 md:w-48 md:flex-col md:border-r md:border-b-0 md:p-4"
      >
        <button
          v-for="tab in tabs"
          :key="tab.id"
          class="flex w-auto shrink-0 cursor-pointer items-center gap-2 rounded-lg border-none px-4 py-2.5 text-left text-sm font-medium whitespace-nowrap transition-all md:w-full"
          :class="
            activeTab === tab.id
              ? 'text-brand-600 bg-white shadow-sm ring-1 ring-slate-100'
              : 'bg-transparent text-slate-500 hover:bg-slate-100'
          "
          @click="activeTab = tab.id"
        >
          <component :is="tab.icon" :size="16" /> {{ tab.label }}
        </button>
      </div>

      <div class="flex flex-1 flex-col overflow-y-auto p-4 sm:p-6 md:p-8">
        <div class="flex-1">
          <transition mode="out-in" enter-active-class="animate-fade-in" leave-active-class="animate-fade-out">
            <user-profile v-if="activeTab === 'profile'" @close="handleClose" />
            <user-password v-else-if="activeTab === 'security'" @close="handleClose" />
            <user-key v-else-if="activeTab === 'api'" @close="handleClose" />
          </transition>
        </div>
      </div>
    </div>
  </el-dialog>
</template>
