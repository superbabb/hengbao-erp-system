<template>
  <div class="app-container task-detail-page">
    <el-page-header class="detail-header" @back="goBack">
      <div slot="content" class="header-content">
        <span class="header-title">任务详情</span>
        <el-tag v-if="task.taskNo" size="mini" effect="plain">{{ task.taskNo }}</el-tag>
        <el-button v-if="canEdit && !editing" size="mini" icon="el-icon-edit" style="margin-left:auto"
          @click="openEdit">编辑任务</el-button>
        <el-tag v-else-if="editing" size="mini" type="warning" style="margin-left:auto">编辑中</el-tag>
      </div>
    </el-page-header>

    <div v-loading="loading" class="detail-body">
      <el-empty v-if="!loading && notFound" description="任务不存在或已被删除" />

      <template v-else>
        <!-- 基本信息 -->
        <div class="card">
          <div class="card-head">
            <h3>基本信息</h3>
            <el-tag v-if="task.taskStatus" size="mini" :type="taskStatusType(task.taskStatus)">
              {{ taskStatusLabel(task.taskStatus) }}
            </el-tag>
          </div>
          <!-- 查看态 -->
          <el-descriptions v-if="!editing" :column="3" size="small" border>
            <el-descriptions-item label="任务编号">{{ task.taskNo || '--' }}</el-descriptions-item>
            <el-descriptions-item label="工业化单号">
              <span v-if="task.industrialCode">{{ task.industrialCode }}</span>
              <span v-else class="none-text">--</span>
            </el-descriptions-item>
            <el-descriptions-item label="芯片型号">
              <span v-if="task.indChipModel">{{ task.indChipModel }}</span>
              <span v-else class="none-text">--</span>
            </el-descriptions-item>
            <el-descriptions-item label="数据类型">
              <el-tag v-if="task.indDataType" size="mini" effect="plain">{{ task.indDataType }}</el-tag>
              <span v-else class="none-text">--</span>
            </el-descriptions-item>
            <el-descriptions-item label="线路">
              <el-tag size="mini" effect="plain">{{ lineLabel(task.lineType) }}</el-tag>
            </el-descriptions-item>
            <el-descriptions-item label="项目">{{ task.projectName || '--' }}</el-descriptions-item>
            <el-descriptions-item label="项目类型">{{ task.projectType || '--' }}</el-descriptions-item>
            <el-descriptions-item label="分类">{{ categoryLabel(task.category) }}</el-descriptions-item>
            <el-descriptions-item label="施工单号">{{ task.orderNo || '--' }}</el-descriptions-item>
            <el-descriptions-item label="下单时间">
              {{ parseTime(task.orderTime, '{y}-{m}-{d} {h}:{i}') || '--' }}
            </el-descriptions-item>
            <el-descriptions-item label="期望完成时间">
              {{ parseTime(task.expectFinishTime, '{y}-{m}-{d} {h}:{i}') || '--' }}
            </el-descriptions-item>
            <el-descriptions-item label="需求表">
              {{ (task.files || []).length }} 张
            </el-descriptions-item>
            <el-descriptions-item label="备注" :span="3">
              <div v-if="task.remark" class="remark-cell">{{ task.remark }}</div>
              <span v-else class="none-text">--</span>
            </el-descriptions-item>
            <el-descriptions-item label="开发备注" :span="3">
              <div v-if="task.workerRemark" class="remark-cell">{{ task.workerRemark }}</div>
              <span v-else class="none-text">--</span>
            </el-descriptions-item>
          </el-descriptions>

          <!-- 编辑态 -->
          <el-form v-else :model="editForm" label-width="100px" size="small" class="edit-form">
            <el-row :gutter="16">
              <el-col :xs="24" :sm="12">
                <el-form-item label="任务编号">
                  <span class="readonly-field">{{ task.taskNo || '--' }}</span>
                  <div class="edit-tip">保存时自动生成</div>
                </el-form-item>
              </el-col>
              <el-col :xs="24" :sm="12">
                <el-form-item label="线路">
                  <el-tag size="mini" effect="plain">{{ lineLabel(task.lineType) }}</el-tag>
                </el-form-item>
              </el-col>
            </el-row>
            <el-form-item v-if="isSystemLine" label="项目名称">
              <!-- 与新建任务一致：可检索已有项目，选中后回填类型/分类/施工单号 -->
              <el-autocomplete
                v-model="editForm.projectName"
                size="small"
                style="width: 100%"
                :fetch-suggestions="fetchProjects"
                placeholder="输入以检索已有项目（须从下拉选中）"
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
              <!-- 命中已有项目：属性以项目为准；未命中则保存时新建 -->
              <div v-if="projectMatch" class="edit-tip">
                已匹配项目「{{ projectMatch.projectName }}」，项目类型与分类沿用该项目，不可修改
              </div>
              <div v-else-if="(editForm.projectName || '').trim()" class="edit-tip">
                未找到同名项目，保存时将新建项目
              </div>
            </el-form-item>
            <el-row v-if="isSystemLine" :gutter="16">
              <el-col :xs="24" :sm="12">
                <el-form-item label="项目类型">
                  <el-radio-group v-model="editForm.projectType" :disabled="projectTypeLocked">
                    <el-radio v-for="d in PROJECT_TYPES" :key="d.value" :label="d.value">{{ d.label }}</el-radio>
                  </el-radio-group>
                </el-form-item>
              </el-col>
              <el-col :xs="24" :sm="12">
                <el-form-item label="分类">
                  <el-radio-group v-model="editForm.category" :disabled="categoryLocked">
                    <el-radio v-for="c in CATEGORIES" :key="c.value" :label="c.value">{{ c.label }}</el-radio>
                  </el-radio-group>
                  <div v-if="numberWillChange" class="edit-tip">
                    分类变了，保存后编号将按新前缀重新生成
                  </div>
                </el-form-item>
              </el-col>
            </el-row>
            <el-form-item v-if="isSystemLine" label="施工单号">
              <el-input v-model="editForm.orderNo" maxlength="64"
                placeholder="可选" />
            </el-form-item>
            <el-row :gutter="16">
              <el-col :xs="24" :sm="12">
                <el-form-item label="下单时间">
                  <span class="readonly-field">
                    {{ parseTime(task.orderTime, '{y}-{m}-{d} {h}:{i}') || '--' }}
                  </span>
                </el-form-item>
              </el-col>
              <el-col :xs="24" :sm="12">
                <el-form-item label="期望完成时间">
                  <el-date-picker v-model="editForm.expectFinishTime" type="datetime"
                    value-format="yyyy-MM-dd HH:mm:ss" placeholder="选择时间" style="width:100%" />
                </el-form-item>
              </el-col>
            </el-row>
            <el-form-item label="备注">
              <el-input v-model="editForm.remark" type="textarea" :autosize="{ minRows: 4, maxRows: 8 }"
                maxlength="1000" show-word-limit placeholder="可选" />
            </el-form-item>
            <el-form-item label="开发备注">
              <el-input v-model="editForm.workerRemark" type="textarea" :autosize="{ minRows: 4, maxRows: 8 }"
                maxlength="1000" show-word-limit placeholder="可选" />
            </el-form-item>
          </el-form>
        </div>

        <!-- 关联需求表 -->
        <div class="card">
          <div class="card-head">
            <h3>关联需求表</h3>
            <span class="count">{{ (editing ? editFiles : (task.files || [])).length }} 张</span>
          </div>
          <el-table :data="editing ? editFiles : (task.files || [])" size="small" border>
            <el-table-column label="需求表" prop="fileName" min-width="320" show-overflow-tooltip sortable>
              <template slot-scope="s">
                <el-link v-if="s.row.fileId && !editing" type="primary" :underline="false"
                  @click="downloadReqFile(s.row)">{{ s.row.fileName || '--' }}</el-link>
                <span v-else>{{ s.row.fileName || '--' }}</span>
              </template>
            </el-table-column>
            <el-table-column label="需求编号" prop="reqCode" width="190" align="center" sortable>
              <template slot-scope="s">{{ s.row.reqCode || '--' }}</template>
            </el-table-column>
            <!-- 工业化线一表一派、工序串行，不提供增减需求表 → 无操作列 -->
            <el-table-column v-if="editing && !isIndustrial" label="操作" width="100" align="center">
              <template slot-scope="s">
                <el-button size="mini" type="text" icon="el-icon-delete"
                  :disabled="s.row.auditStatus === '60' || editFiles.length <= 1"
                  @click="removeEditFile(s.row)">移除</el-button>
              </template>
            </el-table-column>
          </el-table>
          <div v-if="editing && !isIndustrial" class="edit-file-actions">
            <el-button size="mini" icon="el-icon-plus" @click="openAddFile">添加需求表</el-button>
            <span v-if="removedIds.length" class="edit-tip">待移除 {{ removedIds.length }} 张</span>
          </div>
        </div>

        <!-- 工序 -->
        <div class="card">
          <div class="card-head">
            <h3>工序</h3>
            <span class="count">{{ (task.processes || []).length }} 道</span>
          </div>
          <el-table v-if="isIndustrial" :data="task.processes || []" size="small" border
      :default-sort="{ prop: 'seqNo', order: 'ascending' }">
            <el-table-column label="工序名称" prop="seqNo" width="220" sortable :sort-method="sortBySeqNo">
              <template slot-scope="s">
                {{ (s.row.seqNo ? s.row.seqNo + '. ' : '') + (s.row.processName || s.row.processCode || '--') }}
              </template>
            </el-table-column>
            <el-table-column label="承接人" prop="devUserName" width="160" align="center" sortable>
              <template slot-scope="s">{{ devLabel(s.row.devUserName, s.row.devUserNickName) }}</template>
            </el-table-column>
            <el-table-column label="完成时间" prop="devFinishTime" width="150" align="center" sortable>
              <template slot-scope="s">{{ parseTime(s.row.devFinishTime, '{y}-{m}-{d} {h}:{i}') || '--' }}</template>
            </el-table-column>
            <el-table-column label="备注" prop="devRemark" min-width="360" class-name="cell-remark" sortable>
              <template slot-scope="s">
                <span v-if="s.row.devRemark">{{ s.row.devRemark }}</span>
                <span v-else class="none-text">--</span>
              </template>
            </el-table-column>
            <!-- 组工业化包工序提交时填写的包名 -->
            <el-table-column label="包名" min-width="180" show-overflow-tooltip>
              <template slot-scope="s">{{ s.row.packageName || '--' }}</template>
            </el-table-column>
            <!-- 工业化线：备注或包名里有可访问内容时给一个入口 -->
            <el-table-column label="资源" width="110" align="center">
              <template slot-scope="s">
                <el-button v-if="hasResource(s.row)" size="mini" type="text"
                  @click="openSvn(s.row)">看资源</el-button>
                <span v-else class="none-text">--</span>
              </template>
            </el-table-column>
            <el-table-column label="附件" width="220">
              <template slot-scope="s">
                <el-link v-if="s.row.attachPath || s.row.attachName" type="primary" :underline="false"
                  @click="downloadAttach(s.row)">{{ s.row.attachName || '下载附件' }}</el-link>
                <span v-else class="none-text">
                  {{ s.row.needAttach === '1' ? '（要求附件，尚未上传）' : '--' }}
                </span>
              </template>
            </el-table-column>
          </el-table>
          <el-table v-else :data="task.processes || []" size="small" border
      :default-sort="{ prop: 'seqNo', order: 'ascending' }">
            <el-table-column label="过程" prop="seqNo" width="220" sortable :sort-method="sortBySeqNo">
              <template slot-scope="s">{{ s.row.seqNo }}. {{ s.row.processName }}</template>
            </el-table-column>
            <el-table-column label="提交人" prop="devUserName" width="160" align="center" sortable>
              <template slot-scope="s">{{ devLabel(s.row.devUserName, s.row.devUserNickName) }}</template>
            </el-table-column>
            <el-table-column label="状态" prop="status" width="110" align="center" sortable :sort-method="sortByStatusCode">
              <template slot-scope="s">
                <el-tag size="mini" :type="processStatusType(s.row.status, s.row)">
                  {{ processStatusLabel(s.row.status, s.row) }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="开发完成时间" prop="devFinishTime" width="180" align="center" sortable>
              <template slot-scope="s">{{ parseTime(s.row.devFinishTime, '{y}-{m}-{d} {h}:{i}') || '--' }}</template>
            </el-table-column>
            <el-table-column label="备注" prop="devRemark" min-width="420" class-name="cell-remark" sortable>
              <template slot-scope="s">
                <span v-if="s.row.devRemark">{{ s.row.devRemark }}</span>
                <span v-else class="none-text">--</span>
              </template>
            </el-table-column>
          </el-table>
        </div>

        <!-- 旧系统检查表：按工业化单挂载，平铺所有 SVN 附件 -->
        <div v-if="task.paramId" class="card">
          <div class="card-head">
            <h3>检查表附件</h3>
            <span class="count">{{ checklistFiles.length }} 个</span>
            <el-button size="mini" type="primary" plain icon="el-icon-plus"
              style="margin-left:auto" @click="openClEdit(null)">添加</el-button>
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
            <el-table-column label="操作" width="180" align="center" fixed="right">
              <template slot-scope="s">
                <el-button size="mini" type="text"
                  @click="openChecklistFile(s.row)">看文件</el-button>
                <el-button size="mini" type="text"
                  @click="openClEdit(s.row)">修改</el-button>
                <el-button size="mini" type="text" class="danger-text"
                  @click="removeClFile(s.row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
          <div v-if="!checklistFiles.length" class="empty-tip">当前没有检查表附件</div>
        </div>

        <!-- 历史轮次（返工前）：懒加载，从未返工不显示 -->
        <div v-if="historyCount" class="card">
          <div class="card-head">
            <h3>历史轮次</h3>
            <span class="count">{{ historyCount }} 条</span>
            <el-button type="text" size="mini" style="margin-left:auto"
              :loading="historyLoading" @click="toggleHistory">
              {{ historyOpen ? '收起' : '展开' }}
            </el-button>
          </div>
          <div v-if="historyOpen">
            <div v-for="g in historyGroups" :key="g.round" class="history-group">
              <div class="history-round">
                第 {{ g.round }} 轮 · {{ g.timeText }}
              </div>
              <el-table :data="g.rows" size="mini" border
      :default-sort="{ prop: 'seqNo', order: 'ascending' }">
                <el-table-column label="工序" prop="seqNo" width="200" sortable :sort-method="sortBySeqNo">
                  <template slot-scope="s">
                    {{ (s.row.seqNo ? s.row.seqNo + '. ' : '') + (s.row.processName || s.row.processCode || '--') }}
                  </template>
                </el-table-column>
                <el-table-column label="状态" prop="status" width="100" align="center" sortable :sort-method="sortByStatusCode">
                  <template slot-scope="s">
                    <el-tag size="mini" :type="processStatusType(s.row.status, s.row)">
                      {{ processStatusLabel(s.row.status, s.row) }}
                    </el-tag>
                  </template>
                </el-table-column>
                <el-table-column label="承接人" prop="devUserName" width="150" align="center" sortable>
                  <template slot-scope="s">{{ devLabel(s.row.devUserName, s.row.devUserNickName) }}</template>
                </el-table-column>
                <el-table-column label="完成时间" prop="devFinishTime" width="150" align="center" sortable>
                  <template slot-scope="s">{{ parseTime(s.row.devFinishTime, '{y}-{m}-{d} {h}:{i}') || '--' }}</template>
                </el-table-column>
                <el-table-column label="验收" prop="verifyName" width="130" align="center" sortable>
                  <template slot-scope="s">{{ s.row.verifyName || '--' }}</template>
                </el-table-column>
                <el-table-column label="附件" prop="attachName" min-width="180" sortable>
                  <template slot-scope="s">
                    <el-link v-if="s.row.attachPath || s.row.attachName" type="primary" :underline="false"
                      @click="downloadAttach(s.row)">{{ s.row.attachName || '下载附件' }}</el-link>
                    <span v-else class="none-text">--</span>
                  </template>
                </el-table-column>
              </el-table>
            </div>
          </div>
        </div>

        <!-- 修改记录：每次编辑的改前内容 -->
        <div v-if="changeLogs.length" class="card">
          <div class="card-head">
            <h3>修改记录</h3>
            <span class="count">{{ changeLogs.length }} 次</span>
            <el-button type="text" size="mini" style="margin-left:auto"
              @click="changeOpen = !changeOpen">
              {{ changeOpen ? '收起' : '展开' }}
            </el-button>
          </div>
          <div v-if="changeOpen">
            <div v-for="(g, i) in changeLogs" :key="g.logId" class="change-row">
              <div class="change-head">
                {{ g.changeType === 'terminate' ? '终止本线' : ('第 ' + (changeLogs.length - i) + ' 次') }} ·
                {{ g.changedBy || '--' }} ·
                {{ parseTime(g.changedTime, '{y}-{m}-{d} {h}:{i}') }}
              </div>
              <div v-for="d in diffOf(g)" :key="d.key" class="diff-line">
                <span class="diff-label">{{ d.label }}</span>
                <span class="diff-old">{{ d.old }}</span>
                <span class="diff-arrow">→</span>
                <span class="diff-new">{{ d.new }}</span>
              </div>
              <div v-if="!diffOf(g).length" class="none-text">无字段变化</div>
            </div>
          </div>
        </div>

        <!-- 底部操作 -->
        <div class="card actions">
          <template v-if="editing">
            <el-button type="primary" :loading="editSaving" @click="submitEdit">保存并提交</el-button>
            <el-button @click="cancelEdit">取消</el-button>
          </template>
          <template v-else>
            <el-button v-if="isSystemLine && task.taskNo" :loading="docLoading"
              @click="downloadTaskDoc('instruction')">任务指示书</el-button>
            <el-button v-if="isSystemLine && task.taskNo" :loading="docLoading"
              @click="downloadTaskDoc('requirements')">需求列表</el-button>
            <el-button v-if="canDownloadAllAttach" type="primary" :loading="zipLoading"
              @click="downloadAllAttach">下载所有附件</el-button>
          </template>
        </div>
      </template>
    </div>

    <!-- 添加需求表 -->
    <el-dialog custom-class="app-dialog" title="添加需求表" :visible.sync="addVisible" append-to-body
      :close-on-click-modal="false">
      <el-form :inline="true" size="small" style="margin-bottom:6px">
        <el-form-item label="关键词">
          <el-input v-model="addKeyword" placeholder="需求名 / 项目名 / 需求编号" clearable
            style="width:260px" @keyup.enter.native="loadAddCandidates" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" icon="el-icon-search" @click="loadAddCandidates">搜索</el-button>
        </el-form-item>
      </el-form>
      <el-table v-loading="addLoading" :data="addCandidates" size="small" border height="320"
        row-key="fileId" @selection-change="onAddSelection">
        <el-table-column type="selection" width="44" align="center" />
        <el-table-column label="需求编号" prop="reqCode" width="140" align="center" />
        <el-table-column label="需求名称" prop="fileName" min-width="220" show-overflow-tooltip />
        <el-table-column label="项目" prop="projectName" min-width="120" show-overflow-tooltip>
          <template slot-scope="scope">{{ scope.row.projectName || '--' }}</template>
        </el-table-column>
        <el-table-column label="路径" prop="currentPath" min-width="150" show-overflow-tooltip>
          <template slot-scope="scope">{{ scope.row.currentPath || '--' }}</template>
        </el-table-column>
      </el-table>
      <div v-if="!addLoading && !addCandidates.length" class="none-text">没有可添加的需求表</div>
      <div slot="footer">
        <el-button type="primary" :disabled="!addSelected.length" @click="confirmAddFile">
          添加{{ addSelected.length ? ('（' + addSelected.length + ' 张）') : '' }}
        </el-button>
        <el-button @click="addVisible = false">取消</el-button>
      </div>
    </el-dialog>

    <!-- SVN 资源抽屉；工序已存结构化地址时直接用，否则从备注解析 -->
    <svn-resource-drawer :visible.sync="svnVisible" :remark="svnRemark"
      :urls="svnUrls"
      :package-name="svnPackageName"
      :remark-name="svnRemarkName" />

    <!-- 检查表文件抽屉：地址已结构化，不需要从备注解析 -->
    <svn-resource-drawer :visible.sync="clVisible" :urls="clUrls"
      :remark-name="clTitle" />

    <!-- 检查表附件：新增 / 修改 -->
    <el-dialog custom-class="app-dialog" :title="clForm.fileId ? '修改检查表附件' : '添加检查表附件'"
      :visible.sync="clEditVisible" append-to-body :close-on-click-modal="false" width="640px">
      <el-form :model="clForm" label-width="90px" size="small">
        <el-form-item label="SVN 地址" required>
          <div class="cl-url-row">
            <span v-if="svnBasePrefix" class="cl-url-prefix">{{ svnBasePrefix }}</span>
            <el-input v-model="clForm.svnUrl" size="small"
              :placeholder="svnBasePrefix ? '' : '填写带 http 的完整路径'" />
          </div>
        </el-form-item>
        <el-form-item label="文件名">
          <el-input v-model="clForm.fileName" size="small" maxlength="512"
            placeholder="留空则取自地址末段" />
        </el-form-item>
      </el-form>
      <div slot="footer">
        <el-button type="primary" :loading="clSaving" @click="submitClEdit">确定</el-button>
        <el-button @click="clEditVisible = false">取消</el-button>
      </div>
    </el-dialog>
  </div>
</template>

<script>
import { taskFiles, downloadTaskAllAttachZip, downloadSoftwareTaskDoc, taskProcessHistory,
  updateTaskInfo, searchAttachable, taskChangeLogs } from '@/api/fileversion/devtask'
import { downloadFile } from '@/api/fileversion/file'
import { downloadProcessAttachBlob } from '@/api/fileversion/mytask'
import { searchProjects } from '@/api/fileversion/project'
import { checkPermi, checkRole } from '@/utils/permission'
import {
  lineLabel, taskStatusLabel, taskStatusType,
  processStatusLabel, processStatusType,
  categoryLabel as dictCategoryLabel,
  PROJECT_TYPES_SHORT as PROJECT_TYPES,
  TASK_CATEGORIES_SHORT as CATEGORIES
} from '@/utils/fileversion/dict'
import { devLabel } from '@/utils/fileversion/format'
import { listChecklistFilesByOrder, addChecklistFile, updateChecklistFile, deleteChecklistFile } from '@/api/fileversion/indchecklist'
import SvnResourceDrawer from '../components/SvnResourceDrawer'
import { svnPing } from '@/api/fileversion/svn'

// 变更日志快照的字段中文名（顺序即展示顺序）
const SNAPSHOT_LABELS = {
  taskNo: '任务编号',
  projectName: '项目名称',
  projectType: '项目类型',
  category: '分类',
  orderNo: '施工单号',
  orderTime: '下单时间',
  expectFinishTime: '期望完成时间',
  remark: '备注',
  workerRemark: '开发备注',
  fileIds: '需求表',
  // 终止本线的日志用这两个字段（见 FileAssignServiceImpl.buildTerminateSnapshot）
  taskStatus: '任务状态',
  terminateReason: '终止原因'
}

export default {
  name: 'TaskDetail',
  components: { SvnResourceDrawer },
  data() {
    return {
      loading: false,
      notFound: false,
      // SVN 资源抽屉
      svnVisible: false,
      svnRemark: '',
      svnUrls: [],
      svnPackageName: '',
      svnRemarkName: '',
      /* 旧系统检查表的 SVN 附件：平铺展示 */
      checklistFiles: [],
      checklistLoading: false,
      /* 检查表文件抽屉 */
      clVisible: false,
      clUrls: [],
      clTitle: '',
      /* 检查表附件新增 / 修改弹窗 */
      clEditVisible: false,
      clSaving: false,
      clForm: { fileId: null, fileName: '', svnUrl: '' },
      /* SVN 预置前缀：取后台 base-url */
      svnBasePrefix: '',
      task: {
        taskId: null, taskNo: '', lineType: '', groupCode: '', taskStatus: '',
        projectId: '', projectName: '', projectType: '', category: '', orderNo: '',
        remark: '', workerRemark: '',
        orderTime: null, expectFinishTime: null,
        files: [], processes: [], paramId: null,
        industrialCode: '', indChipModel: '', indDataType: '', indPackageName: ''
      },
      docLoading: false,
      zipLoading: false,
      /* 历史轮次：懒加载，展开时才拉 */
      historyRows: [],
      historyOpen: false,
      historyLoading: false,
      /* 编辑任务（内联在详情页，不用弹窗） */
      editing: false,
      editSaving: false,
      editForm: {
        projectName: '', projectType: '', category: '',
        orderNo: '', expectFinishTime: null, remark: '', workerRemark: ''
      },
      editFiles: [],
      removedIds: [],
      addedRows: [],
      projectCandidates: [],
      /** 当前项目名命中的已有项目；null = 未命中，保存时新建 */
      projectMatch: null,
      projectCheckTimer: null,
      /* 修改记录 */
      changeLogs: [],
      changeOpen: false,
      /* 添加需求表 */
      addVisible: false,
      addLoading: false,
      addKeyword: '',
      addCandidates: [],
      addSelected: [],
      PROJECT_TYPES: PROJECT_TYPES,
      CATEGORIES: CATEGORIES
    }
  },
  computed: {
    /** 已结单不能编辑；编辑挂派发人员权限 */
    canEdit() {
      return this.task.taskStatus !== '40' && checkPermi(['system:file:assign:staff'])
    },
    /** 整包下载附件：系统组派发组长与系统开发者不可见 */
    canDownloadAllAttach() {
      return !checkRole(['system_leader', 'system'])
    },
    /** 项目类型锁定：命中已有项目且该项目已有类型 */
    projectTypeLocked() {
      return !!(this.projectMatch && this.projectMatch.projectType)
    },
    /** 分类锁定：命中已有项目且该项目已有分类 */
    categoryLocked() {
      return !!(this.projectMatch && this.projectMatch.category)
    },
    /** 分类变了会导致编号重算；工业化线前缀恒为 IN，不受分类影响 */
    numberWillChange() {
      if (!this.isSystemLine) {
        return false
      }
      return !!this.editForm.category && this.editForm.category !== (this.task.category || '')
    },
    /** 历史条数（用于决定整个折叠区是否显示）；首次进页不拉数据时为 0 */
    historyCount() {
      return this.historyRows.length
    },
    /** 按返工轮次分组，组内按工序序号 */
    historyGroups() {
      const map = {}
      const order = []
      this.historyRows.forEach(r => {
        const round = r.reworkRound == null ? 0 : Number(r.reworkRound)
        if (!map[round]) {
          map[round] = { round: round, timeText: '', rows: [] }
          order.push(round)
        }
        map[round].rows.push(r)
        // 同一批归档的 archivedTime 相同，取首条即可（不做字符串/数字混比）
        if (!map[round].timeText && r.archivedTime) {
          map[round].timeText = this.parseTime(r.archivedTime, '{y}-{m}-{d} {h}:{i}')
        }
      })
      return order.sort((a, b) => a - b).map(k => map[k])
    },
    isSystemLine() {
      return (this.task.lineType || '') === 'system'
    },
    isIndustrial() {
      if ((this.task.groupCode || '') === 'industrial') {
        return true
      }
      return String(this.task.lineType || '').indexOf('industrial') === 0
    }
  },
  created() {
    this.load()
  },
  beforeDestroy() {
    if (this.projectCheckTimer) {
      clearTimeout(this.projectCheckTimer)
      this.projectCheckTimer = null
    }
  },
  methods: {
    /** 备注或包名里有可访问内容时显示「看资源」 */
    hasResource(row) {
      if (!row) {
        return false
      }
      // 开发提交时填写的 SVN 地址存在工序行上
      if (row.svnUrl && String(row.svnUrl).trim()) {
        return true
      }
      const rm = row.devRemark || ''
      if (rm.indexOf('/svn/') >= 0) {
        return true
      }
      const pkg = row.packageName || ''
      return pkg.length > 0
    },
    openSvn(row) {
      // 工序上的 SVN 地址一行一条，转成抽屉能直接用的列表
      const raw = String(row.svnUrl || '').trim()
      this.svnUrls = raw
        ? raw.split(/\r?\n/).map(s => s.trim()).filter(Boolean)
          .map(u => ({ url: u, name: u.split('/').pop() || u }))
        : []
      this.svnRemark = row.devRemark || ''
      this.svnPackageName = row.packageName || ''
      this.svnRemarkName = (row.seqNo ? row.seqNo + '. ' : '') + (row.processName || row.processCode || '')
      this.svnVisible = true
    },
    /** 加载旧系统检查表的全部 SVN 附件；需要工业化单 ID */
    loadChecklistFiles() {
      const paramId = this.task.paramId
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
    /** 打开新增 / 修改弹窗；row 为空即新增 */
    openClEdit(row) {
      this.loadSvnBasePrefix()
      this.clForm = {
        fileId: row ? row.fileId : null,
        fileName: row ? (row.fileName || '') : '',
        svnUrl: row ? (row.svnUrl || '') : ''
      }
      this.clEditVisible = true
    },
    /** 提交新增或修改；有前缀时允许只填后半段 */
    submitClEdit() {
      const f = this.clForm
      const raw = String(f.svnUrl || "").trim()
      if (!raw) {
        this.$message.warning('请填写 SVN 地址')
        return
      }
      let url = raw
      if (raw.indexOf('http') !== 0) {
        if (!this.svnBasePrefix) {
          this.$message.warning('请填写带 http 的完整路径')
          return
        }
        url = this.svnBasePrefix + raw.replace(/^\/+/, '')
      }
      this.clSaving = true
      const done = () => {
        this.clEditVisible = false
        this.loadChecklistFiles()
      }
      if (f.fileId) {
        updateChecklistFile(f.fileId, f.fileName, url).then(done).finally(() => {
          this.clSaving = false
        })
      } else {
        addChecklistFile(this.task.paramId, f.fileName, url).then(done).finally(() => {
          this.clSaving = false
        })
      }
    },
    /** 删除一条附件 */
    removeClFile(row) {
      if (!row || !row.fileId) {
        return
      }
      this.$modal.confirm('删除附件「' + (row.fileName || '') + '」？').then(() => {
        return deleteChecklistFile(row.fileId)
      }).then(() => {
        this.$modal.msgSuccess('已删除')
        this.loadChecklistFiles()
      }).catch(() => {})
    },
    /** 取 SVN 预置前缀；拿不到则留空，由用户填完整路径 */
    loadSvnBasePrefix() {
      if (this.svnBasePrefix) {
        return
      }
      svnPing().then(res => {
        const d = (res && res.data) || {}
        this.svnBasePrefix = d.enabled && d.baseUrl ? d.baseUrl : ''
      }).catch(() => {
        this.svnBasePrefix = ''
      })
    },
    load() {
      const taskId = this.$route.query.taskId
      if (!taskId) {
        this.notFound = true
        return
      }
      this.loading = true
      this.notFound = false
      /* 一次请求拿全：基本信息 + 需求表 + 工序（含附件名与备注），无二次拉取 */
      taskFiles(taskId).then(res => {
        const d = (res && res.data) || null
        if (!d) {
          this.notFound = true
          return
        }
        this.task = {
          taskId: d.taskId || taskId,
          taskNo: d.taskNo || '',
          lineType: d.lineType || '',
          groupCode: d.groupCode || '',
          taskStatus: d.taskStatus || '',
          projectId: d.projectId || '',
          projectName: d.projectName || '',
          projectType: d.projectType || '',
          category: d.category || '',
          orderNo: d.orderNo || '',
          remark: d.remark || '',
          workerRemark: d.workerRemark || '',
          orderTime: d.orderTime || null,
          expectFinishTime: d.expectFinishTime || null,
          files: d.files || [],
          processes: d.processes || [],
          paramId: d.paramId || null,
          industrialCode: d.industrialCode || '',
          indChipModel: d.indChipModel || '',
          indDataType: d.indDataType || '',
          indPackageName: d.indPackageName || ''
        }
        // 历史轮次：先拉一次才知道要不要显示折叠区
        this.loadHistory()
        this.loadChangeLogs()
        this.loadChecklistFiles()
        // 从「全部任务」点「编辑」过来：直接进编辑态
        if (String(this.$route.query.edit) === '1' && this.canEdit) {
          this.openEdit()
        }
      }).catch(() => {
        this.notFound = true
      }).finally(() => {
        this.loading = false
      })
    },
    goBack() {
      // 有历史就退回上一页（保留列表 tab 与滚动位置由浏览器处理），否则回我的任务
      if (window.history.length > 1) {
        this.$router.back()
      } else {
        this.$router.push('/mytask?tab=adminAll').catch(() => {})
      }
    },
    lineLabel,
    taskStatusLabel,
    taskStatusType,
    processStatusLabel,
    processStatusType,
    devLabel,
    /** 工序按序号数值排序，空序号排末尾 */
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
    /** 状态按码值排序，无状态排末尾 */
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
    downloadReqFile(row) {
      if (!row || !row.fileId) {
        return
      }
      downloadFile(row.fileId).then(res => {
        this.saveBlob(res instanceof Blob ? res : new Blob([res]),
          row.fileName || (row.fileId + '.bin'))
      }).catch(() => {
        this.$modal.msgError('需求表下载失败')
      })
    },
    downloadAttach(row) {
      if (!row || !row.processId) {
        return
      }
      /*
       * 历史行同样有 processId；主表查不到时后端会回落历史表，
       * 所以此处不必区分当前轮还是历史轮。
       */
      downloadProcessAttachBlob(row.processId).then(blob => {
        this.saveBlob(blob instanceof Blob ? blob : new Blob([blob]),
          row.attachName || 'attachment')
      }).catch(() => {
        this.$modal.msgError('附件下载失败')
      })
    },
    /**
     * 历史轮次：进页时先拉一次。
     * <p>
     * 必须先拉才知道有没有历史 —— 否则无法决定折叠区要不要显示。
     * 数据量小（一个任务最多几轮×几道），不必真懒加载。
     */
    loadHistory() {
      if (!this.task.taskId) {
        return
      }
      this.historyLoading = true
      taskProcessHistory(this.task.taskId).then(res => {
        this.historyRows = res.data || []
      }).catch(() => {
        this.historyRows = []
      }).finally(() => {
        this.historyLoading = false
      })
    },
    /** 展开 / 收起历史轮次 */
    toggleHistory() {
      this.historyOpen = !this.historyOpen
    },
    /* ---------- 编辑任务 ---------- */

    /** 进入编辑态：预填当前值，并把关联需求表拷一份到 editFiles */
    openEdit() {
      if (this.task.taskStatus === '40') {
        this.$message.warning('任务已结单，不能编辑')
        return
      }
      this.editForm = {
        projectName: this.task.projectName || '',
        projectType: this.task.projectType || '',
        category: this.task.category || '',
        orderNo: this.task.orderNo || '',
        expectFinishTime: this.task.expectFinishTime || null,
        remark: this.task.remark || '',
        workerRemark: this.task.workerRemark || ''
      }
      // 属性以命中的已有项目为准（未命中时不锁，自由填写）
      this.projectMatch = null
      this.checkProjectMatch(this.editForm.projectName)
      this.editFiles = (this.task.files || []).slice()
      this.removedIds = []
      this.addedRows = []
      this.editing = true
    },
    /** 取消编辑：丢弃改动，回到查看态 */
    cancelEdit() {
      this.editing = false
      this.editSaving = false
      this.removedIds = []
      this.addedRows = []
      this.projectMatch = null
      if (this.projectCheckTimer) {
        clearTimeout(this.projectCheckTimer)
        this.projectCheckTimer = null
      }
      this.addCandidates = []
      this.addSelected = []
      this.addKeyword = ''
    },
    /** 分类码 → 中文。详情页用短文案 */
    categoryLabel(v) {
      return dictCategoryLabel(v, true)
    },
    /** 项目名称远程检索（与新建任务同一接口） */
    fetchProjects(qs, cb) {
      searchProjects(qs).then(res => {
        const rows = res.data || []
        this.projectCandidates = rows.map(p => ({
          projectId: p.projectId,
          projectName: p.projectName,
          fileCount: (p.fileCount === null || p.fileCount === undefined) ? 0 : p.fileCount,
          taskCount: (p.taskCount === null || p.taskCount === undefined) ? 0 : p.taskCount,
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
    /** 选中已有项目：回填属性，并锁定类型与分类 */
    onProjectPick(item) {
      this.$set(this.editForm, 'projectName', item.projectName)
      this.$set(this.editForm, 'projectType', item.projectType || '')
      this.$set(this.editForm, 'category', item.category || '')
      this.$set(this.editForm, 'orderNo', item.orderNo || '')
      this.projectMatch = {
        projectId: item.projectId,
        projectName: item.projectName,
        projectType: item.projectType || '',
        category: item.category || ''
      }
    },
    /** 项目名手工改动：防抖后重新判定是否命中已有项目 */
    onProjectNameInput() {
      if (this.projectCheckTimer) {
        clearTimeout(this.projectCheckTimer)
      }
      this.projectCheckTimer = setTimeout(() => {
        this.checkProjectMatch(this.editForm.projectName)
      }, 400)
    },
    /**
     * 按名称精确匹配已有项目。
     * 命中：锁定项目类型 / 分类，并用项目上的值对齐表单；
     * 未命中：解锁，保存时按新名称建项目。
     */
    checkProjectMatch(name) {
      const kw = (name || '').trim()
      if (!kw) {
        this.projectMatch = null
        return
      }
      searchProjects(kw).then(res => {
        const rows = res.data || []
        const lower = kw.toLowerCase()
        const hit = rows.find(p => (p.projectName || '').trim().toLowerCase() === lower)
        if (!hit) {
          this.projectMatch = null
          return
        }
        const type = hit.projectType || ''
        const cat = hit.category || ''
        this.projectMatch = {
          projectId: hit.projectId,
          projectName: hit.projectName,
          projectType: type,
          category: cat
        }
        // 项目自身没记录的值不强行清空
        if (type) {
          this.$set(this.editForm, 'projectType', type)
        }
        if (cat) {
          this.$set(this.editForm, 'category', cat)
        }
      }).catch(() => {
        this.projectMatch = null
      })
    },
    /** 解析变更日志的改前/改后差异 */
    diffOf(log) {
      let before = {}
      let after = {}
      try {
        before = JSON.parse(log.beforeJson || '{}') || {}
      } catch (e) {
        before = {}
      }
      try {
        after = JSON.parse(log.afterJson || '{}') || {}
      } catch (e) {
        after = {}
      }
      const norm = v => (Array.isArray(v) ? v.join(',') : (v == null ? '' : String(v)))
      const show = (k, v) => {
        if (k === 'fileIds') {
          return Array.isArray(v) && v.length ? (v.length + ' 张') : '--'
        }
        // 任务状态存的是码，转中文再展示
        if (k === 'taskStatus') {
          return v == null || v === '' ? '--' : this.taskStatusLabel(String(v))
        }
        return norm(v) || '--'
      }
      const out = []
      Object.keys(SNAPSHOT_LABELS).forEach(k => {
        if (norm(before[k]) !== norm(after[k])) {
          out.push({
            key: k,
            label: SNAPSHOT_LABELS[k],
            old: show(k, before[k]),
            new: show(k, after[k])
          })
        }
      })
      return out
    },
    loadChangeLogs() {
      if (!this.task.taskId) {
        return
      }
      taskChangeLogs(this.task.taskId).then(res => {
        this.changeLogs = res.data || []
      }).catch(() => {
        this.changeLogs = []
      })
    },
    removeEditFile(f) {
      if (f.auditStatus === '60') {
        this.$message.warning('已完成的需求表不能移除')
        return
      }
      if (this.editFiles.length <= 1) {
        this.$message.warning('不能移除全部需求表')
        return
      }
      this.editFiles = this.editFiles.filter(x => x.fileId !== f.fileId)
      if (this.removedIds.indexOf(f.fileId) < 0) {
        this.removedIds.push(f.fileId)
      }
      // 刚加进来的又移除：两边都不算
      this.addedRows = this.addedRows.filter(x => x.fileId !== f.fileId)
    },
    openAddFile() {
      this.addKeyword = ''
      this.addCandidates = []
      this.addSelected = []
      this.addVisible = true
      this.loadAddCandidates()
    },
    /** 候选：已在本任务、或已在同支线其他未结单任务里的不会出现 */
    loadAddCandidates() {
      if (!this.task.taskId) {
        return
      }
      this.addLoading = true
      searchAttachable(this.task.taskId, this.addKeyword).then(res => {
        this.addCandidates = res.data || []
      }).catch(() => {
        this.addCandidates = []
      }).finally(() => {
        this.addLoading = false
      })
    },
    onAddSelection(rows) {
      this.addSelected = rows || []
    },
    confirmAddFile() {
      const rows = this.addSelected || []
      if (!rows.length) {
        return
      }
      rows.forEach(r => {
        if (this.editFiles.some(x => x.fileId === r.fileId)) {
          return
        }
        this.editFiles.push({
          fileId: r.fileId,
          fileName: r.fileName,
          reqCode: r.reqCode,
          auditStatus: r.auditStatus
        })
        this.addedRows.push(r)
      })
      this.addVisible = false
    },
    submitEdit() {
      if (!this.task.taskId) {
        return
      }
      const hasAdded = this.addedRows.length > 0
      // 工业化线一表一派且工序串行，后端也拦；这里提前给提示
      if ((hasAdded || this.removedIds.length) && this.isIndustrial) {
        return this.$modal.msgError('工业化线任务不支持增减需求表')
      }
      this.editSaving = true
      const f = this.editForm
      // 编号不传：后端只在分类变化时按新前缀重算；下单时间也不传
      updateTaskInfo({
        taskId: this.task.taskId,
        projectName: f.projectName,
        projectType: f.projectType,
        category: f.category,
        orderNo: f.orderNo,
        expectFinishTime: f.expectFinishTime,
        remark: f.remark,
        workerRemark: f.workerRemark,
        addFileIds: this.addedRows.map(r => r.fileId),
        removeFileIds: this.removedIds.slice()
      }).then(res => {
        this.$modal.msgSuccess((res && res.msg) || '已保存')
        this.editing = false
        this.removedIds = []
        this.addedRows = []
        this.projectMatch = null
        this.load()
      }).catch(() => {}).finally(() => {
        this.editSaving = false
      })
    },

    downloadTaskDoc(kind) {
      if (!this.task.taskId) {
        return
      }
      this.docLoading = true
      downloadSoftwareTaskDoc(this.task.taskId, kind).then(res => {
        const blob = res instanceof Blob ? res : new Blob([res])
        const label = kind === 'instruction' ? '软件开发任务指示书' : '软件开发任务需求列表'
        this.saveBlob(blob, (this.task.taskNo || this.task.taskId) + '-' + label + '.docx')
      }).catch(() => {
        this.$modal.msgError('该任务尚未生成任务书')
      }).finally(() => {
        this.docLoading = false
      })
    },
    downloadAllAttach() {
      if (!this.task.taskId) {
        return
      }
      this.zipLoading = true
      downloadTaskAllAttachZip(this.task.taskId).then(res => {
        const blob = res instanceof Blob ? res : new Blob([res])
        this.saveBlob(blob, '任务附件-' + (this.task.taskNo || this.task.taskId) + '.zip')
      }).catch(() => {
        this.$modal.msgError('打包下载失败')
      }).finally(() => {
        this.zipLoading = false
      })
    },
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
    }
  }
}
</script>

<style scoped>
.task-detail-page .cl-url-row {
  display: flex;
  align-items: center;
  gap: 6px;
}
.task-detail-page .cl-url-prefix {
  flex: 0 0 auto;
  padding: 0 8px;
  height: 32px;
  line-height: 32px;
  background: #f5f7fa;
  border: 1px solid #dcdfe6;
  border-radius: 4px;
  color: #909399;
  font-size: 12px;
  white-space: nowrap;
  user-select: none;
}
.task-detail-page .danger-text { color: #f56c6c; }
.task-detail-page .detail-header {
  margin-bottom: 16px;
}

.task-detail-page .header-content {
  display: flex;
  align-items: center;
  gap: 10px;
}

.task-detail-page .header-title {
  font-size: 16px;
  font-weight: 600;
  color: var(--text-primary, #172b4d);
}

.task-detail-page .card {
  background: var(--card-bg, #fff);
  border-radius: var(--radius, 10px);
  box-shadow: var(--shadow-sm, 0 1px 3px rgba(23, 43, 77, 0.06));
  padding: 16px 20px 20px;
  margin-bottom: 16px;
}

.task-detail-page .card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
}

.task-detail-page .card-head h3 {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
  color: var(--text-primary, #172b4d);
}

.task-detail-page .count {
  font-size: 12px;
  color: var(--text-secondary, #5e6c84);
}

/* 备注可能有十来行，按原文换行展示，不截断、不设行高上限 */
.task-detail-page .remark-cell {
  white-space: pre-wrap;
  word-break: break-word;
  line-height: 1.6;
  color: var(--text-primary, #172b4d);
}

.task-detail-page .none-text {
  color: var(--text-light, #8993a4);
}

/* 历史轮次：每轮一个分组，轮次标题与当前轮在视觉上区分开 */
.task-detail-page .history-group + .history-group {
  margin-top: 14px;
}

.task-detail-page .history-round {
  font-size: 12px;
  color: var(--text-secondary, #5e6c84);
  margin-bottom: 6px;
}

/* 内联编辑：只读字段与提示 */
.task-detail-page .readonly-field {
  color: #5E6C84;
}
.task-detail-page .edit-tip {
  margin-top: 4px;
  font-size: 12px;
  color: #8993A4;
}
.task-detail-page .edit-file-actions {
  margin-top: 8px;
  display: flex;
  align-items: center;
  gap: 10px;
}
/* 修改记录 */
.task-detail-page .change-row {
  padding: 8px 0;
  border-bottom: 1px dashed #EBECF0;
}
.task-detail-page .change-row:last-child {
  border-bottom: none;
}
.task-detail-page .change-head {
  font-size: 12px;
  color: #5E6C84;
  margin-bottom: 4px;
}
.task-detail-page .diff-line {
  font-size: 12px;
  line-height: 1.8;
}
.task-detail-page .diff-label {
  display: inline-block;
  width: 100px;
  color: #8993A4;
}
.task-detail-page .diff-old {
  color: #DC2626;
  text-decoration: line-through;
  word-break: break-all;
}
.task-detail-page .diff-arrow {
  margin: 0 6px;
  color: #8993A4;
}
.task-detail-page .diff-new {
  color: #16A34A;
  word-break: break-all;
}

.task-detail-page .actions {
  display: flex;
  justify-content: flex-end;
  gap: 12px;
}
</style>

<!--
  项目候选下拉：el-autocomplete 的下拉挂在 body 下，scoped 样式够不着。
-->
<style>
/* 下拉挂在 body 下，不能带 .task-detail-page 前缀 */
.proj-opt {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}
.proj-opt .proj-meta {
  font-size: 12px;
  color: #8993A4;
}
</style>
