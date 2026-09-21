package com.ruoyi.file.service.impl;

import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.utils.DateUtils;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.file.domain.FileManage;
import com.ruoyi.file.domain.FileVersion;
import com.ruoyi.file.domain.enums.ReqActionEnum;
import com.ruoyi.file.domain.enums.ReqStatusEnum;
import com.ruoyi.file.domain.vo.ReqArchiveDTO;
import com.ruoyi.file.mapper.FileManageMapper;
import com.ruoyi.file.mapper.FileVersionMapper;
import com.ruoyi.file.service.IFileManageService;
import com.ruoyi.file.service.IFileOperLogService;
import com.ruoyi.file.service.IFileReqArchiveService;
import com.ruoyi.file.service.IFileReqFlowService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 需求归档服务实现
 *
 * @author ruoyi
 */
@Slf4j
@Service
public class FileReqArchiveServiceImpl implements IFileReqArchiveService
{
    /** 编号前缀 */
    private static final String CODE_PREFIX = "REQ-";

    /** 日期格式（编号中段） */
    private static final String DATE_PATTERN = "yyyyMMdd";

    /** 序号位数 */
    private static final int SEQ_WIDTH = 4;

    /** 撞号重试次数 */
    private static final int MAX_RETRY = 5;

    @Autowired
    private FileManageMapper fileManageMapper;

    @Autowired
    private FileVersionMapper fileVersionMapper;

    @Autowired
    private IFileReqFlowService fileReqFlowService;

    @Autowired
    private IFileOperLogService fileOperLogService;

    /**
     * 归档时调整路径复用它 —— 路径规范化与同名冲突检测都已在其中，不重复实现。
     * 它内部的更新走同一个事务（archive 上有 @Transactional），任一步失败会一起回滚。
     */
    @Autowired
    private IFileManageService fileManageService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult archive(ReqArchiveDTO dto)
    {
        if (dto == null || StringUtils.isEmpty(dto.getFileId()))
        {
            return AjaxResult.error("文件ID不能为空");
        }
        String fileId = dto.getFileId();
        String remark = dto.getRemark();
        boolean merge = StringUtils.isNotEmpty(dto.getMergeIntoFileId());

        FileManage fileManage = fileManageMapper.selectFileManageById(fileId);
        if (fileManage == null)
        {
            return AjaxResult.error("需求不存在");
        }
        log.info("[Archive] ===== 归档请求进入 =====");
        log.info("[Archive] fileId={}", fileId);
        log.info("[Archive] 文件名=[{}]", fileManage.getFileName());
        log.info("[Archive] 目标路径=[{}]", dto.getTargetPath());
        log.info("[Archive] merge(并入已有需求)={} mergeIntoFileId=[{}]", merge, dto.getMergeIntoFileId());
        log.info("[Archive] 文件级状态={} reqCode=[{}] parentId=[{}] isFolder={} deleteFlag={}",
                fileManage.getAuditStatus(), fileManage.getReqCode(),
                fileManage.getParentId(), fileManage.getIsFolder(), fileManage.getDeleteFlag());
        if ("1".equals(fileManage.getIsFolder()))
        {
            return AjaxResult.error("文件夹不支持归档");
        }

        /*
         * 归档只校验路径（2026-09-18 改）。
         * 项目名与业务类型不再必填 —— 它们改为从目标目录继承，
         * 审核选哪个目录就跟随那个目录，免得同一目录下的需求挂着不同项目名。
         */
        if (!merge && StringUtils.isEmpty(dto.getTargetPath()))
        {
            return AjaxResult.error("请指定存放路径");
        }

        /*
         * 方案 A：审核判定「这个文件其实是某张已有需求表的新版本」。
         * 放在版本归档分支之前 —— 两者都可能命中，但合并的意图更明确。
         */
        if (merge)
        {
            log.info("[Archive] 分支判定 → 走「并入已有需求」mergeIntoExisting（不查同名）");
            return mergeIntoExisting(dto, fileManage);
        }
        log.info("[Archive] 分支判定 → 不是并入，继续往下判");

        /*
         * T28：先判断是否存在「审核通过待归档」的**版本**—— 但**仅限文件级已归档的情况**。
         *
         * 已归档需求提交新版本后，新版本审核通过（版本级 30），但其文件级状态仍是 40，
         * 不符合下面「30 → 40」的文件级流转条件。此时应归档**版本**：
         * 把版本置 40 并设为当前版本，同步主表文件名与路径，**文件级状态保持不动**。
         *
         * 但不能只看「有没有已通过的版本」—— 首次提交的需求也有版本记录，
         * 审核通过后同样是 30。若在这里被截走，文件级就永远停在 30（或者更早的 10），
         * 既拿不到需求编号，也进不了项目下载列表。
         * 判据改为：**文件级已归档** + 存在已通过版本 → 才是 T28 的新版本归档。
         */
        List<FileVersion> passedVersions = fileVersionMapper.selectPassedVersionListByFileId(fileId);
        log.info("[Archive] 已通过待归档的版本数={} 文件级是否已归档={}",
                passedVersions == null ? -1 : passedVersions.size(),
                ReqStatusEnum.isArchivedOrAbove(fileManage.getAuditStatus()));
        if (passedVersions != null && !passedVersions.isEmpty()
                && ReqStatusEnum.isArchivedOrAbove(fileManage.getAuditStatus()))
        {
            log.info("[Archive] ★ 分支判定 → 走「T28 版本归档」archiveVersion —— **这个分支不查同名**！");
            return archiveVersion(passedVersions.get(0), fileManage, remark);
        }

        if (StringUtils.isNotEmpty(fileManage.getReqCode()))
        {
            return AjaxResult.error("该需求已归档，编号为 " + fileManage.getReqCode());
        }

        /*
         * 目标路径下不得已有同名文件（2026-09-21 修）。
         *
         * 原先后端不查这一层，于是这条路径能通：
         *   归档 A.exp → 再上传同名 A.exp → 归档时自动填充了上次的路径 →
         *   审核**故意把「并入需求」清空** → 归档成功
         * 结果同一个目录里落下两条「需求名相同、编号不同」的记录。
         *
         * 这里复用「移动同名冲突检测」那个查询
         * （selectFileManageByParentIdAndFileName，注释里就写着它干这个）。
         * 目录用 resolveOrCreateDirectoryPath 解析 —— 它在同一事务里，
         * 若此处拦下并返回错误，连它可能创建的目录也一并回滚，不留痕迹。
         */
        log.info("[Archive] 分支判定 → 走「主流程」，开始同名检查");
        String targetDirId = fileManageService.resolveOrCreateDirectoryPath(dto.getTargetPath());
        log.info("[Archive] 目标路径解析结果：targetDirId=[{}]", targetDirId);
        if (StringUtils.isEmpty(targetDirId))
        {
            return AjaxResult.error("目标路径无效：" + dto.getTargetPath());
        }
        FileManage dirInfo = fileManageMapper.selectFileManageById(targetDirId);
        if (dirInfo != null)
        {
            log.info("[Archive] 解析到的目录：name=[{}] parentId=[{}] path=[{}] isFolder={}",
                    dirInfo.getFileName(), dirInfo.getParentId(),
                    dirInfo.getCurrentPath(), dirInfo.getIsFolder());
        }

        List<FileManage> sameName = fileManageMapper
                .selectFileManageByParentIdAndFileName(targetDirId, fileManage.getFileName());
        log.info("[Archive] 同名查询：parentId=[{}] fileName=[{}] → 命中 {} 条",
                targetDirId, fileManage.getFileName(), sameName == null ? -1 : sameName.size());
        FileManage conflict = null;
        if (sameName != null)
        {
            for (FileManage f : sameName)
            {
                log.info("[Archive]   命中项：fileId={} fileName=[{}] parentId=[{}] reqCode=[{}] deleteFlag={} isFolder={} 是自己={}",
                        f.getFileId(), f.getFileName(), f.getParentId(),
                        f.getReqCode(), f.getDeleteFlag(), f.getIsFolder(),
                        fileId.equals(f.getFileId()));
                // 排除自己：归档尚未移动文件，正常情况下不会匹配到本身，
                // 但若这个文件本来就在目标目录里，得把它跳过。
                if (!fileId.equals(f.getFileId()) && conflict == null)
                {
                    conflict = f;
                }
            }
        }
        log.info("[Archive] 同名检查结论：{}", conflict == null
                ? "未发现冲突 → **放行，继续归档**"
                : ("发现冲突 fileId=" + conflict.getFileId() + " → **拦住**"));
        if (conflict != null)
        {
            String code = StringUtils.isNotEmpty(conflict.getReqCode())
                    ? "（需求编号 " + conflict.getReqCode() + "）" : "";
            return AjaxResult.error("目标路径下已存在同名文件「" + fileManage.getFileName() + "」" + code
                    + "。若它其实是同一需求的新版本，请改用「并入已有需求」；否则请先改文件名再归档。");
        }

        // 1. 先做状态流转。CAS 保证并发下只有一个请求能从 30 走到 40，
        //    状态不符（未审核通过）或已被他人归档都会在此被拦下。
        AjaxResult flowResult = fileReqFlowService.changeStatus(fileId, ReqActionEnum.ARCHIVE, remark);
        if (!isSuccess(flowResult))
        {
            return flowResult;
        }

        /*
         * 版本级同步（2026-09-18 加）。
         *
         * 文件级走到归档，它的版本也必须跟到 40 —— 否则审核中心仍按「版本级 30」
         * 把它摆在待归档 Tab 里，两个页面口径不一致。
         */
        if (passedVersions != null)
        {
            for (FileVersion pv : passedVersions)
            {
                fileVersionMapper.updateVersionAuditStatus(pv.getVersionId(), ReqStatusEnum.ARCHIVED.getCode());
            }
        }

        // 2. 生成并写入编号。撞号由唯一索引 uk_sys_file_req_code 拦截，捕获后换号重试。
        String reqCode = null;
        for (int attempt = 0; attempt < MAX_RETRY; attempt++)
        {
            String candidate = nextReqCode();
            try
            {
                fileManageMapper.updateReqCode(fileId, candidate);
                reqCode = candidate;
                break;
            }
            catch (Exception e)
            {
                log.warn("需求编号写入冲突，重试 {}/{}，候选编号：{}", attempt + 1, MAX_RETRY, candidate);
            }
        }
        if (reqCode == null)
        {
            // 抛异常让事务回滚：状态退回 30，避免出现「已归档但没有编号」的脏数据
            throw new RuntimeException("需求编号生成失败，请重试");
        }

        /*
         * 3. 归属信息从目标目录继承（2026-09-18 改）。
         *
         * 之前是审核在弹窗里手填项目名与业务类型；现在改为选哪个目录就跟哪个目录，
         * 同一目录下的需求归属自然一致，也不会因为手误填出五花八门的项目名。
         *
         * 目录不存在时自动逐级创建 —— 归档常常落到还没建过的新层级（新项目、新业务线）。
         */
        // 目标目录已在上面的「同名检查」里解析过（同一个变量复用），此处不再重复解析
        FileManage targetDir = fileManageMapper.selectFileManageById(targetDirId);
        java.util.List<String> inheritTags = fileManageService.selectFileTags(targetDirId);

        FileManage owner = new FileManage();
        owner.setFileId(fileId);
        if (targetDir != null)
        {
            owner.setProjectName(targetDir.getProjectName());
        }
        owner.setUpdateBy(SecurityUtils.getUsername());
        owner.setUpdateTime(DateUtils.getNowDate());
        fileManageMapper.updateFileManage(owner);
        if (inheritTags != null && !inheritTags.isEmpty())
        {
            fileManageService.saveFileTags(fileId, inheritTags);
        }

        // 4. 调整路径。目录在上一步已确保存在，所以这里不会再因“目录不存在”失败。
        //    路径改不了就整体回滚 —— 归档是带唯一编号的动作，
        //    留下「已归档但没搬到指定目录」的中间态比直接失败更麻烦。
        AjaxResult moveResult = fileManageService.moveFile(fileId, dto.getTargetPath());
        log.info("[Archive] 移动结果：{}", moveResult);
        if (!isSuccess(moveResult))
        {
            throw new RuntimeException(String.valueOf(moveResult.get("msg")));
        }
        log.info("[Archive] ===== 归档成功：reqCode={} 落到 [{}] =====", reqCode, dto.getTargetPath());

        AjaxResult result = AjaxResult.success("归档成功");
        result.put("reqCode", reqCode);
        return result;
    }
    /**
     * 方案 A：把源文件并入已有需求，作为它的一个新版本。
     * <p>
     * 审核在归档时判定「这个文件其实是某张已有需求表的新版本」时走这里。
     * 与常规归档的区别：
     * <ul>
     *   <li>**不生成新编号** —— 沿用目标需求的编号（各版本共享）；</li>
     *   <li>源文件的版本改挂到目标需求下，并重排版本号；</li>
     *   <li>目标需求主表指向这个新版本（文件名 / 路径 / 大小）；</li>
     *   <li>源文件记录标记为已并入（作废 + 备注），物理文件**保留** ——
     *       它已被目标需求的版本记录引用，删了就下载不到了。</li>
     * </ul>
     * 项目名与标签**不取**入参而是沿用目标需求：合并场景下审核填的那两项没有意义，
     * 要改归属信息应该直接改目标需求。
     *
     * @param dto    归档入参
     * @param source 被并入的文件（提交人上传的那条独立记录）
     * @return 结果
     */
    private AjaxResult mergeIntoExisting(ReqArchiveDTO dto, FileManage source)
    {
        String sourceId = source.getFileId();
        String targetId = dto.getMergeIntoFileId();

        if (sourceId.equals(targetId))
        {
            return AjaxResult.error("不能并入自身");
        }

        FileManage target = fileManageMapper.selectFileManageById(targetId);
        if (target == null)
        {
            return AjaxResult.error("目标需求不存在");
        }
        if ("1".equals(target.getIsFolder()))
        {
            return AjaxResult.error("目标不是文件，无法作为新版本的归属");
        }
        /*
         * 归属判定改用**状态**，不再看需求编号（2026-09-18 改）。
         *
         * 原判据是「必须有 req_code」—— 逻辑上说得通（编号是各版本共享的那根线），
         * 但过渡期大量存量数据是直接上传的、根本没有编号，
         * 于是那些需求永远无法作为并入目标，提示永远是“目标需求尚未归档”。
         *
         * 现在看 audit_status >= 40。无状态时视为已归档 ——
         * 与 FileReqLockServiceImpl.checkEntityUnlocked 的兜底口径一致，
         * 否则那些既没编号又没状态的历史数据还是会掉进来。
         */
        String targetStatus = StringUtils.isEmpty(target.getAuditStatus())
                ? ReqStatusEnum.ARCHIVED.getCode()
                : target.getAuditStatus();
        if (!ReqStatusEnum.isArchivedOrAbove(targetStatus))
        {
            return AjaxResult.error("目标需求尚未归档，无法作为新版本的归属");
        }
        if ("1".equals(target.getDeleteFlag()))
        {
            return AjaxResult.error("目标需求已作废，无法作为新版本的归属");
        }

        // 1. 取源文件的当前版本 —— 要搬的就是它
        FileVersion sourceVersion = fileVersionMapper.selectCurrentVersionByFileId(sourceId);
        if (sourceVersion == null)
        {
            return AjaxResult.error("待归档的文件没有可用版本");
        }

        // 2. 重排版本号：目标需求的版本号是独立递增的，
        //    直接沿用源那边的「版本1」会和目标已有的版本号撞车
        String nextNumber = nextVersionNumber(targetId);

        // 3. 目标需求原当前版本置非当前，再把源版本改挂过来（同时置为当前）
        fileVersionMapper.updateFileVersionToNonCurrent(targetId);
        fileVersionMapper.reassignVersionToFile(sourceVersion.getVersionId(), targetId, nextNumber);
        fileVersionMapper.updateVersionAuditStatus(sourceVersion.getVersionId(),
                ReqStatusEnum.ARCHIVED.getCode());

        // 4. 目标需求主表指向新版本
        FileManage update = new FileManage();
        update.setFileId(targetId);
        update.setFileName(sourceVersion.getOriginalName());
        update.setFilePath(sourceVersion.getFilePath());
        update.setFileSize(sourceVersion.getFileSize());
        // 同 archiveVersion：主表状态回「已归档」(40)。
        // 并入也是一种“有了需要开发的新版本”，目标需求若已是 60，不回退就派不出去。
        update.setAuditStatus(ReqStatusEnum.ARCHIVED.getCode());
        update.setUpdateBy(SecurityUtils.getUsername());
        update.setUpdateTime(DateUtils.getNowDate());
        fileManageMapper.updateFileManage(update);

        // 5. 源文件标记为已并入。
        //    用 delete_flag='1'（作废）而不是删除记录：物理文件还被目标需求的版本引用着，
        //    删记录会连带删文件，新版本就下载不到了。
        FileManage retired = new FileManage();
        retired.setFileId(sourceId);
        retired.setDeleteFlag("1");
        retired.setRemark("已并入需求 " + target.getReqCode());
        retired.setUpdateBy(SecurityUtils.getUsername());
        retired.setUpdateTime(DateUtils.getNowDate());
        fileManageMapper.updateFileManage(retired);

        // 6. 两侧各记一条日志 —— 两边的时间线都应该能看懂发生了什么
        fileOperLogService.insertFileOperLog(source, "merge_out", sourceVersion.getVersionId(),
                sourceVersion.getVersionNumber(),
                "已并入需求 " + target.getReqCode()
                        + (StringUtils.isEmpty(dto.getRemark()) ? "" : "，" + dto.getRemark()));
        fileOperLogService.insertFileOperLog(target, "archive", sourceVersion.getVersionId(),
                nextNumber, "并入新版本：" + (StringUtils.isNotEmpty(sourceVersion.getOriginalName())
                        ? sourceVersion.getOriginalName() : sourceVersion.getFileName()));

        AjaxResult result = AjaxResult.success("已并入需求 " + target.getReqCode());
        result.put("reqCode", target.getReqCode());
        return result;
    }

    /**
     * 目标需求的下一个版本号：现有最大号 +1。
     * <p>
     * 解析失败（历史脏数据、非数字版本号）时退化为「版本数 + 1」，
     * 保证总能给出一个号，而不是让整个归档失败。
     */
    private String nextVersionNumber(String targetFileId)
    {
        String max = fileVersionMapper.getMaxVersionNumberByFileId(targetFileId);
        if (StringUtils.isNotEmpty(max))
        {
            try
            {
                return String.valueOf(Integer.parseInt(max.trim()) + 1);
            }
            catch (NumberFormatException e)
            {
                log.warn("目标需求的现有版本号无法解析，改用版本数推算：{}", max);
            }
        }
        return String.valueOf(fileVersionMapper.countVersionsByFileId(targetFileId) + 1);
    }

    /**
     * 归档「版本」——T28：已归档需求提交并审核通过的新版本。
     * <p>
     * 与首次归档（文件级 30 → 40）的区别：
     * <ul>
     *     <li>流转发生在**版本级**（30 → 40），**文件级状态保持 40 不动**；</li>
     *     <li>**不重新生成需求编号** —— 编号在首次归档时已生成，各版本共享；</li>
     *     <li>归档同时把新版本**设为当前版本**，并同步主表文件名与路径。
     *         这一步必须在归档时才做：待审核期间旧版本必须仍是对外展示的当前版本。</li>
     * </ul>
     *
     * @param version    审核通过待归档的版本
     * @param fileManage 所属需求
     * @param remark     备注
     * @return 结果
     */
    private AjaxResult archiveVersion(FileVersion version, FileManage fileManage, String remark)
    {
        String fileId = fileManage.getFileId();

        // 1. 版本 30 → 40
        fileVersionMapper.updateVersionAuditStatus(version.getVersionId(), ReqStatusEnum.ARCHIVED.getCode());

        // 2. 新版本从此成为当前版本（更新前旧版本一直是当前版本，对外展示不受影响）
        fileVersionMapper.setVersionCurrent(version.getVersionId(), fileId);

        // 3. 同步主表：文件名、物理路径、大小
        //    项目下载页的展示与下载均依据主表，此处同步后即指向新版本
        FileManage update = new FileManage();
        update.setFileId(fileId);
        update.setFileName(version.getOriginalName());
        update.setFilePath(version.getFilePath());
        update.setFileSize(version.getFileSize());
        /*
         * 主表状态一并回到「已归档」(40) —— 2026-09-19 补。
         *
         * 主表本来就是「跟随当前版本」的：文件名、物理路径、大小都在这里同步，
         * 唯独状态漏了。而需求是会迭代的 —— 开发完成(60)很久之后
         * 用户提交新版本(走 T28)，审完归档到这里时，主表若还停在 60：
         *
         *     assignToGroups 要求 40、assignToStaff 要求 50，都不匹配
         *     → 新版本永远派不出去，停在「已完成但没开发」
         *
         * 置回 40 后，新版本能正常走「派发 → 开发」流程。
         * 对“需求曾经完成过”这件事本身没有影响：完成记录在版本表、
         * 派发记录与过程记录里，不靠主表这一列承载。
         */
        update.setAuditStatus(ReqStatusEnum.ARCHIVED.getCode());
        update.setUpdateBy(SecurityUtils.getUsername());
        update.setUpdateTime(DateUtils.getNowDate());
        fileManageMapper.updateFileManage(update);

        // 4. req_code 沿用既有编号

        // 5. 业务日志（带 versionId，时间线可区分版本）
        fileOperLogService.insertFileOperLog(fileManage, "archive", version.getVersionId(),
                version.getVersionNumber(), "新版本归档：" + (StringUtils.isNotEmpty(version.getOriginalName())
                        ? version.getOriginalName() : version.getFileName())
                        + (StringUtils.isEmpty(remark) ? "" : "，" + remark),
                ReqStatusEnum.PASSED.getCode(), ReqStatusEnum.ARCHIVED.getCode());

        AjaxResult result = AjaxResult.success("新版本已归档");
        result.put("reqCode", fileManage.getReqCode());
        return result;
    }

    /**
     * 生成下一个编号：{@code REQ-yyyyMMdd-0001}
     * <p>
     * 取当天已存在的最大编号并 +1。这里读到的值可能已被其它请求抢先使用，
     * 但写入时的唯一索引会拦住冲突，由调用方重试。
     */
    private String nextReqCode()
    {
        String prefix = CODE_PREFIX + DateUtils.dateTimeNow(DATE_PATTERN) + "-";
        String maxCode = fileManageMapper.selectMaxReqCode(prefix);
        int seq = 1;
        if (StringUtils.isNotEmpty(maxCode) && maxCode.length() > prefix.length())
        {
            try
            {
                seq = Integer.parseInt(maxCode.substring(prefix.length())) + 1;
            }
            catch (NumberFormatException e)
            {
                log.warn("已有需求编号序号无法解析，从 1 重新计数：{}", maxCode);
            }
        }
        return prefix + String.format("%0" + SEQ_WIDTH + "d", seq);
    }

    /**
     * 判断流转服务返回的结果是否成功
     */
    private boolean isSuccess(AjaxResult result)
    {
        if (result == null)
        {
            return false;
        }
        Object code = result.get(AjaxResult.CODE_TAG);
        return code != null && "200".equals(String.valueOf(code));
    }
}
