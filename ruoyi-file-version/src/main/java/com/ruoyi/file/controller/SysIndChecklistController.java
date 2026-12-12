package com.ruoyi.file.controller;

import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.file.service.ISysIndChecklistService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * 工业化检查表 Controller
 * <p>
 * 数据来自旧系统 XT_SCM_CHECKLISTMANAGEMENT / XT_SCM_CHECKLISTINFO。
 *
 * @author ruoyi
 */
@RestController
@RequestMapping("/system/file/indchecklist")
public class SysIndChecklistController extends BaseController
{
    @Autowired
    private ISysIndChecklistService sysIndChecklistService;

    /** 某工业化单下的检查表；paramId 为空时按单号查 */
    @PreAuthorize("@ss.hasPermi('system:file:task:list')")
    @GetMapping("/byOrder")
    public AjaxResult byOrder(String paramId, String industrialCode)
    {
        return AjaxResult.success(
                sysIndChecklistService.selectByOrder(paramId, industrialCode));
    }

    /** 某检查表的 SVN 文件条目 */
    @PreAuthorize("@ss.hasPermi('system:file:task:list')")
    @GetMapping("/{checklistId}/files")
    public AjaxResult files(@PathVariable String checklistId)
    {
        return AjaxResult.success(sysIndChecklistService.selectFiles(checklistId));
    }

    /** 某工业化单下全部检查表的 SVN 文件，平铺返回 */
    @PreAuthorize("@ss.hasPermi('system:file:task:list')")
    @GetMapping("/filesByOrder")
    public AjaxResult filesByOrder(String paramId)
    {
        return AjaxResult.success(sysIndChecklistService.selectFilesByOrder(paramId));
    }
    /** 追加一条附件；地址重复返回 0 */
    @PreAuthorize("@ss.hasPermi('system:file:task:list')")
    @PostMapping("/file/add")
    public AjaxResult addFile(@RequestBody java.util.Map<String, Object> body)
    {
        String paramId = body == null ? null : String.valueOf(body.get("paramId"));
        String fileName = body == null || body.get("fileName") == null ? null : String.valueOf(body.get("fileName"));
        String svnUrl = body == null || body.get("svnUrl") == null ? null : String.valueOf(body.get("svnUrl"));
        int n = sysIndChecklistService.addFile(paramId, fileName, svnUrl,
                com.ruoyi.common.utils.SecurityUtils.getUsername());
        return n > 0 ? AjaxResult.success("已添加", n) : AjaxResult.error("地址已存在或内容为空");
    }

    /** 修改一条附件 */
    @PreAuthorize("@ss.hasPermi('system:file:task:list')")
    @PutMapping("/file/{fileId}")
    public AjaxResult updateFile(@PathVariable String fileId, @RequestBody java.util.Map<String, Object> body)
    {
        String fileName = body == null || body.get("fileName") == null ? null : String.valueOf(body.get("fileName"));
        String svnUrl = body == null || body.get("svnUrl") == null ? null : String.valueOf(body.get("svnUrl"));
        int n = sysIndChecklistService.updateFile(fileId, fileName, svnUrl);
        return n > 0 ? AjaxResult.success("已保存") : AjaxResult.error("附件不存在或地址为空");
    }

    /** 删除一条附件 */
    @PreAuthorize("@ss.hasPermi('system:file:task:list')")
    @DeleteMapping("/file/{fileId}")
    public AjaxResult deleteFile(@PathVariable String fileId)
    {
        int n = sysIndChecklistService.deleteFile(fileId);
        return n > 0 ? AjaxResult.success("已删除") : AjaxResult.error("附件不存在");
    }

}