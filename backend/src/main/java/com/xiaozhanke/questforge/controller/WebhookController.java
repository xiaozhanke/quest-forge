package com.xiaozhanke.questforge.controller;

import com.xiaozhanke.questforge.model.dto.AiAnalysisResultDTO;
import com.xiaozhanke.questforge.service.PaperService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.util.CollectionUtils;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * AI 服务 Webhook 控制器
 *
 * @author xiaozhanke
 */
@Slf4j
@Tag(name = "AI 回调接口")
@RestController
@RequestMapping("/api/webhook")
@RequiredArgsConstructor
public class WebhookController {

    private final PaperService paperService;

    @Operation(summary = "接收试卷分析结果")
    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/paper-analysis/{paperId}")
    public void handlePaperAnalysisResult(@PathVariable Long paperId, @RequestBody AiAnalysisResultDTO result) {
        int contentCount = CollectionUtils.isEmpty(result.getContentStream()) ? 0 : result.getContentStream().size();
        log.info("接收 AI 分析回调: [paperId={}, contentCount={}]", paperId, contentCount);
        paperService.handleAiAnalysisResult(paperId, result);
    }
}
