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
     * 同一需求可以同时派给**多条线路**（V1.4：系统线 / 数据组 /
     * 工业化线·开发 / 工业化线·测试）；同一条线路不允许重复派发。
     * <p>
     * 提交的多条线在**同一个事务**里写入，不做“部分成功” ——
     * 一次提交是一个整体意图，半途而废比直接报错更难收拾。
     *
     * @param fileId    需求ID
     * @param lineTypes 线路编码列表：{@code system} / {@code data} /
     *                  {@code industrial_dev} / {@code industrial_test}
     * @param remark    派发说明（可选）
     * @return 结果
     */
    AjaxResult assignToGroups(String fileId, List<String> lineTypes, String remark);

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
     * @param lineType  线路类型：{@code system} / {@code data} /
     *                  {@code industrial_dev} / {@code industrial_test}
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
}
