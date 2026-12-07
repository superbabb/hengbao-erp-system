package com.hengbao.file.service;

import com.hengbao.common.security.CurrentUser;
import com.hengbao.file.domain.FileRow;
import com.hengbao.file.mapper.RequirementReadMapper;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 组装提交、审批和待派发查询的用户范围及状态条件，并补齐文件标签。
 * @author pigzhu
 */
@Service
public class RequirementReadService {
    private final RequirementReadMapper mapper;
    private final FileLibrary library;

    /**
     * 初始化需求查询和标签装配依赖。
     * @param mapper 需求查询 Mapper
     * @param library 提供有效标签的文件库服务
     */
    public RequirementReadService(RequirementReadMapper mapper, FileLibrary library) {
        this.mapper = mapper;
        this.library = library;
    }

    /**
     * 按账号限定提交数据范围，展开状态筛选并补充标签。
     * @param filter 需求提交筛选条件
     * @param user 当前认证用户
     * @return 附带有效标签的提交记录
     */
    public List<FileRow> mySubmit(FileRow filter, CurrentUser user) {
        var params = filter.getParams();
        if (!user.account().isAdmin()) {
            params.put("onlyMine", user.account().getUserName());
        }
        String selected = filter.getAuditStatus();
        if ("auditing".equals(selected)) {
            params.put("auditingScope", "1");
        } else if ("archived".equals(selected)) {
            params.put("statusList", List.of("30", "40", "50"));
        } else if (StringUtils.hasLength(selected)) {
            params.put("statusList", List.of(selected));
        }
        List<FileRow> rows = mapper.mySubmit(filter);
        library.fillEffectiveTags(rows);
        return rows;
    }

    /**
     * 按当前用户查询审批页签数据，并补充有效标签。
     * @param filter 审批页签及需求筛选条件
     * @param user 当前认证用户
     * @return 附带有效标签的审批记录
     */
    public List<FileRow> auditCenter(FileRow filter, CurrentUser user) {
        filter.getParams().put("currentUser", user.account().getUserName());
        List<FileRow> rows = mapper.auditCenter(filter);
        library.fillEffectiveTags(rows);
        return rows;
    }

    /**
     * 合并待派发需求和发布组合，组合优先并按更新时间排列。
     * @param filter 待派发需求筛选条件
     * @param user 当前认证用户
     * @return 包含需求和组合的待派发列表
     */
    public List<FileRow> assignable(FileRow filter, CurrentUser user) {
        filter.getParams().put("currentUser", user.account().getUserName());
        List<FileRow> rows = new ArrayList<>(mapper.assignableFiles(filter));
        library.fillEffectiveTags(rows);
        rows.addAll(mapper.assignableCombos(filter));
        rows.sort(Comparator.comparing((FileRow row) -> !"combo".equals(row.getRowType()))
                .thenComparing(row -> row.getUpdateTime() != null ? row.getUpdateTime() : row.getCreateTime(),
                        Comparator.nullsLast(Comparator.reverseOrder())));
        return rows;
    }
}
