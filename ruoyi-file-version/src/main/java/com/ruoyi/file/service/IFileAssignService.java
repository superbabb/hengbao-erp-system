package com.ruoyi.file.service;

import com.ruoyi.common.core.domain.AjaxResult;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.file.domain.FileAssign;
import com.ruoyi.file.domain.FileDevProcess;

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
     * 审核派发到组（40 已归档 → 50 开发中）
     * <p>
     * 同一需求可以派给**不同线路**（系统线 / 工业化线各一条），
     * 但同一线路不允许重复派发。
     *
     * @param fileId   需求ID
     * @param lineType 线路类型：{@code system} 系统线 / {@code industrial} 工业化线
     * @param remark   派发说明（可选）
     * @return 结果
     */
    AjaxResult assignToGroup(String fileId, String lineType, String remark);

    /**
     * 组派发人员派人（写人员级派发 + 生成该线路全部过程记录）
     * <p>
     * 前提：该需求已由审核派发到组（存在 {@code assign_level='group'} 的记录），
     * 且主线状态为 50 开发中。
     * <p>
     * 本操作会按线路模板**一次性生成**全部过程记录（串行），
     * 起点均为「未开始」，并把执行人置为被派发的开发人员。
     *
     * @param fileId    需求ID
     * @param lineType  线路类型：{@code system} / {@code industrial}
     * @param devUserId 开发人员ID
     * @param remark    派发说明（可选）
     * @return 结果
     */
    AjaxResult assignToStaff(String fileId, String lineType, Long devUserId, String remark);

    /**
     * 按线路查询可派发的开发人员
     * <p>
     * <b>后端过滤</b>：只返回持有该线路角色标记（{@code system} / {@code industrial}）
     * 且启用、未删除的用户，不依赖前端筛选。
     * 派发人员只能看到本人所属线路的开发人员；管理员两条线都能看。
     *
     * @param lineType 线路类型：{@code system} / {@code industrial}
     * @return 开发人员列表（仅含 userId / userName / nickName）；无权限或线路不合法时返回空集合
     */
    List<SysUser> listDevUsers(String lineType);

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
}
