<template>
  <div>
    <!-- 搜索：只查需求名称，只作用于当前 Tab -->
    <el-form :inline="true" size="small" class="tab-search">
      <el-form-item label="需求名称" label-width="70px">
        <el-input :value="keyword" placeholder="输入需求名称" clearable style="width: 200px"
          @input="$emit('update:keyword', $event)" />
      </el-form-item>
      <!-- 组合行会污染按需求表名的搜索，可只选其中一类 -->
      <el-form-item label="类型" label-width="40px">
        <el-select :value="pendingType" placeholder="全部" clearable style="width: 130px"
          @input="$emit('update:pendingType', $event)">
          <el-option label="需求表" value="file" />
          <el-option label="组合派发" value="combo" />
        </el-select>
      </el-form-item>
    </el-form>

    <!-- 待分派按组拆三块：系统组 / 工业化组 / 数据组，各带条目数统计 -->

    <!-- 系统组：按**项目**聚合，一行 = 一个项目 -->
    <div v-if="systemRows.length" class="verify-group-block">
      <div class="verify-group-title">
        系统组
        <el-tag size="mini" type="success" effect="plain">{{ systemRows.length }} 条</el-tag>
      </div>
      <el-table v-loading="dispatchLoading" :data="systemRows" size="small" border>
        <!-- 首列只显示需求表名（派发仍按项目展开，但列上不暴露项目名）；名字点一下即下载 -->
        <el-table-column label="需求表" prop="fileName" min-width="200" show-overflow-tooltip sortable>
          <template slot-scope="scope">
            <el-link v-if="scope.row.fileId" type="primary" :underline="false"
              @click.stop="$emit('download-file', scope.row)">{{ scope.row.fileName || '--' }}</el-link>
            <span v-else>{{ scope.row.fileName || '--' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="需求编号" prop="reqCode" width="150" align="center" sortable>
          <template slot-scope="scope">{{ scope.row.reqCode || '---' }}</template>
        </el-table-column>
        <el-table-column label="存放路径" prop="currentPath" min-width="170" show-overflow-tooltip sortable>
          <template slot-scope="scope">{{ scope.row.currentPath || '--' }}</template>
        </el-table-column>
        <el-table-column label="审核派发人" prop="assignByName" width="110" align="center" sortable>
          <template slot-scope="scope">{{ scope.row.assignByName || '--' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="210" align="center" fixed="right">
          <template slot-scope="scope">
            <el-button size="mini" type="primary"
              @click="$emit('open-dispatch', scope.row)">逐工序派人</el-button>
            <el-button size="mini" type="danger" plain
              @click="$emit('terminate', scope.row)">终止</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <!-- 工业化组 / 数据组：逐表显示，结构相同，走同一个 v-for -->
    <div v-for="blk in blocks" :key="blk.key" class="verify-group-block">
      <div class="verify-group-title">
        {{ blk.title }}
        <el-tag size="mini" type="success" effect="plain">{{ blk.rows.length }} 条</el-tag>
      </div>
      <el-table v-loading="dispatchLoading" :data="blk.rows" size="small" border>
        <el-table-column label="需求名称" prop="fileName" min-width="240" sortable>
          <template slot-scope="scope">
            <!-- 组合行：整体一行，列出全部成员，按组合派人 -->
            <div v-if="scope.row.comboId" class="combo-cell">
              <el-tag size="mini" type="warning" effect="plain">
                组合 {{ scope.row.comboFileCount }} 张
              </el-tag>
              <div v-for="(n, i) in comboMemberNames(scope.row)" :key="i" class="combo-member">
                {{ i + 1 }}. {{ n }}
              </div>
            </div>
            <template v-else>
              <el-link v-if="hasRealFile(scope.row)" type="primary" :underline="false"
                @click.stop="$emit('download-file', scope.row)">{{ scope.row.fileName || '--' }}</el-link>
              <span v-else>{{ scope.row.fileName || '--' }}</span>
            </template>
          </template>
        </el-table-column>
        <el-table-column label="需求编号" prop="reqCode" width="150" align="center" sortable>
          <template slot-scope="scope">{{ scope.row.reqCode || '---' }}</template>
        </el-table-column>
        <el-table-column label="存放路径" prop="currentPath" min-width="170" show-overflow-tooltip sortable>
          <template slot-scope="scope">{{ scope.row.currentPath || '--' }}</template>
        </el-table-column>
        <el-table-column label="审核派发人" prop="assignByName" width="110" align="center" sortable>
          <template slot-scope="scope">{{ scope.row.assignByName || '--' }}</template>
        </el-table-column>
        <el-table-column v-if="blk.showAction" label="操作" width="210" align="center" fixed="right">
          <template slot-scope="scope">
            <!-- 整列按 blk.showAction 显隐：数据组不派人，无操作列 -->
            <el-button size="mini" type="primary"
              @click="$emit('open-dispatch', scope.row)">逐工序派人</el-button>
            <el-button size="mini" type="danger" plain
              @click="$emit('terminate', scope.row)">终止</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <!-- 三块都空时的提示 -->
    <div v-if="!dispatchLoading && !systemRows.length && !blocks.length" class="empty-tip">
      当前没有待派发的需求
    </div>

    <!-- 已派人（可更换开发人员）：只列出还有未开始过程、且尚未被上级验收的线 -->
    <div class="section-title" style="margin-top:20px">
      已派人（可更换开发人员）
      <el-tag v-if="reassignDisplayCount" size="mini" type="info" effect="plain">
        {{ reassignDisplayCount }} 条
      </el-tag>
    </div>
    <!-- 系统组：按任务派发，一行 = 一个任务（换人整批生效） -->
    <el-table v-if="reassignSystemRows.length" v-loading="dispatcherLoading"
      :data="reassignSystemRows" size="small" border style="margin-top:10px">
      <el-table-column label="任务编号" prop="taskNo" width="130" align="center" sortable>
        <template slot-scope="scope">{{ scope.row.taskNo || '--' }}</template>
      </el-table-column>
      <el-table-column label="项目" prop="projectName" min-width="220" show-overflow-tooltip sortable>
        <template slot-scope="scope">{{ scope.row.projectName || scope.row.fileName || '--' }}</template>
      </el-table-column>
      <el-table-column label="支线" width="130" align="center">
        <template slot-scope="scope">
          <el-tag v-if="scope.row.lineType" size="mini" effect="plain">
            {{ lineLabel(scope.row.lineType) }}
          </el-tag>
          <span v-else>--</span>
        </template>
      </el-table-column>
      <el-table-column label="需求表数" prop="taskFileCount" width="100" align="center" sortable>
        <template slot-scope="scope">{{ scope.row.taskFileCount == null ? '--' : scope.row.taskFileCount }}</template>
      </el-table-column>
      <el-table-column label="当前开发人员" prop="devUserName" width="150" align="center" show-overflow-tooltip sortable>
        <template slot-scope="scope">
          {{ scope.row.devUserNickName || scope.row.devUserName || '--' }}
        </template>
      </el-table-column>
      <el-table-column label="操作" width="120" align="center" fixed="right">
        <template slot-scope="scope">
          <!-- 更换人员：整批工序一起换（同一任务下的同编码工序） -->
          <el-button size="mini" type="warning"
            @click="$emit('open-reassign', scope.row)">更换人员</el-button>
        </template>
      </el-table-column>
    </el-table>
    <!-- 工业化组：一表一派，一行 = 一道工序 -->
    <el-table v-if="reassignIndustrialRows.length" v-loading="dispatcherLoading"
      :data="reassignIndustrialRows" size="small" border style="margin-top:10px">
      <el-table-column label="需求名称" prop="fileName" min-width="220" show-overflow-tooltip sortable>
        <template slot-scope="scope">{{ scope.row.fileName || '--' }}</template>
      </el-table-column>
      <el-table-column label="需求编号" prop="reqCode" width="160" align="center" sortable>
        <template slot-scope="scope">{{ scope.row.reqCode || '---' }}</template>
      </el-table-column>
      <el-table-column label="支线" width="130" align="center">
        <template slot-scope="scope">
          <el-tag size="mini" effect="plain">{{ lineLabel(scope.row.lineType) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="工序" prop="processName" min-width="130" show-overflow-tooltip sortable>
        <template slot-scope="scope">{{ scope.row.processName || '--' }}</template>
      </el-table-column>
      <el-table-column label="当前开发人员" prop="devUserName" width="140" align="center" sortable>
        <template slot-scope="scope">
          {{ scope.row.devUserNickName || scope.row.devUserName || '--' }}
        </template>
      </el-table-column>
      <el-table-column label="操作" width="120" align="center" fixed="right">
        <template slot-scope="scope">
          <el-button size="mini" type="warning"
            @click="$emit('open-reassign', scope.row)">更换人员</el-button>
        </template>
      </el-table-column>
    </el-table>
    <div v-if="!dispatcherLoading && !reassignDisplayCount" class="empty-tip">
      当前没有数据
    </div>
  </div>
</template>

<script>
import { lineLabel } from '@/utils/fileversion/dict'

/**
 * 待分派面板：待派发（系统组按项目、工业化组/数据组逐表）+ 已派人可更换。
 */
export default {
  name: 'PendingAssignPanel',
  props: {
    dispatchLoading: {
      type: Boolean,
      default: false
    },
    dispatcherLoading: {
      type: Boolean,
      default: false
    },
    /** 待派发原始行，按 groupCode 分块 */
    dispatchList: {
      type: Array,
      default: () => []
    },
    /** 已派人原始行，groupCode = system 为系统线，其余为工业化线 */
    reassignable: {
      type: Array,
      default: () => []
    },
    keyword: {
      type: String,
      default: ''
    },
    /** '' 全部 / 'file' 只看需求表 / 'combo' 只看组合 */
    pendingType: {
      type: String,
      default: ''
    }
  },
  computed: {
    systemRows() {
      return this.flt(this.byPendingType(
        this.dispatchList.filter(r => (r.groupCode || '') === 'system')))
    },
    industrialRows() {
      return this.byPendingType(
        this.dispatchList.filter(r => (r.groupCode || '') === 'industrial'))
    },
    dataRows() {
      return this.byPendingType(
        this.dispatchList.filter(r => (r.groupCode || '') === 'data'))
    },
    /**
     * 工业化组 / 数据组两块（列结构相同，模板一个 v-for）。
     * 系统组列不同，单独写；搜索无结果时整块不渲染。
     */
    blocks() {
      return [
        { key: 'industrial', title: '工业化组', rows: this.flt(this.industrialRows), showAction: true },
        // 数据组只监看、不派人，故不给「逐工序派人」按钮
        { key: 'data', title: '数据组', rows: this.flt(this.dataRows), showAction: false }
      ].filter(b => b.rows.length)
    },
    reassignSystemRows() {
      return this.flt((this.reassignable || [])
        .filter(r => (r.groupCode || '') === 'system')
        .map(r => Object.assign({}, r, { fileName: r.projectName || r.fileName })))
    },
    reassignIndustrialRows() {
      return this.flt((this.reassignable || []).filter(r => (r.groupCode || '') !== 'system'))
    },
    /** 「已派人」标题旁的数量：两块表格实际渲染的行数 */
    reassignDisplayCount() {
      return this.reassignSystemRows.length + this.reassignIndustrialRows.length
    }
  },
  methods: {
    lineLabel,
    /** 按需求名称关键词过滤，空关键词不过滤 */
    flt(rows) {
      const k = (this.keyword || '').trim().toLowerCase()
      if (!k || !rows) {
        return rows || []
      }
      return rows.filter(r => {
        const name = r.fileName || r.projectName || ''
        return String(name).toLowerCase().indexOf(k) >= 0
      })
    },
    /** 类型筛选：空值不过滤，需求表与组合都显示 */
    byPendingType(rows) {
      if (!this.pendingType) {
        return rows || []
      }
      const wantCombo = this.pendingType === 'combo'
      return (rows || []).filter(r => !!r.comboId === wantCombo)
    },
    /** 行里是否指向真实需求表（无表任务的 file_id 是 NOFILE: 占位，不能下载） */
    hasRealFile(row) {
      const id = row && row.fileId
      return !!id && id.indexOf('NOFILE:') !== 0
    },
    /** 组合成员名：后端用 $ 拼接，拆开展示 */
    comboMemberNames(row) {
      return String((row && row.comboLabel) || '').split('$').filter(Boolean)
    }
  }
}
</script>
