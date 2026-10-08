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
      派发待办：验收只有**一级** ——
      组派发人员（system_leader / industrial_leader / data_leader）验收**工序**，
      并在工序全部验完后确认关闭任务（含强行关闭）。
      <p>
      2026-09-29：原二级（开发组派发组长验整线）已随开发组层删除。
      不是派发人员的用户列表是空的，整块不渲染。
    -->
    <div v-if="activeTab === 'verify'" key="tab-verify" class="verify-section">
      <!-- 搜索：只查需求名称，只作用于当前 Tab（2026-09-28） -->
      <el-form :inline="true" size="small" class="tab-search">
        <el-form-item label="需求名称" label-width="70px">
          <el-input v-model="curKeyword" placeholder="输入需求名称" clearable style="width: 200px" />
        </el-form-item>
      </el-form>


      <div class="section-title">
        待我验收
        <!--
          2026-09-29：原先还有一个「N 个过程」标签 —— 那块「一级验收工序表」
          已并入任务行的展开明细，工序不再单独成表。
        -->
        <el-tag v-if="upperVerifyTasks.length" size="mini" type="success" effect="plain">
          {{ upperVerifyTasks.length }} 个任务
        </el-tag>
      </div>

      <!--
        一级验收（组派发人员验工序）：2026-09-29 已**并入任务行的展开明细**。
        原来这里是独立的工序表，现在验收操作在「工序明细」下拉里做 ——
        一个任务一行、展开就是它的工序，不用在两个表之间对来对去。
      -->

      <!--
        S3.5（2026-09-22，2026-09-29 调整）：关闭**任务**。
        一级（工序）已经验完，任务停在 30 待结单，等派发人员点头；
        关掉之后后端会收口：所有已派的组都完成 → 需求 50 → 60。
        还有未完结工序时可以「强行关闭」（把它们一并作废），见 handleCloseTask。
      -->
      <!--
        2026-10-08：本站签按**组**分两套表格。

        · 系统组派发（含数据组）—— 工序级表格（下面 v-if 这张）：
          派发人员真正要动的是**工序**（通过 / 退回），任务只是一个壳；
          原来必须先展开任务才能点工序，多一层，现在把工序平铺成行直接点。
          任务编号仍然保留成列（不然多条任务混在一起分不清是哪条）。
          「完成」这个任务级按钮在这里去掉 —— 工序全部通过时后端会自动结单；
          「关闭任务」保留（强行收口，见操作列注释）。

        · 工业化组派发 —— 维持**原本的任务级表格**（下面 v-else 那张）：
          工业化线是四道串行工序，任务下面还要逐道派发、逐道看，
          任务级的展开视图才看得出整条线的进展，所以不动。
      -->
      <template v-if="!isIndustrialDispatcher">
        <el-table v-if="upperVerifyProcessRows.length" v-loading="upperVerifyLoading"
          :data="flt(upperVerifyProcessRows)" size="small" border style="margin-top:10px">
          <el-table-column label="任务编号" prop="taskNo" width="130" align="center">
            <template slot-scope="scope">{{ scope.row.taskNo || '--' }}</template>
          </el-table-column>
          <el-table-column label="需求" prop="projectName" min-width="200" show-overflow-tooltip>
            <template slot-scope="scope">{{ scope.row.projectName || '--' }}</template>
          </el-table-column>
          <el-table-column label="支线" width="110" align="center">
            <template slot-scope="scope">
              <el-tag v-if="scope.row.lineType" size="mini" type="success" effect="plain">
                {{ lineLabel(scope.row.lineType) }}
              </el-tag>
              <span v-else>--</span>
            </template>
          </el-table-column>
          <!--
            2026-10-08：不显示「工序」列。
            行仍然是按工序平铺的（操作的对象是工序），但不把工序名摆出来，
            看着就跟任务级列表一样。
          -->
          <el-table-column label="开发人员" width="120" align="center">
            <template slot-scope="scope">{{ scope.row.devUserName || '--' }}</template>
          </el-table-column>
          <el-table-column label="状态" width="100" align="center">
            <template slot-scope="scope">
              <el-tag size="mini" :type="statusType(scope.row.status)">{{ statusLabel(scope.row.status) }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="操作" min-width="270" align="center" class-name="op-col">
            <template slot-scope="scope">
              <!--
                2026-10-08：验收操作直接放在工序行上 —— 系统组派发人员就是逐个看、逐个过。
                只有「待验收」(1) 的工序能操作。

                不再放占用位的 `--`：这一列本来就恒有「汇总」「关闭任务」，
                再叠一个 `--` 会变成「-- 汇总 关闭任务」，既多余又让人以为出了错。
                能不能操作看状态列就够了。
              -->
              <el-button v-if="scope.row.status === '1'" size="mini" type="primary"
                @click="handleVerifyProcess(scope.row, true)">通过</el-button>
              <el-button v-if="scope.row.status === '1'" size="mini"
                @click="handleVerifyProcess(scope.row, false)">退回</el-button>
              <el-button size="mini" type="text" icon="el-icon-document"
                @click="handleOpenReport(scope.row)">汇总</el-button>
              <!--
                「关闭任务」保留（2026-10-08）：
                  去掉的只有「完成」—— 工序全部通过时后端会自动结单，不必再点一次。
                  「关闭任务」是另一个语义：需求本身或已完成的部分出了问题时**强行收口**，
                  未完成的工序一并置为「已作废」并留一条操作痕迹，这个入口必须留着。
              -->
              <el-button size="mini"
                :type="hasUnfinishedProcess(scope.row) ? 'danger' : 'warning'"
                @click="handleCloseTask(scope.row)">关闭任务</el-button>
            </template>
          </el-table-column>
        </el-table>
      </template>
      <!--
        工业化组派发：**原样保留**的任务级表格（含展开看工序 + 完成 / 关闭任务）。
        以下是本轮改动前的原代码，未做修改。
      -->
      <template v-else>
      <el-table v-if="upperVerifyTasks.length" v-loading="upperVerifyLoading" :data="flt(upperVerifyTasks)"
        size="small" border style="margin-top:10px">
        <el-table-column label="任务编号" prop="taskNo" width="130" align="center">
          <template slot-scope="scope">{{ scope.row.taskNo || '--' }}</template>
        </el-table-column>
        <el-table-column label="需求" prop="projectName" min-width="180" show-overflow-tooltip>
          <template slot-scope="scope">{{ scope.row.projectName || '--' }}</template>
        </el-table-column>
        <el-table-column label="支线" width="100" align="center">
          <template slot-scope="scope">
            <el-tag v-if="scope.row.lineType" size="mini" type="success" effect="plain">
              {{ lineLabel(scope.row.lineType) }}
            </el-tag>
            <span v-else>--</span>
          </template>
        </el-table-column>
        <el-table-column label="开发人员" width="110" align="center">
          <template slot-scope="scope">
            {{ scope.row.developUserNickName || scope.row.developUserName || '--' }}
          </template>
        </el-table-column>
        <el-table-column label="开发完成时间" width="150" align="center">
          <template slot-scope="scope">
            {{ parseTime(scope.row.realFinishTime, '{y}-{m}-{d} {h}:{i}') || '--' }}
          </template>
        </el-table-column>
        <el-table-column label="操作" min-width="240" align="center" class-name="op-col">
          <template slot-scope="scope">
            <el-button size="mini" type="text" icon="el-icon-document"
              @click="handleOpenReport(scope.row)">汇总</el-button>
            <el-button size="mini" type="success"
              @click="handleFinishTask(scope.row)">完成</el-button>
            <el-button size="mini"
              :type="hasUnfinishedProcess(scope.row) ? 'danger' : 'warning'"
              @click="handleCloseTask(scope.row)">关闭任务</el-button>
          </template>
        </el-table-column>
        <el-table-column type="expand" label="工序明细" width="90" align="center">
          <template slot-scope="scope">
            <div class="task-process-wrap">
              <el-table :data="scope.row.processes || []" size="mini" border>
                <el-table-column label="过程" min-width="180">
                  <template slot-scope="s">{{ s.row.seqNo }}. {{ s.row.processName }}</template>
                </el-table-column>
                <el-table-column label="支线" width="130" align="center">
                  <template slot-scope="s">
                    <el-tag v-if="s.row.lineType" size="mini" effect="plain">
                      {{ lineLabel(s.row.lineType) }}
                    </el-tag>
                    <span v-else>--</span>
                  </template>
                </el-table-column>
                <el-table-column label="提交人" width="110" align="center">
                  <template slot-scope="s">{{ s.row.devUserName || '--' }}</template>
                </el-table-column>
                <el-table-column label="开发说明" min-width="160" show-overflow-tooltip>
                  <template slot-scope="s">{{ s.row.devRemark || '--' }}</template>
                </el-table-column>
                <el-table-column label="状态" width="100" align="center">
                  <template slot-scope="s">
                    <el-tag size="mini" :type="statusType(s.row.status)">{{ statusLabel(s.row.status) }}</el-tag>
                  </template>
                </el-table-column>
                <el-table-column label="操作" width="170" align="center">
                  <template slot-scope="s">
                    <template v-if="s.row.status === '1'">
                      <el-button size="mini" type="primary"
                        @click="handleVerifyProcess(s.row, true)">通过</el-button>
                      <el-button size="mini" @click="handleVerifyProcess(s.row, false)">退回</el-button>
                    </template>
                    <span v-else>--</span>
                  </template>
                </el-table-column>
              </el-table>
            </div>
          </template>
        </el-table-column>
      </el-table>
      </template>

      <div v-if="!verifyLoading && !upperVerifyLoading && !upperVerifyTasks.length" class="empty-tip">
        当前没有待处理的任务
      </div>
    </div>

    <!-- ① 过程清单：待完成 / 待验收 / 已完成 / 全部（开发人员） -->
    <!--
      数据范围由后端按登录用户锁死（dev_user_id），前端无需也无法指定。
    -->
    <div v-else-if="isProcessTab" key="tab-process">
      <!-- 搜索：只查需求名称，只作用于当前 Tab（2026-09-28） -->
      <el-form :inline="true" size="small" class="tab-search">
        <el-form-item label="需求名称" label-width="70px">
          <el-input v-model="curKeyword" placeholder="输入需求名称" clearable style="width: 200px" />
        </el-form-item>
      </el-form>


    <el-table v-loading="loading" :data="processRows" size="small" border
      :row-class-name="rowClassName" :cell-class-name="cellClassName">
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
      <!--
        期望完成时间（2026-09-28）：字段在**任务**上，展开过程行时带下来的。
        数据组没有任务（工序版），不显示。
      -->
      <el-table-column v-if="!isDataTab" label="期望完成时间" width="150" align="center">
        <template slot-scope="scope">
          {{ parseTime(scope.row.expectFinishTime, '{y}-{m}-{d} {h}:{i}') || '--' }}
        </template>
      </el-table-column>
      <!--
        实际完成时间（2026-09-28）：取**过程级**的 dev_finish_time ——
        开发人员点「完成」时就写入（见 markProcessFinished），不等到验收，
        所以每道工序各有自己的准确时间。
        「待完成」里全是还没做的，这一列必为空，干脆不显示。
      -->
      <el-table-column v-if="!isDataTab && activeTab !== '0'" label="实际完成时间" width="150" align="center">
        <template slot-scope="scope">
          {{ parseTime(scope.row.devFinishTime, '{y}-{m}-{d} {h}:{i}') || '--' }}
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
      <!-- 搜索：只查需求名称，只作用于当前 Tab（2026-09-28） -->
      <el-form :inline="true" size="small" class="tab-search">
        <el-form-item label="需求名称" label-width="70px">
          <el-input v-model="curKeyword" placeholder="输入需求名称" clearable style="width: 200px" />
        </el-form-item>
      </el-form>

        <el-table v-loading="dispatchLoading" :data="flt(dispatchList)" size="small" border>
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
          <el-table-column label="操作" width="230" align="center" fixed="right">
            <template slot-scope="scope">
              <el-button size="mini" type="primary"
                @click="handleOpenDispatch(scope.row)">逐工序派人</el-button>
              <!--
                不再派发（2026-09-30；2026-10-08 重定语义与显示条件）。

                只收口**还没动过的**支线：
                  开发已开工 → 收测试；测试已开工 → 收开发；都没动 → 两条一起收。
                本组支线已经全有任务（都在做、或都收口了）→ 没得收 → 隐藏按钮。
                系统线只有一条支线、且永远要派 → 对它也隐藏。
              -->
              <el-button v-if="canCloseGroupLines(scope.row)" size="mini" type="warning" plain
                @click="handleCloseGroupLines(scope.row)">不再派发</el-button>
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
        <el-table v-if="reassignable.length" v-loading="dispatcherLoading" :data="flt(reassignable)"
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
          <!-- 2026-09-23：数据源换成工序表后，这里一行 = 一道工序，补上工序名 -->
          <el-table-column label="工序" min-width="130" show-overflow-tooltip>
            <template slot-scope="scope">{{ scope.row.processName || '--' }}</template>
          </el-table-column>
          <el-table-column label="当前开发人员" width="140" align="center">
            <template slot-scope="scope">
              {{ scope.row.devUserNickName || scope.row.devUserName || '--' }}
            </template>
          </el-table-column>
          <el-table-column label="操作" width="120" align="center" fixed="right">
            <template slot-scope="scope">
              <!-- 2026-09-23：工业化线原来走「删除重派」（整单撤掉重来），
                   现与系统线统一为「更换人员」。粒度已下沉到工序，
                   原地换人更干净 —— 不必把已完成的工序一起撤掉。 -->
              <el-button size="mini" type="warning"
                @click="handleOpenReassign(scope.row)">更换人员</el-button>
            </template>
          </el-table-column>
        </el-table>
        <div v-if="!dispatcherLoading && !reassignable.length" class="empty-tip">
          当前没有数据
        </div>
    </div>

    <!-- ⑤ 返工（临时派单，T25）：把已经跑完的线重开一轮 -->
    <div v-else-if="activeTab === 'rework'" key="tab-rework">
        <!--
          S3.5 第 4 项：临时派单入口（2026-09-28 从「待派人」页签移到这里）。
          它本来就是「绕过正常派发链路、主动挑一个需求来干」，
          与本站签「重开已跑完的线」是同一类操作，放一起更顺。
          权限（2026-09-29）：能进本站签的是 canAssignStaff ——
          临时派单已下放给各组派发人员（原先开发组派发组长也有一份，已随该层删除）。
        -->
        <div style="margin-bottom:10px">
          <el-button type="warning" plain size="small" icon="el-icon-plus"
            @click="handleOpenTempDispatch">临时派单</el-button>
          <!--
            无需求表建任务（2026-10-08）：手上没有需求表时（口头派的活、临时加塞的活）
            也要能把任务建出来。复用「逐工序派人」弹窗，只是不带需求 ——
            任务编号、工序、验收流程完全一样。
          -->
          <el-button type="info" plain size="small" icon="el-icon-document-add"
            @click="handleOpenNoReqDispatch">无需求表建任务</el-button>
        </div>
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
      <!-- 搜索：只查需求名称，只作用于当前 Tab（2026-09-28） -->
      <el-form :inline="true" size="small" class="tab-search">
        <el-form-item label="需求名称" label-width="70px">
          <el-input v-model="curKeyword" placeholder="输入需求名称" clearable style="width: 200px" />
        </el-form-item>
      </el-form>

        <el-table v-loading="closingLoading" :data="flt(closingList)" size="small" border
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
          <!-- 实际完成时间（2026-09-28）：任务级 real_finish_time，
               在开发人员提交完成时写入（组长关闭时不再改动）。 -->
          <el-table-column label="实际完成时间" width="160" align="center">
            <template slot-scope="scope">
              {{ parseTime(scope.row.realFinishTime, '{y}-{m}-{d} {h}:{i}') || '--' }}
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
      ⑦ 全部任务（2026-09-30）：**管理员专用**。

      没有权限标识 —— 页签靠 isAdmin 显示，后端也只用 isAdmin 卡（不占 sys_menu 的 perms）。
      用途：一眼看全 —— 所有任务的状态、每个任务下每道工序的状态，
      以及数据组的工序（数据组是自助式，工序挂在派发记录下、没有任务，单独一块列）。
    -->
    <div v-else-if="activeTab === 'adminAll'" key="tab-admin-all">
      <el-alert type="warning" :closable="false" show-icon style="margin-bottom:12px"
        title="仅管理员可见" />

      <div class="section-title">
        任务与工序
        <el-tag v-if="adminTasks.length" size="mini" type="success" effect="plain">
          {{ adminTasks.length }} 个任务
        </el-tag>
      </div>
      <el-table v-loading="adminLoading" :data="adminTasks" size="small" border>
        <el-table-column label="任务编号" prop="taskNo" width="140" align="center">
          <template slot-scope="scope">{{ scope.row.taskNo || '--' }}</template>
        </el-table-column>
        <el-table-column label="需求" prop="projectName" min-width="180" show-overflow-tooltip>
          <template slot-scope="scope">{{ scope.row.projectName || '--' }}</template>
        </el-table-column>
        <el-table-column label="支线" width="130" align="center">
          <template slot-scope="scope">
            <el-tag v-if="scope.row.lineType" size="mini" effect="plain">{{ lineLabel(scope.row.lineType) }}</el-tag>
            <span v-else>--</span>
          </template>
        </el-table-column>
        <el-table-column label="项目类型" width="100" align="center">
          <template slot-scope="scope">{{ scope.row.projectType || '--' }}</template>
        </el-table-column>
        <el-table-column label="分类" width="110" align="center">
          <template slot-scope="scope">{{ categoryLabel(scope.row.category) }}</template>
        </el-table-column>
        <el-table-column label="开发人员" width="120" align="center">
          <template slot-scope="scope">
            {{ scope.row.developUserNickName || scope.row.developUserName || '--' }}
          </template>
        </el-table-column>
        <el-table-column label="任务状态" width="100" align="center">
          <template slot-scope="scope">
            <el-tag size="mini" :type="taskStatusType(scope.row.taskStatus)">
              {{ taskStatusLabel(scope.row.taskStatus) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="期望完成时间" width="150" align="center">
          <template slot-scope="scope">
            {{ parseTime(scope.row.expectFinishTime, '{y}-{m}-{d} {h}:{i}') || '--' }}
          </template>
        </el-table-column>
        <el-table-column type="expand" label="工序">
          <template slot-scope="scope">
            <div class="task-process-wrap">
              <el-table :data="scope.row.processes || []" size="mini" border>
                <el-table-column label="过程" min-width="180">
                  <template slot-scope="s">{{ s.row.seqNo }}. {{ s.row.processName }}</template>
                </el-table-column>
                <el-table-column label="提交人" width="110" align="center">
                  <template slot-scope="s">{{ s.row.devUserName || '--' }}</template>
                </el-table-column>
                <el-table-column label="状态" width="100" align="center">
                  <template slot-scope="s">
                    <el-tag size="mini" :type="statusType(s.row.status)">{{ statusLabel(s.row.status) }}</el-tag>
                  </template>
                </el-table-column>
                <el-table-column label="开发完成时间" width="150" align="center">
                  <template slot-scope="s">
                    {{ parseTime(s.row.devFinishTime, '{y}-{m}-{d} {h}:{i}') || '--' }}
                  </template>
                </el-table-column>
                <el-table-column label="验收人" width="110" align="center">
                  <template slot-scope="s">{{ s.row.verifyName || '--' }}</template>
                </el-table-column>
                <el-table-column label="说明 / 意见" min-width="160" show-overflow-tooltip>
                  <template slot-scope="s">{{ s.row.verifyRemark || s.row.devRemark || '--' }}</template>
                </el-table-column>
              </el-table>
            </div>
          </template>
        </el-table-column>
      </el-table>
      <div v-if="!adminLoading && !adminTasks.length" class="empty-tip">当前没有任何任务</div>

      <div class="section-title" style="margin-top:18px">
        数据组工序
        <el-tag v-if="adminDataProcesses.length" size="mini" type="warning" effect="plain">
          {{ adminDataProcesses.length }} 道
        </el-tag>
      </div>
      <el-table v-if="adminDataProcesses.length" :data="adminDataProcesses" size="small" border>
        <el-table-column label="需求" prop="fileName" min-width="200" show-overflow-tooltip>
          <template slot-scope="scope">{{ scope.row.fileName || '--' }}</template>
        </el-table-column>
        <el-table-column label="工序" min-width="160">
          <template slot-scope="scope">{{ scope.row.seqNo }}. {{ scope.row.processName }}</template>
        </el-table-column>
        <el-table-column label="状态" width="100" align="center">
          <template slot-scope="scope">
            <el-tag size="mini" :type="statusType(scope.row.status)">{{ statusLabel(scope.row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="开发人员" width="110" align="center">
          <template slot-scope="scope">{{ scope.row.devUserName || '--' }}</template>
        </el-table-column>
        <el-table-column label="开发完成时间" width="150" align="center">
          <template slot-scope="scope">
            {{ parseTime(scope.row.devFinishTime, '{y}-{m}-{d} {h}:{i}') || '--' }}
          </template>
        </el-table-column>
      </el-table>
      <div v-else class="empty-tip">当前没有数据组工序</div>
    </div>

    <!--
      临时派单 · 选需求（S3.5 第 4 项 / 2026-09-22）。
      挑一个已归档的需求 → 进入「逐工序派人」（复用同一个弹窗）。
      临时派单没有组级 assign 记录，assignId 留空 —— 后端自己会去查本组那条。
    -->
    <el-dialog title="临时派单" :visible.sync="tempDispatchVisible" width="820px" append-to-body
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
            <el-button size="mini" type="primary" @click="pickTempFile(scope.row)">选择</el-button>
          </template>
        </el-table-column>
      </el-table>
      <div v-if="!tempLoading && !tempFiles.length" class="empty-tip">没有匹配的已归档需求</div>
    </el-dialog>

    <!--
      逐工序派人（S3.5 / 2026-09-22）。
      一个需求在本组可能有不止一条支线（工业化组就有两条），所以逐支线列出工序，
      每道工序一行：选开发人员 + 期望完成时间。提交时按支线分别调 /dispatch
    -->
    <el-dialog title="派发人员" :visible.sync="dispatchVisible" width="780px" append-to-body
      :close-on-click-modal="false">
      <el-form :model="dispatchForm" label-width="90px" size="small">
        <el-form-item label="需求">
          <span class="readonly-text">{{ dispatchForm.fileName || '--' }}</span>
          <span v-if="dispatchForm.reqCode" class="readonly-text">（{{ dispatchForm.reqCode }}）</span>
        </el-form-item>

        <!--
          施工单号（2026-09-30）：从「分类」下面挪到需求行下方。
          手工录入、**可选**，目前不做任何校验；仍只有系统线要填。
        -->
        <el-form-item v-if="isSystemGroup" label="施工单号">
          <el-input v-model="dispatchForm.orderNo" placeholder="可选" maxlength="64"
            style="width:220px" />
        </el-form-item>

        <!--
          任务编号预览（2026-09-30）：这次派下去会拿到什么号，先看一眼。
          前缀 —— 工业化线固定 IN；系统线按分类，箱盒贴 QS、其余 DS。
          流水号 —— 当天最大号 + 1，当天没有则 01。
          规则全在后端（buildNextTaskNo），前端不自己拼，免得两边漂移。
          两个组都看得到（工业化组固定 IN）。
        -->
        <el-form-item label="任务编号">
          <span class="next-no-preview">{{ nextNoPreview || '--' }}</span>
          <span class="tip-text" style="margin-left:10px">预览，实际编号以提交结果为准</span>
        </el-form-item>
        <!--
          项目类型 / 分类（2026-09-30）：**只有系统线要填**。
          分类决定任务编号前缀 —— 箱盒贴 QS，其余四种（通讯/社保/金融/其它）DS。
          工业化线的编号走 IN 前缀，与分类无关，所以不显示这两项。
        -->
        <template v-if="isSystemGroup">
          <!--
            项目类型 / 分类（2026-09-30）：单选圆框（原来是下拉对）。
            一直都是**必填**；提交前会校验，后端也会再挡一道。
          -->
          <el-form-item label="项目类型" required>
            <el-radio-group v-model="dispatchForm.projectType">
              <el-radio v-for="d in projectTypeOptions" :key="d.value" :label="d.value">
                {{ d.label }}
              </el-radio>
            </el-radio-group>
          </el-form-item>
          <el-form-item label="分类" required>
            <el-radio-group v-model="dispatchForm.category">
              <el-radio v-for="d in categoryOptions" :key="d.value" :label="d.value">
                {{ d.label }}
              </el-radio>
            </el-radio-group>
          </el-form-item>
        </template>
        <el-form-item v-for="line in dispatchForm.lines" :key="line.lineType" :label="line.label">
          <div v-if="!line.processes.length" class="tip-text">这条线没有工序定义</div>
          <div v-for="p in line.processes" :key="p.processCode" class="process-row">
            <span class="process-name">{{ p.processName }}</span>
            <!-- 串行：只有「当前可派」的那一道能选人，其余置灰 -->
            <el-select v-model="p.devUserId" placeholder="选开发人员" size="mini" style="width:170px"
              :disabled="!p.dispatchable">
              <el-option v-for="u in devUserOptions" :key="u.userId"
                :label="u.nickName || u.userName" :value="u.userId" />
            </el-select>
            <el-date-picker v-model="p.expectFinishTime" type="datetime" size="mini"
              value-format="yyyy-MM-dd HH:mm:ss" placeholder="期望完成时间" style="width:180px"
              :disabled="!p.dispatchable" />
            <el-tag v-if="p.needAttach === '1'" size="mini" type="warning" effect="plain">需附件</el-tag>
            <!--
              2026-09-30：已完成的工序显示「已完成」，不再笼统地打「已派」——
              派过但还没做完的才是「已派」。
            -->
            <el-tag v-if="p.finished" size="mini" type="success" effect="plain">已完成</el-tag>
            <el-tag v-else-if="p.dispatched" size="mini" type="warning" effect="plain">已派</el-tag>
            <el-tag v-else-if="!p.dispatchable" size="mini" type="info" effect="plain">需完成前置流程</el-tag>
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
        <!--
          数据组（2026-09-30）：不要附件、不要开发说明。

          数据组是自助式，活就是照着需求表改配置 —— 提交时没什么可交的，
          反倒需要**能拿到那张表**。所以这里换成「下载需求表」。
          其它线（系统 / 工业化）保持原样：附件与开发说明都还在。
        -->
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
            <el-input v-model="completeForm.remark" type="textarea" :rows="3" maxlength="500" show-word-limit
              placeholder="可选。会记入过程记录" />
          </el-form-item>
        </template>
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
            已提交/已完成的过程保留在原人员名下。<br>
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
            <!--
              2026-10-08：系统组派发看汇总时不给「过程 / 状态」——
              这两个是工序级的东西，系统组派发在待我验收里已改成按工序直接验收，
              汇总里再列一遍反而冗；工业化组保留（四道工序要对照看）。
            -->
            <el-table-column v-if="isIndustrialDispatcher" label="过程" min-width="180">
              <template slot-scope="scope">{{ scope.row.seqNo }}. {{ scope.row.processName }}</template>
            </el-table-column>
            <el-table-column v-if="isIndustrialDispatcher" label="状态" width="80" align="center">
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

  </div>
</template>

<script>
import { listMyTasks, completeProcess, myDispatcherTasks, verifyProcess, reassignReqStaff, reworkReqLine,
  getReqReport, downloadReqReportBlob, downloadProcessAttachBlob } from '@/api/fileversion/mytask'
import { listDevUsers, assignReqStaff, listReqProcess } from '@/api/fileversion/reqcenter'
// S4 待结单页（2026-09-22）：与「开发任务」页共用同一套任务查询
// S3.5 逐工序派人（2026-09-22）：待派发清单 + 按工序派人 + 工序定义
import { listDevTask, pendingDispatch, dispatchTasks, processDefs, pendingUpperVerify, closeDevTask, searchFiles, myDevTasks, reassignProcess, downloadTaskAttachZip, adminAllTasks, nextTaskNo, closeGroupLines } from '@/api/fileversion/devtask'
// 数据组「提交完成」里下载需求表（2026-09-30）
import { downloadFile } from '@/api/fileversion/file'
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
    { lineType: 'industrial_dev', label: '工业化·开发' },
    { lineType: 'industrial_test', label: '工业化·测试' }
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

/*
  项目类型 / 分类（2026-09-30）—— **直接写死在前端**。

  分类决定任务编号前缀：BOXLABEL → QS，其余四种 → DS（后端的 buildNextTaskNo）。
  原先打算走字典 dev_project_type / dev_task_category，但这两个清单很少变，
  写死省一次请求、也少一层依赖；将来真需要后台可配再换回字典。

  ⚠ value 必须与后端 / 库里已有数据对得上，改这里要连后端一起看。
*/
const PROJECT_TYPES = [
  { value: 'A', label: 'A 类项目' },
  { value: 'B', label: 'B 类项目' },
  { value: 'C', label: 'C 类项目' },
  { value: 'D', label: 'D 类项目' }
]
const TASK_CATEGORIES = [
  { value: 'COMM', label: '通讯项目' },
  { value: 'SOCIAL', label: '社保项目' },
  { value: 'FINANCE', label: '金融项目' },
  { value: 'BOXLABEL', label: '箱盒贴' },
  { value: 'OTHER', label: '其它' }
]

export default {
  name: 'MyTask',
  data() {
    return {
      loading: false,
      list: [],
      // 单层标签的当前项：过程状态（'0'/'1'/'2'/'all'）或功能页（'verify'/'pendingAssign'/'devAssign'）
      activeTab: '0',
      // 每个 Tab 各持一份搜索关键词（2026-09-28）。key = activeTab。
      queryMap: {},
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
      dispatchForm: { fileId: '', assignId: '', fileName: '', reqCode: '', groupCode: '', projectType: '', category: '', orderNo: '', lines: [], remark: '' },
      // 项目类型（A/B/C/D）/ 分类（COMM/SOCIAL/FINANCE/BOXLABEL/OTHER）—— 写死在前端
      projectTypeOptions: PROJECT_TYPES,
      categoryOptions: TASK_CATEGORIES,
      // 任务编号预览（2026-09-30）：打开弹窗时拉一次，改分类时刷新
      nextNoPreview: '',
      // 管理员专用视图（2026-09-30）
      adminLoading: false,
      adminTasks: [],
      adminDataProcesses: [],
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
      completeForm: { processId: null, fileId: null, fileName: '', processName: '', needAttach: '0', lineType: '', remark: '' },
      // 数据组下载需求表时的按钮 loading（2026-09-30）
      reqDownloading: false
    }
  },
  computed: {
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
    /** S10：当前是不是数据组的工序版页签 —— 决定表格里藏掉「任务编号/线路/过程」三列 */
    /**
     * 数据组的「提交完成」弹窗（2026-09-30）。
     * <p>
     * 数据组的活是照需求表改配置，提交时**不需要交东西** ——
     * 所以那个弹窗里不要附件、不要开发说明，换成「下载需求表」。
     */
    isDataComplete() {
      return this.completeForm.lineType === 'data'
    },
    isDataTab() {
      return this.activeTab === 'dataTodo' || this.activeTab === 'dataDone'
    },
    /**
     * 派发人员：验收（验收工序 + 关闭任务）。
     * <p>
     * 2026-09-29：原先还测 {@code assign:team}（开发组派发组长）——
     * 那个权限点已随开发组层删除。现在「待我验收」与「关闭任务」都归各组派发人员：
     * 验收挂 {@code dev:verify}，关闭任务挂 {@code assign:staff}（见后端 close 接口）。
     */
    canVerify() {
      return checkPermi(['system:file:dev:verify']) || checkPermi(['system:file:assign:staff'])
    },
    /**
     * 是不是管理员（2026-09-30）。
     * <p>
     * 「全部任务」页签只给管理员看 —— 该页签**没有权限标识**，
     * 前端靠这一条显示，后端也只用 {@code SecurityUtils.isAdmin()} 卡。
     */
    isAdmin() {
      return (this.$store.getters.roles || []).indexOf('admin') >= 0
    },
    /**
     * 当前这批派发是不是系统组（决定要不要填项目类型 / 分类）。
     * <p>
     * 2026-09-30：只有系统线要填 —— 它的任务编号由分类决定（箱盒贴 QS、其余 DS）；
     * 工业化线的编号走 IN 前缀，与分类无关，所以不显示这两个下拉。
     */
    isSystemGroup() {
      return (this.dispatchForm.groupCode || 'system') === 'system'
    },
    /** 各组派发人员：派人 */
    canAssignStaff() {
      return checkPermi(['system:file:assign:staff'])
    },
    /** 能否看「待结单」（S4）：开发任务台账的查看权限 */
    canDevTask() {
      return checkPermi(['system:file:task:list'])
    },
    /**
     * 平铺后的全部标签（2026-09-20）。
     * <p>
     * 按权限动态组装：普通开发人员只看得到前四个过程标签；
     * 派发人员额外看到与自己有关的那几个，彼此不重合。
     */
    /**
     * 当前 Tab 的搜索关键词（2026-09-28）。
     * 每 Tab 一份，切 Tab 不串味。模板要 v-model 它，所以必须有 setter。
     */
    curKeyword: {
      get() {
        return this.queryMap[this.activeTab] || ''
      },
      set(v) {
        this.$set(this.queryMap, this.activeTab, v)
      }
    },
    /**
     * 过程类表格的行（2026-09-28）。
     * <p>
     * 在「按需求名称过滤」的基础上，对**待完成**页签再按期望完成时间升序排一次 ——
     * 这个池子会随时插入加急任务，光按创建时间排看不出谁先到期。
     * 没设期望时间（空值）的排最后。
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
        tabs.push({ name: 'pendingAssign', label: '待分派' })
      }
      /*
       * S4 待结单（2026-09-22）：未结单任务的集中视图。
       *
       * 2026-09-29：**暂时隐藏**（用户要求）。
       * 这个页签原本是给「开发组派发组长」看的，那一层已经去掉；
       * 任务收尾现在在「待我验收」里做（完成 / 关闭任务），集中视图暂时用不上。
       * 代码全部保留（模板、查询、超时飘红都在），要恢复把下面三行放开即可。
       */
      // if (this.canDevTask) {
      //   tabs.push({ name: 'closing', label: '待结单' })
      // }
      // T25 临时派单（2026-09-29）：下放给各组派发人员
      // （原先还有开发组派发组长，已随开发组层删除）
      if (this.canAssignStaff) {
        tabs.push({ name: 'rework', label: '临时派单' })
      }
      // 管理员专用：全部任务 / 全部工序 / 数据组工序（2026-09-30；无权限标识）
      if (this.isAdmin) {
        tabs.push({ name: 'adminAll', label: '全部任务' })
      }
      return tabs
    },
    /** 当前标签是不是「过程清单」那四个之一 */
    isProcessTab() {
      return ['0', '1', '2', 'all', 'dataTodo', 'dataDone'].indexOf(this.activeTab) >= 0
    },
    /**
     * 当前登录人是不是（含）工业化组派发人员（2026-10-08）。
     *
     * 决定「待我验收」用哪套表格：
     *   工业化组 → 原本的任务级表格（四道工序要展开看，任务级视图才看得出整条线）；
     *   其余（系统组 / 数据组）→ 平铺的工序级表格。
     *
     * groupCode 取值见 DevGroupEnum：system / data / industrial。
     * 同时管多个组时，只要沾工业化组就走原表格 —— 保守，宁可多看一眼展开行。
     */
    isIndustrialDispatcher() {
      return (this.myGroups || []).some(g => (g.groupCode || '') === 'industrial')
    },
    /**
     * 「待我验收」的工序行（2026-10-08）。
     *
     * 只给系统组 / 数据组用：把每道工序平铺成一行，
     * 任务层只负责提供上下文（任务编号 / 需求 / 支线），
     * 派发人员真正要动的是工序本身（通过 / 退回），不必先展开任务。
     */
    upperVerifyProcessRows() {
      const out = []
      ;(this.upperVerifyTasks || []).forEach(t => {
        const ps = t.processes || []
        // 表格平铺后，行上的操作（关闭任务）拿不到任务层的 processes，
        // 所以把「该任务还有没有未完结工序」预先算好带在每行上。
        //
        // 2026-10-08：以后端的 lineAllDone 为准 —— 它按**支线定义**逐道比对，
        // 没派出去的工序也算未完成。只看下面这几行会把「只派了一道」的
        // 工业化·开发线误判成已完成（那条线一共四道工序）。
        const unfinished = (typeof t.lineAllDone === 'boolean')
          ? !t.lineAllDone
          : ps.some(p => String(p.status) !== '2' && String(p.status) !== '9')
        ps.forEach(p => {
          out.push(Object.assign({}, p, {
            taskId: t.taskId,
            taskNo: t.taskNo,
            projectName: t.projectName,
            lineType: p.lineType || t.lineType,
            taskUnfinished: unfinished
          }))
        })
      })
      return out
    }
  },
  watch: {
    /**
     * 分类变了 → 刷新任务编号预览（2026-09-30）。
     * <p>
     * 箱盒贴会从 DS 变成 QS —— 用户在点「派发」之前就该看到这个变化。
     */
    'dispatchForm.category'() {
      this.loadNextNoPreview()
    }
  },
  created() {
    // 落在第一个可用标签上 —— 纯派发人员没有过程标签，不能默认 '0'
    const tabs = this.allTabs
    this.activeTab = tabs.length ? tabs[0].name : '0'
    // ── 调试日志（2026-09-20）─────────────────────────────
    // 用途：排查「我的任务」页派发相关的问题（待派人 / 派人弹窗）。
    // 排查结束后可整块删除；正文检索 "[MyTask" 即可定位全部日志。
    this.getList()
    // 派发待办只有派发人员需要。普通开发人员调 /req/dispatcher/tasks 会被 403，
    // 页面右上角弹「当前操作没有权限」—— 虽然不影响使用，但很吓人（2026-09-22 修）
    if (this.canVerify || this.canAssignStaff) {
      this.getDispatcherTasks()
    }
    // S4 待结单：只有任务查看权限的用户，第一个标签可能就落在「待结单」
    if (this.activeTab === 'closing') {
      this.getClosingTasks()
    }
    /*
     * S3.5 待派发：**不在这里查**（2026-09-30 修）。
     *
     * 它依赖 myGroups，而 myGroups 要等 getDispatcherTasks 回来才赋值 ——
     * 两件事并发发出去时，这里拿到的 myGroups 还是空的，
     * getPendingDispatch 会直接 return 并把 dispatchList 置空。
     * 改由 getDispatcherTasks 的回调在拿到 myGroups 之后再触发。
     */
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
    }
    document.addEventListener('click', this.logClickHandler, true)
    this.dumpOverlay('mounted')
  },
  beforeDestroy() {
    if (this.logClickHandler) {
      document.removeEventListener('click', this.logClickHandler, true)
    }
  },
  methods: {
    /*
     * 下面四个是**方法**，必须放在 methods 里（2026-09-28 修）。
     * 第一版误把它们放进了 computed —— 那样 expectTime 会变成计算属性，
     * 模板里 this.expectTime(a) 就成了「调用一个值的返回值」，
     * 直接报 TypeError: _this.expectTime is not a function。
     */
    /** 期望完成时间的时间戳；没设或解析不出时返回 null */
    expectTime(row) {
      if (!row || !row.expectFinishTime) {
        return null
      }
      const t = new Date(String(row.expectFinishTime).replace(/-/g, '/').replace('T', ' '))
      return isNaN(t.getTime()) ? null : t.getTime()
    },
    /** 是否已超期：只在「待完成」页签判、且期望时间早于此刻 */
    isOverdue(row) {
      if (String(this.activeTab) !== '0') {
        return false
      }
      const t = this.expectTime(row)
      return t !== null && t < Date.now()
    },
    /** 超期行整行标红（2026-09-28） */
    rowClassName({ row }) {
      return this.isOverdue(row) ? 'overdue-row' : ''
    },
    /**
     * 超期行的单元格标红 —— **状态列与操作列除外**。
     * 那两处不该被染红：状态标签本身有配色（「待完成」那个 tag），
     * 操作列的按钮也要保持原有的可辨识度。
     */
    cellClassName({ row, column }) {
      if (!this.isOverdue(row)) {
        return ''
      }
      const label = column && column.label
      if (label === '操作' || label === '状态') {
        return ''
      }
      return 'overdue-cell'
    },
    /**
     * 按当前 Tab 的关键词过滤行（2026-09-28）。
     * 前端过滤：这些 Tab 的数据本来就是全量拉取后在前端分组的，
     * 没必要为此改后端接口。搜索只在当前 Tab 的数据内生效，不跨状态。
     */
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
        }).catch(err => {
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
        //
        // ⚠ 展开时必须**再按过程自己的状态筛一道**（2026-09-28 修）。
        // 后端 SQL 用的是 exists(任务下**存在**某状态的过程) —— 那是在**任务级**命中，
        // 而返回的 processes 是**该任务的全部过程**。
        // 工业化线一个任务下有多道过程，少了这道筛选就会出现：
        //   一道过程进入待验收 → 同任务其余过程全部冒到「待验收」列表里
        //   （状态列显示是对的，只是不该出现在这个池子里）。
        const st = String(this.activeTab)
        const filterByProcessStatus = st === '0' || st === '1' || st === '2'
        const tasks = res.data || []
        const rows = []
        tasks.forEach(t => {
          (t.processes || []).forEach(p => {
            if (filterByProcessStatus && String(p.status) !== st) {
              return
            }
            rows.push(Object.assign({}, p, {
              taskId: t.taskId,
              taskNo: t.taskNo,
              taskStatus: t.taskStatus,
              fileName: t.projectName,
              lineType: p.lineType || t.lineType,
              // 期望完成时间挂在**任务**上，过程行自己没有这个字段，
              // 所以展开时得一并带下来（2026-09-28 加列用）。
              expectFinishTime: t.expectFinishTime
            }))
          })
        })
        this.list = rows
      }).catch((err) => {
        this.list = []
      }).finally(() => {
        this.loading = false
      })
    },
    /** 切换标签：过程标签重查；派发类标签的数据在 getDispatcherTasks 里已加载 */
    handleTabChange(tab) {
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
      // 管理员视图：进来才查（2026-09-30）
      if (this.activeTab === 'adminAll') {
        this.getAdminAll()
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
      }).catch((err) => {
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
     * 是不是工业化组（2026-10-08）。
     * <p>
     * 「不再派发」只对工业化组有意义 —— 它才有「这条支线不用做」的可能；
     * 系统线只有一条支线、永远要派，给它这按钮只会诱发误操作。
     */
    isIndustrialGroup(row) {
      return ((row && row.groupCode) || '') === 'industrial'
    },
    /**
     * 「不再派发」该不该显示（2026-10-08）。
     * <p>
     * 这个按钮只收口**还没动过的**支线（没开工、也没收口过）。
     * 本组支线已经全有任务 → 没得收 → 隐藏。
     * <p>
     * 判断用 {@code dispatchedLines}（已建任务的支线，逗号分隔）——
     * 它同时盖住了「已开工」与「已收口」两种，所以只需比个数。
     */
    canCloseGroupLines(row) {
      if (!this.isIndustrialGroup(row)) {
        return false
      }
      const done = (row.dispatchedLines || '').split(',').map(s => s.trim()).filter(s => s)
      const all = (GROUP_LINES[row.groupCode] || []).map(l => l.lineType)
      return all.length > 0 && done.length < all.length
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
      /*
       * 2026-09-30 改：**不再按「已派过」把整条支线滤掉**。
       *
       * 原来派过的支线就整个从弹窗里消失（S3.5 那会儿一条线只需派一次）。
       * 串行派发之后，已派过的支线还可能有**下一道工序**要派 ——
       * 滤掉它就等于下一道没地方可派（实测就是这样：工业化开发支线派完第一道后，
       * 弹窗里再也找不到它）。
       *
       * 改成全部支线都列出来，由每道工序的 dispatchable 标记决定能不能选：
       * 已派过的工序显示「已派」，前序没做完的显示「需前序完成」并置灰。
       */
      this.dispatchForm = {
        fileId: row.fileId,
        assignId: row.assignId,
        fileName: row.fileName,
        reqCode: row.reqCode,
        groupCode: groupCode,
        lines: defs.map(l => ({ lineType: l.lineType, label: l.label, processes: [] })),
        remark: ''
      }
      this.dispatchVisible = true
      this.loadDevUsers(groupCode)
      this.dispatchForm.lines.forEach(line => this.loadProcessDefs(line, row.fileId))
      // 编号预览：打开时先拉一次（此时还没选分类 → 默认 DS / 工业化线 IN）
      this.loadNextNoPreview()
    },
    /**
     * 无需求表建任务（2026-10-08）。
     * <p>
     * 手上没有需求表时（口头派的活、临时加塞的活）也要能把任务建出来。
     * 复用「逐工序派人」弹窗，只是 {@code fileId} / {@code assignId} 留空；
     * 无需求表时后端**不做工序串行校验**，这条线的工序可以一次全建出来。
     */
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
        groupCode: groups[0].groupCode,
        // 不过滤支线：两条都要能选
        dispatchedLines: ''
      })
    },
    /**
     * 不再派发（2026-09-30；2026-10-08 改标题、限定工业化组）。
     * <p>
     * 把本组还没派过的支线一次性收口 —— 有些需求走到「工业化开发」就结束了，
     * 不需要 PPT 测试；那条支线永远不派，需求就会一直赖在待分派里。
     * 收口后要回来继续做，走「临时派单」或对该任务「返工」。
     */
    handleCloseGroupLines(row) {
      const groupCode = row.groupCode || (this.myGroups[0] && this.myGroups[0].groupCode) || ''
      if (!groupCode) {
        this.$message.warning('拿不到组信息，无法收口')
        return
      }
      this.$modal.confirm(
        '确认「不再派发」？\n\n',
        '不再派发', { type: 'warning', confirmButtonText: '确定收口' }
      ).then(() => closeGroupLines({ fileId: row.fileId, groupCode: groupCode }))
        .then(res => {
          this.$modal.msgSuccess((res && res.msg) || '已收口')
          this.getPendingDispatch()
          this.getDispatcherTasks()
        })
        .catch(() => {})
    },
    /**
     * 预览这次派发会拿到的任务编号（2026-09-30）。
     * <p>
     * 规则全在后端（buildNextTaskNo），前端只负责显示 ——
     * 前缀：工业化线固定 {@code IN}，其余按分类（箱盒贴 {@code QS}、其它 {@code DS}）；
     * 流水号：当天最大号 + 1，当天没有就是 {@code 01}。
     * 工业化组有两条支线，取第一条问（两条的前缀都是 IN）。
     */
    loadNextNoPreview() {
      const f = this.dispatchForm
      const line = (f.lines && f.lines.length) ? f.lines[0].lineType : null
      if (!line) {
        this.nextNoPreview = ''
        return
      }
      nextTaskNo(f.category || null, line).then(res => {
        this.nextNoPreview = (res && res.taskNo) || ''
      }).catch(() => {
        this.nextNoPreview = ''
      })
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
      }).catch((err) => {
        this.upperVerifyTasks = []
        this.upperVerifyLoading = false
      })
    },
    /**
     * 任务下是否还有未完结的工序（2026-09-28）。
     * <p>
     * 2026-09-29 起它不再用来「置灰关闭按钮」，而是决定按钮的**性质**：
     * 有未完结工序 → 显示「强行关闭」（红色）+ 二次确认；
     * 否则就是普通的「关闭任务」。
     */
    hasUnfinishedProcess(row) {
      // 工序级表格（2026-10-08）传进来的是单道工序行：它身上没有 processes，
      // 用平铺时预先算好的 taskUnfinished。
      if (row && typeof row.taskUnfinished === 'boolean') {
        return row.taskUnfinished
      }
      /*
       * 任务行（工业化组那张表）：以后端给的 lineAllDone 为准（2026-10-08）。
       *
       * 它按**支线定义**逐道比对，**没派出去的工序也算未完成** ——
       * 只看 processes 里已有的几行是不够的：工业化·开发线一共四道工序，
       * 只派了一道并做完时，那一道是 '2'，但这条线离完成还差三道，
       * 关它属于「强行收口」，提示不能报成「已全部验收通过」。
       */
      if (row && typeof row.lineAllDone === 'boolean') {
        return !row.lineAllDone
      }
      // 兜底：拿不到标记（支线编码认不出等）时，按已有的工序行判。
      const ps = row && row.processes
      if (!ps || !ps.length) {
        return false
      }
      return ps.some(p => String(p.status) !== '2' && String(p.status) !== '9')
    },
    /** 打包下载该任务的全部工序附件（2026-09-28） */
    handleDownloadTaskAttach(row) {
      downloadTaskAttachZip(row.taskId).then(res => {
        const blob = res instanceof Blob ? res : new Blob([res])
        if (!blob || blob.size === 0) {
          this.$message.error('没有可下载的附件')
          return
        }
        const url = window.URL.createObjectURL(blob)
        const link = document.createElement('a')
        link.href = url
        link.download = '任务附件-' + row.taskId + '.zip'
        document.body.appendChild(link)
        link.click()
        document.body.removeChild(link)
        window.URL.revokeObjectURL(url)
      }).catch(() => {})
    },
    /**
     * 完成（2026-09-29）。
     * <p>
     * **只有工业化组那张任务级表格用**（系统组那张改成工序级后没有这个按钮了）。
     * <p>
     * 任务下还有未完结的工序 → 后端把它们一并置为「已完成」，再把任务关掉；
     * 工序都已验收完 → 等价于普通关闭（这时任务已自动结单，一般不会出现在列表里）。
     * 与「关闭任务」的区别：这个是**活算干完了**，那个是**没干完但要收口**。
     */
    handleFinishTask(row) {
      const unfinished = this.hasUnfinishedProcess(row)
      const msg = unfinished
        ? '任务「' + (row.taskNo || '') + '」还有未完成的工序。\n确认把未完成的工序一并标记为「已完成」，并关闭任务？'
        : '确认完成并关闭任务「' + (row.taskNo || '') + '」？'
      this.$modal.confirm(msg, '完成', {
        type: 'info',
        confirmButtonText: '确定完成'
      })
        .then(() => closeDevTask({ taskId: row.taskId, finishAll: true }))
        .then(() => {
          this.$modal.msgSuccess('任务已完成')
          this.getUpperVerifyTasks()
          this.getDispatcherTasks()
        })
        .catch(() => {})
    },
    /**
     * 关闭任务（2026-09-29）。
     * <p>
     * **未完工的工序一并置为「已作废」**（后端做），并写一条需求级日志说明是强行关闭。
     * 工序已全部验收完时就是普通关闭（这时任务通常已自动结单，不会出现在列表里）。
     * <p>
     * 关闭后后端走统一收口：所有已派的组都完成 → 需求 50 → 60。
     */
    handleCloseTask(row) {
      const unfinished = this.hasUnfinishedProcess(row)
      const msg = unfinished
        ? '任务「' + (row.taskNo || '') + '」还有未完成的部分。\n关闭任务会作废并记入时间线。确认继续？'
        : '确认关闭任务「' + (row.taskNo || '') + '」？该任务已全部验收通过。'
      this.$modal.confirm(msg, '关闭任务', {
        type: 'warning',
        confirmButtonText: '确定关闭'
      })
        .then(() => closeDevTask({ taskId: row.taskId, force: unfinished }))
        .then(() => {
          this.$modal.msgSuccess(unfinished ? '已关闭，未完成部分已作废' : '任务已结单')
          this.getUpperVerifyTasks()
          this.getDispatcherTasks()
        })
        .catch(() => {})
    },
    /**
     * 取某支线的工序定义，铺成「每道工序一行」的待填项（2026-09-30 带可派标记）。
     * <p>
     * 工序是**串行**的：只有「前面每道都已完结」的那一道能选人，
     * 其余置灰。判定由后端给（与派发时的校验同源），前端不自己算顺序。
     */
    loadProcessDefs(line, fileId) {
      processDefs(line.lineType, fileId).then(res => {
        const defs = res.data || []
        line.processes = defs.map(d => ({
          processCode: d.processCode,
          processName: d.processName,
          needAttach: d.needAttach,
          dispatched: !!d.dispatched,
          finished: !!d.finished,
          dispatchable: !!d.dispatchable,
          devUserId: null,
          expectFinishTime: ''
        }))
      }).catch(err => {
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
      // 系统线必填（后端也会校验，这里先挡一道，省得白跑一次）
      if (this.isSystemGroup) {
        if (!f.projectType) {
          this.$message.warning('请选择项目类型（A/B/C/D 类）')
          return
        }
        if (!f.category) {
          this.$message.warning('请选择分类（通讯/社保/金融/箱盒贴/其它）')
          return
        }
      }
      const jobs = []
      for (const line of f.lines) {
        /*
         * 工序串行（2026-09-30）：只派**当前可派**的那一道，没有可派的就跳过这条线。
         * 原来是「要么全派，要么不派」—— 串行之后一次只能派一道，
         * 其余工序的选人框已置灰，填了也不会被提交。
         */
        const picked = (line.processes || []).filter(p => p.dispatchable && p.devUserId)
        if (!picked.length) {
          continue
        }
        jobs.push({ lineType: line.lineType, items: picked })
      }
      if (!jobs.length) {
        this.$message.warning('至少给一道当前可派的工序指定开发人员')
        return
      }
      this.dispatchSubmitting = true
      Promise.all(jobs.map(j => dispatchTasks({
        fileId: f.fileId,
        assignId: f.assignId,
        lineType: j.lineType,
        // 项目类型 / 分类：仅系统线有值（工业化线留空，由后端忽略）
        projectType: f.projectType || null,
        category: f.category || null,
        // 施工单号：可选，留空就传 null（后端原样落到 order_no）
        orderNo: f.orderNo || null,
        remark: f.remark,
        items: j.items.map(p => ({
          processCode: p.processCode,
          devUserId: p.devUserId,
          expectFinishTime: p.expectFinishTime || null
        }))
      }))).then(() => {
        this.dispatchSubmitting = false
        this.dispatchVisible = false
        this.$modal.msgSuccess('已派发并生成任务')
        this.getPendingDispatch()
        this.getDispatcherTasks()
      }).catch((err) => {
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
      listDevTask({ statusIn: '20,30', pageNum: 1, pageSize: 200 }).then(res => {
        // RuoYi 分页列表返回 rows+total；无分页时退化为 data
        this.closingList = res.rows || res.data || []
        this.closingLoading = false
      }).catch((err) => {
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
        /*
         * 2026-09-30 修：待分派列表**必须在这里**查，不能放在 created 里并发发。
         *
         * getPendingDispatch 是按 myGroups 逐组查的，而 myGroups 在上一行才有值。
         * 之前 created 里也调了一次，那次 myGroups 是空的 ——
         * getPendingDispatch 直接 return 并把 dispatchList 置空，
         * 表现为「进入待分派页签没有条目，刷新一下才有」。
         */
        if (this.activeTab === 'pendingAssign') {
          this.getPendingDispatch()
        }
      }).catch((err) => {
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
      if (!row.groupCode) {
      }
      this.staffForm = {
        fileId: row.fileId,
        fileName: row.fileName,
        groupCode: groupCode,
        lines: [],
        remark: ''
      }
      this.staffVisible = true
      this.dumpOverlay('open-staff-dialog')
      this.onStaffGroupChange(groupCode)
    },
    /** 按组重建选人行并加载该组开发人员（界面上已无切换入口） */
    onStaffGroupChange(groupCode) {
      const defs = GROUP_LINES[groupCode] || []
      if (!defs.length) {
      }
      this.staffForm.lines = defs.map(l => ({
        lineType: l.lineType,
        label: l.label,
        devUserId: null
      }))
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
    /** 提交派人（可一次派多条支线、各派不同的人） */
    submitStaff() {
      const lines = this.staffForm.lines || []
      if (!lines.length) {
        this.$message.warning('请选择开发组')
        return
      }
      const missing = lines.find(l => !l.devUserId)
      if (missing) {
        this.$message.warning('请为「' + missing.label + '」选择开发人员')
        return
      }
      this.staffSubmitting = true
      assignReqStaff(
        this.staffForm.fileId,
        lines.map(l => l.lineType),
        lines.map(l => l.devUserId),
        this.staffForm.remark
      ).then((res) => {
        this.$modal.msgSuccess('派发成功')
        this.staffVisible = false
        this.getDispatcherTasks()
      }).catch((err) => {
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
      if (!row.processId) {
        return
      }
      this.reassignForm = {
        processId: row.processId,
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
      if (!f.newDevUserId) {
        this.$message.warning('请选择新的开发人员')
        return
      }
      if (f.newDevUserId === f.oldDevUserId) {
        this.$message.warning('新人员与当前人员是同一个人，无需更换')
        return
      }
      // 2026-09-23：粒度下沉到工序后，这里只改这一道工序（原来是一整条线一起转）。
      this.$modal.confirm('确认把这道工序改派给新的人员？')
        .then(() => {
          this.reassignSubmitting = true
          // 2026-09-23：改走工序粒度的换人接口（原来按 assignId 换，
          // 但新任务体系没有 sys_file_assign 记录，那条路走不通）。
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

    /* ---------- 报告汇总（T26，2026-09-21） ---------- */

    /**
     * 管理员专用：全部任务 + 每个任务的工序 + 数据组工序（2026-09-30）。
     * <p>
     * 后端不挂权限标识，靠 {@code SecurityUtils.isAdmin()} 卡 ——
     * 非管理员会收到「仅管理员可见」，这里就显示空。
     */
    getAdminAll() {
      this.adminLoading = true
      adminAllTasks().then(res => {
        const d = res.data || {}
        this.adminTasks = d.tasks || []
        this.adminDataProcesses = d.dataProcesses || []
        this.adminLoading = false
      }).catch(() => {
        this.adminTasks = []
        this.adminDataProcesses = []
        this.adminLoading = false
      })
    },
    /** 分类码 → 中文（与写死的 TASK_CATEGORIES 同源） */
    categoryLabel(code) {
      const hit = TASK_CATEGORIES.find(c => c.value === code)
      return hit ? hit.label : (code || '--')
    },
    /** 任务状态码 → 中文 */
    taskStatusLabel(s) {
      return { '10': '待派发', '20': '进行中', '30': '待结单', '40': '已结单' }[s] || s || '--'
    },
    /** 任务状态的标签配色 */
    taskStatusType(s) {
      return { '10': 'info', '20': 'primary', '30': 'warning', '40': 'success' }[s] || 'info'
    },
    /**
     * 打开报告汇总。
     * <p>
     * 入参可能是**工序行**（{@code FileDevProcess}：带 fileId + taskId），
     * 也可能是**任务行**（{@code SysDevTask}：带 sourceFileId + taskId）——
     * 2026-09-29 汇总按钮从工序行移到任务行，两种都兼容。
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
    /**
     * 打包下载附件。
     * <p>
     * 2026-09-29：汇总只显示一个任务，下载范围也要跟上 ——
     * 有 taskId 就按任务打包（与任务卡片上的「打包下载」同一个接口），
     * 否则仍是整个需求（历史调用）。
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
     * 后端出错时回的是 JSON（不是 zip/附件），别把错误信息当文件存下来 ——
     * 那种「下载了个 200 字节的坏文件」最难查。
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

    /* ---------- 临时派单 / 返工（T25，2026-09-21） ---------- */

    /**
     * 打开返工弹窗。
     * <p>
     * 顺带取两样东西：这条线自己的过程清单（选返工点用）与该组可选人员。
     * 过程清单接口返回的是**整个需求**的过程（跨线），所以按 assignId 过滤一道。
     */
    handleOpenRework(row) {
      if (!row.assignId) {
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
        if (!mine.length) {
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
      this.$modal.confirm('确认发起临时派单？将从「' + ((fromP && fromP.processName) || '第一个过程')
        + '」重做，主线回到开发中；原记录会保留。').then(() => {
        this.reworkSubmitting = true
        return reworkReqLine(f.assignId, f.fromProcessId, f.newDevUserId, f.remark)
      }).then((res) => {
        this.$modal.msgSuccess((res && res.msg) || '已发起临时派单')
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

    /* ---------- 组名标签（模板多处在用） ---------- */

    groupLabel(code) {
      return GROUP_LABELS[code] || code || '--'
    },
    /** 一级验收：组派发人员验收过程 */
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
    /* ---------- 调试辅助（2026-09-20，排查完可整块删除） ---------- */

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
        fileId: row.fileId,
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
    /**
     * 数据组：下载该需求当前版本的文件（2026-09-30）。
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

/* 任务编号预览（2026-09-30）：等宽字体更像个号，主色加粗醒目 */
.my-task .next-no-preview {
  font-family: Consolas, Menlo, Monaco, monospace;
  font-size: 15px;
  font-weight: 600;
  color: #004DA3;
  letter-spacing: .5px;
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
/* 搜索栏（2026-09-28） */
.tab-search {
  margin: 4px 0 8px 0;
}

/* 超期行标红（2026-09-28）：期望完成时间早于当前时间的「待完成」行，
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
/* 任务展开行：工序明细（2026-09-28）。
   浅底 + 缩进，让嵌套表与主行区分开，一眼看出是「展开的明细」而不是同级数据。 */
.my-task .task-process-wrap {
  padding: 8px 16px;
  background: #fafafa;
}

/* 展开箭头放大、着色（2026-09-28）。
   Element 默认那个小三角太不显眼 —— 组长进这个页面要做的事
   就是展开找工序、逐个退回，入口必须一眼能看到。 */
.my-task .el-table__expand-icon {
  font-size: 18px;
  color: #409EFF;
}
.my-task .el-table__expand-icon:hover {
  color: #66b1ff;
}

/* 操作列不换行、不省略（2026-10-08）。
   Element 的 .cell 默认带 overflow:hidden + text-overflow:ellipsis，
   列宽固定不够时按钮会被压成省略号（看到半个字加省略号）。
   配合列上的 min-width（按内容撑开）就能让按钮完整显示。 */
.my-task .op-col ::v-deep .cell {
  white-space: nowrap;
}
</style>
