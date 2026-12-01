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
     * 工业化线。工序链固定四道，末端「PPT 测试 / 送检出报告」按数据类型二选一，
     * 不适用的一道在派发时直置为「不适用」（{@code status = 9}）。
     * 编码沿用 {@code industrial_dev}，历史任务不改。
     */
    INDUSTRIAL_DEV("industrial_dev", "工业化线", "industrial", Arrays.asList(
            new ProcessDef("ind_dev", "工业化开发", false),
            new ProcessDef("ind_checklist", "检测表开发", true),
            new ProcessDef("ind_package", "组工业化包", false),
            new ProcessDef("ind_ppt_test", "PPT测试", true),
            new ProcessDef("ind_inspect", "送检出送检报告", true)
    )),

    /** 工业化线·测试：旧支线，仅历史任务使用，不再新建 */
    INDUSTRIAL_TEST("industrial_test", "工业化线·测试", "industrial", Collections.singletonList(
            new ProcessDef("ind_ppt_test", "PPT测试", true)
    ));

    /** 线路编码（与 sys_file_assign.line_type 一致） */
    private final String code;

    /** 线路中文名 */
    private final String label;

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
