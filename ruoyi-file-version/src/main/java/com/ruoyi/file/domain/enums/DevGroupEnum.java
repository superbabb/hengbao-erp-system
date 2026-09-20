package com.ruoyi.file.domain.enums;

import java.util.ArrayList;
import java.util.List;

/**
 * 开发组（派发层级的中间层）。
 *
 * <h3>两层结构（V1.6，2026-09-20）</h3>
 *
 * <pre>
 *   顶层（审核可派发）        下辖
 *   ─────────────────        ──────────────
 *   数据组  data             ——（无子组，直接派人）
 *   开发组  develop          ├─ 系统组    system
 *                            └─ 工业化组  industrial
 * </pre>
 *
 * <p>流程原文（{@code doc/新建 文本文档.txt}）的节点是：审核（E2）派向
 * {@code F1 数据组用户} 或 {@code G1 开发组用户}；开发组（G2）再派向
 * {@code H1 系统组} 或 {@code I1 工业化组}；最后由各组派发人员派人到具体开发者。
 *
 * <p><b>V1.4 曾把「开发组用户」解释成三个组的合称</b>（实施方案 §5 Q33），
 * 于是审核越过开发组直接打到系统组／工业化组。V1.6 恢复这一层：
 * 审核只面向 {@link #topGroups()} 两个去向。
 *
 * <h3>组与线路的关系</h3>
 *
 * <pre>
 *   数据组    data         →  数据线        data              （1 条，直接派人）
 *   系统组    system       →  系统线        system            （1 条）
 *   工业化组  industrial   →  工业化线·开发  industrial_dev    （2 条）
 *                             工业化线·测试  industrial_test
 *   开发组    develop      →  （无直接支线，需先派到上面两个子组）
 * </pre>
 *
 * <p>所以**组与线路不是 1:1**，**组本身还分两层**。
 * 「派到组」写 {@code group_code}，「派人」才写 {@code line_type}。
 *
 * <h3>与角色的关系</h3>
 *
 * <p>「组派发人员」这个身份靠现有角色认定（Q3b 方案 A）：
 *
 * <pre>
 *   组编码        roleKey      说明
 *   data          data         数据组的派发人员
 *   develop       dev_leader   ★开发组派发组长（V1.6 新增角色）
 *   system        system       系统组的派发人员
 *   industrial    industrial   工业化组的派发人员
 * </pre>
 *
 * <p>前三个组的编码与角色同名，<b>开发组是例外</b> —— 它的派发人员是
 * 「派发组长」，不是普通开发者（{@code develop} 是公共开发角色，语义不同）。
 *
 * <p>保留 code 与 roleKey 两个字段而不是合并：角色是**人的属性**，
 * 组是**任务的属性**，现在恰好同名，将来未必。
 * 校验权限用 {@link #getRoleKey()}，落库用 {@link #getCode()}。
 *
 * @author ruoyi
 */
public enum DevGroupEnum
{
    /** 数据组（顶层，无子组） */
    DATA("data", "数据组", "data", 1, null),

    /** 开发组（顶层，下辖系统组与工业化组） */
    DEVELOP("develop", "开发组", "dev_leader", 1, null),

    /** 系统组（开发组下辖） */
    SYSTEM("system", "系统组", "system", 2, "develop"),

    /** 工业化组（开发组下辖，内部含开发 / 测试两条支线） */
    INDUSTRIAL("industrial", "工业化组", "industrial", 2, "develop");

    /** 组编码（与 sys_file_assign.group_code 一致） */
    private final String code;

    /** 组中文名 */
    private final String label;

    /** 该组对应的角色标记，用于认定谁是本组的派发人员 */
    private final String roleKey;

    /** 层级：1 = 顶层（审核可派发），2 = 开发组下辖 */
    private final int tier;

    /** 上级组编码；顶层为 null */
    private final String parentCode;

    DevGroupEnum(String code, String label, String roleKey, int tier, String parentCode)
    {
        this.code = code;
        this.label = label;
        this.roleKey = roleKey;
        this.tier = tier;
        this.parentCode = parentCode;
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
     * 本组名下的**直接支线**。
     * <p>
     * 系统组与数据组各一条，工业化组两条。
     * 组派发人员派人时从这里取「可选支线」列表 ——
     * 工业化组的人因此在界面上看到两个选项。
     * <p>
     * ⚠ **开发组返回空列表**：它是中间层，自己没有支线，
     * 必须先派到系统组 / 工业化组，再由那两个组派人。
     *
     * @return 支线列表，不会为 null
     */
    public List<DevLineEnum> lines()
    {
        List<DevLineEnum> lines = DevLineEnum.linesOfRole(roleKey);
        return lines == null ? new ArrayList<>() : lines;
    }

    /**
     * 本组下辖的子组。
     * <p>
     * 只有开发组有子组（系统组、工业化组）；数据组与两个子组本身都返回空。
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
     * 某个角色对应的组。
     * <p>
     * 由「这个人有什么角色」推出「他管哪个组」。
     * 一个角色只对应一个组，所以返回单个而不是列表。
     *
     * @param roleKey 角色标记
     * @return 对应的组；无匹配返回 null
     */
    public static DevGroupEnum ofRole(String roleKey)
    {
        if (roleKey == null)
        {
            return null;
        }
        for (DevGroupEnum group : values())
        {
            if (group.roleKey.equals(roleKey))
            {
                return group;
            }
        }
        return null;
    }

    /**
     * 顶层组的编码列表 —— **审核派发的可选去向**。
     * <p>
     * 只有 {@code data} 与 {@code develop} 两个，供第 1 层派发的多选框
     * 与后端入参校验使用。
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
     * 由「组」展开成**直接支线**的编码列表。
     * <p>
     * 用途：临时派单 / 补开支线时，需要把组展开成它名下的支线，
     * 逐条判断「这条支线是不是已经开过」。
     * 工业化组会展开成两条 —— 这正是要逐条判断的原因。
     * <p>
     * ⚠ 开发组没有直接支线，返回空列表；它的线在子组名下，
     * 需要先 {@link #subGroupsOf(String)} 再取 {@link #lineCodesOf(String)}。
     *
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
     * 判断某个组编码是否是**顶层组**（审核可派发的去向）
     */
    public static boolean isTopCode(String groupCode)
    {
        DevGroupEnum group = of(groupCode);
        return group != null && group.isTop();
    }
}
