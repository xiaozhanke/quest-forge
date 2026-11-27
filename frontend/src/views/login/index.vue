<script setup lang="ts">
import { UploadCloud, Library } from 'lucide-vue-next'
import logoImg from '@/assets/images/logo.jpeg'

defineOptions({
  name: 'LoginIndex',
})
</script>

<template>
  <div class="flex min-h-screen min-h-dvh bg-slate-50 font-sans">
    <!-- 左侧 - 艺术/抽象背景 -->
    <div class="relative hidden items-center justify-center overflow-hidden bg-slate-900 p-12 lg:flex lg:w-1/2">
      <!-- 抽象背景形状 -->
      <div
        class="bg-brand-600 animate-pulse-slow motion-reduce:animate-none absolute top-[-20%] left-[-20%] h-[80%] w-[80%] rounded-full opacity-50 mix-blend-multiply blur-[120px] filter"
      ></div>
      <div
        class="animate-pulse-slow motion-reduce:animate-none absolute right-[-20%] bottom-[-20%] h-[80%] w-[80%] rounded-full bg-purple-600 opacity-50 mix-blend-multiply blur-[120px] filter"
        style="animation-delay: 1.5s"
      ></div>
      <div
        class="animate-pulse-slow motion-reduce:animate-none absolute top-[20%] right-[10%] h-[40%] w-[40%] rounded-full bg-emerald-500 opacity-30 mix-blend-multiply blur-[100px] filter"
        style="animation-delay: 0.5s"
      ></div>

      <!-- 内容区域 -->
      <div class="relative z-10 max-w-lg text-white">
        <div class="mb-8 flex items-center gap-3">
          <div
            class="h-12 w-12 overflow-hidden rounded-xl border border-white/20 bg-white/10 shadow-2xl backdrop-blur-md"
          >
            <img :src="logoImg" width="48" height="48" class="h-full w-full object-cover" alt="QuestForge 徽标" />
          </div>
          <span class="text-2xl font-bold tracking-tight">QuestForge</span>
        </div>
        <h1 class="mb-6 text-5xl leading-tight font-bold">
          重塑教育资源的<br />
          <span class="from-brand-300 bg-linear-to-r to-purple-300 bg-clip-text text-transparent">熔炼与新生</span>
        </h1>
        <p class="mb-8 text-lg leading-relaxed text-slate-300">
          结合 DeepSeek 深度求索 AI 模型，为您提供智能化的试题解析、归类与组卷体验。让教研工作回归创造本质。
        </p>
        <div class="flex gap-4">
          <div class="flex items-center gap-3 rounded-lg border border-white/10 bg-white/10 px-4 py-3 backdrop-blur-md">
            <upload-cloud class="text-brand-300" :size="20" />
            <div class="text-sm">
              <div class="font-bold">智能导入</div>
              <div class="text-xs text-slate-400">批量 OCR 解析</div>
            </div>
          </div>
          <div class="flex items-center gap-3 rounded-lg border border-white/10 bg-white/10 px-4 py-3 backdrop-blur-md">
            <library class="text-purple-300" :size="20" />
            <div class="text-sm">
              <div class="font-bold">精准归档</div>
              <div class="text-xs text-slate-400">多维知识图谱</div>
            </div>
          </div>
        </div>
      </div>
    </div>

    <!-- 右侧 - 登录/注册表单 -->
    <div class="animate-fade-in flex w-full items-center justify-center p-8 lg:w-1/2 lg:bg-transparent">
      <div class="w-full max-w-md">
        <router-view v-slot="{ Component }">
          <transition name="fade" mode="out-in">
            <component :is="Component" />
          </transition>
        </router-view>

        <footer class="mt-8 border-t border-slate-100 pt-8 text-center text-xs text-slate-500">
          &copy; {{ new Date().getFullYear() }} QuestForge Inc. All rights reserved.
        </footer>
      </div>
    </div>
  </div>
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
