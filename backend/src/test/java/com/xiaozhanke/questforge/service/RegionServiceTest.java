package com.xiaozhanke.questforge.service;

import com.xiaozhanke.questforge.model.entity.Region;
import com.xiaozhanke.questforge.repository.RegionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * {@link RegionService} 单元测试：验证地区规范化与按级联路径/历史存量单区名兼容查询。
 *
 * @author xiaozhanke
 */
@ExtendWith(MockitoExtension.class)
class RegionServiceTest {

    @Mock
    private RegionRepository regionRepository;

    private RegionService regionService;

    @BeforeEach
    void setUp() {
        regionService = new RegionService(regionRepository);

        Region shanghai = region(1L, "上海市", "310000", null, 1, 1);
        Region xuhui = region(2L, "徐汇区", "310104", 1L, 2, 1);
        Region pudong = region(3L, "浦东新区", "310115", 1L, 2, 2);

        when(regionRepository.findAllByOrderByLevelAscSortAsc())
                .thenReturn(List.of(shanghai, xuhui, pudong));
    }

    @Test
    void 规范化AI识别地区为标准级联路径() {
        assertThat(regionService.normalizeRegion("徐汇区")).isEqualTo("上海市·徐汇区");
        assertThat(regionService.normalizeRegion("徐汇")).isEqualTo("上海市·徐汇区");
        assertThat(regionService.normalizeRegion("上海市徐汇区")).isEqualTo("上海市·徐汇区");
        assertThat(regionService.normalizeRegion("上海·徐汇区")).isEqualTo("上海市·徐汇区");
        assertThat(regionService.normalizeRegion("上海市 / 浦东新区")).isEqualTo("上海市·浦东新区");
        assertThat(regionService.normalizeRegion("浦东")).isEqualTo("上海市·浦东新区");
        assertThat(regionService.normalizeRegion("上海市")).isEqualTo("上海市");
        assertThat(regionService.normalizeRegion("复旦附中")).isEqualTo("复旦附中");
    }

    @Test
    void 解析筛选地区时兼容上级选市与历史存量单区名() {
        Set<String> shanghaiMatches = regionService.resolveMatchingRegionValues("上海市");
        assertThat(shanghaiMatches).contains("上海市", "上海市·徐汇区", "徐汇区", "上海市·浦东新区", "浦东新区");

        Set<String> xuhuiMatches = regionService.resolveMatchingRegionValues("上海市·徐汇区");
        assertThat(xuhuiMatches)
                .contains("上海市·徐汇区", "徐汇区")
                .doesNotContain("上海市·浦东新区", "浦东新区");
    }

    private Region region(Long id, String name, String code, Long parentId, int level, int sort) {
        Region r = new Region();
        r.setId(id);
        r.setName(name);
        r.setCode(code);
        r.setParentId(parentId);
        r.setLevel(level);
        r.setSort(sort);
        return r;
    }

}
