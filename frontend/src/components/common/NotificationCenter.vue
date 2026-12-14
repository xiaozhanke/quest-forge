<script setup lang="ts">
import {
  AlertCircle,
  Bell,
  CheckCheck,
  CheckCircle2,
  FileSearch,
  Info,
  Loader2,
  Trash2,
} from 'lucide-vue-next'
import { useNotificationStore } from '@/stores/notification'
import type { UserNotification } from '@/types/notification'
import { formatRelativeTime } from '@/utils/formatter/formatDateTime'

defineOptions({
  name: 'NotificationCenter',
})

const emit = defineEmits<{
  (e: 'navigate', notification: UserNotification): void
}>()

const notificationStore = useNotificationStore()
const popoverVisible = ref(false)

const unreadBadgeText = computed(() => {
  if (notificationStore.unreadCount <= 0) return ''
  return notificationStore.unreadCount > 99 ? '99+' : String(notificationStore.unreadCount)
})

const hasReadItems = computed(() => notificationStore.items.some((item) => item.isRead))

const handlePopoverShow = () => {
  void notificationStore.fetchNotifications(true)
}

const handleFilterChange = (onlyUnread: boolean) => {
  void notificationStore.setUnreadOnly(onlyUnread)
}

const handleItemClick = async (item: UserNotification) => {
  if (!item.isRead) {
    try {
      await notificationStore.markAsRead(item.id)
    } catch {
      // 标已读失败不阻断跳转
    }
  }
  popoverVisible.value = false
  emit('navigate', item)
}

const handleMarkAllRead = async () => {
  if (notificationStore.unreadCount === 0) return
  await notificationStore.markAllAsRead()
}

const handleDeleteItem = async (id: string) => {
  await notificationStore.removeNotification(id)
}

const handleClearRead = async () => {
  await notificationStore.clearRead()
}

const handleLoadMore = async () => {
  await notificationStore.fetchNotifications(false)
}

const resolveItemVisual = (item: UserNotification) => {
  if (item.eventType === 'IMPORT_MD_READY') {
    return {
      icon: FileSearch,
      bg: 'bg-brand-50',
      color: 'text-brand-600',
    }
  }
  if (item.eventType === 'IMPORT_COMPLETED' || item.level === 'SUCCESS') {
    return {
      icon: CheckCircle2,
      bg: 'bg-green-50',
      color: 'text-green-600',
    }
  }
  if (item.eventType === 'IMPORT_FAILED' || item.level === 'ERROR') {
    return {
      icon: AlertCircle,
      bg: 'bg-red-50',
      color: 'text-red-600',
    }
  }
  return {
    icon: Info,
    bg: 'bg-slate-100',
    color: 'text-slate-600',
  }
}
</script>

<template>
  <el-popover
    v-model:visible="popoverVisible"
    placement="bottom-end"
    :width="390"
    trigger="click"
    popper-class="notification-center-popover p-0! rounded-2xl! border-slate-200! shadow-xl!"
    @show="handlePopoverShow"
  >
    <template #reference>
      <button
        type="button"
        :aria-label="
          notificationStore.unreadCount > 0
            ? `消息通知，${notificationStore.unreadCount} 条未读`
            : '消息通知'
        "
        :aria-expanded="popoverVisible"
        class="relative flex h-8 w-8 cursor-pointer items-center justify-center rounded-full border-none bg-slate-100 p-0 text-slate-500 transition-all hover:bg-slate-200 hover:text-slate-800 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-600 active:scale-95 motion-reduce:transition-none motion-reduce:active:scale-100"
        title="消息通知"
      >
        <bell :size="16" aria-hidden="true" />
        <span
          v-if="notificationStore.unreadCount > 0"
          aria-hidden="true"
          class="absolute -top-1 -right-1 flex h-4 min-w-4 items-center justify-center rounded-full bg-red-500 px-1 text-[10px] leading-none font-bold text-white tabular-nums ring-2 ring-white"
        >
          {{ unreadBadgeText }}
        </span>
      </button>
    </template>

    <div class="flex flex-col overflow-hidden rounded-2xl bg-white">
      <!-- 头部 -->
      <div class="flex items-center justify-between border-b border-slate-100 bg-slate-50/80 px-4 py-3">
        <div class="flex items-center gap-2">
          <h2 class="text-sm font-bold text-slate-800">消息通知</h2>
          <span
            v-if="notificationStore.unreadCount > 0"
            class="rounded-full bg-brand-100 px-2 py-0.5 text-[11px] font-semibold text-brand-700 tabular-nums"
          >
            {{ notificationStore.unreadCount }} 未读
          </span>
        </div>

        <div class="flex items-center gap-2">
          <div role="group" aria-label="筛选消息范围" class="flex rounded-full bg-slate-200/70 p-0.5 text-xs">
            <button
              type="button"
              :aria-pressed="!notificationStore.unreadOnly"
              class="min-h-6 cursor-pointer rounded-full border-none px-2.5 py-0.5 font-medium transition-colors focus-visible:outline-2 focus-visible:outline-offset-1 focus-visible:outline-brand-600"
              :class="
                !notificationStore.unreadOnly
                  ? 'bg-white text-slate-800 shadow-2xs'
                  : 'bg-transparent text-slate-500 hover:text-slate-700'
              "
              @click="handleFilterChange(false)"
            >
              全部
            </button>
            <button
              type="button"
              :aria-pressed="notificationStore.unreadOnly"
              class="min-h-6 cursor-pointer rounded-full border-none px-2.5 py-0.5 font-medium transition-colors focus-visible:outline-2 focus-visible:outline-offset-1 focus-visible:outline-brand-600"
              :class="
                notificationStore.unreadOnly
                  ? 'bg-white text-slate-800 shadow-2xs'
                  : 'bg-transparent text-slate-500 hover:text-slate-700'
              "
              @click="handleFilterChange(true)"
            >
              未读
            </button>
          </div>
          <button
            type="button"
            aria-label="全部标记为已读"
            :aria-disabled="notificationStore.unreadCount === 0"
            class="flex min-h-6 cursor-pointer items-center gap-1 rounded-md border-none bg-transparent px-1.5 py-1 text-xs font-medium text-brand-600 transition-colors hover:text-brand-700 focus-visible:outline-2 focus-visible:outline-offset-1 focus-visible:outline-brand-600 aria-disabled:cursor-not-allowed aria-disabled:opacity-40"
            @click="handleMarkAllRead"
          >
            <check-check :size="14" aria-hidden="true" />
            <span>全读</span>
          </button>
        </div>
      </div>

      <!-- 列表内容 -->
      <div class="max-h-96 min-h-44 overflow-y-auto">
        <div
          v-if="notificationStore.loading && notificationStore.items.length === 0"
          class="flex h-44 items-center justify-center text-slate-400"
        >
          <loader2 :size="20" class="animate-spin motion-reduce:animate-none" aria-hidden="true" />
          <span class="sr-only">正在加载消息通知</span>
        </div>

        <div
          v-else-if="notificationStore.items.length === 0"
          class="flex h-44 flex-col items-center justify-center px-6 text-center text-slate-400"
        >
          <bell :size="26" class="mb-2 text-slate-300" aria-hidden="true" />
          <p class="text-xs font-medium text-slate-500">
            {{ notificationStore.unreadOnly ? '暂无未读消息' : '暂无消息通知' }}
          </p>
          <p class="mt-1 text-[11px] text-slate-400">试卷解析完成、AI 拆题入库或异常时将实时推送提醒</p>
        </div>

        <ul v-else role="list" class="m-0 list-none divide-y divide-slate-100 p-0">
          <li
            v-for="item in notificationStore.items"
            :key="item.id"
            class="notification-row group relative flex items-start gap-1 pr-2 transition-colors hover:bg-slate-50"
            :class="!item.isRead ? 'bg-brand-50/35' : 'bg-white'"
          >
            <!-- 未读指示点 -->
            <span
              v-if="!item.isRead"
              aria-hidden="true"
              class="bg-brand-500 pointer-events-none absolute top-4 left-1.5 h-1.5 w-1.5 rounded-full"
            />

            <!-- 主体操作按钮（原生 <button>，与右侧删除按钮平级避免嵌套交互控件） -->
            <button
              type="button"
              class="flex min-w-0 flex-1 cursor-pointer items-start gap-3 border-none bg-transparent py-3 pr-1 pl-4 text-left focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-brand-600"
              @click="handleItemClick(item)"
            >
              <span
                class="flex h-8 w-8 shrink-0 items-center justify-center rounded-xl"
                :class="[resolveItemVisual(item).bg, resolveItemVisual(item).color]"
              >
                <component :is="resolveItemVisual(item).icon" :size="16" aria-hidden="true" />
              </span>

              <span class="min-w-0 flex-1">
                <span class="flex items-start justify-between gap-2">
                  <span class="truncate text-xs font-semibold text-slate-800">
                    {{ item.title }}
                    <span v-if="!item.isRead" class="sr-only">（未读）</span>
                  </span>
                  <span class="shrink-0 text-[11px] text-slate-400 tabular-nums">
                    {{ formatRelativeTime(item.createTime) }}
                  </span>
                </span>
                <span class="mt-1 line-clamp-2 block text-xs leading-relaxed text-slate-500">
                  {{ item.content }}
                </span>
              </span>
            </button>

            <!-- 独立删除按钮：满足 24x24px 最小触控尺寸，且在键盘聚焦与无悬停设备上始终可见 -->
            <button
              type="button"
              :aria-label="`删除消息：${item.title}`"
              class="notification-delete-btn mt-2.5 flex min-h-6 min-w-6 shrink-0 cursor-pointer items-center justify-center rounded-md border-none bg-transparent p-1 text-slate-400 transition-all hover:bg-red-50 hover:text-red-500 focus-visible:outline-2 focus-visible:outline-offset-1 focus-visible:outline-red-500"
              title="删除消息"
              @click="handleDeleteItem(item.id)"
            >
              <trash2 :size="14" aria-hidden="true" />
            </button>
          </li>
        </ul>
      </div>

      <!-- 底部状态与操作 -->
      <div class="flex items-center justify-between border-t border-slate-100 bg-slate-50/60 px-4 py-2.5 text-xs">
        <div class="flex items-center gap-1.5 text-[11px] text-slate-500">
          <span
            class="h-1.5 w-1.5 rounded-full"
            :class="notificationStore.connected ? 'bg-green-500' : 'bg-amber-400'"
            aria-hidden="true"
          />
          <span>{{ notificationStore.connected ? '实时推送已连接' : '重连中...' }}</span>
        </div>

        <div class="flex items-center gap-3">
          <button
            v-if="notificationStore.hasMore"
            type="button"
            class="min-h-6 cursor-pointer rounded border-none bg-transparent px-1 text-xs font-medium text-brand-600 hover:text-brand-700 focus-visible:outline-2 focus-visible:outline-offset-1 focus-visible:outline-brand-600"
            :disabled="notificationStore.loading"
            @click="handleLoadMore"
          >
            加载更多
          </button>
          <button
            v-if="hasReadItems && !notificationStore.unreadOnly"
            type="button"
            class="min-h-6 cursor-pointer rounded border-none bg-transparent px-1 text-xs text-slate-500 hover:text-red-600 focus-visible:outline-2 focus-visible:outline-offset-1 focus-visible:outline-red-500"
            @click="handleClearRead"
          >
            清空已读
          </button>
        </div>
      </div>
    </div>
  </el-popover>
</template>

<style scoped>
.notification-delete-btn {
  opacity: 0;
}

.notification-row:hover .notification-delete-btn,
.notification-row:focus-within .notification-delete-btn {
  opacity: 1;
}

@media (hover: none) {
  .notification-delete-btn {
    opacity: 1;
  }
}
</style>
