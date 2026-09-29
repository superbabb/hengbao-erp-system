package com.ruoyi.file.domain.enums;

import java.util.ArrayList;
import java.util.List;

/**
 * 开发组（派发去向的集合）。
 *
 * <h3>三组平级（2026-09-29，去掉「开发组」中间层）</h3>
 *
 * <pre>
 *   顶层（审核可派发）
 *   ─────────────────────────
 *   数据组    data           —— 自助式，无派人、无验收
 *   系统组    system         —— 派人 → 提交 → 验收
 *   工业化组  industrial     —— 同上，内部再分「开发 / 测试」两条支线
 * </pre>
 *
 * <p><b>2026-09-29 结构变更</b>：原先 {@code data} 与 {@code develop} 是顶层，
 * {@code system} / {@code industrial} 挂在 {@code develop} 之下（{@code tier=2}）。
 * 现在<b>删掉 {@code develop}</b>，两个子组提为顶层（{@code tier=1, parentCode=null}）——
 * 审核直接派向三个组，不再经过「开发组派发组长」那一层。
 * 因此 {@code subGroupsOf()} 现在恒返回空。
 *
 * <p>流程原文（{@code doc/新建 文本文档.txt}）的节点是：审核（E2）派向
 * {@code F1 数据组用户} 或 {@code G1 开发组用户}；开发组（G2）再派向
 * {@code H1 系统组} 或 {@code I1 工业化组}；最后由各组派发人员派人到具体开发者。
 * <b>本次变更等于去掉 G1/G2 那一层</b>（方向与 V1.4 一致）。
 *
 * <h3>两类角色，别再混为一谈（V1.6 方案 A）</h3>
 *
 * <p>每个组下面有<b>两种人</b>，必须用<b>两个角色</b>区分：
 *
 * <pre>
 *   组编码       派发人员角色(dispatcherRole)   成员角色(memberRole)
 *   data         data_leader                    data
 *   system       system_leader                  system
 *   industrial   industrial_leader              industrial
 * </pre>
 *
 * <ul>
 *   <li><b>派发人员角色</b> —— 管这个组的派发与验收：派人到具体开发者、验收过程。
 *       权限校验只看它。</li>
 *   <li><b>成员角色</b> —— 这个组的**开发人员池**，「派人」时从这里选人。
 *       它就是原来的线路标记角色（T23 / T32 建的 {@code system} / {@code industrial}
 *       / {@code data}）。</li>
 * </ul>
 *
 * <p><b>为什么必须分成两个角色</b>：若依的权限绑在<b>角色</b>上
 * （{@code sys_role_menu}），同一角色下所有用户的权限集合完全相同 ——
 * 没法在 {@code system} 角色内部再分出「谁是派发人员、谁是普通开发人员」。
 * 而 {@code system} 同时又是「派人时可选的人」，里面必然是全体系统线开发人员。
 * 若把 {@code assign:staff} 授给 {@code system}，等于系统线上人人可派人。
 *
 * <p>所以本组原方案（Q3b 方案 A：「有 system/data/industrial 角色即管对应组」）
 * 于 2026-09-20 细化为：<b>另建派发人员角色</b>，三个组口径一致。
 *
 * @author ruoyi
 */
public enum DevGroupEnum
{
    /** 数据组（**自助式**：审核派到即开工，组内任何人可完成，无需派人 / 验收） */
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

    /** 层级：1 = 顶层（审核可派发）。2026-09-29 起三个组都是 1 —— 字段保留备用 */
    private final int tier;

    /** 上级组编码；顶层为 null。2026-09-29 起恒为 null —— 字段保留备用 */
    private final String parentCode;

    /**
     * 是否**需要派人**到具体开发者。
     * <p>
     * 系统组 / 工业化组为 true；**数据组为 false** ——
     * 它是自助式的：审核派发到数据组后，组内所有成员都能看到这条线，
     * 任意一人点完成，这条线就直接算结束（不需要派人、也不需要验收）。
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
     * 是否需要派人到具体开发者。
     * <p>
     * <b>false</b>（目前只有数据组）= 自助式：审核派到组即开工，
     * 组内任一人可完成，完成即结束 —— 没有派人环节，也没有验收环节。
     */
    public boolean requiresStaff()
    {
        return requiresStaff;
    }

    /**
     * 本组名下的**直接支线**。
     * <p>
     * 系统组与数据组各一条，工业化组两条。
     * 组派发人员派人时从这里取「可选支线」列表 ——
     * 工业化组的人因此在界面上看到两个选项。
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
     * <p>
     * <b>2026-09-29 起恒返回空</b> —— 三个组都是顶层，层级只有一层。
     * 方法保留是因为 {@code subGroupsOf()} 被多处复用（判空即叶子组）。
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
     * 由**派发人员角色**反查组 —— 权限校验用。
     * <p>
     * 例：{@code system_leader} → 系统组。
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
     * 由**成员角色**（原线路标记）反查组。
     * <p>
     * 例：{@code industrial} → 工业化组（两条工业化支线共用它）。
     * 由支线反查所属组走这里。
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
     * 顶层组的编码列表 —— **审核派发的可选去向**。
     * <p>
     * 三个：{@code data} / {@code system} / {@code industrial}。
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
