package com.xiaozhanke.questforge.service;

import com.xiaozhanke.questforge.model.entity.Region;
import com.xiaozhanke.questforge.model.vo.RegionVO;
import com.xiaozhanke.questforge.repository.RegionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 地区服务类
 *
 * @author xiaozhanke
 */
@Service
@RequiredArgsConstructor
public class RegionService {

    /**
     * 地区路径统一分隔符（与前端 el-cascader separator="·" 保持一致）
     */
    public static final String REGION_SEPARATOR = "·";

    private final RegionRepository regionRepository;

    /**
     * 获取地区树形结构
     * 返回的数据格式适配前端 el-cascader 组件
     *
     * @return 地区树形列表
     */
    @Cacheable(value = "regions", key = "'tree'", unless = "#result == null")
    @Transactional(readOnly = true)
    public List<RegionVO> getRegionTree() {
        // 查询所有地区
        List<Region> allRegions = regionRepository.findAllByOrderByLevelAscSortAsc();

        // 构建 id -> RegionVO 映射
        Map<Long, RegionVO> regionMap = new HashMap<>();
        List<RegionVO> rootRegions = new ArrayList<>();

        // 第一遍：创建所有 RegionVO 对象
        for (Region region : allRegions) {
            RegionVO vo = new RegionVO();
            vo.setValue(region.getId());
            vo.setLabel(region.getName());
            vo.setCode(region.getCode());
            vo.setChildren(new ArrayList<>());
            regionMap.put(region.getId(), vo);
        }

        // 第二遍：建立父子关系
        for (Region region : allRegions) {
            RegionVO vo = regionMap.get(region.getId());
            if (region.getParentId() == null) {
                // 顶级节点
                rootRegions.add(vo);
            } else {
                // 找到父节点并添加到其 children 中
                RegionVO parent = regionMap.get(region.getParentId());
                if (parent != null) {
                    parent.getChildren().add(vo);
                }
            }
        }

        // 清理空的 children 列表（叶子节点不需要 children 字段）
        for (RegionVO vo : regionMap.values()) {
            if (vo.getChildren().isEmpty()) {
                vo.setChildren(null);
            }
        }

        return rootRegions;
    }

    /**
     * 依托行政区划表将任意地区文本规范化为与前端级联选择器一致的标准路径（如“徐汇区”/“上海市徐汇区”→“上海市·徐汇区”）
     *
     * @param rawRegion 原始地区字符串（来自 AI 识别或手动输入）
     * @return 规范化后的地区路径；若未命中区划字典则返回去空白原值；为空时返回 null
     */
    @Transactional(readOnly = true)
    public String normalizeRegion(String rawRegion) {
        if (!StringUtils.hasText(rawRegion)) {
            return null;
        }
        String trimmed = rawRegion.trim();
        RegionIndex index = buildRegionIndex();
        if (index.idToPath().isEmpty()) {
            return trimmed;
        }
        Long matchedId = matchRegionNodeId(trimmed, index);
        return matchedId != null ? index.idToPath().get(matchedId) : trimmed;
    }

    /**
     * 解析地区筛选条件应匹配的全部等价与下级地区字符串集合：
     * <ul>
     *     <li>选中省级/直辖市（如“上海市”）时，同时匹配自身、下属各区完整路径（“上海市·徐汇区”）及历史存量无前缀区名（“徐汇区”）；</li>
     *     <li>选中区县级（如“上海市·徐汇区”）时，同时匹配标准路径与历史存量无前缀区名（“徐汇区”）。</li>
     * </ul>
     *
     * @param regionFilter 前端传入的地区筛选值
     * @return 应纳入 IN 查询的地区值集合
     */
    @Transactional(readOnly = true)
    public Set<String> resolveMatchingRegionValues(String regionFilter) {
        Set<String> values = new LinkedHashSet<>();
        if (!StringUtils.hasText(regionFilter)) {
            return values;
        }
        String trimmed = regionFilter.trim();
        values.add(trimmed);

        RegionIndex index = buildRegionIndex();
        Long matchedId = matchRegionNodeId(trimmed, index);
        if (matchedId == null) {
            return values;
        }

        collectSelfAndDescendantValues(matchedId, index, values);
        return values;
    }

    private void collectSelfAndDescendantValues(Long nodeId, RegionIndex index, Set<String> target) {
        String fullPath = index.idToPath().get(nodeId);
        if (StringUtils.hasText(fullPath)) {
            target.add(fullPath);
        }
        Region node = index.idToEntity().get(nodeId);
        if (node != null && StringUtils.hasText(node.getName())) {
            target.add(node.getName());
        }
        List<Long> childIds = index.parentToChildren().get(nodeId);
        if (childIds != null) {
            for (Long childId : childIds) {
                collectSelfAndDescendantValues(childId, index, target);
            }
        }
    }

    private Long matchRegionNodeId(String rawText, RegionIndex index) {
        String compact = compactRegionKey(rawText);
        if (!StringUtils.hasText(compact)) {
            return null;
        }
        // 1. 优先匹配完整路径（如 "上海市·徐汇区"、"上海市徐汇区"、"上海市/徐汇区"）
        Long exactPathMatch = index.compactFullPathToId().get(compact);
        if (exactPathMatch != null) {
            return exactPathMatch;
        }
        // 2. 尝试补全“市”字匹配省略后缀的直辖市/省前缀（如 "上海·徐汇区" -> "上海市徐汇区"）
        Long aliasMatch = index.aliasFullPathToId().get(compact);
        if (aliasMatch != null) {
            return aliasMatch;
        }
        // 3. 匹配唯一节点名或去后缀简称（如 "徐汇区" / "徐汇" / "浦东"）
        Long nameMatch = index.uniqueNameToId().get(compact);
        if (nameMatch != null) {
            return nameMatch;
        }
        return index.uniqueShortNameToId().get(compact);
    }

    private RegionIndex buildRegionIndex() {
        List<Region> allRegions = regionRepository.findAllByOrderByLevelAscSortAsc();
        Map<Long, Region> idToEntity = new LinkedHashMap<>();
        Map<Long, List<Long>> parentToChildren = new HashMap<>();
        for (Region region : allRegions) {
            idToEntity.put(region.getId(), region);
            if (region.getParentId() != null) {
                parentToChildren.computeIfAbsent(region.getParentId(), k -> new ArrayList<>()).add(region.getId());
            }
        }

        Map<Long, String> idToPath = new LinkedHashMap<>();
        Map<String, Long> compactFullPathToId = new HashMap<>();
        Map<String, Long> aliasFullPathToId = new HashMap<>();
        Map<String, List<Long>> nameCandidates = new HashMap<>();
        Map<String, List<Long>> shortNameCandidates = new HashMap<>();

        for (Region region : allRegions) {
            List<String> pathLabels = buildPathLabels(region, idToEntity);
            String fullPath = String.join(REGION_SEPARATOR, pathLabels);
            idToPath.put(region.getId(), fullPath);

            String compactPath = compactRegionKey(fullPath);
            compactFullPathToId.putIfAbsent(compactPath, region.getId());

            if (pathLabels.size() >= 2) {
                String shortRoot = stripAdminSuffix(pathLabels.getFirst());
                String rest = String.join("", pathLabels.subList(1, pathLabels.size()));
                aliasFullPathToId.putIfAbsent(compactRegionKey(shortRoot + rest), region.getId());
                String shortLeaf = stripAdminSuffix(pathLabels.getLast());
                aliasFullPathToId.putIfAbsent(compactRegionKey(pathLabels.getFirst() + shortLeaf), region.getId());
                aliasFullPathToId.putIfAbsent(compactRegionKey(shortRoot + shortLeaf), region.getId());
            }

            String compactName = compactRegionKey(region.getName());
            nameCandidates.computeIfAbsent(compactName, k -> new ArrayList<>()).add(region.getId());

            String shortName = compactRegionKey(stripAdminSuffix(region.getName()));
            if (StringUtils.hasText(shortName) && !shortName.equals(compactName)) {
                shortNameCandidates.computeIfAbsent(shortName, k -> new ArrayList<>()).add(region.getId());
            }
        }

        return new RegionIndex(
                idToEntity,
                parentToChildren,
                idToPath,
                compactFullPathToId,
                aliasFullPathToId,
                toUniqueMap(nameCandidates),
                toUniqueMap(shortNameCandidates)
        );
    }

    private List<String> buildPathLabels(Region region, Map<Long, Region> idToEntity) {
        List<String> reversed = new ArrayList<>();
        Region cursor = region;
        Set<Long> visited = new LinkedHashSet<>();
        while (cursor != null && visited.add(cursor.getId())) {
            reversed.add(cursor.getName());
            cursor = cursor.getParentId() != null ? idToEntity.get(cursor.getParentId()) : null;
        }
        List<String> ordered = new ArrayList<>(reversed.size());
        for (int i = reversed.size() - 1; i >= 0; i--) {
            ordered.add(reversed.get(i));
        }
        return ordered;
    }

    private Map<String, Long> toUniqueMap(Map<String, List<Long>> candidates) {
        Map<String, Long> result = new HashMap<>();
        candidates.forEach((key, ids) -> {
            if (ids.size() == 1) {
                result.put(key, ids.getFirst());
            }
        });
        return result;
    }

    private String compactRegionKey(String text) {
        if (text == null) {
            return "";
        }
        return text.replaceAll("[\\s·•・/\\\\\\-_—,，]+", "");
    }

    private String stripAdminSuffix(String name) {
        if (!StringUtils.hasText(name) || name.length() <= 2) {
            return name;
        }
        if (name.endsWith("新区") && name.length() > 3) {
            return name.substring(0, name.length() - 2);
        }
        char last = name.charAt(name.length() - 1);
        if (last == '省' || last == '市' || last == '区' || last == '县') {
            return name.substring(0, name.length() - 1);
        }
        return name;
    }

    private record RegionIndex(
            Map<Long, Region> idToEntity,
            Map<Long, List<Long>> parentToChildren,
            Map<Long, String> idToPath,
            Map<String, Long> compactFullPathToId,
            Map<String, Long> aliasFullPathToId,
            Map<String, Long> uniqueNameToId,
            Map<String, Long> uniqueShortNameToId) {
    }

}
