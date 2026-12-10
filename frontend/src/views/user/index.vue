<script setup lang="ts">
import { Settings, X, User as UserIcon, Lock, BrainCircuit } from 'lucide-vue-next'
import UserProfile from './UserProfile.vue'
import UserPassword from './UserPassword.vue'
import UserKey from './UserKey.vue'

defineOptions({
  name: 'UserCenter',
})

type UserTabId = 'profile' | 'security' | 'api'

const props = withDefaults(
  defineProps<{
    initialTab?: UserTabId
  }>(),
  {
    initialTab: 'profile',
  },
)

const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void
}>()

const activeTab = ref<UserTabId>('profile')
const tabButtonRefs = ref<Array<HTMLButtonElement | null>>([])
const panelStageRef = ref<HTMLElement | null>(null)
const panelRefs = ref<Partial<Record<UserTabId, HTMLElement | null>>>({})
let heightTransitionToken = 0
let heightTransitionTimer: ReturnType<typeof setTimeout> | null = null

const tabs = [
  { id: 'profile', label: '个人资料', icon: UserIcon },
  { id: 'security', label: '安全设置', icon: Lock },
  { id: 'api', label: '系统配置', icon: BrainCircuit },
] as const

const setTabButtonRef = (el: unknown, index: number) => {
  tabButtonRefs.value[index] = el instanceof HTMLButtonElement ? el : null
}

const setPanelRef = (el: unknown, tabId: UserTabId) => {
  panelRefs.value[tabId] = el instanceof HTMLElement ? el : null
}

const clearStageInlineStyles = () => {
  if (heightTransitionTimer) {
    clearTimeout(heightTransitionTimer)
    heightTransitionTimer = null
  }
  const stage = panelStageRef.value
  if (!stage) return
  stage.style.transition = ''
  stage.style.height = ''
  stage.style.overflow = ''
}

/**
 * 切换页签并让模态窗外框高度平滑伸缩（无中间塌缩帧、无快照拉伸变形）
 */
const switchTab = async (nextTab: UserTabId) => {
  if (activeTab.value === nextTab) return

  const stage = panelStageRef.value
  const prefersReducedMotion =
    typeof window !== 'undefined' && window.matchMedia('(prefers-reduced-motion: reduce)').matches

  if (!stage || prefersReducedMotion) {
    clearStageInlineStyles()
    activeTab.value = nextTab
    return
  }

  const token = ++heightTransitionToken
  if (heightTransitionTimer) {
    clearTimeout(heightTransitionTimer)
    heightTransitionTimer = null
  }

  // 1. 临时关闭过渡并锁定当前渲染高度（支持连续快速切换中途丝滑衔接）
  const fromHeight = stage.getBoundingClientRect().height
  stage.style.transition = 'none'
  stage.style.height = `${fromHeight}px`
  stage.style.overflow = 'hidden'

  // 2. 切换目标页签并测量新面板的自然高度
  activeTab.value = nextTab
  await nextTick()
  if (token !== heightTransitionToken) return

  const targetPanel = panelRefs.value[nextTab]
  if (!targetPanel) {
    clearStageInlineStyles()
    return
  }

  const toHeight = targetPanel.getBoundingClientRect().height
  if (Math.abs(toHeight - fromHeight) < 1) {
    clearStageInlineStyles()
    return
  }

  // 3. 强制提交起点高度帧，再恢复过渡平滑伸缩至目标高度
  void stage.offsetHeight
  stage.style.transition = ''
  stage.style.height = `${toHeight}px`

  const finishTransition = () => {
    if (token !== heightTransitionToken) return
    clearStageInlineStyles()
  }

  const onTransitionEnd = (event: TransitionEvent) => {
    if (event.target !== stage || event.propertyName !== 'height') return
    stage.removeEventListener('transitionend', onTransitionEnd)
    finishTransition()
  }
  stage.addEventListener('transitionend', onTransitionEnd)

  // 兜底定时器，避免异常中断导致高度长期锁死
  heightTransitionTimer = setTimeout(() => {
    stage.removeEventListener('transitionend', onTransitionEnd)
    finishTransition()
  }, 360)
}

const handleOpen = () => {
  clearStageInlineStyles()
  activeTab.value = props.initialTab
}

const handleClose = () => {
  clearStageInlineStyles()
  emit('update:modelValue', false)
}

/**
 * 支持方向键与 Home/End 在标签间切换（selection follows focus）
 */
const handleTabKeydown = (e: KeyboardEvent, currentIndex: number) => {
  let nextIndex: number | null = null
  if (e.key === 'ArrowDown' || e.key === 'ArrowRight') {
    nextIndex = (currentIndex + 1) % tabs.length
  } else if (e.key === 'ArrowUp' || e.key === 'ArrowLeft') {
    nextIndex = (currentIndex - 1 + tabs.length) % tabs.length
  } else if (e.key === 'Home') {
    nextIndex = 0
  } else if (e.key === 'End') {
    nextIndex = tabs.length - 1
  }
  if (nextIndex === null) return

  e.preventDefault()
  const targetTab = tabs[nextIndex]
  if (!targetTab) return
  void switchTab(targetTab.id)
  tabButtonRefs.value[nextIndex]?.focus()
}

// 监听 initialTab 变化，在打开时设置初始页签
watch(
  () => props.initialTab,
  (newTab) => {
    clearStageInlineStyles()
    activeTab.value = newTab
  },
  { immediate: true },
)

onBeforeUnmount(() => {
  clearStageInlineStyles()
})
</script>

<template>
  <el-dialog
    class="max-h-[90vh]! w-[calc(100%-2rem)]! max-w-2xl!"
    header-class="p-0!"
    body-class="p-0!"
    align-center
    destroy-on-close
    :show-close="false"
    @open="handleOpen"
    @close="handleClose"
  >
    <template #header>
      <div class="flex shrink-0 items-center justify-between border-b border-slate-100 bg-slate-50 p-6">
        <h3 class="flex items-center gap-2 font-bold text-slate-800">
          <settings :size="18" class="text-slate-500" aria-hidden="true" />
          个人设置
        </h3>
        <button
          type="button"
          aria-label="关闭个人设置"
          class="flex min-h-6 min-w-6 cursor-pointer items-center justify-center rounded-md border-none bg-transparent p-0 text-slate-400 transition-colors hover:text-slate-600 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-600"
          @click="handleClose"
        >
          <x :size="20" aria-hidden="true" />
        </button>
      </div>
    </template>

    <div class="flex flex-1 flex-col md:flex-row">
      <div
        role="tablist"
        aria-label="个人设置分类"
        class="flex w-full shrink-0 gap-1 overflow-x-auto border-b border-slate-100 bg-slate-50 p-2 md:w-48 md:flex-col md:border-r md:border-b-0 md:p-4"
      >
        <button
          v-for="(tab, index) in tabs"
          :id="`user-tab-${tab.id}`"
          :key="tab.id"
          :ref="(el) => setTabButtonRef(el, index)"
          type="button"
          role="tab"
          :aria-selected="activeTab === tab.id"
          :tabindex="activeTab === tab.id ? 0 : -1"
          class="user-settings-tab relative flex w-auto shrink-0 cursor-pointer items-center gap-2 rounded-lg border-none px-4 py-2.5 text-left text-sm font-medium whitespace-nowrap transition-colors focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-600 md:w-full"
          @click="switchTab(tab.id)"
          @keydown="handleTabKeydown($event, index)"
        >
          <component :is="tab.icon" :size="16" aria-hidden="true" />
          <span>{{ tab.label }}</span>
        </button>
      </div>

      <!-- 面板容器：外框高度随页签自然高度平滑伸缩，各页签通过 v-show 保活不重复销毁请求 -->
      <div class="flex-1 overflow-y-auto p-4 sm:p-6 md:p-8">
        <div ref="panelStageRef" class="user-tab-stage -mx-1 px-1">
          <div
            v-show="activeTab === 'profile'"
            :ref="(el) => setPanelRef(el, 'profile')"
            role="tabpanel"
            aria-labelledby="user-tab-profile"
            class="user-tab-panel"
          >
            <user-profile @close="handleClose" />
          </div>

          <div
            v-show="activeTab === 'security'"
            :ref="(el) => setPanelRef(el, 'security')"
            role="tabpanel"
            aria-labelledby="user-tab-security"
            class="user-tab-panel"
          >
            <user-password @close="handleClose" />
          </div>

          <div
            v-show="activeTab === 'api'"
            :ref="(el) => setPanelRef(el, 'api')"
            role="tabpanel"
            aria-labelledby="user-tab-api"
            class="user-tab-panel"
          >
            <user-key @close="handleClose" />
          </div>
        </div>
      </div>
    </div>
  </el-dialog>
</template>

<style scoped lang="scss">
.user-settings-tab {
  background-color: transparent;
  color: var(--color-slate-500);

  &:hover {
    background-color: var(--color-slate-100);
    color: var(--color-slate-700);
  }

  &[aria-selected='true'] {
    background-color: var(--color-white);
    color: var(--color-brand-600);
    box-shadow: 0 1px 2px 0 rgb(0 0 0 / 0.05);

    /* 非纯色形状指示器（桌面左侧竖条 / 移动端底部下划线），不改变标签尺寸且兼容高对比度模式 */
    &::after {
      content: '';
      position: absolute;
      inset-inline: 0.75rem;
      inset-block-end: 0;
      border-block-end: 2.5px solid currentColor;
      border-radius: 9999px;
    }

    @media (min-width: 768px) {
      &::after {
        inset-inline: 0 auto;
        inset-block: 0.5rem;
        border-block-end: none;
        border-inline-start: 3px solid currentColor;
      }
    }
  }
}

.user-tab-stage {
  transition: height 280ms cubic-bezier(0.22, 1, 0.36, 1);

  @media (prefers-reduced-motion: reduce) {
    transition: none !important;
  }
}

.user-tab-panel {
  animation: user-tab-fade-in 200ms ease both;

  @media (prefers-reduced-motion: reduce) {
    animation: none !important;
  }
}

@keyframes user-tab-fade-in {
  from {
    opacity: 0;
  }
  to {
    opacity: 1;
  }
}
</style>
