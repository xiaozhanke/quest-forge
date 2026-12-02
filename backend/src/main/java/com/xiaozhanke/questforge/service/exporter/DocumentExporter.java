package com.xiaozhanke.questforge.service.exporter;


/**
 * 规范试卷与答案 Word 文档导出器抽象接口
 *
 * @author xiaozhanke
 */
public interface DocumentExporter {

    /**
     * 将结构化试卷与内嵌图片载荷导出为 .docx 文件字节流
     *
     * @param payload 结构化导出请求载荷
     * @return Word 文档二进制内容
     */
    byte[] exportPaper(PaperExportPayload payload);

}
