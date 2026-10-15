<template>
  <div class="app-container my-task">
    <!--
      单层标签（2026-09-20 二次整理）：
        待完成 / 待验收 / 已完成 / 全部   —— 开发人员的过程清单（有 dev:finish 才显示）
        待我验收                           —— 派发人员（一级验过程 / 二级验整线）
        待派人 / 开发组派发                —— 派发人员
    -->
    <el-tabs v-model="activeTab" @tab-click="handleTabChange">
      <el-tab-pane v-for="t in allTabs" :key="t.name" :label="t.label" :name="t.name" />
    </el-tabs>

    <!-- ② 待我验收：派发人员 -->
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
          2026-10-15：数量改为**与实际渲染的行数同源**（见 upperVerifyDisplayCount）。
          原先直接用接口原始条数 upperVerifyTasks.length ——
          页面按新口径过滤掉「没有待验收工序」的任务后，
          会出现「标题写 8 个任务、页面上却一行都没有」的自相矛盾。
        -->
        <el-tag v-if="upperVerifyDisplayCount" size="mini" type="success" effect="plain">
          {{ upperVerifyDisplayCount }} 个任务
        </el-tag>
      </div>

      <!--
        2026-10-15：本站签改**并列两张表** —— 工业化组一张、系统组一张。
      -->
      <div v-if="flt(upperVerifySystemRows).length" class="verify-group-block">
        <el-table v-loading="upperVerifyLoading"
          :data="flt(upperVerifySystemRows)" size="small" border style="margin-top:10px">
          <el-table-column label="任务编号" prop="taskNo" width="130" align="center">
            <template slot-scope="scope">{{ scope.row.taskNo || '--' }}</template>
          </el-table-column>
          <!--
            本块只放系统线任务（groupCode === 'system'）
          -->
          <el-table-column label="项目"
            prop="projectName" min-width="200" show-overflow-tooltip>
            <template slot-scope="scope">
              {{ scope.row.projectName || '--' }}
              <el-tag v-if="scope.row.lineType === 'system' && scope.row.projectId"
                size="mini" type="info" effect="plain" style="margin-left:6px">项目</el-tag>
            </template>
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
          <el-table-column label="操作" width="230" align="center" class-name="op-col">
            <template slot-scope="scope">
              <!--
                2026-10-15：本表只留三个操作 —— 通过 / 退回 / 关闭任务。
                通过 / 退回直接作用在**工序行**上（本表按工序平铺，一行即一道工序），
                只有「待验收」(1) 的工序能点；能不能操作看状态列。
              -->
              <el-button v-if="scope.row.status === '1'" size="mini" type="primary"
                @click="handleVerifyProcess(scope.row, true)">通过</el-button>
              <el-button v-if="scope.row.status === '1'" size="mini"
                @click="handleVerifyProcess(scope.row, false)">退回</el-button>
              <el-button size="mini"
                :type="hasUnfinishedProcess(scope.row) ? 'danger' : 'warning'"
                @click="handleCloseTask(scope.row)">关闭任务</el-button>
            </template>
          </el-table-column>
        </el-table>
      </div>
      <!--
        工业化组派发：任务级表格（含展开看工序 + 完成 / 关闭任务）。
        工业化线是四道串行工序，任务下面还要逐道派发、逐道看，
        任务级的展开视图才看得出整条线的进展，所以不拆成工序平铺。
      -->
      <div v-if="flt(upperVerifyIndustrialTasks).length" class="verify-group-block">
      <el-table v-loading="upperVerifyLoading" :data="flt(upperVerifyIndustrialTasks)"
        size="small" border style="margin-top:10px">
        <el-table-column label="任务编号" prop="taskNo" width="130" align="center">
          <template slot-scope="scope">{{ scope.row.taskNo || '--' }}</template>
        </el-table-column>
        <!--
          2026-10-15：列头固定为「需求」（不按观看者变）。
          本块**排除**系统线任务，行全是非系统线 —— 按 C-d.1 硬约束，
          非系统线不得出现「项目」字样。admin（同时管两组）看本块时也一样。
        -->
        <el-table-column label="需求"
          prop="projectName" min-width="180" show-overflow-tooltip>
          <template slot-scope="scope">
            {{ scope.row.projectName || '--' }}
            <el-tag v-if="scope.row.lineType === 'system' && scope.row.projectId"
              size="mini" type="info" effect="plain" style="margin-left:6px">项目</el-tag>
          </template>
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
            <!--
              2026-10-15：系统线只有一个工序，验收就在这一列直接做 ——
              不必展开「工序明细」（那也是本次加按钮的起因）。

              判据用 verifiableProcessOf（该任务下 status='1' 的那道）：
              只在**真能操作**时才出现，与系统组平铺表格的判据一致。
              （若只看 lineType，开发人员还没提交时按钮也会在，点了报「不在待验收状态」。）

              复用同一个 handleVerifyProcess —— 与展开里那道工序的行为完全一致。
            -->
            <template v-if="scope.row.lineType === 'system'">
              <el-button v-if="verifiableProcessOf(scope.row)" size="mini" type="primary"
                @click="handleVerifyProcess(verifiableProcessOf(scope.row), true)">通过</el-button>
              <el-button v-if="verifiableProcessOf(scope.row)" size="mini"
                @click="handleVerifyProcess(verifiableProcessOf(scope.row), false)">退回</el-button>
            </template>
            <!--
              「完成」按钮已删（2026-10-15）—— 防误操作。

              它调 closeDevTask(finishAll=true)：把**未完成的工序一并标为已完成**再关任务。
              而任务结单的条件本就是「该支线全部工序已了结」，
              后端在最后一道工序验收通过时会自动结单（advanceTaskIfProcessesDone，20 → 40）——
              所以这个按钮没有存在的必要，只留下误点风险（会把没做的活标成做完了）。

              系统组本来就没有这个按钮（工序全通过时后端自动结单），现两边口径一致。
              确实需要提前收口的场景，用「关闭任务」（把未完成工序置为已作废，留痕）。
            -->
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
      </div>

      <!--
        空提示的判据用 upperVerifyDisplayCount（= 两块实际渲染的行数之和）——
        不能看 upperVerifyTasks.length：
          · 系统线任务若还没派工序（processes 为空，后端允许），
            它进不了系统块（平铺后 0 行），又被工业化块排除；
          · 工业化任务若没有待验收工序，按 2026-10-15 的新口径也不显示。
        两种情况下只看 upperVerifyTasks.length 都会留下一个
        既无表格也无提示的空白面板。
      -->
      <div v-if="!verifyLoading && !upperVerifyLoading && !upperVerifyDisplayCount" class="empty-tip">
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

        <!--
          2026-10-15：待分派按**组**拆三块（系统组 / 工业化组 / 数据组），
          各自带条目数统计 —— 与「待我验收」拆表同一套做法。
          行上已带 groupCode（getPendingDispatch 逐组查时补写）。
        -->

        <!-- 系统组：按**项目**聚合，一行 = 一个项目 -->
        <div v-if="flt(pendingAssignSystemRows).length" class="verify-group-block">
          <div class="verify-group-title">
            系统组
            <el-tag size="mini" type="success" effect="plain">{{ flt(pendingAssignSystemRows).length }} 条</el-tag>
          </div>
          <el-table v-loading="dispatchLoading" :data="flt(pendingAssignSystemRows)" size="small" border>
            <!--
              系统线按**项目**派发（一次覆盖项目下全部需求表），
              所以这一行代表一个项目，名称列显示项目名；
              归并了多张表时标出张数。
            -->
            <el-table-column label="项目" min-width="200" show-overflow-tooltip>
              <template slot-scope="scope">{{ scope.row.fileName || '--' }}<span v-if="(scope.row.projectFileCount || 1) > 1" style="color:#8993A4">（{{ scope.row.projectFileCount }} 张表）</span></template>
            </el-table-column>
            <el-table-column label="需求编号" width="150" align="center">
              <template slot-scope="scope">{{ scope.row.reqCode || '---' }}</template>
            </el-table-column>
            <el-table-column label="存放路径" prop="currentPath" min-width="170" show-overflow-tooltip>
              <template slot-scope="scope">{{ scope.row.currentPath || '--' }}</template>
            </el-table-column>
            <el-table-column label="审核派发人" width="110" align="center">
              <template slot-scope="scope">{{ scope.row.assignByName || '--' }}</template>
            </el-table-column>
            <el-table-column label="操作" width="140" align="center" fixed="right">
              <template slot-scope="scope">
                <el-button size="mini" type="primary"
                  @click="handleOpenDispatch(scope.row)">逐工序派人</el-button>
              </template>
            </el-table-column>
          </el-table>
        </div>

        <!-- 工业化组 / 数据组：逐表显示，结构相同，走同一个 v-for -->
        <div v-for="blk in pendingAssignBlocks" :key="blk.key" class="verify-group-block">
          <div class="verify-group-title">
            {{ blk.title }}
            <el-tag size="mini" type="success" effect="plain">{{ blk.rows.length }} 条</el-tag>
          </div>
          <el-table v-loading="dispatchLoading" :data="blk.rows" size="small" border>
            <el-table-column label="需求名称" prop="fileName" min-width="200" show-overflow-tooltip>
              <template slot-scope="scope">{{ scope.row.fileName || '--' }}</template>
            </el-table-column>
            <el-table-column label="需求编号" width="150" align="center">
              <template slot-scope="scope">{{ scope.row.reqCode || '---' }}</template>
            </el-table-column>
            <el-table-column label="存放路径" prop="currentPath" min-width="170" show-overflow-tooltip>
              <template slot-scope="scope">{{ scope.row.currentPath || '--' }}</template>
            </el-table-column>
            <el-table-column label="审核派发人" width="110" align="center">
              <template slot-scope="scope">{{ scope.row.assignByName || '--' }}</template>
            </el-table-column>
            <el-table-column v-if="blk.showAction" label="操作" width="140" align="center" fixed="right">
              <template slot-scope="scope">
                <!--
                  「不再派发」已删（2026-10-09）。
                  它当初的存在理由是：工业化线只派开发、不派测试时，
                  旧判据（已建任务支线数 < 支线总数）永远凑不满，需求赖在待分派里。
                  现在判据改成「本组还有未结单任务且无进行中工序就出现」，
                  做完自然消失 —— 这个按钮就没有存在必要了。

                  2026-10-15：整列按 blk.showAction 显隐 —— 数据组不派人，
                  没有可派的对象（逐工序派发页也没有数据组的工序定义）。
                -->
                <el-button size="mini" type="primary"
                  @click="handleOpenDispatch(scope.row)">逐工序派人</el-button>
              </template>
            </el-table-column>
          </el-table>
        </div>

        <!-- 三块都空时的提示（与「待我验收」同做法：不留白板） -->
        <div v-if="!dispatchLoading && !flt(pendingAssignSystemRows).length && !pendingAssignBlocks.length" class="empty-tip">
          当前没有待派发的需求
        </div>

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
            <template slot-scope="scope">
              {{ scope.row.projectName || '--' }}
              <el-tag v-if="scope.row.lineType === 'system' && scope.row.projectId"
                size="mini" type="info" effect="plain" style="margin-left:6px">项目</el-tag>
            </template>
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
      <el-table v-loading="adminLoading" :data="adminTasks" size="small" border
        @expand-change="onTaskExpand">
        <el-table-column label="任务编号" prop="taskNo" width="140" align="center">
          <template slot-scope="scope">{{ scope.row.taskNo || '--' }}</template>
        </el-table-column>
        <el-table-column label="需求" prop="projectName" min-width="180" show-overflow-tooltip>
          <template slot-scope="scope">
            {{ scope.row.projectName || '--' }}
            <el-tag v-if="scope.row.lineType === 'system' && scope.row.projectId"
              size="mini" type="info" effect="plain" style="margin-left:6px">项目</el-tag>
          </template>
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
            <!--
              阶段 5（2026-10-15）：项目下的需求表。

              这就是「通过项目**倒查**对应的需求」的落点：
              一次派发可能覆盖项目下多张表，任务侧只能看到主表
              （工序挂在主表上）—— 展开本任务才能看全项目里到底有哪些表、各自什么状态。

              只有系统线任务有 projectId（工业化 / 数据组不进项目体系），
              所以这个块对它们天然不渲染。
            -->
            <div v-if="scope.row.projectId" class="task-process-wrap" style="margin-bottom:10px">
              <div style="font-size:12px;color:#909399;margin-bottom:6px">
                本项目下的需求表（{{ projectFileCount(scope.row.projectId) }} 张<template
                  v-if="projectDoneCount(scope.row.projectId) !== null">，已完成 {{ projectDoneCount(scope.row.projectId) }}</template>）
              </div>
              <el-table :data="projectFilesOf(scope.row.projectId)" size="mini" border>
                <el-table-column label="需求表" min-width="240" show-overflow-tooltip>
                  <template slot-scope="s">{{ s.row.fileName || '--' }}</template>
                </el-table-column>
                <el-table-column label="需求编号" width="150" align="center">
                  <template slot-scope="s">{{ s.row.reqCode || '--' }}</template>
                </el-table-column>
                <el-table-column label="状态" width="100" align="center">
                  <template slot-scope="s">{{ reqStatusLabel(s.row.auditStatus) }}</template>
                </el-table-column>
              </el-table>
            </div>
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
import { listDevUsers, listReqProcess } from '@/api/fileversion/reqcenter'
// S4 待结单页（2026-09-22）：与「开发任务」页共用同一套任务查询
// S3.5 逐工序派人（2026-09-22）：待派发清单 + 按工序派人 + 工序定义
import { listDevTask, pendingDispatch, pendingUpperVerify, closeDevTask, searchFiles, myDevTasks, reassignProcess, downloadTaskAttachZip, adminAllTasks } from '@/api/fileversion/devtask'
import { listProjectFiles, projectStatus } from '@/api/fileversion/project'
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

// 组编码 → 中文名（开发组派发页显示「已派往」用）
const GROUP_LABELS = {
  data: '数据组',
  develop: '开发组',
  system: '系统组',
  industrial: '工业化组'
}

/*
  项目类型 / 分类（2026-09-30）—— **直接写死在前端**。

  分类决定任务编号前缀：BOXLABEL → QS，其余四种 → DS（后端的 buildNextTaskNo）。
  原先打算走字典 dev_project_type / dev_task_category，但这两个清单很少变，
  写死省一次请求、也少一层依赖；将来真需要后台可配再换回字典。

  ⚠ value 必须与后端 / 库里已有数据对得上，改这里要连后端一起看。
*/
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
      // T27：派发待办（一级验收的过程）
      verifyLoading: false,
      // 派发待办：待派人 / 待分派
      dispatcherLoading: false,
      // S4 待结单页（2026-09-22）
      closingLoading: false,
      closingList: [],
      // S3.5 待派发（2026-09-22）：已派到本组、还没建过任务的需求
      dispatchLoading: false,
      dispatchList: [],
      // 管理员专用视图（2026-09-30）
      adminLoading: false,
      adminTasks: [],
      adminDataProcesses: [],
      /*
       * 阶段 5（2026-10-15）：项目 ID → 该项目下的需求表清单。
       * 任务列表展开时**按需加载**（一个项目下可能挂多个任务，共享缓存）。
       */
      projectFilesMap: {},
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
      // 开发人员下拉（更换人员 / 返工弹窗共用）
      devUserLoading: false,
      devUserOptions: [],
      // 开发人员下拉的请求序号：快速切组时只认最后一次回来的结果
      devUserSeq: 0,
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
     * 当前登录人是不是（含）工业化组派发人员（2026-10-08，2026-10-15 改用途）。
     *
     * 2026-10-15 拆表后，**不再**由它决定「待我验收」用哪张表 ——
     * 那个页签现在并列两块，按**任务的 groupCode** 分块（见 upperVerifySystemRows /
     * upperVerifyIndustrialTasks）。它现在只用于「汇总」弹窗：
     * 系统组派发看汇总时不给「过程 / 状态」两道，工业化组保留。
     *
     * groupCode 取值见 DevGroupEnum：system / data / industrial。
     */
    isIndustrialDispatcher() {
      return (this.myGroups || []).some(g => (g.groupCode || '') === 'industrial')
    },
    /**
     * 「待我验收」的工序行（2026-10-08）。
     *
     * 把每道工序平铺成一行，任务层只负责提供上下文（任务编号 / 需求 / 支线），
     * 派发人员真正要动的是工序本身（通过 / 退回），不必先展开任务。
     *
     * 2026-10-15：拆表后只经 upperVerifySystemRows（系统组块）消费 ——
     * 数据组自助式、没有「待验收」，工业化线走任务级表格。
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
            groupCode: t.groupCode,
            taskUnfinished: unfinished
          }))
        })
      })
      return out
    },
    /**
     * 「待我验收」：**系统组**的工序行（2026-10-15 拆表）。
     *
     * 系统组只有一道工序，把它平铺成行，验收操作直接落在工序上；
     * 数据源仍是上面那份平铺结果，只按任务所属组筛出系统组。
     */
    upperVerifySystemRows() {
      return this.upperVerifyProcessRows.filter(r => (r.groupCode || '') === 'system')
    },
    /**
     * 「待我验收」：**工业化组**的任务行（2026-10-15 拆表）。
     *
     * 工业化线四道串行工序，保留任务级视图（展开看工序明细）。
     * 判据取 `!== 'system'` 而不是 `=== 'industrial'`：
     * 接口按组过滤，正常只有 system / industrial 两种；
     * 万一某条任务的 group_code 意外为空，宁可留在工业化表，
     * 也不要让它从两张表里同时消失。
     *
     * 2026-10-15：只留**有工序待验收**（status='1'）的任务 ——
     * 防误操作：工序还在开发中（未提交）或已全部了结的任务，
     * 在本列表里没有可验收的对象，留着只会让人误点「关闭任务」。
     * 与系统组块（平铺后天然只含待验收工序）口径一致。
     *
     * ⚠ 工序全验完后端会**自动结单**（`advanceTaskIfProcessesDone`：20 → 40），
     * 那时任务本就不在接口返回集（只取 20/30）里 —— 所以过滤不会漏掉任何待验收对象。
     */
    upperVerifyIndustrialTasks() {
      return (this.upperVerifyTasks || [])
        .filter(t => (t.groupCode || '') !== 'system')
        .filter(t => !!this.verifiableProcessOf(t))
    },
    /**
     * 「待我验收」标题旁的数量 —— 必须等于**页面上实际渲染的行数**。
     *
     * 2026-10-15：原先用 `upperVerifyTasks.length`（接口原始条数）。
     * 但页面按新口径过滤掉了「没有待验收工序」的任务，
     * 于是 admin 会看到「标题写 8 个任务、两块表格却一行都没有」。
     * 现在与两块表格同源（并带上搜索过滤）—— 所见即所得。
     *
     * 为何把搜索结果也计入：标题数应当反映「此刻屏上有几条」，
     * 搜完只剩 1 条却还写 8，同样会让人迷惑。
     */
    upperVerifyDisplayCount() {
      return this.flt(this.upperVerifySystemRows).length
        + this.flt(this.upperVerifyIndustrialTasks).length
    },
    /**
     * 「待分派」：**系统组**的行（2026-10-15 拆三块）。
     *
     * 系统线按**项目**派发，后端已按项目归并（`selectPendingDispatchFiles`），
     * 所以一行 = 一个项目。这里把 `fileName` 换成项目名 ——
     * 一举两得：列表按它显示，`flt()` 搜索也按它匹配
     * （否则搜索框输入项目名会搜不到，因为原 fileName 是项目下第一张表的名字）。
     *
     * 命中不了 projectName 时（无项目的历史数据）退回原 fileName。
     */
    pendingAssignSystemRows() {
      return (this.dispatchList || [])
        .filter(r => (r.groupCode || '') === 'system')
        .map(r => Object.assign({}, r, { fileName: r.projectName || r.fileName }))
    },
    /** 「待分派」：工业化组的行 —— 逐表显示（工业化线一表一派，不按项目） */
    pendingAssignIndustrialRows() {
      return (this.dispatchList || []).filter(r => (r.groupCode || '') === 'industrial')
    },
    /** 「待分派」：数据组的行 —— 自助式，单独一块 */
    pendingAssignDataRows() {
      return (this.dispatchList || []).filter(r => (r.groupCode || '') === 'data')
    },
    /**
     * 工业化组 / 数据组两块（列结构相同，模板里一个 v-for 搞定）。
     *
     * 系统组不在这里 —— 它的列不同（名称列显示项目名 + 表数），单独写。
     * `flt()` 用于搜索：搜索无结果时整块不渲染，不留空表格。
     */
    pendingAssignBlocks() {
      return [
        { key: 'industrial', title: '工业化组', rows: this.flt(this.pendingAssignIndustrialRows), showAction: true },
        /*
         * 数据组只做**监看** —— 自助式，不需要派人，
         * 所以不给「逐工序派人」按钮（那个页面没有数据组的工序定义）。
         */
        { key: 'data', title: '数据组', rows: this.flt(this.pendingAssignDataRows), showAction: false }
      ].filter(b => b.rows.length)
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
        groupCode: groupCode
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
      // 一个人都不管（且非管理员）→ 不查。放在补 data 之前 ——
      // 否则 push('data') 之后这个判断永远为假，成了死分支。
      if (!groups.length && !this.isAdmin) {
        this.dispatchList = []
        return
      }
      /*
       * 2026-10-15：数据组**不在** myGroups 里（自助式，它没有派发人员这一层）。
       * 但待分派页要把它单列一块做监看，所以补一次查询。
       *
       * ⚠ **实际可见性**：接口入口是 `assign:staff`（`SysDevTaskController:234`），
       * 而 `data_leader` 是权限体系里的**闲置角色**（实测 0 条菜单）——
       * 所以目前**只有管理员**能真正拿到数据组的行；其余角色拿到空集
       * （后端按角色过滤，不报错）。这一块的定位是「让管理员做全局监看」。
       */
      if (groups.indexOf('data') < 0) {
        groups.push('data')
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
     * 打开「逐工序派发」工作台（2026-10-09 起是**独立页面**，B 阶段）。
     *
     * 原来是页内弹窗；现在改成路由跳转，形态照需求人员给的样品。
     * 参数走 query，页面自己拉工序定义 / 开发人员 / 操作日志。
     *
     * 注意：只放非空值 —— vue-router 会把 null 变成字符串 "null"，
     * 而「无需求表建任务」那条路 fileId 就是空的，必须让它真的缺席。
     */
    handleOpenDispatch(row) {
      const q = { groupCode: row.groupCode || 'system' }
      if (row.fileId) q.fileId = row.fileId
      if (row.assignId) q.assignId = row.assignId
      if (row.fileName) q.fileName = row.fileName
      if (row.reqCode) q.reqCode = row.reqCode
      /*
       * 2026-10-15：合并行代表一个**已存在的项目** —— 把项目带下去，
       * 派发页据此预填「已选中项目」，免得派发人员重输一遍。
       * 未归并的行（无 projectId）不传，行为与改动前一致。
       */
      if (row.projectId) q.projectId = row.projectId
      if (row.projectName) q.projectName = row.projectName
      this.$router.push({ path: '/processdispatch', query: q })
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
        groupCode: groups[0].groupCode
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
    /**
     * 「关闭任务」（原「完成」方法 handleFinishTask 已于 2026-10-15 删除）。
     * <p>
     * 需求方要求「为避免误操作」移除「完成」按钮：它会把**未完成的工序一并标为已完成**
     * 再关任务 —— 而任务结单的条件本就是「该支线全部工序已了结」，
     * 最后一道工序验收通过时后端会**自动结单**（{@code advanceTaskIfProcessesDone}，20 → 40），
     * 所以那个按钮只留下误点风险。
     * <p>
     * 需要提前收口的场景用本方法：**未完工的工序一并置为「已作废」**（后端做），
     * 并写一条需求级日志说明是强行关闭。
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
    /**
     * 需求（文件级）状态码 → 中文（阶段 5 / 2026-10-15）。
     *
     * ⚠ 前端已有两处同类映射（auditcenter / mysubmit 的 index.vue），
     * 但都只到 40 —— 它们的受众不关心 50 开发中 / 60 已完成。
     * 这里是**完整 6 态**。若要合并，应抽到 utils 统一（记在计划的「前端重复」项）。
     */
    reqStatusLabel(s) {
      return {
        '10': '待审核', '20': '已驳回', '30': '审核通过',
        '40': '已归档', '50': '开发中', '60': '已完成'
      }[s] || '--'
    },
    /**
     * 任务列表展开时按需拉取「本项目下的需求表 + 聚合状态」（阶段 5 / 2026-10-15）。
     *
     * 只在系统线任务（projectId 非空）且**尚未缓存**时请求。
     * 加载失败也写空值进缓存 —— 避免每次展开都重试打后端；刷新页面即可重来。
     */
    onTaskExpand(row, expandedRows) {
      if (!row || !row.projectId) return
      const isExpanded = Array.isArray(expandedRows)
        ? expandedRows.indexOf(row) > -1
        : !!expandedRows
      if (isExpanded) {
        this.loadTaskProjectFiles(row)
      }
    },
    /**
     * 拉「项目下需求表」与「项目聚合状态」两个接口。
     *
     * 聚合状态走后端 `/project/status`，**不是前端自己数** ——
     * 口径只该有一个来源（与阶段 4 的聚合同源）；前端再算一份就是第二份副本。
     */
    loadTaskProjectFiles(row) {
      const pid = row.projectId
      if (!pid || this.projectFilesMap[pid]) return
      Promise.all([
        listProjectFiles(pid, row.groupCode || 'system'),
        projectStatus(pid)
      ]).then(res => {
        this.$set(this.projectFilesMap, pid, {
          files: (res[0] && res[0].data) || [],
          status: (res[1] && res[1].data) || {}
        })
      }).catch(() => {
        this.$set(this.projectFilesMap, pid, { files: [], status: {} })
      })
    },
    /** 项目下需求表清单（未加载时为空数组） */
    projectFilesOf(pid) {
      const hit = this.projectFilesMap[pid]
      return hit ? (hit.files || []) : []
    },
    /** 项目下需求表数（未加载时为 0） */
    projectFileCount(pid) {
      return this.projectFilesOf(pid).length
    },
    /**
     * 项目下已完成的表数；未加载 / 未知时返回 null。
     *
     * ⚠ 后端 `doneCount` 在无表时**是 null 或直接缺键**（MyBatis 不写 null 列），
     * 所以要把非数字一并归为 null —— 否则会显示「已完成 undefined」。
     */
    projectDoneCount(pid) {
      const hit = this.projectFilesMap[pid]
      const n = hit && hit.status ? hit.status.doneCount : null
      return (typeof n === 'number') ? n : null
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
    /**
     * 该任务下**待验收**（status='1'）的工序；没有则返回 null（按钮据此显隐）。
     *
     * 2026-10-15：系统线的行在工业化表格里要用它直接验收 ——
     * 系统线只有一道工序，不必展开工序明细。
     *
     * 为何不直接取 processes[0]：
     *   · 工序可能还没提交（status='0'）—— 那时不该显示按钮；
     *   · 历史脏数据可能有多道（实测 QS261014-01 曾有 3 条 sys_dev），
     *     取第一条可能取到已完结的那条。
     * 所以按状态**找出**真正待验收的那道。
     */
    verifiableProcessOf(task) {
      const ps = (task && task.processes) || []
      return ps.find(p => String(p.status) === '1') || null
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
.my-task .check-file-name {
  color: #172B4D;
  font-weight: 500;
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

.my-task .section-title .el-tag {
  margin-left: 6px;
}

/* 待我验收：按组并列的两张表（2026-10-15） */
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

/* 任务编号预览（2026-09-30）：等宽字体更像个号，主色加粗醒目 */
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
