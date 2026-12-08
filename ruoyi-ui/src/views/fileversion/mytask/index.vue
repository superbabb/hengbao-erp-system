<template>
  <div class="app-container my-task">
    <!--
      单层标签：
        待完成 / 待验收 / 已完成 / 全部 —— 开发人员的过程清单（有 dev:finish 才显示）
        待我验收 / 待派人 / 开发组派发 —— 派发人员
    -->
    <el-tabs v-model="activeTab" @tab-click="handleTabChange">
      <el-tab-pane v-for="t in allTabs" :key="t.name" :label="t.label" :name="t.name" />
    </el-tabs>

    <!-- ② 待我验收：派发人员 -->
    <verify-panel v-if="activeTab === 'verify'" key="tab-verify"
      :verify-loading="verifyLoading" :upper-verify-loading="upperVerifyLoading"
      :tasks="upperVerifyTasks" :keyword.sync="curKeyword"
      @verify-process="handleVerifyProcess" @open-report="handleOpenReport" />

    <!-- ① 过程清单：待完成 / 待验收 / 已完成 / 全部（开发人员） -->
    <!-- 数据范围由后端按登录用户（dev_user_id）锁定，前端无需指定 -->
    <process-list-panel v-else-if="isProcessTab" key="tab-process"
      :loading="loading" :rows="processRows" :active-tab="activeTab"
      :is-data-tab="isDataTab" :keyword.sync="curKeyword"
      @complete="handleComplete" @open-detail="handleOpenTaskDetail" />
    <pending-assign-panel v-else-if="activeTab === 'pendingAssign'" key="tab-pending-assign"
      ref="pendingPanel"
      :dispatch-loading="dispatchLoading" :dispatcher-loading="dispatcherLoading"
      :dispatch-list="dispatchList" :reassignable="reassignable"
      :show-industrial="isIndustrialDispatcher || isAdmin"
      :keyword.sync="curKeyword" :pending-type.sync="pendingAssignType"
      @download-file="handleDownloadFile" @open-dispatch="handleOpenDispatch"
      @create-order="handleCreateIndOrder" @dispatch-order="handleDispatchByOrder"
      @terminate-order="handleTerminateOrder"
      @terminate="handleTerminateLine" @open-reassign="handleOpenReassign" />

    <!-- ⑤ 返工（临时派单） -->
    <rework-panel v-else-if="activeTab === 'rework'" key="tab-rework"
      :loading="dispatcherLoading" :system-rows="reworkableSystem"
      :industrial-rows="reworkableIndustrial" :is-industrial-dispatcher="isIndustrialDispatcher"
      @open-temp="handleOpenTempDispatch" @open-no-req="handleOpenNoReqDispatch"
      @rework="handleOpenRework" />
    <closing-panel v-else-if="activeTab === 'closing'" key="tab-closing"
      :loading="closingLoading" :rows="closingList" :keyword.sync="curKeyword" />
    <div v-else-if="activeTab === 'adminAll'" key="tab-admin-all">
      <div class="admin-search-bar">
        <el-input v-model="adminKeyword" size="small" clearable
          placeholder="搜索任务编号 / 需求名称 / 施工单号"
          prefix-icon="el-icon-search"
          @keyup.enter.native="getAdminAll()"
          @clear="getAdminAll()" />
        <el-button size="small" type="primary" @click="getAdminAll()">搜索</el-button>
      </div>

      <!--
        筛选栏：与关键字叠加生效，两张表共用
      -->
      <div class="admin-filter-bar">
        <el-select v-model="adminFilter.categories" multiple collapse-tags size="mini"
          placeholder="分类" clearable style="width: 160px" @change="getAdminAll()">
          <el-option v-for="o in CATEGORY_OPTIONS" :key="o.value" :label="o.label" :value="o.value" />
        </el-select>
        <el-select v-model="adminFilter.developUserId" size="mini" filterable clearable
          placeholder="开发人员" style="width: 160px" @change="getAdminAll()">
          <el-option v-for="u in adminDevOptions" :key="u.userId"
            :label="u.nickName || u.userName" :value="u.userId" />
        </el-select>
        <el-date-picker v-model="adminFilter.finishRange" type="daterange" size="mini"
          value-format="yyyy-MM-dd" start-placeholder="完成时间 起" end-placeholder="止"
          style="width: 260px" @change="getAdminAll()" />
        <el-select v-model="adminFilter.sortBy" size="mini" clearable
          placeholder="排序方式" style="width: 150px" @change="getAdminAll()">
          <el-option label="默认（未结单在前）" value="" />
          <el-option label="期望完成时间 ↑" value="expectAsc" />
          <el-option label="期望完成时间 ↓" value="expectDesc" />
        </el-select>
        <el-button size="mini" @click="resetAdminFilter">重置</el-button>
      </div>

      <!-- 系统组任务与工序：仅系统组分派人员可见 -->
      <template v-if="showSystemTaskTable">
        <div class="section-title">任务与工序</div>
        <div class="admin-task-scroll" ref="adminScrollSystem" @scroll="onAdminScroll('system', $event)">
          <div class="admin-head">
            <div>任务编号</div>
            <div>需求</div>
            <div>支线</div>
            <div>项目类型</div>
            <div>分类</div>
            <div>开发人员</div>
            <div>任务状态</div>
            <div>期望完成时间</div>
            <div>详情</div>
          </div>
          <div v-if="adminStateOf('system').loading" class="admin-more-tip">加载中…</div>
          <div v-else-if="!adminTasksOf('system').length" class="empty-tip">当前没有任何任务</div>
          <template v-else>
            <div class="admin-virtual-inner" :style="{ height: adminTotalHeightOf('system') + 'px' }">
              <div class="admin-virtual-content" :style="{ transform: 'translateY(' + adminOffsetYOf('system') + 'px)' }">
                <div v-for="row in adminRowsOf('system')" :key="row.taskId" class="admin-row">
                  <div>{{ row.taskNo || '--' }}</div>
                  <div class="ac-req">
                    <span class="ac-ellipsis" :title="row.projectName || ''">{{ row.projectName || '--' }}</span>
                    <!--
                      一项目多任务后，同一项目名下会有多条任务，项目名完全相同。
                      把任务编号作为副标题带一份，区分「这是哪一批」。
                    -->
                    <span class="ac-sub">{{ row.taskNo || '' }}</span>
                    <el-tag v-if="row.lineType === 'system' && row.projectId" size="mini" type="info" effect="plain">项目</el-tag>
                  </div>
                  <div>
                    <el-tag v-if="row.lineType" size="mini" effect="plain">{{ lineLabel(row.lineType) }}</el-tag>
                    <span v-else>--</span>
                  </div>
                  <div>{{ row.projectType || '--' }}</div>
                  <div>{{ categoryLabel(row.category) }}</div>
                  <div class="ac-ellipsis"
                    :title="latestDevText(row)">{{ latestDevText(row) }}</div>
                  <div>
                    <el-tag size="mini" :type="taskStatusType(row.taskStatus)">{{ taskStatusLabel(row.taskStatus) }}</el-tag>
                  </div>
                  <div>{{ parseTime(row.expectFinishTime, '{y}-{m}-{d} {h}:{i}') || '--' }}</div>
                  <div>
                    <el-button type="text" size="mini" @click="handleOpenTaskDetail(row)">详情</el-button>
                    <!-- 编辑：跳详情页并自动开编辑弹窗，复用同一套表单 -->
                    <el-button v-if="row.taskStatus !== '40'" type="text" size="mini"
                      @click="handleEditTask(row)">编辑</el-button>
                  </div>
                </div>
              </div>
            </div>
            <div v-if="adminStateOf('system').loadingMore" class="admin-more-tip">加载中…</div>
            <div v-else-if="adminStateOf('system').noMore" class="admin-more-tip">没有更多了</div>
          </template>
        </div>
      </template>

      <!-- 工业化组任务与工序：仅工业化组分派人员可见 -->
      <template v-if="showIndustrialTaskTable">
        <div class="section-title" :style="showSystemTaskTable ? 'margin-top:18px' : ''">任务与工序</div>
        <div class="admin-task-scroll" ref="adminScrollIndustrial" @scroll="onAdminScroll('industrial', $event)">
          <div class="admin-head admin-head-industrial">
            <div>任务编号</div>
            <div>需求</div>
            <div>数据类型</div>
            <div>模块（芯片）型号</div>
            <div>开发人员</div>
            <div>任务状态</div>
            <div>期望完成时间</div>
            <div>详情</div>
          </div>
          <div v-if="adminStateOf('industrial').loading" class="admin-more-tip">加载中…</div>
          <div v-else-if="!adminTasksOf('industrial').length" class="empty-tip">当前没有任何任务</div>
          <template v-else>
            <div class="admin-virtual-inner" :style="{ height: adminTotalHeightOf('industrial') + 'px' }">
              <div class="admin-virtual-content" :style="{ transform: 'translateY(' + adminOffsetYOf('industrial') + 'px)' }">
                <div v-for="row in adminRowsOf('industrial')" :key="row.taskId" class="admin-row admin-row-industrial">
                  <div>{{ row.taskNo || '--' }}</div>
                  <div class="ac-req">
                    <span class="ac-ellipsis" :title="row.projectName || ''">{{ row.projectName || '--' }}</span>
                  </div>
                  <div>
                    <el-tag v-if="row.indDataType" size="mini" effect="plain">{{ row.indDataType }}</el-tag>
                    <span v-else>--</span>
                  </div>
                  <div class="ac-ellipsis" :title="row.chipModel || ''">{{ row.chipModel || '--' }}</div>
                  <div class="ac-ellipsis"
                    :title="latestDevText(row)">{{ latestDevText(row) }}</div>
                  <div>
                    <el-tag size="mini" :type="taskStatusType(row.taskStatus)">{{ taskStatusLabel(row.taskStatus) }}</el-tag>
                  </div>
                  <div>{{ parseTime(row.expectFinishTime, '{y}-{m}-{d} {h}:{i}') || '--' }}</div>
                  <div>
                    <el-button type="text" size="mini" @click="handleOpenTaskDetail(row)">详情</el-button>
                    <el-button v-if="row.taskStatus !== '40'" type="text" size="mini"
                      @click="handleEditTask(row)">编辑</el-button>
                  </div>
                </div>
              </div>
            </div>
            <div v-if="adminStateOf('industrial').loadingMore" class="admin-more-tip">加载中…</div>
            <div v-else-if="adminStateOf('industrial').noMore" class="admin-more-tip">没有更多了</div>
          </template>
        </div>
      </template>

      <div class="section-title" v-if="isAdmin"  style="margin-top:18px">
        数据组工序
        <el-tag v-if="adminDataProcesses.length" size="mini" type="warning" effect="plain">
          {{ adminDataProcesses.length }} 道
        </el-tag>
      </div>
      <!-- 数据组工序：固定高度内滚动（略低于 15 行，保证出现滚动条），每次多载 15 条 -->
      <el-table v-if="adminDataProcesses.length && isAdmin" ref="dataProcTable"
        :data="adminDataProcesses.slice(0, dataProcLimit)" size="small" border max-height="560"
        @sort-change="onDataProcSort">
        <el-table-column label="需求" prop="fileName" min-width="200" show-overflow-tooltip sortable="custom">
          <template slot-scope="scope">{{ scope.row.fileName || '--' }}</template>
        </el-table-column>
        <el-table-column label="工序" prop="seqNo" min-width="160" sortable="custom">
          <template slot-scope="scope">{{ scope.row.seqNo }}. {{ scope.row.processName }}</template>
        </el-table-column>
        <el-table-column label="状态" width="100" align="center">
          <template slot-scope="scope">
            <el-tag size="mini" :type="processStatusType(scope.row.status, scope.row)">{{ processStatusLabel(scope.row.status, scope.row) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="开发人员" prop="devUserName" width="110" align="center" sortable="custom">
          <template slot-scope="scope">{{ scope.row.devUserName || '--' }}</template>
        </el-table-column>
        <el-table-column label="开发完成时间" prop="devFinishTime" width="150" align="center" sortable="custom">
          <template slot-scope="scope">
            {{ parseTime(scope.row.devFinishTime, '{y}-{m}-{d} {h}:{i}') || '--' }}
          </template>
        </el-table-column>
      </el-table>
    </div>


    <!-- 临时派单 · 选需求：挑一个已归档需求后进入「逐工序派人」；
         assignId 留空，由后端查本组那条 -->
    <el-dialog custom-class="app-dialog" title="临时派单" :visible.sync="tempDispatchVisible" append-to-body
      :close-on-click-modal="false">
      <el-form :inline="true" size="small" style="margin-bottom:6px">
        <el-form-item label="关键词">
          <el-input v-model="tempKeyword" placeholder="需求名 / 项目名 / 需求编号" clearable
            style="width:260px" @keyup.enter.native="searchTempFiles" />
        </el-form-item>
        <el-form-item v-if="myGroups.length > 1" label="派到哪个组">
          <el-select v-model="tempGroup" size="small" placeholder="请选择" style="width:170px">
            <el-option v-for="g in myGroups" :key="g.groupCode"
              :label="g.groupLabel" :value="g.groupCode" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="canTempPickCombo">
          <el-switch v-model="showTempCombos" active-text="显示组合" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" icon="el-icon-search" @click="searchTempFiles">搜索</el-button>
        </el-form-item>
      </el-form>

      <!-- 选中组合后列成员，避免只看组合名不知道派哪几张 -->
      <div v-if="tempCombo" class="combo-member-box">
        <div v-for="(m, i) in tempComboMembers" :key="m.fileId" class="combo-member-line">
          {{ i + 1 }}. {{ m.fileName }}
          <span v-if="m.reqCode" class="combo-member-code">{{ m.reqCode }}</span>
        </div>
      </div>
      <!--
        多选：已归档需求表可以一次派多张（系统线一任务覆盖多表）。
        置灰规则（见 tempSelectable）：已在进行中的表；跨项目的表；组合的成员表。
      -->
      <el-table ref="tempTable" v-loading="tempLoading" :data="tempRows" size="small" border height="330"
        row-key="rowKey" @selection-change="onTempSelectionChange"
        @row-click="onTempRowClick">
        <el-table-column type="selection" width="44" align="center" :selectable="tempSelectable" />
        <el-table-column label="需求名称" min-width="520" show-overflow-tooltip>
          <template slot-scope="scope">
            <template v-if="scope.row.rowType === 'combo'">
              <el-tag size="mini" type="warning" effect="plain" style="margin-right:6px">组合</el-tag>
              {{ comboRowTitle(scope.row) }}
            </template>
            <span v-else>{{ scope.row.fileName || '--' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="需求编号" width="140" align="center">
          <template slot-scope="scope">
            <span v-if="scope.row.rowType === 'combo'">{{ scope.row.elemCount }} 张</span>
            <span v-else>{{ scope.row.reqCode || '--' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="项目名称" min-width="220" show-overflow-tooltip>
          <template slot-scope="scope">
            <span v-if="scope.row.rowType === 'combo'">
              {{ scope.row.status === '1' ? '已派发' : '未派发' }}
            </span>
            <span v-else>{{ scope.row.projectName || '--' }}</span>
          </template>
        </el-table-column>
      </el-table>
      <div v-if="!tempLoading && !tempRows.length" class="empty-tip">没有匹配的已归档需求</div>
      <!-- 先点的那张决定项目；跨项目的行会被置灰 -->
      <div v-if="tempSelected.length" class="temp-picked-tip">
        已选 {{ tempSelected.length }} 张
        <span v-if="tempSelectedProjectName">· {{ tempSelectedProjectName }}</span>
      </div>

      <div slot="footer">
        <el-button type="primary" :disabled="!tempSelected.length && !tempCombo" @click="pickTempFiles">
          去派发{{ tempDispatchCount ? ('（' + tempDispatchCount + ' 张）') : '' }}
        </el-button>
        <el-button @click="tempDispatchVisible = false">取消</el-button>
      </div>
    </el-dialog>


    <!-- 完成弹窗 -->
    <el-dialog custom-class="app-dialog" title="提交完成" :visible.sync="completeVisible" append-to-body
      :close-on-click-modal="false" :destroy-on-close="true"
      @open="onDialogOpen('完成弹窗')" @opened="onDialogOpened('完成弹窗')"
      @close="onDialogClose('完成弹窗')" @closed="onDialogClosed('完成弹窗')">
      <el-form ref="completeForm" :model="completeForm" label-width="100px">
        <el-form-item label="需求">
          <span class="check-file-name">{{ completeForm.fileName || '--' }}</span>
        </el-form-item>
        <el-form-item label="过程">
          <span class="check-file-name">{{ completeForm.processName }}</span>
        </el-form-item>
        <el-form-item v-if="isPackageComplete" label="包名" required>
          <el-input v-model="completeForm.packageName" maxlength="255"
            placeholder="组包后的包名，必填" />
        </el-form-item>
        <!-- 数据组：不要附件与开发说明，改为提供「下载需求表」 -->
        <el-form-item v-if="isDataComplete" label="需求表">
          <el-button size="mini" type="primary" plain icon="el-icon-download"
            :loading="reqDownloading" @click="downloadReqFile">下载需求表</el-button>
          <div class="tip-text">下载该需求当前版本的文件</div>
        </el-form-item>
        <template v-else>
          <el-form-item :label="completeForm.needAttach === '1' ? '附件' : '附件（可选）'"
            :required="completeForm.needAttach === '1'">
            <el-upload ref="attachUpload" action="#" :auto-upload="false" :limit="1"
              :file-list="attachFileList" :on-change="onAttachChange" :on-remove="onAttachRemove"
              :on-exceed="onAttachExceed">
              <el-button size="mini" icon="el-icon-upload2">选择文件</el-button>
            </el-upload>
            <div class="tip-text">
              {{ completeForm.needAttach === '1' ? '该过程必须上传附件才能提交。' : '可不传。' }}
            </div>
          </el-form-item>
          <el-form-item label="开发说明">
            <el-input v-model="completeForm.remark" type="textarea" :autosize="{ minRows: 8, maxRows: 16 }"
              maxlength="1000" show-word-limit placeholder="可选。会记入过程记录" />
          </el-form-item>
        </template>
      </el-form>
      <div slot="footer">
        <el-button type="primary" :loading="submitting" @click="submitComplete">提交</el-button>
        <el-button @click="completeVisible = false">取消</el-button>
      </div>
    </el-dialog>

    <!-- 更换开发人员弹窗 -->
    <el-dialog custom-class="app-dialog" title="更换开发人员" :visible.sync="reassignVisible" append-to-body
      :close-on-click-modal="false" :destroy-on-close="true"
      @open="onDialogOpen('更换人员弹窗')" @opened="onDialogOpened('更换人员弹窗')"
      @close="onDialogClose('更换人员弹窗')" @closed="onDialogClosed('更换人员弹窗')">
      <el-form label-width="110px">
        <el-form-item :label="isSystemReassign ? '项目名称' : '需求名称'">
          <span class="check-file-name">{{ reassignForm.fileName || '--' }}</span>
        </el-form-item>
        <el-form-item label="支线">
          <el-tag size="mini" effect="plain">{{ lineLabel(reassignForm.lineType) }}</el-tag>
        </el-form-item>
        <el-form-item label="当前开发人员">
          <span class="check-file-name">{{ reassignForm.oldDevName || '--' }}</span>
        </el-form-item>
        <el-form-item label="新开发人员">
          <el-select v-model="reassignForm.newDevUserId" filterable placeholder="选择开发人员"
            style="width: 100%" :loading="devUserLoading">
            <el-option v-for="u in devUserOptions" :key="u.userId"
              :label="u.nickName ? (u.nickName + '（' + u.userName + '）') : u.userName"
              :value="u.userId" :disabled="u.userId === reassignForm.oldDevUserId && !reassignMixed" />
          </el-select>
          <div class="tip-text">
            已提交/已完成的过程保留在原人员名下。<br>
          </div>
        </el-form-item>
        <div v-if="!devUserLoading && !devUserOptions.length" class="tip-text" style="padding-left:110px">
          该组暂无可派发的开发人员（需先为用户分配成员角色）
        </div>
        <el-form-item label="更换说明">
          <el-input v-model="reassignForm.remark" type="textarea" :autosize="{ minRows: 8, maxRows: 16 }"
            maxlength="1000" show-word-limit placeholder="可选。会记入时间线" />
        </el-form-item>
      </el-form>
      <div slot="footer">
        <el-button type="primary" :loading="reassignSubmitting" @click="submitReassign">确定</el-button>
        <el-button @click="reassignVisible = false">取消</el-button>
      </div>
    </el-dialog>

    <!-- 报告汇总弹窗 -->
    <el-dialog custom-class="app-dialog" title="报告汇总" :visible.sync="reportVisible" append-to-body
      :close-on-click-modal="false" :destroy-on-close="true"
      @open="onDialogOpen('汇总弹窗')" @opened="onDialogOpened('汇总弹窗')"
      @close="onDialogClose('汇总弹窗')" @closed="onDialogClosed('汇总弹窗')">
      <div v-loading="reportLoading" class="report-body">
        <div class="report-head">
          <span class="check-file-name">{{ report.fileName || '--' }}</span>
          <el-tag size="mini" effect="plain" style="margin-left:8px">{{ report.reqCode || '---' }}</el-tag>
          <span class="tip-text" style="margin-left:10px">
            共 {{ report.processCount }} 个过程 / {{ report.attachCount }} 个附件
          </span>
        </div>

        <div v-for="line in report.lines" :key="line.assignId" class="report-line">
          <div class="section-title">
            <el-tag size="mini" effect="plain">{{ lineLabel(line.lineType) }}</el-tag>
            <span style="margin-left:8px">{{ line.devUserNickName || line.devUserName || '--' }}</span>
            <el-tag v-if="line.assignLevel === 'rework'" size="mini" type="danger" effect="plain"
              style="margin-left:6px">返工</el-tag>
            <el-tag v-if="line.done" size="mini" type="success" effect="plain"
              style="margin-left:6px">已完成</el-tag>
          </div>
          <el-table :data="line.processes" size="mini" border>
            <!-- 系统组不显示「过程 / 状态」两列，仅工业化组保留 -->
            <el-table-column v-if="isIndustrialDispatcher" label="过程" min-width="180">
              <template slot-scope="scope">{{ scope.row.seqNo }}. {{ scope.row.processName }}</template>
            </el-table-column>
            <el-table-column v-if="isIndustrialDispatcher" label="状态" width="80" align="center">
              <template slot-scope="scope">
                <el-tag :type="processStatusType(scope.row.status, scope.row)" size="mini">{{ processStatusLabel(scope.row.status, scope.row) }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column v-if="isIndustrialDispatcher" label="包名" min-width="140" show-overflow-tooltip>
              <template slot-scope="scope">{{ scope.row.packageName || '--' }}</template>
            </el-table-column>
            <el-table-column label="附件" min-width="190" show-overflow-tooltip>
              <template slot-scope="scope">
                <el-link v-if="scope.row.hasAttach" type="primary"
                  @click="handleDownloadAttach(scope.row)">{{ scope.row.attachName || '下载' }}</el-link>
                <span v-else class="none-text">
                  {{ scope.row.needAttach === '1' ? '（该过程要求附件，尚未上传）' : '--' }}
                </span>
              </template>
            </el-table-column>
            <el-table-column label="说明 / 意见" min-width="420" class-name="cell-remark">
              <template slot-scope="scope">
                {{ scope.row.verifyRemark || scope.row.devRemark || '--' }}
              </template>
            </el-table-column>
          </el-table>
        </div>
        <div v-if="!reportLoading && !report.lines.length" class="empty-tip">
          该需求还没有任何派发记录
        </div>
      </div>
      <div slot="footer">
        <el-button type="primary" :loading="reportDownloading" :disabled="!report.attachCount"
          @click="handleDownloadReport">
          打包下载全部附件（{{ report.attachCount }}）
        </el-button>
        <el-button @click="reportVisible = false">关闭</el-button>
      </div>
    </el-dialog>

    <!-- 临时派单 -->
    <el-dialog custom-class="app-dialog" :title="reworkForm.processLevel ? '逐工序返工' : '临时派单（返工）'"
      :visible.sync="reworkVisible" append-to-body
      :close-on-click-modal="false" :destroy-on-close="true"
      @open="onDialogOpen('返工弹窗')" @opened="onDialogOpened('返工弹窗')"
      @close="onDialogClose('返工弹窗')" @closed="onDialogClosed('返工弹窗')">
      <el-form label-width="120px">
        <el-form-item label="任务名称">
          <span class="check-file-name">{{ reworkForm.fileName || '--' }}</span>
        </el-form-item>
        <el-form-item label="支线">
          <el-tag size="mini" effect="plain">{{ lineLabel(reworkForm.lineType) }}</el-tag>
        </el-form-item>
        <el-form-item label="当前开发人员">
          <span class="check-file-name">{{ reworkForm.oldDevName || '--' }}</span>
        </el-form-item>
        <el-form-item label="返工点">
          <el-select v-model="reworkForm.fromProcessId"
            :placeholder="reworkForm.processLevel ? '从哪道已完成工序开始重做' : '从哪个过程开始重做'"
            style="width: 100%">
            <el-option v-for="p in reworkForm.processes" :key="p.processId"
              :label="p.seqNo + '. ' + p.processName" :value="p.processId" />
          </el-select>
          <div v-if="reworkForm.processLevel && !reworkForm.processes.length"
            style="font-size:12px;color:#909399;margin-top:4px">
            该任务还没有已完成的工序，无返工点。
          </div>
        </el-form-item>
        <el-form-item label="返工后派给">
          <el-select v-model="reworkForm.newDevUserId" filterable placeholder="选择开发人员"
            style="width: 100%" :loading="devUserLoading">
            <el-option v-for="u in devUserOptions" :key="u.userId"
              :label="u.nickName ? (u.nickName + '（' + u.userName + '）') : u.userName"
              :value="u.userId" />
          </el-select>
        </el-form-item>
        <el-form-item label="返工说明">
          <el-input v-model="reworkForm.remark" type="textarea" :autosize="{ minRows: 8, maxRows: 16 }"
            maxlength="1000" show-word-limit placeholder="可选。会记入时间线" />
        </el-form-item>
      </el-form>
      <div slot="footer">
        <el-button type="primary" :loading="reworkSubmitting" @click="submitRework">确定</el-button>
        <el-button @click="reworkVisible = false">取消</el-button>
      </div>
    </el-dialog>


  </div>
</template>

<script>
import { listMyTasks, completeProcess, myDispatcherTasks, verifyProcess, reassignReqStaff,
  reworkReqLine, reworkReqTask, reworkReqProcess,
  getReqReport, downloadReqReportBlob, downloadProcessAttachBlob, terminateLine } from '@/api/fileversion/mytask'
import { listDevUsers, listReqProcess } from '@/api/fileversion/reqcenter'
// 待结单页：与「开发任务」页共用同一套任务查询
// 逐工序派人：待派发清单 + 按工序派人 + 工序定义
import { listDevTask, pendingDispatch, pendingUpperVerify, searchFiles, myDevTasks, reassignProcess, downloadTaskAttachZip } from '@/api/fileversion/devtask'
// 数据组「提交完成」里下载需求表
import { downloadFile } from '@/api/fileversion/file'
import { checkPermi, checkRole } from '@/utils/permission'
import {
  taskLineLabel as lineLabel,
  TASK_CATEGORIES,
  taskStatusLabel,
  taskStatusType,
  processStatusLabel,
  processStatusType,
  categoryLabel as dictCategoryLabel
} from '@/utils/fileversion/dict'
import { devLabel } from '@/utils/fileversion/format'
import { sortRows } from '@/utils/fileversion/tableSort'

import adminVirtualScroll from './mixins/adminVirtualScroll'
import tempComboPick from './mixins/tempComboPick'
import ClosingPanel from './components/ClosingPanel'
import ProcessListPanel from './components/ProcessListPanel'
import ReworkPanel from './components/ReworkPanel'
import PendingAssignPanel from './components/PendingAssignPanel'
import VerifyPanel from './components/VerifyPanel'

/* 任务视图筛选栏的下拉选项：值必须与库里已有数据对得上 */
const CATEGORY_OPTIONS = TASK_CATEGORIES.map(c => ({ value: c.value, label: c.label }))

export default {
  name: 'MyTask',
  mixins: [adminVirtualScroll, tempComboPick],
  components: { ClosingPanel, ProcessListPanel, ReworkPanel, PendingAssignPanel, VerifyPanel },
  data() {
    return {
      loading: false,
      list: [],
      // 单层标签的当前项：过程状态（'0'/'1'/'2'/'all'）或功能页（'verify'/'pendingAssign'/'devAssign'）
      activeTab: '0',
      // 每个 Tab 各持一份搜索关键词；key = activeTab。
      queryMap: {},
      // T27：派发待办（一级验收的过程）
      verifyLoading: false,
      // 派发待办：待派人 / 待分派
      dispatcherLoading: false,
      // 待结单页
      closingLoading: false,
      closingList: [],
      // 待派发：已派到本组、还没建过任务的需求
      dispatchLoading: false,
      dispatchList: [],
      // 我管的叶子组（后端 dispatcher/tasks 给的）—— 待派发要按组查
      myGroups: [],
      // S3.5 第 4 项：临时派单（主动挑一个需求来派）
      tempDispatchVisible: false,
      tempLoading: false,
      tempFiles: [],
      // 临时派单多选：选中行（同一项目）
      tempSelected: [],
      tempKeyword: '',
      tempGroup: '',
      // 工业化组临时派单：按组合整单派
      // S3.5 二级验收：工序已全验完、等组长关闭的任务
      upperVerifyTasks: [],
      upperVerifyLoading: false,
      pendingAssign: [],
      // 待分派类型筛选：'' 全部 / 'file' 只看需求表 / 'combo' 只看组合
      pendingAssignType: '',
      pendingSubAssign: [],
      // 已派人、还能换人的线
      reassignable: [],
      // 更换人员弹窗
      reassignVisible: false,
      reassignSubmitting: false,
      reassignForm: {
        assignId: null,
        // 任务级换人（系统线）才有值：带上它整批生效
        taskId: null,
        processId: null,
        fileName: '',
        lineType: '',
        groupCode: '',
        oldDevUserId: null,
        oldDevName: '',
        // 该工序编码下未开始工序涉及的开发人员数；>1 为混合
        oldDevCount: 1,
        newDevUserId: null,
        remark: ''
      },
      // 可返工的任务（临时派单），按组分成两张表
      reworkableSystem: [],
      reworkableIndustrial: [],
      // 报告汇总弹窗
      reportVisible: false,
      reportLoading: false,
      reportDownloading: false,
      report: {
        fileId: null,
        fileName: '',
        reqCode: '',
        processCount: 0,
        attachCount: 0,
        lines: []
      },
      // 返工弹窗
      reworkVisible: false,
      reworkSubmitting: false,
      reworkForm: {
        // 任务级返工用 taskId，线级返工用 assignId
        taskId: null,
        assignId: null,
        fileId: null,
        fileName: '',
        lineType: '',
        groupCode: '',
        oldDevUserId: null,
        oldDevName: '',
        processes: [],
        fromProcessId: null,
        newDevUserId: null,
        remark: ''
      },
      // 开发人员下拉（更换人员 / 返工弹窗共用）
      devUserLoading: false,
      devUserOptions: [],
      // 开发人员下拉的请求序号：快速切组时只认最后一次回来的结果
      devUserSeq: 0,
      // 完成弹窗
      completeVisible: false,
      submitting: false,
      attachFileList: [],
      completeForm: { processId: null, fileId: null, fileName: '', processCode: '', processName: '', needAttach: '0', lineType: '', remark: '', packageName: '' },
      // 数据组下载需求表时的按钮 loading
      reqDownloading: false
    }
  },
  computed: {
    /* 筛选栏的下拉选项（常量在模块作用域，模板需要经由 computed 访问） */
    CATEGORY_OPTIONS() { return CATEGORY_OPTIONS },
    /** 开发人员（有 develop 的公共权限）—— 决定四个过程标签是否出现 */
    canDevFinish() {
      return checkPermi(['system:file:dev:process'])
    },
    canDataTodo() {
      return checkPermi(['system:file:data:list'])
    },
    canDataDone() {
      return checkPermi(['system:file:data:list'])
    },
    /** 是否数据组的工序版页签 —— 决定表格里藏掉「任务编号/线路/过程」三列 */
    /**
     * 数据组的「提交完成」弹窗：不要附件与开发说明，改为提供「下载需求表」。
     */
    isDataComplete() {
      return this.completeForm.lineType === 'data'
    },
    /** 组工业化包工序：提交时必须填包名 */
    isPackageComplete() {
      return this.completeForm.processCode === 'ind_package'
    },
    isDataTab() {
      return this.activeTab === 'dataTodo' || this.activeTab === 'dataDone'
    },
    /**
     * 派发人员：验收工序与关闭任务。
     * 验收挂 dev:verify，关闭任务挂 assign:staff。
     */
    canVerify() {
      return checkPermi(['system:file:dev:verify']) || checkPermi(['system:file:assign:staff'])
    },
    /** 是否管理员 */
    isAdmin() {
      return (this.$store.getters.roles || []).indexOf('admin') >= 0
    },
    /**
     * 是否系统组 / 工业化组的派发人员。
     * <p>
     * 用角色同步判断：myGroups 要等 dispatcher/tasks 接口返回才有值，
     * 拿它决定页签显隐会让页签比别人晚出现。
     */
    isLineDispatcher() {
      return checkRole(['system_leader', 'industrial_leader'])
    },
    /** 是否系统组分派人员（管理员按全角色处理） */
    isSystemDispatcher() {
      return checkRole(['system_leader'])
    },
    /**
     * 当前登录人是否工业化组派发人员：决定「汇总」弹窗是否显示「过程 / 状态」两列。
     * <p>
     * 用角色同步判断：myGroups 要等接口返回，拿它会让这两列晚一拍出现。
     */
    isIndustrialDispatcher() {
      return checkRole(['industrial_leader'])
    },
    /** 任务与工序 · 系统组表：仅系统组分派人员可见 */
    showSystemTaskTable() {
      return this.isSystemDispatcher
    },
    /** 任务与工序 · 工业化组表：仅工业化组分派人员可见 */
    showIndustrialTaskTable() {
      return this.isIndustrialDispatcher
    },
    /**
     * 任务视图的可见组范围。
     * 管理员为空数组（看全部）；派发人员取本组里的系统组 / 工业化组。
     * 数据组是自助式、无派发闭环，故不列入。
     */
    taskScopeGroups() {
      if (this.isAdmin) {
        return []
      }
      const allow = ['system', 'industrial']
      return (this.myGroups || [])
        .map(g => g.groupCode)
        .filter(c => c && allow.indexOf(c) >= 0)
    },
    /** 各组派发人员：派人 */
    canAssignStaff() {
      return checkPermi(['system:file:assign:staff'])
    },
    /** 能否看「待结单」：开发任务台账的查看权限 */
    canDevTask() {
      return checkPermi(['system:file:task:list'])
    },
    /** 平铺后的全部标签：按权限动态组装，不同角色看到的页签不重合 */
    /** 当前 Tab 的搜索关键词：每 Tab 一份；模板 v-model 它，故须有 setter */
    curKeyword: {
      get() {
        return this.queryMap[this.activeTab] || ''
      },
      set(v) {
        this.$set(this.queryMap, this.activeTab, v)
      }
    },
    /**
     * 过程类表格的行：按需求名称过滤后，对「待完成」页签再按期望完成时间升序排；
     * 未设期望时间的排在最后。
     */
    processRows() {
      const rows = (this.flt(this.list) || []).slice()
      if (String(this.activeTab) !== '0') {
        return rows
      }
      rows.sort((a, b) => {
        const ta = this.expectTime(a)
        const tb = this.expectTime(b)
        if (ta === tb) {
          return 0
        }
        if (ta === null) {
          return 1
        }
        if (tb === null) {
          return -1
        }
        return ta - tb
      })
      return rows
    },
    allTabs() {
      const tabs = []
      if (this.canDevFinish) {
        tabs.push({ name: '0', label: '待完成' })
        tabs.push({ name: '1', label: '待验收' })
        tabs.push({ name: '2', label: '已完成' })
        tabs.push({ name: 'all', label: '全部' })
      }
      // S10：数据组走**工序版**（他们只有工序、没有任务），单独两个页签。
      // 与上面四个不共存：权限脚本会把 dev:finish 从数据组收回，所以他们只看到这两个。
      // 管理员不显示：管理员持有 *:*:* 通配，checkPermi 恒真，否则会多出这两个页签。
      if (!this.isAdmin && this.canDataTodo) {
        tabs.push({ name: 'dataTodo', label: '待完成' })
      }
      if (!this.isAdmin && this.canDataDone) {
        tabs.push({ name: 'dataDone', label: '已完成' })
      }
      if (this.canVerify) {
        tabs.push({ name: 'verify', label: '待我验收' })
      }
      if (this.canAssignStaff) {
        tabs.push({ name: 'pendingAssign', label: '待分派' })
      }
      // 「待结单」页签暂时隐藏：代码保留，放开下面三行即可恢复
      // if (this.canDevTask) {
      //   tabs.push({ name: 'closing', label: '待结单' })
      // }
      // 临时派单：下放给各组派发人员
      if (this.canAssignStaff) {
        tabs.push({ name: 'rework', label: '临时派单' })
      }
      // 任务视图：页签名固定，不随角色变；显隐只看角色，不等 myGroups
      if (this.isAdmin || this.isLineDispatcher) {
        tabs.push({ name: 'adminAll', label: '本组任务' })
      }
      return tabs
    },
    /** 当前标签是不是「过程清单」那四个之一 */
    isProcessTab() {
      return ['0', '1', '2', 'all', 'dataTodo', 'dataDone'].indexOf(this.activeTab) >= 0
    },
    /** 换人弹窗面对的是系统线（整批）还是工业化线（单道） */
    isSystemReassign() {
      return (this.reassignForm.groupCode || '') === 'system'
    },
    /** 该任务该工序编码下是否分属多个开发人员 */
    reassignMixed() {
      return (this.reassignForm.oldDevCount || 1) > 1
    },
    /** 临时派单要派的组：只有一个时直接用 myGroups[0] */
    tempGroupCode() {
      return this.tempGroup || (this.myGroups[0] && this.myGroups[0].groupCode) || ''
    },
    /** 只有系统组支持一次派多张表（一任务覆盖多表），其余线一表一派 */
    tempMultiSelect() {
      return this.tempGroupCode === 'system'
    },
    /** 先点的那张决定项目：跨项目的行置灰 */
    tempSelectedProjectId() {
      const first = this.tempSelected[0]
      return first ? (first.projectId || '') : ''
    },
    tempSelectedProjectName() {
      const first = this.tempSelected[0]
      return first ? (first.projectName || '') : ''
    }
  },
  watch: {
    /**
     * 监听 tempGroupCode 而不是 tempGroup：
     * myGroups 异步到达时 tempGroup 可能仍是空串，
     * 但 tempGroupCode 会回退到 myGroups[0]，查询口径已经变了，必须重查。
     */
    tempGroupCode() {
      // 切组后组合列表跟着换：工业化组要拉，其他组清空
      this.tempCombo = null
      this.tempCombos = []
      // 组合仅工业化组有意义，离开该组就关闭开关
      if (!this.canTempPickCombo) {
        this.showTempCombos = false
      }
      if (this.tempDispatchVisible) {
        this.loadTempCombos()
        // 本组在进行中的表会因组而变，不能沿用上一个组的结果
        this.searchTempFiles()
      }
    },
    /** 打开开关时若组合尚未拉过，补一次；关闭时撤销已选组合 */
    showTempCombos(on) {
      if (!on) {
        this.tempCombo = null
        return
      }
      if (this.canTempPickCombo && !this.tempCombos.length) {
        this.loadTempCombos()
      }
    }
  },
  created() {
    /*
     * 页签恢复：优先用 URL 里的 tab（刷新页面、从首页卡片进来都走这里），
     * 该页签不存在（无权限 / 已下线）时落回第一个可用页签。
     * 不能默认 '0' —— 纯派发人员没有过程标签。
     */
    const tabs = this.allTabs
    const want = String((this.$route && this.$route.query && this.$route.query.tab) || '')
    this.activeTab = (want && tabs.some(t => t.name === want))
      ? want
      : (tabs.length ? tabs[0].name : '0')
    // ── 调试日志 ─────────────────────────────────────
    // 用途：排查「我的任务」页派发相关的问题（待派人 / 派人弹窗）。
    // 排查结束后可整块删除；正文检索 "[MyTask" 即可定位全部日志。
    this.getList()
    // 派发待办只有派发人员需要，普通开发人员调用会 403
    if (this.canVerify || this.canAssignStaff) {
      this.getDispatcherTasks()
    }
    // 首屏就落在需要单独接口的页签上时补齐数据
    if (this.activeTab === 'closing') {
      this.getClosingTasks()
    } else if (this.activeTab === 'adminAll') {
      // 刷新后直接落在任务视图：开发人员下拉也要一并加载
      this.loadAdminDevOptions()
      this.getAdminAll()
    }
    // 待派发不在这里查：它依赖 myGroups，改由 getDispatcherTasks 的回调在拿到组后再触发
  },
  mounted() {
    // 把页签写回 URL；若 URL 已有同值则不产生导航
    this.syncTabToUrl()
    // 全局点击探针（捕获阶段），用于排查点击落点与遮罩层
    this.logClickHandler = (e) => {
      const t = e.target
      const cls = t && typeof t.className === 'string' ? t.className : ''
      const text = ((t && (t.innerText || t.textContent)) || '').replace(/\s+/g, ' ').trim().slice(0, 24)
    }
    document.addEventListener('click', this.logClickHandler, true)
    this.dumpOverlay('mounted')
    // 窗口尺寸变化会影响虚拟滚动的可视区高度
    window.addEventListener('resize', this.onWindowResize)
  },
  beforeDestroy() {
    if (this.logClickHandler) {
      document.removeEventListener('click', this.logClickHandler, true)
    }
    window.removeEventListener('resize', this.onWindowResize)
  },
  methods: {
    /** 窗口尺寸变化：两张任务表各自重算可视区高度 */
    onWindowResize() {
      this.adminGroups().forEach(g => this.updateAdminViewport(g))
    },
    /** 数据组工序表排序：作用在源数组上，并回到首批 15 条与滚动顶部 */
    onDataProcSort({ prop, order }) {
      sortRows(this.adminDataProcesses, prop, order)
      this.dataProcLimit = 15
      const wrap = this.$refs.dataProcTable && this.$refs.dataProcTable.bodyWrapper
      if (wrap) {
        wrap.scrollTop = 0
      }
    },
    // 以下四个是方法，必须放在 methods 里（模板按函数调用它们）
    /** 分类码 → 中文（长文案） */
    categoryLabel: dictCategoryLabel,
    /** 任务状态码 → 中文 */
    taskStatusLabel,
    /** 开发人员的展示文本：昵称（账号） */
    devLabel,
    /** 任务状态的标签配色 */
    taskStatusType,
    /** 支线码 → 中文 */
    lineLabel,
    /** 工序状态码 → 中文 */
    processStatusLabel,
    /** 工序状态的标签配色 */
    processStatusType,
    /** 期望完成时间的时间戳；没设或解析不出时返回 null */
    expectTime(row) {
      if (!row || !row.expectFinishTime) {
        return null
      }
      const t = new Date(String(row.expectFinishTime).replace(/-/g, '/').replace('T', ' '))
      return isNaN(t.getTime()) ? null : t.getTime()
    },
    /** 按当前 Tab 的关键词过滤行；只在当前 Tab 的数据内生效 */
    flt(rows) {
      const k = (this.curKeyword || '').trim().toLowerCase()
      if (!k || !rows) {
        return rows || []
      }
      return rows.filter(r => {
        const name = r.fileName || r.projectName || ''
        return String(name).toLowerCase().indexOf(k) >= 0
      })
    },
    /** 查询「我的任务」—— 只在过程标签下有意义 */
    getList() {
      if (!this.isProcessTab) {
        return
      }
      this.loading = true

      // 数据组两个页签走工序版接口（他们只有工序、没有任务），
      // MyTaskVo 本身即工序粒度，补齐 fileName 与几个任务字段的空位即可
      if (this.activeTab === 'dataTodo' || this.activeTab === 'dataDone') {
        const st = this.activeTab === 'dataDone' ? '2' : '0'
        listMyTasks(st).then(res => {
          this.list = (res.data || []).map(p => Object.assign({}, p, {
            taskId: null,
            taskNo: null,
            taskStatus: null,
            fileName: p.fileName || p.projectName,
            lineType: p.lineType || 'data'
          }))
        }).catch(err => {
          this.list = []
        }).finally(() => {
          this.loading = false
        })
        return
      }

      myDevTasks(this.activeTab).then(res => {
        /*
         * 后端返回的是任务（各带工序清单），这里展开成工序行。
         *
         * 一次派发会为每张表各建一道同编码工序，开发侧应只看到一个条目，
         * 所以再按「任务 + 支线 + 工序编码」聚合：代表行取最需关注的
         * 那道（待验收 > 待完成 > 已完成 > 作废），它的 processId 供提交用
         * （后端按批次整批处理）。
         *
         * 先按过程自身状态筛一道：后端 SQL 是任务级命中，
         * 只取当前池子该要的过程，避免同任务其余过程混入。
         */
        const st = String(this.activeTab)
        const filterByProcessStatus = st === '0' || st === '1' || st === '2'
        const RANK = { '1': 3, '0': 2, '2': 1, '9': 0 }
        const tasks = res.data || []
        const rows = []
        const slotOf = {}
        tasks.forEach(t => {
          (t.processes || []).forEach(p => {
            if (filterByProcessStatus && String(p.status) !== st) {
              return
            }
            const line = p.lineType || t.lineType
            const row = Object.assign({}, p, {
              taskId: t.taskId,
              taskNo: t.taskNo,
              taskStatus: t.taskStatus,
              fileName: t.projectName,
              lineType: line,
              // 期望完成时间挂在任务上，过程行没有这个字段，展开时一并带下来
              expectFinishTime: t.expectFinishTime
            })
            const key = t.taskId + '|' + line + '|' + p.processCode
            const at = slotOf[key]
            if (at === undefined) {
              slotOf[key] = rows.length
              rows.push(row)
            } else if ((RANK[String(p.status)] || 0) > (RANK[String(rows[at].status)] || 0)) {
              rows[at] = row
            }
          })
        })
        this.list = rows
      }).catch((err) => {
        this.list = []
      }).finally(() => {
        this.loading = false
      })
    },
    /**
     * 切换标签：立即刷新本页签的数据。
     * <p>
     * 每个页签只打自己那个接口（派发侧三个页签共用 dispatcher/tasks，
     * 它会连带拉待我验收），既不重复请求也不留旧数据。
     * 同时把页签名写回 URL，刷新页面后能恢复当前页签。
     */
    handleTabChange(tab) {
      this.dumpOverlay('tab-change')
      this.syncTabToUrl()
      this.refreshCurrentTab()
    },
    /** 按当前页签刷新对应数据源 */
    refreshCurrentTab() {
      const name = String(this.activeTab || '')
      // 过程清单：待完成 / 待验收 / 已完成 / 全部 / 数据组两页
      if (this.isProcessTab) {
        this.getList()
        return
      }
      /*
       * 派发侧三个页签共用同一个接口：myDispatcherTasks 返回待派人 / 可换人 /
       * 可返工 / 我的组，内部还会抽一次待我验收。
       * 「待分派」额外需要按组查，getDispatcherTasks 拿到 myGroups 后会自行触发。
       */
      if (name === 'verify' || name === 'pendingAssign' || name === 'rework') {
        this.getDispatcherTasks()
        return
      }
      if (name === 'closing') {
        this.getClosingTasks()
        return
      }
      if (name === 'adminAll') {
        // 开发人员下拉随页签进页加载，避免每次筛选都重拉
        if (!this.adminDevOptions.length) {
          this.loadAdminDevOptions()
        }
        this.getAdminAll()
        return
      }
      // 兜底：未知页签仍拉一遍过程清单（无权限时 getList 内部自行返回）
      this.getList()
    },
    /**
     * 把当前页签写回 URL 的 {@code ?tab=}，供刷新页面后恢复。
     * <p>
     * 用 replace 不产生 history 记录；落在第一个（默认）页签时清掉参数，
     * 保持 URL 干净。
     */
    syncTabToUrl() {
      const tabs = this.allTabs || []
      const name = String(this.activeTab || '')
      const isDefault = !tabs.length || String(tabs[0].name) === name
      const cur = String((this.$route && this.$route.query && this.$route.query.tab) || '')
      if (isDefault ? !cur : cur === name) {
        return
      }
      const query = Object.assign({}, this.$route.query)
      if (isDefault) {
        delete query.tab
      } else {
        query.tab = name
      }
      this.$router.replace({ path: this.$route.path, query: query }).catch(() => {})
    },
    /** 打开临时派单选需求弹窗 */
    handleOpenTempDispatch() {
      this.tempKeyword = ''
      this.tempFiles = []
      this.tempSelected = []
      this.tempCombo = null
      this.tempCombos = []
      // 组合检索默认关闭：主体是需求表，组合是批量快捷方式
      this.showTempCombos = false
      this.tempGroup = (this.myGroups[0] && this.myGroups[0].groupCode) || ''
      this.tempDispatchVisible = true
      this.searchTempFiles()
      this.loadTempCombos()
    },
    /** 搜可派发的需求（已归档）；同项目的行排在一起，便于成组勾选 */
    searchTempFiles() {
      // 派发必须落在具体组上：「本组是否在做」按组判，
      // 不传组则 SQL 不过滤组，其他组的未结单任务会把本组可派的表误置灰。
      const groupCode = this.tempGroupCode
      if (!groupCode) {
        // 组未就绪（myGroups 未到或用户不在任何组）：不猜，给空列表
        this.tempFiles = []
        this.tempSelected = []
        this.tempLoading = false
        return
      }
      this.tempLoading = true
      this.tempSelected = []
      searchFiles(this.tempKeyword, groupCode).then(res => {
        const rows = res.data || []
        // 按项目稳定排序：同项目的表相邻，视觉上就是一组
        rows.sort((a, b) => String(a.projectId || a.fileId)
          .localeCompare(String(b.projectId || b.fileId)))
        this.tempFiles = rows
        this.tempLoading = false
      }).catch((err) => {
        this.tempFiles = []
        this.tempLoading = false
      })
    },
    /** 能不能勾：已在进行中的不能；组合成员表不能；系统组还要求同项目 */
    tempSelectable(row) {
      // 组合行单独处理（点行即选，不走多选）
      if (row && row.rowType === 'combo') {
        return false
      }
      if (row && row.inProgress === '1') {
        return false
      }
      if (!this.tempMultiSelect) {
        return true
      }
      const pid = this.tempSelectedProjectId
      return !pid || (row.projectId || '') === pid
    },
    /** 点组合行：选中该组合（与表勾选互斥） */
    onTempRowClick(row) {
      if (!row || row.rowType !== 'combo') {
        return
      }
      const t = this.$refs.tempTable
      if (this.tempCombo && this.tempCombo.comboId === row.comboId) {
        // 再点一次取消
        this.tempCombo = null
        if (t) {
          t.clearSelection()
        }
        return
      }
      // 组合与逐表勾选不混用
      this.tempSelected = []
      if (t) {
        t.clearSelection()
      }
      this.fetchTempCombo(row.comboId)
    },
    onTempSelectionChange(rows) {
      const list = rows || []
      // 勾表就取消组合：两者不混用，避免重复派发
      if (list.length && this.tempCombo) {
        this.tempCombo = null
      }
      // 非系统组只允许单选：保留最后点的那一行
      if (!this.tempMultiSelect && list.length > 1) {
        const last = list[list.length - 1]
        this.tempSelected = [last]
        this.$nextTick(() => {
          const t = this.$refs.tempTable
          if (!t) {
            return
          }
          t.clearSelection()
          t.toggleRowSelection(last, true)
        })
        return
      }
      this.tempSelected = list
    },
    /** 选中一张或多张后进「逐工序派人」；assignId 留空，由后端查本组的组级派发记录 */
    pickTempFiles() {
      const groupCode = this.tempGroupCode
      if (!groupCode) {
        this.$message.warning('你不在任何可派发的组里，无法临时派单')
        return
      }

      // 组合分支：整单派，成员全部带入；不依赖表格勾选
      if (this.tempCombo) {
        const members = this.tempComboMembers || []
        if (!members.length) {
          this.$message.warning('该组合没有成员表')
          return
        }
        const first = members[0]
        this.tempDispatchVisible = false
        this.handleOpenDispatch({
          fileId: first.fileId,
          assignId: null,
          fileName: first.fileName,
          reqCode: first.reqCode,
          groupCode: groupCode,
          fileIds: members.map(m => m.fileId).filter(Boolean),
          // 任务挂到组合上：防重与结单按组合，不按表
          comboId: this.tempCombo.comboId,
          temp: 1
        })
        return
      }

      const rows = this.tempSelected || []
      if (!rows.length) {
        this.$message.warning('请先勾选要派发的需求表')
        return
      }
      // 非系统组只派第一张（已置灰，正常情况下只会选中一行）
      const picked = this.tempMultiSelect ? rows : [rows[0]]
      const first = picked[0]
      const fileIds = picked.map(r => r.fileId).filter(Boolean)
      this.tempDispatchVisible = false
      this.handleOpenDispatch({
        fileId: first.fileId,
        assignId: null,
        // 多张时标题用项目名，单张时用需求名
        fileName: picked.length > 1 ? (first.projectName || first.fileName) : first.fileName,
        reqCode: picked.length > 1 ? null : first.reqCode,
        groupCode: groupCode,
        projectId: first.projectId,
        projectName: first.projectName,
        fileIds: fileIds,
        // 临时派单：逐工序页允许补写开发需求列表
        temp: 1
      })
    },
    /** 待派发清单：已派到本组、还没建过任务的需求；按我管的组逐组查再合并 */
    getPendingDispatch() {
      const groups = (this.myGroups || []).map(g => g.groupCode).filter(c => c)
      // 不在任何组且非管理员 → 不查
      if (!groups.length && !this.isAdmin) {
        this.dispatchList = []
        return
      }
      this.dispatchLoading = true
      Promise.all(groups.map(code => pendingDispatch(code).then(res => {
        return (res.data || []).map(r => {
          // 接口按组查，行里可能没带 groupCode，用查询的组补上
          r.groupCode = r.groupCode || code
          return r
        })
      }).catch(err => {
        return []
      }))).then(lists => {
        this.dispatchList = [].concat.apply([], lists)
        this.dispatchLoading = false
      })
    },
    /**
     * 工业化组：还没选单就直接进派发页，页面呈现「选单 / 建单」态。
     */
    handleCreateIndOrder() {
      this.$router.push({ path: '/aux/processdispatch', query: { groupCode: 'industrial' } })
    },
    /**
     * 工业化组：选了单再进派发页，按单的版本定位派发记录。
     */
    handleDispatchByOrder(order) {
      if (!order || !order.paramId) {
        return
      }
      // 只放非空值：vue-router 会把 null 变成字符串 "null"
      const q = { groupCode: 'industrial', paramId: order.paramId }
      if (order.fileId) q.fileId = order.fileId
      if (order.versionId) q.versionId = order.versionId
      // 组合单没有单一需求表，按 comboId 定位
      if (order.comboId) q.comboId = order.comboId
      // 组级派发记录：工作台据此直接定位在跑的这条线
      if (order.assignId) q.assignId = order.assignId
      const name = order.fileName || order.reqFileName || order.comboLabel
      if (name) q.fileName = name
      this.$router.push({ path: '/aux/processdispatch', query: q })
    },
    /**
     * 打开「逐工序派发」独立页面（路由跳转），参数走 query。
     * 只放非空值：vue-router 会把 null 变成字符串 "null"，
     * 而「无需求表建任务」那条路 fileId 就是空的，必须让它真的缺席。
     */
    handleOpenDispatch(row) {
      const q = { groupCode: row.groupCode || 'system' }
      // NOFILE: 是无表任务的占位 ID，不能当真实需求表传下去
      if (row.fileId && row.fileId.indexOf('NOFILE:') !== 0) q.fileId = row.fileId
      if (row.assignId) q.assignId = row.assignId
      // 无需求表补派：带上目标任务，后端据此往已有任务追加工序
      if (row.taskId) q.taskId = row.taskId
      if (row.fileName) q.fileName = row.fileName
      if (row.reqCode) q.reqCode = row.reqCode
      // 合并行代表一个已存在的项目：把项目带下去，派发页据此预填「已选中项目」
      if (row.projectId) q.projectId = row.projectId
      if (row.projectName) q.projectName = row.projectName
      // 临时派单标记：只对系统线有意义（补写需求列表）
      if (row.temp) q.temp = 1
      // 组合行：任务挂到组合上，防重与结单按组合，不按表
      if (row.comboId) q.comboId = row.comboId
      // 组合已有未结单任务：继续派发不要求建单，直接进工作台
      if (row.comboHasTask) q.comboHasTask = 1
      // 多表派发：fileIds 为逗号分隔字符串（组合行为全部成员）。单表时不传
      if (row.fileIds) {
        const ids = String(row.fileIds).split(',').filter(Boolean)
        if (ids.length > 1) q.fileIds = ids.join(',')
      }
      this.$router.push({ path: '/aux/processdispatch', query: q })
    },
    /**
     * 终止本线：派发人员判定这条线不需要再做了。
     * <p>
     * 两种情形共用一个按钮，由后端按有无工序自动分流：
     *   尚未派人→ 撤回本次派发，需求可能退回已归档；
     *   已派人→ 后续未派出的工序标为「不适用」，任务随即结单。
     */
    handleTerminateLine(row) {
      if (!row || !row.assignId) {
        return
      }
      this.$prompt(
        '终止后本组不再继续这条线',
        '终止本线',
        {
          confirmButtonText: '确认终止',
          cancelButtonText: '取消',
          inputPlaceholder: '终止原因（可选）',
          inputType: 'textarea',
          inputValidator: () => true,
          type: 'warning'
        }
      ).then(({ value }) => {
        return terminateLine(row.assignId, row.lineType || null, (value || '').trim() || null)
      }).then(res => {
        this.$modal.msgSuccess((res && res.msg) || '已终止')
        this.getPendingDispatch()
        this.getDispatcherTasks()
      }).catch(err => {
        // 点「取消」时 err 是 'cancel'；服务端错误已由响应拦截器提示
        if (err === 'cancel' || err === 'close') {
          return
        }
      })
    },
    /**
     * 终止未结束的工业化单：终止它在本组的组级派发线，
     * 派发线关闭后该单不再出现在待分派。
     */
    handleTerminateOrder(order) {
      if (!order || !order.assignId) {
        this.$message.warning('该工业化单没有可终止的派发记录')
        return
      }
      this.$prompt(
        '终止后本组不再继续这张工业化单',
        '终止工业化单',
        {
          confirmButtonText: '确认终止',
          cancelButtonText: '取消',
          inputPlaceholder: '终止原因（可选）',
          inputType: 'textarea',
          inputValidator: () => true,
          type: 'warning'
        }
      ).then(({ value }) => {
        return terminateLine(order.assignId, null, (value || '').trim() || null)
      }).then(res => {
        this.$modal.msgSuccess((res && res.msg) || '已终止')
        this.getPendingDispatch()
        this.getDispatcherTasks()
        if (this.$refs.pendingPanel) {
          this.$refs.pendingPanel.loadUnfinished()
        }
      }).catch(err => {
        if (err === 'cancel' || err === 'close') {
          return
        }
      })
    },
    /** 无需求表建任务：fileId / assignId 留空，后端不做工序串行校验 */
    handleOpenNoReqDispatch() {
      const groups = this.myGroups || []
      if (!groups.length) {
        this.$message.warning('你不在任何可派发的组里，无法建任务')
        return
      }
      this.handleOpenDispatch({
        fileId: null,
        assignId: null,
        fileName: '（无需求表）',
        reqCode: null,
        groupCode: groups[0].groupCode
      })
    },
    /** 待二级验收的任务：任务状态 30 且名下工序全部已验收通过 */
    getUpperVerifyTasks() {
      this.upperVerifyLoading = true
      pendingUpperVerify().then(res => {
        this.upperVerifyTasks = res.data || []
        this.upperVerifyLoading = false
      }).catch((err) => {
        this.upperVerifyTasks = []
        this.upperVerifyLoading = false
      })
    },
    /**
    /**
     * 待结单清单。只取未结单的任务：进行中(20) 与 待结单(30)。
     * 排序由后端保证（期望完成时间升序、空值最后）。不分页。
     */
    getClosingTasks() {
      this.closingLoading = true
      listDevTask({ statusIn: '20,30', pageNum: 1, pageSize: 200 }).then(res => {
        // RuoYi 分页列表返回 rows+total；无分页时退化为 data
        this.closingList = res.rows || res.data || []
        this.closingLoading = false
      }).catch((err) => {
        this.closingList = []
        this.closingLoading = false
      })
    },
    /**
     * 加载派发人员待办。
     * <p>
     * 一次拿到四类：待派人、待分派、待验收过程、待验收线。
     * 不是派发人员的话四者皆空，相应页签不渲染。
     */
    getDispatcherTasks() {
      this.verifyLoading = true
      this.dispatcherLoading = true
      myDispatcherTasks().then(res => {
        const data = res.data || {}
        this.pendingAssign = data.pendingAssign || []
        this.pendingSubAssign = data.pendingSubAssign || []
        this.reassignable = data.reassignable || []
        this.reworkableSystem = data.reworkableSystem || []
        this.reworkableIndustrial = data.reworkableIndustrial || []
        // S3.5：待派发要按「我在哪些组」逐组查
        this.myGroups = data.myGroups || []
        // 二级验收：与其它待办一起刷新
        this.getUpperVerifyTasks()
        /*
         * 待分派列表必须在这里查：getPendingDispatch 按 myGroups 逐组查，
         * 而 myGroups 在上一行才有值。
         */
        if (this.activeTab === 'pendingAssign') {
          this.getPendingDispatch()
        }
      }).catch((err) => {
        this.pendingAssign = []
        this.pendingSubAssign = []
      }).finally(() => {
        this.verifyLoading = false
        this.dispatcherLoading = false
      })
    },

    /* ---------- 开发人员下拉（更换人员 / 返工弹窗共用） ---------- */

    /**
     * 按组加载开发人员（后端已按角色过滤）。
     * <p>
     * 快速切组时会有多个请求同时在飞，只认最后一次发出的那个的结果 ——
     * 否则先发的请求后返回，会把上一组的人覆盖到当前组的下拉里。
     */
    loadDevUsers(groupCode) {
      const seq = ++this.devUserSeq
      this.devUserLoading = true
      listDevUsers(groupCode).then(res => {
        if (seq !== this.devUserSeq) {
          return
        }
        const raw = res.data || []
        // 后端若返回含 null 的列表（resultType 的列名与属性对不上时 MyBatis 会塞 null），
        // v-for 读 u.userId 会抛异常并打断整个组件渲染 —— 这里先滤掉，并留个醒目日志。
        this.devUserOptions = raw.filter(u => u && u.userId)
        if (raw.length !== this.devUserOptions.length) {
        }
        if (!this.devUserOptions.length) {
        }
      }).catch((err) => {
        if (seq !== this.devUserSeq) {
          return
        }
        this.devUserOptions = []
      }).finally(() => {
        if (seq === this.devUserSeq) {
          this.devUserLoading = false
        }
      })
    },
    /* ---------- 更换开发人员 ---------- */

    /**
     * 打开更换人员弹窗。
     * <p>
     * 组由行记录本身决定（`row.groupCode`），人员下拉复用派人弹窗那一套 ——
     * 同一时刻只会有一个弹窗开着，共用一个数据源没有问题。
     */
    handleOpenReassign(row) {
      if (!row.processId) {
        return
      }
      this.reassignForm = {
        assignId: null,
        taskId: row.taskId || null,
        processId: row.processId,
        fileName: row.fileName,
        lineType: row.lineType,
        groupCode: row.groupCode,
        oldDevUserId: row.devUserId,
        oldDevName: row.devUserNickName || row.devUserName || '',
        oldDevCount: row.devUserCount || 1,
        newDevUserId: null,
        remark: ''
      }
      this.reassignVisible = true
      this.dumpOverlay('open-reassign-dialog')
      this.devUserOptions = []
      this.loadDevUsers(row.groupCode)
    },
    /** 提交更换人员 */
    submitReassign() {
      const f = this.reassignForm
      if (!f.newDevUserId) {
        this.$message.warning('请选择新的开发人员')
        return
      }
      if (f.newDevUserId === f.oldDevUserId && !this.reassignMixed) {
        this.$message.warning('新人员与当前人员是同一个人，无需更换')
        return
      }
      // 系统线按任务整批换人，工业化线只换这一道工序
      const tip = this.isSystemReassign
        ? '确认把该任务下全部需求表的这道工序一起改派给新的人员？'
        : '确认把这道工序改派给新的人员？'
      this.$modal.confirm(tip)
        .then(() => {
          this.reassignSubmitting = true
          // 工序粒度接口：后端在任务体系下按「任务+支线+工序编码」整批处理
          return reassignProcess({ processId: f.processId, devUserId: f.newDevUserId, remark: f.remark })
        }).then((res) => {
          this.$modal.msgSuccess((res && res.msg) || '已更换')
          this.reassignVisible = false
          this.getDispatcherTasks()
        }).catch((err) => {
          // 用户点「取消」时 err 是 'cancel'，不算失败
          if (err && err !== 'cancel') {
          }
        }).finally(() => {
          this.reassignSubmitting = false
        })
    },

    /* ---------- 报告汇总 ---------- */

    /**
     * 任务表「开发人员」列的展示文本。
     * <p>
     * 优先取最新一道工序的承接人（后端 latestDev*），任务级字段作兜底 ——
     * 任务级的 develop_user_* 只在建任务时写一次，后续派新工序不更新。
     */
    latestDevText(row) {
      if (!row) return '--'
      return row.latestDevNickName || row.latestDevUserName
        || row.developUserNickName || row.developUserName || '--'
    },
    /** 任务状态码 → 中文 */
    taskStatusLabel,
    /** 开发人员的展示文本：昵称（账号） */
    devLabel,
    /** 任务状态的标签配色 */
    taskStatusType,
    /**
     * 打开报告汇总。
     * <p>
     * 入参可能是**工序行**（{@code FileDevProcess}：带 fileId + taskId），
     * 也可能是**任务行**（{@code SysDevTask}：带 sourceFileId + taskId）——
     * 汇总按钮从工序行移到任务行，两种都兼容。
     * <p>
     * 带上 taskId → 后端只汇总当前这个任务（见后端 getReqReport）。
     */
    handleOpenReport(row) {
      const fileId = row.fileId || row.sourceFileId
      if (!fileId) {
        return
      }
      this.report = {
        fileId: fileId,
        taskId: row.taskId || null,
        fileName: row.fileName || row.projectName || '',
        reqCode: row.reqCode || '',
        processCount: 0,
        attachCount: 0,
        lines: []
      }
      this.reportVisible = true
      this.dumpOverlay('open-report-dialog')
      this.reportLoading = true
      getReqReport(fileId, row.taskId).then(res => {
        this.report = res.data || this.report
      }).catch(err => {
      }).finally(() => {
        this.reportLoading = false
      })
    },
    /** 下载单个过程的附件 */
    handleDownloadAttach(row) {
      downloadProcessAttachBlob(row.processId).then(blob => {
        this.saveBlob(blob, row.attachName || 'attachment')
      }).catch(err => {
        this.$modal.msgError('附件下载失败')
      })
    },
    /** 详情弹窗与待分派列表共用：点需求表名称下载该表的当前版本 */
    handleDownloadFile(row) {
      if (!row || !row.fileId) {
        return
      }
      downloadFile(row.fileId).then(res => {
        const blob = res instanceof Blob ? res : new Blob([res])
        this.saveBlob(blob, row.fileName || (row.fileId + '.bin'))
      }).catch(() => {
        this.$modal.msgError('需求表下载失败')
      })
    },
    /**
     * 打包下载附件。有 taskId 就按任务打包，否则按整个需求。
     */
    handleDownloadReport() {
      const f = this.report
      this.reportDownloading = true
      const save = (blob) => {
        this.saveBlob(blob, (f.reqCode || '需求') + '-' + (f.fileName || f.fileId) + '.zip')
      }
      const pending = f.taskId ? downloadTaskAttachZip(f.taskId) : downloadReqReportBlob(f.fileId)
      pending.then(save).catch(err => {
        this.$modal.msgError('打包下载失败')
      }).finally(() => {
        this.reportDownloading = false
      })
    },
    /**
     * 把响应体存成文件。
     * <p>
     * 后端出错时回的是 JSON（不是 zip/附件），不要把它当文件存下来。
     */
    saveBlob(blob, fileName) {
      if (blob && blob.type && blob.type.indexOf('application/json') >= 0) {
        const reader = new FileReader()
        reader.onload = () => {
          this.$modal.msgError('下载失败：' + reader.result)
        }
        reader.readAsText(blob)
        return
      }
      const url = window.URL.createObjectURL(blob)
      const a = document.createElement('a')
      a.href = url
      a.download = fileName
      document.body.appendChild(a)
      a.click()
      document.body.removeChild(a)
      window.URL.revokeObjectURL(url)
    },

    /* ---------- 临时派单 / 返工 ---------- */

    /**
     * 打开返工弹窗。
     * <p>
     * 顺带取两样东西：这条线自己的过程清单（选返工点用）与该组可选人员。
     * 过程清单接口返回的是**整个需求**的过程（跨线），所以按 assignId 过滤一道。
     */
    handleOpenRework(row) {
      // 任务级返工用 taskId，线级返工用 assignId
      const isTask = !!row.taskId
      if (!isTask && !row.assignId) {
        return
      }
      this.reworkForm = {
        taskId: isTask ? row.taskId : null,
        assignId: isTask ? null : row.assignId,
        fileId: row.fileId,
        fileName: row.projectName || row.fileName || row.taskNo || '',
        lineType: row.lineType,
        groupCode: row.groupCode,
        // 工业化组走逐工序返工，允许在任务未结单时就回溯
        processLevel: row.groupCode === 'industrial',
        oldDevUserId: row.devUserId,
        oldDevName: row.devUserNickName || row.devUserName || '',
        processes: [],
        fromProcessId: null,
        newDevUserId: row.devUserId,
        remark: ''
      }
      this.reworkVisible = true
      this.dumpOverlay('open-rework-dialog')

      /*
       * 返工点下拉：任务级按工序编码去重（N 张表各一道，取一道即可），
       * 线级按派发记录过滤出这条线自己的过程。
       * 工业化组的逐工序返工只列已完成（'2'）的工序 —— 未开始的没得返。
       * 无需求表任务没有 fileId，拿不到工序清单，直接告知。
       */
      if (!row.fileId) {
        this.reworkForm.processes = []
        return
      }
      listReqProcess(row.fileId).then(res => {
        const all = res.data || []
        if (isTask) {
          const seen = {}
          const mine = []
          all.filter(p => p && String(p.taskId) === String(row.taskId))
            .filter(p => !this.reworkForm.processLevel
              || String(p.status) === '2'
              // 被结束本线跳过的工序也能作为返工点 —— 跳过之后又发现该做
              || (String(p.status) === '9' && /^【不适用】/.test(p.devRemark || '')))
            .sort((a, b) => (a.seqNo || 0) - (b.seqNo || 0))
            .forEach(p => {
              if (!seen[p.processCode]) {
                seen[p.processCode] = true
                // 任务级返工点的标识是工序编码，借用 processId 字段承载
                // 系统线工序没有中文名，回退用工序编码显示
                mine.push({ processId: p.processCode, processName: p.processName || p.processCode, seqNo: p.seqNo })
              }
            })
          this.reworkForm.processes = mine
          this.reworkForm.fromProcessId = mine.length ? mine[0].processId : null
        } else {
          const mine = all.filter(p => p && p.assignId === row.assignId)
            .sort((a, b) => (a.seqNo || 0) - (b.seqNo || 0))
          this.reworkForm.processes = mine
          this.reworkForm.fromProcessId = mine.length ? mine[0].processId : null
        }
      }).catch(err => {
      })

      this.devUserOptions = []
      this.loadDevUsers(row.groupCode)
    },
    /** 提交临时派单 */
    submitRework() {
      const f = this.reworkForm
      if (!f.newDevUserId) {
        this.$message.warning('请选择返工后派给谁')
        return
      }
      if (!f.fromProcessId) {
        this.$message.warning('请选择返工点（从哪个过程开始重做）')
        return
      }
      const fromP = (f.processes || []).find(p => p.processId === f.fromProcessId)
      const fromName = (fromP && fromP.processName) || (f.taskId ? '第一道工序' : '第一个过程')
      /* 三种语义分开说；提示只留一行，不报工序数、不报需求状态 */
      let tip
      if (f.processLevel) {
        tip = '从「' + fromName + '」重做？'
      } else if (f.taskId) {
        tip = '任务下全部需求表从「' + fromName + '」重做？'
      } else {
        tip = '从「' + fromName + '」重做？'
      }
      this.$modal.confirm(tip).then(() => {
        this.reworkSubmitting = true
        if (f.processLevel) {
          return reworkReqProcess(f.taskId, f.fromProcessId, f.newDevUserId, f.remark)
        }
        return f.taskId
          ? reworkReqTask(f.taskId, f.fromProcessId, f.newDevUserId, f.remark)
          : reworkReqLine(f.assignId, f.fromProcessId, f.newDevUserId, f.remark)
      }).then((res) => {
        this.$modal.msgSuccess((res && res.msg) || '已返工')
        this.reworkVisible = false
        this.getDispatcherTasks()
      }).catch((err) => {
        // 用户点「取消」时 err 是 'cancel'，不算失败
        if (err && err !== 'cancel') {
        }
      }).finally(() => {
        this.reworkSubmitting = false
      })
    },

    handleVerifyProcess(row, pass) {
      const tip = pass
        ? '确认验收通过？'
        : '确认退回？开发人员需要重新提交该过程。'
      this.$modal.confirm(tip).then(() => {
        return verifyProcess(row.processId, pass, null)
      }).then(res => {
        this.$message.success((res && res.msg) || '已处理')
        this.getDispatcherTasks()
        this.getList()
      }).catch(() => {})
    },
    /* ---------- 调试辅助 ---------- */

    /** 弹窗生命周期 —— 打开 */
    onDialogOpen(name) {
      this.dumpOverlay(name + '-open')
    },
    /** 弹窗生命周期 —— 打开动画结束 */
    onDialogOpened(name) {
      this.dumpOverlay(name + '-opened')
    },
    /** 弹窗生命周期 —— 关闭（点了取消 / × / 遮罩，或代码置 false） */
    onDialogClose(name) {
    },
    /** 弹窗生命周期 —— 关闭动画结束 */
    onDialogClosed(name) {
      this.dumpOverlay(name + '-closed')
    },
    /**
     * 打印当前页面上的遮罩层与弹窗状态。
     * <p>
     * 「点了取消没反应」最典型的成因就是有一个 `.v-modal` 遮罩层残留，
     * 把整页的点击都吃掉了 —— 那时点击探针会显示 .v-modal≥1。
     */
    dumpOverlay(where) {
      const modals = document.querySelectorAll('.v-modal')
      const wrappers = document.querySelectorAll('.el-dialog__wrapper')
      modals.forEach((m, i) => {
        const s = window.getComputedStyle(m)
      })
    },
    lineLabel,
    /** 工序状态 → 中文（9 区分不适用 / 已作废） */
    processStatusLabel,
    processStatusType,
    /** 打开完成弹窗 */
    /**
     * 跳转「任务详情」独立页面。
     * <p>
     * 之前是弹窗，但备注可能十来行，弹窗高度不够；且详情数据改为
     * 由 /taskFiles 一次返回（含工序），不再在列表页拉两份互相覆盖。
     * 页面自己取数，这里只带 taskId。
     */
    handleOpenTaskDetail(row) {
      if (!row || !row.taskId) {
        return
      }
      this.$router.push({ path: '/aux/taskdetail', query: { taskId: row.taskId } })
    },
    /** 编辑：走详情页，带 edit=1 让它自动开弹窗 */
    handleEditTask(row) {
      if (!row || !row.taskId) {
        return
      }
      this.$router.push({ path: '/aux/taskdetail', query: { taskId: row.taskId, edit: 1 } })
    },
    handleComplete(row) {
      this.completeForm = {
        processId: row.processId,
        fileId: row.fileId,
        fileName: row.fileName,
        processCode: row.processCode || '',
        processName: (row.seqNo ? row.seqNo + '. ' : '') + row.processName,
        needAttach: row.needAttach || '0',
        lineType: row.lineType || '',
        remark: '',
        packageName: ''
      }
      this.attachFileList = []
      this.completeVisible = true
      this.$nextTick(() => {
        this.$refs.attachUpload && this.$refs.attachUpload.clearFiles()
      })
    },
    /**
     * 数据组：下载该需求当前版本的文件。
     * 弹窗里得能直接拿到那张表。
     */
    downloadReqFile() {
      const f = this.completeForm
      if (!f.fileId) {
        this.$message.warning('拿不到需求 ID，无法下载')
        return
      }
      this.reqDownloading = true
      downloadFile(f.fileId).then(res => {
        const blob = res instanceof Blob ? res : new Blob([res])
        this.saveBlob(blob, f.fileName || (f.fileId + '.bin'))
      }).catch(() => {
        this.$modal.msgError('需求表下载失败')
      }).finally(() => {
        this.reqDownloading = false
      })
    },
    onAttachChange(file, fileList) {
      if (fileList.length > 1) {
        fileList.splice(0, fileList.length - 1)
      }
      this.attachFileList = fileList
    },
    onAttachRemove(file, fileList) {
      this.attachFileList = fileList
    },
    onAttachExceed() {
      this.$message.warning('只能上传一个附件')
    },
    /** 提交完成 */
    submitComplete() {
      const picked = this.attachFileList[0]
      const file = picked && picked.raw
      if (!this.isDataComplete && this.completeForm.needAttach === '1' && !file) {
        this.$message.warning('该过程需要上传附件后才能提交')
        return
      }
      if (this.isPackageComplete && !(this.completeForm.packageName || '').trim()) {
        this.$message.warning('请填写包名')
        return
      }
      // 数据组线是自助式的：点完成即结束，不经过验收
      const selfService = this.completeForm.lineType === 'data'
      this.$modal.confirm(selfService
        ? '确认完成？「数据组线」不需要验收，完成后这条线即结束。'
        : '确认提交？提交后由派发人员验收，通过才算完成。').then(() => {
        const formData = new FormData()
        formData.append('processId', this.completeForm.processId)
        if (this.completeForm.remark) {
          formData.append('remark', this.completeForm.remark)
        }
        if (this.isPackageComplete) {
          formData.append('packageName', (this.completeForm.packageName || '').trim())
        }
        if (file) {
          formData.append('file', file)
        }
        this.submitting = true
        completeProcess(formData).then(res => {
          this.$message.success((res && res.msg) || '已提交，等待验收')
          this.completeVisible = false
          this.getList()
        }).catch(() => {}).finally(() => {
          this.submitting = false
        })
      }).catch(() => {})
    }
  }
}
</script>

<style scoped>
.my-task .check-file-name {
  color: #172B4D;
  font-weight: 500;
}

/* 待派发组合行：成员逐条列出，一行读完整组 */
.my-task .combo-cell .combo-member {
  font-size: 12px;
  line-height: 18px;
  color: #606266;
  word-break: break-all;
}

.my-task .combo-member-box {
  max-height: 120px;
  overflow-y: auto;
  padding: 6px 10px;
  margin-bottom: 8px;
  background: #fafafa;
  border-radius: 4px;
}
.my-task .combo-member-line {
  font-size: 12px;
  line-height: 20px;
  color: #606266;
  word-break: break-all;
}
.my-task .combo-member-code {
  color: #909399;
  margin-left: 8px;
}

.my-task .none-text {
  color: #8993A4;
  font-size: 13px;
}

.my-task .tip-text {
  margin-top: 6px;
  color: #8993A4;
  font-size: 12px;
  line-height: 1.5;
}

.my-task .verify-section {
  margin-bottom: 18px;
  padding-bottom: 14px;
  border-bottom: 1px dashed #DCDFE6;
}

.my-task .section-title {
  margin-bottom: 8px;
  color: #172B4D;
  font-size: 14px;
  font-weight: 600;
}

/* 任务视图：搜索栏 */
.my-task .admin-search-bar {
  display: flex;
  gap: 8px;
  margin-bottom: 10px;
}

.my-task .admin-search-bar .el-input {
  max-width: 320px;
}

/* 任务视图的筛选栏：条件多，允许换行 */
.my-task .admin-filter-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-bottom: 10px;
}

/* 任务视图虚拟滚动容器：固定视口高度 + 内部滚动，只渲染可视行 */
.my-task .admin-task-scroll {
  height: calc(100vh - 320px);
  min-height: 320px;
  overflow-y: auto;
  border: 1px solid #EBEEF5;
  border-radius: 4px;
  background: #FFF;
}

.my-task .admin-head,
.my-task .admin-row {
  display: grid;
  grid-template-columns: 130px minmax(150px, 1fr) 96px 88px 96px 110px 88px 138px 64px;
}

/* 工业化组表：无项目类型 / 分类两列，以数据类型与模块型号替代支线 */
.my-task .admin-head-industrial,
.my-task .admin-row-industrial {
  display: grid;
  grid-template-columns: 130px minmax(150px, 1fr) 96px 160px 110px 88px 138px 64px;
  align-items: center;
  gap: 8px;
  padding: 0 12px;
  box-sizing: border-box;
}

.my-task .admin-head {
  position: sticky;
  top: 0;
  z-index: 2;
  height: 40px;
  background: #F5F7FA;
  border-bottom: 1px solid #EBEEF5;
  color: #172B4D;
  font-size: 13px;
  font-weight: 600;
}

/* 行高固定 52px，与 ADMIN_ROW_H 常量一致 */
.my-task .admin-row {
  height: 52px;
  border-bottom: 1px solid #F2F4F7;
  color: #172B4D;
  font-size: 13px;
}

.my-task .admin-row:hover {
  background: #F5F7FA;
}

.my-task .admin-row .ac-req {
  display: flex;
  align-items: center;
  gap: 4px;
  min-width: 0;
}

.my-task .admin-row .ac-ellipsis {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
/* 一项目多任务：需求名后的任务编号副标题 */
.my-task .admin-row .ac-sub {
  flex: 0 0 auto;
  color: #909399;
  font-size: 11px;
}

.my-task .admin-virtual-inner {
  position: relative;
}

.my-task .admin-virtual-content {
  will-change: transform;
}

.my-task .admin-more-tip {
  padding: 10px 0;
  text-align: center;
  color: #8993A4;
  font-size: 12px;
}

.my-task .section-title .el-tag {
  margin-left: 6px;
}

/* 待我验收：按组并列的两张表 */
.my-task .verify-group-block + .verify-group-block {
  margin-top: 24px;
}

.my-task .verify-group-title {
  margin-top: 12px;
  padding-left: 2px;
  color: #172B4D;
  font-size: 14px;
  font-weight: 600;
}

.my-task .waiting-text {
  color: #409EFF;
  font-size: 13px;
}

.my-task .done-text {
  color: #67C23A;
  font-size: 13px;
}

.my-task .check-file-name {
  color: #172B4D;
  font-weight: 500;
}

.my-task .tip-text {
  margin-top: 6px;
  color: #8993A4;
  font-size: 12px;
  line-height: 1.5;
}

/* 任务编号预览：等宽字体，主色加粗 */
/* 待结单：超时整行飘红 */
.my-task .overdue-row {
  background-color: #fef0f0 !important;
}
.my-task .overdue-row td {
  color: #f56c6c;
}
.my-task .overdue-text {
  color: #f56c6c;
  font-weight: 600;
}

.my-task .empty-tip {
  margin-top: 16px;
  text-align: center;
  color: #8993A4;
  font-size: 13px;
}

/* 临时派单多选：已选提示 */
.my-task .temp-picked-tip {
  margin-top: 8px;
  font-size: 12px;
  color: #2563EB;
}

/* T26 报告汇总 */
.my-task .report-body {
  max-height: 60vh;
  overflow-y: auto;
}

.my-task .report-head {
  margin-bottom: 12px;
}

.my-task .report-line {
  margin-bottom: 16px;
}
/* 搜索栏 */
.tab-search {
  margin: 4px 0 8px 0;
}

/* 超期行标红：期望完成时间早于当前时间的「待完成」行，
   单元格文字染红，一眼看出该先干哪个。
   状态列与操作列不加 overdue-cell（见 cellClassName），保持原配色。 */
.my-task .el-table .overdue-row {
  background-color: #fef0f0;
}
.my-task .el-table .overdue-cell {
  color: #F56C6C;
}
.my-task .el-table .overdue-row:hover > td {
  background-color: #fde2e2 !important;
}
/* 任务展开行：工序明细。
   浅底 + 缩进，让嵌套表与主行区分开，一眼看出是「展开的明细」而不是同级数据。 */
.my-task .task-process-wrap {
  padding: 8px 16px;
  background: var(--table-expanded-bg);
}

/* 展开箭头放大、着色。
   Element 默认那个小三角太不显眼 —— 组长进这个页面要做的事
   就是展开找工序、逐个退回，入口必须一眼能看到。 */
.my-task .el-table__expand-icon {
  font-size: 18px;
  color: #409EFF;
}
.my-task .el-table__expand-icon:hover {
  color: #66b1ff;
}

/* 操作列不换行、不省略。
   Element 的 .cell 默认带 overflow:hidden + text-overflow:ellipsis，
   列宽固定不够时按钮会被压成省略号（看到半个字加省略号）。
   配合列上的 min-width（按内容撑开）就能让按钮完整显示。 */
.my-task .op-col ::v-deep .cell {
  white-space: nowrap;
}
</style>
