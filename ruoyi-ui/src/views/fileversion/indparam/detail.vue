<template>
  <div class="app-container indparam-detail-page">
    <el-page-header class="detail-header" @back="goBack">
      <div slot="content" class="header-content">
        <span class="header-title">工业化单详情</span>
        <el-tag v-if="param.industrialCode" size="mini" effect="plain">
          {{ param.industrialCode }}
        </el-tag>
      </div>
    </el-page-header>

    <div v-loading="loading" class="detail-body">
      <el-empty v-if="!loading && notFound" description="工业化单不存在或已被删除" />

      <template v-else>
        <!-- 基本信息：五要素只读 -->
        <div class="card">
          <div class="card-head">
            <h3>基本信息</h3>
          </div>
          <el-descriptions :column="3" size="small" border>
            <el-descriptions-item label="工业化编号">
              {{ param.industrialCode || '--' }}
            </el-descriptions-item>
            <el-descriptions-item label="芯片型号">
              {{ param.chipModel || '--' }}
            </el-descriptions-item>
            <el-descriptions-item label="数据类型">
              <el-tag v-if="param.dataType" size="mini" effect="plain">{{ param.dataType }}</el-tag>
              <span v-else class="none-text">--</span>
            </el-descriptions-item>
            <el-descriptions-item label="项目需求表名称" :span="2">
              {{ param.reqFileName || '--' }}
            </el-descriptions-item>
            <el-descriptions-item label="版本">
              {{ param.versionName || '--' }}
            </el-descriptions-item>
            <el-descriptions-item label="生产规范名称" :span="3">
              {{ param.specName || '--' }}
            </el-descriptions-item>
            <el-descriptions-item label="创建人">{{ param.createBy || '--' }}</el-descriptions-item>
            <el-descriptions-item label="创建时间">
              {{ parseTime(param.createTime, '{y}-{m}-{d} {h}:{i}') || '--' }}
            </el-descriptions-item>
            <el-descriptions-item label="更新时间">
              {{ parseTime(param.updateTime, '{y}-{m}-{d} {h}:{i}') || '--' }}
            </el-descriptions-item>
          </el-descriptions>
        </div>

        <!-- 工序：该单下全部任务已派出的工序 -->
        <div class="card">
          <div class="card-head">
            <h3>工序</h3>
            <span class="count">{{ processes.length }} 道</span>
          </div>
          <el-table :data="processes" size="small" border
            :default-sort="{ prop: 'seqNo', order: 'ascending' }">
            <el-table-column label="工序名称" prop="seqNo" width="200" sortable>
              <template slot-scope="s">
                {{ (s.row.seqNo ? s.row.seqNo + '. ' : '') + (s.row.processName || s.row.processCode || '--') }}
              </template>
            </el-table-column>
            <el-table-column label="状态" prop="status" width="100" align="center">
              <template slot-scope="s">
                <el-tag size="mini" :type="processStatusType(s.row.status, s.row)">
                  {{ processStatusLabel(s.row.status, s.row) }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="承接人" prop="devUserName" width="150" align="center">
              <template slot-scope="s">{{ devLabel(s.row.devUserName, s.row.devUserNickName) }}</template>
            </el-table-column>
            <el-table-column label="完成时间" prop="devFinishTime" width="150" align="center">
              <template slot-scope="s">{{ parseTime(s.row.devFinishTime, '{y}-{m}-{d} {h}:{i}') || '--' }}</template>
            </el-table-column>
            <el-table-column label="包名" min-width="150" show-overflow-tooltip>
              <template slot-scope="s">{{ s.row.packageName || '--' }}</template>
            </el-table-column>
            <el-table-column label="备注" prop="devRemark" min-width="260" show-overflow-tooltip>
              <template slot-scope="s">
                <span v-if="s.row.devRemark">{{ s.row.devRemark }}</span>
                <span v-else class="none-text">--</span>
              </template>
            </el-table-column>
            <el-table-column label="资源" width="100" align="center">
              <template slot-scope="s">
                <el-button v-if="hasResource(s.row)" size="mini" type="text"
                  @click="openSvn(s.row)">看资源</el-button>
                <span v-else class="none-text">--</span>
              </template>
            </el-table-column>
            <el-table-column label="附件" width="180">
              <template slot-scope="s">
                <el-link v-if="s.row.attachPath || s.row.attachName" type="primary" :underline="false"
                  @click="downloadAttach(s.row)">{{ s.row.attachName || '下载附件' }}</el-link>
                <span v-else class="none-text">--</span>
              </template>
            </el-table-column>
          </el-table>
          <div v-if="!processes.length" class="empty-tip">该单还没有派出工序</div>
        </div>

        <!-- 检查表附件：按单挂载，平铺所有 SVN 附件 -->
        <div class="card">
          <div class="card-head">
            <h3>检查表附件</h3>
            <span class="count">{{ checklistFiles.length }} 个</span>
          </div>
          <el-table :data="checklistFiles" size="small" border>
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
            <el-table-column label="操作" width="100" align="center" fixed="right">
              <template slot-scope="s">
                <el-button size="mini" type="text" @click="openChecklistFile(s.row)">看文件</el-button>
              </template>
            </el-table-column>
          </el-table>
          <div v-if="!checklistFiles.length" class="empty-tip">当前没有检查表附件</div>
        </div>

        <!-- 可编辑：仅备注 -->
        <div class="card">
          <div class="card-head">
            <h3>备注</h3>
            <el-button type="primary" size="small" :loading="saving"
              @click="save">保存</el-button>
          </div>
          <el-input v-model="remark" type="textarea" :autosize="{ minRows: 6, maxRows: 16 }"
            maxlength="500" show-word-limit placeholder="可选" />
        </div>
      </template>
    </div>

    <!-- SVN 资源抽屉 -->
    <svn-resource-drawer :visible.sync="svnVisible" :remark="svnRemark"
      :package-name="svnPackageName" :remark-name="svnRemarkName" />

    <!-- 检查表文件抽屉 -->
    <svn-resource-drawer :visible.sync="clVisible" :urls="clUrls"
      :remark-name="clTitle" />
  </div>
</template>

<script>
import { getIndParamDetail, updateIndParam } from '@/api/fileversion/indparam'
import { downloadProcessAttachBlob } from '@/api/fileversion/mytask'
import { devLabel } from '@/utils/fileversion/format'
import { processStatusLabel, processStatusType } from '@/utils/fileversion/dict'
import SvnResourceDrawer from '../components/SvnResourceDrawer'

/** 从备注文本里取第一个可访问的 http 地址 */
function pickResourceUrl(text) {
  if (!text) {
    return ''
  }
  const m = String(text).match(/https?:\/\/[^\s，,；;、]+/)
  return m ? m[0] : ''
}

/**
 * 工业化单详情页：五要素只读、仅备注可改；
 * 展示该单已派的工序与挂载的检查表附件。
 */
export default {
  name: 'IndParamDetail',
  components: { SvnResourceDrawer },
  data() {
    return {
      loading: false,
      notFound: false,
      saving: false,
      param: {},
      processes: [],
      checklistFiles: [],
      remark: '',

      svnVisible: false,
      svnRemark: '',
      svnPackageName: '',
      svnRemarkName: '',
      clVisible: false,
      clUrls: [],
      clTitle: ''
    }
  },
  created() {
    this.load()
  },
  methods: {
    processStatusLabel,
    processStatusType,
    devLabel,
    load() {
      const paramId = this.$route.query.paramId
      if (!paramId) {
        this.notFound = true
        return
      }
      this.loading = true
      this.notFound = false
      getIndParamDetail(paramId).then(res => {
        const d = (res && res.data) || null
        if (!d || !d.param) {
          this.notFound = true
          return
        }
        this.param = d.param
        this.processes = d.processes || []
        this.checklistFiles = d.checklistFiles || []
        this.remark = d.param.remark || ''
      }).catch(() => {
        this.notFound = true
      }).finally(() => {
        this.loading = false
      })
    },
    save() {
      this.saving = true
      updateIndParam({ paramId: this.param.paramId, remark: this.remark }).then(() => {
        this.$modal.msgSuccess('已保存')
      }).finally(() => {
        this.saving = false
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
    /** 备注或包名里有地址时给资源入口 */
    hasResource(row) {
      return !!(row && (pickResourceUrl(row.devRemark) || pickResourceUrl(row.packageName)))
    },
    openSvn(row) {
      this.svnRemark = row.devRemark || ''
      this.svnPackageName = row.packageName || ''
      this.svnRemarkName = row.processName || row.processCode || ''
      this.svnVisible = true
    },
    downloadAttach(row) {
      if (!row || !row.processId) {
        return
      }
      downloadProcessAttachBlob(row.processId).then(blob => {
        this.saveBlob(blob instanceof Blob ? blob : new Blob([blob]),
          row.attachName || 'attachment')
      }).catch(() => {
        this.$modal.msgError('附件下载失败')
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
    },
    /** 打开单个检查表附件，抽屉只放这一条 */
    openChecklistFile(row) {
      if (!row || !row.svnUrl) {
        return
      }
      this.clUrls = [{ url: row.svnUrl, name: row.fileName }]
      this.clTitle = row.fileName || ''
      this.clVisible = true
    },
    goBack() {
      if (window.history.length > 1) {
        this.$router.back()
      } else {
        this.$router.push({ path: '/fileversion/indparam' })
      }
    }
  }
}
</script>

<style scoped>
.indparam-detail-page .detail-header {
  margin-bottom: 16px;
}

.indparam-detail-page .header-content {
  display: flex;
  align-items: center;
  gap: 10px;
}

.indparam-detail-page .header-title {
  font-size: 16px;
  font-weight: 600;
  color: var(--text-primary, #172b4d);
}

.indparam-detail-page .card {
  background: var(--card-bg, #fff);
  border-radius: var(--radius, 10px);
  box-shadow: var(--shadow-sm, 0 1px 3px rgba(23, 43, 77, 0.06));
  padding: 16px 20px 20px;
  margin-bottom: 16px;
}

.indparam-detail-page .card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
}

.indparam-detail-page .card-head h3 {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
  color: var(--text-primary, #172b4d);
}

.indparam-detail-page .card-head .count {
  color: var(--text-secondary, #5e6c84);
  font-size: 12px;
}

.indparam-detail-page .none-text {
  color: var(--text-light, #8993a4);
}

.indparam-detail-page .empty-tip {
  padding: 14px 0;
  color: #909399;
  font-size: 13px;
}
</style>
