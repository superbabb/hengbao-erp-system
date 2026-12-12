<template>
  <div class="process-list">
    <!-- 搜索：只查需求名称，只作用于当前 Tab -->
    <el-form :inline="true" size="small" class="tab-search">
      <el-form-item label="需求名称" label-width="70px">
        <el-input :value="keyword" placeholder="输入需求名称" clearable style="width: 200px"
          @input="$emit('update:keyword', $event)" />
      </el-form-item>
    </el-form>

    <!-- 待完成且已绑工业化单：需求表 / 数据类型 / 芯片类型 / 任务编号 -->
    <template v-if="splitTables">
      <div v-if="boundRows.length" class="sub-table-title">
        已建工业化单 <el-tag size="mini" type="success" effect="plain">{{ boundRows.length }} 条</el-tag>
      </div>
      <el-table v-if="boundRows.length" v-loading="loading" :data="boundRows" size="small" border
        :row-class-name="rowClassName" :cell-class-name="cellClassName">
        <el-table-column label="需求表" prop="fileName" min-width="280" class-name="cell-file-name" sortable>
          <template slot-scope="scope">{{ scope.row.fileName || '--' }}</template>
        </el-table-column>
        <el-table-column label="数据类型" prop="indDataType" width="110" align="center" sortable>
          <template slot-scope="scope">{{ scope.row.indDataType || '--' }}</template>
        </el-table-column>
        <el-table-column label="芯片类型" prop="chipModel" min-width="180" show-overflow-tooltip sortable>
          <template slot-scope="scope">{{ scope.row.chipModel || '--' }}</template>
        </el-table-column>
        <el-table-column label="任务编号" prop="taskNo" width="110" align="center" sortable>
          <template slot-scope="scope">{{ scope.row.taskNo || '---' }}</template>
        </el-table-column>
        <el-table-column label="过程" prop="seqNo" width="170" sortable :sort-method="sortBySeqNo">
          <template slot-scope="scope">
            <span>{{ scope.row.seqNo }}. {{ scope.row.processName }}</span>
            <el-tag v-if="scope.row.needAttach === '1'" size="mini" type="warning" effect="plain"
              style="margin-left:6px">需附件</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="期望完成时间" prop="expectFinishTime" width="150" align="center" sortable>
          <template slot-scope="scope">
            {{ parseTime(scope.row.expectFinishTime, '{y}-{m}-{d} {h}:{i}') || '--' }}
          </template>
        </el-table-column>
        <el-table-column label="说明 / 意见" width="240" class-name="cell-remark">
          <template slot-scope="scope">
            <span v-if="scope.row.status === '2' && scope.row.verifyRemark">{{ scope.row.verifyRemark }}</span>
            <span v-else-if="scope.row.devRemark">{{ scope.row.devRemark }}</span>
            <span v-else>--</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="200" align="center" fixed="right">
          <template slot-scope="scope">
            <el-button v-if="scope.row.status === '0'" key="btn-finish-b" size="mini" type="primary"
              icon="el-icon-check" @click="$emit('complete', scope.row)">完成</el-button>
            <span v-else-if="scope.row.status === '1'" class="waiting-text">等待验收</span>
            <span v-else class="done-text">已完成</span>
            <el-button v-if="scope.row.taskId" size="mini" type="text"
              @click="$emit('open-detail', scope.row)">详情</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div v-if="plainRows.length" class="sub-table-title" :style="boundRows.length ? 'margin-top:18px' : ''">
        直接派发需求表 <el-tag size="mini" type="info" effect="plain">{{ plainRows.length }} 条</el-tag>
      </div>
      <el-table v-if="plainRows.length" v-loading="loading" :data="plainRows" size="small" border
        :row-class-name="rowClassName" :cell-class-name="cellClassName">
          <el-table-column label="需求名称" prop="fileName" min-width="320" class-name="cell-file-name" sortable>
            <template slot-scope="scope">{{ scope.row.fileName || '--' }}</template>
          </el-table-column>
          <el-table-column label="任务编号" prop="taskNo" width="110" align="center" sortable>
            <template slot-scope="scope">{{ scope.row.taskNo || '---' }}</template>
          </el-table-column>
          <el-table-column label="过程" prop="seqNo" width="170" sortable :sort-method="sortBySeqNo">
            <template slot-scope="scope">
              <span>{{ scope.row.seqNo }}. {{ scope.row.processName }}</span>
              <el-tag v-if="scope.row.needAttach === '1'" size="mini" type="warning" effect="plain"
                style="margin-left:6px">需附件</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="期望完成时间" prop="expectFinishTime" width="150" align="center" sortable>
            <template slot-scope="scope">
              {{ parseTime(scope.row.expectFinishTime, '{y}-{m}-{d} {h}:{i}') || '--' }}
            </template>
          </el-table-column>
          <el-table-column label="说明 / 意见" width="280" class-name="cell-remark">
            <template slot-scope="scope">
              <span v-if="scope.row.status === '2' && scope.row.verifyRemark">{{ scope.row.verifyRemark }}</span>
              <span v-else-if="scope.row.devRemark">{{ scope.row.devRemark }}</span>
              <span v-else>--</span>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="200" align="center" fixed="right">
            <template slot-scope="scope">
              <el-button v-if="scope.row.status === '0'" key="btn-finish-p" size="mini" type="primary"
                icon="el-icon-check" @click="$emit('complete', scope.row)">完成</el-button>
              <span v-else-if="scope.row.status === '1'" class="waiting-text">等待验收</span>
              <span v-else class="done-text">已完成</span>
              <el-button v-if="scope.row.taskId" size="mini" type="text"
                @click="$emit('open-detail', scope.row)">详情</el-button>
            </template>
          </el-table-column>
      </el-table>
    </template>

    <el-table v-else v-loading="loading" :data="rows" size="small" border
      :row-class-name="rowClassName" :cell-class-name="cellClassName">
      <el-table-column label="需求名称" prop="fileName" min-width="320" class-name="cell-file-name" sortable>
        <template slot-scope="scope">{{ scope.row.fileName || '--' }}</template>
      </el-table-column>
      <el-table-column v-if="!isDataTab" label="任务编号" prop="taskNo" width="110" align="center" sortable>
        <template slot-scope="scope">{{ scope.row.taskNo || '---' }}</template>
      </el-table-column>
      <el-table-column v-if="!isDataTab" label="过程" prop="seqNo" width="170"
        sortable :sort-method="sortBySeqNo">
        <template slot-scope="scope">
          <span>{{ scope.row.seqNo }}. {{ scope.row.processName }}</span>
          <el-tag v-if="scope.row.needAttach === '1'" size="mini" type="warning" effect="plain"
            style="margin-left:6px">需附件</el-tag>
        </template>
      </el-table-column>
      <!-- 期望完成时间：字段在任务上，展开过程行时带下来；数据组无任务，不显示 -->
      <el-table-column v-if="!isDataTab" label="期望完成时间" prop="expectFinishTime" width="150" align="center" sortable>
        <template slot-scope="scope">
          {{ parseTime(scope.row.expectFinishTime, '{y}-{m}-{d} {h}:{i}') || '--' }}
        </template>
      </el-table-column>
      <!-- 实际完成时间：取过程级 dev_finish_time，开发人员点「完成」时写入；
           「待完成」页签下该列必为空，故不显示 -->
      <el-table-column v-if="!isDataTab && activeTab !== '0'" label="实际完成时间" prop="devFinishTime"
        width="150" align="center" sortable>
        <template slot-scope="scope">
          {{ parseTime(scope.row.devFinishTime, '{y}-{m}-{d} {h}:{i}') || '--' }}
        </template>
      </el-table-column>
      <el-table-column label="状态" width="100" align="center">
        <template slot-scope="scope">
          <el-tag :type="processStatusType(scope.row.status, scope.row)" size="mini">{{ processStatusLabel(scope.row.status, scope.row) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="说明 / 意见" width="280" class-name="cell-remark">
        <template slot-scope="scope">
          <span v-if="scope.row.status === '2' && scope.row.verifyRemark">{{ scope.row.verifyRemark }}</span>
          <span v-else-if="scope.row.devRemark">{{ scope.row.devRemark }}</span>
          <span v-else>--</span>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="200" align="center" fixed="right">
        <template slot-scope="scope">
          <!-- 只有「未开始」能点；权限由后端 @PreAuthorize 把关 -->
          <el-button v-if="scope.row.status === '0'" key="btn-finish" size="mini" type="primary"
            icon="el-icon-check" @click="$emit('complete', scope.row)">完成</el-button>
          <span v-else-if="scope.row.status === '1'" class="waiting-text">等待验收</span>
          <span v-else class="done-text">已完成</span>
          <!-- 详情：看本任务关联的需求表（数据组无任务，不显示） -->
          <el-button v-if="!isDataTab && scope.row.taskId" size="mini" type="text"
            @click="$emit('open-detail', scope.row)">详情</el-button>
        </template>
      </el-table-column>
    </el-table>

    <div v-if="!loading && !rows.length" class="empty-tip">当前没有需要处理的任务</div>
  </div>
</template>

<script>
import { processStatusLabel, processStatusType } from '@/utils/fileversion/dict'

/**
 * 过程清单面板：开发人员看待完成 / 待验收 / 已完成 / 全部。
 * 数据范围由后端按登录用户锁定，行已由父页过滤排序。
 */
export default {
  name: 'ProcessListPanel',
  props: {
    loading: {
      type: Boolean,
      default: false
    },
    rows: {
      type: Array,
      default: () => []
    },
    /** 当前页签名：'0' 待完成 / '1' 待验收 / '2' 已完成 / all / dataTodo / dataDone */
    activeTab: {
      type: String,
      default: '0'
    },
    /** 数据组页签：没有任务，隐藏任务相关列 */
    isDataTab: {
      type: Boolean,
      default: false
    },
    keyword: {
      type: String,
      default: ''
    }
  },
  computed: {
    /**
     * 待完成页签拆两张表：已建工业化单的走新派发，其余是旧方式直接派需求表。
     * 只在工业化线出现时启用，系统组、数据组可见内容完全不变。
     */
    splitTables() {
      if (String(this.activeTab) !== '0' || this.isDataTab) {
        return false
      }
      return (this.rows || []).some(r => String(r.lineType || '').indexOf('industrial') === 0)
    },
    /** 已绑工业化单的行 */
    boundRows() {
      if (!this.splitTables) {
        return []
      }
      return (this.rows || []).filter(r => !!r.paramId)
    },
    /** 未绑工业化单的行：旧方式直接派需求表 */
    plainRows() {
      if (!this.splitTables) {
        return []
      }
      return (this.rows || []).filter(r => !r.paramId)
    }
  },
  methods: {
    processStatusLabel,
    processStatusType,
    /** 过程列按 seqNo 数值排序 */
    sortBySeqNo(a, b) {
      return Number(a.seqNo) - Number(b.seqNo)
    },
    /** 期望完成时间转时间戳；无值或不可解析返回 null */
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
    /** 超期行整行标红 */
    rowClassName({ row }) {
      return this.isOverdue(row) ? 'overdue-row' : ''
    },
    /** 超期行的单元格标红，状态列与操作列除外 */
    cellClassName({ row, column }) {
      if (!this.isOverdue(row)) {
        return ''
      }
      const label = column && column.label
      if (label === '操作' || label === '状态') {
        return ''
      }
      return 'overdue-cell'
    }
  }
}
</script>

<style scoped>
/* 需求名称：多个需求表合并为一个任务或组合派发时名字很长，换行完整展示 */
.process-list >>> .cell-file-name .cell {
  white-space: normal;
  word-break: break-all;
  line-height: 20px;
}
/* 双表模式的小标题 */
.process-list .sub-table-title {
  margin: 0 0 6px;
  font-size: 13px;
  font-weight: 600;
  color: var(--text-regular, #606266);
}
</style>
