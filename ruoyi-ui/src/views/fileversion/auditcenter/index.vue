<template>
  <div class="app-container audit-center">
    <!-- 分池 Tab：待审核 / 待派发 / 已派发 / 作废审核 -->
    <el-tabs v-model="activeTab" @tab-click="handleTabChange">
      <el-tab-pane label="待审核" name="pending" />
      <!-- 审核通过即自动归档-->
      <el-tab-pane label="待派发" name="toAssign" />
      <el-tab-pane label="已派发" name="assigned" />
      <el-tab-pane label="作废审核" name="invalid" />
    </el-tabs>

    <!-- 作废审核：与需求审核分池，数据源不同 -->
    <template v-if="isInvalidTab">
      <el-form :model="invalidQuery" size="small" :inline="true" label-width="80px"
        style="margin-top: 4px">
        <el-form-item label="文件名">
          <el-input v-model="invalidQuery.fileName" placeholder="输入文件名称" clearable style="width: 200px"
            @keyup.enter.native="handleInvalidQuery" />
        </el-form-item>
        <el-form-item label="状态">
          <el-radio-group v-model="invalidQuery.auditStatus" @change="handleInvalidQuery">
            <el-radio-button label="0">待处理</el-radio-button>
            <el-radio-button label="">全部</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" icon="el-icon-search" size="mini" @click="handleInvalidQuery">搜索</el-button>
          <el-button icon="el-icon-refresh" size="mini" @click="resetInvalidQuery">重置</el-button>
          <el-button type="warning" icon="el-icon-plus" size="mini"
            @click="openApply" v-hasPermi="['system:file:audit:add']">提交作废申请</el-button>
        </el-form-item>
      </el-form>

      <el-table v-loading="invalidLoading" :data="invalidList" size="small" border
        :default-sort="{ prop: 'createTime', order: 'descending' }"
        @sort-change="onInvalidSortChange">
        <el-table-column label="文件名称" prop="fileName" min-width="200">
          <template slot-scope="scope">{{ displayFileName(scope.row) }}</template>
        </el-table-column>
        <el-table-column label="项目名称" prop="projectName" min-width="120" sortable="custom">
          <template slot-scope="scope">{{ scope.row.projectName || '--' }}</template>
        </el-table-column>
        <el-table-column label="版本号" prop="versionNumber" width="90" align="center" sortable="custom">
          <template slot-scope="scope">{{ scope.row.versionNumber || '所有版本' }}</template>
        </el-table-column>
        <el-table-column label="申请人" prop="applyUserNickName" width="150" align="center" sortable="custom">
          <template slot-scope="scope">
            {{ scope.row.applyUserNickName || scope.row.applyUserName || '--' }}
          </template>
        </el-table-column>
        <el-table-column label="申请原因" prop="applyReason" min-width="180" sortable="custom">
          <template slot-scope="scope">{{ scope.row.applyReason || '--' }}</template>
        </el-table-column>
        <el-table-column label="状态" prop="auditStatus" width="90" align="center" sortable="custom">
          <template slot-scope="scope">
            <el-tag v-if="scope.row.auditStatus === '0'" type="warning" size="mini">待审核</el-tag>
            <el-tag v-else-if="scope.row.auditStatus === '1'" type="success" size="mini">已同意</el-tag>
            <el-tag v-else type="danger" size="mini">已驳回</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="审核意见" prop="auditRemark" min-width="160" sortable="custom">
          <template slot-scope="scope">{{ scope.row.auditRemark || '--' }}</template>
        </el-table-column>
        <el-table-column label="申请时间" prop="createTime" width="150" align="center" sortable="custom"
          :sort-orders="['descending','ascending',null]">
          <template slot-scope="scope">{{ parseTime(scope.row.createTime, '{y}-{m}-{d} {h}:{i}') || '--' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="160" align="center" fixed="right">
          <template slot-scope="scope">
            <!-- 相邻 v-if 按钮须显式 key，避免 Vue 复用同一元素 -->
            <el-button v-if="scope.row.auditStatus === '0'" key="btn-pass" size="mini" type="success"
              @click="openInvalidAudit(scope.row, true)" v-hasPermi="['system:file:audit:audit']">通过</el-button>
            <el-button v-if="scope.row.auditStatus === '0'" key="btn-reject" size="mini" type="danger" plain
              @click="openInvalidAudit(scope.row, false)" v-hasPermi="['system:file:audit:audit']">驳回</el-button>
            <span v-if="scope.row.auditStatus !== '0'" class="invalid-done">已处理</span>
          </template>
        </el-table-column>
      </el-table>

      <!-- 不分页：作废申请量小，一次拉全 -->
      <div v-if="!invalidLoading && !invalidList.length" class="empty-tip">当前没有作废申请</div>
    </template>

    <!-- 已派发页签：需求表 / 组合 两维视图切换 -->
    <div v-if="activeTab === 'assigned'" class="assigned-view-switch">
      <el-radio-group v-model="assignedView" size="mini" @change="switchAssignedView">
        <el-radio-button label="file">需求表</el-radio-button>
        <el-radio-button label="combo">组合</el-radio-button>
      </el-radio-group>
    </div>

    <!-- 查询区（组合视图）：按成员表名模糘匹配 -->
    <el-form v-if="isComboView" size="small" :inline="true" v-show="showSearch"
      label-width="80px" style="margin-top: 4px">
      <el-form-item label="成员表名">
        <el-input id="comboKeyword" v-model="comboQuery.keyword" placeholder="输入组合内需求表名" clearable
          style="width: 220px" @keyup.enter.native="handleComboQuery" />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" icon="el-icon-search" size="mini" @click="handleComboQuery">搜索</el-button>
        <el-button icon="el-icon-refresh" size="mini" @click="resetComboQuery">重置</el-button>
      </el-form-item>
    </el-form>

    <!-- 查询区：表单绑当前分池自己的条件对象，切 Tab 不带上一条查询 -->
    <el-form v-else-if="!isInvalidTab" :model="curQuery" ref="queryForm" size="small" :inline="true" v-show="showSearch"
      label-width="80px" style="margin-top: 4px">
      <el-form-item label="需求名称" prop="fileName">
        <el-input id="fileName" v-model="curQuery.fileName" placeholder="输入需求名称" clearable style="width: 200px"
          @keyup.enter.native="handleQuery" />
      </el-form-item>
      <el-form-item label="项目名称" prop="projectName">
        <el-input id="projectName" v-model="curQuery.projectName" placeholder="输入项目名称" clearable style="width: 200px"
          @keyup.enter.native="handleQuery" />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" icon="el-icon-search" size="mini" @click="handleQuery">搜索</el-button>
        <el-button icon="el-icon-refresh" size="mini" @click="resetQuery">重置</el-button>
      </el-form-item>
    </el-form>

    <!-- 组合视图：本审核人派发出去的组合 -->
    <el-table v-if="isComboView" v-loading="comboLoading" :data="comboList" size="small" border
      :default-sort="{ prop: 'assignTime', order: 'descending' }"
      @sort-change="onComboSortChange">
      <el-table-column label="组合" prop="comboLabel" min-width="320" class-name="req-name-col" sortable="custom">
        <template slot-scope="scope">
          <span class="req-name">{{ comboNames(scope.row) }}</span>
        </template>
      </el-table-column>
      <el-table-column label="成员数" prop="elemCount" width="80" align="center" sortable="custom">
        <template slot-scope="scope">{{ scope.row.elemCount || 0 }} 张</template>
      </el-table-column>
      <el-table-column label="派发去向" width="110" align="center">
        <template slot-scope="scope">{{ groupLabel(scope.row.groupCode) || '--' }}</template>
      </el-table-column>
      <el-table-column label="派发时间" prop="assignTime" width="150" align="center" sortable="custom"
        :sort-orders="['descending','ascending',null]">
        <template slot-scope="scope">{{ parseTime(scope.row.assignTime, '{y}-{m}-{d} {h}:{i}') || '--' }}</template>
      </el-table-column>
      <el-table-column label="任务" width="150" align="center">
        <template slot-scope="scope">
          <span v-if="scope.row.taskNo">{{ scope.row.taskNo }}</span>
          <span v-else class="muted">未派工序</span>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="100" align="center">
        <template slot-scope="scope">
          <el-tag :type="comboStateType(scope.row)" size="mini" effect="plain">
            {{ comboStateLabel(scope.row) }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="110" align="center" fixed="right">
        <template slot-scope="scope">
          <el-button size="mini" type="text" icon="el-icon-time"
            @click="handleOpenComboTimeline(scope.row)">时间线</el-button>
        </template>
      </el-table-column>
    </el-table>

    <pagination v-if="isComboView" v-show="comboTotal > 0" :total="comboTotal"
      :page.sync="comboQuery.pageNum" :limit.sync="comboQuery.pageSize" @pagination="getComboList" />

    <el-table v-else-if="!isInvalidTab" ref="reqTable" v-loading="loading" :data="list" size="small" border
      :default-sort="{ prop: 'updateTime', order: 'descending' }" @sort-change="onSortChange">
      <el-table-column label="需求编号" prop="reqCode" width="150" align="center" :sortable="colSortable">
        <template slot-scope="scope">
          <span v-if="scope.row.reqCode">{{ scope.row.reqCode }}</span>
          <span v-else>--</span>
        </template>
      </el-table-column>
      <el-table-column label="需求名称" prop="fileName" min-width="170" class-name="req-name-col" :sortable="colSortable">
        <template slot-scope="scope">
          <!-- 组合行：成员表收起后由一行代表，名称用 & 连接并允许换行 -->
          <template v-if="isComboRow(scope.row)">
            <el-tag size="mini" type="warning" effect="plain" style="margin-right:6px">组合</el-tag>
            <span class="req-name">{{ scope.row.fileName }}</span>
          </template>
          <span v-else class="req-name">{{ displayFileName(scope.row) }}</span>
        </template>
      </el-table-column>
      <el-table-column label="项目名称" prop="projectName" min-width="110" :sortable="colSortable">
        <template slot-scope="scope">{{ scope.row.projectName || '--' }}</template>
      </el-table-column>
      <el-table-column v-if="activeTab !== 'assigned'" label="状态" width="100" align="center">
        <template slot-scope="scope">
          <!-- 组合行的状态由成员表决定，这一列对组合没有意义 -->
          <span v-if="isComboRow(scope.row)">--</span>
          <dict-tag v-else :options="dict.type.req_status" :value="rowStatus(scope.row)" />
        </template>
      </el-table-column>
      <el-table-column label="上传人" width="130">
        <template slot-scope="scope">
          <span>{{ scope.row.createByNickName || scope.row.createBy || '--' }}</span>
        </template>
      </el-table-column>
      <el-table-column label="更新时间" prop="updateTime" width="160" align="center" :sortable="colSortable"
        :sort-orders="['descending','ascending',null]">
        <template slot-scope="scope">
          <span>{{ parseTime(scope.row.updateTime || scope.row.createTime, '{y}-{m}-{d} {h}:{i}') }}</span>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="240" align="center" fixed="right">
        <template slot-scope="scope">
          <!-- 组合行：只有派发，其余动作针对单张表，不适用 -->
          <template v-if="isComboRow(scope.row)">
            <el-button key="btn-combo-assign" size="mini" type="text"
              icon="el-icon-s-promotion"
              @click="handleOpenComboAssign(scope.row)" v-hasPermi="['system:file:check:audit']">派发</el-button>
          </template>
          <template v-else>
          <!-- 相邻的 v-if 按钮须显式 key，避免 Vue 复用同一元素 -->
          <!-- 已驳回的附件已被物理删除，不提供下载入口 -->
          <el-button v-if="rowStatus(scope.row) !== '20'" key="btn-download" size="mini" type="text"
            icon="el-icon-download"
            @click="handleDownload(scope.row)" v-hasPermi="['system:file:download']">下载</el-button>
          <!-- 状态：审核阶段看最新版本级，进入开发后看文件级（见 rowStatus） -->
          <el-button
            v-if="rowStatus(scope.row) === '10'"
            key="btn-check"
            size="mini" type="text" icon="el-icon-s-check"
            @click="handleOpenCheck(scope.row)" v-hasPermi="['system:file:check:audit']">审核</el-button>
          <!-- 仅「审核通过」可归档（30 → 40），归档后生成需求编号并对外可见 -->
          <el-button v-if="rowStatus(scope.row) === '30'" key="btn-archive" size="mini" type="text"
            icon="el-icon-folder-checked"
            @click="handleArchive(scope.row)" v-hasPermi="['system:file:check:audit']">归档</el-button>
          <!-- 仅「已归档」可派发到组（40 → 50）；派发后本按钮消失 -->
          <el-button v-if="rowStatus(scope.row) === '40'" key="btn-assign" size="mini" type="text"
            icon="el-icon-s-promotion"
            @click="handleOpenAssign(scope.row)" v-hasPermi="['system:file:check:audit']">派发</el-button>
          <!-- 时间线：审核记录 + 操作日志 -->
          <el-button key="btn-timeline" size="mini" type="text" icon="el-icon-time"
            @click="handleOpenTimeline(scope.row)">时间线</el-button>
          </template>
        </template>
      </el-table-column>
    </el-table>

    <pagination v-else-if="!isInvalidTab" v-show="total > 0" :total="total" :page.sync="curQuery.pageNum"
      :limit.sync="curQuery.pageSize" @pagination="getList" />

    <!-- 审核弹窗 -->
    <el-dialog custom-class="app-dialog" title="上传审核" :visible.sync="checkVisible" append-to-body
      :close-on-click-modal="false">
      <el-form ref="checkForm" :model="checkForm" :rules="checkRules" label-width="90px">
        <el-form-item label="需求名称">
          <span class="check-file-name">{{ checkForm.fileName }}</span>
        </el-form-item>
        <el-form-item label="审核结果" prop="checkResult">
          <!-- id 与 form-item 的 prop 同名：Element UI 的 label for 直接取 prop，
               没有对应 id 时浏览器会报无障碍警告 -->
          <el-radio-group id="checkResult" v-model="checkForm.checkResult">
            <el-radio label="1">通过</el-radio>
            <el-radio label="2">驳回</el-radio>
          </el-radio-group>
        </el-form-item>
          <!-- 审核通过与归档捆绑为一步，归档信息在此一次填完；驳回时不需要 -->
          <template v-if="checkForm.checkResult === '1'">
            <!-- 存放路径只读，只能从目录树搜索选中回填；路径不存在时后端直接拒绝 -->
            <el-form-item label="存放路径" required>
              <el-popover v-model="dirPopoverVisible" placement="bottom-start" :width="460" trigger="click">
                <div class="dir-tree-panel">
                  <el-input v-model="dirFilter" size="mini" placeholder="搜索目录" clearable
                    prefix-icon="el-icon-search" />
                  <el-tree ref="dirTreeCheck" :data="dirTreeData" node-key="id"
                    :props="{ label: 'label', children: 'children' }" :filter-node-method="filterDirNode"
                    :expand-on-click-node="false" :default-expand-all="false" highlight-current
                    empty-text="暂无目录" @node-click="onDirPick" />
                </div>
                <el-input slot="reference" v-model="checkForm.targetPath" readonly
                  placeholder="点右侧图标搜索并选择目录">
                  <i slot="suffix" class="el-input__icon el-icon-folder-opened" />
                </el-input>
              </el-popover>
            </el-form-item>

            <!-- 版本信息：检索到同系列旧文件时提示本次归档将成为第几版；未命中不显示 -->
            <el-alert v-if="matchInfo && matchInfo.matched" type="info" :closable="false"
              show-icon style="margin-bottom:16px">
              <div slot="title">
                检测到同系列文件：{{ matchInfo.fileName || '--' }}
              </div>
              <div>
                已有版本
                <template v-if="matchInfo.currentVersionDisplay">
                  <b>{{ matchInfo.currentVersionDisplay }}</b>
                </template>
                <template v-else-if="matchInfo.currentVersionNumber">
                  <b>第 {{ matchInfo.currentVersionNumber }} 版</b>
                </template>
                <template v-else><b>未知</b></template>
                <template v-if="matchInfo.nextVersionNumber">
                  ，本次归档将成为第 <b>{{ matchInfo.nextVersionNumber }}</b> 版
                </template>
                <template v-if="matchInfo.reqCode">
                  ；所属需求编号 {{ matchInfo.reqCode }}
                </template>
              </div>
            </el-alert>
          </template>
          <el-form-item label="新文件">
            <el-checkbox v-model="checkForm.markNewFile" :disabled="!!checkForm.mergeIntoFileId">
              标注为新文件（无旧版需求表）
            </el-checkbox>
          </el-form-item>
          <el-form-item label="审核意见" prop="remark">
          <el-input id="remark" v-model="checkForm.remark" type="textarea" :rows="4" maxlength="1000" show-word-limit
            placeholder="请填写审核意见（必填）" />
        </el-form-item>
      </el-form>
      <div slot="footer">
        <el-button type="primary" :loading="checkLoading" @click="submitCheck">提交</el-button>
        <el-button @click="checkVisible = false">取消</el-button>
      </div>
    </el-dialog>

    <!-- 归档弹窗：归档说明会写进 sys_file_oper_log.remark，出现在需求时间线上 -->
    <el-dialog custom-class="app-dialog" title="归档需求" :visible.sync="archiveVisible" append-to-body
      :close-on-click-modal="false">
      <el-form ref="archiveForm" :model="archiveForm" label-width="100px">
        <el-form-item label="需求名称">
          <span class="check-file-name">{{ archiveForm.fileName }}</span>
        </el-form-item>
        <el-form-item label="当前路径">
          <span class="check-file-path">{{ archiveForm.currentPath || '--' }}</span>
        </el-form-item>


        <!--
          目标路径：树形下拉 —— 逐层展开 + 模糊搜索；
          点节点只选中不展开、不收起；根目录不入树。
        -->
        <el-form-item label="目标路径" required>
          <el-popover v-model="dirPopoverVisible" placement="bottom-start" :width="420" trigger="click">
            <div class="dir-tree-panel">
              <el-input v-model="dirFilter" size="mini" placeholder="搜索目录" clearable
                prefix-icon="el-icon-search" />
              <el-tree ref="dirTree" :data="dirTreeData" node-key="id"
                :props="{ label: 'label', children: 'children' }" :filter-node-method="filterDirNode"
                :expand-on-click-node="false" :default-expand-all="false" highlight-current empty-text="暂无目录"
                @node-click="onDirPick" />
            </div>
            <el-input slot="reference" v-model="archiveForm.targetPath"
              placeholder="可直接输入路径，或点右侧图标从目录树选择">
              <i slot="suffix" class="el-input__icon el-icon-folder-opened" />
            </el-input>
          </el-popover>
          <div class="tip-text">
            目录不存在时会自动创建；不支持根目录「/」。
          </div>
        </el-form-item>

        <!-- 归属信息跟随所选目录自动继承，不手填 -->
        <el-form-item v-if= false label="继承归属">
          <span class="check-file-path">
            项目：{{ inheritPreview.projectName || '--' }}　业务类型：{{ inheritPreview.tagsText || '跟随目录' }}
          </span>
          <div class="tip-text">这两项跟随目标目录自动继承，不再手填。</div>
        </el-form-item>

        <!-- 并入需求：列出目标路径下的文件（编号为空显示 ---） -->
        <el-form-item label="并入需求">
          <el-select v-model="archiveForm.mergeIntoFileId" filterable clearable :disabled="!canMergeTarget"
            :loading="mergeLoading" :placeholder="canMergeTarget ? '可选。留空则作为新需求归档' : '请先选择目标路径'"
            style="width:100%">
            <el-option v-for="r in mergeTargets" :key="r.fileId"
              :label="mergeOptionLabel(r)"
              :value="r.fileId" />
          </el-select>
          <div class="tip-text">
            选中后文件并入其作为新版本。留空创建新的需求表。
          </div>
        </el-form-item>

        <el-form-item label="新文件">
          <el-checkbox v-model="archiveForm.markNewFile" :disabled="!!archiveForm.mergeIntoFileId">
            标注为新文件（无旧版需求表）
          </el-checkbox>
        </el-form-item>

        <el-form-item label="归档说明">
          <el-input v-model="archiveForm.remark" type="textarea" :rows="3" maxlength="1000" show-word-limit
            placeholder="可选。会记入需求时间线" />
        </el-form-item>
      </el-form>
      <div slot="footer">
        <el-button type="primary" :loading="archiveSubmitting" @click="submitArchive">确定归档</el-button>
        <el-button @click="archiveVisible = false">取消</el-button>
      </div>
    </el-dialog>

    <!-- 派发到组：独立页，见 views/fileversion/assignpublish -->

    <!-- 时间线弹窗 -->
    <el-dialog custom-class="app-dialog" title="需求时间线" :visible.sync="timelineVisible" append-to-body>
      <div v-loading="timelineLoading" class="timeline-wrap">
        <div v-if="!timelineItems.length && !timelineLoading" class="timeline-empty">暂无记录</div>
        <el-timeline v-else>
          <el-timeline-item v-for="(item, idx) in timelineItems" :key="idx"
            :timestamp="item.time" :type="item.type" placement="top">
            <div class="timeline-title">{{ item.title }}</div>
            <div v-if="item.detail" class="timeline-detail">{{ item.detail }}</div>
            <div v-if="item.operator" class="timeline-operator">操作人：{{ item.operator }}</div>
          </el-timeline-item>
        </el-timeline>
      </div>
    </el-dialog>

    <!-- 作废审批弹窗：通过 / 驳回共用 -->
    <el-dialog custom-class="app-dialog" :title="invalidAuditForm.pass ? '通过作废申请' : '驳回作废申请'"
      :visible.sync="invalidAuditVisible" append-to-body :close-on-click-modal="false">
      <el-form label-width="90px">
        <el-form-item label="文件名称">
          <span class="check-file-name">{{ displayFileName(invalidAuditForm.row) }}</span>
        </el-form-item>
        <el-form-item label="申请原因">
          <span class="check-file-name">{{ invalidAuditForm.applyReason || '--' }}</span>
        </el-form-item>
        <el-form-item label="审核意见">
          <el-input v-model="invalidAuditForm.remark" type="textarea" :rows="3" maxlength="1000"
            show-word-limit placeholder="可选" />
        </el-form-item>
        <!-- 通过后直接作废，必须在提交前提醒 -->
        <el-alert v-if="invalidAuditForm.pass" type="warning" :closable="false" show-icon
          title="通过后该文件立即作废，可在文件管理中取消作废" />
      </el-form>
      <div slot="footer">
        <el-button type="primary" :loading="invalidAuditSubmitting" @click="submitInvalidAudit">确定</el-button>
        <el-button @click="invalidAuditVisible = false">取消</el-button>
      </div>
    </el-dialog>

    <!-- 提交作废申请弹窗 -->
    <el-dialog custom-class="app-dialog" title="提交作废申请" :visible.sync="applyVisible" append-to-body
      :close-on-click-modal="false">
      <el-form label-width="90px">
        <el-form-item label="选择文件" required>
          <el-input v-model="applyQuery.fileName" placeholder="输入文件名搜索" clearable
            @keyup.enter.native="searchApplyFiles">
            <el-button slot="append" icon="el-icon-search" @click="searchApplyFiles">搜索</el-button>
          </el-input>
        </el-form-item>
        <el-table v-if="applyFiles.length" :data="applyFiles" size="mini" border max-height="220"
          highlight-current-row @current-change="onApplyFilePick">
          <el-table-column label="文件名称" prop="fileName" min-width="200">
            <template slot-scope="scope">{{ displayFileName(scope.row) }}</template>
          </el-table-column>
          <el-table-column label="项目" prop="projectName" min-width="120">
            <template slot-scope="scope">{{ scope.row.projectName || '--' }}</template>
          </el-table-column>
        </el-table>
        <div v-if="applyPicked" class="apply-picked">已选：{{ displayFileName(applyPicked) }}</div>
        <el-form-item label="审核人" required style="margin-top:12px">
          <el-select v-model="applyForm.auditUserId" filterable placeholder="请选择" style="width:100%"
            @change="onAuditUserPick">
            <el-option v-for="u in auditUsers" :key="u.userId"
              :label="u.nickName ? (u.nickName + '（' + u.userName + '）') : u.userName" :value="u.userId" />
          </el-select>
        </el-form-item>
        <el-form-item label="申请原因">
          <el-input v-model="applyForm.applyReason" type="textarea" :rows="3" maxlength="1000"
            show-word-limit placeholder="可选" />
        </el-form-item>
      </el-form>
      <div slot="footer">
        <el-button type="primary" :loading="applySubmitting" @click="submitApply">提交</el-button>
        <el-button @click="applyVisible = false">取消</el-button>
      </div>
    </el-dialog>
  </div>
</template>

<script>
import { listAuditCenter, checkReq, getReqTimeline, archiveReq, matchReqByName, listMergeTargets, listAuditCenterCombos } from '@/api/fileversion/reqcenter'
import { operTypeLabel } from '@/utils/fileversion/operType'
import { GROUP_LABELS } from '@/utils/fileversion/dict'
import { downloadFile, listDirTree, listFile, listAudit, auditFile, addAudit, getAuditUsers } from '@/api/fileversion/file'
import { saveAs } from 'file-saver'
import { applyTableSort } from '@/utils/fileversion/tableSort'

/**
 * 需求审核列表的可排序列。
 * selectAuditCenterList 的 sf 与派生表 lv 都含 create_time/update_time，
 * 不带别名会报列名不明确，所以全带 sf. 前缀。
 */
const SORT_COLS = {
  reqCode: 'sf.req_code',
  fileName: 'sf.file_name',
  projectName: 'sf.project_name',
  updateTime: 'sf.update_time'
}

/** 作废审核表可排序列；文件名称是三级兜底表达式，不进白名单 */
const INVALID_SORT_COLS = {
  projectName: 'a.project_name',
  versionNumber: 'a.version_number',
  applyUserNickName: 'a.apply_user_nick_name',
  applyReason: 'a.apply_reason',
  auditStatus: 'a.audit_status',
  auditRemark: 'a.audit_remark',
  createTime: 'a.create_time'
}

/** 已派发组合视图的可排序列；任务号是 outer apply 派生列，不进白名单 */
const COMBO_SORT_COLS = {
  comboLabel: 'c.combo_label',
  elemCount: 'c.elem_count',
  assignTime: 'c.assign_time'
}

export default {
  name: 'AuditCenter',
  dicts: ['req_status', 'sys_business_type'],
  data() {
    return {
      loading: true,
      showSearch: true,
      total: 0,
      list: [],
      // 当前分池：pending 待我审核 / checked 我审核的 / assigned 我派发的
      activeTab: 'pending',
      // 每个分池各持一份「条件 + 页码」，key = 分池名，由 ensureQuery() 懒创建
      queryMap: {},
      // 审核弹窗
      checkVisible: false,
      checkLoading: false,
      checkForm: {
        fileId: null, fileName: '', checkResult: '1', remark: '',
        // S12：审核通过即自动归档，归档路径随审核一起提交
        targetPath: '',
        // 目标目录 ID（目录树选中后回填）
        targetDirId: null,
        // 同系列命中时自动并入该需求，作为它的新版本
        mergeIntoFileId: null,
        // 归档后标注为新文件（无旧版需求表），默认勾选
        markNewFile: true
      },
      checkRules: {
        checkResult: [{ required: true, message: '请选择审核结果', trigger: 'change' }],
        remark: [{ required: true, message: '审核意见不能为空', trigger: 'blur' }]
      },
      // 归档弹窗
      archiveVisible: false,
      archiveSubmitting: false,
      // targetPath 为展示用路径，targetDirId 为对应目录 ID
      archiveForm: {
        fileId: null,
        fileName: '',
        currentPath: '',
        targetPath: '',
        targetDirId: null,
        // 项目名与业务类型从目标目录继承，不在此表单
        mergeIntoFileId: null,
        remark: '',
        // 归档后标注为新文件（无旧版需求表），默认勾选
        markNewFile: true
      },
      // 目标路径的树形下拉
      dirPopoverVisible: false,
      dirTreeData: [],
      dirFilter: '',
      /*
       * 「同名匹配自动填充」写入的路径值：下拉打开时若路径仍等于它就不当搜索词，
       * 展示完整目录树；用户手动改动或选过目录后置空。
       */
      autoFilledPath: '',
      // 同名匹配结果（打开弹窗时自动查一次，用于预填目标路径）
      matchInfo: { matched: false, prefix: '', fileName: '', projectName: '', tags: [] },
      // 并入目标：只列目标路径下的已归档需求
      mergeTargets: [],
      mergeLoading: false,
      // 时间线弹窗
      timelineVisible: false,
      timelineLoading: false,
      // 「已派发」页签的两维视图：file 需求表 / combo 组合
      assignedView: 'file',
      comboLoading: false,
      comboList: [],
      comboTotal: 0,
      comboQuery: { pageNum: 1, pageSize: 10, keyword: null },
      timelineItems: [],
      // 作废审核页签
      invalidLoading: false,
      invalidList: [],
      invalidQuery: { fileName: null, auditStatus: '0' },
      // 作废审批弹窗
      invalidAuditVisible: false,
      invalidAuditSubmitting: false,
      invalidAuditForm: { auditId: null, row: null, applyReason: '', pass: true, remark: '' },
      // 提交作废申请弹窗
      applyVisible: false,
      applySubmitting: false,
      applyFiles: [],
      applyPicked: null,
      applyQuery: { fileName: '' },
      applyForm: { auditUserId: null, applyReason: '' },
      auditUsers: []
    }
  },
  created() {
    // 支持从首页快捷入口带 tab 参数直达对应分池（如 tab=toAssign）
    const q = this.$route.query || {}
    const valid = ['pending', 'toAssign', 'assigned', 'invalid']
    if (q.tab && valid.indexOf(q.tab) !== -1) {
      this.activeTab = q.tab
    }
    // 先建好当前分池的条件再查（模板依赖 curQuery）
    this.ensureQuery(this.activeTab)
    this.getList()
  },
  computed: {
    /** 当前是否作废审核页签：数据源与需求审核不同 */
    isInvalidTab() {
      return this.activeTab === 'invalid'
    },
    /** 「已派发」页签是否切到了组合视图 */
    isComboView() {
      return this.activeTab === 'assigned' && this.assignedView === 'combo'
    },
    /**
     * 当前分池的查询条件：返回 queryMap 里的对象本身，模板 v-model 直接写入它。
     */
    curQuery() {
      return this.queryMap[this.activeTab] || { pageNum: 1, pageSize: 10, fileName: null, projectName: null }
    },
    /** 待派发是两条查询内存合并后手工分页，后端读不到排序列，页签下不开三角 */
    colSortable() {
      return this.activeTab === 'toAssign' ? false : 'custom'
    },
    /**
     * 能否填「并入需求」：目标路径已选定且不是根目录。
     * 根目录下不归属任何项目，把需求并入根目录下的某张表没有语义。
     */
    canMergeTarget() {
      const p = (this.archiveForm.targetPath || '').trim()
      return !!p && p !== '/'
    },
    /**
     * 继承预览：优先取同名匹配的结果，否则取所选目录节点的项目名；
     * 业务类型仅在匹配命中时可见。
     */
    inheritPreview() {
      if (this.matchInfo && this.matchInfo.matched) {
        return {
          projectName: this.matchInfo.projectName,
          tagsText: this.tagText(this.matchInfo.tags)
        }
      }
      if (!this.archiveForm.targetDirId) {
        return {}
      }
      const node = this.findDirNode(this.dirTreeData, this.archiveForm.targetDirId)
      return { projectName: node ? node.projectName : '' }
    }
  },
  watch: {
    /**
     * 首页快捷入口二次跳转：组件被 keep-alive 复用，created 不会重跑，
     * 靠 query.tab 变化切分池。
     */
    '$route.query.tab'(tab) {
      if (this.$route.path !== '/auditcenter') return
      const valid = ['pending', 'toAssign', 'assigned', 'invalid']
      if (!tab || valid.indexOf(tab) === -1) return
      this.activeTab = tab
      this.ensureQuery(this.activeTab)
      this.getList()
    },
    /** 目录搜索框 → 过滤两棵目录树（归档 dirTree / 审核 dirTreeCheck） */
    dirFilter(val) {
      this.$nextTick(() => {
        this.applyDirFilter(this.$refs.dirTreeCheck, val)
        this.applyDirFilter(this.$refs.dirTree, val)
      })
    },
    /**
     * 下拉打开时把输入框当前值同步成搜索词，并手动再跑一次 filter
     * （新旧值相同时 dirFilter 的 watch 不会触发）。
     */
    dirPopoverVisible(val) {
      if (!val) return
      // 哪个弹窗开着就取哪张表单的路径；两个弹窗共用同一个下拉面板
      const form = (this.checkVisible && !this.archiveVisible) ? this.checkForm : this.archiveForm
      const cur = (form.targetPath || '').trim()
      // 路径仍是自动填充值时展示完整目录树；否则取路径最后一段作为搜索词
      const seg = (cur && cur === this.autoFilledPath)
              ? ''
              : (cur.split('/').filter(Boolean).pop() || '')
      this.dirFilter = seg
      this.$nextTick(() => {
        this.applyDirFilter(this.$refs.dirTreeCheck, seg)
        this.applyDirFilter(this.$refs.dirTree, seg)
      })
    }
  },
  methods: {
    /** 已派发页签切换需求表 / 组合视图 */
    switchAssignedView() {
      if (this.isComboView) {
        this.getComboList()
      } else {
        this.getList()
      }
    },
    /** 我派发的组合 */
    getComboList() {
      this.comboLoading = true
      listAuditCenterCombos(this.comboQuery).then(res => {
        this.comboList = res.rows || []
        this.comboTotal = Number(res.total) || 0
      }).catch(() => {
        this.comboList = []
        this.comboTotal = 0
      }).finally(() => {
        this.comboLoading = false
      })
    },
    handleComboQuery() {
      this.comboQuery.pageNum = 1
      this.getComboList()
    },
    /** 组合视图表头排序：交给后端，取消时回落 assign_time desc */
    onComboSortChange(sort) {
      applyTableSort(this.comboQuery, sort, COMBO_SORT_COLS)
      this.getComboList()
    },
    resetComboQuery() {
      this.comboQuery.keyword = null
      this.comboQuery.pageNum = 1
      this.getComboList()
    },
    /**
     * 组合成员名：combo_label 是成员文件名用 $ 拼接的长串，
     * 每个成员占一行、行尾用 $ 承接下一行；单成员不换行。
     */
    comboNames(row) {
      const parts = (row.comboLabel || row.mainFileName || '')
        .split('$').map(s => s.trim()).filter(s => s)
      return parts.length ? parts.join('$\n') : '--'
    },
    /** 组合状态：已终止优先，其次已完成 / 进行中 */
    comboStateLabel(row) {
      if (row.closeFlag === '1') {
        return '已终止'
      }
      return row.status === '2' ? '已完成' : '进行中'
    },
    comboStateType(row) {
      if (row.closeFlag === '1') {
        return 'danger'
      }
      return row.status === '2' ? 'success' : 'primary'
    },
    /** 组合时间线：取主成员那张表的时间线（带组合节点） */
    handleOpenComboTimeline(row) {
      const fileId = row.mainFileId
      if (!fileId) {
        this.$message.info('该组合没有可查看的成员表')
        return
      }
      this.handleOpenTimeline({ fileId })
    },
    /**
     * 列表行的状态：开发中 / 已完成（50/60）取文件级，其余取最新版本级。
     */
    rowStatus(row) {
      if (!row) {
        return ''
      }
      const fileStatus = row.auditStatus
      if (fileStatus === '50' || fileStatus === '60') {
        return fileStatus
      }
      return row.latestVersionAuditStatus
    },
    /** 查询列表 */
    getList() {
      // 作废页签走自己的数据源
      if (this.isInvalidTab) {
        this.getInvalidList()
        return
      }
      // 组合视图走组合数据源
      if (this.isComboView) {
        this.getComboList()
        return
      }
      const q = this.ensureQuery(this.activeTab)
      this.loading = true
      // 分池以当前 Tab 为准
      q.auditTab = this.activeTab
      listAuditCenter(q).then(res => {
        this.list = res.rows || []
        this.total = Number(res.total) || 0
      }).catch(() => {
        this.list = []
        this.total = 0
      }).finally(() => {
        this.loading = false
      })
    },
    /** 取（必要时创建）某个分池的查询条件（须用 $set） */
    ensureQuery(tab) {
      if (!this.queryMap[tab]) {
        this.$set(this.queryMap, tab, {
          pageNum: 1,
          pageSize: 10,
          auditTab: tab,
          fileName: null,
          projectName: null
        })
      }
      return this.queryMap[tab]
    },
    /** 切换分池：各分池保留自己的页码与查询条件 */
    handleTabChange() {
      this.ensureQuery(this.activeTab)
      // 换分池即换数据集，表头排序一并清掉，避免箭头与实际排序脱节
      Object.keys(this.queryMap).forEach(k => {
        this.queryMap[k].orderByColumn = null
        this.queryMap[k].isAsc = null
      })
      if (this.$refs.reqTable) {
        this.$refs.reqTable.clearSort()
      }
      this.getList()
    },
    /** 搜索：只作用于当前分池 */
    handleQuery() {
      this.curQuery.pageNum = 1
      this.getList()
    },
    /**
     * 表头排序：交给后端，取消时回落 mapper 自带的 update_time desc。
     * 待派发由两条查询内存合并分页，后端读不到排序列，页签下不显示排序三角。
     */
    onSortChange(sort) {
      // 参数已空说明是切页签清箭头触发的，不用再查一次
      if (!sort || !sort.order) {
        if (!this.curQuery.orderByColumn) {
          return
        }
      }
      applyTableSort(this.curQuery, sort, SORT_COLS)
      this.getList()
    },
    /** 重置：只清当前分池的条件，别的分池不动 */
    resetQuery() {
      const q = this.curQuery
      q.fileName = null
      q.projectName = null
      q.pageNum = 1
      this.getList()
    },

    /* ---------- 作废审核页签 ---------- */

    /** 拉作废申请列表 */
    getInvalidList() {
      this.invalidLoading = true
      const q = {
        fileName: this.invalidQuery.fileName || null,
        pageNum: 1, pageSize: 200,
        orderByColumn: this.invalidQuery.orderByColumn || null,
        isAsc: this.invalidQuery.isAsc || null
      }
      // 空字符串表示「全部」，不传状态条件
      if (this.invalidQuery.auditStatus) {
        q.auditStatus = this.invalidQuery.auditStatus
      }
      listAudit(q).then(res => {
        this.invalidList = res.rows || res.data || []
      }).catch(() => {
        this.invalidList = []
      }).finally(() => {
        this.invalidLoading = false
      })
    },
    /** 作废表表头排序：交给后端，取消时回落 create_time desc */
    onInvalidSortChange(sort) {
      const col = sort && sort.order ? INVALID_SORT_COLS[sort.prop] : null
      this.invalidQuery.orderByColumn = col || null
      this.invalidQuery.isAsc = col ? (sort.order === 'ascending' ? 'asc' : 'desc') : null
      this.getInvalidList()
    },
    handleInvalidQuery() {
      this.getInvalidList()
    },
    /**
     * 展示用文件名：表格、弹窗、已选提示统一走这里，保证两处不会不一致。
     * 顺序：最新版本真实名 → 后端已兜底的 file_name → '--'。
     */
    displayFileName(row) {
      if (!row) {
        return '--'
      }
      const candidates = [row.currentVersionOriginalName, row.fileName]
      for (let i = 0; i < candidates.length; i++) {
        const v = candidates[i]
        if (v && String(v).trim()) {
          return v
        }
      }
      return '--'
    },
    resetInvalidQuery() {
      this.invalidQuery = { fileName: null, auditStatus: '0' }
      this.getInvalidList()
    },
    /** 打开通过/驳回弹窗 */
    openInvalidAudit(row, pass) {
      this.invalidAuditForm = {
        auditId: row.auditId,
        // 弹窗与表格同源取展示名，避免两边不一致
        row: row,
        applyReason: row.applyReason,
        pass: pass,
        remark: ''
      }
      this.invalidAuditVisible = true
    },
    submitInvalidAudit() {
      const f = this.invalidAuditForm
      this.invalidAuditSubmitting = true
      // auditStatus: '1' 通过（文件随之作废）/ '2' 驳回
      auditFile(f.auditId, f.pass ? '1' : '2', (f.remark || '').trim() || null).then(res => {
        this.$modal.msgSuccess((res && res.msg) || '已处理')
        this.invalidAuditVisible = false
        this.getInvalidList()
      }).catch(() => {
      }).finally(() => {
        this.invalidAuditSubmitting = false
      })
    },
    /** 打开提交作废申请弹窗 */
    openApply() {
      this.applyQuery = { fileName: '' }
      this.applyFiles = []
      this.applyPicked = null
      this.applyForm = { auditUserId: null, applyReason: '' }
      this.applyVisible = true
      this.loadAuditUsers()
    },
    loadAuditUsers() {
      if (this.auditUsers.length) {
        return
      }
      getAuditUsers().then(res => {
        this.auditUsers = (res.data || []).map(u => ({
          userId: u.userId, userName: u.userName, nickName: u.nickName
        }))
      }).catch(() => {
        this.auditUsers = []
      })
    },
    /** 搜可作废的文件（复用需求列表接口） */
    searchApplyFiles() {
      const kw = (this.applyQuery.fileName || '').trim()
      listFile({ fileName: kw || null, pageNum: 1, pageSize: 20 }).then(res => {
        this.applyFiles = res.rows || []
      }).catch(() => {
        this.applyFiles = []
      })
    },
    onApplyFilePick(row) {
      this.applyPicked = row
    },
    onAuditUserPick(userId) {
      const u = this.auditUsers.find(x => x.userId === userId)
      if (u) {
        this.applyForm.auditUserName = u.userName
        this.applyForm.auditUserNickName = u.nickName
      }
    },
    submitApply() {
      if (!this.applyPicked) {
        this.$message.warning('请选择文件')
        return
      }
      if (!this.applyForm.auditUserId) {
        this.$message.warning('请选择审核人')
        return
      }
      const f = this.applyForm
      // 写库时不要占位符：有真名就写，没有就留空由后端补齐
      const pickedName = this.applyPicked.currentVersionOriginalName || this.applyPicked.fileName || ''
      this.applySubmitting = true
      addAudit({
        fileId: this.applyPicked.fileId,
        versionId: '',
        fileName: pickedName,
        projectName: this.applyPicked.projectName || '-',
        versionNumber: '所有版本',
        auditUserId: f.auditUserId,
        auditUserName: f.auditUserName,
        auditUserNickName: f.auditUserNickName,
        applyReason: (f.applyReason || '').trim()
      }).then(res => {
        this.$modal.msgSuccess((res && res.msg) || '已提交')
        this.applyVisible = false
        this.getInvalidList()
      }).catch(() => {
      }).finally(() => {
        this.applySubmitting = false
      })
    },
    /** 下载当前版本。
     *  响应拦截器对 blob 请求直接返回 Blob；后端出错时已在拦截器里提示并 reject。 */
    handleDownload(row) {
      downloadFile(row.fileId).then(res => {
        if (res instanceof Blob) {
          const name = row.currentVersionOriginalName || row.fileName || 'download'
          saveAs(res, name)
          return
        }
        this.$message.error('下载失败')
      }).catch(() => {
        // 错误提示已由拦截器统一弹出，此处不重复
      })
    },
    /** 打开审核弹窗 */
    handleOpenCheck(row) {
      this.checkForm = {
        fileId: row.fileId,
        fileName: row.currentVersionOriginalName || row.fileName,
        checkResult: '1',
        remark: '',
        // S12：审核通过即自动归档，归档路径随审核一起提交
        targetPath: '',
        // 目标目录 ID（目录树选中后回填）
        targetDirId: null,
        markNewFile: true
      }
      // 并入候选与匹配结果都是弹窗级状态，打开前先清掉上一次的残留
      this.mergeTargets = []
      this.matchInfo = { matched: false, prefix: '', fileName: '', projectName: '', tags: [] }
      // 审核弹窗也要选归档路径，先加载目录树（与归档弹窗共用同一份数据）
      this.loadDirTree()
      this.checkVisible = true
      // 打开即自动检索同系列旧文件，命中则预填路径、预选并入目标
      this.autoMatchByName(row.fileId, this.checkForm, 'dirTreeCheck')
      this.$nextTick(() => {
        this.$refs.checkForm && this.$refs.checkForm.clearValidate()
      })
    },
    /** 提交审核 */
    submitCheck() {
      this.$refs.checkForm.validate(valid => {
        if (!valid) return
        this.checkLoading = true
        // 审核通过与归档一步完成，点「通过」须先选好存放路径
        const passed = this.checkForm.checkResult === '1'
        if (passed && !this.checkForm.targetPath) {
          this.$modal.msgError('请选择存放路径（点右侧图标搜索目录）')
          this.checkLoading = false
          return
        }
        checkReq({
          fileId: this.checkForm.fileId,
          checkResult: this.checkForm.checkResult,
          remark: this.checkForm.remark,
          // 驳回时后端不会用到
          targetPath: passed ? this.checkForm.targetPath : null,
          // 通过时若命中同系列则并入该需求作为新版本，不生成新编号
          mergeIntoFileId: passed ? (this.checkForm.mergeIntoFileId || null) : null,
          // 并入不产生新需求表，不标新
          markNewFile: passed && !this.checkForm.mergeIntoFileId ? !!this.checkForm.markNewFile : false
        }).then(() => {
          this.$modal.msgSuccess('审核完成')
          this.checkVisible = false
          this.getList()
        }).catch(() => {}).finally(() => {
          this.checkLoading = false
        })
      })
    },
    /** 打开归档弹窗（补齐归属 + 分配路径 + 可选并入已有需求） */
    handleArchive(row) {
      this.archiveForm = {
        fileId: row.fileId,
        fileName: row.currentVersionOriginalName || row.fileName,
        currentPath: row.currentPath || '',
        targetPath: '',
        targetDirId: null,
        mergeIntoFileId: null,
        remark: '',
        markNewFile: true
      }
      this.mergeTargets = []
      this.dirFilter = ''
      this.autoFilledPath = ''
      this.matchInfo = { matched: false, prefix: '', fileName: '', projectName: '', tags: [] }
      this.archiveVisible = true
      this.loadDirTree()
      this.autoMatchByName(row.fileId)
    },
    /**
     * 按文件名前缀（截断 V 之前）找同系列文档，命中就预填目标路径。
     * <p>
     * 只是「预填」—— 审核仍可改。查不到不算错，手动选目录即可。
     */
    autoMatchByName(fileId, form, treeRefName) {
      /*
       * 归档 / 审核两个弹窗共用。
       *   form       写入哪张表单（归档 archiveForm / 审核 checkForm），不传用 archiveForm
       *   treeRefName 高亮哪棵树（归档 dirTree / 审核 dirTreeCheck）
       */
      const target = form || this.archiveForm
      const treeRef = treeRefName || 'dirTree'
      if (!fileId) return
      matchReqByName(fileId).then(res => {
        const info = (res && res.data) || { matched: false }
        this.matchInfo = info
        if (!info.matched || !info.targetPath) return
        target.targetPath = this.normalizePath(info.targetPath)
        // 记下这个值：下次打开下拉时不把它当搜索词（理由见 data 里的注释）
        this.autoFilledPath = target.targetPath
        // 目录ID直接取匹配结果里的 —— 不必等目录树加载完（那两件事是并行的，
        // 靠 $nextTick 去树里找节点在树数据未到时拿不到）
        if (info.targetDirId) {
          target.targetDirId = info.targetDirId
        }
        /*
         * 命中同系列文档时自动并入（作为它的新版本）。
         * canMerge 为 false 表示版本相同，并入会被同名检查拒掉，保持新建需求。
         */
        if (info.fileId && info.canMerge !== false) {
          target.mergeIntoFileId = info.fileId
        } else {
          target.mergeIntoFileId = null
        }
        this.loadMergeTargets(target.targetDirId)
        this.$nextTick(() => {
          // 同步高亮/展开到该节点，免得审核看不出选中的是哪一层
          const tree = this.$refs[treeRef]
          if (!tree) return
          const node = this.findDirNodeByPath(tree.data, info.targetPath)
          if (!node) return
          tree.setCurrentKey(node.id)
          const stored = tree.store && tree.store.nodesMap ? tree.store.nodesMap[node.id] : null
          if (stored && stored.childNodes && stored.childNodes.length) {
            stored.expanded = true
          }
        })
      }).catch(() => {})
    },
    /** 按路径在树里找节点 */
    findDirNodeByPath(nodes, path) {
      for (const n of (nodes || [])) {
        if (n.path === path) return n
        const hit = this.findDirNodeByPath(n.children, path)
        if (hit) return hit
      }
      return null
    },
    /** 按 id 在树里找节点 */
    findDirNode(nodes, id) {
      for (const n of (nodes || [])) {
        if (n.id === id) return n
        const hit = this.findDirNode(n.children, id)
        if (hit) return hit
      }
      return null
    },
    /**
     * 并入候选的显示文案：需求名（编号）。
     * 旧数据可能没有需求编号，此时编号位显示 --- 而不是留空。
     */
    mergeOptionLabel(r) {
      const name = r.currentVersionOriginalName || r.fileName || '(未命名)'
      // 带上「当前最新版本」：选中后本次归档就是它的下一个版本，
      // 审核据此判断会不会把重复版本并进去。
      const ver = r.currentVersionNumber ? '，当前 V' + r.currentVersionNumber : ''
      return name + '（' + (r.reqCode || '---') + ver + '）'
    },
    /**
     * 路径统一成「/a/b/」形态。
     * <p>
     * 库里存量数据的 current_path 有的带尾斜杠有的不带，
     * 于是自动填充得到「/学习文档」、手动选目录得到「/学习文档/」，两种写法混着看很乱。
     */
    normalizePath(p) {
      let s = (p || '').trim()
      if (!s) return ''
      if (!s.startsWith('/')) s = '/' + s
      if (!s.endsWith('/')) s = s + '/'
      return s
    },
    /** 标签键 → 中文名 */
    tagText(tags) {
      if (!tags || !tags.length) return ''
      const map = {}
      ;(this.dict.type.sys_business_type || []).forEach(d => { map[d.value] = d.label })
      return tags.map(t => map[t] || t).join('、')
    },
    /**
     * 加载全部目录并组装成树。
     * <p>
     * 每次重拉：归档前往往刚建完目录，缓存会选不到新目录。
     * 目录数量不大，这次开销可以接受。
     */
    loadDirTree() {
      listDirTree().then(res => {
        this.dirTreeData = this.buildDirTree(res.data || [])
      }).catch(() => {
        this.dirTreeData = []
      })
    },
    /**
     * 扁平目录列表 → 树。
     * <p>
     * 无子节点的节点**不设 children**（而不是设为空数组）—— el-tree 对空数组
     * 也会画展开箭头，而这棵树上“有箭头”应当严格等价于“真的有子文件夹”。
     */
    buildDirTree(list) {
      const byId = {}
      list.forEach(d => {
        byId[d.fileId] = {
          id: d.fileId,
          label: d.fileName,
          path: d.currentPath || '/',
          parentId: d.parentId,
          projectName: d.projectName,
          children: undefined
        }
      })
      const roots = []
      Object.keys(byId).forEach(k => {
        const node = byId[k]
        const parent = node.parentId ? byId[node.parentId] : null
        if (parent) {
          if (!parent.children) parent.children = []
          parent.children.push(node)
        } else {
          roots.push(node)
        }
      })
      return roots
    },
    /**
     * 目录树模糊过滤：命中项及其整棵子树可见。
     * <p>
     * 判定规则：自身命中，或任一父目录命中，则本节点可见。
     * 因此命中一个目录时，它下面的所有子目录一并展示（便于选中具体层级）；
     * 与命中项无关的分支仍会被剪掉。
     * <p>
     * 命中项的祖先链由 el-tree 自动保留（自身不可见但任一子节点可见时置为可见）。
     */
    filterDirNode(value, data, node) {
      if (!value) return true
      const kw = value.toLowerCase()
      const hit = d => ((d && d.label) || '').toLowerCase().indexOf(kw) >= 0
      if (hit(data)) return true
      // 父目录命中 → 本目录也算命中，保留其子树
      let cur = node ? node.parent : null
      while (cur) {
        if (hit(cur.data)) return true
        cur = cur.parent
      }
      return false
    },
    /**
     * 对单棵目录树应用过滤词。
     * <p>
     * 两棵目录树（归档 dirTree / 审核 dirTreeCheck）共用同一套过滤逻辑；
     * 某棵树的弹窗从未打开时 ref 不存在，直接跳过。
     */
    applyDirFilter(tree, val) {
      if (!tree || typeof tree.filter !== 'function') return
      tree.filter(val)
      // el-tree 已自动展开可见节点，这里再展开一次作为兜底
      if (val) this.expandTreeNodes(tree)
    },
    /** 把过滤后仍可见的节点展开（抽出来供两棵树共用） */
    expandTreeNodes(tree) {
      if (!tree || !tree.store || !tree.store.nodesMap) return
      Object.keys(tree.store.nodesMap).forEach(id => {
        const node = tree.store.nodesMap[id]
        if (node && node.visible && node.childNodes && node.childNodes.length) {
          node.expanded = true
        }
      })
    },
    /**
     * 选中目录。
     * <p>
     * 只覆盖路径、不关闭下拉 —— 用户可能选错了要马上重选，
     * 每次都要重新点开面板太碎。点面板外才收起。
     */
    onDirPick(node) {
      if (!node || !node.id) return
      /*
       * 这棵目录树被两个弹窗共用：归档弹窗和审核弹窗。
       * 审核弹窗没有「并入需求」，选完路径就够；归档弹窗还要连带处理并入目标。
       * 用「哪个弹窗开着」分流，避开把路径写错对象。
       */
      const toCheck = this.checkVisible && !this.archiveVisible
      const pickedPath = this.normalizePath(node.path)
      if (toCheck)
      {
        /*
         * 审核侧：同步路径与目录 ID；路径被手动改过就不再沿用自动匹配的并入目标。
         */
        this.checkForm.targetPath = pickedPath
        this.checkForm.targetDirId = node.id
        this.autoFilledPath = ''
        this.checkForm.mergeIntoFileId = null
      }
      else
      {
        this.archiveForm.targetPath = pickedPath
        this.archiveForm.targetDirId = node.id
        // 用户主动选过了，自动填充的“一次性”状态解除，以后打开下拉恢复正常搜索
        this.autoFilledPath = ''
        // 路径变了，原先选中的并入目标很可能不在新目录下 —— 清掉，避免带着失效选择提交
        this.archiveForm.mergeIntoFileId = null
        this.loadMergeTargets()
      }
      // 展开该节点，展示其所有子文件夹（有子节点才有箭头，没子节点则展开为空）
      const tree = toCheck ? this.$refs.dirTreeCheck : this.$refs.dirTree
      const stored = tree && tree.store && tree.store.nodesMap ? tree.store.nodesMap[node.id] : null
      if (stored && stored.childNodes && stored.childNodes.length) {
        stored.expanded = true
      }
    },
    /**
     * 列出目标目录下已归档的需求（并入候选）。
     * <p>
     * 走专用接口：/list 会先过 resolveParentId 与 minAuditStatus，两处都可能把它卡掉；
     * 专用接口按 parentId 直查、只认 req_code 非空。
     */
    loadMergeTargets(targetDirId) {
      /*
       * 归档 / 审核两个弹窗共用；不传参时读 archiveForm.targetDirId。
       */
      const dirId = targetDirId === undefined ? this.archiveForm.targetDirId : targetDirId
      if (!dirId) {
        this.mergeTargets = []
        return
      }
      this.mergeLoading = true
      listMergeTargets(dirId).then(res => {
        this.mergeTargets = res.data || []
      }).catch(() => {
        this.mergeTargets = []
      }).finally(() => {
        this.mergeLoading = false
      })
    },
    /**
     * 提交归档（30 审核通过 → 40 已归档）。二次确认后才动数据。
     * 项目名与业务类型由后端从目标目录继承。
     */
    submitArchive() {
      const merging = !!this.archiveForm.mergeIntoFileId
      // 路径框可手动输入，统一成「/a/b/」后再提交（后端也容错，但先规整总是好的）
      const target = this.normalizePath(this.archiveForm.targetPath)

      // 只需路径；项目名 / 业务类型由后端继承
      if (!merging && !target) {
        this.$message.warning('请指定存放路径')
        return
      }

      const tip = merging
        ? '确认归档？该文件将作为所选需求的新版本并入，不生成新编号。'
        : '确认归档？归档后将生成需求编号，并把文件移动到「' + target + '」。若目标目录不存在会自动创建。'

      this.$modal.confirm(tip).then(() => {
        this.archiveSubmitting = true
        return archiveReq({
          fileId: this.archiveForm.fileId,
          remark: this.archiveForm.remark,
          targetPath: target || null,
          mergeIntoFileId: this.archiveForm.mergeIntoFileId || null,
          markNewFile: merging ? false : !!this.archiveForm.markNewFile
        })
      }).then(res => {
        this.$modal.msgSuccess((res && res.msg) || '归档成功')
        this.archiveVisible = false
        this.getList()
      }).catch(() => {}).finally(() => {
        this.archiveSubmitting = false
      })
    },
    /** 派发：跳独立页（与组合派发同一形态），逻辑见 views/fileversion/assignpublish */
    /** 待派发页的组合行：成员表收起后由它代表 */
    isComboRow(row) {
      return !!row && row.rowType === 'combo'
    },
    /** 组合行派发：进派发页，三组默认全选，逐表静默跳过已派过的 */
    handleOpenComboAssign(row) {
      this.$router.push({
        path: '/assignpublish',
        query: {
          comboId: row.comboId,
          fileName: row.fileName
        }
      })
    },
    handleOpenAssign(row) {
      this.$router.push({
        path: '/assignpublish',
        query: {
          fileId: row.fileId,
          fileName: row.currentVersionOriginalName || row.fileName
        }
      })
    },
    /** 打开时间线 */
    handleOpenTimeline(row) {
      this.timelineVisible = true
      this.timelineLoading = true
      this.timelineItems = []
      getReqTimeline(row.fileId).then(res => {
        this.timelineItems = this.buildTimeline(res.data || {})
      }).catch(() => {
        this.timelineItems = []
      }).finally(() => {
        this.timelineLoading = false
      })
    },
    /**
     * 合并两个来源为时间线。
     * checks 是结构化审核记录（含意见），logs 是通用操作流水；
     * 按时间倒序展示（最新的在最上面，与 el-timeline 的阅读习惯一致）。
     */
    buildTimeline(data) {
      const items = []
      const checks = data.checks || []
      const logs = data.logs || []
      checks.forEach(c => {
        items.push({
          time: c.checkTime ? this.parseTime(c.checkTime, '{y}-{m}-{d} {h}:{i}') : '',
          sortKey: c.checkTime ? new Date(c.checkTime).getTime() : 0,
          type: c.checkResult === '2' ? 'danger' : 'success',
          title: c.checkResult === '2' ? '审核驳回' : '审核通过',
          detail: c.checkRemark || '',
          operator: c.checkByName || c.checkBy || ''
        })
      })
      logs.forEach(l => {
        items.push({
          time: l.operTime ? this.parseTime(l.operTime, '{y}-{m}-{d} {h}:{i}') : '',
          sortKey: l.operTime ? new Date(l.operTime).getTime() : 0,
          type: '',
          // oper_type 是英文标识（如 check_reject），必须翻成中文再展示
          title: operTypeLabel(l.operType),
          detail: l.remark || '',
          operator: l.operUserNickName || l.operUserName || ''
        })
      })
      /*
       * 新增版本节点：第 1 版叫「上传」，由后端下发并已含在 logs 里，这里跳过；
       * 从 V2 起才作为独立节点，标题用版本名区分来源（并入 / 替换 / 手动上传）。
       */
      const versions = data.versions || []
      versions.forEach(v => {
        if (String(v.versionNumber) === '1') {
          return
        }
        items.push({
          time: v.createTime ? this.parseTime(v.createTime, '{y}-{m}-{d} {h}:{i}') : '',
          sortKey: v.createTime ? new Date(v.createTime).getTime() : 0,
          type: '',
          title: '新增版本 ' + (v.versionName || ('V' + v.versionNumber)),
          detail: v.originalName || '',
          operator: v.createByName || v.createBy || ''
        })
      })
      /*
       * 派发节点（审核 → 组）。
       * 去向不在 sys_file_oper_log 里（该表无目标组字段），
       * 由后端从 sys_file_assign 单独下发，且只含第 1 层（group）。
       * 已关闭的派发要标出来：该线路已结束，再派给同一个组会被拒绝。
       */
      const assigns = data.assigns || []
      assigns.forEach(a => {
        const closed = a.closeFlag === '1'
        items.push({
          time: a.assignTime ? this.parseTime(a.assignTime, '{y}-{m}-{d} {h}:{i}') : '',
          sortKey: a.assignTime ? new Date(a.assignTime).getTime() : 0,
          type: closed ? 'danger' : 'info',
          title: '派发到' + this.groupLabel(a.groupCode) + (closed ? '（已关闭）' : ''),
          detail: closed
            ? '本条线路已结束' + (a.closeRemark ? '；原因：' + a.closeRemark : '')
            : (a.assignRemark || ''),
          operator: closed
            ? (a.closeByName || a.assignByName || a.assignBy || '')
            : (a.assignByName || a.assignBy || '')
        })
      })
      /*
       * 组合派发节点：有组合的表不写组级派发记录，工业化线由组合承载，
       * 只能从 sys_req_combo 取，否则时间线上看不到它是怎么进的工业化组。
       */
      const combos = data.combos || []
      combos.forEach(c => {
        const n = c.elemCount || 1
        items.push({
          time: c.assignTime ? this.parseTime(c.assignTime, '{y}-{m}-{d} {h}:{i}') : '',
          sortKey: c.assignTime ? new Date(c.assignTime).getTime() : 0,
          type: c.status === '2' ? 'success' : 'info',
          title: '随组合派发到' + this.groupLabel(c.groupCode),
          detail: '组合含 ' + n + ' 张表；'
            + (c.taskNo ? ('任务 ' + c.taskNo) : '尚未派工序')
            + (c.status === '2' ? '（组合已完成）' : ''),
          operator: c.assignByName || c.assignBy || ''
        })
      })
      items.sort((a, b) => b.sortKey - a.sortKey)
      return items
    },
    /**
     * 组编码 → 中文名。
     * 空值返回空串（这里拼在提示文案里，不需要 -- 占位）。
     */
    groupLabel(code) {
      return GROUP_LABELS[code] || code || ''
    }
  }
}
</script>

<style scoped>
/*
 * 需求名称列：长名称换行完整展示。
 * 不用 show-overflow-tooltip：悬浮提示层会与表格行重叠，改换行展开。
 * pre-line 让组合成员的 $ 断行生效，单行名称的表现与 normal 相同。
 */
.audit-center>>>.el-table .req-name-col .cell {
  white-space: pre-line;
  word-break: break-all;
  line-height: 20px;
}

.audit-center .req-name {
  color: #172B4D;
  font-weight: 500;
}

.audit-center .check-file-name {
  color: #172B4D;
  font-weight: 500;
}

/* 文件路径可能很长，允许断行 */
.audit-center .check-file-path {
  color: #606266;
  word-break: break-all;
}

/* 作废审核页签：已处理行、选中提示、空态 */
.audit-center .invalid-done {
  color: #909399;
  font-size: 12px;
}

.audit-center .apply-picked {
  margin-top: 8px;
  color: #172B4D;
  font-size: 13px;
}

.audit-center .empty-tip {
  padding: 24px 0;
  text-align: center;
  color: #909399;
  font-size: 13px;
}

.audit-center .tip-text {
  margin-top: 6px;
  color: #8993A4;
  font-size: 12px;
  line-height: 1.5;
}

.audit-center .timeline-wrap {
  min-height: 120px;
  max-height: 480px;
  overflow-y: auto;
}

.audit-center .timeline-empty {
  color: #8993A4;
  text-align: center;
  padding: 40px 0;
}

.audit-center .timeline-title {
  font-weight: 600;
  color: #172B4D;
}

.audit-center .timeline-detail {
  margin-top: 4px;
  color: #5E6C84;
  font-size: 13px;
  line-height: 1.6;
  word-break: break-word;
}

.audit-center .timeline-operator {
  margin-top: 4px;
  color: #8993A4;
  font-size: 12px;
}
/* 已派发页签的维度切换：与查询区拉开一点距离 */
.audit-center .assigned-view-switch {
  margin: 6px 0 2px;
}

.audit-center .muted {
  color: #909399;
}
</style>

<style>
/*
  归档弹窗的目录树下拉。
  注意：el-popover 默认 append-to-body，内容渲染在组件 scope 之外，
  写在 <style scoped> 里不会生效。靠 .dir-tree-panel 前缀把影响面圈住。
*/
.dir-tree-panel {
  max-height: 320px;
  overflow: auto;
}

.dir-tree-panel .el-tree {
  margin-top: 6px;
  max-height: 270px;
  overflow: auto;
}

</style>
