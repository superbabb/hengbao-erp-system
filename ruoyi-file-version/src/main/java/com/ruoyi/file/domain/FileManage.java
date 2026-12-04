package com.ruoyi.file.domain;

import com.ruoyi.common.core.domain.BaseEntity;
import lombok.Data;

import java.util.Date;
import java.util.List;

/**
 * 文件管理表 sys_file
 * 
 * @author ruoyi
 */
@Data
public class FileManage extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 文件ID */
    private String fileId;

    /** 父文件夹ID */
    private String parentId;

    /** 项目ID */
    private String projectId;

    /** 项目名称 */
    private String projectName;

    /** 业务类型(制版文件等) */
    @Deprecated
    private String businessType;

    /**
     * 审核中心待派发页的行类型 —— 非表字段。
     * <p>
     * {@code file} 普通需求表；{@code combo} 组合行（成员表收起后由它代表）。
     * 空值等同 {@code file}，兼容其它页签。
     */
    private String rowType;

    /**
     * 组合行对应的组合 ID —— 非表字段，仅 {@code rowType='combo'} 时有值。
     */
    private String comboId;

    /** 文件标签（dict_value 列表，多标签） */
    private List<String> tags;

    /** 文件名称 */
    private String fileName;

    /** 是否为文件夹(0:文件 1:文件夹) */
    private String isFolder;

    /** 文件类型 */
    private String fileType;

    /** 文件大小(字节) */
    private Long fileSize;

    /** 当前文件/文件夹的路径 */
    private String currentPath;

    /** 文件存储路径 */
    private String filePath;

    /** 删除标记(0:有效 1:已作废) */
    private String deleteFlag;

    /** 需求流转状态（10待审核/20已驳回/30审核通过/40已归档/50开发中/60已完成，对应字典 req_status） */
    private String auditStatus;

    /** 需求编号（归档时生成，未归档为空） */
    private String reqCode;

    /** 当前派发的开发用户ID（冗余，供列表展示） */
    private Long currentDevId;

    /** 当前文件所使用的版本号 */
    private String versionId;

    /** 创建人昵称 */
    private String createByNickName;

    /** 当前版本删除标记(0:可下载 1:已作废) */
    private String currentVersionDeleteFlag;

    /** 当前版本的原始文件名（上传时的名字，用于列表展示“最新文件名”；无当前版本时为空） */
    private String currentVersionOriginalName;

    /**
     * 当前最新版本号（并入需求候选展示用）
     * <p>
     * 取自 sys_file_version.version_number —— 归档时按「第几版」排的序号（1、2、3…），
     * 不是需求名里那个 5.1 / 5.2。只用于让审核看出「并入后会成为第几版」。
     */
    private String currentVersionNumber;

    /** 最新版本的上传人（登录账号） */
    private String currentVersionCreateBy;

    /** 最新版本的上传人昵称 */
    private String currentVersionCreateByNickName;

    /** 最新版本的上传时间 */
    private Date currentVersionCreateTime;
    
    /** 是否有待审核的作废申请(0:无 1:有) */
    private String hasPendingAudit;

    /**
     * 是否存在待审核的**版本**（T28）
     * <p>
     * 仅作为列表展示用的瞬态标记，不落库。
     * 用于审核中心：已归档需求提交新版本后，文件级状态仍是 40，
     * 但版本级为 10 —— 界面需要据此显示「审核」按钮。
     * 存 {@code '1'} / {@code '0'}。
     */
    private String hasPendingVersion;

    /**
     * 是否已完成新旧匹配（0:否 1:是），仅作列表展示用，不落库。
     * <p>
     * 旧文件（doc/docx）看 sys_file.match_id；新文件（xls/xlsx）看
     * sys_file_match.new_file_id 是否存在（商务组也算已处理）。
     */
    private String matchedFlag;

    /**
     * 最新版本的审核状态（过渡期新增，非数据库直接列）。
     * <p>
     * 过渡期起，各页面的「状态」以**版本级**为准而非文件级：
     * 一个需求可能挂着多个版本、各自状态不同，文件级只能表达一个，
     * 而版本级才是审核流转的真实载体。
     * <p>
     * 取值由 {@code selectFileManageVo} 里的子查询带出（取 create_time 最新的那个版本）。
     */
    private String latestVersionAuditStatus;

    /** 搜索态：自身是否命中筛选条件（仅内存标记，不落库，用于前端进入目录时决定是否清空搜索） */
    private Boolean isMatch;

    /** 搜索态：是否为“包含命中项”的中间文件夹（仅内存标记，不落库） */
    private Boolean hasMatch;
}
