import request from '@/utils/request'
import type { BlueprintConfig, BlueprintTemplate, SpecificationTable } from '@/types/paper'

// ================= 多维细目表蓝图与校验 API =================

/**
 * 获取上海标准预设考试蓝图模板列表
 */
export function getBlueprintTemplates() {
  return request.get<BlueprintTemplate[]>('/blueprints/templates')
}

/**
 * 绑定或更新试卷的多维细目表蓝图配置
 * @param paperId 试卷 ID
 * @param data 蓝图配置参数
 */
export function bindPaperBlueprint(paperId: string, data: BlueprintConfig) {
  return request.put<SpecificationTable>(`/papers/${paperId}/blueprint`, data)
}

/**
 * 获取试卷实时多维细目表统计与合规校验结果
 * @param paperId 试卷 ID
 */
export function getPaperSpecification(paperId: string) {
  return request.get<SpecificationTable>(`/papers/${paperId}/specification`)
}
