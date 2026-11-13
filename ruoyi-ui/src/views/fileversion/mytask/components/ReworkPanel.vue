<template>
  <div>
    <!-- 临时派单入口 -->
    <div style="margin-bottom:10px">
      <el-button type="warning" plain size="small" icon="el-icon-plus"
        @click="$emit('open-temp')">临时派单</el-button>
      <!-- 无需求表建任务：仅系统组派发人员使用 -->
      <el-button v-if="!isIndustrialDispatcher" type="info" plain size="small" icon="el-icon-document-add"
        @click="$emit('open-no-req')">无需求表建任务</el-button>
    </div>

    <!-- 系统组：一行 = 一个任务 -->
    <el-table v-if="systemRows.length" v-loading="loading" :data="systemRows" size="small" border
      :key="'rework-sys'">
      <el-table-column label="任务名称" prop="projectName" min-width="260" show-overflow-tooltip
        sortable :sort-method="sortByTaskName">
        <template slot-scope="scope">
          {{ scope.row.projectName || scope.row.fileName || scope.row.taskNo || '--' }}
        </template>
      </el-table-column>
      <el-table-column label="任务编号" prop="taskNo" width="150" align="center" sortable>
        <template slot-scope="scope">{{ scope.row.taskNo || '--' }}</template>
      </el-table-column>
      <el-table-column label="需求表数" prop="taskFileCount" width="100" align="center" sortable>
        <template slot-scope="scope">
          {{ scope.row.taskFileCount == null ? '--' : scope.row.taskFileCount }}
        </template>
      </el-table-column>
      <el-table-column label="当前开发人员" prop="devUserName" width="160" align="center" sortable>
        <template slot-scope="scope">
          {{ scope.row.devUserNickName || scope.row.devUserName || '--' }}
        </template>
      </el-table-column>
      <el-table-column label="操作" width="110" align="center" fixed="right">
        <template slot-scope="scope">
          <el-button size="mini" type="danger" plain
            @click="$emit('rework', scope.row)">返工</el-button>
        </template>
      </el-table-column>
    </el-table>

    <!-- 工业化组：一行 = 一个任务，可逐工序回溯；首列直接显示任务下的需求表名称 -->
    <el-table v-if="industrialRows.length" v-loading="loading" :data="industrialRows" size="small" border
      :key="'rework-ind'" :style="{ marginTop: systemRows.length ? '12px' : '0' }">
      <el-table-column label="需求表名称" prop="fileNames" min-width="320" show-overflow-tooltip
        sortable :sort-method="sortByFileNames">
        <template slot-scope="scope">
          {{ scope.row.fileNames || scope.row.fileName || scope.row.taskNo || '--' }}
        </template>
      </el-table-column>
      <el-table-column label="任务编号" prop="taskNo" width="150" align="center" sortable>
        <template slot-scope="scope">{{ scope.row.taskNo || '--' }}</template>
      </el-table-column>
      <el-table-column label="支线" width="130" align="center">
        <template slot-scope="scope">
          <el-tag size="mini" effect="plain">{{ lineLabel(scope.row.lineType) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="当前开发人员" prop="devUserName" width="150" align="center" sortable>
        <template slot-scope="scope">
          {{ scope.row.devUserNickName || scope.row.devUserName || '--' }}
        </template>
      </el-table-column>
      <el-table-column label="操作" width="130" align="center" fixed="right">
        <template slot-scope="scope">
          <el-button size="mini" type="danger" plain
            @click="$emit('rework', scope.row)">返工</el-button>
        </template>
      </el-table-column>
    </el-table>

    <div v-if="!loading && !systemRows.length && !industrialRows.length" class="empty-tip">
      当前没有可返工的任务
    </div>
  </div>
</template>

<script>
import { lineLabel } from '@/utils/fileversion/dict'

/**
 * 返工（临时派单）面板：系统组按任务、工业化组按任务逐工序回溯。
 */
export default {
  name: 'ReworkPanel',
  props: {
    loading: {
      type: Boolean,
      default: false
    },
    systemRows: {
      type: Array,
      default: () => []
    },
    industrialRows: {
      type: Array,
      default: () => []
    },
    /** 工业化组派发人员不显示「无需求表建任务」 */
    isIndustrialDispatcher: {
      type: Boolean,
      default: false
    }
  },
  methods: {
    lineLabel,
    /** 任务名称按 projectName / fileName / taskNo 取值排序 */
    sortByTaskName(a, b) {
      const va = a.projectName || a.fileName || a.taskNo || ''
      const vb = b.projectName || b.fileName || b.taskNo || ''
      return String(va).localeCompare(String(vb), 'zh-CN')
    },
    /** 需求表名称按 fileNames / fileName / taskNo 取值排序 */
    sortByFileNames(a, b) {
      const va = a.fileNames || a.fileName || a.taskNo || ''
      const vb = b.fileNames || b.fileName || b.taskNo || ''
      return String(va).localeCompare(String(vb), 'zh-CN')
    }
  }
}
</script>
