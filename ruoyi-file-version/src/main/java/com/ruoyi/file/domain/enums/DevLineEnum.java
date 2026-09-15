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
 * 过程清单来源：{@code doc/开发双线流程-需求变更.md} 第 9.2 节。
 * <p>
 * <b>改动本枚举时注意</b>：已生成的 {@code sys_file_dev_process} 记录是快照，
 * 不会随模板变化而更新；模板只影响**新派人**时生成的过程。
 *
 * @author ruoyi
 */
public enum DevLineEnum
{
    /** 系统线：合并「系统开发」与「开发完成」为 1 个过程（Q29 已确认） */
    SYSTEM("system", "系统线", Arrays.asList(
            new ProcessDef("sys_dev", "系统开发", false)
    )),

    /** 工业化线：6 个过程，其中 3 个必须上传附件 */
    INDUSTRIAL("industrial", "工业化线", Arrays.asList(
            new ProcessDef("ind_dev", "工业化开发", false),
            new ProcessDef("ind_checklist", "检测表开发", true),
            new ProcessDef("ind_package", "组工业化包", false),
            new ProcessDef("ind_inspect", "送检出送检报告", true),
            new ProcessDef("ind_ppt_test", "PPT测试", true),
            new ProcessDef("ind_finish", "需求升级结束", false)
    ));

    /** 线路编码（与 sys_file_assign.line_type 一致） */
    private final String code;

    /** 线路中文名 */
    private final String label;

    /** 该线路的过程清单（串行，顺序即执行顺序） */
    private final List<ProcessDef> processes;

    DevLineEnum(String code, String label, List<ProcessDef> processes)
    {
        this.code = code;
        this.label = label;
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
