package com.ruoyi.file.service;

import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.file.domain.FileAssign;
import com.ruoyi.file.domain.FileDevProcess;
import com.ruoyi.file.domain.vo.MyTaskVo;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * 需求派发服务
 * <p>
 * 承载「两级派发」的第一级：<b>审核人员选线路，把需求派发到组</b>。
 * 第二级（组派发人员指定到人）由后续任务实现。
 * <p>
 * 主线状态变化：40 已归档 → 50 开发中，经
 * {@code IFileReqFlowService.changeStatus} 完成，自动写流转日志。
 * <p>
 * 权限：{@code system:file:assign:group}，授权给审核角色（T23 脚本第 4 节）。
 *
 * @author ruoyi
 */
public interface IFileAssignService
{
    /**
     * 审核派发到组（40 已归档 → 50 开发中）——**可一次多选**
     * <p>
     * 审核把需求派发到**组**（
     * <p>
     * 2026-09-19 改：粒度由「线路」改为「组」。
     * 审核只需决定派给哪几个组（系统组 / 数据组 / 工业化组），
     * 组内的支线由组派发人员拿到后再选 —— 工业化组有两条支线，
     * 审核不该为这个做决定。
     * <p>
     * 同一需求的**同一个组、同一个版本**不允许重复派发。
     *
     * @param fileId     需求ID
     * @param groupCodes 组编码列表：{@code system} / {@code data} / {@code industrial}
     * @param remark     派发说明（可选）
     * @return 结果
     */
    AjaxResult assignToGroups(String fileId, List<String> groupCodes, String remark);

    /**
     * 组派发人员派人（写人员级派发 + 生成该支线全部过程记录）
     * <p>
     * 前提：该需求已由审核派发到组，且主线状态为 50 开发中。
     * <p>
     * 2026-09-19 改：支持**一次派多条支线、且各支线可以派给不同的人**。
     * 工业化组的派发人员因此可以一次把「开发」「测试」两条线分别派给两个人。
     * 两个列表**按下标一一对应**，长度必须一致。
     *
     * @param fileId     需求ID
     * @param lineTypes  支线编码列表：{@code system} / {@code data} /
     *                   {@code industrial_dev} / {@code industrial_test}
     * @param devUserIds 开发人员ID列表，与 lineTypes 下标对应
     * @param remark     派发说明（可选）
     * @return 结果
     */
    AjaxResult assignToStaff(String fileId, List<String> lineTypes, List<Long> devUserIds, String remark);

    /**
     * 按**组**查询可派发的开发人员
     * <p>
     * <b>后端过滤</b>：只返回持有该组角色标记（{@code system} / {@code data} /
     * {@code industrial}）且启用、未删除的用户，不依赖前端筛选。
     * 派发人员只能看到本人所属组的开发人员；管理员不受限。
     *
     * @param groupCode 组编码：{@code system} / {@code data} / {@code industrial}
     * @return 开发人员列表（仅含 userId / userName / nickName）；无权限或组不合法时返回空集合
     */
    List<SysUser> listDevUsers(String groupCode);

    /**
     * 查询某需求的过程记录（按线路、序号排序）
     *
     * @param fileId 需求ID
     * @return 过程记录集合
     */
    List<FileDevProcess> listProcesses(String fileId);

    /**
     * 查询某需求的全部派发记录（按派发时间倒序）
     *
     * @param fileId 需求ID
     * @return 派发记录集合
     */
    List<FileAssign> listByFileId(String fileId);

    /**
     * 「我的任务」：当前登录用户的过程清单（含需求展示信息）。
     *
     * @param status 过程状态筛选（0 未开始 / 1 待验收 / 2 已完成）；为空则全部
     * @return 任务行
     */
    List<MyTaskVo> listMyTasks(String status);

    /**
     * 开发人员标记过程完成（提交验收）。
     * <p>
     * 只能完成派给本人的过程；需附件的过程必须先传附件。
     * 完成后状态为「待验收」（1），**不代表流程结束** —— 还要派发人员验收。
     *
     * @param processId  过程ID
     * @param attachFile 附件（过程要求附件时必传）
     * @param remark     开发说明（可选）
     * @return 结果
     */
    AjaxResult completeProcess(String processId, MultipartFile attachFile, String remark);

    /**
     * 派发人员验收过程（T27，2026-09-19 本次一并实现）。
     * <p>
     * 开发人员提交完成后过程处于「待验收」(1)，**不代表流程结束** ——
     * 还要派发人员点确定。验收通过置「已完成」(2)并带验收信息；
     * 不通过则退回「未开始」(0)，开发人员可重新提交。
     * <p>
     * 只有该需求所属组的派发人员（或管理员）能验收。
     * 全部支线的过程都到「已完成」(2) 时，主线由 50 流转到 60。
     *
     * @param processId 过程ID
     * @param pass      是否通过
     * @param remark    验收意见（可选）
     * @return 结果
     */
    AjaxResult verifyProcess(String processId, boolean pass, String remark);
}
