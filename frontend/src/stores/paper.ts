import { defineStore } from 'pinia'
import type { Question, QuestionBankItem, QuestionGroup } from '@/types/question'
import { parseCoreCompetencies } from '@/utils/question'

/**
 * 试题篮条目（统一支持独立母题与情境题组）
 */
export interface PaperBasketItem {
  /** 篮中唯一键：standalone:<id> 或 group:<id> */
  uid: string
  itemType: 'STANDALONE' | 'GROUP'
  id: string
  title: string
  subject?: string
  grade?: string
  questionType?: string
  difficultyLevel?: string
  difficultyValue?: number | string | null
  cognitiveLevel?: string
  contextType?: string
  coreCompetencies: string[]
  knowledgePointNames: string[]
  /** 建议或预估总分 */
  score: number
  /** 包含的题目数（独立题为 1，题组为其子题数量） */
  subQuestionCount: number
  /** 原始独立题对象 */
  question?: Question | QuestionBankItem
  /** 原始情境题组对象 */
  group?: QuestionGroup
}

const buildStandaloneUid = (id: string) => `standalone:${id}`
const buildGroupUid = (id: string) => `group:${id}`

/**
 * 根据独立题建议分值或题型推算默认分值
 */
const inferQuestionScore = (question: Question | QuestionBankItem): number => {
  if ('recommendedScore' in question && typeof question.recommendedScore === 'number' && question.recommendedScore > 0) {
    return question.recommendedScore
  }
  if ('score' in question && typeof question.score === 'number' && question.score > 0) {
    return question.score
  }
  if (question.questionType === 'SINGLE_CHOICE' || question.questionType === 'TRUE_FALSE') {
    return 2
  }
  if (question.questionType === 'MULTIPLE_CHOICE') {
    return 3
  }
  if (question.questionType === 'ESSAY') {
    return 6
  }
  return 2
}

/**
 * 推算情境题组总分
 */
const inferGroupScore = (group: QuestionGroup): number => {
  if (!group.subQuestions || group.subQuestions.length === 0) {
    return 10
  }
  const sum = group.subQuestions.reduce((acc, sub) => acc + inferQuestionScore(sub), 0)
  return sum > 0 ? sum : 10
}

export const usePaperStore = defineStore('paper', {
  state: () => ({
    /** 新版试题篮（统一承载独立母题与情境题组） */
    items: [] as PaperBasketItem[],
  }),

  getters: {
    /** 试题篮条目总数 */
    count: (state) => state.items.length,
    /** 兼容旧版 basket 引用（返回独立题列表） */
    basket: (state) =>
      state.items.filter((item) => item.itemType === 'STANDALONE' && item.question).map((item) => item.question!),
    /** 篮中所有独立母题 ID */
    questionIds: (state) => state.items.filter((item) => item.itemType === 'STANDALONE').map((item) => item.id),
    /** 篮中所有情境题组 ID */
    groupIds: (state) => state.items.filter((item) => item.itemType === 'GROUP').map((item) => item.id),
    /** 篮中题目总分预估 */
    totalScore: (state) => state.items.reduce((acc, item) => acc + (Number(item.score) || 0), 0),
    /** 篮中含子题的累计小题数 */
    totalSubQuestionCount: (state) => state.items.reduce((acc, item) => acc + item.subQuestionCount, 0),
  },

  actions: {
    /**
     * 加入独立母题（兼容旧 Question 与新版 QuestionBankItem）
     */
    addQuestion(question: Question | QuestionBankItem) {
      const uid = buildStandaloneUid(question.id)
      if (this.items.some((item) => item.uid === uid)) {
        ElMessage.warning('试题已在篮中')
        return
      }
      const kpNames = 'knowledgePointNames' in question && Array.isArray(question.knowledgePointNames)
        ? question.knowledgePointNames
        : []
      const competencies =
        'coreCompetencies' in question ? parseCoreCompetencies(question.coreCompetencies) : []

      this.items.push({
        uid,
        itemType: 'STANDALONE',
        id: question.id,
        title: question.stem,
        subject: question.subject,
        grade: question.grade,
        questionType: question.questionType,
        difficultyLevel: question.difficultyLevel ?? undefined,
        difficultyValue: question.difficultyValue,
        cognitiveLevel: question.cognitiveLevel ?? undefined,
        contextType: 'contextType' in question ? (question.contextType ?? undefined) : undefined,
        coreCompetencies: competencies,
        knowledgePointNames: kpNames,
        score: inferQuestionScore(question),
        subQuestionCount: 1,
        question,
      })
      ElMessage.success('已加入试题篮')
    },

    /**
     * 批量加入多道独立母题（自动跳过单题已在篮中或所属整组已在篮中的题目，避免重复弹提示）
     */
    addQuestionsBatch(questions: Array<Question | QuestionBankItem>): { added: number; skipped: number } {
      let added = 0
      let skipped = 0
      for (const question of questions) {
        const uid = buildStandaloneUid(question.id)
        const groupId = 'groupId' in question ? question.groupId : null
        const alreadyInGroup = Boolean(groupId && this.hasGroup(String(groupId)))
        if (alreadyInGroup || this.items.some((item) => item.uid === uid)) {
          skipped++
          continue
        }
        const kpNames =
          'knowledgePointNames' in question && Array.isArray(question.knowledgePointNames)
            ? question.knowledgePointNames
            : []
        const competencies =
          'coreCompetencies' in question ? parseCoreCompetencies(question.coreCompetencies) : []

        this.items.push({
          uid,
          itemType: 'STANDALONE',
          id: question.id,
          title: question.stem,
          subject: question.subject,
          grade: question.grade,
          questionType: question.questionType,
          difficultyLevel: question.difficultyLevel ?? undefined,
          difficultyValue: question.difficultyValue,
          cognitiveLevel: question.cognitiveLevel ?? undefined,
          contextType: 'contextType' in question ? (question.contextType ?? undefined) : undefined,
          coreCompetencies: competencies,
          knowledgePointNames: kpNames,
          score: inferQuestionScore(question),
          subQuestionCount: 1,
          question,
        })
        added++
      }
      return { added, skipped }
    },

    /**
     * 移除独立母题
     */
    removeQuestion(questionId: string) {
      this.removeItem(buildStandaloneUid(questionId))
    },

    /**
     * 切换独立母题在篮中的状态
     */
    toggleQuestion(question: Question | QuestionBankItem) {
      if (this.hasQuestion(question.id)) {
        this.removeQuestion(question.id)
        ElMessage.info('已从试题篮移除')
      } else {
        this.addQuestion(question)
      }
    },

    /**
     * 判断独立母题是否已在篮中
     */
    hasQuestion(questionId: string): boolean {
      const uid = buildStandaloneUid(questionId)
      return this.items.some((item) => item.uid === uid)
    },

    /**
     * 加入整个情境题组（若篮中已存在该题组下的零散单题，自动合并去重）
     */
    addGroup(group: QuestionGroup) {
      const uid = buildGroupUid(group.id)
      if (this.items.some((item) => item.uid === uid)) {
        ElMessage.warning('该情境题组已在篮中')
        return
      }
      const subIdSet = new Set((group.subQuestions ?? []).map((sub) => String(sub.id)))
      const groupIdStr = String(group.id)
      const beforeLen = this.items.length
      this.items = this.items.filter((item) => {
        if (item.itemType !== 'STANDALONE') return true
        const q = item.question
        const sameGroup =
          q && 'groupId' in q && q.groupId != null && String(q.groupId) === groupIdStr
        return !sameGroup && !subIdSet.has(String(item.id))
      })
      const mergedCount = beforeLen - this.items.length

      const subQuestions = group.subQuestions ?? []
      const competencies = Array.from(
        new Set(subQuestions.flatMap((sub) => parseCoreCompetencies(sub.coreCompetencies))),
      )
      const kpNames = Array.from(new Set(subQuestions.flatMap((sub) => sub.knowledgePointNames ?? [])))

      this.items.push({
        uid,
        itemType: 'GROUP',
        id: group.id,
        title: group.title || '未命名情境题组',
        subject: group.subject,
        grade: group.grade ?? undefined,
        questionType: 'COMPOSITE',
        contextType: group.contextType ?? undefined,
        coreCompetencies: competencies,
        knowledgePointNames: kpNames,
        score: inferGroupScore(group),
        subQuestionCount: subQuestions.length || 1,
        group,
      })
      ElMessage.success(
        mergedCount > 0
          ? `已整组加入试题篮（自动合并了 ${mergedCount} 道同大题散题）`
          : '整道情境大题已加入试题篮',
      )
    },

    /**
     * 将试题篮中的某道大题子问原地升级替换为完整情境题组
     */
    upgradeQuestionToGroup(questionId: string, group: QuestionGroup) {
      const targetUid = buildStandaloneUid(questionId)
      const insertIdx = this.items.findIndex((item) => item.uid === targetUid)
      const groupUid = buildGroupUid(group.id)
      const subIdSet = new Set((group.subQuestions ?? []).map((sub) => String(sub.id)))
      const groupIdStr = String(group.id)

      // 过滤掉旧的同大题散题与可能已存在的同题组
      const filtered = this.items.filter((item) => {
        if (item.uid === groupUid) return false
        if (item.itemType !== 'STANDALONE') return true
        const q = item.question
        const sameGroup =
          q && 'groupId' in q && q.groupId != null && String(q.groupId) === groupIdStr
        return !sameGroup && !subIdSet.has(String(item.id))
      })

      const subQuestions = group.subQuestions ?? []
      const competencies = Array.from(
        new Set(subQuestions.flatMap((sub) => parseCoreCompetencies(sub.coreCompetencies))),
      )
      const kpNames = Array.from(new Set(subQuestions.flatMap((sub) => sub.knowledgePointNames ?? [])))
      const nextEntry: PaperBasketItem = {
        uid: groupUid,
        itemType: 'GROUP',
        id: group.id,
        title: group.title || '未命名情境题组',
        subject: group.subject,
        grade: group.grade ?? undefined,
        questionType: 'COMPOSITE',
        contextType: group.contextType ?? undefined,
        coreCompetencies: competencies,
        knowledgePointNames: kpNames,
        score: inferGroupScore(group),
        subQuestionCount: subQuestions.length || 1,
        group,
      }

      if (insertIdx >= 0 && insertIdx <= filtered.length) {
        filtered.splice(insertIdx, 0, nextEntry)
      } else {
        filtered.unshift(nextEntry)
      }
      this.items = filtered
      ElMessage.success(`已升级为完整情境大题「${nextEntry.title}」`)
    },

    /**
     * 移除情境题组
     */
    removeGroup(groupId: string) {
      this.removeItem(buildGroupUid(groupId))
    },

    /**
     * 切换情境题组在篮中的状态
     */
    toggleGroup(group: QuestionGroup) {
      if (this.hasGroup(group.id)) {
        this.removeGroup(group.id)
        ElMessage.info('已将情境题组移出试题篮')
      } else {
        this.addGroup(group)
      }
    },

    /**
     * 判断情境题组是否已在篮中
     */
    hasGroup(groupId: string): boolean {
      const uid = buildGroupUid(groupId)
      return this.items.some((item) => item.uid === uid)
    },

    /**
     * 按唯一键移除篮中条目
     */
    removeItem(uid: string) {
      const index = this.items.findIndex((item) => item.uid === uid)
      if (index > -1) {
        this.items.splice(index, 1)
      }
    },

    /**
     * 同步已在线编辑保存的母题与可选所属大题信息，确保试题篮缓存一致
     */
    syncUpdatedQuestion(
      updated: QuestionBankItem,
      groupPatch?: { groupId: string; groupTitle: string; sharedMaterial: string } | null,
    ) {
      const targetUid = buildStandaloneUid(updated.id)
      const standaloneIdx = this.items.findIndex((item) => item.uid === targetUid)
      if (standaloneIdx > -1) {
        const current = this.items[standaloneIdx]!
        this.items[standaloneIdx] = {
          ...current,
          title: updated.stem,
          subject: updated.subject,
          grade: updated.grade,
          questionType: updated.questionType,
          difficultyLevel: updated.difficultyLevel ?? undefined,
          difficultyValue: updated.difficultyValue,
          cognitiveLevel: updated.cognitiveLevel ?? undefined,
          contextType: updated.contextType ?? undefined,
          coreCompetencies: parseCoreCompetencies(updated.coreCompetencies),
          knowledgePointNames: updated.knowledgePointNames ?? [],
          score: inferQuestionScore(updated),
          question: updated,
        }
      }

      // 若该母题属于篮中某个情境题组的子题，无论是否修改大题材料都同步更新对应子题
      for (let i = 0; i < this.items.length; i++) {
        const item = this.items[i]!
        if (item.itemType === 'GROUP' && item.group?.subQuestions?.some((sub) => sub.id === updated.id)) {
          const nextSubs = item.group.subQuestions.map((sub) => (sub.id === updated.id ? updated : sub))
          item.group = {
            ...item.group,
            subQuestions: nextSubs,
          }
          item.score = inferGroupScore(item.group)
        }
      }

      if (groupPatch) {
        for (let i = 0; i < this.items.length; i++) {
          const item = this.items[i]!
          if (item.itemType === 'STANDALONE' && item.question && 'groupId' in item.question) {
            if (String(item.question.groupId) === String(groupPatch.groupId)) {
              item.question = {
                ...item.question,
                groupTitle: groupPatch.groupTitle,
                sharedMaterial: groupPatch.sharedMaterial,
              }
            }
          } else if (item.itemType === 'GROUP' && String(item.id) === String(groupPatch.groupId) && item.group) {
            item.title = groupPatch.groupTitle || item.title
            item.group = {
              ...item.group,
              title: groupPatch.groupTitle,
              sharedMaterial: groupPatch.sharedMaterial,
              subQuestions: item.group.subQuestions.map((sub) => (sub.id === updated.id ? updated : sub)),
            }
          }
        }
      }
    },

    /**
     * 清空试题篮
     */
    clearBasket() {
      this.items = []
      ElMessage.success('试题篮已清空')
    },
  },
})
