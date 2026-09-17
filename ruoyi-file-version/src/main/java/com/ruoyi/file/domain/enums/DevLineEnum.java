package com.ruoyi.file.domain.enums;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * 开发线路枚举
 * <p>
 * 每条线路固定一套**串行的开发过程**。过程模板按设计「**不入库**」，
 * 用本枚举维护 —— 便于改代码扩展，也避免模板表与业务表的数据同步问题。
 * <p>
 * 过程清单来源：{@code doc/开发双线流程-需求变更.md} 第 9.2 节
 * （V1.4 已按 {@code doc/流程描述.txt} 与 {@code doc/更新的需求.svg} 调整）。
 * <p>
 * <b>改动本枚举时注意</b>：已生成的 {@code sys_file_dev_process} 记录是快照，
 * 不会随模板变化而更新；模板只影响**新派人**时生成的过程。
 *
 * @author ruoyi
 */
public enum DevLineEnum
{
    /** 系统线 */
    SYSTEM("system", "系统线", "system", Arrays.asList(
            new ProcessDef("sys_dev", "系统开发", false)
    )),

    /**
     * 数据组线（V1.4 新增，2026-09-17）：
     * 审核派发时的第三个去向，走完「更新生产配置」即结束。
     */
    DATA("data", "数据组", "data", Arrays.asList(
            new ProcessDef("data_deploy", "更新生产配置", false)
    )),

    /**
     * 工业化线·支线①「开发链」（V1.4 拆出）。
     * <p>
     * 原来工业化线是一条串行链，V1.4 按新流程图拆为**两条独立支线**：
     * 本支线 + {@link #INDUSTRIAL_TEST}。两者可分开派发，也可先派一条、之后补开另一条。
     * <p>
     * V1.4 同时删掉了收尾过程 {@code ind_finish}
     * （2026-09-17 确认：支线终点直接是「系统结束」）。
     */
    INDUSTRIAL_DEV("industrial_dev", "工业化线·开发", "industrial", Arrays.asList(
            new ProcessDef("ind_dev", "工业化开发", false),
            new ProcessDef("ind_checklist", "检测表开发", true),
            new ProcessDef("ind_package", "组工业化包", false),
            new ProcessDef("ind_inspect", "送检出送检报告", true)
    )),

    /** 工业化线·支线②「测试」（V1.4 拆出） */
    INDUSTRIAL_TEST("industrial_test", "工业化线·测试", "industrial", Arrays.asList(
            new ProcessDef("ind_ppt_test", "PPT测试", true)
    ));

    /** 线路编码（与 sys_file_assign.line_type 一致） */
    private final String code;

    /** 线路中文名 */
    private final String label;

    /**
     * 该线路对应的**角色标记**。
     * <p>
     * V1.4 把工业化线拆成两条支线后，线路与角色**不再是 1:1**：
     * {@link #INDUSTRIAL_DEV} 与 {@link #INDUSTRIAL_TEST} 共用 {@code industrial} 角色
     * —— 角色是人的属性，线路是任务的属性，两者必须分开。
     * <p>
     * 权限校验与「可派发人员列表」都应以本字段为准，而不是 {@link #code}。
     */
    private final String roleKey;

    /** 该线路的过程清单（串行，顺序即执行顺序） */
    private final List<ProcessDef> processes;

    DevLineEnum(String code, String label, String roleKey, List<ProcessDef> processes)
    {
        this.code = code;
        this.label = label;
        this.roleKey = roleKey;
        this.processes = Collections.unmodifiableList(processes);
    }

    public String getCode()
    {
        return code;
    }

    public String getLabel()
    {
        return label;
    }

    public String getRoleKey()
    {
        return roleKey;
    }

    public List<ProcessDef> getProcesses()
    {
        return processes;
    }

    /**
     * 按编码解析线路
     *
     * @param code 线路编码
     * @return 枚举；无法识别返回 null
     */
    public static DevLineEnum of(String code)
    {
        if (code == null)
        {
            return null;
        }
        for (DevLineEnum line : values())
        {
            if (line.code.equals(code))
            {
                return line;
            }
        }
        return null;
    }

    /**
     * 线路中文名；无法识别时回退为原编码
     */
    public static String labelOf(String code)
    {
        DevLineEnum line = of(code);
        return line == null ? code : line.label;
    }

    /**
     * 某个角色标记对应的全部线路。
     * <p>
     * 用于「派发人员能操作哪几条线」—— 工业化组的派发人员对应两条支线。
     * 无匹配时返回空列表（不返回 null，调用方可直接遍历）。
     *
     * @param roleKey 角色标识，如 {@code industrial}
     * @return 线路列表
     */
    public static List<DevLineEnum> linesOfRole(String roleKey)
    {
        List<DevLineEnum> result = new java.util.ArrayList<>();
        if (roleKey == null)
        {
            return result;
        }
        for (DevLineEnum line : values())
        {
            if (line.roleKey.equals(roleKey))
            {
                result.add(line);
            }
        }
        return result;
    }

    /**
     * 过程定义
     */
    public static final class ProcessDef
    {
        /** 过程编码 */
        private final String code;

        /** 过程名 */
        private final String name;

        /** 是否必须上传附件才能提交验收 */
        private final boolean needAttach;

        public ProcessDef(String code, String name, boolean needAttach)
        {
            this.code = code;
            this.name = name;
            this.needAttach = needAttach;
        }

        public String getCode()
        {
            return code;
        }

        public String getName()
        {
            return name;
        }

        public boolean isNeedAttach()
        {
            return needAttach;
        }
    }
}
