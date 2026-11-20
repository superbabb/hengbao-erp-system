package com.ruoyi.file.controller;

import java.util.List;
import java.util.Map;

import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.file.domain.vo.FolderFileVo;
import com.ruoyi.file.domain.vo.FolderHideVo;
import com.ruoyi.file.domain.vo.FolderMatchVo;
import com.ruoyi.file.service.ISysFileMatchService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * 文件夹新旧匹配 Controller
 * <p>
 * 处理存量数据：把旧需求表（doc/docx）与新需求表（xls/xlsx）手工配对。
 *
 * @author ruoyi
 */
@RestController
@RequestMapping("/system/file/filematch")
public class SysFileMatchController extends BaseController
{
    @Autowired
    private ISysFileMatchService sysFileMatchService;

    /** 含 doc/docx/xls/xlsx 子文件的文件夹 */
    @PreAuthorize("@ss.hasPermi('system:file:match:list')")
    @GetMapping("/folders")
    public TableDataInfo folders(@RequestParam(value = "onlyUnfinished", defaultValue = "true") boolean onlyUnfinished,
                                 @RequestParam(value = "onlyOld", defaultValue = "false") boolean onlyOld,
                                 @RequestParam(value = "keyword", required = false) String keyword)
    {
        startPage();
        List<FolderMatchVo> list = sysFileMatchService.selectFolderList(onlyUnfinished, onlyOld, keyword);
        return getDataTable(list);
    }

    /** 某文件夹内的文件清单（左旧右新由 fileRole 区分） */
    @PreAuthorize("@ss.hasPermi('system:file:match:list')")
    @GetMapping("/folder/{folderId}/files")
    public AjaxResult files(@PathVariable("folderId") String folderId)
    {
        List<FolderFileVo> list = sysFileMatchService.selectFolderFiles(folderId);
        return AjaxResult.success(list);
    }

    /** 某文件夹的两侧数量概览 */
    @PreAuthorize("@ss.hasPermi('system:file:match:list')")
    @GetMapping("/folder/{folderId}/summary")
    public AjaxResult summary(@PathVariable("folderId") String folderId)
    {
        Map<String, Object> data = sysFileMatchService.folderSummary(folderId);
        return AjaxResult.success(data);
    }

    /** 1 对 1 匹配：旧文件 + 新文件 */
    @PreAuthorize("@ss.hasPermi('system:file:match:edit')")
    @Log(title = "文件新旧匹配", businessType = BusinessType.INSERT)
    @PostMapping("/match")
    public AjaxResult match(@RequestBody Map<String, String> body)
    {
        return sysFileMatchService.matchOne(body.get("oldFileId"), body.get("newFileId"));
    }

    /** 商务标记：旧文件没有对应的新需求表 */
    /** 商务标记：选中的文件是旧文件但没有新版（左右均可） */
    @PreAuthorize("@ss.hasPermi('system:file:match:edit')")
    @Log(title = "文件新旧匹配", businessType = BusinessType.INSERT)
    @PostMapping("/business")
    public AjaxResult business(@RequestBody Map<String, String> body)
    {
        return sysFileMatchService.markBusiness(body.get("fileId"));
    }

    /** 解除匹配 */
    @PreAuthorize("@ss.hasPermi('system:file:match:edit')")
    @Log(title = "文件新旧匹配", businessType = BusinessType.DELETE)
    @DeleteMapping("/{matchId}")
    public AjaxResult unmatch(@PathVariable("matchId") String matchId)
    {
        return sysFileMatchService.unmatch(matchId);
    }

    /** 标新文件：新文件没有旧版需求表 */
    @PreAuthorize("@ss.hasPermi('system:file:match:edit')")
    @Log(title = "文件新旧匹配", businessType = BusinessType.INSERT)
    @PostMapping("/newfile")
    public AjaxResult newFile(@RequestBody Map<String, String> body)
    {
        return sysFileMatchService.markNewFile(body.get("fileId"));
    }

    /** 隐藏配置：根路径下的直接子文件夹 */
    @PreAuthorize("@ss.hasPermi('system:file:match:hide')")
    @GetMapping("/hide/roots")
    public AjaxResult hideRoots()
    {
        List<FolderHideVo> list = sysFileMatchService.listHideRoots();
        return AjaxResult.success(list);
    }

    /** 隐藏配置：全量覆盖 */
    @PreAuthorize("@ss.hasPermi('system:file:match:hide')")
    @Log(title = "匹配隐藏文件夹", businessType = BusinessType.UPDATE)
    @PostMapping("/hide")
    public AjaxResult saveHide(@RequestBody Map<String, List<String>> body)
    {
        return sysFileMatchService.saveHide(body.get("folderIds"));
    }
}
