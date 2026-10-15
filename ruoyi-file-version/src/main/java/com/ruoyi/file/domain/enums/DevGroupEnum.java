package com.ruoyi.file.domain.enums;

import java.util.ArrayList;
import java.util.List;

/**
 * 开发组（派发去向的集合）。
 *
 * <pre>
 *   顶层（审核可派发）
 *   ─────────────────────────
 *   数据组    data           —— 自助式，无派人、无验收
 *   系统组    system         —— 派人 → 提交 → 验收
 *   工业化组  industrial     —— 同上，内部再分「开发 / 测试」两条支线
 * </pre>
 *
 * <pre>
 *   组编码       派发人员角色(dispatcherRole)   成员角色(memberRole)
 *   data         data_leader                    data
 *   system       system_leader                  system
 *   industrial   industrial_leader              industrial
 * </pre>
 *
 * 派发人员角色管本组的派发与验收，权限校验只看它；
 * 成员角色是本组的开发人员池，派人时从中选人。
 *
 * @author ruoyi
 */
public enum DevGroupEnum
{
    /** 数据组（自助式：审核派到即开工，无需派人 / 验收） */
    DATA("data", "数据组", "data_leader", "data", 1, null, false),

    /** 系统组（顶层，需要派人到具体开发者） */
    SYSTEM("system", "系统组", "system_leader", "system", 1, null, true),

    /** 工业化组（顶层，内部含开发 / 测试两条支线，需要派人） */
    INDUSTRIAL("industrial", "工业化组", "industrial_leader", "industrial", 1, null, true);

    /** 组编码（与 sys_file_assign.group_code 一致） */
    private final String code;

    /** 组中文名 */
    private final String label;

    /** 该组**派发人员**的角色标记 —— 权限校验用 */
    private final String dispatcherRole;

    /** 该组**开发人员**的角色标记（人员池）—— 派人时选人用；开发组为 null */
    private final String memberRole;

    /** 层级：1 = 顶层（审核可派发） */
    private final int tier;

    /** 上级组编码；顶层为 null */
    private final String parentCode;

    /**
     * 是否需要派人到具体开发者；数据组为 false（自助式）。
     */
    private final boolean requiresStaff;

    DevGroupEnum(String code, String label, String dispatcherRole, String memberRole,
                 int tier, String parentCode, boolean requiresStaff)
    {
        this.code = code;
        this.label = label;
        this.dispatcherRole = dispatcherRole;
        this.memberRole = memberRole;
        this.tier = tier;
        this.parentCode = parentCode;
        this.requiresStaff = requiresStaff;
    }

    public String getCode()
    {
        return code;
    }

    public String getLabel()
    {
        return label;
    }

    /** 派发人员角色标记（权限校验用） */
    public String getDispatcherRole()
    {
        return dispatcherRole;
    }

    /** 开发人员角色标记（人员池） */
    public String getMemberRole()
    {
        return memberRole;
    }

    public int getTier()
    {
        return tier;
    }

    public String getParentCode()
    {
        return parentCode;
    }

    /** 是否顶层组（审核可直接派发到的组） */
    public boolean isTop()
    {
        return tier == 1;
    }

    /**
     * 是否需要派人到具体开发者；false 表示自助式（无派人、无验收）。
     */
    public boolean requiresStaff()
    {
        return requiresStaff;
    }

    /**
     * 本组名下的直接支线。
     * @return 支线列表，不会为 null
     */
    public List<DevLineEnum> lines()
    {
        if (memberRole == null)
        {
            return new ArrayList<>();
        }
        List<DevLineEnum> lines = DevLineEnum.linesOfRole(memberRole);
        return lines == null ? new ArrayList<>() : lines;
    }

    /**
     * 本组下辖的子组。
     *
     * @return 子组列表，不会为 null
     */
    public List<DevGroupEnum> subGroups()
    {
        return subGroupsOf(code);
    }

    /**
     * 按编码解析组
     *
     * @param code 组编码
     * @return 枚举；无法识别返回 null
     */
    public static DevGroupEnum of(String code)
    {
        if (code == null)
        {
            return null;
        }
        for (DevGroupEnum group : values())
        {
            if (group.code.equals(code))
            {
                return group;
            }
        }
        return null;
    }

    /**
     * 组中文名；无法识别时回退为原编码
     */
    public static String labelOf(String code)
    {
        DevGroupEnum group = of(code);
        return group == null ? code : group.label;
    }

    /**
     * 由派发人员角色反查组。
     *
     * @param roleKey 派发人员角色标记
     * @return 对应的组；无匹配返回 null
     */
    public static DevGroupEnum ofDispatcherRole(String roleKey)
    {
        if (roleKey == null)
        {
            return null;
        }
        for (DevGroupEnum group : values())
        {
            if (roleKey.equals(group.dispatcherRole))
            {
                return group;
            }
        }
        return null;
    }

    /**
     * 由成员角色反查组；由支线反查所属组走这里。
     *
     * @param memberRole 成员角色标记
     * @return 对应的组；无匹配返回 null
     */
    public static DevGroupEnum ofMemberRole(String memberRole)
    {
        if (memberRole == null)
        {
            return null;
        }
        for (DevGroupEnum group : values())
        {
            if (memberRole.equals(group.memberRole))
            {
                return group;
            }
        }
        return null;
    }

    /**
     * 顶层组的编码列表（审核派发的可选去向）。
     *
     * @return 顶层组编码列表
     */
    public static List<String> topCodes()
    {
        List<String> codes = new ArrayList<>();
        for (DevGroupEnum group : values())
        {
            if (group.isTop())
            {
                codes.add(group.code);
            }
        }
        return codes;
    }

    /**
     * 顶层组列表
     */
    public static List<DevGroupEnum> topGroups()
    {
        List<DevGroupEnum> groups = new ArrayList<>();
        for (DevGroupEnum group : values())
        {
            if (group.isTop())
            {
                groups.add(group);
            }
        }
        return groups;
    }

    /**
     * 某个组的下辖子组。
     *
     * @param groupCode 组编码
     * @return 子组列表；无子组或组无法识别时返回空列表
     */
    public static List<DevGroupEnum> subGroupsOf(String groupCode)
    {
        List<DevGroupEnum> groups = new ArrayList<>();
        if (groupCode == null)
        {
            return groups;
        }
        for (DevGroupEnum group : values())
        {
            if (groupCode.equals(group.parentCode))
            {
                groups.add(group);
            }
        }
        return groups;
    }

    /**
     * 全部组的编码
     */
    public static List<String> allCodes()
    {
        List<String> codes = new ArrayList<>();
        for (DevGroupEnum group : values())
        {
            codes.add(group.code);
        }
        return codes;
    }

    /**
     * 由组展开成直接支线的编码列表。
     * @param groupCode 组编码
     * @return 支线编码列表；组无法识别或无直接支线时返回空列表
     */
    public static List<String> lineCodesOf(String groupCode)
    {
        DevGroupEnum group = of(groupCode);
        if (group == null)
        {
            return new ArrayList<>();
        }
        List<String> codes = new ArrayList<>();
        for (DevLineEnum line : group.lines())
        {
            codes.add(line.getCode());
        }
        return codes;
    }

    /**
     * 判断某个组编码是否合法
     */
    public static boolean isValid(String groupCode)
    {
        return of(groupCode) != null;
    }

    /**
     * 判断某个组编码是否是顶层组（审核可派发的去向）
     */
    public static boolean isTopCode(String groupCode)
    {
        DevGroupEnum group = of(groupCode);
        return group != null && group.isTop();
    }
}
