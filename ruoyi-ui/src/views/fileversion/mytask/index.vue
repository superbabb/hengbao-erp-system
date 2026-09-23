<template>
  <div class="app-container my-task">
    <!--
      单层标签（2026-09-20 二次整理）：
        待完成 / 待验收 / 已完成 / 全部   —— 开发人员的过程清单（有 dev:finish 才显示）
        待我验收                           —— 派发人员（一级验过程 / 二级验整线）
        待派人 / 开发组派发                —— 派发人员

      所有标签平铺在同一级，不再嵌套；各自按权限与数据情况显示，
      普通开发人员只看得到前四个。派发人员的全部操作都在本页完成。
    -->
    <el-tabs v-model="activeTab" @tab-click="handleTabChange">
      <el-tab-pane v-for="t in allTabs" :key="t.name" :label="t.label" :name="t.name" />
    </el-tabs>

    <!-- ② 待我验收：派发人员 -->
    <!--
      T27 派发待办：验收是两级的 ——
        一级  组派发人员（system_leader / industrial_leader / data_leader）验收**过程**；
        二级  开发组派发组长（dev_leader）验收**整条线**。
      不是派发人员的用户两个列表都是空的，整块不渲染。
    -->
    <div v-if="activeTab === 'verify'" key="tab-verify" class="verify-section">
      <div class="section-title">
        待我验收
        <el-tag v-if="verifyProcesses.length" size="mini" type="warning" effect="plain">
          {{ verifyProcesses.length }} 个过程
        </el-tag>
        <el-tag v-if="verifyLines.length" size="mini" type="primary" effect="plain">
          {{ verifyLines.length }} 条线
        </el-tag>
        <!-- S3.5（2026-09-22）：二级验收的落点从「整条线」改为「任务」 -->
        <el-tag v-if="upperVerifyTasks.length" size="mini" type="success" effect="plain">
          {{ upperVerifyTasks.length }} 个任务
        </el-tag>
      </div>

      <!-- 一级验收：组派发人员验过程 -->
      <el-table v-if="verifyProcesses.length" v-loading="verifyLoading" :data="verifyProcesses"
        size="small" border>
        <el-table-column label="需求名称" prop="fileName" min-width="200" show-overflow-tooltip>
          <template slot-scope="scope">{{ scope.row.fileName || '--' }}</template>
        </el-table-column>
        <el-table-column label="需求编号" width="150" align="center">
          <template slot-scope="scope">{{ scope.row.reqCode || '---' }}</template>
        </el-table-column>
        <el-table-column label="支线" width="120" align="center">
          <template slot-scope="scope">
            <el-tag size="mini" effect="plain">{{ lineLabel(scope.row.lineType) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="过程" min-width="160">
          <template slot-scope="scope">{{ scope.row.seqNo }}. {{ scope.row.processName }}</template>
        </el-table-column>
        <el-table-column label="提交人" width="110" align="center">
          <template slot-scope="scope">{{ scope.row.devUserName || '--' }}</template>
        </el-table-column>
        <el-table-column label="开发说明" min-width="140" show-overflow-tooltip>
          <template slot-scope="scope">{{ scope.row.devRemark || '--' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="200" align="center" fixed="right">
          <template slot-scope="scope">
            <el-button size="mini" type="primary"
              @click="handleVerifyProcess(scope.row, true)">通过</el-button>
            <el-button size="mini" @click="handleVerifyProcess(scope.row, false)">退回</el-button>
            <el-button size="mini" type="text" @click="handleOpenReport(scope.row)">汇总</el-button>
          </template>
        </el-table-column>
      </el-table>

      <!-- 二级验收：开发组派发组长验整线 -->
      <el-table v-if="verifyLines.length" v-loading="verifyLoading" :data="verifyLines"
        size="small" border style="margin-top:10px">
        <el-table-column label="需求名称" prop="fileName" min-width="200" show-overflow-tooltip>
          <template slot-scope="scope">{{ scope.row.fileName || '--' }}</template>
        </el-table-column>
        <el-table-column label="需求编号" width="150" align="center">
          <template slot-scope="scope">{{ scope.row.reqCode || '---' }}</template>
        </el-table-column>
        <el-table-column label="支线" width="130" align="center">
          <template slot-scope="scope">
            <el-tag size="mini" type="success" effect="plain">{{ lineLabel(scope.row.lineType) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="开发人员" width="110" align="center">
          <template slot-scope="scope">{{ scope.row.devUserNickName || '--' }}</template>
        </el-table-column>
        <el-table-column label="过程数" width="80" align="center">
          <template slot-scope="scope">{{ scope.row.processCount || 0 }}</template>
        </el-table-column>
        <el-table-column label="说明" min-width="160">
          <template slot-scope="scope">该线过程已全部验收完毕，待你验收整条线</template>
        </el-table-column>
        <el-table-column label="操作" width="160" align="center" fixed="right">
          <template slot-scope="scope">
            <el-button size="mini" type="primary"
              @click="handleVerifyLine(scope.row)">验收</el-button>
            <el-button size="mini" type="text" @click="handleOpenReport(scope.row)">汇总</el-button>
          </template>
        </el-table-column>
      </el-table>

      <!--
        S3.5 二级验收（2026-09-22）：组长关闭**任务**。
        一级（工序）已经验完，任务停在 30 待结单，就等组长点头；
        关掉之后后端会判定本线是否该关闭、需求是否该标已完成。
      -->
      <el-table v-if="upperVerifyTasks.length" v-loading="upperVerifyLoading" :data="upperVerifyTasks"
        size="small" border style="margin-top:10px">
        <el-table-column label="任务编号" prop="taskNo" width="140" align="center">
          <template slot-scope="scope">{{ scope.row.taskNo || '--' }}</template>
        </el-table-column>
        <el-table-column label="需求" prop="projectName" min-width="190" show-overflow-tooltip>
          <template slot-scope="scope">{{ scope.row.projectName || '--' }}</template>
        </el-table-column>
        <el-table-column label="支线" width="130" align="center">
          <template slot-scope="scope">
            <el-tag v-if="scope.row.lineType" size="mini" type="success" effect="plain">
              {{ lineLabel(scope.row.lineType) }}
            </el-tag>
            <span v-else>--</span>
          </template>
        </el-table-column>
        <el-table-column label="工序" min-width="140" show-overflow-tooltip>
          <template slot-scope="scope">{{ scope.row.processCode || '--' }}</template>
        </el-table-column>
        <el-table-column label="开发人员" width="110" align="center">
          <template slot-scope="scope">
            {{ scope.row.developUserNickName || scope.row.developUserName || '--' }}
          </template>
        </el-table-column>
        <el-table-column label="开发完成时间" width="160" align="center">
          <template slot-scope="scope">
            {{ parseTime(scope.row.realFinishTime, '{y}-{m}-{d} {h}:{i}') || '--' }}
          </template>
        </el-table-column>
        <el-table-column label="操作" width="120" align="center" fixed="right">
          <template slot-scope="scope">
            <el-button size="mini" type="warning"
              @click="handleCloseTask(scope.row)">关闭任务</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div v-if="!verifyLoading && !upperVerifyLoading && !verifyProcesses.length
        && !verifyLines.length && !upperVerifyTasks.length" class="empty-tip">
        当前没有待验收的内容
      </div>
    </div>

    <!-- ① 过程清单：待完成 / 待验收 / 已完成 / 全部（开发人员） -->
    <!--
      数据范围由后端按登录用户锁死（dev_user_id），前端无需也无法指定。
    -->
    <div v-else-if="isProcessTab" key="tab-process">
    <el-table v-loading="loading" :data="list" size="small" border>
      <el-table-column label="需求名称" prop="fileName" min-width="220" show-overflow-tooltip>
        <template slot-scope="scope">{{ scope.row.fileName || '--' }}</template>
      </el-table-column>
      <el-table-column v-if="!isDataTab" label="任务编号" width="150" align="center">
        <template slot-scope="scope">{{ scope.row.taskNo || '---' }}</template>
      </el-table-column>
      <el-table-column v-if="!isDataTab" label="线路" width="130" align="center">
        <template slot-scope="scope">
          <el-tag size="mini" effect="plain">{{ lineLabel(scope.row.lineType) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column v-if="!isDataTab" label="过程" min-width="200">
        <template slot-scope="scope">
          <span>{{ scope.row.seqNo }}. {{ scope.row.processName }}</span>
          <el-tag v-if="scope.row.needAttach === '1'" size="mini" type="warning" effect="plain"
            style="margin-left:6px">需附件</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="100" align="center">
        <template slot-scope="scope">
          <el-tag :type="statusType(scope.row.status)" size="mini">{{ statusLabel(scope.row.status) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="说明 / 意见" min-width="180" show-overflow-tooltip>
        <template slot-scope="scope">
          <span v-if="scope.row.status === '2' && scope.row.verifyRemark">{{ scope.row.verifyRemark }}</span>
          <span v-else-if="scope.row.devRemark">{{ scope.row.devRemark }}</span>
          <span v-else>--</span>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="150" align="center" fixed="right">
        <template slot-scope="scope">
          <!--
            只有「未开始」能点。已提交的等验收，已完成的不用再动。
            这里没有加 v-hasPermi：后端 /req/process/complete 已有 @PreAuthorize 把关。
          -->
          <el-button v-if="scope.row.status === '0'" key="btn-finish" size="mini" type="primary"
            icon="el-icon-check" @click="handleComplete(scope.row)">完成</el-button>
          <span v-else-if="scope.row.status === '1'" class="waiting-text">等待验收</span>
          <span v-else class="done-text">已完成</span>
        </template>
      </el-table-column>
    </el-table>

    <div v-if="!loading && !list.length" class="empty-tip">
      当前没有需要处理的任务
    </div>
    </div>


    <div v-else-if="activeTab === 'pendingAssign'" key="tab-pending-assign">
        <el-alert type="info" :closable="false" show-icon class="tab-tip">
          <template slot="title">
            已经派到本组、还没建过任务的需求。点「逐工序派人」后，每道工序选一个开发人员
            —— 每道工序会生成一个任务，直接派到他名下。
          </template>
        </el-alert>
        <!-- S3.5 第 4 项：不是所有活都是别人派过来的 —— 也可以主动挑一个需求来干 -->
        <div style="margin-bottom:10px">
          <el-button type="warning" plain size="small" icon="el-icon-plus"
            @click="handleOpenTempDispatch">临时派单</el-button>
        </div>
        <el-table v-loading="dispatchLoading" :data="dispatchList" size="small" border>
          <el-table-column label="需求名称" prop="fileName" min-width="200" show-overflow-tooltip>
            <template slot-scope="scope">{{ scope.row.fileName || '--' }}</template>
          </el-table-column>
          <el-table-column label="需求编号" width="150" align="center">
            <template slot-scope="scope">{{ scope.row.reqCode || '---' }}</template>
          </el-table-column>
          <el-table-column label="组" width="130" align="center">
            <template slot-scope="scope">
              <!-- S3.5（2026-09-22）：待派发的行粒度是「需求 + 组」，
                   而组级 assign 记录的 line_type 是 NULL，所以这里显示组名而不是支线 -->
              <el-tag size="mini" effect="plain">{{ groupLabel(scope.row.groupCode) }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="存放路径" prop="currentPath" min-width="170" show-overflow-tooltip>
            <template slot-scope="scope">{{ scope.row.currentPath || '--' }}</template>
          </el-table-column>
          <el-table-column label="审核派发人" width="110" align="center">
            <template slot-scope="scope">{{ scope.row.assignByName || '--' }}</template>
          </el-table-column>
          <el-table-column label="操作" width="130" align="center" fixed="right">
            <template slot-scope="scope">
              <el-button size="mini" type="primary"
                @click="handleOpenDispatch(scope.row)">逐工序派人</el-button>
            </template>
          </el-table-column>
        </el-table>

        <!--
          T13 更换开发人员（2026-09-21）
          已经派了人的线在下面 —— 派错了人或那个人临时不在时，在这里换一个。
          只列出「还有未开始的过程、且尚未被上级验收」的线。
        -->
        <div class="section-title" style="margin-top:20px">
          已派人（可更换开发人员）
          <el-tag v-if="reassignable.length" size="mini" type="info" effect="plain">
            {{ reassignable.length }} 条
          </el-tag>
        </div>
        <el-table v-if="reassignable.length" v-loading="dispatcherLoading" :data="reassignable"
          size="small" border>
          <el-table-column label="需求名称" prop="fileName" min-width="220" show-overflow-tooltip>
            <template slot-scope="scope">{{ scope.row.fileName || '--' }}</template>
          </el-table-column>
          <el-table-column label="需求编号" width="160" align="center">
            <template slot-scope="scope">{{ scope.row.reqCode || '---' }}</template>
          </el-table-column>
          <el-table-column label="支线" width="130" align="center">
            <template slot-scope="scope">
              <el-tag size="mini" effect="plain">{{ lineLabel(scope.row.lineType) }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="当前开发人员" width="140" align="center">
            <template slot-scope="scope">
              {{ scope.row.devUserNickName || scope.row.devUserName || '--' }}
            </template>
          </el-table-column>
          <el-table-column label="操作" width="120" align="center" fixed="right">
            <template slot-scope="scope">
              <!-- S11：派错人了怎么补救，按组不同 ——
                   工业化线：删除重派（一单多工序、工序间有先后，整单重来更干净）
                   系统线：  更换人员（原地换人，保留历史） -->
              <el-button v-if="isIndustrialLine(scope.row.lineType)" size="mini" type="danger"
                @click="handleDeleteAndRedispatch(scope.row)">删除重派</el-button>
              <el-button v-else size="mini" type="warning"
                @click="handleOpenReassign(scope.row)">更换人员</el-button>
            </template>
          </el-table-column>
        </el-table>
        <div v-if="!dispatcherLoading && !reassignable.length" class="empty-tip">
          当前没有数据
        </div>
    </div>

    <!-- ④ 开发组派发：仅开发组派发组长可见（dev_leader / assign:team） -->
    <div v-else-if="activeTab === 'devAssign'" key="tab-dev-assign">
        <el-alert type="info" :closable="false" show-icon class="tab-tip">
          <template slot="title">
            审核派到「开发组」的需求在这里往下分派 —— 选系统组或工业化组；
            选完由该组的派发人员派人到具体开发者。
          </template>
        </el-alert>
        <el-table v-loading="dispatcherLoading" :data="pendingSubAssign" size="small" border>
          <el-table-column label="需求名称" prop="fileName" min-width="220" show-overflow-tooltip>
            <template slot-scope="scope">{{ scope.row.fileName || '--' }}</template>
          </el-table-column>
          <el-table-column label="需求编号" width="160" align="center">
            <template slot-scope="scope">{{ scope.row.reqCode || '---' }}</template>
          </el-table-column>
          <el-table-column label="存放路径" prop="currentPath" min-width="180" show-overflow-tooltip>
            <template slot-scope="scope">{{ scope.row.currentPath || '--' }}</template>
          </el-table-column>
          <el-table-column label="审核派发人" width="120" align="center">
            <template slot-scope="scope">{{ scope.row.assignByName || '--' }}</template>
          </el-table-column>
          <el-table-column label="已派往" width="170" align="center">
            <template slot-scope="scope">
              <span v-if="!scope.row.assignedGroups" class="none-text">尚未分派</span>
              <el-tag v-for="g in splitGroups(scope.row.assignedGroups)" :key="g" size="mini"
                effect="plain" style="margin-right:4px">{{ groupLabel(g) }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="110" align="center" fixed="right">
            <template slot-scope="scope">
              <el-button v-if="!isFullyAssigned(scope.row)" key="btn-do-assign" size="mini" type="primary"
                @click="handleOpenTeamAssign(scope.row)">分派</el-button>
              <span v-else key="txt-assigned" class="done-text">已分派完</span>
            </template>
          </el-table-column>
        </el-table>

    </div>

    <!-- ⑤ 返工（临时派单，T25）：把已经跑完的线重开一轮 -->
    <div v-else-if="activeTab === 'rework'" key="tab-rework">
        <el-alert type="info" :closable="false" show-icon class="tab-tip">
          <template slot="title">
            下面是已经跑完的线 —— 需要重做时在这里发起临时派单：
            从「返工点」重走，之前的过程自动继承，主线回到开发中，原记录保留。
          </template>
        </el-alert>
        <el-table v-loading="dispatcherLoading" :data="reworkable" size="small" border>
          <el-table-column label="需求名称" prop="fileName" min-width="220" show-overflow-tooltip>
            <template slot-scope="scope">{{ scope.row.fileName || '--' }}</template>
          </el-table-column>
          <el-table-column label="需求编号" width="160" align="center">
            <template slot-scope="scope">{{ scope.row.reqCode || '---' }}</template>
          </el-table-column>
          <el-table-column label="支线" width="130" align="center">
            <template slot-scope="scope">
              <el-tag size="mini" effect="plain">{{ lineLabel(scope.row.lineType) }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="当前开发人员" width="140" align="center">
            <template slot-scope="scope">
              {{ scope.row.devUserNickName || scope.row.devUserName || '--' }}
            </template>
          </el-table-column>
          <el-table-column label="操作" width="110" align="center" fixed="right">
            <template slot-scope="scope">
              <el-button size="mini" type="danger" plain
                @click="handleOpenRework(scope.row)">返工</el-button>
            </template>
          </el-table-column>
        </el-table>
    </div>

    <!-- ⑥ 待结单（S4 / 2026-09-22）：未结单的任务 —— 进行中(20) + 待结单(30) -->
    <div v-else-if="activeTab === 'closing'" key="tab-closing">
        <el-alert type="info" :closable="false" show-icon class="tab-tip">
          <template slot="title">
            按需求列出尚未结单的任务：进行中（20）与待结单（30）。
            已超时的任务整行标红；排序口径是期望完成时间升序、未填期望时间的排在最后。
          </template>
        </el-alert>
        <el-table v-loading="closingLoading" :data="closingList" size="small" border
          :row-class-name="closingRowClass">
          <el-table-column label="任务编号" prop="taskNo" width="140" align="center">
            <template slot-scope="scope">{{ scope.row.taskNo || '--' }}</template>
          </el-table-column>
          <el-table-column label="需求" prop="projectName" min-width="200" show-overflow-tooltip>
            <template slot-scope="scope">{{ scope.row.projectName || '--' }}</template>
          </el-table-column>
          <el-table-column label="稿号" prop="orderNo" width="130" show-overflow-tooltip>
            <template slot-scope="scope">{{ scope.row.orderNo || '--' }}</template>
          </el-table-column>
          <el-table-column label="支线" width="130" align="center">
            <template slot-scope="scope">
              <el-tag v-if="scope.row.lineType" size="mini" effect="plain">
                {{ lineLabel(scope.row.lineType) }}
              </el-tag>
              <span v-else>--</span>
            </template>
          </el-table-column>
          <el-table-column label="开发人员" width="120" align="center">
            <template slot-scope="scope">
              {{ scope.row.developUserNickName || scope.row.developUserName || '--' }}
            </template>
          </el-table-column>
          <el-table-column label="期望完成时间" width="160" align="center">
            <template slot-scope="scope">
              <span :class="{ 'overdue-text': closingOverdue(scope.row) }">
                {{ parseTime(scope.row.expectFinishTime, '{y}-{m}-{d} {h}:{i}') || '--' }}
              </span>
            </template>
          </el-table-column>
          <el-table-column label="状态" width="100" align="center">
            <template slot-scope="scope">
              <el-tag :type="scope.row.taskStatus === '30' ? 'warning' : 'primary'" size="mini">
                {{ scope.row.taskStatus === '30' ? '待结单' : '进行中' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="执行备注" prop="workerRemark" min-width="160" show-overflow-tooltip>
            <template slot-scope="scope">{{ scope.row.workerRemark || '--' }}</template>
          </el-table-column>
        </el-table>
    </div>

    <!--
      临时派单 · 选需求（S3.5 第 4 项 / 2026-09-22）。
      挑一个已归档的需求 → 进入「逐工序派人」（复用同一个弹窗）。
      临时派单没有组级 assign 记录，assignId 留空 —— 后端自己会去查本组那条。
    -->
    <el-dialog title="临时派单 · 选需求" :visible.sync="tempDispatchVisible" width="820px" append-to-body
      :close-on-click-modal="false">
      <el-alert type="info" :closable="false" show-icon style="margin-bottom:12px"
        title="挑一个已归档的需求来派单。选中后会进入「逐工序派人」，每道工序生成一个任务。" />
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
        <el-form-item>
          <el-button type="primary" icon="el-icon-search" @click="searchTempFiles">搜索</el-button>
        </el-form-item>
      </el-form>
      <el-table v-loading="tempLoading" :data="tempFiles" size="small" border height="330">
        <el-table-column label="需求名称" prop="fileName" min-width="200" show-overflow-tooltip />
        <el-table-column label="需求编号" prop="reqCode" width="140" align="center" />
        <el-table-column label="项目名称" prop="projectName" min-width="130" show-overflow-tooltip />
        <el-table-column label="存放路径" prop="currentPath" min-width="150" show-overflow-tooltip />
        <el-table-column label="操作" width="90" align="center" fixed="right">
          <template slot-scope="scope">
            <el-button size="mini" type="primary" @click="pickTempFile(scope.row)">选它</el-button>
          </template>
        </el-table-column>
      </el-table>
      <div v-if="!tempLoading && !tempFiles.length" class="empty-tip">没有匹配的已归档需求</div>
    </el-dialog>

    <!--
      逐工序派人（S3.5 / 2026-09-22）。
      一个需求在本组可能有不止一条支线（工业化组就有两条），所以逐支线列出工序，
      每道工序一行：选开发人员 + 期望完成时间。提交时按支线分别调 /dispatch
      （后端一个请求只处理一条线），每次调用会按工序建任务。
    -->
    <el-dialog title="逐工序派人" :visible.sync="dispatchVisible" width="780px" append-to-body
      :close-on-click-modal="false">
      <el-alert type="info" :closable="false" show-icon style="margin-bottom:12px"
        title="每道工序会生成一个任务，直接派给所选开发人员。同一道工序只能派一次。" />
      <el-form :model="dispatchForm" label-width="90px" size="small">
        <el-form-item label="需求">
          <span class="readonly-text">{{ dispatchForm.fileName || '--' }}</span>
          <span v-if="dispatchForm.reqCode" class="readonly-text">（{{ dispatchForm.reqCode }}）</span>
        </el-form-item>
        <el-form-item v-for="line in dispatchForm.lines" :key="line.lineType" :label="line.label">
          <div v-if="!line.processes.length" class="tip-text">这条线没有工序定义</div>
          <div v-for="p in line.processes" :key="p.processCode" class="process-row">
            <span class="process-name">{{ p.processName }}</span>
            <el-select v-model="p.devUserId" placeholder="选开发人员" size="mini" style="width:170px">
              <el-option v-for="u in devUserOptions" :key="u.userId"
                :label="u.nickName || u.userName" :value="u.userId" />
            </el-select>
            <el-date-picker v-model="p.expectFinishTime" type="datetime" size="mini"
              value-format="yyyy-MM-dd HH:mm:ss" placeholder="期望完成时间" style="width:180px" />
            <el-tag v-if="p.needAttach === '1'" size="mini" type="warning" effect="plain">需附件</el-tag>
          </div>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="dispatchForm.remark" type="textarea" :rows="2" maxlength="500" show-word-limit />
        </el-form-item>
      </el-form>
      <div slot="footer">
        <el-button type="primary" :loading="dispatchSubmitting" @click="submitDispatch">派发</el-button>
        <el-button @click="dispatchVisible = false">取消</el-button>
      </div>
    </el-dialog>

    <!--
      完成弹窗。

      ⚠ 位置很讲究：必须放在**所有 v-if / v-else-if 分支之外**，
      而且不能插在分支链中间 —— Vue 要求 v-else-if 紧跟在前一个分支之后，
      中间插一个组件会直接导致模板编译失败（2026-09-20 踩过）。
      放在全部分支之后也顺带避开了切页签销毁弹窗、留下遮罩吃掉点击的问题。
    -->
    <el-dialog title="提交完成" :visible.sync="completeVisible" width="520px" append-to-body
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
          <el-input v-model="completeForm.remark" type="textarea" :rows="3" maxlength="500" show-word-limit
            placeholder="可选。会记入过程记录" />
        </el-form-item>
      </el-form>
      <div slot="footer">
        <el-button type="primary" :loading="submitting" @click="submitComplete">提交</el-button>
        <el-button @click="completeVisible = false">取消</el-button>
      </div>
    </el-dialog>

    <!-- 派人弹窗（从需求中心搬来，派发人员不再需要进需求中心） -->
    <el-dialog title="派发给开发人员" :visible.sync="staffVisible" width="480px" append-to-body
      :close-on-click-modal="false" :destroy-on-close="true"
      @open="onDialogOpen('派人弹窗')" @opened="onDialogOpened('派人弹窗')"
      @close="onDialogClose('派人弹窗')" @closed="onDialogClosed('派人弹窗')">
      <el-form label-width="90px">
        <el-form-item label="需求名称">
          <span class="check-file-name">{{ staffForm.fileName || '--' }}</span>
        </el-form-item>
        <!--
          2026-09-20 二次修正：**这里不再有任何组选择**。
          组由这条「待派人」记录本身决定 —— 它就是某个组的待办，
          连管理员也没必要选。去掉这块动态切换的内容后，弹窗里只剩
          静态表单项，之前那种「点取消没反应、点 radio 却关窗」
          的 DOM 复用错位也就没有落脚点了。
        -->
        <el-form-item label="开发组">
          <span class="check-file-name">{{ groupLabel(staffForm.groupCode) }}</span>
          <div class="tip-text">派人后会按支线生成全部过程记录。</div>
        </el-form-item>
        <el-form-item v-for="item in staffForm.lines" :key="item.lineType" :label="item.label">
          <el-select v-model="item.devUserId" filterable placeholder="选择开发人员"
            style="width: 100%" :loading="devUserLoading">
            <el-option v-for="u in devUserOptions" :key="u.userId"
              :label="u.nickName ? (u.nickName + '（' + u.userName + '）') : u.userName" :value="u.userId" />
          </el-select>
        </el-form-item>
        <div v-if="!devUserLoading && !devUserOptions.length" class="tip-text" style="padding-left:90px">
          该组暂无可派发的开发人员（需先为用户分配成员角色）
        </div>
        <el-form-item label="派发说明">
          <el-input v-model="staffForm.remark" type="textarea" :rows="3" maxlength="500"
            show-word-limit placeholder="可选" />
        </el-form-item>
      </el-form>
      <div slot="footer">
        <el-button type="primary" :loading="staffSubmitting" @click="submitStaff">确定</el-button>
        <el-button @click="staffVisible = false">取消</el-button>
      </div>
    </el-dialog>

    <!-- 更换开发人员弹窗（T13，2026-09-21） -->
    <el-dialog title="更换开发人员" :visible.sync="reassignVisible" width="480px" append-to-body
      :close-on-click-modal="false" :destroy-on-close="true"
      @open="onDialogOpen('更换人员弹窗')" @opened="onDialogOpened('更换人员弹窗')"
      @close="onDialogClose('更换人员弹窗')" @closed="onDialogClosed('更换人员弹窗')">
      <el-form label-width="110px">
        <el-form-item label="需求名称">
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
              :value="u.userId" :disabled="u.userId === reassignForm.oldDevUserId" />
          </el-select>
          <div class="tip-text">
            只改派「未开始」的过程；已提交 / 已完成的过程保留在原人员名下。<br>
            本次更换会写入需求时间线。
          </div>
        </el-form-item>
        <div v-if="!devUserLoading && !devUserOptions.length" class="tip-text" style="padding-left:110px">
          该组暂无可派发的开发人员（需先为用户分配成员角色）
        </div>
        <el-form-item label="更换说明">
          <el-input v-model="reassignForm.remark" type="textarea" :rows="3" maxlength="500"
            show-word-limit placeholder="可选。会记入时间线" />
        </el-form-item>
      </el-form>
      <div slot="footer">
        <el-button type="primary" :loading="reassignSubmitting" @click="submitReassign">确定</el-button>
        <el-button @click="reassignVisible = false">取消</el-button>
      </div>
    </el-dialog>

    <!-- 报告汇总弹窗（T26，2026-09-21） -->
    <el-dialog title="报告汇总" :visible.sync="reportVisible" width="780px" append-to-body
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
            <el-table-column label="过程" min-width="180">
              <template slot-scope="scope">{{ scope.row.seqNo }}. {{ scope.row.processName }}</template>
            </el-table-column>
            <el-table-column label="状态" width="80" align="center">
              <template slot-scope="scope">
                <el-tag :type="statusType(scope.row.status)" size="mini">{{ statusLabel(scope.row.status) }}</el-tag>
              </template>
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
            <el-table-column label="说明 / 意见" min-width="150" show-overflow-tooltip>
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

    <!-- 临时派单 / 返工弹窗（T25，2026-09-21） -->
    <el-dialog title="临时派单（返工）" :visible.sync="reworkVisible" width="500px" append-to-body
      :close-on-click-modal="false" :destroy-on-close="true"
      @open="onDialogOpen('返工弹窗')" @opened="onDialogOpened('返工弹窗')"
      @close="onDialogClose('返工弹窗')" @closed="onDialogClosed('返工弹窗')">
      <el-form label-width="120px">
        <el-form-item label="需求名称">
          <span class="check-file-name">{{ reworkForm.fileName || '--' }}</span>
        </el-form-item>
        <el-form-item label="支线">
          <el-tag size="mini" effect="plain">{{ lineLabel(reworkForm.lineType) }}</el-tag>
        </el-form-item>
        <el-form-item label="当前开发人员">
          <span class="check-file-name">{{ reworkForm.oldDevName || '--' }}</span>
        </el-form-item>
        <el-form-item label="返工点">
          <el-select v-model="reworkForm.fromProcessId" placeholder="从哪个过程开始重做"
            style="width: 100%">
            <el-option v-for="p in reworkForm.processes" :key="p.processId"
              :label="p.seqNo + '. ' + p.processName" :value="p.processId" />
          </el-select>
          <div class="tip-text">
            从这一步开始（含它）重做；它之前的过程自动继承为已完成。
          </div>
        </el-form-item>
        <el-form-item label="返工后派给">
          <el-select v-model="reworkForm.newDevUserId" filterable placeholder="选择开发人员"
            style="width: 100%" :loading="devUserLoading">
            <el-option v-for="u in devUserOptions" :key="u.userId"
              :label="u.nickName ? (u.nickName + '（' + u.userName + '）') : u.userName"
              :value="u.userId" />
          </el-select>
          <div class="tip-text">默认仍是原来那个人，可改派给别人。</div>
        </el-form-item>
        <el-form-item label="返工说明">
          <el-input v-model="reworkForm.remark" type="textarea" :rows="3" maxlength="500"
            show-word-limit placeholder="可选。会记入时间线" />
        </el-form-item>
      </el-form>
      <div slot="footer">
        <el-button type="primary" :loading="reworkSubmitting" @click="submitRework">确定</el-button>
        <el-button @click="reworkVisible = false">取消</el-button>
      </div>
    </el-dialog>

    <!-- 分派弹窗（第 2 层，从开发组派发页搬来） -->
    <el-dialog title="分派到开发组" :visible.sync="teamAssignVisible" width="480px" append-to-body
      :close-on-click-modal="false" :destroy-on-close="true"
      @open="onDialogOpen('分派弹窗')" @opened="onDialogOpened('分派弹窗')"
      @close="onDialogClose('分派弹窗')" @closed="onDialogClosed('分派弹窗')">
      <el-form label-width="90px">
        <el-form-item label="需求名称">
          <span class="check-file-name">{{ teamAssignForm.fileName || '--' }}</span>
        </el-form-item>
        <el-form-item label="派往">
          <el-checkbox-group v-model="teamAssignForm.groupCodes">
            <el-checkbox v-for="g in subGroupOptions" :key="g.code" :label="g.code"
              :disabled="isAssignedGroup(g.code)">
              {{ g.label }}
              <span v-if="isAssignedGroup(g.code)" class="assigned-hint">（已派发）</span>
            </el-checkbox>
          </el-checkbox-group>
          <div class="tip-text">
            可多选；已派发的组置灰，不可重复派。<br>
            派完后由该组的派发人员派人到具体开发者。
          </div>
        </el-form-item>
        <el-form-item label="派发说明">
          <el-input v-model="teamAssignForm.remark" type="textarea" :rows="3" maxlength="500"
            show-word-limit placeholder="可选" />
        </el-form-item>
      </el-form>
      <div slot="footer">
        <el-button type="primary" :loading="teamAssignSubmitting" @click="submitTeamAssign">确定</el-button>
        <el-button @click="teamAssignVisible = false">取消</el-button>
      </div>
    </el-dialog>
  </div>
</template>

<script>
import { listMyTasks, completeProcess, myDispatcherTasks, verifyProcess, verifyAssign, reassignReqStaff, reworkReqLine,
  getReqReport, downloadReqReportBlob, downloadProcessAttachBlob } from '@/api/fileversion/mytask'
import { listDevUsers, assignReqStaff, assignReqTeam, listReqProcess } from '@/api/fileversion/reqcenter'
// S4 待结单页（2026-09-22）：与「开发任务」页共用同一套任务查询
// S3.5 逐工序派人（2026-09-22）：待派发清单 + 按工序派人 + 工序定义
import { listDevTask, pendingDispatch, dispatchTasks, processDefs, pendingUpperVerify, closeDevTask, searchFiles, myDevTasks, reassignProcess, deleteAndRedispatch } from '@/api/fileversion/devtask'
import { checkPermi } from '@/utils/permission'

// 线路编码 → 中文名。与后端 DevLineEnum 的 label 保持一致。
const LINE_LABELS = {
  system: '系统组',
  data: '数据组',
  industrial_dev: '工业化开发',
  industrial_test: 'PPT测试'
}

// 组 → 支线的映射（派人弹窗用），与后端 DevGroupEnum / DevLineEnum 保持一致。
// 工业化组有两条支线，所以会出两个选人框。
const GROUP_LINES = {
  system: [{ lineType: 'system', label: '系统线' }],
  industrial: [
    { lineType: 'industrial_dev', label: '工业化线·开发' },
    { lineType: 'industrial_test', label: '工业化线·测试' }
  ],
  data: [{ lineType: 'data', label: '数据组线' }]
}

// 组编码 → 中文名（开发组派发页显示「已派往」用）
const GROUP_LABELS = {
  data: '数据组',
  develop: '开发组',
  system: '系统组',
  industrial: '工业化组'
}

// 开发组的下辖组 —— 第 2 层派发的可选去向
const SUB_GROUPS = [
  { code: 'system', label: '系统组' },
  { code: 'industrial', label: '工业化组' }
]

export default {
  name: 'MyTask',
  data() {
    return {
      loading: false,
      list: [],
      // 单层标签的当前项：过程状态（'0'/'1'/'2'/'all'）或功能页（'verify'/'pendingAssign'/'devAssign'）
      activeTab: '0',
      // T27：派发待办（一级验收的过程 / 二级验收的线）
      verifyLoading: false,
      verifyProcesses: [],
      verifyLines: [],
      // 派发待办：待派人 / 待分派
      dispatcherLoading: false,
      // S4 待结单页（2026-09-22）
      closingLoading: false,
      closingList: [],
      // S3.5 待派发（2026-09-22）：已派到本组、还没建过任务的需求
      dispatchLoading: false,
      dispatchList: [],
      // 「逐工序派人」弹窗：每条支线列出该线的工序，逐道工序选人 + 期望完成时间
      dispatchVisible: false,
      dispatchSubmitting: false,
      dispatchForm: { fileId: '', assignId: '', fileName: '', reqCode: '', groupCode: '', lines: [], remark: '' },
      // 我管的叶子组（后端 dispatcher/tasks 给的）—— 待派发要按组查
      myGroups: [],
      // S3.5 第 4 项：临时派单（主动挑一个需求来派）
      tempDispatchVisible: false,
      tempLoading: false,
      tempFiles: [],
      tempKeyword: '',
      tempGroup: '',
      // S3.5 二级验收：工序已全验完、等组长关闭的任务
      upperVerifyTasks: [],
      upperVerifyLoading: false,
      pendingAssign: [],
      pendingSubAssign: [],
      // T13：已派人、还能换人的线
      reassignable: [],
      // 更换人员弹窗
      reassignVisible: false,
      reassignSubmitting: false,
      reassignForm: {
        assignId: null,
        fileName: '',
        lineType: '',
        groupCode: '',
        oldDevUserId: null,
        oldDevName: '',
        newDevUserId: null,
        remark: ''
      },
      // T25：已经跑完、可以返工的线（临时派单）
      reworkable: [],
      // T26 报告汇总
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
      // 派人弹窗（从需求中心搬来）
      staffVisible: false,
      staffSubmitting: false,
      devUserLoading: false,
      devUserOptions: [],
      // 开发人员下拉的请求序号：快速切组时只认最后一次回来的结果
      devUserSeq: 0,
      staffForm: { fileId: null, fileName: '', groupCode: 'system', lines: [], remark: '' },
      // 分派弹窗（第 2 层，从开发组派发页搬来）
      teamAssignVisible: false,
      teamAssignSubmitting: false,
      teamAssignRow: null,
      subGroupOptions: SUB_GROUPS,
      teamAssignForm: { fileId: null, fileName: '', groupCodes: [], remark: '' },
      // 完成弹窗
      completeVisible: false,
      submitting: false,
      attachFileList: [],
      completeForm: { processId: null, fileName: '', processName: '', needAttach: '0', lineType: '', remark: '' }
    }
  },
  computed: {
    /** 开发人员（有 develop 的公共权限）—— 决定四个过程标签是否出现 */
    canDevFinish() {
      return checkPermi(['system:file:dev:finish'])
    },
    /**
     * S10（2026-09-23）：数据组两个页签的依据。
     * <p>
     * 判据用**权限**而不是角色 —— 以后要调整「谁能看数据组待办」，
     * 只需改角色授权（sys_role_menu），不用动前端代码。
     * <p>
     * 数据组是自助式的（DevGroupEnum.DATA：requiresStaff=false）：
     * 派到组即开工、组内任一人点完成即结束，没有派人、也没有验收环节，
     * 所以只给「待完成 / 已完成」两个页签，且走**工序版**接口。
     */
    canDataTodo() {
      return checkPermi(['system:file:data:todo'])
    },
    canDataDone() {
      return checkPermi(['system:file:data:done'])
    },
    /** S10：当前是不是数据组的工序版页签 —— 决定表格里藏掉「任务编号/线路/过程」三列 */
    isDataTab() {
      return this.activeTab === 'dataTodo' || this.activeTab === 'dataDone'
    },
    /** 派发人员：验收（一级验过程 / 二级验整线） */
    canVerify() {
      return checkPermi(['system:file:dev:verify']) || checkPermi(['system:file:assign:team'])  // 组长也要用这个 tag 关任务（2026-09-22）
    },
    /** 叶子组派发人员：派人 */
    canAssignStaff() {
      return checkPermi(['system:file:assign:staff'])
    },
    /** 开发组派发组长：分派到子组 */
    canDevAssign() {
      return checkPermi(['system:file:assign:team'])
    },
    /** 能否看「待结单」（S4）：开发任务台账的查看权限 */
    canDevTask() {
      return checkPermi(['system:dev:task:list'])
    },
    /**
     * 平铺后的全部标签（2026-09-20）。
     * <p>
     * 按权限动态组装：普通开发人员只看得到前四个过程标签；
     * 派发人员额外看到与自己有关的那几个，彼此不重合。
     */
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
      if (this.canDataTodo) {
        tabs.push({ name: 'dataTodo', label: '待完成' })
      }
      if (this.canDataDone) {
        tabs.push({ name: 'dataDone', label: '已完成' })
      }
      if (this.canVerify) {
        tabs.push({ name: 'verify', label: '待我验收' })
      }
      if (this.canAssignStaff) {
        tabs.push({ name: 'pendingAssign', label: '待派人' })
      }
      if (this.canDevAssign) {
        tabs.push({ name: 'devAssign', label: '开发组派发' })
      }
      // S4 待结单（2026-09-22）：未结单任务的集中视图。
      // 与「开发任务」页共用同一套查询与排序口径（期望完成时间升序、空值最后）。
      if (this.canDevTask) {
        tabs.push({ name: 'closing', label: '待结单' })
      }
      // T25 临时派单：开发组派发组长与两个子组的派发人员都能发起
      if (this.canAssignStaff || this.canDevAssign) {
        tabs.push({ name: 'rework', label: '返工（临时派单）' })
      }
      return tabs
    },
    /** 当前标签是不是「过程清单」那四个之一 */
    isProcessTab() {
      return ['0', '1', '2', 'all', 'dataTodo', 'dataDone'].indexOf(this.activeTab) >= 0
    }
  },
  created() {
    // 落在第一个可用标签上 —— 纯派发人员没有过程标签，不能默认 '0'
    const tabs = this.allTabs
    this.activeTab = tabs.length ? tabs[0].name : '0'
    // ── 调试日志（2026-09-20）─────────────────────────────
    // 用途：排查「我的任务」页派发相关的问题（待派人 / 派人弹窗）。
    // 排查结束后可整块删除；正文检索 "[MyTask" 即可定位全部日志。
    console.log('[MyTask] created —— 权限与标签装配')
    console.log('[MyTask]   canDevFinish(dev:finish)     =', this.canDevFinish)
    console.log('[MyTask]   canVerify(dev:verify)        =', this.canVerify)
    console.log('[MyTask]   canAssignStaff(assign:staff) =', this.canAssignStaff)
    console.log('[MyTask]   canDevAssign(assign:team)    =', this.canDevAssign)
    console.log('[MyTask]   allTabs =', JSON.stringify(this.allTabs))
    console.log('[MyTask]   初始 activeTab =', this.activeTab)
    this.getList()
    // 派发待办只有派发人员需要。普通开发人员调 /req/dispatcher/tasks 会被 403，
    // 页面右上角弹「当前操作没有权限」—— 虽然不影响使用，但很吓人（2026-09-22 修）
    if (this.canVerify || this.canAssignStaff || this.canDevAssign) {
      this.getDispatcherTasks()
    }
    // S4 待结单：只有任务查看权限的用户，第一个标签可能就落在「待结单」
    if (this.activeTab === 'closing') {
      this.getClosingTasks()
    }
    // S3.5 待派发：派发人员一进来可能就落在「待派人」
    if (this.activeTab === 'pendingAssign') {
      this.getPendingDispatch()
    }
  },
  mounted() {
    /*
     * S9-a（2026-09-22）：支持从首页卡片带页签参数进来，如 /mytask?tab=verify。
     * <p>
     * 为什么在 mounted 而不是 created：allTabs 是按权限算的 computed，
     * 而权限要等用户信息就绪；在 created 里切可能切到一个当前角色根本看不到的页签上，
     * 结果就是白屏。所以这里**先校验它真在 allTabs 里**再切。
     */
    const want = this.$route && this.$route.query ? this.$route.query.tab : null
    if (want) {
      const name = String(want)
      if (this.allTabs.some(t => t.name === name)) {
        this.activeTab = name
        this.handleTabChange({ name: name })
      }
    }
    // 全局点击探针（捕获阶段）。
    // 排查「点了按钮没反应 / 点 A 却触发了 B」时就看这一行 ——
    // 它会告诉你点击**实际**落在哪个元素上、当时有几个遮罩层挡着。
    this.logClickHandler = (e) => {
      const t = e.target
      const cls = t && typeof t.className === 'string' ? t.className : ''
      const text = ((t && (t.innerText || t.textContent)) || '').replace(/\s+/g, ' ').trim().slice(0, 24)
      console.log('[MyTask/click] <' + (t ? t.tagName.toLowerCase() : '?') + ' class="' + cls + '">'
        + ' 文本="' + text + '"'
        + ' | .v-modal=' + document.querySelectorAll('.v-modal').length
        + ' | 显示中的弹窗=' + this.visibleDialogs())
    }
    document.addEventListener('click', this.logClickHandler, true)
    console.log('[MyTask] mounted —— 全局点击探针已装上（每次点击都会打印一行 [MyTask/click]）')
    this.dumpOverlay('mounted')
  },
  beforeDestroy() {
    if (this.logClickHandler) {
      document.removeEventListener('click', this.logClickHandler, true)
      console.log('[MyTask] beforeDestroy —— 全局点击探针已移除')
    }
  },
  methods: {
    /** 查询「我的任务」—— 只在过程标签下有意义 */
    getList() {
      if (!this.isProcessTab) {
        console.log('[MyTask] getList 跳过（当前标签不是过程标签）：activeTab=' + this.activeTab)
        return
      }
      this.loading = true
      console.log('[MyTask] getList 请求 → status=' + (this.activeTab === 'all' ? null : this.activeTab))

      /*
       * S10（2026-09-23）：数据组两个页签走**工序版**接口。
       * 他们只有工序（sys_file_dev_process 里 line_type='data'、无人认领），
       * 根本没有任务 —— 任务版 myDevTasks 永远查不到。
       * MyTaskVo 本身就是工序粒度（processId/processCode/status/fileName/reqCode…），
       * 可以直接当「工序行」用，只需补齐 fileName 与几个任务字段的空位。
       */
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
          console.log('[MyTask] 数据组 tab=' + this.activeTab + ' → ' + this.list.length + ' 道工序：', this.list)
        }).catch(err => {
          console.warn('[MyTask] 数据组工序查询失败：', err)
          this.list = []
        }).finally(() => {
          this.loading = false
        })
        return
      }

      myDevTasks(this.activeTab).then(res => {
        // S3.5 第 2 项（2026-09-22）：后端给的是**任务**（每个带工序清单），
        // 这里展开成工序行 —— 开发人员按工序干活，展开后每行就是一道工序，
        // 操作（提交完成 / 换人）也落在工序上。
        const tasks = res.data || []
        const rows = []
        tasks.forEach(t => {
          (t.processes || []).forEach(p => {
            rows.push(Object.assign({}, p, {
              taskId: t.taskId,
              taskNo: t.taskNo,
              taskStatus: t.taskStatus,
              fileName: t.projectName,
              lineType: p.lineType || t.lineType
            }))
          })
        })
        this.list = rows
        console.log('[MyTask] 我的任务 tab=' + this.activeTab + ' → ' + tasks.length
          + ' 个任务 / ' + rows.length + ' 道工序：', rows)
        console.log('[MyTask] getList 返回 ' + this.list.length + ' 条：', this.list)
      }).catch((err) => {
        console.warn('[MyTask] getList 失败：', err)
        this.list = []
      }).finally(() => {
        this.loading = false
      })
    },
    /** 切换标签：过程标签重查；派发类标签的数据在 getDispatcherTasks 里已加载 */
    handleTabChange(tab) {
      console.log('[MyTask] 切换标签 → activeTab=' + this.activeTab
        + '（el-tabs 传入 name=' + (tab && tab.name) + '）'
        + ' 是否过程标签=' + this.isProcessTab)
      this.dumpOverlay('tab-change')
      this.getList()
      // S4 待结单（2026-09-22）：切到这个标签才查，避免每次切页都打一次任务接口
      if (this.activeTab === 'closing') {
        this.getClosingTasks()
      }
      // S3.5 待派发（2026-09-22）：同上，进这个标签才按组查
      if (this.activeTab === 'pendingAssign') {
        this.getPendingDispatch()
      }
    },
    /** 打开临时派单选需求弹窗（S3.5 第 4 项） */
    handleOpenTempDispatch() {
      this.tempKeyword = ''
      this.tempFiles = []
      this.tempGroup = (this.myGroups[0] && this.myGroups[0].groupCode) || ''
      this.tempDispatchVisible = true
      this.searchTempFiles()
    },
    /** 搜可派发的需求（已归档） */
    searchTempFiles() {
      this.tempLoading = true
      searchFiles(this.tempKeyword).then(res => {
        this.tempFiles = res.data || []
        this.tempLoading = false
        console.log('[MyTask] 临时派单候选 ' + this.tempFiles.length + ' 条：', this.tempFiles)
      }).catch((err) => {
        console.warn('[MyTask] 临时派单搜需求失败：', err)
        this.tempFiles = []
        this.tempLoading = false
      })
    },
    /**
     * 选中一个需求 → 直接进「逐工序派人」。
     * <p>
     * assignId 留空：临时派单不是从「派到本组」那条线来的，
     * 后端会自己去找本组的组级派发记录，找不到也不影响建任务。
     */
    pickTempFile(row) {
      const groupCode = this.tempGroup || (this.myGroups[0] && this.myGroups[0].groupCode) || ''
      if (!groupCode) {
        this.$message.warning('你不在任何可派发的组里，无法临时派单')
        return
      }
      console.log('[MyTask] 临时派单选中的需求：', row, ' 组=' + groupCode)
      this.tempDispatchVisible = false
      this.handleOpenDispatch({
        fileId: row.fileId,
        assignId: null,
        fileName: row.fileName,
        reqCode: row.reqCode,
        groupCode: groupCode,
        // 临时派单要能看到全部支线，不能用「已派支线」把它们滤掉
        dispatchedLines: ''
      })
    },
    /**
     * 待派发清单（S3.5 / 2026-09-22）。
     * <p>
     * 口径：已派到本组、且**还没建过任务**的需求。
     * 按「我管的叶子组」逐组查再合并 —— 后端接口是按组查的，
     * 一个人可能兼管多个组。
     */
    getPendingDispatch() {
      const groups = (this.myGroups || []).map(g => g.groupCode).filter(c => c)
      if (!groups.length) {
        this.dispatchList = []
        return
      }
      this.dispatchLoading = true
      console.log('[MyTask] 待派发查询 → 组=' + JSON.stringify(groups))
      Promise.all(groups.map(code => pendingDispatch(code).then(res => {
        return (res.data || []).map(r => {
          // 接口按组查，行里可能没带 groupCode，用查询的组补上
          r.groupCode = r.groupCode || code
          return r
        })
      }).catch(err => {
        console.warn('[MyTask] 待派发查询失败 group=' + code, err)
        return []
      }))).then(lists => {
        this.dispatchList = [].concat.apply([], lists)
        this.dispatchLoading = false
        console.log('[MyTask] 待派发共 ' + this.dispatchList.length + ' 条：', this.dispatchList)
      })
    },
    /**
     * 打开「逐工序派人」弹窗（S3.5）。
     * <p>
     * 先按组铺出支线（工业化组两条），再逐支线取工序定义。
     * 人员列表用该组的（后端已按角色过滤）。
     */
    handleOpenDispatch(row) {
      const groupCode = row.groupCode || 'system'
      const defs = GROUP_LINES[groupCode] || []
      // S3.5（2026-09-22）：**已派过任务的支线不再出现**。
      // 工业化组两条支线可以分两次派；派过的那条再点进来就不该还在。
      // （后端也会拒绝重复派同一道工序，这里只是不给他机会踩）
      const done = (row.dispatchedLines || '').split(',').map(s => s.trim()).filter(s => s)
      const todo = defs.filter(l => done.indexOf(l.lineType) < 0)
      console.log('[MyTask] 打开逐工序派人：groupCode=' + groupCode
        + ' 全部支线=' + JSON.stringify(defs.map(l => l.lineType))
        + ' 已派=' + JSON.stringify(done) + ' row=', row)
      this.dispatchForm = {
        fileId: row.fileId,
        assignId: row.assignId,
        fileName: row.fileName,
        reqCode: row.reqCode,
        groupCode: groupCode,
        lines: todo.map(l => ({ lineType: l.lineType, label: l.label, processes: [] })),
        remark: ''
      }
      this.dispatchVisible = true
      this.loadDevUsers(groupCode)
      this.dispatchForm.lines.forEach(line => this.loadProcessDefs(line))
    },
    /**
     * 待二级验收的任务（S3.5 / 2026-09-22）。
     * <p>
     * 口径：任务状态 30（待结单），且它名下的工序**全部**已验收通过。
     * 这就是「组长确认关闭」那一步的待办 —— 一级已经验完，就等他点头。
     */
    getUpperVerifyTasks() {
      this.upperVerifyLoading = true
      pendingUpperVerify().then(res => {
        this.upperVerifyTasks = res.data || []
        this.upperVerifyLoading = false
        console.log('[MyTask] 待二级验收任务 ' + this.upperVerifyTasks.length + ' 条：', this.upperVerifyTasks)
      }).catch((err) => {
        console.warn('[MyTask] 待二级验收查询失败：', err)
        this.upperVerifyTasks = []
        this.upperVerifyLoading = false
      })
    },
    /**
     * 组长关闭任务（二级验收，S3.5）。
     * <p>
     * 关闭后后端会判定：该需求名下任务是否都已结单 —— 是则本线关闭，
     * 已派的组都结束则需求 50 → 60。
     */
    /**
     * S11：是不是工业化线（industrial_dev / industrial_test）。
     * <p>
     * 决定「派错人了」给哪个按钮：工业化线用「删除重派」（整单撤掉重来），
     * 系统线用「更换人员」（原地换人、保留历史）。
     */
    isIndustrialLine(lineType) {
      return !!lineType && lineType.indexOf('industrial') === 0
    },
    /**
     * S11：工业化组的「删除重派」——撤掉这条线的整个任务（含其全部工序），
     * 该线随之回到「待派人」重新派发。
     * <p>
     * 传的是 fileId + lineType，不是 taskId：「待派人」那行是 DevAssignVo，
     * 本身不带任务ID（见 SysDevTaskMapper.selectUnfinishedByFileAndLine 的注释）。
     */
    handleDeleteAndRedispatch(row) {
      const label = row.fileName || row.reqCode || row.currentPath || '这条线'
      this.$modal.confirm('确认删除并重新派发「' + label + '」？'
        + '该线的任务及其全部工序会被撤销，随后回到「待派人」等待重新派发。')
        .then(() => deleteAndRedispatch({ fileId: row.fileId, lineType: row.lineType }))
        .then(() => {
          this.$modal.msgSuccess('已删除，可重新派发')
          this.getDispatcherTasks()
        })
        .catch(() => {})
    },
    handleCloseTask(row) {
      this.$modal.confirm('确认关闭任务「' + (row.taskNo || '') + '」？该任务工序已全部验收通过。')
        .then(() => closeDevTask({ taskId: row.taskId }))
        .then(() => {
          this.$modal.msgSuccess('任务已结单')
          this.getUpperVerifyTasks()
          this.getDispatcherTasks()
        })
        .catch(() => {})
    },
    /** 取某支线的工序定义，铺成「每道工序一行」的待填项 */
    loadProcessDefs(line) {
      processDefs(line.lineType).then(res => {
        const defs = res.data || []
        line.processes = defs.map(d => ({
          processCode: d.processCode,
          processName: d.processName,
          needAttach: d.needAttach,
          devUserId: null,
          expectFinishTime: ''
        }))
        console.log('[MyTask] 支线 ' + line.lineType + ' 取到工序 ' + line.processes.length + ' 道')
      }).catch(err => {
        console.warn('[MyTask] 取工序定义失败 lineType=' + line.lineType, err)
      })
    },
    /**
     * 提交逐工序派人（S3.5）。
     * <p>
     * 按支线分别调 /dispatch —— 每条线一个请求，后端每次调用按工序建任务。
     * 约束：一条支线要么不派，要么它的每道工序都选人 ——
     * 半派会建出没有责任人的任务，后面没人能在「待完成」里看到它。
     */
    submitDispatch() {
      const f = this.dispatchForm
      const jobs = []
      for (const line of f.lines) {
        const all = line.processes || []
        const picked = all.filter(p => p.devUserId)
        if (!picked.length) {
          continue
        }
        if (picked.length < all.length) {
          this.$message.warning('「' + line.label + '」还有工序没选人：要么全派，要么这条线不派')
          return
        }
        jobs.push({ lineType: line.lineType, items: picked })
      }
      if (!jobs.length) {
        this.$message.warning('至少给一道工序指定开发人员')
        return
      }
      console.log('[MyTask] 提交逐工序派人：', JSON.stringify(jobs))
      this.dispatchSubmitting = true
      Promise.all(jobs.map(j => dispatchTasks({
        fileId: f.fileId,
        assignId: f.assignId,
        lineType: j.lineType,
        remark: f.remark,
        items: j.items.map(p => ({
          processCode: p.processCode,
          devUserId: p.devUserId,
          expectFinishTime: p.expectFinishTime || null
        }))
      }))).then(() => {
        this.dispatchSubmitting = false
        this.dispatchVisible = false
        this.$modal.msgSuccess('已按工序派发并生成任务')
        this.getPendingDispatch()
        this.getDispatcherTasks()
      }).catch((err) => {
        console.warn('[MyTask] 逐工序派人失败：', err)
        this.dispatchSubmitting = false
      })
    },
    /**
     * 待结单清单（S4 / 2026-09-22）。
     * <p>
     * 口径：只取**未结单**的任务 —— 进行中(20) 与 待结单(30)。
     * 排序由后端保证（期望完成时间升序、空值最后），这里不再重排，免得两处口径打架。
     * 不分页：这是给人看的工作清单，一次取足够多条。
     */
    getClosingTasks() {
      this.closingLoading = true
      console.log('[MyTask] 待结单请求 → listDevTask(statusIn=20,30)')
      listDevTask({ statusIn: '20,30', pageNum: 1, pageSize: 200 }).then(res => {
        // RuoYi 分页列表返回 rows+total；无分页时退化为 data
        this.closingList = res.rows || res.data || []
        this.closingLoading = false
        console.log('[MyTask] 待结单返回 ' + this.closingList.length + ' 条：', this.closingList)
      }).catch((err) => {
        console.warn('[MyTask] 待结单查询失败：', err)
        this.closingList = []
        this.closingLoading = false
      })
    },
    /** 待结单某行是否已超时：期望完成时间已过 且 还没结单（前端算，B6 口径） */
    closingOverdue(row) {
      if (!row || !row.expectFinishTime) {
        return false
      }
      if (row.taskStatus === '40') {
        return false
      }
      // 部分浏览器不认 'yyyy-MM-dd HH:mm:ss'，换成 '/' 再解析
      const expect = new Date(String(row.expectFinishTime).replace(/-/g, '/').replace('T', ' '))
      return expect.getTime() < Date.now()
    },
    /** 超时整行飘红 */
    closingRowClass({ row }) {
      return this.closingOverdue(row) ? 'overdue-row' : ''
    },
    /**
     * 加载派发人员待办（T27 / 2026-09-20）。
     * <p>
     * 一次拿到四类：待派人、待分派、待验收过程、待验收线。
     * 不是派发人员的话四者皆空，相应页签不渲染。
     */
    getDispatcherTasks() {
      this.verifyLoading = true
      this.dispatcherLoading = true
      console.log('[MyTask] getDispatcherTasks 请求 → /req/dispatcher/tasks')
      myDispatcherTasks().then(res => {
        const data = res.data || {}
        this.verifyProcesses = data.processes || []
        this.verifyLines = data.lines || []
        this.pendingAssign = data.pendingAssign || []
        this.pendingSubAssign = data.pendingSubAssign || []
        this.reassignable = data.reassignable || []
        this.reworkable = data.reworkable || []
        // S3.5：待派发要按「我在哪些组」逐组查
        this.myGroups = data.myGroups || []
        // S3.5 二级验收：与其它待办一起刷新
        this.getUpperVerifyTasks()
        console.log('[MyTask] getDispatcherTasks 返回：'
          + ' 待派人=' + this.pendingAssign.length
          + ' 待分派=' + this.pendingSubAssign.length
          + ' 待验收过程=' + this.verifyProcesses.length
          + ' 待验收线=' + this.verifyLines.length
          + ' myGroups=' + JSON.stringify(data.myGroups || []))
        console.log('[MyTask]   待派人明细（每行的 groupCode 决定派人弹窗里显示哪个组）：', this.pendingAssign)
        console.log('[MyTask]   待分派明细：', this.pendingSubAssign)
      console.log('[MyTask]   可更换人员的线 ' + this.reassignable.length + ' 条：', this.reassignable)
     console.log('[MyTask]   可返工（临时派单）的线 ' + this.reworkable.length + ' 条：', this.reworkable)
      }).catch((err) => {
        console.warn('[MyTask] getDispatcherTasks 失败：', err)
        this.verifyProcesses = []
        this.verifyLines = []
        this.pendingAssign = []
        this.pendingSubAssign = []
      }).finally(() => {
        this.verifyLoading = false
        this.dispatcherLoading = false
      })
    },

    /* ---------- 派人（叶子组派发人员） ---------- */

    /**
     * 打开派人弹窗。
     * <p>
     * **组由这条「待派人」记录决定**（row.groupCode，后端已带出），
     * 不给用户选择的余地 —— 之前那个单选框既是越权入口，
     * 也是弹窗里唯一会动态变化的内容，去掉后交互稳定得多。
     */
    handleOpenStaff(row) {
      const groupCode = row.groupCode || 'system'
      console.log('[MyTask] ===== 点击「派人」，打开派人弹窗 =====')
      console.log('[MyTask]   表格行原始数据：', row)
      console.log('[MyTask]   row.groupCode=' + row.groupCode + ' → 最终采用的组=' + groupCode
        + '（' + this.groupLabel(groupCode) + '）')
      if (!row.groupCode) {
        console.warn('[MyTask]   ⚠ row.groupCode 为空，回退成 system —— 后端 DevAssignVo 可能没带出 group_code')
      }
      this.staffForm = {
        fileId: row.fileId,
        fileName: row.fileName,
        groupCode: groupCode,
        lines: [],
        remark: ''
      }
      this.staffVisible = true
      console.log('[MyTask]   staffVisible → true，弹窗应已打开')
      this.dumpOverlay('open-staff-dialog')
      this.onStaffGroupChange(groupCode)
    },
    /** 按组重建选人行并加载该组开发人员（界面上已无切换入口） */
    onStaffGroupChange(groupCode) {
      const defs = GROUP_LINES[groupCode] || []
      console.log('[MyTask] onStaffGroupChange groupCode=' + groupCode
        + ' → 该组支线=' + JSON.stringify(defs))
      if (!defs.length) {
        console.warn('[MyTask]   ⚠ 组「' + groupCode + '」在 GROUP_LINES 里没有支线定义，选人行会是空的')
      }
      this.staffForm.lines = defs.map(l => ({
        lineType: l.lineType,
        label: l.label,
        devUserId: null
      }))
      console.log('[MyTask]   生成选人行：', this.staffForm.lines)
      this.devUserOptions = []
      this.loadDevUsers(groupCode)
    },
    /**
     * 按组加载开发人员（后端已按角色过滤）。
     * <p>
     * 快速切组时会有多个请求同时在飞，只认最后一次发出的那个的结果 ——
     * 否则先发的请求后返回，会把上一组的人覆盖到当前组的下拉里。
     */
    loadDevUsers(groupCode) {
      const seq = ++this.devUserSeq
      this.devUserLoading = true
      console.log('[MyTask] loadDevUsers 请求 → groupCode=' + groupCode + ' seq=' + seq
        + '（当前最大 seq=' + this.devUserSeq + '）')
      listDevUsers(groupCode).then(res => {
        if (seq !== this.devUserSeq) {
          console.warn('[MyTask] loadDevUsers 响应丢弃：seq=' + seq + ' ≠ devUserSeq=' + this.devUserSeq)
          return
        }
        const raw = res.data || []
        // 后端若返回含 null 的列表（resultType 的列名与属性对不上时 MyBatis 会塞 null），
        // v-for 读 u.userId 会抛异常并打断整个组件渲染 —— 这里先滤掉，并留个醒目日志。
        this.devUserOptions = raw.filter(u => u && u.userId)
        console.log('[MyTask] loadDevUsers 返回 ' + raw.length + ' 条，过滤后可用 '
          + this.devUserOptions.length + ' 人：', this.devUserOptions)
        if (raw.length !== this.devUserOptions.length) {
          console.error('[MyTask]   ⚠ 后端返回了 ' + (raw.length - this.devUserOptions.length)
            + ' 个 null/无效元素！查 selectUsersByRoleKey 的列名是否与 SysUser 属性对不上', raw)
        }
        if (!this.devUserOptions.length) {
          console.warn('[MyTask]   ⚠ 该组没有可派开发人员 —— 检查后端 listDevUsers 的权限判定与角色分配')
        }
      }).catch((err) => {
        if (seq !== this.devUserSeq) {
          return
        }
        console.warn('[MyTask] loadDevUsers 失败：', err)
        this.devUserOptions = []
      }).finally(() => {
        if (seq === this.devUserSeq) {
          this.devUserLoading = false
        }
      })
    },
    /** 提交派人（可一次派多条支线、各派不同的人） */
    submitStaff() {
      const lines = this.staffForm.lines || []
      console.log('[MyTask] ===== 点击派人弹窗「确定」 =====')
      console.log('[MyTask]   staffForm =', this.staffForm)
      if (!lines.length) {
        console.warn('[MyTask]   校验失败：没有选人行')
        this.$message.warning('请选择开发组')
        return
      }
      const missing = lines.find(l => !l.devUserId)
      if (missing) {
        console.warn('[MyTask]   校验失败：未为「' + missing.label + '」选人')
        this.$message.warning('请为「' + missing.label + '」选择开发人员')
        return
      }
      console.log('[MyTask]   提交参数 fileId=' + this.staffForm.fileId
        + ' lineTypes=' + JSON.stringify(lines.map(l => l.lineType))
        + ' devUserIds=' + JSON.stringify(lines.map(l => l.devUserId))
        + ' remark=' + this.staffForm.remark)
      this.staffSubmitting = true
      assignReqStaff(
        this.staffForm.fileId,
        lines.map(l => l.lineType),
        lines.map(l => l.devUserId),
        this.staffForm.remark
      ).then((res) => {
        console.log('[MyTask]   派人成功，后端返回：', res)
        this.$modal.msgSuccess('派发成功')
        this.staffVisible = false
        this.getDispatcherTasks()
      }).catch((err) => {
        console.warn('[MyTask]   派人失败：', err)
      }).finally(() => {
        this.staffSubmitting = false
      })
    },

    /* ---------- 更换开发人员（T13，2026-09-21） ---------- */

    /**
     * 打开更换人员弹窗。
     * <p>
     * 组由行记录本身决定（`row.groupCode`），人员下拉复用派人弹窗那一套 ——
     * 同一时刻只会有一个弹窗开着，共用一个数据源没有问题。
     */
    handleOpenReassign(row) {
      console.log('[MyTask] ===== 点击「更换人员」，打开更换弹窗 =====')
      console.log('[MyTask]   表格行原始数据：', row)
      console.log('[MyTask]   当前人=' + (row.devUserNickName || row.devUserName)
        + '(id=' + row.devUserId + ') 支线=' + row.lineType + ' 组=' + row.groupCode)
      if (!row.assignId) {
        console.error('[MyTask]   ⚠ row.assignId 为空，后端 DevAssignVo 少了 assignId')
        return
      }
      this.reassignForm = {
        assignId: row.assignId,
        fileName: row.fileName,
        lineType: row.lineType,
        groupCode: row.groupCode,
        oldDevUserId: row.devUserId,
        oldDevName: row.devUserNickName || row.devUserName || '',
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
      console.log('[MyTask] ===== 点击更换弹窗「确定」 =====')
      console.log('[MyTask]   reassignForm =', f)
      if (!f.newDevUserId) {
        console.warn('[MyTask]   校验失败：没选新人员')
        this.$message.warning('请选择新的开发人员')
        return
      }
      if (f.newDevUserId === f.oldDevUserId) {
        console.warn('[MyTask]   校验失败：新旧人员相同')
        this.$message.warning('新人员与当前人员是同一个人，无需更换')
        return
      }
      this.$modal.confirm('确认更换开发人员？未开始的过程会转给新人；已提交 / 已完成的过程保留在原人员名下。')
        .then(() => {
          this.reassignSubmitting = true
          return reassignReqStaff(f.assignId, f.newDevUserId, f.remark)
        }).then((res) => {
          console.log('[MyTask]   更换成功，后端返回：', res)
          this.$modal.msgSuccess((res && res.msg) || '已更换')
          this.reassignVisible = false
          this.getDispatcherTasks()
        }).catch((err) => {
          // 用户点「取消」时 err 是 'cancel'，不算失败
          if (err && err !== 'cancel') {
            console.warn('[MyTask]   更换失败：', err)
          }
        }).finally(() => {
          this.reassignSubmitting = false
        })
    },

    /* ---------- 报告汇总（T26，2026-09-21） ---------- */

    /**
     * 打开报告汇总：把一个需求下所有线的过程与附件一次拉出来。
     * <p>
     * 「待我验收」的两个表格（过程 / 线）都有入口 —— 验收前要看附件时用。
     */
    handleOpenReport(row) {
      console.log('[MyTask] ===== 打开报告汇总 =====')
      console.log('[MyTask]   fileId=' + row.fileId + ' file=' + row.fileName)
      if (!row.fileId) {
        console.error('[MyTask]   ⚠ row.fileId 为空，无法取汇总')
        return
      }
      this.report = {
        fileId: row.fileId,
        fileName: row.fileName || '',
        reqCode: row.reqCode || '',
        processCount: 0,
        attachCount: 0,
        lines: []
      }
      this.reportVisible = true
      this.dumpOverlay('open-report-dialog')
      this.reportLoading = true
      getReqReport(row.fileId).then(res => {
        this.report = res.data || this.report
        console.log('[MyTask]   汇总返回：线=' + ((this.report.lines || []).length)
          + ' 过程=' + this.report.processCount + ' 附件=' + this.report.attachCount, this.report)
      }).catch(err => {
        console.warn('[MyTask]   取汇总失败：', err)
      }).finally(() => {
        this.reportLoading = false
      })
    },
    /** 下载单个过程的附件 */
    handleDownloadAttach(row) {
      console.log('[MyTask]   下载过程附件 processId=' + row.processId
        + ' name=' + row.attachName)
      downloadProcessAttachBlob(row.processId).then(blob => {
        this.saveBlob(blob, row.attachName || 'attachment')
      }).catch(err => {
        console.warn('[MyTask]   附件下载失败：', err)
        this.$modal.msgError('附件下载失败')
      })
    },
    /** 打包下载该需求的全部附件 */
    handleDownloadReport() {
      const f = this.report
      console.log('[MyTask]   打包下载 fileId=' + f.fileId + ' 附件数=' + f.attachCount)
      this.reportDownloading = true
      downloadReqReportBlob(f.fileId).then(blob => {
        this.saveBlob(blob, (f.reqCode || '需求') + '-' + (f.fileName || f.fileId) + '.zip')
      }).catch(err => {
        console.warn('[MyTask]   打包下载失败：', err)
        this.$modal.msgError('打包下载失败')
      }).finally(() => {
        this.reportDownloading = false
      })
    },
    /**
     * 把响应体存成文件。
     * <p>
     * 后端出错时回的是 JSON（不是 zip/附件），别把错误信息当文件存下来 ——
     * 那种「下载了个 200 字节的坏文件」最难查。
     */
    saveBlob(blob, fileName) {
      if (blob && blob.type && blob.type.indexOf('application/json') >= 0) {
        const reader = new FileReader()
        reader.onload = () => {
          console.warn('[MyTask]   下载返回的其实是错误信息：', reader.result)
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
      console.log('[MyTask]   已保存文件：' + fileName)
    },

    /* ---------- 临时派单 / 返工（T25，2026-09-21） ---------- */

    /**
     * 打开返工弹窗。
     * <p>
     * 顺带取两样东西：这条线自己的过程清单（选返工点用）与该组可选人员。
     * 过程清单接口返回的是**整个需求**的过程（跨线），所以按 assignId 过滤一道。
     */
    handleOpenRework(row) {
      console.log('[MyTask] ===== 点击「返工」，打开临时派单弹窗 =====')
      console.log('[MyTask]   表格行原始数据：', row)
      console.log('[MyTask]   线=' + row.assignId + ' 支线=' + row.lineType + ' 组=' + row.groupCode
        + ' 当前人=' + (row.devUserNickName || row.devUserName) + '(id=' + row.devUserId + ')')
      if (!row.assignId) {
        console.error('[MyTask]   ⚠ row.assignId 为空，后端 DevAssignVo 少了 assignId')
        return
      }
      this.reworkForm = {
        assignId: row.assignId,
        fileId: row.fileId,
        fileName: row.fileName,
        lineType: row.lineType,
        groupCode: row.groupCode,
        oldDevUserId: row.devUserId,
        oldDevName: row.devUserNickName || row.devUserName || '',
        processes: [],
        fromProcessId: null,
        newDevUserId: row.devUserId,
        remark: ''
      }
      this.reworkVisible = true
      this.dumpOverlay('open-rework-dialog')

      // 该线的过程清单（返工点下拉）
      listReqProcess(row.fileId).then(res => {
        const all = res.data || []
        const mine = all.filter(p => p && p.assignId === row.assignId)
          .sort((a, b) => (a.seqNo || 0) - (b.seqNo || 0))
        this.reworkForm.processes = mine
        this.reworkForm.fromProcessId = mine.length ? mine[0].processId : null
        console.log('[MyTask]   该线过程 ' + mine.length + ' 个，默认从第一个重做：', mine)
        if (!mine.length) {
          console.warn('[MyTask]   ⚠ 没有取到这条线的过程记录，返工点会是空的')
        }
      }).catch(err => {
        console.warn('[MyTask]   取过程清单失败：', err)
      })

      this.devUserOptions = []
      this.loadDevUsers(row.groupCode)
    },
    /** 提交临时派单 */
    submitRework() {
      const f = this.reworkForm
      console.log('[MyTask] ===== 点击返工弹窗「确定」 =====')
      console.log('[MyTask]   reworkForm =', f)
      if (!f.newDevUserId) {
        console.warn('[MyTask]   校验失败：没选返工后的人')
        this.$message.warning('请选择返工后派给谁')
        return
      }
      if (!f.fromProcessId) {
        console.warn('[MyTask]   校验失败：没选返工点')
        this.$message.warning('请选择返工点（从哪个过程开始重做）')
        return
      }
      const fromP = (f.processes || []).find(p => p.processId === f.fromProcessId)
      this.$modal.confirm('确认发起临时派单？将从「' + ((fromP && fromP.processName) || '第一个过程')
        + '」重做，主线回到开发中；原记录会保留。').then(() => {
        this.reworkSubmitting = true
        return reworkReqLine(f.assignId, f.fromProcessId, f.newDevUserId, f.remark)
      }).then((res) => {
        console.log('[MyTask]   返工成功，后端返回：', res)
        this.$modal.msgSuccess((res && res.msg) || '已发起临时派单')
        this.reworkVisible = false
        this.getDispatcherTasks()
      }).catch((err) => {
        // 用户点「取消」时 err 是 'cancel'，不算失败
        if (err && err !== 'cancel') {
          console.warn('[MyTask]   返工失败：', err)
        }
      }).finally(() => {
        this.reworkSubmitting = false
      })
    },

    /* ---------- 分派（开发组派发组长，第 2 层） ---------- */

    handleOpenTeamAssign(row) {
      console.log('[MyTask] ===== 点击「分派」，打开分派弹窗 =====')
      console.log('[MyTask]   表格行原始数据：', row)
      console.log('[MyTask]   row.assignedGroups=' + row.assignedGroups
        + ' 已全派完=' + this.isFullyAssigned(row))
      this.teamAssignRow = row
      this.teamAssignForm = {
        fileId: row.fileId,
        fileName: row.fileName,
        groupCodes: [],
        remark: ''
      }
      this.teamAssignVisible = true
      this.dumpOverlay('open-team-dialog')
    },
    /** assignedGroups 是逗号分隔的组编码串（后端聚合），空串表示一个都没派 */
    splitGroups(assignedGroups) {
      if (!assignedGroups) {
        return []
      }
      return String(assignedGroups).split(',').filter(Boolean)
    },
    groupLabel(code) {
      return GROUP_LABELS[code] || code || '--'
    },
    isAssignedGroup(code) {
      const row = this.teamAssignRow
      return row ? this.splitGroups(row.assignedGroups).indexOf(code) >= 0 : false
    },
    isFullyAssigned(row) {
      const assigned = this.splitGroups(row.assignedGroups)
      return SUB_GROUPS.every(g => assigned.indexOf(g.code) >= 0)
    },
    submitTeamAssign() {
      console.log('[MyTask] ===== 点击分派弹窗「确定」 =====')
      console.log('[MyTask]   teamAssignForm =', this.teamAssignForm)
      if (!this.teamAssignForm.groupCodes || !this.teamAssignForm.groupCodes.length) {
        console.warn('[MyTask]   校验失败：没选组')
        this.$message.warning('请至少选择一个组（系统组 / 工业化组）')
        return
      }
      const dup = this.teamAssignForm.groupCodes.find(c => this.isAssignedGroup(c))
      if (dup) {
        console.warn('[MyTask]   校验失败：重复派发 ' + dup)
        this.$message.warning('「' + this.groupLabel(dup) + '」已经派发过，请勿重复派发')
        return
      }
      this.teamAssignSubmitting = true
      assignReqTeam(this.teamAssignForm.fileId, this.teamAssignForm.groupCodes, this.teamAssignForm.remark)
        .then((res) => {
          console.log('[MyTask]   分派成功，后端返回：', res)
          this.$modal.msgSuccess('分派成功')
          this.teamAssignVisible = false
          this.getDispatcherTasks()
        }).catch((err) => {
          console.warn('[MyTask]   分派失败：', err)
        }).finally(() => {
          this.teamAssignSubmitting = false
        })
    },
    /** 一级验收：组派发人员验收过程 */
    handleVerifyProcess(row, pass) {
      const tip = pass
        ? '确认验收通过「' + row.processName + '」？'
        : '确认退回？开发人员需要重新提交该过程。'
      this.$modal.confirm(tip).then(() => {
        return verifyProcess(row.processId, pass, null)
      }).then(res => {
        this.$message.success((res && res.msg) || '已处理')
        this.getDispatcherTasks()
        this.getList()
      }).catch(() => {})
    },
    /** 二级验收：开发组派发组长验收整条线 */
    handleVerifyLine(row) {
      this.$modal.confirm('确认验收通过「' + this.lineLabel(row.lineType) + '」整条线？')
        .then(() => {
          return verifyAssign(row.assignId, true, null)
        }).then(res => {
          this.$message.success((res && res.msg) || '已验收')
          this.getDispatcherTasks()
          this.getList()
        }).catch(() => {})
    },
    /* ---------- 调试辅助（2026-09-20，排查完可整块删除） ---------- */

    /** 弹窗生命周期 —— 打开 */
    onDialogOpen(name) {
      console.log('[MyTask/dialog] ' + name + '：open 事件（visible 已置 true）')
      this.dumpOverlay(name + '-open')
    },
    /** 弹窗生命周期 —— 打开动画结束 */
    onDialogOpened(name) {
      console.log('[MyTask/dialog] ' + name + '：opened 事件（动画结束，此刻才开始能点）')
      this.dumpOverlay(name + '-opened')
    },
    /** 弹窗生命周期 —— 关闭（点了取消 / × / 遮罩，或代码置 false） */
    onDialogClose(name) {
      console.log('[MyTask/dialog] ' + name + '：close 事件（visible 已置 false）')
    },
    /** 弹窗生命周期 —— 关闭动画结束 */
    onDialogClosed(name) {
      console.log('[MyTask/dialog] ' + name + '：closed 事件（DOM 已清除）')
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
      console.log('[MyTask/overlay] @' + where
        + ' | .v-modal 数量=' + modals.length
        + ' | .el-dialog__wrapper 数量=' + wrappers.length
        + ' | 显示中的弹窗=' + this.visibleDialogs()
        + ' | activeTab=' + this.activeTab
        + ' | staffVisible=' + this.staffVisible
        + ' teamAssignVisible=' + this.teamAssignVisible
        + ' completeVisible=' + this.completeVisible)
      modals.forEach((m, i) => {
        const s = window.getComputedStyle(m)
        console.log('[MyTask/overlay]   .v-modal[' + i + '] display=' + s.display
          + ' zIndex=' + s.zIndex + ' pointerEvents=' + s.pointerEvents)
      })
    },
    /** 当前处于显示状态的弹窗标题列表 */
    visibleDialogs() {
      const names = []
      document.querySelectorAll('.el-dialog__wrapper').forEach(w => {
        if (w.style.display !== 'none') {
          const t = w.querySelector('.el-dialog__title')
          names.push(t ? t.innerText : '(无标题)')
        }
      })
      return JSON.stringify(names)
    },
    lineLabel(code) {
      return LINE_LABELS[code] || code || '--'
    },
    statusLabel(status) {
      return { '0': '待完成', '1': '待验收', '2': '已完成' }[status] || status
    },
    statusType(status) {
      return { '0': 'warning', '1': 'primary', '2': 'success' }[status] || 'info'
    },
    /** 打开完成弹窗 */
    handleComplete(row) {
      this.completeForm = {
        processId: row.processId,
        fileName: row.fileName,
        processName: (row.seqNo ? row.seqNo + '. ' : '') + row.processName,
        needAttach: row.needAttach || '0',
        lineType: row.lineType || '',
        remark: ''
      }
      this.attachFileList = []
      this.completeVisible = true
      this.$nextTick(() => {
        this.$refs.attachUpload && this.$refs.attachUpload.clearFiles()
      })
    },
    onAttachChange(file, fileList) {
      // :limit="1" 只管计数，拖多个进来时 on-change 仍会收到多个，这里再截一道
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
      if (this.completeForm.needAttach === '1' && !file) {
        this.$message.warning('该过程需要上传附件后才能提交')
        return
      }
      // 数据组线是自助式的：点完成即结束，不经过验收（2026-09-20）
      const selfService = this.completeForm.lineType === 'data'
      this.$modal.confirm(selfService
        ? '确认完成？「数据组线」不需要验收，完成后这条线即结束。'
        : '确认提交？提交后由派发人员验收，通过才算完成。').then(() => {
        const formData = new FormData()
        formData.append('processId', this.completeForm.processId)
        if (this.completeForm.remark) {
          formData.append('remark', this.completeForm.remark)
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
.my-task .tab-tip {
  margin-bottom: 12px;
}

.my-task .check-file-name {
  color: #172B4D;
  font-weight: 500;
}

.my-task .none-text {
  color: #8993A4;
  font-size: 13px;
}

.my-task .assigned-hint {
  color: #8993A4;
  font-size: 12px;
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

.my-task .section-title .el-tag {
  margin-left: 6px;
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

/* S3.5 逐工序派人（2026-09-22）：弹窗里每道工序一行 */
.my-task .process-row {
  margin-bottom: 6px;
  display: flex;
  align-items: center;
}
.my-task .process-name {
  display: inline-block;
  width: 150px;
  margin-right: 8px;
  color: #606266;
}

/* S4 待结单（2026-09-22）：超时整行飘红 —— 与「开发任务」页同一视觉口径 */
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
</style>
