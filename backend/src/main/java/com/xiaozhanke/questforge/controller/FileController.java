package com.xiaozhanke.questforge.controller;

import com.xiaozhanke.questforge.constant.PermissionCode;
import com.xiaozhanke.questforge.model.vo.FileUploadVO;
import com.xiaozhanke.questforge.service.FileStorageService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;

/**
 * 文件管理接口
 *
 * @author xiaozhanke
 */
@Tag(name = "文件管理")
@RestController
@RequestMapping("/api/files")
@RequiredArgsConstructor
public class FileController {

    private final FileStorageService fileStorageService;

    /**
     * 下载文件
     *
     * @param id 文件 ID
     */
    @Operation(summary = "下载文件", description = "下载文件资源")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.QUESTION_UPLOAD + "', '"
            + PermissionCode.BANK_PUBLIC_ACCESS + "', '"
            + PermissionCode.BANK_PERSONAL_MANAGE + "', '"
            + PermissionCode.PAPER_GENERATE + "')")
    @GetMapping(value = "/{id}", produces = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    public ResponseEntity<Resource> downloadFile(
            @Parameter(description = "文件 ID", required = true) @PathVariable Long id) {
        return fileStorageService.loadFile(id);
    }

    /**
     * 上传文件
     */
    @Operation(summary = "上传文件", description = "上传文件并保存文件记录，返回文件 ID 与访问路径")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.QUESTION_UPLOAD + "', '"
            + PermissionCode.BANK_PERSONAL_MANAGE + "')")
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<FileUploadVO> uploadFile(
            @Parameter(description = "文件", required = true) @RequestParam MultipartFile file) {
        Long fileId = fileStorageService.storeFile(file);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(fileId)
                .toUri();
        return ResponseEntity.created(location)
                .body(new FileUploadVO(fileId, "/api/files/" + fileId));
    }

}
