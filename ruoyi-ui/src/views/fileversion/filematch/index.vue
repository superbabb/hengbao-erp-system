<template>
  <div class="app-container file-match-page">

    <!-- ==================== 文件夹列表 ==================== -->
    <template v-if="view === 'list'">
      <el-form :inline="true" size="small" class="match-search">
        <el-form-item label="文件夹">
          <el-input v-model="query.keyword" placeholder="名称或路径" clearable style="width: 200px"
            @keyup.enter.native="handleQuery" />
        </el-form-item>
        <el-form-item>
          <el-checkbox v-model="query.onlyUnfinished">只显示未完成</el-checkbox>
        </el-form-item>
        <el-form-item>
          <el-checkbox v-model="query.onlyOld">只看只有旧文件</el-checkbox>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" icon="el-icon-search" @click="handleQuery">搜索</el-button>
          <el-button icon="el-icon-refresh" @click="resetQuery">重置</el-button>
        </el-form-item>
      </el-form>

      <!--
        不做表头排序：select 用驼峰别名（MyBatis 未开下划线映射），
        而 PageHelper 的 orderByColumn 会把驼峰转下划线，order by 引用的列名对不上别名。
        默认序已按旧文件数倒序 + 路径，足够用。
      -->
      <el-table v-loading="loading" :data="folders" size="small" border stripe>
        <el-table-column label="文件夹" prop="folderName" min-width="200">
          <template slot-scope="scope">{{ scope.row.folderName || '--' }}</template>
        </el-table-column>
        <el-table-column label="路径" prop="currentPath" min-width="260" show-overflow-tooltip />
        <el-table-column label="旧文件" width="90" align="center">
          <template slot-scope="scope">
            {{ scope.row.oldCount || 0 }}
            <span class="muted" v-if="scope.row.matchedOldCount">(已配 {{ scope.row.matchedOldCount }})</span>
          </template>
        </el-table-column>
        <el-table-column label="新文件" width="90" align="center">
          <template slot-scope="scope">
            {{ scope.row.newCount || 0 }}
            <span class="muted" v-if="scope.row.handledNewCount">(已处理 {{ scope.row.handledNewCount }})</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100" align="center">
          <template slot-scope="scope">
            <el-tag v-if="scope.row.matchFlag === '1'" size="mini" type="success" effect="plain">已完成</el-tag>
            <el-tag v-else size="mini" type="info" effect="plain">未完成</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="90" align="center" fixed="right">
          <template slot-scope="scope">
            <el-button size="mini" type="text" icon="el-icon-edit-outline"
              @click="openDetail(scope.row)">进入</el-button>
          </template>
        </el-table-column>
      </el-table>

      <pagination v-show="total > 0" :total="total" :page.sync="query.pageNum"
        :limit.sync="query.pageSize" @pagination="getList" />
    </template>

    <!-- ==================== 单文件夹匹配工作台 ==================== -->
    <template v-else>
      <div class="detail-head">
        <el-button class="btn-back" size="small" type="warning" icon="el-icon-back"
          @click="backToList">返回</el-button>
        <span class="detail-title">{{ current.folderName }}</span>
        <span class="detail-sub">{{ current.currentPath }}</span>
        <span class="detail-stat">
          旧 {{ summary.oldCount || 0 }}（已配 {{ summary.matchedOldCount || 0 }}）
          · 新 {{ summary.newCount || 0 }}（已处理 {{ summary.handledNewCount || 0 }}）
        </span>
      </div>

      <el-row :gutter="12" v-loading="detailLoading">
        <!-- 左：旧文件 doc / docx -->
        <el-col :span="12">
          <div class="col-head">旧文件（.doc / .docx）</div>
          <el-table :data="oldFiles" size="small" border height="420" stripe>
            <el-table-column width="50" align="center" class-name="pick-col">
              <template slot-scope="s">
                <el-radio v-model="pickedOld" :label="s.row.fileId" :disabled="s.row.handled === '1'"
                  @click.native.prevent="togglePick('old', s.row)">
                  <span class="pick-dot"></span>
                </el-radio>
              </template>
            </el-table-column>
            <el-table-column label="文件名" prop="fileName" min-width="200" show-overflow-tooltip />
            <el-table-column label="状态" width="100" align="center">
              <template slot-scope="s">
                <el-tag v-if="s.row.matchType === '2'" size="mini" type="warning" effect="plain">已标商务</el-tag>
                <el-tag v-else-if="s.row.matchType === '1'" size="mini" type="success" effect="plain">已配对</el-tag>
                <el-tag v-else size="mini" type="info" effect="plain">待配对</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="70" align="center">
              <template slot-scope="s">
                <el-button v-if="s.row.matchId" v-hasPermi="['system:file:match:edit']"
                  size="mini" type="text" class="danger-text" @click="doUnmatch(s.row)">解除</el-button>
                <span v-else class="muted">--</span>
              </template>
            </el-table-column>
          </el-table>
          <div v-if="!detailLoading && !oldFiles.length" class="empty-tip">没有 doc/docx 文件</div>
        </el-col>

        <!-- 右：新文件 xls / xlsx -->
        <el-col :span="12">
          <div class="col-head">新文件（.xls / .xlsx）</div>
          <el-table :data="newFiles" size="small" border height="420" stripe>
            <el-table-column width="50" align="center" class-name="pick-col">
              <template slot-scope="s">
                <el-radio v-model="pickedNew" :label="s.row.fileId" :disabled="s.row.handled === '1'"
                  @click.native.prevent="togglePick('new', s.row)">
                  <span class="pick-dot"></span>
                </el-radio>
              </template>
            </el-table-column>
            <el-table-column label="文件名" prop="fileName" min-width="200" show-overflow-tooltip />
            <el-table-column label="状态" width="100" align="center">
              <template slot-scope="s">
                <el-tag v-if="s.row.matchType === '3'" size="mini" type="primary" effect="plain">已标新</el-tag>
                <el-tag v-else-if="s.row.matchType === '2'" size="mini" type="warning" effect="plain">已标商务</el-tag>
                <el-tag v-else-if="s.row.matchType === '1'" size="mini" type="success" effect="plain">已配对</el-tag>
                <el-tag v-else size="mini" type="info" effect="plain">未处理</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="70" align="center">
              <template slot-scope="s">
                <el-button v-if="s.row.matchId" v-hasPermi="['system:file:match:edit']"
                  size="mini" type="text" class="danger-text" @click="doUnmatch(s.row)">解除</el-button>
                <span v-else class="muted">--</span>
              </template>
            </el-table-column>
          </el-table>
          <div v-if="!detailLoading && !newFiles.length" class="empty-tip">没有 xls/xlsx 文件</div>
        </el-col>
      </el-row>

      <div class="action-bar">
        <el-button v-hasPermi="['system:file:match:edit']" type="primary" icon="el-icon-link"
          :disabled="!canMatch" :loading="acting" @click="doMatch">匹配</el-button>
        <el-button v-hasPermi="['system:file:match:edit']" type="warning" icon="el-icon-document-add"
          :disabled="!canBusiness" :loading="acting" @click="doBusiness">商务</el-button>
        <el-button v-hasPermi="['system:file:match:edit']" type="success" icon="el-icon-plus"
          :disabled="!canMarkNew" :loading="acting" @click="doMarkNew">标新文件</el-button>
      </div>
    </template>
  </div>
</template>

<script>
import {
  listMatchFolders, listFolderFiles, folderSummary,
  matchFiles, markBusiness, markNewFile, unmatch
} from '@/api/fileversion/filematch'

export default {
  name: 'FileMatch',
  data() {
    return {
      view: 'list',
      loading: false,
      folders: [],
      total: 0,
      query: {
        pageNum: 1,
        pageSize: 20,
        onlyUnfinished: true,
        onlyOld: false,
        keyword: null
      },

      current: {},
      detailLoading: false,
      files: [],
      summary: {},
      pickedOld: null,
      pickedNew: null,
      acting: false
    }
  },
  computed: {
    oldFiles() {
      return this.files.filter(f => f.fileRole === 'old')
    },
    newFiles() {
      return this.files.filter(f => f.fileRole === 'new')
    },
    /** 1 对 1：只允许选一旧一新 */
    canMatch() {
      return !!this.pickedOld && !!this.pickedNew
    },
    /** 商务：只选了单个文件（左或右均可） */
    canBusiness() {
      return (!!this.pickedOld || !!this.pickedNew) && !(this.pickedOld && this.pickedNew)
    },
    /** 标新：只选了一个新文件（该新文件没有旧版需求表） */
    canMarkNew() {
      return !this.pickedOld && !!this.pickedNew
    }
  },
  created() {
    this.getList()
  },
  methods: {
    getList() {
      this.loading = true
      const p = Object.assign({}, this.query)
      listMatchFolders(p).then(res => {
        this.folders = res.rows || []
        this.total = res.total || 0
        this.loading = false
      }).catch(() => {
        this.loading = false
      })
    },
    handleQuery() {
      this.query.pageNum = 1
      this.getList()
    },
    resetQuery() {
      this.query = {
        pageNum: 1, pageSize: 20, onlyUnfinished: true, onlyOld: false, keyword: null
      }
      this.getList()
    },

    /* ---------- 进入文件夹 ---------- */
    openDetail(row) {
      this.current = row
      this.files = []
      this.summary = {}
      this.pickedOld = null
      this.pickedNew = null
      this.view = 'detail'
      this.loadDetail()
    },
    loadDetail() {
      this.detailLoading = true
      const id = this.current.folderId
      Promise.all([listFolderFiles(id), folderSummary(id)]).then(([fr, sr]) => {
        this.files = fr.data || []
        this.summary = sr.data || {}
        this.detailLoading = false
      }).catch(() => {
        this.detailLoading = false
      })
    },
    backToList() {
      this.view = 'list'
      this.getList()
    },

    /**
     * 选择/取消单行。
     * el-radio 原生不允许取消已选项，所以拦掉默认行为自己控制：
     * 点已选中的行置空，点未选中的行选中。
     */
    togglePick(side, row) {
      if (row.handled === '1') return
      const key = side === 'old' ? 'pickedOld' : 'pickedNew'
      this[key] = this[key] === row.fileId ? null : row.fileId
    },

    /* ---------- 匹配 / 商务 / 标新 / 解除 ---------- */
    doMatch() {
      if (!this.canMatch) return
      this.acting = true
      matchFiles(this.pickedOld, this.pickedNew).then(res => {
        this.acting = false
        this.$modal.msgSuccess(res.msg || '已匹配')
        this.pickedOld = null
        this.pickedNew = null
        this.loadDetail()
      }).catch(() => {
        this.acting = false
      })
    },
    doBusiness() {
      if (!this.canBusiness) return
      // 单侧选中：左边是旧文件，右边是新文件
      const fileId = this.pickedOld || this.pickedNew
      this.acting = true
      markBusiness(fileId).then(res => {
        this.acting = false
        this.$modal.msgSuccess(res.msg || '已标记')
        this.pickedOld = null
        this.pickedNew = null
        this.loadDetail()
      }).catch(() => {
        this.acting = false
      })
    },
    doMarkNew() {
      if (!this.canMarkNew) return
      this.acting = true
      markNewFile(this.pickedNew).then(res => {
        this.acting = false
        this.$modal.msgSuccess(res.msg || '已标新')
        this.pickedNew = null
        this.loadDetail()
      }).catch(() => {
        this.acting = false
      })
    },
    doUnmatch(row) {
      this.$modal.confirm('解除这条匹配？').then(() => {
        return unmatch(row.matchId)
      }).then(() => {
        this.$modal.msgSuccess('已解除')
        this.loadDetail()
      }).catch(() => {})
    }
  }
}
</script>

<style scoped>
.file-match-page .match-search {
  margin-bottom: 4px;
}
.file-match-page .muted {
  color: #c0c4cc;
  font-size: 12px;
}
.file-match-page .empty-tip {
  padding: 12px 0;
  color: #909399;
  font-size: 13px;
}
.file-match-page .detail-head {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 10px;
}
.file-match-page .btn-back {
  min-width: 120px;
}
.file-match-page .detail-title {
  font-size: 15px;
  font-weight: 600;
}
.file-match-page .detail-sub {
  color: #909399;
  font-size: 12px;
}
.file-match-page .detail-stat {
  margin-left: auto;
  color: #606266;
  font-size: 12px;
}
.file-match-page .col-head {
  font-size: 13px;
  color: #606266;
  margin-bottom: 6px;
}
/*
 * 选择列只留圆形复选框。
 * el-radio 的 label 值是文件 ID，没有可显示内容时 Element 会把该值当文本渲染出来，
 * 所以 slot 里放一个空占位，并隐藏 label 文本区。
 */
.file-match-page >>> .pick-col .cell {
  padding: 0;
}
.file-match-page >>> .pick-col .el-radio {
  margin-right: 0;
}
.file-match-page >>> .pick-col .el-radio__label {
  display: none;
}
.file-match-page .pick-dot {
  display: inline-block;
  width: 0;
  height: 0;
}
.file-match-page .action-bar {
  margin-top: 12px;
  display: flex;
  align-items: center;
  gap: 10px;
}
.file-match-page .danger-text {
  color: #f56c6c;
}
</style>
