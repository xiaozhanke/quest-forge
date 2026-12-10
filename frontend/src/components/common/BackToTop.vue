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

  <button
    ref="buttonRef"
    type="button"
    aria-label="回到顶部"
    title="回到顶部"
    :aria-hidden="!visible"
    :tabindex="visible ? 0 : -1"
    class="back-to-top-btn fixed right-4 bottom-5 z-30 flex h-11 w-11 cursor-pointer items-center justify-center rounded-full border border-slate-200/80 bg-white/90 text-slate-600 shadow-lg shadow-slate-200/60 backdrop-blur-md hover:border-brand-200 hover:bg-white hover:text-brand-600 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-600 active:scale-95 sm:right-6 sm:bottom-6"
    :class="{ 'is-visible': visible }"
    @click="handleScrollToTop"
    @focusout="handleFocusOut"
  >
    <arrow-up :size="18" aria-hidden="true" />
  </button>
</template>

<style scoped lang="scss">
.back-to-top-btn {
  visibility: hidden;
  opacity: 0;
  translate: 0 16px;
  pointer-events: none;
  transition:
    visibility 0ms linear 220ms,
    opacity 220ms ease,
    translate 220ms cubic-bezier(0.22, 1, 0.36, 1),
    color 150ms ease,
    border-color 150ms ease,
    background-color 150ms ease,
    transform 150ms ease;

  &.is-visible {
    visibility: visible;
    opacity: 1;
    translate: 0 0;
    pointer-events: auto;
    transition:
      visibility 0ms linear 0ms,
      opacity 220ms ease,
      translate 220ms cubic-bezier(0.22, 1, 0.36, 1),
      color 150ms ease,
      border-color 150ms ease,
      background-color 150ms ease,
      transform 150ms ease;

    &:hover {
      translate: 0 -2px;
    }
  }

  @media (prefers-reduced-motion: reduce) {
    transition: none !important;
    translate: none !important;

    &.is-visible {
      transition: none !important;
    }
  }
}
</style>
