<template>
  <div class="dispatch-page">
    <!--
      逐工序派发工作台：顶部项目条 + 左侧工序步骤条 + 右侧当前工序工作台
      + 工序明细表 + 操作日志。
      一次只派一道工序（点左侧步骤条选中，右侧填人后点「派发本工序」）；
      工业化线两条支线各列一组工序，二选一。
      系统线额外有项目类型 / 分类 / 施工单号 / 任务编号预览。
    -->
    <div class="page-head">
      <el-button class="btn-back" size="small" type="warning" icon="el-icon-back"
        @click="goBack">返回</el-button>
      <span class="page-title">逐工序派发</span>
      <span v-if="fileName" class="page-sub">{{ fileName }}</span>
      <el-button v-if="canSwapIndOrder" class="btn-ind-order" size="small"
        type="primary" icon="el-icon-document-add" @click="backToPick">换工业化单</el-button>
      <el-button v-if="canSleepOrder" v-hasPermi="['system:file:assign:staff']" class="btn-ind-sleep" size="small"
        type="warning" icon="el-icon-moon" @click="doSleepOrder">休眠</el-button>
      <span v-if="indOrderCode" class="ind-order-tag">工业化单 {{ indOrderCode }} · {{ indOrderDataType }}</span>
    </div>

    <!--
      工业化组无单时：只有建单/选单，不渲染项目条、工序条、工作台、日志。
      审核派发到本组后必然处于无单状态，所以这是进页的默认形态。
    -->
    <div v-if="needPickOrder" class="ind-pick-card">
      <h3 class="ind-pick-title">新建工业化单</h3>

      <el-form :model="indOrderForm" label-width="110px" size="small" class="ind-pick-form">
        <el-form-item label="需求表" required>
          <!-- 组合没有单一需求表：直接展示组合名；从待派发行进来时已带 fileId，只补版本 -->
          <span v-if="indOrderForm.comboId" class="ind-order-file">
            {{ fileName || '组合' }}</span>
          <template v-else-if="!fileId">
            <el-select v-model="indOrderForm.fileId" filterable remote clearable
              :remote-method="searchReqFiles" :loading="reqFileLoading"
              placeholder="搜已归档需求表" style="width: 100%" @change="onPickReqFile">
              <el-option v-for="f in reqFileOptions" :key="f.fileId"
                :label="f.fileName" :value="f.fileId" />
            </el-select>
          </template>
          <span v-else class="ind-order-file">{{ fileName || '--' }}</span>
        </el-form-item>
        <el-form-item v-if="!indOrderForm.comboId" label="版本" required>
          <el-select v-model="indOrderForm.versionId" filterable
            placeholder="选需求表版本" style="width: 100%">
            <el-option v-for="v in versionOptions" :key="v.versionId"
              :label="(v.versionName || '') + (v.isCurrent === '1' ? '（当前）' : '')"
              :value="v.versionId" />
          </el-select>
        </el-form-item>
        <el-form-item label="模块" required>
          <el-select v-model="indOrderForm.chipModel" filterable
            placeholder="选择模块型号" style="width: 100%" @change="refreshIndCode">
            <el-option v-for="m in moduleOptions" :key="m.moduleId"
              :label="m.moduleCode" :value="m.moduleCode">
              <span>{{ m.moduleCode }}</span>
              <span v-if="m.moduleName && m.moduleName !== m.moduleCode" class="ind-order-alias">
                {{ m.moduleName }}</span>
            </el-option>
          </el-select>
        </el-form-item>
        <el-form-item label="数据类型" required>
          <el-radio-group v-model="indOrderForm.dataType" @change="refreshIndCode">
            <el-radio label="正式数据">正式数据</el-radio>
            <el-radio label="测试数据">测试数据</el-radio>
            <el-radio label="无数据">无数据</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="工业化编号" required>
          <el-input v-model="indOrderForm.industrialCode" maxlength="50" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="indOrderSaving" @click="submitIndOrder">创建</el-button>
        </el-form-item>
      </el-form>

      <div class="ind-pick-sep"></div>

      <el-form label-width="110px" size="small" class="ind-pick-form">
        <el-form-item label="已经建立的工业化单">
          <el-select v-model="pickedOrderId" filterable remote clearable
            :remote-method="searchBoundOrders" :loading="boundLoading"
            placeholder="需求表 / 模块 / 数据类型 / 编号" style="width: 100%">
            <el-option v-for="o in boundOrders" :key="o.paramId"
              :label="boundOrderLabel(o)" :value="o.paramId" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :disabled="!pickedOrderId" @click="usePickedOrder">派发选中的工业化单</el-button>
          <el-button @click="openBindDialog">为工业化单历史数据绑定需求表</el-button>
        </el-form-item>
      </el-form>
    </div>

    <!-- 项目条 -->
    <div v-if="!needPickOrder" class="project-bar">
      <div class="pb-item">
        <label>需求</label>
        <strong>{{ fileName || '（无需求表）' }}</strong>
      </div>
      <div class="pb-item">
        <label>需求编号</label>
        <strong>{{ reqCode || '--' }}</strong>
      </div>
      <div class="pb-item">
        <label>组</label>
        <strong>{{ groupLabel }}</strong>
      </div>
      <div class="pb-item">
        <label>支线</label>
        <strong>{{ lineSummary }}</strong>
      </div>
    </div>

    <div v-if="!needPickOrder" class="layout">
      <!-- 左侧：工序步骤条 -->
      <aside class="sidebar">

        <!-- 工序进度：仅工业化线显示 -->
        <template v-if="showLineProgress">
          <div class="sidebar-head">
            <h2>工序进度</h2>
            <span class="progress-text">{{ doneCount }} / {{ totalCount }}</span>
          </div>
          <div class="progress-track"><div class="progress-fill" :style="{ width: pct + '%' }"></div></div>
        </template>

        <div v-if="loading" class="sidebar-tip">加载中…</div>
        <template v-else>
          <!-- 上一轮已结束：本页是新一轮的开工视图，旧轮记录原样保留 -->
          <ol class="steplist">
            <li v-for="p in activeProcesses" :key="p.processCode"
              class="step" :class="stepClass(p)" @click="pick(p)">
              <span class="step-dot"></span>
              <div class="step-main">
                <div class="step-name">{{ p.processName }}</div>
                <div class="step-meta">{{ processStateText(p) }}</div>
              </div>
            </li>
          </ol>
        </template>

      </aside>

      <section class="content">
        <!-- 系统线的派发参数 -->
        <div v-if="isSystemLine" class="card">
          <div class="card-head">
            <h3>派发信息</h3>
            <span class="card-sub">编号为预览值</span>
          </div>
          <div class="form-grid">
            <div class="field">
              <label>项目类型 <i class="req">*</i></label>
              <el-radio-group v-model="form.projectType" size="mini" :disabled="projectFieldsLocked" @change="refreshNextNo">
                <el-radio v-for="d in PROJECT_TYPES" :key="d.value" :label="d.value">{{ d.label }}</el-radio>
              </el-radio-group>
            </div>
            <div class="field">
              <label>分类 <i class="req">*</i></label>
              <el-radio-group v-model="form.category" size="mini" :disabled="projectFieldsLocked" @change="refreshNextNo">
                <el-radio v-for="d in TASK_CATEGORIES" :key="d.value" :label="d.value">{{ d.label }}</el-radio>
              </el-radio-group>
            </div>
            <!--
              项目名称：可模糊检索已有项目，须从下拉选中才视为归入已有项目；
              未选中时提交会按名称新建。允许重名，候选带已挂表数 / 任务数旁证。
              外层卡片已经是 v-if="isSystemLine"，这里不再重复判断 fileId——
              「无需求表建任务」也要能填项目名。
            -->
            <div class="field">
              <label>项目名称</label>
              <el-autocomplete
                v-model="form.projectName"
                size="small"
                style="width: 100%"
                :fetch-suggestions="fetchProjects"
                :placeholder="'输入以检索已有项目（须从下拉选中）'"
                clearable
                @input="onProjectNameInput"
                @select="onProjectPick">
                <template slot-scope="{ item }">
                  <div class="proj-opt">
                    <span>{{ item.projectName }}</span>
                    <span class="proj-meta">已挂 {{ item.fileCount }} 张 · {{ item.taskCount || 0 }} 个任务</span>
                  </div>
                </template>
              </el-autocomplete>
              <!--
                一项目多任务：选中已有项目不再意味着「并入同一个任务」，
                而是往该项目下新建一条任务。这里把将要发生的事说清楚。
              -->
              <div v-if="selectedProject && selectedProject.taskCount >= 0" class="proj-new-task-tip">
                项目「{{ selectedProject.projectName }}」已有 {{ selectedProject.taskCount }} 个任务，
                本次将新建第 {{ selectedProject.taskCount + 1 }} 个
              </div>
            </div>
            <!--
              可一起派发的其他需求表：列出本组待派、且未派过本线的表，
              将与当前这张共用一个任务编号、同归一个项目。
            -->
            <div v-if="otherFiles.length" class="field field-full">
              <label>同时派发的其他需求表（将归入同一项目）</label>
              <el-checkbox-group v-model="checkedFileIds">
                <el-checkbox v-for="f in otherFiles" :key="f.fileId" :label="f.fileId">
                  {{ f.fileName }} <span class="proj-meta">{{ f.reqCode }}</span>
                </el-checkbox>
              </el-checkbox-group>
            </div>
            <div class="field">
              <label>施工单号</label>
              <el-input v-model="form.orderNo" size="small" :disabled="projectFieldsLocked" placeholder="可选" maxlength="64" />
            </div>
            <!--
              开发需求列表：系统线且临时派单 / 无需求表建任务时由派发人员填写。
              普通逐工序派发不显示 —— 条目已在审核派发时录入。
              写入任务级（sys_dev_task_requirement），生成需求列表时优先用这份。
            -->
            <div v-if="showRequirementEditor" class="field field-full">
              <label>开发需求列表 <i class="req">*</i></label>
              <!-- 走了项目级兜底：明确告知内容不是本表的，避免误以为是本表需求 -->
              <div v-if="reqPrefillSource === 'project'" class="req-prefill-tip">
                本表未录入需求，以下沿用同项目其他表的内容
              </div>
              <div class="soft-req-list">
                <div v-for="(item, idx) in form.requirementList" :key="idx" class="soft-req-row">
                  <span class="soft-req-no">{{ idx + 1 }}</span>
                  <el-input v-model="form.requirementList[idx]" type="textarea" :rows="1"
                    autosize size="small" placeholder="请输入需求描述" />
                  <el-button type="text" size="mini" icon="el-icon-delete"
                    :disabled="form.requirementList.length <= 1"
                    @click="removeRequirement(idx)" />
                </div>
                <el-button type="text" size="mini" icon="el-icon-plus"
                  @click="addRequirement">增加一条</el-button>
              </div>
            </div>
            <div class="field">
              <label>任务编号</label>
              <span class="next-no">{{ nextNoPreview || '--' }}</span>
            </div>
          </div>
        </div>

        <!-- 当前工序工作台 -->
        <div class="card workbench">
          <div class="card-head">
            <h3>当前工序工作台</h3>
            <span v-if="current" class="badge badge-running">{{ current.lineLabel }} · {{ current.processName }}</span>
            <span v-else class="badge">—</span>
          </div>

          <div v-if="!current" class="lock-notice">
            <span class="lock-icon">⊘</span>
            <span>{{ lockText }}</span>
          </div>

          <div v-else class="wb-body">
            <!-- 承接人 / 期望完成时间 / 备注；当前的工序与支线由左侧步骤条选中，不在此展示 -->
            <div class="form-grid">
              <div class="field">
                <label>承接人 <i class="req">*</i></label>
                <el-select v-model="form.devUserId" size="small" filterable
                  style="width:100%">
                  <el-option v-for="u in devUsers" :key="u.userId"
                    :label="u.nickName ? (u.nickName + '（' + u.userName + '）') : u.userName" :value="u.userId" />
                </el-select>
              </div>
              <div class="field">
                <label>期望完成时间</label>
                <el-date-picker v-model="form.expectFinishTime" type="datetime" size="small"
                  value-format="yyyy-MM-dd HH:mm:ss" placeholder="可选" style="width:100%" />
              </div>
              <!-- 工业化线派组包及后续工序：此时尚需建单，模块与数据类型定末端与单号前缀 -->
              <template v-if="needIndOrderInfo">
                <div class="field">
                  <label>模块 <i class="req">*</i></label>
                  <el-select v-model="form.chipModel" size="small" filterable
                    placeholder="选择模块型号" style="width:100%">
                    <el-option v-for="m in moduleOptions" :key="m.moduleId"
                      :label="m.moduleCode" :value="m.moduleCode" />
                  </el-select>
                </div>
                <div class="field">
                  <label>数据类型 <i class="req">*</i></label>
                  <el-radio-group v-model="form.dataType" size="mini">
                    <el-radio label="正式数据">正式数据</el-radio>
                    <el-radio label="测试数据">测试数据</el-radio>
                    <el-radio label="无数据">无数据</el-radio>
                  </el-radio-group>
                </div>
              </template>
              <div class="field field-full">
                <label>备注</label>
                <textarea v-model="form.remark" rows="2" maxlength="1000"
                  placeholder="可选。"></textarea>
              </div>
            </div>
          </div>

          <div class="wb-foot">
            <div class="foot-right">
              <el-button class="btn-back" size="small" type="warning" @click="goBack">返回</el-button>
              <!--
                结束本线：后续工序不需要做时，把未派出的工序标为「不适用」，
                任务随即结单。与「派发本工序」并列，每个阶段都能做这个判断。
              -->
              <el-button v-if="canEndLine" size="small" type="danger" plain
                :loading="ending" @click="handleEndLine">结束本线</el-button>
              <el-button v-if="current" size="small" type="primary" :loading="submitting"
                :disabled="current.dispatched || !current.dispatchable"
                @click="submitCurrent">派发本工序</el-button>
            </div>
          </div>
        </div>

        <!-- 工序明细表 -->
        <div class="card">
          <div class="card-head">
            <h3>工序明细表</h3>
          </div>
          <!-- 工序明细表：只列当前支线的工序；单元格自动换行，备注完整展示 -->
          <el-table :data="activeProcesses" size="mini" border style="width:100%" class="process-table">
            <el-table-column label="序" prop="seqNo" width="52" align="center" :show-overflow-tooltip="false" sortable :sort-method="sortBySeqNo">
              <template slot-scope="s">{{ s.row.seqNo || '--' }}</template>
            </el-table-column>
            <el-table-column label="工序" prop="processName" min-width="110" :show-overflow-tooltip="false" sortable>
              <template slot-scope="s">{{ s.row.processName }}</template>
            </el-table-column>
            <el-table-column label="状态" prop="status" width="110" align="center" :show-overflow-tooltip="false" sortable :sort-method="sortByStatusCode">
              <template slot-scope="s">
                <span class="state-chip" :class="'state-' + s.row.rawState">{{ processStateText(s.row) }}</span>
              </template>
            </el-table-column>
            <!-- 承接人显示「昵称（用户名）」，与任务详情页一致；老数据无昵称时只显示账号 -->
            <el-table-column label="承接人" prop="devUserName" width="150" align="center" :show-overflow-tooltip="false" sortable>
              <template slot-scope="s">{{ devLabel(s.row.devUserName, s.row.devUserNickName) }}</template>
            </el-table-column>
            <!-- 完成时间取自工序的 dev_finish_time；期望完成时间在任务上，工序级没有 -->
            <el-table-column label="完成时间" prop="devFinishTime" width="150" align="center" :show-overflow-tooltip="false" sortable>
              <template slot-scope="s">{{ s.row.devFinishTime || '--' }}</template>
            </el-table-column>
            <el-table-column label="备注" prop="devRemark" min-width="420" class-name="cell-remark" sortable>
              <template slot-scope="s">{{ s.row.devRemark || '--' }}</template>
            </el-table-column>
          </el-table>
        </div>

        <!-- 操作日志 -->
        <div class="card">
          <div class="card-head">
            <h3>操作日志</h3>
          </div>
          <ul v-if="logs.length" class="timeline">
            <li v-for="(l, i) in logs" :key="i">
              <span class="tl-dot" :class="{ 'tl-dot-order': l.kind === 'order' }"></span>
              <div class="tl-main">
                <div class="tl-title">
                  <el-tag v-if="l.kind === 'order'" size="mini" type="warning" effect="plain">工单</el-tag>
                  <span class="tl-text">{{ l.title }}</span>
                  <span class="tl-user">{{ l.user || '' }}</span>
                </div>
                <div v-if="l.detail" class="tl-detail">{{ l.detail }}</div>
                <div class="tl-time">{{ l.time || '' }}</div>
              </div>
            </li>
          </ul>
          <div v-else class="empty-tip">暂无操作日志</div>
        </div>
      </section>
    </div>

    <!-- 已有的检查表附件：平铺展示，供本组派发前参考 -->
    <div v-if="!needPickOrder && indOrderId && checklistFiles.length" class="ind-attach-card">
      <div class="ind-attach-head">
        <h3>检查表附件</h3>
        <span class="ind-attach-count">{{ checklistFiles.length }} 个</span>
      </div>
      <el-table v-loading="checklistLoading" :data="checklistFiles" size="small" border>
        <el-table-column label="序号" width="70" align="center">
          <template slot-scope="s">{{ s.$index + 1 }}</template>
        </el-table-column>
        <el-table-column label="文件名" prop="fileName" min-width="420" show-overflow-tooltip>
          <template slot-scope="s">{{ s.row.fileName || '--' }}</template>
        </el-table-column>
        <el-table-column label="类型" width="90" align="center">
          <template slot-scope="s">
            <el-tag size="mini" effect="plain">{{ fileExt(s.row.fileName) || '--' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="110" align="center" fixed="right">
          <template slot-scope="s">
            <el-button size="mini" type="text" @click="openChecklistFile(s.row)">看文件</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <!-- 检查表附件抽屉 -->
    <svn-resource-drawer :visible.sync="clVisible" :urls="clUrls" :remark-name="clTitle" />


    <!-- 为工业化单历史数据绑定需求表：把未绑版本的历史单绑到某版本，并自动收拢该版本的任务 -->
    <el-dialog custom-class="app-dialog" title="为工业化单历史数据绑定需求表" :visible.sync="bindVisible"
      append-to-body :close-on-click-modal="false" width="520px">
      <el-form label-width="110px" size="small">
        <el-form-item label="未挂单的历史单" required>
          <el-select v-model="bindOrderId" filterable remote clearable
            :remote-method="searchUnboundOrders" :loading="bindLoading"
            placeholder="编号 / 模块 / 需求表名" style="width: 100%">
            <el-option v-for="o in bindOrderOptions" :key="o.paramId"
              :label="o.industrialCode + ' · ' + o.chipModel + ' · ' + o.dataType"
              :value="o.paramId" />
          </el-select>
        </el-form-item>
        <el-form-item label="需求表" required>
          <el-select v-model="bindFileId" filterable remote clearable
            :remote-method="searchBindFiles" :loading="bindFileLoading"
            placeholder="搜已归档需求表" style="width: 100%" @change="onBindFileChange">
            <el-option v-for="f in bindReqFiles" :key="f.fileId"
              :label="f.fileName" :value="f.fileId" />
          </el-select>
        </el-form-item>
        <el-form-item label="版本" required>
          <el-select v-model="bindVersionId" filterable placeholder="选版本" style="width: 100%">
            <el-option v-for="v in bindVersions" :key="v.versionId"
              :label="(v.versionName || '') + (v.isCurrent === '1' ? '（当前）' : '')"
              :value="v.versionId" />
          </el-select>
        </el-form-item>
      </el-form>
      <div slot="footer">
        <el-button type="primary" :loading="bindSaving" @click="submitBind">确定</el-button>
        <el-button @click="bindVisible = false">取消</el-button>
      </div>
    </el-dialog>
  </div>
</template>

<script>
/*
 * 逐工序派发工作台：从「待分派」列表点「逐工序派人」进来，参数走 query：
 *   fileId / assignId / groupCode / fileName / reqCode
 * fileId 可为空（「无需求表建任务」），此时后端不做工序串行校验。
 */
import { processDefs, dispatchTasks, nextTaskNo, pendingDispatch, reqItems,
  searchArchivedByProject, searchFiles } from '@/api/fileversion/devtask'
import { getFileVersionList } from '@/api/fileversion/file'
import { terminateLine } from '@/api/fileversion/mytask'
import { listDevUsers } from '@/api/fileversion/reqcenter'
import { listFileOperLog } from '@/api/fileversion/fileOperLog'
import { operTypeLabel as operTypeLabelOf } from '@/utils/fileversion/operType'
import { searchProjects } from '@/api/fileversion/project'
import { createIndOrder, getIndOrderByAssign,
  indParamLogs, listBoundIndOrder, getIndOrderGroupAssign, getIndOrderByVersion,
  listUnboundIndOrder, bindIndOrder, getIndOrderByCombo, suggestIndCode,
  getIndParam } from '@/api/fileversion/indparam'
import { sleepDevTask } from '@/api/fileversion/devtask'
import { indModuleOptions } from '@/api/fileversion/indmodule'
import {
  GROUP_LINES,
  groupLabel as groupLabelOf,
  PROJECT_TYPES as PROJECT_TYPE_OPTIONS,
  TASK_CATEGORIES as TASK_CATEGORY_OPTIONS
} from '@/utils/fileversion/dict'
import { devLabel } from '@/utils/fileversion/format'
import { listChecklistFilesByOrder } from '@/api/fileversion/indchecklist'
import SvnResourceDrawer from '../components/SvnResourceDrawer'

// 操作日志里排除的类型（下载类与逐工序派发无关）
const HIDDEN_OPER_TYPES = ['download', 'download_version']

/** 工单日志里要在派发页展示的类型 */
const ORDER_LOG_TYPES = ['create', 'bind', 'assign', 'rework', 'sleep', 'wake']

const ORDER_LOG_LABELS = {
  create: '建单',
  bind: '挂单',
  assign: '派发',
  rework: '返工',
  sleep: '休眠',
  wake: '重启'
}

export default {
  name: 'DispatchWorkbench',
  components: { SvnResourceDrawer },
  data() {
    return {
      // 入参（从 query 拿）
      fileId: null,
      assignId: null,
      // 无需求表补派：目标任务 ID（有表任务为 null）
      taskId: null,
      groupCode: 'system',
      fileName: '',
      reqCode: '',
      // 临时派单（返工）入口进来：允许给已有需求表补写开发需求列表
      isTempDispatch: false,
      // 需求列表预填的来源：task / file / project / none（project 时界面提示兜底）
      reqPrefillSource: 'none',
      // 无需求表：本次进页已派过的工序编码。刷新即重置，只用于防误点
      noFileDispatched: [],

      // 建工业化单弹窗
      indOrderSaving: false,
      indOrderForm: { reqFileName: '', chipModel: '', dataType: '正式数据', industrialCode: '' },
      moduleOptions: [],
      // 当前派发记录挂的工业化单（查已有单时带入）
      indOrderId: null,
      /** 工业化组建单/选单卡片是否展开；默认收起，直接进工作台 */
      showPickCard: false,
      indOrderCode: '',
      indOrderDataType: '',
      /* 旧方式已派过人的表：不要求建工业化单，直接派工序 */
      legacyAssigned: false,

      /* 该单的检查表附件：平铺展示 */
      checklistFiles: [],
      checklistLoading: false,
      /* 附件抽屉 */
      clVisible: false,
      clUrls: [],
      clTitle: '',

      loading: false,
      submitting: false,
      /** 「结束本线」提交中 */
      ending: false,
      // 所有支线及其工序
      lines: [],
      // 当前选中/可派的工序
      current: null,
      devUsers: [],
      logs: [],
      // 派发页日志：需求表日志 + 工单日志合并
      fileLogs: [],
      orderLogs: [],
      // 工业化组核对版本/单与选单卡片
      versionId: null,
      paramId: null,
      pickedOrderId: null,
      boundOrders: [],
      boundLoading: false,
      // 建单时选需求表与版本
      reqFileOptions: [],
      reqFileLoading: false,
      versionOptions: [],
      // 历史任务挂单
      bindVisible: false,
      bindSaving: false,
      bindKeyword: '',
      bindOrderId: null,
      bindOrderOptions: [],
      bindFileId: null,
      bindVersionId: null,
      bindReqFiles: [],
      bindVersions: [],
      bindLoading: false,
      bindFileLoading: false,
      nextNoPreview: '',
      // 项目候选（仅系统线），带已挂表数 / 最近派发旁证供重名时区分
      projectCandidates: [],
      // 通过候选选中的项目（{projectId, projectName}）；未经选中则为 null
      selectedProject: null,
      /*
       * 所选项目是否真的带出了属性（项目类型 / 分类）。
       * 带不出值时三者不锁，由用户填写。
       */
      hasProjectAttrs: false,
      // 本组「待派发」列表 —— 「一起派」清单的数据源；进页时取一次
      pendingList: [],
      // 临时派单：「一起派」清单的数据源 —— 同项目下的其他已归档表
      tempProjectFiles: [],
      // 勾选一起派发的其他表（当前表恒派，不在此列）
      checkedFileIds: [],
      // 从 query 带下来的初选表：init 后会重新回填一次
      presetFileIds: [],
      // 当前派发所属组合（组合派发时由 query 传入）
      currentComboId: null,
      // 组合已有未结单任务（query 带下来）：为真时继续派发不要求建单
      comboHasTask: false,
      // 当前支线：工业化线由开关在「开发 / 测试」间切换，左侧只展示它的工序
      activeLine: null,
      form: {
        devUserId: null,
        expectFinishTime: '',
        remark: '',
        projectType: '',
        category: '',
        orderNo: '',
        // 项目名称 / 选中的已有项目 ID（仅系统线提交）
        projectName: '',
        projectId: null,
        // 模块与数据类型：工业化线派组包及后续工序且尚未建单时，据它建单
        chipModel: '',
        dataType: '正式数据',
        // 开发需求列表：仅「无需求表建任务」时由派发人员填写
        requirementList: ['']
      }
    }
  },
  computed: {
    PROJECT_TYPES() { return PROJECT_TYPE_OPTIONS },
    TASK_CATEGORIES() { return TASK_CATEGORY_OPTIONS },
    /*
     * 开发需求列表编辑器：系统线且（临时派单、或无需求表建任务）时显示。
     * 普通逐工序派发不显示 —— 条目在审核派发时已录入，避免两处来源打架。
     */
    showRequirementEditor() {
      return this.isSystemLine && (this.isTempDispatch || !this.fileId)
    },
    isSystemLine() {
      return this.groupCode === 'system'
    },
    /**
     * 项目类型 / 分类 / 施工单号是否锁定。
     * 条件：系统线、且所选项目确实带出了属性。
     */
    projectFieldsLocked() {
      return this.isSystemLine && this.hasProjectAttrs
    },
    /**
     * 可「一起派」的其他需求表：本组待派列表中排除当前表、
     * 已派过本线的表、以及无需求表的派发。
     */
    otherFiles() {
      if (!this.isSystemLine || !this.fileId) {
        return []
      }
      /*
       * 候选源：
       *   待分派 → pendingList（已派到本组、还没派人）
       *   临时派单 → tempProjectFiles（同项目已归档表）
       *     临时派单不经过待派发列表，用 pendingList 永远是空的。
       */
      const source = this.isTempDispatch ? this.tempProjectFiles : this.pendingList
      if (!source || !source.length) {
        return []
      }
      // 系统线的支线码取自工序定义，不硬编码
      const lineCode = (this.lines[0] && this.lines[0].lineType) || 'system'
      return source.filter(
        f => f.fileId !== this.fileId &&
          f.inProgress !== '1' &&
          String(f.dispatchedLines || '').split(',').indexOf(lineCode) < 0 &&
          // 只允许「尚无项目」或「已属本项目」的表，避免跨项目搬表
          (!f.projectId || f.projectId === this.form.projectId))
    },
    groupLabel() {
      return groupLabelOf(this.groupCode)
    },
    /** 本次要派的支线（按组固定；工业化线合并后每组只有一条） */
    lineSummary() {
      return (this.lines || []).map(l => l.label).join(' / ') || '--'
    },
    /**
     * 工业化组的建单 / 选单卡片：由页头按钮打开，不作为进页前置。
     * 派发默认直接进工作台。
     */
    needPickOrder() {
      return this.groupCode === 'industrial' && this.showPickCard
    },
    /** 工业化组才能打开建单 / 选单卡片 */
    canSwapIndOrder() {
      return this.groupCode === 'industrial'
    },
    /** 工业化任务已挂工序时可点休眠：休眠挂在任务上，与是否建单无关 */
    canSleepOrder() {
      if (this.groupCode !== 'industrial') {
        return false
      }
      return !!this.sleepTargetTaskId
    },
    /** 当前可休眠的任务：优先当前工序所属任务，否则回退本页带入的任务 */
    sleepTargetTaskId() {
      const p = this.current
      if (p && p.taskId) {
        return p.taskId
      }
      if (this.taskId) {
        return this.taskId
      }
      const hit = (this.activeProcesses || []).find(x => x.taskId)
      return hit ? hit.taskId : null
    },
    /** 当前展示的支线对象（activeLine 对应的那条） */
    activeLineObj() {
      return (this.lines || []).find(l => l.lineType === this.activeLine) || null
    },
    /** 当前支线下的工序（左侧步骤条与进度都基于它） */
    activeProcesses() {
      const l = this.activeLineObj
      return l ? (l.processes || []) : []
    },
    /** 上一轮已结束、本次是新一轮：任一工序带该标记即可 */
    previousRoundClosed() {
      return this.activeProcesses.some(p => p.previousRoundClosed)
    },
    /** 是否显示左侧「工序进度」（标题 + x/y + 进度条）：仅工业化线 */
    showLineProgress() {
      return this.groupCode === 'industrial'
    },
    /**
     * 派组包及其后工序且尚未建单时才需要模块与数据类型。
     * 这两项决定末端工序与单号前缀，建单时就要定下来。
     */
    needIndOrderInfo() {
      if (this.groupCode !== 'industrial' || this.indOrderId) {
        return false
      }
      const p = this.current
      return !!p && (p.processCode === 'ind_package'
        || p.processCode === 'ind_inspect' || p.processCode === 'ind_ppt_test')
    },
    /** 已完结的工序数（'2' 验收通过 / '9' 已作废），仅统计当前支线 */
    doneCount() {
      return this.activeProcesses.filter(p => p.finished).length
    },
    totalCount() {
      return this.activeProcesses.length
    },
    pct() {
      return this.totalCount ? Math.round(this.doneCount * 100 / this.totalCount) : 0
    },
    /**
     * 是否可「结束本线」：工业化组、已有工序记录、且本段工作已收口。
     * <p>
     * 三个条件缺一不可：
     *   ① 有待验收 / 进行中的工序时不能结束（不能绕过验收）；
     *   ② 本次是新一轮（上一轮已结束）时 listProcessDefs 会清空 dispatched，
     *      此时没东西可结束，留给真派出去的工序。
     *   ③ 必须还有未派出的后续工序，否则本就已完成。
     */
    canEndLine() {
      // 有组级派发记录，或是已派发的组合 —— 两者都有可终止的对象
      if ((!this.assignId && !this.currentComboId) || this.groupCode !== 'industrial') {
        return false
      }
      const ps = this.activeProcesses
      if (!ps.length) {
        return false
      }
      if (ps.some(p => p.status === '0' || p.status === '1')) {
        return false
      }
      const hasRecord = ps.some(p => p.dispatched || p.status != null)
      const hasPending = ps.some(p => !p.dispatched && p.status == null)
      return hasRecord && hasPending
    },
    lockText() {
      if (this.loading) {
        return '正在读取工序定义…'
      }
      if (!this.totalCount) {
        return '这条线没有工序定义'
      }
      const waiting = this.activeProcesses.find(p => p.status === '0' || p.dispatched)
      if (waiting) {
        return '「' + waiting.processName + '」已派发，等它完结后下一道才能派'
      }
      return '本组暂无可派发的工序'
    }
  },
  watch: {
    /* 同一路由换 query 时组件实例会被复用、created 不执行，这里同步一次，保证页面与地址栏一致 */
    '$route.query'(q) {
      this.applyQuery(q || {})
    },
    /* 切到另一个工业化单时重载该单的检查表附件 */
    indOrderId(id) {
      this.loadChecklistFiles(id)
    }
  },
  created() {
    this.applyQuery(this.$route.query || {})
  },
  mounted() {
    /*
     * 日期面板里再点一次已选中的那天，等同点「确定」。
     *
     * element 的 el-date-picker 只对外抛 focus / blur / change / input，
     * 没有面板内点击事件；点日期时 emitInput 同步执行、但因为 showTime
     * 面板会保持打开（picker.vue 的 $on('pick') 里 visible=true）。
     *
     * 所以只能在 document 捕获阶段拦点击。判断与收尾全走 DOM：
     *   命中 panel 内的 td.current  →  点面板自带的「确定」按钮。
     * 不去碰 picker 实例的 popperElm / pickerVisible / handleClose，
     * 那些是内部成员，取不到就静默失效。
     */
    this.panelClickHandler = (e) => this.handlePanelClick(e)
    document.addEventListener('click', this.panelClickHandler, true)
  },
  beforeDestroy() {
    if (this.panelClickHandler) {
      document.removeEventListener('click', this.panelClickHandler, true)
      this.panelClickHandler = null
    }
  },
  methods: {
    /**
     * 点日期面板里已选中的那天 → 关面板，等价点「确定」。
     * <p>
     * `current` 由 date-table 的 getCellClasses 加在「已选中且本月可选」的 td 上，
     * 上 / 下月的溢出格不会有，所以不用自己换算年月。
     * v-model 为空时不存在 current 格，首次点选不受影响。
     * <p>
     * 用 setTimeout(0) 而非 $nextTick：等 element 把这次点击的
     * handleDatePick → emitInput → 父组件重渲染全部走完，
     * panel.value 同步到新值，再点确定才不会确认到旧日期。
     */
    handlePanelClick(e) {
      const target = e.target
      if (!target || !target.closest) {
        return
      }
      const panel = target.closest('.el-picker-panel.el-date-picker')
      if (!panel) {
        return
      }
      const cell = target.closest('td')
      if (!cell || !cell.classList || !cell.classList.contains('current')) {
        return
      }
      /*
       * footer 里两个按钮：
       *   第一个「此刻」是 el-button type="text"
       *   第二个「确定」是 el-button plain（带 is-plain，无 --text）
       * 取 is-plain 那个，不要按顺序取。
       */
      const okBtn = panel.querySelector('.el-picker-panel__footer button.el-button.is-plain')
      if (!okBtn) {
        return
      }
      setTimeout(() => {
        // 面板可能已被别的路径关掉（比如用户同时点了别处），此时不再重复确认
        if (okBtn.offsetParent !== null) {
          okBtn.click()
        }
      }, 0)
    },
    /** 把 query 同步到组件状态并重新初始化 */
    applyQuery(q) {
      this.fileId = q.fileId || null
      this.versionId = q.versionId || null
      this.paramId = q.paramId || null
      // 选单派发已指定工业化单，直接进工作台，不再走建单态
      this.indOrderId = q.paramId || null
      // 'TASK:' / 'COMBO:' 是待派发列表合成的身份，不是真实派发记录，不能当 assignId 用
      const rawAssign = q.assignId ? String(q.assignId) : ''
      this.assignId = (rawAssign && rawAssign.indexOf('TASK:') !== 0
        && rawAssign.indexOf('COMBO:') !== 0) ? q.assignId : null
      this.taskId = q.taskId || null
      this.groupCode = q.groupCode || 'system'
      this.fileName = q.fileName || ''
      this.reqCode = q.reqCode || ''
      this.isTempDispatch = q.temp === '1' || q.temp === 1 || q.temp === true
      /*
       * 复位表单：先清空与本次文件无关的派发参数与项目选择，再按 query 预填。
       */
      this.resetForm()
      /*
       * 多表：临时派单弹窗一次勾了多张时，query 里是逗号分隔的 fileIds。
       * 必须在 resetForm 之后写：它会清空 checkedFileIds。
       * 第一张作为主表（已由调用方放进 fileId），其余进勾选清单。
       */
      const ids = String(q.fileIds || '')
        .split(',')
        .map(s => s.trim())
        .filter(s => s && s !== this.fileId)
      this.checkedFileIds = ids
      // pickDefault 会再 resetForm 一次，所以要留一份，init 完成后回填
      this.presetFileIds = ids.slice()
      // 组合派发：任务挂到组合上，防重与结单按组合而不按表
      this.currentComboId = q.comboId || null
      this.comboHasTask = q.comboHasTask === '1' || q.comboHasTask === 1 || q.comboHasTask === true
      // 旧方式已派过人的表：沿用逐工序派人，不转建单流程
      this.legacyAssigned = q.legacyAssigned === '1' || q.legacyAssigned === 1 || q.legacyAssigned === true
      this.hasProjectAttrs = false
      this.form.projectType = ''
      this.form.category = ''
      this.form.orderNo = ''
      this.selectedProject = null
      this.projectCandidates = []
      // 清空「一起派」清单，避免换表首帧显示上一张表的清单
      this.pendingList = []
      // 换表就重算本次派发记录
      this.noFileDispatched = []
      // 需求列表随表变：换表时先清空，再由 loadRequirementPrefill 预填
      this.reqPrefillSource = 'none'
      this.form.requirementList = ['']
      /*
       * 从待分派合并行进来时带项目（projectId + projectName），预填为已选中项目；
       * 未带项目时保持为空，由用户输入。
       */
      const pid = q.projectId || null
      const pname = q.projectName || ''
      if (pid && pname) {
        this.selectedProject = { projectId: pid, projectName: pname }
        this.form.projectName = pname
        this.form.projectId = pid
        // 按项目带出项目类型 / 分类 / 施工单号（异步）
        this.fillProjectAttrs(pid, pname)
      } else {
        // 非合并行（无 projectId）：项目相关保持空，由用户输入
        this.form.projectName = ''
        this.form.projectId = null
      }
      // 工业化组：默认直接进工作台，建单/选单由页头按钮打开
      if (this.needPickOrder) {
        this.initPickForm()
        return
      }
      this.init()
    },
    /** 查当前单：地址上已有单号就用这张；没有才按组合或版本取最新一张 */
    loadIndOrder() {
      if (this.groupCode !== 'industrial' || this.taskId) {
        return
      }
      const apply = (o) => {
        if (!o || !o.paramId) {
          return
        }
        this.indOrderId = o.paramId
        this.indOrderCode = o.industrialCode || ''
        this.indOrderDataType = o.dataType || ''
        if (o.versionId && !this.versionId) {
          this.versionId = o.versionId
        }
        this.reloadProcessDefs()
        this.loadOrderLogs()
      }
      let req
      if (this.indOrderId) {
        req = getIndParam(this.indOrderId)
      } else if (this.currentComboId) {
        req = getIndOrderByCombo(this.currentComboId)
      } else if (this.fileId) {
        req = this.versionId
          ? getIndOrderByVersion(this.fileId, this.versionId)
          : getIndOrderByAssign(this.assignId, this.fileId)
      } else {
        return
      }
      req.then(res => apply(res && res.data)).catch(() => {})
    },
    init() {
      const defs = GROUP_LINES[this.groupCode] || []
      this.lines = defs.map(l => ({ lineType: l.lineType, label: l.label, processes: [] }))
      this.loading = true
      this.loadDevUsers()
      this.loadLogs()
      this.loadPendingList()
      this.loadTempProjectFiles()
      this.loadRequirementPrefill()
      this.loadIndOrder()
      // 工业化组派组包时要建单，模块下拉与版本列表先备好
      if (this.groupCode === 'industrial') {
        if (!this.moduleOptions.length) {
          indModuleOptions().then(res => {
            this.moduleOptions = res.data || []
          }).catch(() => {})
        }
        // 建单要用版本号；未带 versionId 时从当前版本取
        if (this.fileId && !this.currentComboId && !this.versionOptions.length) {
          this.loadVersions(this.fileId)
        }
      }
      // 每条支线的工序定义并发拉，全部回来后再定位「当前可派的那一道」
      Promise.all(this.lines.map(line => this.loadProcessDefs(line))).then(() => {
        this.loading = false
        this.pickDefault()
        // pickDefault 会 resetForm 清空勾选，这里把 query 带下来的初选回填
        this.checkedFileIds = this.presetFileIds.slice()
      }).catch(() => {
        this.loading = false
      })
      this.refreshNextNo()
    },
    /** 取某条支线的工序定义；派发可用性（dispatchable）由后端算好 */
    loadProcessDefs(line) {
      return processDefs(line.lineType, this.fileId, this.taskId, this.currentComboId, this.assignId,
        this.indOrderId || null).then(res => {
        const defs = res.data || []
        line.processes = defs.map(d => ({
          processId: d.processId || null,
          // 任务 ID：休眠挂在任务上
          taskId: d.taskId || null,
          processCode: d.processCode,
          processName: d.processName,
          // lineType / lineLabel 必须落在工序对象本身：步骤条选中后提交依赖它
          lineType: line.lineType,
          lineLabel: line.label,
          seqNo: d.seqNo || null,
          needAttach: d.needAttach,
          dispatched: !!d.dispatched,
          finished: !!d.finished,
          dispatchable: !!d.dispatchable,
          // 被派发人员结束本线跳过的工序：status='9' 且备注带标记，显示为「不适用」
          notApplicable: /^【不适用】/.test(d.devRemark || ''),
          // 上一轮已结束、本页是新一轮的开工视图
          previousRoundClosed: !!d.previousRoundClosed,
          // 下面几个是工序记录里的（没派过时后端返回 null）
          status: d.status == null ? null : String(d.status),
          devUserName: d.devUserName || '',
          // 工序开发人昵称，后端按 dev_user_id 关联 sys_user 给出
          devUserNickName: d.devUserNickName || '',
          devFinishTime: d.devFinishTime || '',
          devRemark: d.devRemark || ''
        }))
        /*
         * 无需求表且本次为新建（无 taskId）：后端不返回「已派」（每次进页都是干净的），
         * 本次已派过的工序由本地标记锁住，避免连点建出多条任务。
         * 补派到已有任务时后端直接给了真实状态，不需要本地标记。
         */
        if (!this.fileId && !this.taskId && this.noFileDispatched.length) {
          line.processes.forEach(p => {
            if (this.noFileDispatched.indexOf(p.processCode) >= 0) {
              p.dispatched = true
              p.dispatchable = false
            }
          })
        }
      }).catch(() => {
        line.processes = []
      })
    },
    /** 单变了（建单/挂单/休眠恢复）重拉工序：末端二选一跟着数据类型变 */
    reloadProcessDefs() {
      Promise.all(this.lines.map(line => this.loadProcessDefs(line))).then(() => {
        this.pickDefault()
        this.checkedFileIds = this.presetFileIds.slice()
      }).catch(() => {})
    },
    loadDevUsers() {
      listDevUsers(this.groupCode).then(res => {
        this.devUsers = (res.data || []).filter(u => u && u.userId)
      }).catch(() => {
        this.devUsers = []
      })
    },
    /** 预填开发需求列表：任务级 → 表级 → 项目级兜底；记录来源以便界面提示 */
    loadRequirementPrefill() {
      if (!this.showRequirementEditor || !this.fileId) {
        return
      }
      const lineType = (this.lines[0] && this.lines[0].lineType) || this.groupCode
      reqItems(this.fileId, lineType).then(res => {
        const rows = (res.data || []).map(s => (s == null ? '' : String(s)))
        // source 由后端给：task / file / project / none
        this.reqPrefillSource = res.source || 'none'
        // 用户已动手编辑时不覆盖
        const untouched = this.form.requirementList.length === 1 && !this.form.requirementList[0]
        if (rows.length && untouched) {
          this.form.requirementList = rows
        }
      }).catch(() => {
        this.reqPrefillSource = 'none'
      })
    },
    /**
     * 项目名称远程检索。
     * el-autocomplete 要求候选项带 value 字段，这里按它的形状铺平接口数据。
     */
    fetchProjects(qs, cb) {
      searchProjects(qs).then(res => {
        const rows = res.data || []
        this.projectCandidates = rows.map(p => ({
          projectId: p.projectId,
          projectName: p.projectName,
          fileCount: (p.fileCount === null || p.fileCount === undefined) ? 0 : p.fileCount,
          // 该项目已有的系统线任务数；选中后提示「本次将新建第 N+1 个」
          taskCount: (p.taskCount === null || p.taskCount === undefined) ? 0 : p.taskCount,
          // 日期统一走 parseTime（全局 mixin），兼容时间戳与字符串
          lastDate: p.lastAssignTime ? this.parseTime(p.lastAssignTime, '{y}-{m}-{d}') : '--',
          // 项目属性（项目类型 / 分类 / 施工单号）：选中候选时用于回填，无值时归一成空串
          projectType: p.projectType || '',
          category: p.category || '',
          orderNo: p.orderNo || '',
          value: p.projectName
        }))
        cb(this.projectCandidates)
      }).catch(() => {
        this.projectCandidates = []
        cb([])
      })
    },
    /**
     * 选中已有项目：记下 projectId 并回填项目类型 / 分类 / 施工单号。
     * 三者由后端候选接口一并返回；带不出值时保持解锁，由用户填。
     */
    onProjectPick(item) {
      this.$set(this.form, 'projectName', item.projectName)
      this.$set(this.form, 'projectId', item.projectId)
      // 单独记一份「选中的项目」：候选列表随输入刷新，不能依赖它做判断
      this.selectedProject = {
        projectId: item.projectId,
        projectName: item.projectName,
        taskCount: (item.taskCount === null || item.taskCount === undefined) ? 0 : item.taskCount
      }
      this.$set(this.form, 'projectType', item.projectType || '')
      this.$set(this.form, 'category', item.category || '')
      this.$set(this.form, 'orderNo', item.orderNo || '')
      // 项目类型与分类都是必填项，须两者齐备才锁定三个字段
      this.hasProjectAttrs = !!(item.projectType && item.category)
      this.refreshNextNo()
      // 临时派单的「一起派」候选跟着项目走
      this.loadTempProjectFiles()
    },
    /**
     * 项目名称手工改动：与所选项目名不一致时解除绑定并清掉带出的属性。
     */
    onProjectNameInput(val) {
      const sp = this.selectedProject
      if (sp && val !== sp.projectName) {
        this.selectedProject = null
        this.hasProjectAttrs = false
        this.$set(this.form, 'projectId', null)
        this.$set(this.form, 'projectType', '')
        this.$set(this.form, 'category', '')
        this.$set(this.form, 'orderNo', '')
        this.refreshNextNo()
      }
    },
    /**
     * 按 projectId 回填项目类型 / 分类 / 施工单号（走候选检索接口按 ID 精确挑出）。
     * 回填前再验一次仍是该项目。
     */
    fillProjectAttrs(projectId, projectName) {
      if (!projectId || !projectName) {
        return
      }
      searchProjects(projectName).then(res => {
        if (this.form.projectId !== projectId) {
          return
        }
        const hit = (res.data || []).find(p => p.projectId === projectId)
        if (!hit) {
          return
        }
        this.$set(this.form, 'projectType', hit.projectType || '')
        this.$set(this.form, 'category', hit.category || '')
        this.$set(this.form, 'orderNo', hit.orderNo || '')
        // 同步任务数：从待分派合并行进来时也要能提示「将新建第 N+1 个」
        this.selectedProject = {
          projectId: projectId,
          projectName: projectName,
          taskCount: (hit.taskCount === null || hit.taskCount === undefined) ? 0 : hit.taskCount
        }
        this.hasProjectAttrs = !!(hit.projectType && hit.category)
        this.refreshNextNo()
      }).catch(() => {})
    },
 /**
     * 本组「待派发」列表 —— 「一次派发多个需求表」待选清单的数据源。
     */
    loadPendingList() {
      if (!this.isSystemLine) {
        this.pendingList = []
        return
      }
      pendingDispatch(this.groupCode).then(res => {
        this.pendingList = res.data || []
      }).catch(() => {
        this.pendingList = []
      })
    },
    /**
     * 临时派单：「一起派」候选改为同项目下的其他已归档表。
     * 临时派单不经过待派发列表，pendingList 永远是空的。
     */
    loadTempProjectFiles() {
      if (!this.isSystemLine || !this.isTempDispatch || !this.form.projectId) {
        this.tempProjectFiles = []
        return
      }
      searchArchivedByProject(this.form.projectId, this.fileId).then(res => {
        this.tempProjectFiles = res.data || []
      }).catch(() => {
        this.tempProjectFiles = []
      })
    },
    /**
     * 提交时要派发的一组需求表 ID：当前表恒在首位，其余为勾选项。
     * 只收当前可见的勾选（与 otherFiles 求交集）；只有一张时返回 null。
     */
    effectiveFileIds() {
      // 组合派发：query 已带全部成员，按原顺序提交，不再受系统线限制
      // presetFileIds 不含主表（它已在 fileId 里），所以非空即代表多表
      if (this.presetFileIds && this.presetFileIds.length > 0) {
        const preset = []
        const push = id => { if (id && preset.indexOf(id) === -1) preset.push(id) }
        push(this.fileId)
        this.presetFileIds.forEach(push)
        return preset.length > 1 ? preset : null
      }
      if (!this.isSystemLine || !this.fileId) {
        return null
      }
      const visible = {}
      // 当前表永远可见（它不列在 otherFiles 里）
      visible[this.fileId] = true
      this.otherFiles.forEach(f => { visible[f.fileId] = true })

      const ids = [this.fileId]
      this.checkedFileIds.forEach(id => {
        if (id && visible[id] && ids.indexOf(id) === -1) {
          ids.push(id)
        }
      })
      return ids.length > 1 ? ids : null
    },
    loadLogs() {
      if (!this.fileId) {
        this.logs = []
        this.orderLogs = []
        return
      }
      listFileOperLog({ fileId: this.fileId, pageNum: 1, pageSize: 30 }).then(res => {
        const rows = res.rows || res.data || []
        // 下载类日志不在此页展示（见 HIDDEN_OPER_TYPES）
        this.fileLogs = rows.filter(l => HIDDEN_OPER_TYPES.indexOf(l.operType) === -1)
        this.mergeLogs()
      }).catch(() => {
        this.fileLogs = []
        this.mergeLogs()
      })
      this.loadOrderLogs()
    },
    /** 加载该工业化单的检查表附件，平铺展示 */
    loadChecklistFiles(paramId) {
      if (!paramId) {
        this.checklistFiles = []
        return
      }
      this.checklistLoading = true
      listChecklistFilesByOrder(paramId).then(res => {
        this.checklistFiles = res.data || []
      }).catch(() => {
        this.checklistFiles = []
      }).finally(() => {
        this.checklistLoading = false
      })
    },
    /** 文件名后缀，展示类型用 */
    fileExt(name) {
      if (!name) {
        return ''
      }
      const i = name.lastIndexOf('.')
      return i > 0 ? name.substring(i + 1).toUpperCase() : ''
    },
    /** 打开单个附件，抽屉只放这一条 */
    openChecklistFile(row) {
      if (!row || !row.svnUrl) {
        return
      }
      this.clUrls = [{ url: row.svnUrl, name: row.fileName }]
      this.clTitle = row.fileName || ''
      this.clVisible = true
    },
    /** 工单日志：建单 / 挂单 / 派发 / 返工 / 休眠 / 重启 */
    loadOrderLogs() {
      if (!this.indOrderId) {
        this.orderLogs = []
        this.mergeLogs()
        return
      }
      indParamLogs(this.indOrderId).then(res => {
        const rows = res.data || []
        this.orderLogs = rows.filter(l => ORDER_LOG_TYPES.indexOf(l.changeType) !== -1)
        this.mergeLogs()
      }).catch(() => {
        this.orderLogs = []
        this.mergeLogs()
      })
    },
    /** 需求表日志 + 工单日志按时间倒序合并 */
    mergeLogs() {
      const norm = (l, kind) => ({
        kind: kind,
        title: kind === 'order'
          ? (ORDER_LOG_LABELS[l.changeType] || l.changeType) + '：' + (l.fieldName || '')
          : this.operTypeLabel(l.operType),
        detail: kind === 'order'
          ? ((l.oldValue ? l.oldValue + ' → ' : '') + (l.newValue || ''))
          : '',
        user: kind === 'order' ? l.operBy : (l.operUserNickName || l.operUserName || ''),
        time: kind === 'order' ? l.operTime : (l.createTime || l.create_time)
      })
      const all = (this.fileLogs || []).map(x => norm(x, 'file'))
        .concat((this.orderLogs || []).map(x => norm(x, 'order')))
      all.sort((a, b) => String(b.time || '').localeCompare(String(a.time || '')))
      this.logs = all
    },
    /** 操作类型中文名：把 oper_type 的英文标识翻成中文，未登记的回落为「其他操作」 */
    operTypeLabel(operType) {
      return operTypeLabelOf(operType)
    },
    /**
     * 定位默认展示的支线与工序：优先已派发未完结的支线，
     * 其次第一条有可派工序的支线。
     */
    pickDefault() {
      const lines = this.lines || []
      // 1) 优先：有已派发但未完结工序的支线
      let target = lines.find(
        l => (l.processes || []).some(p => p.dispatched && !p.finished))
      // 2) 其次：已被选过的支线（另一条会被锁）
      if (!target) {
        target = lines.find(l => this.lineHasTask(l))
      }
      // 3) 再次：未被锁且第一条有可派工序的
      if (!target) {
        target = lines.find(
          l => !this.isLineLocked(l) && (l.processes || []).some(p => p.dispatchable))
      }
      // 4) 兼底：第一条未被锁的
      if (!target) {
        target = lines.find(l => !this.isLineLocked(l))
      }
      // 5) 最后：第一条
      if (!target) {
        target = lines[0] || null
      }
      this.activeLine = target ? target.lineType : null
      // current 只在当前支线里找 —— 没有可派的就置空，右侧显示锁提示
      this.current = this.activeProcesses.find(p => p.dispatchable) || null
      this.resetForm()
    },
    /** 某条支线是否已被选过：任一道工序已有记录（派发即建任务） */
    lineHasTask(line) {
      return (line && line.processes || []).some(
        p => p.dispatched || p.finished || p.status != null)
    },
    /**
     * 工业化二选一：本线未被选过而另一条已被选过时锁定；
     * 两条都被选过时都不锁。
     */
    isLineLocked(line) {
      if (!line || this.lineHasTask(line)) {
        return false
      }
      return (this.lines || []).some(
        x => x.lineType !== line.lineType && this.lineHasTask(x))
    },
    /** 点左侧步骤条切换当前工序（只允许切到可派的） */
    pick(p) {
      if (!p.dispatchable) {
        return
      }
      this.current = p
      this.resetForm()
    },
    resetForm() {
      this.$set(this.form, 'devUserId', null)
      this.$set(this.form, 'expectFinishTime', '')
      this.$set(this.form, 'remark', '')
      // 派完一道工序即重置勾选，避免带到下一次
      this.checkedFileIds = []
    },
    /**
     * 承接人展示：昵称（用户名）。
     * 与任务详情页同一口径：没昵称或昵称等于账号时只显示账号。
     */
    devLabel,
    /** 「序」按数值排序，未派过的工序序号为空，排在末尾 */
    sortBySeqNo(a, b) {
      const va = a ? a.seqNo : null
      const vb = b ? b.seqNo : null
      const blankA = va === null || va === undefined || va === ''
      const blankB = vb === null || vb === undefined || vb === ''
      if (blankA && blankB) {
        return 0
      }
      if (blankA) {
        return 1
      }
      if (blankB) {
        return -1
      }
      return Number(va) - Number(vb)
    },
    /** 状态按码值排序，未派过的工序无状态，排在末尾 */
    sortByStatusCode(a, b) {
      const va = a ? a.status : null
      const vb = b ? b.status : null
      const blankA = va === null || va === undefined || va === ''
      const blankB = vb === null || vb === undefined || vb === ''
      if (blankA && blankB) {
        return 0
      }
      if (blankA) {
        return 1
      }
      if (blankB) {
        return -1
      }
      return String(va).localeCompare(String(vb))
    },
    /**
     * 工序状态文案。
     * status 以工序记录为准；没派过（记录不存在）时回退到 dispatchable 推导。
     */
    processStateText(p) {
      const st = p.status
      if (st === '2') return '已完成'
      if (st === '9') return p.notApplicable ? '不适用' : '已作废'
      if (st === '1') return '待验收'
      if (st === '0') return '进行中'
      if (p.dispatched) return '已派'
      if (!p.dispatchable) return '待前置完成'
      return '待派发'
    },
    stepClass(p) {
      return {
        'step-done': p.finished || p.status === '2' || p.status === '9',
        'step-skip': p.notApplicable,
        'step-active': this.current && this.current.processCode === p.processCode,
        'step-locked': !p.dispatchable
      }
    },
    goBack() {
      this.$router.push({ path: '/mytask', query: { tab: 'pendingAssign' } })
    },
    /* ---------- 无单态：建单 / 换单 ---------- */
    /** 进页初始化建单表单；从待派发行进来时 fileId 已带，组合行带 comboId */
    initPickForm() {
      this.indOrderForm = {
        paramId: '',
        fileId: this.fileId || '',
        versionId: this.versionId || '',
        comboId: this.currentComboId || '',
        reqFileName: this.fileName,
        chipModel: '',
        dataType: '正式数据',
        industrialCode: ''
      }
      this.reqFileOptions = []
      this.versionOptions = []
      if (!this.moduleOptions.length) {
        indModuleOptions().then(res => {
          this.moduleOptions = res.data || []
        }).catch(() => {})
      }
      // 组合没有单一版本，不拉版本列表
      if (this.fileId && !this.currentComboId) {
        this.loadVersions(this.fileId)
      }
      this.searchBoundOrders('')
    },
    /** 换单：打开建单/选单卡片 */
    backToPick() {
      this.showPickCard = true
      this.initPickForm()
    },
    submitIndOrder() {
      const f = this.indOrderForm
      if (!f.comboId && !f.fileId) {
        this.$message.warning('请选择需求表')
        return
      }
      if (!f.comboId && !f.versionId) {
        this.$message.warning('请选择需求表版本')
        return
      }
      if (!f.chipModel) {
        this.$message.warning('请选择模块')
        return
      }
      // 编号由承接组包的开发者在提交完成时填写，建单时可以为空
      this.indOrderSaving = true
      // 态一没带表名时，从选中的表里取
      const pickedFile = (this.reqFileOptions || []).find(x => x.fileId === f.fileId)
      const reqName = f.reqFileName || (pickedFile && pickedFile.fileName) || ''
      createIndOrder({
        reqFileName: reqName,
        fileId: f.comboId ? null : f.fileId,
        versionId: f.comboId ? null : f.versionId,
        comboId: f.comboId || null,
        chipModel: f.chipModel,
        dataType: f.dataType,
        industrialCode: f.industrialCode ? f.industrialCode.trim() : null
      }).then(res => {
        this.indOrderSaving = false
        const created = res && res.data
        if (created && created.paramId) {
          this.showPickCard = false
          this.indOrderId = created.paramId
          this.indOrderCode = created.industrialCode || ''
          this.indOrderDataType = created.dataType || ''
          // 组合没有单一版本，建完单直接进工作台
          if (created.comboId || f.comboId) {
            this.currentComboId = created.comboId || f.comboId
            this.init()
          } else {
            // 态一建完单要落到具体表版本，否则页面停在选单卡片
            this.fileId = created.fileId || f.fileId
            this.versionId = created.versionId || f.versionId
            // 建完单不再走旧表直派
            this.legacyAssigned = false
            this.resolveAssignThenInit()
          }
        }
        this.$modal.msgSuccess('工业化单已创建')
      }).catch(() => {
        this.indOrderSaving = false
      })
    },
    /* ---------- 态一：选单 / 选表选版本 ---------- */
    /** 选单下拉选项文本：需求表（版本）· 模块 · 数据类型 */
    boundOrderLabel(o) {
      if (!o) {
        return ''
      }
      const name = o.fileName || o.reqFileName || '（未命名）'
      const ver = o.versionName ? '（' + o.versionName + '）' : ''
      return name + ver + ' · ' + (o.chipModel || '--') + ' · ' + (o.dataType || '--')
    },
    /** 选单下拉：只列当前需求表下已绑版本的单 */
    searchBoundOrders(kw) {
      this.boundLoading = true
      listBoundIndOrder(kw || undefined, this.fileId || undefined).then(res => {
        this.boundOrders = res.data || []
        this.boundLoading = false
      }).catch(() => {
        this.boundLoading = false
      })
    },
    /** 选定单：带出 fileId/versionId/paramId，解析派发记录后进工作台 */
    usePickedOrder() {
      const o = (this.boundOrders || []).find(x => x.paramId === this.pickedOrderId)
      if (!o) {
        return
      }
      this.showPickCard = false
      this.paramId = o.paramId
      this.indOrderId = o.paramId
      this.indOrderCode = o.industrialCode || ''
      this.indOrderDataType = o.dataType || ''
      this.fileId = o.fileId
      this.versionId = o.versionId
      this.fileName = o.fileName || o.reqFileName || ''
      // 选已有单派发，不走旧表直派
      this.legacyAssigned = false
      this.resolveAssignThenInit()
    },
    /** 按 fileId+versionId 找工业化组的组级派发记录，再初始化工作台 */
    resolveAssignThenInit() {
      if (!this.fileId || !this.versionId) {
        this.$message.warning('该单未绑定需求表版本')
        return
      }
      getIndOrderGroupAssign(this.fileId, this.versionId).then(res => {
        const a = res && res.data
        if (!a || !a.assignId) {
          // 审核还没派到本组：展开建单卡片，不渲染空工作台
          this.assignId = null
          this.indOrderId = null
          this.indOrderCode = ''
          this.indOrderDataType = ''
          this.showPickCard = true
          this.initPickForm()
          this.$message.warning('该版本尚未派到工业化组')
          return
        }
        this.assignId = a.assignId
        this.init()
        this.loadLogs()
      }).catch(() => {})
    },
    /** 建单弹窗里搜已归档需求表 */
    searchReqFiles(kw) {
      this.reqFileLoading = true
      searchFiles(kw || undefined, 'industrial').then(res => {
        this.reqFileOptions = res.data || []
        this.reqFileLoading = false
      }).catch(() => {
        this.reqFileLoading = false
      })
    },
    /** 选完需求表：拉该表的版本 */
    onPickReqFile(fileId) {
      this.indOrderForm.versionId = ''
      this.versionOptions = []
      if (!fileId) {
        return
      }
      this.loadVersions(fileId)
    },
    /**
     * 模块或数据类型变化时重算建议单号。
     * 单号可手改，但两个要素一变就重新生成，避免前缀与模块段对不上。
     */
    refreshIndCode() {
      const f = this.indOrderForm
      if (!f.chipModel || !f.dataType) {
        return
      }
      suggestIndCode(f.chipModel, f.dataType).then(res => {
        if (res.data) {
          f.industrialCode = res.data
        }
      }).catch(() => {})
    },
    /** 拉某需求表的版本，默认选当前版 */
    loadVersions(fileId) {
      if (!fileId) {
        return
      }
      getFileVersionList(fileId).then(res => {
        const rows = res.data || res.rows || []
        this.versionOptions = rows.filter(v => !v.deleteFlag || v.deleteFlag === '0')
        const cur = this.versionOptions.find(v => v.isCurrent === '1')
        if (cur && !this.indOrderForm.versionId) {
          this.indOrderForm.versionId = cur.versionId
        }
      }).catch(() => {})
    },
    /* ---------- 历史任务挂单 ---------- */
    openBindDialog() {
      this.bindOrderId = null
      this.bindFileId = null
      this.bindVersionId = null
      this.bindReqFiles = []
      this.bindVersions = []
      this.bindVisible = true
      this.searchUnboundOrders('')
    },
    /** 未绑版本的历史单下拉 */
    searchUnboundOrders(kw) {
      this.bindLoading = true
      listUnboundIndOrder(kw || undefined).then(res => {
        this.bindOrderOptions = res.data || []
        this.bindLoading = false
      }).catch(() => {
        this.bindLoading = false
      })
    },
    /** 挂单时搜已归档需求表 */
    searchBindFiles(kw) {
      this.bindFileLoading = true
      searchFiles(kw || undefined, 'industrial').then(res => {
        this.bindReqFiles = res.data || []
        this.bindFileLoading = false
      }).catch(() => {
        this.bindFileLoading = false
      })
    },
    /** 选表后拉版本 */
    onBindFileChange(fileId) {
      this.bindVersionId = null
      this.bindVersions = []
      if (!fileId) {
        return
      }
      getFileVersionList(fileId).then(res => {
        const rows = res.data || res.rows || []
        this.bindVersions = rows.filter(v => !v.deleteFlag || v.deleteFlag === '0')
      }).catch(() => {})
    },
    submitBind() {
      if (!this.bindOrderId) {
        this.$message.warning('请选择历史单')
        return
      }
      if (!this.bindFileId || !this.bindVersionId) {
        this.$message.warning('请选择需求表与版本')
        return
      }
      this.bindSaving = true
      bindIndOrder(this.bindOrderId, {
        fileId: this.bindFileId,
        versionId: this.bindVersionId
      }).then(res => {
        this.bindSaving = false
        this.bindVisible = false
        this.$modal.msgSuccess((res && res.msg) || '已挂单')
      }).catch(() => {
        this.bindSaving = false
      })
    },
    /* ---------- 休眠 ---------- */
    doSleepOrder() {
      const taskId = this.sleepTargetTaskId
      if (!taskId) {
        this.$message.warning('当前任务还没有派出工序')
        return
      }
      const label = this.indOrderCode || this.fileName || '当前任务'
      this.$modal.confirm('休眠「' + label + '」？休眠后不在待派发与我的任务出现，需到待重启页恢复。').then(() => {
        return sleepDevTask(taskId)
      }).then(() => {
        this.$modal.msgSuccess('已休眠')
        this.goBack()
      }).catch(() => {})
    },
    /**
     * 结束本线：后续工序不需要做时，把未派出的工序标记为「不适用」。
     * <p>
     * 标为 '9' 的工序与「验收通过」同为完结，因此任务会被
     * advanceTaskIfProcessesDone 自动结单；工序明细里保留痕迹与原因。
     */
    handleEndLine() {
      const line = this.activeLineObj
      // 有工业化单时只结束这张单；组合没有组级派发记录时用 'COMBO:<id>'
      const assignRef = this.indOrderId
        ? ('ORDER:' + this.indOrderId)
        : (this.assignId || (this.currentComboId ? ('COMBO:' + this.currentComboId) : null))
      if (!line || !assignRef) {
        return
      }
      const pending = this.activeProcesses.filter(p => !p.dispatched && p.status == null)
      if (!pending.length) {
        return
      }
      const self = this
      this.$prompt(
        '后续工序将标记为「不适用」',
        '结束本线',
        {
          confirmButtonText: '确认结束',
          cancelButtonText: '取消',
          inputPlaceholder: '结束原因（可选）',
          inputType: 'textarea',
          inputValidator: () => true,
          type: 'warning'
        }
      ).then(({ value }) => {
        self.ending = true
        return terminateLine(assignRef, line.lineType, (value || '').trim() || null)
      }).then(res => {
        self.ending = false
        self.$modal.msgSuccess((res && res.msg) || '已结束本线')
        return self.reload()
      }).catch(err => {
        self.ending = false
        if (err === 'cancel' || err === 'close') {
          return
        }
      })
    },
    refreshNextNo() {
      const line = (this.lines && this.lines.length) ? this.lines[0].lineType : null
      if (!line) {
        this.nextNoPreview = ''
        return
      }
      nextTaskNo(this.form.category || null, line).then(res => {
        this.nextNoPreview = (res && res.taskNo) || ''
      }).catch(() => {
        this.nextNoPreview = ''
      })
    },
    /** 需求列表加一行 */
    addRequirement() {
      this.form.requirementList.push('')
    },
    /** 需求列表删一行（至少保留一条） */
    removeRequirement(idx) {
      if (this.form.requirementList.length <= 1) {
        return
      }
      this.form.requirementList.splice(idx, 1)
    },
    /** 提交当前工序 */
    submitCurrent() {
      const p = this.current
      if (!p) {
        return
      }
      // 已派过或正在提交：直接挡住，不重复调接口
      if (this.submitting || p.dispatched || !p.dispatchable) {
        return
      }
      if (this.isSystemLine) {
        if (!this.form.projectType) {
          this.$message.warning('请选择项目类型（A/B/C/D 类）')
          return
        }
        if (!this.form.category) {
          this.$message.warning('请选择分类（通讯/社保/金融/箱盒贴/其它）')
          return
        }
        /*
         * 项目名称必填：后端按名称匹配已有项目，命中则合并、未命中则新建。
         * 「无需求表建任务」时项目名可选 —— 那种情形不涉及需求表归并，
         * 填了就让任务挂到项目下，不填也无妨。
         */
        if (this.fileId && !this.form.projectName.trim()) {
          this.$message.warning('请填写项目名称')
          return
        }
      }
      /*
       * 开发需求列表：编辑器显示时（临时派单 / 无需求表建任务）必须至少一条。
       * 不显示时不传，后端保留任务级已有条目不动。
       */
      let requirements = null
      if (this.showRequirementEditor) {
        const reqs = (this.form.requirementList || [])
          .map(s => (s || '').trim())
          .filter(s => s)
        if (!reqs.length) {
          this.$message.warning('请至少填写一条开发需求')
          return
        }
        requirements = reqs
      }
      if (!this.form.devUserId) {
        this.$message.warning('请选择承接人')
        return
      }
      this.submitting = true
      this.ensureIndOrderForPackage().then(ready => {
        if (!ready) {
          this.submitting = false
          return null
        }
        return this.doDispatchCurrent(p, requirements)
      }).catch(() => {
        this.submitting = false
      })
    },
    /**
     * 派组包及后续工序前确保有单。
     * 检测表开发完成后才建单，编号留空由承接组包的开发者在提交时填。
     * 已有同需求表 / 版本 / 模块 / 数据类型的单则直接复用。
     *
     * @return Promise<boolean> 可以继续派发返回 true
     */
    ensureIndOrderForPackage() {
      if (!this.needIndOrderInfo) {
        return Promise.resolve(true)
      }
      if (!this.form.chipModel) {
        this.$message.warning('请选择模块')
        return Promise.resolve(false)
      }
      const versionId = this.currentComboId ? null
        : (this.versionId || this.currentVersionId())
      if (!this.currentComboId && !versionId) {
        this.$message.warning('该需求表没有可用版本')
        return Promise.resolve(false)
      }
      return this.findReusableOrder(versionId).then(reused => {
        if (reused) {
          return true
        }
        return createIndOrder({
          reqFileName: this.fileName,
          fileId: this.currentComboId ? null : this.fileId,
          versionId: versionId,
          comboId: this.currentComboId || null,
          chipModel: this.form.chipModel,
          dataType: this.form.dataType,
          industrialCode: null
        }).then(res => {
          const created = res && res.data
          if (!created || !created.paramId) {
            return false
          }
          this.applyIndOrder(created, versionId)
          return true
        }).catch(err => {
          const msg = (err && (err.msg || err.message)) || '建单失败'
          this.$message.warning(msg)
          return false
        })
      })
    },
    /** 已有同需求表 / 版本 / 模块 / 数据类型的单则复用；命中返回 true */
    findReusableOrder(versionId) {
      if (!this.fileId) {
        return Promise.resolve(false)
      }
      return listBoundIndOrder('', this.fileId).then(res => {
        const rows = (res && res.data) || []
        const hit = rows.find(o => o.versionId === versionId
          && o.chipModel === this.form.chipModel
          && o.dataType === this.form.dataType)
        if (!hit) {
          return false
        }
        this.applyIndOrder(hit, versionId)
        return true
      }).catch(() => false)
    },
    /** 把单写到页面状态上 */
    applyIndOrder(order, versionId) {
      this.paramId = order.paramId
      this.indOrderId = order.paramId
      this.indOrderCode = order.industrialCode || ''
      this.indOrderDataType = order.dataType || ''
      if (versionId) {
        this.versionId = versionId
      }
      this.loadOrderLogs()
    },
    /** 该表的当前版本 ID；取不到返回 null */
    currentVersionId() {
      const cur = (this.versionOptions || []).find(v => v.isCurrent === '1')
      return cur ? cur.versionId : null
    },
    /** 真正提交当前工序 */
    doDispatchCurrent(p, requirements) {
      return dispatchTasks({
        fileId: this.fileId,
        assignId: this.assignId,
        // 无需求表补派：目标任务，后端往它追加工序而不是新建
        taskId: this.taskId,
        lineType: p.lineType,
        // 项目类型 / 分类 / 施工单号：系统线专属，非系统线一律发 null
        projectType: this.isSystemLine ? (this.form.projectType || null) : null,
        category: this.isSystemLine ? (this.form.category || null) : null,
        orderNo: this.isSystemLine ? (this.form.orderNo || null) : null,
        // 非系统线恒为 null；trim 后再交，后端按名称匹配已有项目、未命中则新建
        projectName: this.isSystemLine ? (this.form.projectName.trim() || null) : null,
        // 勾选了其他表时传一组；只一张时为 null
        fileIds: this.effectiveFileIds(),
        // 组合派发：后端据此把任务绑到组合，并按组合判重
        comboId: this.currentComboId,
        // 工业化单：有单时任务与单绑定，末端工序按单的数据类型定
        paramId: this.indOrderId || null,
        // 开发需求列表：编辑器显示时传；不显示时为 null，后端不动已有条目
        requirements: requirements,
        remark: this.form.remark,
        items: [{
          processCode: p.processCode,
          devUserId: this.form.devUserId,
          expectFinishTime: this.form.expectFinishTime || null
        }]
      }).then(res => {
        this.submitting = false
        const taskNo = (res && res.taskNo) || ''
        // 无需求表：每次提交都新建一条任务，带上任务号便于核对
        if (!this.fileId) {
          this.$modal.msgSuccess(taskNo ? ('已新建任务 ' + taskNo) : '已新建任务')
        } else {
          this.$modal.msgSuccess('已派发「' + p.processName + '」')
        }
        // 先就地置已派：reload 未回来前挡住重复提交
        p.dispatched = true
        if (!this.fileId) {
          this.noFileDispatched.push(p.processCode)
        }
        // 重新拉一遍：下一道工序可能因此变为可派
        return this.reload()
      })
    },
    /** 派发成功后重载工序状态（保留当前选中项，若已不可派则自动后移） */
    reload() {
      this.loading = true
      return Promise.all(this.lines.map(line => this.loadProcessDefs(line))).then(() => {
        this.loading = false
        // 只在当前支线内找后继工序，避免派完一道跳到另一条支线
        const stillOpen = this.activeProcesses.find(
          q => q.processCode === (this.current && this.current.processCode) && q.dispatchable)
        this.current = stillOpen || this.activeProcesses.find(q => q.dispatchable) || null
        this.resetForm()
        // 刷新「一起派」清单：刚被派的表应从中消失
        this.loadPendingList()
      }).catch(() => {
        this.loading = false
      })
    }
  }
}
</script>

<style scoped>
/* 主色 #2563eb + Tailwind gray 灰阶 */
.dispatch-page {
  --brand: #2563eb;
  --brand-light: #eff6ff;
  --success: #16a34a;
  --warning: #d97706;
  --danger: #dc2626;
  padding: 16px 20px 40px;
  background: #f3f4f6;
  min-height: calc(100vh - 84px);
  font-size: 14px;
  color: #1f2937;
}

.page-head {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 12px;
}

/*
 * 返回按钮：宽度是原按钮的两倍，用橙色与主操作（派发本工序，蓝色）区分。
 * 不用红色：红色已被「结束本线」占用。
 */
.btn-back {
  min-width: 140px;
}
.page-title { font-size: 16px; font-weight: 600; }
.page-sub { color: #6b7280; font-size: 13px; }
.btn-ind-order { margin-left: auto; }
/* 态一选单卡片 */
.ind-pick-card {
  margin: 12px 0;
  padding: 20px 24px;
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 4px;
}
.ind-pick-title { margin: 0 0 4px; font-size: 15px; }
.ind-pick-form { max-width: 520px; }
.ind-pick-sep { margin: 18px 0; border-top: 1px solid #ebeef5; }
/* 日志：工单条目标记 */
.tl-dot-order { background: #e6a23c; }
.tl-detail { margin-top: 2px; color: #606266; font-size: 12px; }
.tl-text { margin-left: 6px; }
.btn-ind-sleep { margin-left: 8px; }
.ind-order-tag { margin-left: 8px; color: #e6a23c; font-size: 12px; }
.ind-order-file { color: #606266; font-size: 13px; }
.ind-order-alias { margin-left: 8px; color: #909399; font-size: 12px; }

/* ---------- 项目条 ---------- */
.project-bar {
  display: flex;
  flex-wrap: wrap;
  gap: 28px;
  background: #fff;
  border-radius: 8px;
  box-shadow: 0 1px 3px rgba(0, 0, 0, .08);
  padding: 14px 20px;
  margin-bottom: 14px;
}
.pb-item label {
  display: block;
  font-size: 12px;
  color: #6b7280;
  margin-bottom: 4px;
}
.pb-item strong { font-size: 14px; font-weight: 600; }
.badge {
  display: inline-block;
  padding: 2px 10px;
  border-radius: 10px;
  font-size: 12px;
  background: #f3f4f6;
  color: #4b5563;
}
.badge-running { background: var(--brand-light); color: var(--brand); }

/* ---------- 布局 ---------- */
.layout { display: flex; gap: 14px; align-items: flex-start; }
.sidebar {
  width: 210px;
  flex: 0 0 210px;
  background: #fff;
  border-radius: 8px;
  box-shadow: 0 1px 3px rgba(0, 0, 0, .08);
  padding: 14px 16px;
}
/* 「开发 / 测试」分段控件：当前支线白底加粗，未选中灰底 */
.line-switch {
  display: flex;
  gap: 4px;
  padding: 3px;
  margin-bottom: 12px;
  background: #f3f4f6;
  border-radius: 8px;
}
.ls-item {
  flex: 1;
  min-width: 0;
  border: 0;
  background: transparent;
  padding: 6px 4px;
  font-size: 12px;
  line-height: 1.2;
  color: #6b7280;
  border-radius: 6px;
  cursor: pointer;
  transition: color .15s, background .15s;
}
.ls-item:hover { color: #374151; }
/* 二选一：另一条线已派时该按钮锁定 */
.ls-item:disabled {
  cursor: not-allowed;
  opacity: .45;
}
.ls-item:disabled:hover { color: #6b7280; }
.ls-active {
  background: #fff;
  color: var(--brand);
  font-weight: 600;
  box-shadow: 0 1px 2px rgba(0, 0, 0, .06);
}
.sidebar-head {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  margin-bottom: 8px;
}
.sidebar-head h2 { font-size: 14px; font-weight: 600; }
.progress-text { font-size: 12px; color: #6b7280; }
.progress-track {
  height: 6px;
  border-radius: 3px;
  background: #e5e7eb;
  overflow: hidden;
  margin-bottom: 12px;
}
.progress-fill { height: 100%; background: var(--brand); transition: width .3s; }

.steplist { list-style: none; padding: 0; margin: 0 0 10px; }
.step {
  display: flex;
  gap: 8px;
  padding: 6px 6px;
  border-radius: 6px;
  cursor: pointer;
  align-items: flex-start;
}
.step:hover { background: #f9fafb; }
.step-dot {
  width: 8px; height: 8px;
  border-radius: 50%;
  background: #d1d5db;
  margin-top: 6px;
  flex: 0 0 8px;
}
.step-done .step-dot { background: var(--success); }
/* 被派发人员结束本线跳过的工序：空心点，与「已完成」区分 */
.step-skip .step-dot {
  background: transparent;
  border: 1.5px solid #9ca3af;
}
.step-skip .step-meta { color: #9ca3af; font-style: italic; }
.step-active { background: var(--brand-light); }
.step-active .step-dot { background: var(--brand); }
.step-locked { cursor: not-allowed; opacity: .55; }
.step-name { font-size: 13px; }
.step-meta { font-size: 11px; color: #9ca3af; }

.sidebar-tip {
  margin-top: 14px;
  padding-top: 10px;
  border-top: 1px solid #f3f4f6;
  font-size: 12px;
  color: #6b7280;
}
.round-notice {
  margin: 0 0 10px;
  padding: 8px 10px;
  border-radius: 6px;
  background: #fffbeb;
  border: 1px solid #fde68a;
  color: #92400e;
  font-size: 12px;
  line-height: 1.6;
}

/* ---------- 右侧卡片 ---------- */
.content { flex: 1 1 auto; min-width: 0; }

/* 底部检查表附件：全宽平铺 */
.ind-attach-card {
  margin-top: 14px;
  background: #fff;
  border-radius: 8px;
  box-shadow: 0 1px 3px rgba(0, 0, 0, .08);
  padding: 14px 18px;
}
.ind-attach-head {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 10px;
}
.ind-attach-head h3 {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
}
.ind-attach-count { font-size: 12px; color: #909399; }
.card {
  background: #fff;
  border-radius: 8px;
  box-shadow: 0 1px 3px rgba(0, 0, 0, .08);
  padding: 14px 18px;
  margin-bottom: 14px;
}
.card-head {
  display: flex;
  align-items: baseline;
  gap: 10px;
  padding-bottom: 10px;
  margin-bottom: 12px;
  border-bottom: 1px solid #f3f4f6;
}
.card-head h3 { font-size: 14px; font-weight: 600; }
.card-sub { font-size: 12px; color: #9ca3af; }

/*
  工序明细表：单元格自动换行，备注列完整展示。
  全局把 showOverflowTooltip 默认为 true（main.js），这里各列已显式关掉，
  再用样式兜底，避免内容被单行省略。
*/
::v-deep .process-table .cell {
  white-space: normal;
  word-break: break-word;
  overflow-wrap: anywhere;
  line-height: 1.5;
  padding-top: 5px;
  padding-bottom: 5px;
}
/* 备注保留用户输入的换行 */
::v-deep .process-table .cell-remark .cell { white-space: pre-wrap; }

.form-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px 20px;
}
.field label {
  display: block;
  font-size: 12px;
  color: #6b7280;
  margin-bottom: 4px;
}
.field-full { grid-column: 1 / -1; }
.field input[type=text],
.field textarea {
  width: 100%;
  border: 1px solid #d1d5db;
  border-radius: 6px;
  padding: 6px 8px;
  font-size: 13px;
  font-family: inherit;
  color: #1f2937;
  background: #fff;
}
.field input[readonly] { background: #f9fafb; color: #4b5563; }
.req { color: var(--danger); font-style: normal; }
.next-no {
  display: inline-block;
  padding: 6px 10px;
  background: var(--brand-light);
  color: var(--brand);
  border-radius: 6px;
  font-family: Consolas, Monaco, monospace;
  font-size: 13px;
}

.lock-notice {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 14px 16px;
  background: #fffbeb;
  border: 1px solid #fde68a;
  border-radius: 6px;
  color: var(--warning);
  font-size: 13px;
}
.lock-icon { font-size: 16px; }

.wb-foot {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  margin-top: 14px;
  padding-top: 12px;
  border-top: 1px solid #f3f4f6;
}

.state-chip {
  display: inline-block;
  padding: 1px 8px;
  border-radius: 10px;
  font-size: 11px;
  background: #f3f4f6;
  color: #4b5563;
}
.state-2 { background: #f0fdf4; color: var(--success); }
.state-1 { background: var(--brand-light); color: var(--brand); }
.state-9 { background: #fef2f2; color: var(--danger); }
.state-0 { background: #fffbeb; color: var(--warning); }

/* ---------- 项目候选 ---------- */
/* 候选行右侧的旁证：已挂表数 / 最近派发，供重名时区分 */
.proj-opt { display: flex; justify-content: space-between; gap: 12px; }
.proj-meta { color: #909399; font-size: 12px; }
/* 一项目多任务：选中已有项目后的「将新建第 N+1 个任务」提示 */
.proj-new-task-tip {
  margin-top: 6px;
  font-size: 12px;
  line-height: 1.5;
  color: #e6a23c;
}

/* ---------- 开发需求列表（无需求表建任务时填写） ---------- */
.dispatch-page .soft-req-list {
  width: 100%;
}
.dispatch-page .soft-req-row {
  display: flex;
  align-items: flex-start;
  gap: 6px;
  margin-bottom: 6px;
}
/* 项目级兜底提示：内容不是本表的，单独一行框起来 */
.dispatch-page .req-prefill-tip {
  margin: 2px 0 8px;
  padding: 5px 8px;
  border-left: 3px solid #d97706;
  background: #fffbeb;
  font-size: 12px;
  color: #92400e;
}
.dispatch-page .soft-req-no {
  flex: 0 0 20px;
  line-height: 30px;
  color: #8993A4;
  font-size: 12px;
  text-align: right;
}
.dispatch-page .soft-req-row .el-textarea {
  flex: 1;
}

/* ---------- 日志时间线 ---------- */
.timeline { list-style: none; padding: 0; margin: 0; }
.timeline li { display: flex; gap: 10px; padding: 6px 0; }
.tl-dot {
  width: 8px; height: 8px;
  border-radius: 50%;
  background: var(--brand);
  margin-top: 6px;
  flex: 0 0 8px;
}
.tl-title { font-size: 13px; }
.tl-user { color: #9ca3af; font-size: 12px; margin-left: 6px; }
.tl-time { font-size: 12px; color: #9ca3af; }
.empty-tip { color: #9ca3af; font-size: 13px; padding: 8px 0; }
</style>
