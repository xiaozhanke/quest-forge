<script setup lang="ts">
defineOptions({
  name: 'LoginIndex',
})
</script>

<template>
  <div class="flex min-h-screen min-h-dvh items-center justify-center bg-slate-50 p-6 font-sans sm:p-8">
    <div class="animate-fade-in w-full max-w-md">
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
