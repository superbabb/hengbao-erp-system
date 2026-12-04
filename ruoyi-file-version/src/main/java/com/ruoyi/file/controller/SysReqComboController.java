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
import com.ruoyi.file.domain.SysReqComboBatch;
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

    /** 批次列表：组合管理页的历史表 */
    @PreAuthorize("@ss.hasPermi('system:file:combo:list')")
    @GetMapping("/batch/list")
    public TableDataInfo batchList(String keyword)
    {
        startPage();
        List<SysReqComboBatch> list = sysReqComboService.selectBatchList(keyword);
        return getDataTable(list);
    }

    /** 批次详情：该批次下的全部具体组合 */
    @PreAuthorize("@ss.hasPermi('system:file:combo:list')")
    @GetMapping("/batch/detail/{batchId}")
    public AjaxResult batchDetail(@PathVariable("batchId") String batchId)
    {
        Map<String, Object> data = sysReqComboService.selectBatchDetail(batchId);
        return data == null ? AjaxResult.error("批次不存在") : AjaxResult.success(data);
    }

    /** 组合详情：临时派单选组合后需要读，派发权限也用得上 */
    @PreAuthorize("@ss.hasAnyPermi('system:file:combo:list,system:file:assign:staff')")
    @GetMapping("/detail/{comboId}")
    public AjaxResult detail(@PathVariable("comboId") String comboId)
    {
        SysReqCombo combo = sysReqComboService.selectComboDetail(comboId);
        return combo == null ? AjaxResult.error("组合不存在") : AjaxResult.success(combo);
    }

    /**
     * 某需求表所属的组合（可为多个），派发弹窗用。
     * <p>
     * 派发页（assignpublish）进页即调，与“组合管理”无关：
     * 各组的派发组长都要能读到，否则会误判为无组合。
     */
    @PreAuthorize("@ss.hasAnyPermi('system:file:combo:list,system:file:assign:staff')")
    @GetMapping("/byFile/{fileId}")
    public AjaxResult byFile(@PathVariable("fileId") String fileId)
    {
        return AjaxResult.success(sysReqComboService.selectListByFileId(fileId));
    }

    /** 可派的组合，组合派发页用 */
    @PreAuthorize("@ss.hasPermi('system:file:combo:list')")
    @GetMapping("/dispatchable")
    public AjaxResult dispatchable(String keyword)
    {
        return AjaxResult.success(sysReqComboService.selectDispatchableCombos(keyword));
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

    /**
     * 待派发页勾选组合后一次派到多个组。
     * 请求体：{ comboId, groupCodes: [], remark }
     * 工业化组派组合本身；系统组 / 数据组按成员表逐张派，已派过的静默跳过。
     */
    @PreAuthorize("@ss.hasPermi('system:file:combo:edit')")
    @Log(title = "组合派发", businessType = BusinessType.UPDATE)
    @PostMapping("/assignWithGroups")
    public AjaxResult assignWithGroups(@RequestBody Map<String, Object> body)
    {
        String comboId = body == null || body.get("comboId") == null
                ? null : String.valueOf(body.get("comboId"));
        String remark = body == null || body.get("remark") == null
                ? null : String.valueOf(body.get("remark"));
        List<String> groupCodes = new ArrayList<>();
        Object raw = body == null ? null : body.get("groupCodes");
        if (raw instanceof List)
        {
            for (Object o : (List<?>) raw)
            {
                if (o != null)
                {
                    groupCodes.add(String.valueOf(o));
                }
            }
        }
        return fileAssignService.assignComboWithGroups(comboId, groupCodes, remark);
    }

    /**
     * 批量按组合派发到工业化组。
     * 请求体：{ comboIds: [], remark }
     * 逐组合提交，返回逐项结果；不追求跨组合原子性。
     */
    @PreAuthorize("@ss.hasPermi('system:file:combo:edit')")
    @Log(title = "组合派发", businessType = BusinessType.UPDATE)
    @PostMapping("/assignBatch")
    public AjaxResult assignBatch(@RequestBody Map<String, Object> body)
    {
        Object raw = body == null ? null : body.get("comboIds");
        if (!(raw instanceof List) || ((List<?>) raw).isEmpty())
        {
            return AjaxResult.error("请至少选择一个组合");
        }
        String remark = body.get("remark") == null ? null : String.valueOf(body.get("remark"));
        List<Map<String, Object>> results = new ArrayList<>();
        int ok = 0;
        for (Object o : (List<?>) raw)
        {
            String comboId = String.valueOf(o);
            AjaxResult r = fileAssignService.assignComboToGroup(comboId, "industrial", remark);
            Map<String, Object> one = new LinkedHashMap<>();
            one.put("comboId", comboId);
            one.put("success", r.isSuccess());
            one.put("msg", r.get(AjaxResult.MSG_TAG));
            results.add(one);
            if (Boolean.TRUE.equals(one.get("success")))
            {
                ok++;
            }
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("total", results.size());
        data.put("successCount", ok);
        data.put("results", results);
        return AjaxResult.success(data);
    }
}
