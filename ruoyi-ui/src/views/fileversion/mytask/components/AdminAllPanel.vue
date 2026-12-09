<template>
  <div class="admin-all">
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
</template>

<script>
import { checkRole } from '@/utils/permission'
import { sortRows } from '@/utils/fileversion/tableSort'
import {
  taskLineLabel as lineLabel,
  TASK_CATEGORIES,
  taskStatusLabel,
  taskStatusType,
  categoryLabel as dictCategoryLabel
} from '@/utils/fileversion/dict'
import adminVirtualScroll from '../mixins/adminVirtualScroll'

const CATEGORY_OPTIONS = TASK_CATEGORIES.map(c => ({ value: c.value, label: c.label }))

/**
 * 本组任务：系统组 / 工业化组两张虚拟滚动表，以及管理员可见的数据组工序。
 */
export default {
  name: 'AdminAllPanel',
  mixins: [adminVirtualScroll],
  props: {
    isAdmin: { type: Boolean, default: false },
    myGroups: { type: Array, default: () => [] }
  },
  computed: {
    CATEGORY_OPTIONS() { return CATEGORY_OPTIONS },
    showSystemTaskTable() {
      return checkRole(['system_leader'])
    },
    showIndustrialTaskTable() {
      return checkRole(['industrial_leader'])
    },
    taskScopeGroups() {
      if (this.isAdmin) return []
      const allow = ['system', 'industrial']
      return (this.myGroups || []).map(g => g.groupCode).filter(c => c && allow.indexOf(c) >= 0)
    }
  },
  mounted() {
    window.addEventListener('resize', this.onWindowResize)
  },
  beforeDestroy() {
    window.removeEventListener('resize', this.onWindowResize)
  },
  methods: {
    refresh() {
      if (!this.adminDevOptions.length) this.loadAdminDevOptions()
      return this.getAdminAll()
    },
    onWindowResize() {
      this.adminGroups().forEach(g => this.updateAdminViewport(g))
    },
    onDataProcSort({ prop, order }) {
      sortRows(this.adminDataProcesses, prop, order)
      this.dataProcLimit = 15
      const wrap = this.$refs.dataProcTable && this.$refs.dataProcTable.bodyWrapper
      if (wrap) wrap.scrollTop = 0
    },
    categoryLabel: dictCategoryLabel,
    lineLabel,
    taskStatusLabel,
    taskStatusType,
    latestDevText(row) {
      if (!row) return '--'
      return row.latestDevNickName || row.latestDevUserName
        || row.developUserNickName || row.developUserName || '--'
    },
    handleOpenTaskDetail(row) {
      if (!row || !row.taskId) return
      this.$router.push({ path: '/aux/taskdetail', query: { taskId: row.taskId } })
    },
    handleEditTask(row) {
      if (!row || !row.taskId) return
      this.$router.push({ path: '/aux/taskdetail', query: { taskId: row.taskId, edit: 1 } })
    }
  }
}
</script>

<style scoped>
.admin-all .admin-search-bar { display: flex; gap: 8px; margin-bottom: 10px; }
.admin-all .admin-search-bar .el-input { max-width: 320px; }
.admin-all .admin-filter-bar { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; margin-bottom: 10px; }
.admin-all .section-title { margin-bottom: 8px; color: #172B4D; font-size: 14px; font-weight: 600; }
.admin-all .section-title .el-tag { margin-left: 6px; }
.admin-all .empty-tip { margin-top: 16px; text-align: center; color: #8993A4; font-size: 13px; }
.admin-all .admin-task-scroll { height: calc(100vh - 320px); min-height: 320px; overflow-y: auto; border: 1px solid #EBEEF5; border-radius: 4px; background: #FFF; }
.admin-all .admin-head, .admin-all .admin-row { display: grid; grid-template-columns: 130px minmax(150px, 1fr) 96px 88px 96px 110px 88px 138px 64px; }
.admin-all .admin-head-industrial, .admin-all .admin-row-industrial { display: grid; grid-template-columns: 130px minmax(150px, 1fr) 96px 160px 110px 88px 138px 64px; align-items: center; gap: 8px; padding: 0 12px; box-sizing: border-box; }
.admin-all .admin-head { position: sticky; top: 0; z-index: 2; height: 40px; background: #F5F7FA; border-bottom: 1px solid #EBEEF5; color: #172B4D; font-size: 13px; font-weight: 600; }
.admin-all .admin-row { height: 52px; border-bottom: 1px solid #F2F4F7; color: #172B4D; font-size: 13px; }
.admin-all .admin-row:hover { background: #F5F7FA; }
.admin-all .admin-row .ac-req { display: flex; align-items: center; gap: 4px; min-width: 0; }
.admin-all .admin-row .ac-ellipsis { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.admin-all .admin-row .ac-sub { flex: 0 0 auto; color: #909399; font-size: 11px; }
.admin-all .admin-virtual-inner { position: relative; }
.admin-all .admin-virtual-content { will-change: transform; }
.admin-all .admin-more-tip { padding: 10px 0; text-align: center; color: #8993A4; font-size: 12px; }
</style>
