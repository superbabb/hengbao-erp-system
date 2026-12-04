<template>
  <div class="app-container req-replace">
    <!--
      替换归档件独立页面。
      与流程发起页同构：选文件 → 自动填文件名 → 模糊匹配已归档需求表 → 选中后替换。
      替换只新增版本，不删旧版本与旧文件，需求编号 / 文件 ID / 任务 / 派发全部继承。
    -->
    <el-alert type="info" :closable="false" show-icon style="margin-bottom: 16px"
      title="旧版本与旧文件记录保留。" />

    <el-form ref="replaceForm" :model="form" label-width="70px" size="small" class="replace-top">
      <el-row :gutter="16">
        <el-col :xs="24" :sm="12">
          <el-form-item label="文件" required>
            <el-upload ref="replaceUpload" action="#" :auto-upload="false" :limit="1"
              :file-list="fileList" :on-change="onFileChange"
              :on-remove="onFileRemove" :on-exceed="onFileExceed">
              <el-button size="mini" icon="el-icon-upload2">选择文件</el-button>
            </el-upload>
          </el-form-item>
        </el-col>
        <el-col :xs="24" :sm="12">
          <el-form-item label="文件名" required>
            <el-input v-model="form.fileName" placeholder="选择文件后自动填充，可修改"
              maxlength="200" @input="onFileNameInput" />
          </el-form-item>
        </el-col>
      </el-row>
    </el-form>

    <div class="form-section">
      <div class="form-section-title">
        命中的已归档需求表
        <span v-if="loading" class="section-loading">查询中…</span>
        <span v-else-if="candidates.length" class="section-count">{{ candidates.length }} 条</span>
      </div>

      <el-table v-if="candidates.length" ref="candTable" v-loading="loading" :data="candidates" size="small" border
        max-height="460" highlight-current-row @current-change="onPick">
        <el-table-column label="需求编号" prop="reqCode" width="160" align="center" sortable>
          <template slot-scope="scope">{{ scope.row.reqCode || '--' }}</template>
        </el-table-column>
        <el-table-column label="文件名" prop="originalName" min-width="280" show-overflow-tooltip sortable>
          <template slot-scope="scope">{{ scope.row.originalName || scope.row.fileName || '--' }}</template>
        </el-table-column>
        <el-table-column label="版本" prop="versionNumber" width="90" align="center" sortable :sort-method="sortByVersion">
          <template slot-scope="scope">
            <!-- 这里是系统版本序号（第几个版本），不是文件名里的版本号 -->
            {{ scope.row.versionNumber ? ('第 ' + scope.row.versionNumber + ' 版') : '--' }}
          </template>
        </el-table-column>
        <el-table-column label="项目" prop="projectName" min-width="140" show-overflow-tooltip sortable>
          <template slot-scope="scope">{{ scope.row.projectName || '--' }}</template>
        </el-table-column>
        <el-table-column label="存放路径" prop="currentPath" min-width="180" show-overflow-tooltip sortable>
          <template slot-scope="scope">{{ scope.row.currentPath || '--' }}</template>
        </el-table-column>
      </el-table>
      <div v-else-if="!loading" class="empty-tip">
        {{ form.fileName ? '没有匹配的已归档需求表' : '输入文件名以查找要替换的需求表' }}
      </div>

      <div v-if="picked" class="picked-tip">
        将替换：{{ picked.originalName || picked.fileName }}
        <span v-if="picked.reqCode" class="picked-code">{{ picked.reqCode }}</span>
      </div>
    </div>

    <div class="form-footer">
      <el-button type="primary" :loading="submitting" :disabled="!canSubmit" icon="el-icon-refresh"
        @click="handleSubmit">确认替换</el-button>
      <el-button @click="handleCancel">取消</el-button>
    </div>
  </div>
</template>

<script>
import { replaceCandidates, replaceArchivedFile } from '@/api/fileversion/file'

export default {
  name: 'ReqReplace',
  data() {
    return {
      submitting: false,
      // el-upload 非自动上传，选中后手动取 raw
      fileList: [],
      replaceFile: null,
      form: { fileName: '' },
      candidates: [],
      loading: false,
      picked: null,
      keywordTimer: null
    }
  },
  computed: {
    canSubmit() {
      return !!this.replaceFile && !!this.picked && !!this.picked.fileId
    }
  },
  created() {
    // 进页即列一批，便于直接浏览
    this.loadCandidates()
  },
  beforeDestroy() {
    if (this.keywordTimer) {
      clearTimeout(this.keywordTimer)
    }
  },
  methods: {
    /** 选文件：填文件名（可改），限制单个，立刻查一次 */
    onFileChange(file, fileList) {
      if (fileList.length > 1) {
        fileList.splice(0, fileList.length - 1)
      }
      this.fileList = fileList
      this.replaceFile = file.raw
      // 换了文件，上一次选中的目标行作废
      this.picked = null
      if (!this.form.fileName) {
        this.form.fileName = file.name
      }
      this.loadCandidates()
    },
    onFileRemove() {
      this.fileList = []
      this.replaceFile = null
      this.picked = null
      this.form.fileName = ''
      this.candidates = []
    },
    onFileExceed() {
      this.$message.warning('一次只能上传一个文件')
    },
    /** 文件名变化 → 防抖 500ms 再查 */
    onFileNameInput() {
      if (this.keywordTimer) {
        clearTimeout(this.keywordTimer)
      }
      this.keywordTimer = setTimeout(() => {
        this.loadCandidates()
      }, 500)
    },
    /** 拉候选；与已上传文件同名的行自动选中 */
    loadCandidates() {
      const kw = (this.form.fileName || '').trim()
      this.loading = true
      replaceCandidates(kw).then(res => {
        this.candidates = res.data || []
        this.autoPick(kw)
      }).catch(() => {
        this.candidates = []
      }).finally(() => {
        this.loading = false
      })
    },
    autoPick(kw) {
      if (!kw || this.picked) {
        return
      }
      const hit = this.candidates.find(
        r => (r.originalName || '') === kw || (r.fileName || '') === kw)
      if (hit) {
        this.picked = hit
        // 让表格高亮跟上程序选中的行
        this.$nextTick(() => {
          this.$refs.candTable && this.$refs.candTable.setCurrentRow(hit)
        })
      }
    },
    onPick(row) {
      this.picked = row
    },
    /** 版本按数字比较，空版本排末尾 */
    sortByVersion(a, b) {
      const va = a ? a.versionNumber : null
      const vb = b ? b.versionNumber : null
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
    handleSubmit() {
      if (!this.replaceFile) {
        this.$message.warning('请选择要替换的文件')
        return
      }
      if (!this.picked || !this.picked.fileId) {
        this.$message.warning('请选择要替换的需求表')
        return
      }
      this.$modal.confirm('替换后旧版本仍保留，任务与派发不受影响。确认替换？').then(() => {
        const formData = new FormData()
        formData.append('file', this.replaceFile)
        this.submitting = true
        return replaceArchivedFile(this.picked.fileId, formData)
      }).then(res => {
        this.$modal.msgSuccess((res && res.msg) || '已替换')
        // 回列表页；列表 created 会重新查询
        this.$router.push('/manage')
      }).catch(() => {}).finally(() => {
        this.submitting = false
      })
    },
    handleCancel() {
      this.$router.push('/manage')
    }
  }
}
</script>

<style scoped>
.req-replace .replace-top {
  max-width: 1100px;
  margin-bottom: 18px;
}
.req-replace .form-section {
  margin-bottom: 18px;
}
.req-replace .form-section-title {
  margin-bottom: 8px;
  font-size: 13px;
  font-weight: 600;
  color: #172B4D;
}
.req-replace .section-loading {
  margin-left: 8px;
  font-size: 12px;
  font-weight: 400;
  color: #909399;
}
.req-replace .section-count {
  margin-left: 8px;
  font-size: 12px;
  font-weight: 400;
  color: #5E6C84;
}
.req-replace .picked-tip {
  margin-top: 10px;
  font-size: 12px;
  color: #2563EB;
  word-break: break-all;
}
.req-replace .picked-code {
  margin-left: 8px;
  color: #5E6C84;
}
.req-replace .empty-tip {
  padding: 24px 0;
  text-align: center;
  font-size: 13px;
  color: #8993A4;
}
.req-replace .form-footer {
  padding-left: 70px;
}
</style>
