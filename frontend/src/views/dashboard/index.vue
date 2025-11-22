<script setup lang="ts">
import { ref, computed } from 'vue'
import { useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { UploadCloud, ChevronRight, Library, FileText, MoreVertical, BrainCircuit, Plus } from 'lucide-vue-next'

defineOptions({
  name: 'DashboardIndex',
})

const router = useRouter()
const authStore = useAuthStore()

const userNickname = computed(() => authStore.profile?.nickname || '用户')

const recentActivities = ref([
  {
    icon: BrainCircuit,
    theme: 'blue',
    title: 'AI 解析完成',
    desc: '高一数学期中复习卷.pdf (共12题)',
    time: '2小时前',
  },
  {
    icon: FileText,
    theme: 'emerald',
    title: '试卷已导出',
    desc: '历史必修一单元测试导出为 PDF',
    time: '5小时前',
  },
  {
    icon: Plus,
    theme: 'blue',
    title: '试题已入库',
    desc: '5 道新题目添加到化学题库',
    time: '1天前',
  },
])

const navigateTo = async (path: string) => {
  await router.push(path)
}

const openUploadModal = () => {
  // TODO: Implement upload modal logic
  console.log('Open upload modal')
}
</script>

<template>
  <div class="dashboard-container">
    <header class="dashboard-header">
      <h1 class="title">
        早上好,<span class="highlight">{{ userNickname }}</span>
      </h1>
      <p class="subtitle">
        您的智能备课工作台已就绪。DeepSeek 智脑为您处理了
        <span class="count">12</span> 道新试题。
      </p>
    </header>

    <!-- Quick Actions Grid -->
    <div class="actions-grid">
      <!-- Action Card 1: Upload -->
      <button class="action-card is-upload" @click="openUploadModal">
        <div class="bg-decoration"></div>
        <div class="card-content">
          <div class="icon-box">
            <UploadCloud :size="24" />
          </div>
          <h3 class="card-title">智能导入</h3>
          <p class="card-desc">拖拽上传整卷 PDF 或图片。<br />OCR + DeepSeek 批量解析。</p>
        </div>
        <div class="card-footer">开始导入 <ChevronRight :size="16" /></div>
      </button>

      <!-- Action Card 2: Bank -->
      <button class="action-card is-bank" @click="navigateTo('/bank')">
        <div class="bg-decoration"></div>
        <div class="card-content">
          <div class="icon-box">
            <Library :size="24" />
          </div>
          <h3 class="card-title">资源题库</h3>
          <p class="card-desc">管理您的 2,450+ 精选试题资源。<br />支持编辑、打标、查重。</p>
        </div>
        <div class="card-footer">进入题库 <ChevronRight :size="16" /></div>
      </button>

      <!-- Action Card 3: Studio -->
      <button class="action-card is-studio" @click="navigateTo('/studio')">
        <div class="bg-decoration"></div>
        <div class="card-content">
          <div class="icon-box">
            <FileText :size="24" />
          </div>
          <h3 class="card-title">试卷工坊</h3>
          <p class="card-desc">可视化组卷。<br />拖拽排版，一键导出 Word/PDF。</p>
        </div>
        <div class="card-footer">新建试卷 <ChevronRight :size="16" /></div>
      </button>
    </div>

    <!-- Analytics / Recent Section -->
    <div class="info-grid">
      <div class="recent-card">
        <div class="card-header">
          <h3>最近动态</h3>
          <button class="more-btn">
            <MoreVertical :size="20" />
          </button>
        </div>
        <div class="activity-list">
          <div v-for="(item, i) in recentActivities" :key="i" class="activity-item">
            <div class="activity-icon" :class="item.theme">
              <component :is="item.icon" :size="20" />
            </div>
            <div class="activity-info">
              <h4>{{ item.title }}</h4>
              <p>{{ item.desc }}</p>
            </div>
            <span class="activity-time">{{ item.time }}</span>
          </div>
        </div>
      </div>

      <div class="status-card">
        <div class="bg-glow"></div>
        <div class="card-content">
          <h3 class="status-title">系统状态</h3>
          <p class="status-desc">所有服务运行正常</p>

          <div class="status-bars">
            <div class="status-item">
              <div class="status-label">
                <span class="label-text"><Library :size="12" /> 存储空间</span>
                <span>75%</span>
              </div>
              <div class="progress-track">
                <div class="progress-fill blue" style="width: 75%"></div>
              </div>
            </div>
            <div class="status-item">
              <div class="status-label">
                <span class="label-text"><BrainCircuit :size="12" /> AI 算力配额</span>
                <span>90%</span>
              </div>
              <div class="progress-track">
                <div class="progress-fill emerald" style="width: 90%"></div>
              </div>
            </div>
          </div>
        </div>

        <button class="settings-btn">系统设置</button>
      </div>
    </div>
  </div>
</template>

<style scoped lang="scss">
@keyframes fadeIn {
  from {
    opacity: 0;
    transform: translateY(10px);
  }
  to {
    opacity: 1;
    transform: translateY(0);
  }
}

.dashboard-container {
  max-width: 72rem; // max-w-6xl
  margin: 0 auto;
  padding-top: 0.5rem;
  padding-bottom: 5rem;
  display: flex;
  flex-direction: column;
  gap: 2rem;
  animation: fadeIn 0.5s ease-out;
}

.dashboard-header {
  .title {
    font-size: 1.875rem; // text-3xl
    font-weight: 700;
    color: #0f172a; // slate-900
    margin-bottom: 0.5rem;
    letter-spacing: -0.025em;

    .highlight {
      color: #2563eb; // blue-600
      font-weight: 700;
    }
  }

  .subtitle {
    color: #64748b; // slate-500

    .count {
      font-weight: 500;
      color: #0f172a; // slate-900
    }
  }
}

.actions-grid {
  display: grid;
  grid-template-columns: 1fr;
  gap: 2rem;

  @media (min-width: 768px) {
    grid-template-columns: repeat(3, 1fr);
  }
}

.action-card {
  position: relative;
  height: 16rem; // h-64
  border-radius: 1.5rem; // rounded-3xl
  text-align: left;
  overflow: hidden;
  padding: 2rem;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  cursor: pointer;
  transition: all 0.3s;
  border: 1px solid transparent;

  &:hover {
    box-shadow:
      0 20px 25px -5px rgba(0, 0, 0, 0.1),
      0 10px 10px -5px rgba(0, 0, 0, 0.04); // hover:shadow-xl
    transform: translateY(-0.25rem); // hover:-translate-y-1
  }

  // Background Decorations & Base Styles per Type
  &.is-upload {
    background: linear-gradient(to bottom right, #2563eb, #1d4ed8); // blue-600 to blue-700
    box-shadow:
      0 10px 15px -3px rgba(0, 0, 0, 0.1),
      0 4px 6px -2px rgba(0, 0, 0, 0.05);

    .bg-decoration {
      position: absolute;
      top: 0;
      right: 0;
      width: 12rem;
      height: 12rem;
      background-color: white;
      opacity: 0.1;
      border-radius: 9999px;
      margin-right: -4rem;
      margin-top: -4rem;
      filter: blur(40px);
      transition: transform 0.7s;
    }

    &:hover .bg-decoration {
      transform: scale(1.5);
    }

    .icon-box {
      background-color: rgba(255, 255, 255, 0.2);
      backdrop-filter: blur(12px);
      color: white;
      box-shadow: inset 0 2px 4px 0 rgba(0, 0, 0, 0.06);
    }

    .card-title {
      color: white;
    }

    .card-desc {
      color: #dbeafe; // blue-100
    }

    .card-footer {
      color: white;
    }
  }

  &.is-bank {
    background-color: white;
    border-color: #e2e8f0; // slate-200
    box-shadow: 0 1px 2px 0 rgba(0, 0, 0, 0.05);

    &:hover {
      border-color: #bfdbfe; // blue-200
    }

    .bg-decoration {
      position: absolute;
      top: 0;
      right: 0;
      width: 8rem;
      height: 8rem;
      background-color: #eff6ff; // blue-50
      border-radius: 9999px;
      margin-right: -2.5rem;
      margin-top: -2.5rem;
      opacity: 0.6;
      transition: transform 0.5s;
    }

    &:hover .bg-decoration {
      transform: scale(1.5);
    }

    .icon-box {
      background-color: #dbeafe; // blue-100
      color: #2563eb; // blue-600
    }

    .card-title {
      color: #0f172a; // slate-900
    }

    .card-desc {
      color: #64748b; // slate-500
    }

    .card-footer {
      color: #2563eb; // blue-600
    }
  }

  &.is-studio {
    background-color: white;
    border-color: #e2e8f0; // slate-200
    box-shadow: 0 1px 2px 0 rgba(0, 0, 0, 0.05);

    &:hover {
      border-color: #a7f3d0; // emerald-200
    }

    .bg-decoration {
      position: absolute;
      top: 0;
      right: 0;
      width: 8rem;
      height: 8rem;
      background-color: #ecfdf5; // emerald-50
      border-radius: 9999px;
      margin-right: -2.5rem;
      margin-top: -2.5rem;
      opacity: 0.6;
      transition: transform 0.5s;
    }

    &:hover .bg-decoration {
      transform: scale(1.5);
    }

    .icon-box {
      background-color: #d1fae5; // emerald-100
      color: #059669; // emerald-600
    }

    .card-title {
      color: #0f172a; // slate-900
    }

    .card-desc {
      color: #64748b; // slate-500
    }

    .card-footer {
      color: #059669; // emerald-600
    }
  }

  // Common Internal Elements
  .relative-content {
    position: relative;
    z-index: 10;
  }

  .icon-box {
    width: 3rem;
    height: 3rem;
    border-radius: 1rem;
    display: flex;
    align-items: center;
    justify-content: center;
    margin-bottom: 1rem;
    position: relative;
    z-index: 10;
  }

  .card-title {
    font-size: 1.5rem;
    font-weight: 700;
    margin-bottom: 0.5rem;
    position: relative;
    z-index: 10;
  }

  .card-desc {
    font-size: 0.875rem;
    font-weight: 500;
    line-height: 1.625;
    position: relative;
    z-index: 10;
  }

  .card-footer {
    position: relative;
    z-index: 10;
    display: flex;
    align-items: center;
    font-size: 0.875rem;
    font-weight: 600;
    transition: gap 0.2s;

    &:hover {
      gap: 0.5rem;
    }
  }
}

.info-grid {
  display: grid;
  grid-template-columns: 1fr;
  gap: 2rem;

  @media (min-width: 1024px) {
    grid-template-columns: 2fr 1fr;
  }
}

.recent-card {
  background-color: white;
  border-radius: 1.5rem;
  padding: 2rem;
  border: 1px solid #f1f5f9; // slate-100
  box-shadow: 0 1px 2px 0 rgba(0, 0, 0, 0.05);

  .card-header {
    display: flex;
    align-items: center;
    justify-content: space-between;
    margin-bottom: 1.5rem;

    h3 {
      font-size: 1.125rem;
      font-weight: 700;
      color: #1e293b; // slate-800
    }

    .more-btn {
      color: #94a3b8; // slate-400
      cursor: pointer;
      background: transparent;
      border: none;
      transition: color 0.2s;

      &:hover {
        color: #2563eb; // blue-600
      }
    }
  }
}

.activity-list {
  display: flex;
  flex-direction: column;
  gap: 1rem;
}

.activity-item {
  display: flex;
  align-items: flex-start;
  padding: 1rem;
  border-radius: 1rem;
  transition: background-color 0.2s;
  cursor: pointer;
  border: 1px solid transparent;

  &:hover {
    background-color: #f8fafc; // slate-50
    border-color: #f1f5f9; // slate-100
  }

  .activity-icon {
    width: 2.5rem;
    height: 2.5rem;
    border-radius: 0.75rem;
    display: flex;
    align-items: center;
    justify-content: center;
    margin-right: 1rem;
    flex-shrink: 0;

    &.blue {
      background-color: #eff6ff; // blue-50
      color: #2563eb; // blue-600
    }
    &.emerald {
      background-color: #ecfdf5; // emerald-50
      color: #059669; // emerald-600
    }
  }

  .activity-info {
    flex: 1;

    h4 {
      font-size: 0.875rem;
      font-weight: 700;
      color: #0f172a; // slate-900
    }

    p {
      font-size: 0.875rem;
      color: #64748b; // slate-500
    }
  }

  .activity-time {
    font-size: 0.75rem;
    color: #94a3b8; // slate-400
    font-weight: 500;
  }
}

.status-card {
  background-color: #0f172a; // slate-900
  border-radius: 1.5rem;
  padding: 2rem;
  color: white;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  position: relative;
  overflow: hidden;

  .bg-glow {
    position: absolute;
    top: 0;
    right: 0;
    width: 16rem;
    height: 16rem;
    background-color: #3b82f6; // blue-500
    opacity: 0.2;
    border-radius: 9999px;
    filter: blur(64px);
    margin-right: -4rem;
    margin-top: -4rem;
  }

  .card-content {
    position: relative;
    z-index: 10;
  }

  .status-title {
    font-size: 1.125rem;
    font-weight: 700;
    margin-bottom: 0.25rem;
  }

  .status-desc {
    color: #94a3b8; // slate-400
    font-size: 0.875rem;
    margin-bottom: 1.5rem;
  }

  .status-bars {
    display: flex;
    flex-direction: column;
    gap: 1.25rem;
  }

  .status-item {
    .status-label {
      display: flex;
      justify-content: space-between;
      font-size: 0.75rem;
      margin-bottom: 0.5rem;
      color: #cbd5e1; // slate-300

      .label-text {
        display: flex;
        align-items: center;
        gap: 0.25rem;
      }
    }

    .progress-track {
      width: 100%;
      background-color: #334155; // slate-700
      border-radius: 9999px;
      height: 0.375rem; // 1.5
    }

    .progress-fill {
      height: 100%;
      border-radius: 9999px;
      transition: width 1s;

      &.blue {
        background-color: #60a5fa; // blue-400
      }
      &.emerald {
        background-color: #34d399; // emerald-400
      }
    }
  }

  .settings-btn {
    margin-top: 2rem;
    width: 100%;
    padding: 0.75rem;
    background-color: rgba(255, 255, 255, 0.1);
    backdrop-filter: blur(12px);
    border-radius: 0.75rem;
    font-size: 0.875rem;
    font-weight: 500;
    transition: background-color 0.2s;
    border: 1px solid rgba(255, 255, 255, 0.1);
    position: relative;
    z-index: 10;
    cursor: pointer;
    color: white;

    &:hover {
      background-color: rgba(255, 255, 255, 0.2);
    }
  }
}
</style>
