package com.ruoyi.file.domain.enums;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * 开发线路枚举。
 * <p>
 * 每条线路固定一套串行的开发过程，过程模板存在本枚举里、不入库。
 * 已生成的 {@code sys_file_dev_process} 记录是快照，模板只影响新派人时生成的过程。
 *
 * @author ruoyi
 */
public enum DevLineEnum
{
    /** 系统线 */
    SYSTEM("system", "系统线", "system", Collections.singletonList(
            new ProcessDef("sys_dev", "", false)
    )),

    /** 数据组线：走完「更新生产配置」即结束 */
    DATA("data", "数据组", "data", Collections.singletonList(
            new ProcessDef("data_deploy", "更新生产配置", false)
    )),

    /**
     * 工业化线。
     * <p>
     * 前 3 道固定，第 4 道按数据类型二选一：
     * 正式数据走 PPT 测试，测试数据 / 无数据走送检出报告。
     * 见 {@link #processesFor(String)}。
     */
    INDUSTRIAL_DEV("industrial_dev", "工业化线", "industrial",
            Arrays.asList(
                    new ProcessDef("ind_dev", "工业化开发", false),
                    new ProcessDef("ind_checklist", "检测表开发", true),
                    new ProcessDef("ind_package", "组工业化包", false)
            ),
            Arrays.asList(
                    new ProcessDef("ind_ppt_test", "PPT测试", true),
                    new ProcessDef("ind_inspect", "送检出送检报告", true)
            ));

    /** 触发 PPT 测试末端的数据类型；其余类型走送检出报告 */
    public static final String DATA_TYPE_FORMAL = "正式数据";

    /** 正式数据末端的工序编码 */
    public static final String END_CODE_PPT = "ind_ppt_test";

    /** 测试数据 / 无数据末端的工序编码 */
    public static final String END_CODE_INSPECT = "ind_inspect";

    /** 线路编码（与 sys_file_assign.line_type 一致） */
    private final String code;

    /** 线路中文名 */
    private final String label;

    private final String roleKey;

    /** 该线路的固定过程清单（串行，顺序即执行顺序），不含末端候选 */
    private final List<ProcessDef> processes;

    /** 末端候选过程；无末端的线路为空列表 */
    private final List<ProcessDef> endProcesses;

    DevLineEnum(String code, String label, String roleKey, List<ProcessDef> processes)
    {
        this(code, label, roleKey, processes, Collections.emptyList());
    }

    DevLineEnum(String code, String label, String roleKey,
                List<ProcessDef> processes, List<ProcessDef> endProcesses)
    {
        this.code = code;
        this.label = label;
        this.roleKey = roleKey;
        this.processes = Collections.unmodifiableList(processes);
        this.endProcesses = Collections.unmodifiableList(endProcesses);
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

    /** 固定过程 + 默认末端（送检出报告） */
    public List<ProcessDef> getProcesses()
    {
        return processesFor(null);
    }

    /** 末端候选；无末端概念的线路为空列表 */
    public List<ProcessDef> getEndProcesses()
    {
        return endProcesses;
    }

    /**
     * 按数据类型取完整过程清单：固定过程 + 该类型对应的末端。
     *
     * @param dataType 数据类型；为空或无法识别时按测试数据 / 无数据处理
     * @return 过程清单，可直接用于生成工序记录
     */
    public List<ProcessDef> processesFor(String dataType)
    {
        if (endProcesses.isEmpty())
        {
            return processes;
        }
        String wantCode = DATA_TYPE_FORMAL.equals(dataType) ? END_CODE_PPT : END_CODE_INSPECT;
        ProcessDef end = null;
        for (ProcessDef def : endProcesses)
        {
            if (wantCode.equals(def.getCode()))
            {
                end = def;
                break;
            }
        }
        if (end == null)
        {
            return processes;
        }
        List<ProcessDef> all = new ArrayList<>(processes.size() + 1);
        all.addAll(processes);
        all.add(end);
        return all;
    }

    /**
     * 全部合法过程编码：固定过程 + 全部末端候选。
     * <p>
     * 派发时校验工序编码用。不能用 {@link #getProcesses()} ——
     * 它只含默认末端，另一种末端会被判为非法。
     */
    public List<ProcessDef> allProcesses()
    {
        if (endProcesses.isEmpty())
        {
            return processes;
        }
        List<ProcessDef> all = new ArrayList<>(processes.size() + endProcesses.size());
        all.addAll(processes);
        all.addAll(endProcesses);
        return all;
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
     *
     * @param roleKey 角色标识，如 {@code industrial}
     * @return 线路列表，无匹配时为空列表
     */
    public static List<DevLineEnum> linesOfRole(String roleKey)
    {
        List<DevLineEnum> result = new ArrayList<>();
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
