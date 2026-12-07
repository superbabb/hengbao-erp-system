package com.hengbao.file.service;

import com.hengbao.file.domain.DispatchLine;
import com.hengbao.file.mapper.DispatchReadMapper;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 整合需求的派发层级和进度，将组别及工序编码转换为展示名称。
 * @author pigzhu
 */
@Service
public class DispatchReadService {
    private final DispatchReadMapper mapper;

    /**
     * 初始化派发明细查询依赖。
     * @param mapper 派发查询 Mapper
     */
    public DispatchReadService(DispatchReadMapper mapper) {
        this.mapper = mapper;
    }

    /**
     * 合并组级、组合级和按需加载的人员级派发明细，填充展示名称和进度。
     * @param fileId 需求表 ID
     * @param includeStaff 是否纳入人员级派发
     * @return 按派发时间升序排列的明细
     */
    public List<DispatchLine> lines(String fileId, boolean includeStaff) {
        if (!StringUtils.hasLength(fileId)) {
            return List.of();
        }
        List<String> ids = List.of(fileId);
        List<DispatchLine> lines = new ArrayList<>(mapper.groupLines(ids));
        for (DispatchLine row : lines) {
            row.setAssignLevel("group");
            String label = lineLabels(row.getTaskLines());
            row.setLineLabel(label.isEmpty() && count(row.getStaffCount()) > 0 ? groupLabel(row.getGroupCode()) : label);
            row.setDoneState(groupState(row));
        }
        for (DispatchLine row : mapper.comboLines(ids)) {
            row.setAssignLevel("combo");
            String name = StringUtils.hasLength(row.getComboLabel()) ? row.getComboLabel() : "未命名组合";
            int members = count(row.getComboElemCount());
            row.setLineLabel("组合：" + name + (members > 1 ? " 等 " + members + " 张" : ""));
            row.setDoneState("2".equals(row.getComboStatus()) ? "done" : taskState(row));
            lines.add(row);
        }
        if (includeStaff) {
            lines.addAll(mapper.staffLines(fileId));
        }
        lines.forEach(row -> row.setGroupLabel(groupLabel(row.getGroupCode())));
        lines.sort(Comparator.comparing(DispatchLine::getAssignTime, Comparator.nullsLast(Comparator.naturalOrder())));
        return lines;
    }

    /**
     * 按关闭标记、人员派发和工序进度判断组级状态。
     * @param row 包含组内派发和工序计数的明细
     * @return 组级状态编码
     */
    private String groupState(DispatchLine row) {
        if ("1".equals(row.getCloseFlag())) {
            return "closed";
        }
        if (count(row.getStaffCount()) > 0) {
            return count(row.getStaffOpen()) == 0 ? "done" : "running";
        }
        return taskState(row);
    }

    /**
     * 按工序总数和未完成数判断工序进度。
     * @param row 包含工序计数的派发明细
     * @return 未开始、进行中或完成的状态编码
     */
    private String taskState(DispatchLine row) {
        if (count(row.getTaskTotal()) == 0) {
            return "idle";
        }
        return count(row.getTaskOpen()) == 0 ? "done" : "running";
    }

    /**
     * 将以逗号分隔的工序线编码转换为展示名称。
     * @param codes 逗号分隔的工序线编码
     * @return 用顿号连接的展示名称，未知编码直接展示
     */
    private String lineLabels(String codes) {
        if (!StringUtils.hasLength(codes)) {
            return "";
        }
        return Arrays.stream(codes.split(",")).map(String::trim).filter(s -> !s.isEmpty())
                .map(code -> switch (code) {
                    case "system" -> "系统线";
                    case "data" -> "数据组";
                    case "industrial_dev" -> "工业化线";
                    default -> code;
                }).collect(Collectors.joining("、"));
    }

    /**
     * 将派发组编码转换为展示名称。
     * @param code 派发组编码
     * @return 组名，未知编码原样返回
     */
    private String groupLabel(String code) {
        if (code == null) {
            return null;
        }
        return switch (code) {
            case "system" -> "系统组";
            case "data" -> "数据组";
            case "industrial" -> "工业化组";
            default -> code;
        };
    }

    /**
     * 将可空计数转换为整数。
     * @param value 可空的统计计数
     * @return 非空计数值，缺省为 0
     */
    private int count(Integer value) {
        return value == null ? 0 : value;
    }
}
