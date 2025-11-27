<script setup lang="ts">
import { Settings, X, User as UserIcon, Lock, BrainCircuit } from 'lucide-vue-next'
import UserProfile from './UserProfile.vue'
import UserPassword from './UserPassword.vue'
import UserKey from './UserKey.vue'

defineOptions({
  name: 'UserCenter',
})

const props = defineProps<{
  modelValue: boolean
}>()

const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void
}>()

const activeTab = ref<'profile' | 'security' | 'api'>('profile')

const handleClose = () => {
  emit('update:modelValue', false)
}
</script>

<template>
  <transition name="dialog-fade">
    <div
      v-if="props.modelValue"
      class="fixed inset-0 z-60 flex items-center justify-center bg-slate-900/40 backdrop-blur-sm p-4"
      @click="handleClose"
    >
      <div
        class="dialog-content bg-white w-full max-w-2xl rounded-2xl shadow-2xl overflow-hidden flex flex-col max-h-[90vh]"
        @click.stop
      >
        <div class="p-6 border-b border-slate-100 flex justify-between items-center bg-slate-50 shrink-0">
          <h3 class="font-bold text-slate-800 flex items-center gap-2">
            <settings :size="18" class="text-slate-500" />
            个人设置
          </h3>
          <button
            class="text-slate-400 hover:text-slate-600 border-none bg-transparent cursor-pointer p-0 flex transition-colors"
            @click="handleClose"
          >
            <x :size="20" />
          </button>
        </div>

        <div class="flex flex-col md:flex-row flex-1 overflow-hidden">
          <div
            class="w-full md:w-48 bg-slate-50 border-b md:border-b-0 md:border-r border-slate-100 p-2 md:p-4 flex md:flex-col gap-1 overflow-x-auto shrink-0"
          >
            <button
              class="w-auto md:w-full text-left px-4 py-2.5 rounded-lg text-sm font-medium flex items-center gap-2 transition-all whitespace-nowrap shrink-0 border-none cursor-pointer"
              :class="
                activeTab === 'profile'
                  ? 'bg-white text-brand-600 shadow-sm ring-1 ring-slate-100'
                  : 'text-slate-500 hover:bg-slate-100 bg-transparent'
              "
              @click="activeTab = 'profile'"
            >
              <user-icon :size="16" /> 个人资料
            </button>
            <button
              class="w-auto md:w-full text-left px-4 py-2.5 rounded-lg text-sm font-medium flex items-center gap-2 transition-all whitespace-nowrap shrink-0 border-none cursor-pointer"
              :class="
                activeTab === 'security'
                  ? 'bg-white text-brand-600 shadow-sm ring-1 ring-slate-100'
                  : 'text-slate-500 hover:bg-slate-100 bg-transparent'
              "
              @click="activeTab = 'security'"
            >
              <lock :size="16" /> 安全设置
            </button>
            <button
              class="w-auto md:w-full text-left px-4 py-2.5 rounded-lg text-sm font-medium flex items-center gap-2 transition-all whitespace-nowrap shrink-0 border-none cursor-pointer"
              :class="
                activeTab === 'api'
                  ? 'bg-white text-brand-600 shadow-sm ring-1 ring-slate-100'
                  : 'text-slate-500 hover:bg-slate-100 bg-transparent'
              "
              @click="activeTab = 'api'"
            >
              <brain-circuit :size="16" /> 系统配置
            </button>
          </div>

          <div class="flex-1 p-4 sm:p-6 md:p-8 overflow-y-auto flex flex-col">
            <div class="flex-1">
              <transition name="fade" mode="out-in">
                <user-profile v-if="activeTab === 'profile'" @close="handleClose" />
                <user-password v-else-if="activeTab === 'security'" @close="handleClose" />
                <user-key v-else-if="activeTab === 'api'" @close="handleClose" />
              </transition>
            </div>
          </div>
        </div>
      </div>
    </div>
  </transition>
</template>

<style scoped>
.fade-enter-active,
.fade-leave-active {
  transition: opacity 0.2s ease;
}

.fade-enter-from,
.fade-leave-to {
  opacity: 0;
}
</style>
