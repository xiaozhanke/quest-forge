import { defineStore } from 'pinia'
import type { Question } from '@/types/question'

export const usePaperStore = defineStore('paper', {
  state: () => ({
    basket: [] as Question[],
  }),

  getters: {
    count: (state) => state.basket.length,
    questionIds: (state) => state.basket.map((question) => question.id),
  },

  actions: {
    addQuestion(question: Question) {
      if (!this.hasQuestion(question.id)) {
        this.basket.push(question)
        ElMessage.success('已加入试题篮')
      } else {
        ElMessage.warning('试题已在篮中')
      }
    },

    removeQuestion(questionId: string) {
      const index = this.basket.findIndex((question) => question.id === questionId)
      if (index > -1) {
        this.basket.splice(index, 1)
        ElMessage.info('已移除试题')
      }
    },

    toggleQuestion(question: Question) {
      if (this.hasQuestion(question.id)) {
        this.removeQuestion(question.id)
      } else {
        this.addQuestion(question)
      }
    },

    clearBasket() {
      this.basket = []
      ElMessage.success('试题篮已清空')
    },

    hasQuestion(questionId: string): boolean {
      return this.basket.some((question) => question.id === questionId)
    },
  },
})
