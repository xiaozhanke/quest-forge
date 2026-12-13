<script setup lang="ts">
import { ArrowUp } from 'lucide-vue-next'

defineOptions({
  name: 'BackToTop',
})

const props = withDefaults(
  defineProps<{
    /** 向下滚动超过该像素阈值后显示按钮 */
    threshold?: number
    /** 按钮隐藏失去焦点时承接焦点的主容器（避免焦点跌落到 body） */
    focusTarget?: HTMLElement | null
  }>(),
  {
    threshold: 380,
    focusTarget: null,
  },
)

const sentinelRef = ref<HTMLElement | null>(null)
const buttonRef = ref<HTMLButtonElement | null>(null)
const visible = ref(false)
let observer: IntersectionObserver | null = null

const prefersReducedMotion = () =>
  typeof window !== 'undefined' && window.matchMedia('(prefers-reduced-motion: reduce)').matches

const restoreFocusToContainer = () => {
  props.focusTarget?.focus({ preventScroll: true })
}

const handleScrollToTop = () => {
  window.scrollTo({
    top: 0,
    behavior: prefersReducedMotion() ? 'auto' : 'smooth',
  })
  restoreFocusToContainer()
}

/**
 * 若按钮正处于键盘聚焦态时随滚动回到顶部而隐藏，则将焦点平滑移交至主内容区
 */
const handleFocusOut = (event: FocusEvent) => {
  if (!visible.value && !event.relatedTarget) {
    restoreFocusToContainer()
  }
}

onMounted(() => {
  const sentinel = sentinelRef.value
  if (!sentinel || typeof IntersectionObserver === 'undefined') return

  observer = new IntersectionObserver(
    (entries) => {
      const entry = entries[0]
      if (!entry) return
      const nextVisible = !entry.isIntersecting
      const wasFocused = document.activeElement === buttonRef.value
      visible.value = nextVisible
      if (!nextVisible && wasFocused) {
        restoreFocusToContainer()
      }
    },
    { threshold: 0 },
  )
  observer.observe(sentinel)
})

onBeforeUnmount(() => {
  observer?.disconnect()
  observer = null
})
</script>

<template>
  <!-- 顶部零占位滚动阈值哨兵（通过 IntersectionObserver 感知滚动，避免高频 scroll 监听） -->
  <div
    ref="sentinelRef"
    aria-hidden="true"
    class="pointer-events-none absolute top-0 left-0 w-px"
    :style="{ height: `${threshold}px` }"
  ></div>

  <!-- 右下角统一浮动操作栈：上方为页面级扩展入口插槽（如 DeepSeek 助手），下方为回到顶部按钮 -->
  <div
    class="pointer-events-none fixed right-4 bottom-5 z-30 flex flex-col items-center sm:right-6 sm:bottom-6"
  >
    <div id="floating-action-slot" class="pointer-events-auto flex flex-col items-center gap-2.5"></div>

    <div class="back-to-top-slot" :class="{ 'is-visible': visible }">
      <button
        ref="buttonRef"
        type="button"
        aria-label="回到顶部"
        title="回到顶部"
        :aria-hidden="!visible"
        :tabindex="visible ? 0 : -1"
        class="back-to-top-btn pointer-events-auto flex h-11 w-11 cursor-pointer items-center justify-center rounded-full border border-slate-200/85 bg-white/95 text-slate-600 shadow-lg shadow-slate-900/8 backdrop-blur-md transition-all duration-200 hover:-translate-y-0.5 hover:border-brand-200 hover:bg-white hover:text-brand-600 hover:shadow-xl hover:shadow-slate-900/12 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-600 active:scale-95"
        @click="handleScrollToTop"
        @focusout="handleFocusOut"
      >
        <arrow-up :size="18" aria-hidden="true" />
      </button>
    </div>
  </div>
</template>

<style scoped lang="scss">
/* 隐藏态彻底归零高度与外边距，确保上方浮动按钮紧贴底部无多余空白 */
.back-to-top-slot {
  max-height: 0;
  margin-top: 0;
  overflow: visible;
  opacity: 0;
  visibility: hidden;
  transform: translateY(10px) scale(0.92);
  pointer-events: none;
  transition:
    max-height 220ms cubic-bezier(0.22, 1, 0.36, 1),
    margin-top 220ms cubic-bezier(0.22, 1, 0.36, 1),
    opacity 200ms ease,
    transform 220ms cubic-bezier(0.22, 1, 0.36, 1),
    visibility 0ms linear 220ms;

  &.is-visible {
    max-height: 44px;
    margin-top: 10px;
    opacity: 1;
    visibility: visible;
    transform: translateY(0) scale(1);
    pointer-events: auto;
    transition:
      max-height 220ms cubic-bezier(0.22, 1, 0.36, 1),
      margin-top 220ms cubic-bezier(0.22, 1, 0.36, 1),
      opacity 200ms ease,
      transform 220ms cubic-bezier(0.22, 1, 0.36, 1),
      visibility 0ms linear 0ms;
  }

  @media (prefers-reduced-motion: reduce) {
    transition: none !important;
    transform: none !important;
  }
}
</style>
