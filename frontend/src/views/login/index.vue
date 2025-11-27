<script setup lang="ts">
import { UploadCloud, Library } from 'lucide-vue-next'
import logoImg from '@/assets/images/logo.jpeg'

defineOptions({
  name: 'LoginIndex',
})
</script>

<template>
  <div class="min-h-screen flex bg-slate-50 font-sans">
    <!-- 左侧 - 艺术/抽象背景 -->
    <div class="hidden lg:flex lg:w-1/2 relative overflow-hidden bg-slate-900 items-center justify-center p-12">
      <!-- 抽象背景形状 -->
      <div
        class="absolute top-[-20%] left-[-20%] w-[80%] h-[80%] bg-brand-600 rounded-full mix-blend-multiply filter blur-[120px] opacity-50 animate-pulse-slow"
      ></div>
      <div
        class="absolute bottom-[-20%] right-[-20%] w-[80%] h-[80%] bg-purple-600 rounded-full mix-blend-multiply filter blur-[120px] opacity-50 animate-pulse-slow"
        style="animation-delay: 1.5s"
      ></div>
      <div
        class="absolute top-[20%] right-[10%] w-[40%] h-[40%] bg-emerald-500 rounded-full mix-blend-multiply filter blur-[100px] opacity-30 animate-pulse-slow"
        style="animation-delay: 0.5s"
      ></div>

      <!-- 内容区域 -->
      <div class="relative z-10 max-w-lg text-white">
        <div class="mb-8 flex items-center gap-3">
          <div
            class="w-12 h-12 bg-white/10 backdrop-blur-md border border-white/20 rounded-xl shadow-2xl overflow-hidden"
          >
            <img :src="logoImg" class="w-full h-full object-cover" alt="Logo" />
          </div>
          <span class="text-2xl font-bold tracking-tight">QuestForge</span>
        </div>
        <h1 class="text-5xl font-bold leading-tight mb-6">
          重塑教育资源的<br />
          <span class="text-transparent bg-clip-text bg-linear-to-r from-brand-300 to-purple-300">熔炼与新生</span>
        </h1>
        <p class="text-slate-300 text-lg leading-relaxed mb-8">
          结合 DeepSeek 深度求索 AI 模型，为您提供智能化的试题解析、归类与组卷体验。让教研工作回归创造本质。
        </p>
        <div class="flex gap-4">
          <div class="px-4 py-3 bg-white/10 backdrop-blur-md rounded-lg border border-white/10 flex items-center gap-3">
            <upload-cloud class="text-brand-300" :size="20" />
            <div class="text-sm">
              <div class="font-bold">智能导入</div>
              <div class="text-slate-400 text-xs">批量 OCR 解析</div>
            </div>
          </div>
          <div class="px-4 py-3 bg-white/10 backdrop-blur-md rounded-lg border border-white/10 flex items-center gap-3">
            <library class="text-purple-300" :size="20" />
            <div class="text-sm">
              <div class="font-bold">精准归档</div>
              <div class="text-slate-400 text-xs">多维知识图谱</div>
            </div>
          </div>
        </div>
      </div>
    </div>

    <!-- 右侧 - 登录/注册表单 -->
    <div class="w-full lg:w-1/2 flex items-center justify-center p-8 animate-fade-in bg-white lg:bg-transparent">
      <div class="w-full max-w-md">
        <router-view v-slot="{ Component }">
          <transition name="fade" mode="out-in">
            <component :is="Component" />
          </transition>
        </router-view>

        <footer class="mt-8 pt-8 border-t border-slate-100 text-center text-xs text-slate-400">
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
