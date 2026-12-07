package com.hengbao.file.controller;

import com.hengbao.common.AjaxResult;
import com.hengbao.common.exception.ServiceException;
import com.hengbao.file.domain.PublishCombo;
import com.hengbao.file.domain.PublishComboItem;
import com.hengbao.file.mapper.PublishComboMapper;
import java.util.HashMap;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 按需求或组合 ID 查询发布组合，并装配各组合的成员需求。
 * @author pigzhu
 */
@RestController
@RequestMapping("/system/file/combo")
@PreAuthorize("@ss.hasPermi('system:file:combo:list') or @ss.hasPermi('system:file:assign:staff')")
public class PublishComboController {
    private static final int QUERY_BATCH_SIZE = 1000;
    private final PublishComboMapper mapper;

    /**
     * 初始化发布组合查询依赖。
     * @param mapper 发布组合 Mapper
     */
    public PublishComboController(PublishComboMapper mapper) {
        this.mapper = mapper;
    }

    /**
     * 查询需求所属组合，并分批加载各组合成员。
     * @param fileId 需求表 ID
     * @return 包含成员明细的组合列表响应
     */
    @GetMapping("/byFile/{fileId}")
    public AjaxResult byFile(@PathVariable String fileId) {
        List<PublishCombo> combos = mapper.byFile(fileId);
        List<String> ids = combos.stream().map(PublishCombo::getComboId).toList();
        var items = new HashMap<String, List<PublishComboItem>>();
        for (int offset = 0; offset < ids.size(); offset += QUERY_BATCH_SIZE) {
            var batch = ids.subList(offset, Math.min(offset + QUERY_BATCH_SIZE, ids.size()));
            items.putAll(mapper.items(batch).stream().collect(Collectors.groupingBy(PublishComboItem::getComboId)));
        }
        combos.forEach(combo -> combo.setItems(items.getOrDefault(combo.getComboId(), List.of())));
        return AjaxResult.success(combos);
    }

    /**
     * 查询指定发布组合及其成员明细。
     * @param comboId 发布组合 ID
     * @return 包含组合详情和成员列表的响应
     * @throws ServiceException 指定组合不存在
     */
    @GetMapping("/detail/{comboId}")
    public AjaxResult detail(@PathVariable String comboId) {
        PublishCombo combo = mapper.find(comboId);
        if (combo == null) {
            throw new ServiceException("组合不存在");
        }
        combo.setItems(mapper.items(List.of(comboId)));
        return AjaxResult.success(combo);
    }
}
