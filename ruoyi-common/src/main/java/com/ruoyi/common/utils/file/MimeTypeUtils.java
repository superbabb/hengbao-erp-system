package com.ruoyi.common.utils.file;

/**
 * 媒体类型工具类
 * 
 * @author ruoyi
 */
public class MimeTypeUtils
{
    public static final String IMAGE_PNG = "image/png";

    public static final String IMAGE_JPG = "image/jpg";

    public static final String IMAGE_JPEG = "image/jpeg";

    public static final String IMAGE_BMP = "image/bmp";

    public static final String IMAGE_GIF = "image/gif";
    
    public static final String[] IMAGE_EXTENSION = { "bmp", "gif", "jpg", "jpeg", "png" };

    public static final String[] FLASH_EXTENSION = { "swf", "flv" };

    public static final String[] MEDIA_EXTENSION = { "swf", "flv", "mp3", "wav", "wma", "wmv", "mid", "avi", "mpg",
            "asf", "rm", "rmvb" };

    public static final String[] VIDEO_EXTENSION = { "mp4", "avi", "rmvb" };

    public static final String[] DEFAULT_ALLOWED_EXTENSION = {
            // 图片（含扫描件与矢量/图标）
            "bmp", "gif", "jpg", "jpeg", "png", "webp", "tif", "tiff", "svg", "ico",
            // word excel powerpoint 与文本
            "doc", "docx", "dot", "dotx", "xls", "xlsx", "xlsm", "xlsb", "xlt", "xltx", "csv",
            "ppt", "pptx", "pps", "ppsx", "potx", "html", "htm", "txt", "rtf", "md", "log",
            // 开放文档格式（LibreOffice / WPS 兼容）
            "odt", "ods", "odp",
            // 数据交换 / 配置文件
            "json", "xml", "yaml", "yml", "ini", "properties", "cfg", "conf", "sql",
            // 压缩文件
            "rar", "zip", "7z", "tar", "gz", "bz2", "xz", "iso",
            // 音频视频
            "mp4", "avi", "rmvb", "mov", "wmv", "mkv", "flv", "m4v", "webm", "mpg", "mpeg", "3gp",
            "mp3", "wav", "wma", "flac", "aac", "ogg", "m4a",
            // pdf 及版式文件 / 电子书
            "pdf", "ofd", "epub", "mobi",
            // 邮件
            "eml", "msg",
            // 工程图纸（AutoCAD / Visio）
            "dwg", "dxf", "vsd", "vdx", "vsx", "vtx", "vsdx", "vsdm", "vss", "vssx", "vssm", "vst", "vstx", "vstm",
            // 三维模型 / CAD 交换格式
            "stp", "step", "igs", "iges", "stl", "obj",
            // 思维导图
            "xmind",
            // 数据库文件
            "mdb", "accdb", "sqlite", "db" };

    public static String getExtension(String prefix)
    {
        switch (prefix)
        {
            case IMAGE_PNG:
                return "png";
            case IMAGE_JPG:
                return "jpg";
            case IMAGE_JPEG:
                return "jpeg";
            case IMAGE_BMP:
                return "bmp";
            case IMAGE_GIF:
                return "gif";
            default:
                return "";
        }
    }
}
