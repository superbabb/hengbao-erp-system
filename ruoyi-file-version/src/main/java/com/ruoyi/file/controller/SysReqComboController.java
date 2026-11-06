package com.ruoyi.file.controller;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.ruoyi.common.annotation.Log;
import com.ruoyi.common.core.controller.BaseController;
import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.page.TableDataInfo;
import com.ruoyi.common.enums.BusinessType;
import com.ruoyi.file.domain.SysReqCombo;
import com.ruoyi.file.domain.SysReqComboElem;
import com.ruoyi.file.service.IFileAssignService;
import com.ruoyi.file.service.ISysReqComboService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * 组合派发 Controller
 *
 * @author ruoyi
 */
@RestController
@RequestMapping("/system/file/combo")
public class SysReqComboController extends BaseController
{
    @Autowired
    private ISysReqComboService sysReqComboService;

    @Autowired
    private IFileAssignService fileAssignService;

    /** 要素列表 */
    @PreAuthorize("@ss.hasPermi('system:file:combo:list')")
    @GetMapping("/elem/list")
    public AjaxResult elemList(SysReqComboElem query)
    {
        return AjaxResult.success(sysReqComboService.selectElemList(query));
    }

    /** 新增或更新要素 */
    @PreAuthorize("@ss.hasPermi('system:file:combo:edit')")
    @Log(title = "组合要素", businessType = BusinessType.UPDATE)
    @PostMapping("/elem/save")
    public AjaxResult elemSave(@RequestBody SysReqComboElem elem)
    {
        return sysReqComboService.saveElem(elem);
    }

    /** 停用要素 */
    @PreAuthorize("@ss.hasPermi('system:file:combo:edit')")
    @Log(title = "组合要素", businessType = BusinessType.UPDATE)
    @PostMapping("/elem/disable/{elemId}")
    public AjaxResult elemDisable(@PathVariable("elemId") String elemId)
    {
        return sysReqComboService.disableElem(elemId);
    }

    /** 重新启用要素 */
    @PreAuthorize("@ss.hasPermi('system:file:combo:edit')")
    @Log(title = "组合要素", businessType = BusinessType.UPDATE)
    @PostMapping("/elem/enable/{elemId}")
    public AjaxResult elemEnable(@PathVariable("elemId") String elemId)
    {
        return sysReqComboService.enableElem(elemId);
    }

    /** 删除要素；已被组合使用的槽位拒绝删除 */
    @PreAuthorize("@ss.hasPermi('system:file:combo:edit')")
    @Log(title = "组合要素", businessType = BusinessType.DELETE)
    @DeleteMapping("/elem/{elemId}")
    public AjaxResult elemRemove(@PathVariable("elemId") String elemId)
    {
        return sysReqComboService.deleteElem(elemId);
    }

    /** 可选入组合的需求表 */
    @PreAuthorize("@ss.hasPermi('system:file:combo:list')")
    @GetMapping("/candidates")
    public AjaxResult candidates(String keyword)
    {
        return AjaxResult.success(sysReqComboService.selectCandidates(keyword));
    }

    /**
     * 按槽位选表生成组合。
     * 请求体：{ seats: [ { elemSeq: 1, fileIds: ["id1","id2"] }, ... ] }
     */
    @PreAuthorize("@ss.hasPermi('system:file:combo:edit')")
    @Log(title = "生成组合", businessType = BusinessType.INSERT)
    @PostMapping("/generate")
    @SuppressWarnings("unchecked")
    public AjaxResult generate(@RequestBody Map<String, Object> body)
    {
        Map<Integer, List<String>> seatFiles = new LinkedHashMap<>();
        Object raw = body == null ? null : body.get("seats");
        if (raw instanceof List)
        {
            for (Object o : (List<Object>) raw)
            {
                if (!(o instanceof Map))
                {
                    continue;
                }
                Map<String, Object> seat = (Map<String, Object>) o;
                Object seq = seat.get("elemSeq");
                if (seq == null)
                {
                    continue;
                }
                List<String> ids = new ArrayList<>();
                Object fids = seat.get("fileIds");
                if (fids instanceof List)
                {
                    for (Object f : (List<Object>) fids)
                    {
                        if (f != null)
                        {
                            ids.add(String.valueOf(f));
                        }
                    }
                }
                seatFiles.put(Integer.valueOf(String.valueOf(seq)), ids);
            }
        }
        return sysReqComboService.generate(seatFiles);
    }

    /** 历史组合分页 */
    @PreAuthorize("@ss.hasPermi('system:file:combo:list')")
    @GetMapping("/list")
    public TableDataInfo list(SysReqCombo query)
    {
        startPage();
        List<SysReqCombo> list = sysReqComboService.selectComboList(query);
        return getDataTable(list);
    }

    /** 组合详情 */
    @PreAuthorize("@ss.hasPermi('system:file:combo:list')")
    @GetMapping("/detail/{comboId}")
    public AjaxResult detail(@PathVariable("comboId") String comboId)
    {
        SysReqCombo combo = sysReqComboService.selectComboDetail(comboId);
        return combo == null ? AjaxResult.error("组合不存在") : AjaxResult.success(combo);
    }

    /** 某需求表所属组合，派发弹窗用 */
    @PreAuthorize("@ss.hasPermi('system:file:combo:list')")
    @GetMapping("/byFile/{fileId}")
    public AjaxResult byFile(@PathVariable("fileId") String fileId)
    {
        SysReqCombo combo = sysReqComboService.selectByFileId(fileId);
        return AjaxResult.success(combo);
    }

    /** 删除组合（逻辑删） */
    @PreAuthorize("@ss.hasPermi('system:file:combo:edit')")
    @Log(title = "组合", businessType = BusinessType.DELETE)
    @DeleteMapping("/{comboId}")
    public AjaxResult remove(@PathVariable("comboId") String comboId)
    {
        return sysReqComboService.deleteCombo(comboId);
    }

    /**
     * 按组合派发到组。
     * 请求体：{ comboId, groupCode, remark }
     */
    @PreAuthorize("@ss.hasPermi('system:file:combo:edit')")
    @Log(title = "组合派发", businessType = BusinessType.UPDATE)
    @PostMapping("/assign")
    public AjaxResult assign(@RequestBody Map<String, Object> body)
    {
        String comboId = body == null || body.get("comboId") == null
                ? null : String.valueOf(body.get("comboId"));
        String groupCode = body == null || body.get("groupCode") == null
                ? "industrial" : String.valueOf(body.get("groupCode"));
        String remark = body == null || body.get("remark") == null
                ? null : String.valueOf(body.get("remark"));
        return fileAssignService.assignComboToGroup(comboId, groupCode, remark);
    }
}
