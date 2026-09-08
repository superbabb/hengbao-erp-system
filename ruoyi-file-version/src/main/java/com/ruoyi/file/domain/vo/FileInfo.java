package com.ruoyi.file.domain.vo;

import lombok.Data;
import org.apache.commons.io.FilenameUtils;
import org.springframework.web.multipart.MultipartFile;

import java.text.SimpleDateFormat;
import java.util.Date;

@Data
public class FileInfo {
    /** 时间戳格式 */
    private static final SimpleDateFormat TIMESTAMP_FORMAT = new SimpleDateFormat("yyyyMMddHHmmss");

    //原始文件信息
    /** 相对路径 (F1452邮储龙年借记卡/来稿/) */
    private String relativePath;
    /** 基础文件名（99不含扩展名） */
    private String baseName;
    /** 文件扩展名（txt）*/
    private String extension;
    /** 完整文件名（99.txt） */
    private String fullFileName;
    /** 文件大小（209 字节） */
    private long size;
    /** 时间戳（yyyyMMddHHmmss格式，如20260106134906） */
    private String timestamp;


    //经处理文件信息
    //处理后的路径在最外层的文件名后面加上项目名  F1452邮储龙年借记卡（adminxm）/来稿/
    private String processedRelativePath;
    //处理后上传的实际文件名 99_20260526145953_0001.txt
    private String newFileName;
    //具体存储在文件中的上传路径
    private String uploadDirPath;


    public FileInfo(String relativePath, String baseName, String extension, String fullFileName,long size) {
        this.relativePath = relativePath;
        this.baseName = baseName;
        this.extension = extension;
        this.fullFileName = fullFileName;
        this.size = size;
        // 创建时自动生成时间戳
        this.timestamp = TIMESTAMP_FORMAT.format(new Date());
    }

    /**
     * 从MultipartFile解析文件信息
     */
    public static FileInfo fromMultipartFile(MultipartFile file) {
        String originalFileName = file.getOriginalFilename();
        String relativePath = FilenameUtils.getPath(originalFileName);
        String baseName = FilenameUtils.getBaseName(originalFileName);
        String extension = FilenameUtils.getExtension(originalFileName);
        // 无后缀文件不拼接尾点，避免产生 "README." 这类文件名
        String fullFileName = (extension == null || extension.isEmpty()) ? baseName : baseName + "." + extension;
        long size = file.getSize();
        return new FileInfo(relativePath, baseName, extension, fullFileName, size);
    }
}
