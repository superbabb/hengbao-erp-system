<template>
  <div class="app-container assign-publish">
    <el-form size="small" label-width="110px">
      <el-form-item label="需求名称">
        <span class="req-name">{{ fileName || '--' }}</span>
      </el-form-item>

      <!-- 组合派发：一次覆盖成员表的所有组，逐表跳过已派过的 -->
      <template v-if="isComboMode">
        <el-form-item label="组合成员">
          <div class="combo-member-box">
            <div v-for="(m, idx) in comboMembers" :key="m.fileId" class="combo-member-line">
              {{ idx + 1 }}. {{ m.fileName || m.fileId }}
            </div>
          </div>
        </el-form-item>
      </template>

      <el-form-item label="派发去向">
        <el-checkbox-group v-model="groupCodes">
          <el-checkbox label="data">数据组</el-checkbox>
          <el-checkbox label="system">系统组</el-checkbox>
          <el-checkbox label="industrial">工业化组</el-checkbox>
        </el-checkbox-group>
        <div class="tip-text">可多选；同一个组、同一个版本不可重复派发。</div>
      </el-form-item>

      <!-- 勾选系统组时展开：开发需求列表（派发任务时汇总生成任务书） -->
      <template v-if="assignToSystem && !isComboMode">
        <el-divider content-position="left">开发需求列表</el-divider>
        <el-form-item label="需求列表" required>
          <div class="soft-req-list">
            <div v-for="(item, idx) in requirementList" :key="idx" class="soft-req-row">
              <span class="soft-req-no">{{ idx + 1 }}</span>
              <el-input v-model="requirementList[idx]" type="textarea" :rows="1"
                autosize placeholder="请输入需求描述" />
              <el-button type="text" size="mini" icon="el-icon-delete"
                :disabled="requirementList.length <= 1"
                @click="removeRequirement(idx)" />
            </div>
            <el-button type="text" size="mini" icon="el-icon-plus"
              @click="addRequirement">增加一条</el-button>
          </div>
        </el-form-item>
      </template>

      <!-- 勾了工业化组且本表在组合中：派的是组合，不是这张表 -->
      <template v-if="showComboPicker">
        <el-divider content-position="left">工业化组按组合派发</el-divider>
        <el-form-item label="选择组合">
          <div class="combo-picker">
            <div class="combo-search">
              <el-input v-model="comboKeyword" size="small" clearable
                placeholder="组合名称 / 成员文件名 / 工业化编号" style="width: 300px" />
              <el-button icon="el-icon-check" size="mini" :disabled="!selectableCount"
                @click="selectAllFiltered">全选当前结果</el-button>
              <el-button icon="el-icon-refresh" size="mini"
                @click="clearComboSelection">清空选择</el-button>
              <span class="selected-tip">已选 {{ selectedCombos.length }} 个组合</span>
            </div>

            <el-table ref="comboTable" :data="filteredCombos" size="small" border
              max-height="320" @selection-change="onComboSelectionChange">
              <el-table-column type="selection" width="45" :selectable="isComboSelectable" />
              <el-table-column label="组合名称" prop="comboLabel" min-width="260"
                show-overflow-tooltip sortable />
              <el-table-column label="成员数" prop="elemCount" width="80" align="center" sortable />
              <el-table-column label="工业化编号" prop="industrialCode" width="130"
                show-overflow-tooltip sortable>
                <template slot-scope="scope">{{ scope.row.industrialCode || '--' }}</template>
              </el-table-column>
              <el-table-column label="状态" prop="status" width="110" align="center" sortable
                :sort-method="comboStatusSort">
                <template slot-scope="scope">
                  <el-tag v-if="scope.row.status === '0'" type="success" size="mini">未派发</el-tag>
                  <el-tag v-else-if="scope.row.status === '1'" size="mini">已派发</el-tag>
                  <el-tag v-else type="info" size="mini">已完成</el-tag>
                </template>
              </el-table-column>
            </el-table>

            <div v-if="!filteredCombos.length" class="tip-text">
              {{ comboKeyword ? '没有匹配的组合' : '该需求暂无关联组合' }}
            </div>
            <div v-else-if="!selectableCount" class="tip-text">
              当前的组合均已派发或已完成，无可派组合
            </div>
            <div v-else class="tip-text">
              共 {{ filteredCombos.length }} 个组合，其中 {{ selectableCount }} 个可派；勾选后随本次派发一并下发
            </div>
          </div>
        </el-form-item>
      </template>

      <el-form-item label="派发说明">
        <el-input v-model="remark" type="textarea" :rows="2" maxlength="1000" placeholder="可选" />
      </el-form-item>
    </el-form>

    <div class="publish-footer">
      <el-button type="primary" size="small" :loading="submitting" @click="submit">确定派发</el-button>
      <el-button size="small" @click="goBack">返回</el-button>
    </div>
  </div>
</template>

<script>
import { assignReqGroup } from '@/api/fileversion/reqcenter'
import { getComboByFile, getComboDetail, assignComboBatch, assignComboWithGroups } from '@/api/fileversion/combo'

export default {
  name: 'AssignPublish',
  data() {
    return {
      fileId: null,
      fileName: '',
      // 组合派发模式：从待派发页勾组合行进来，comboId 非空
      comboId: null,
      comboMembers: [],
      submitting: false,
      // 默认派给三个组，与常规流程一致；审核可按实际情况取消勾选
      groupCodes: ['data', 'system', 'industrial'],
      remark: '',
      requirementList: [''],
      comboList: [],
      // 组合表格：检索关键字与已勾选行
      comboKeyword: '',
      selectedCombos: []
    }
  },
  computed: {
    assignToSystem() {
      return (this.groupCodes || []).indexOf('system') >= 0
    },
    /** 按关键字过滤（组合名称 / 工业化编号），数据本就不大，前端过滤即可 */
    filteredCombos() {
      const kw = (this.comboKeyword || '').trim().toLowerCase()
      const rows = this.comboList || []
      if (!kw) {
        return rows
      }
      return rows.filter(c => [c.comboLabel, c.comboKey, c.industrialCode]
        .some(v => String(v || '').toLowerCase().indexOf(kw) >= 0))
    },
    /** 当前筛选结果里可派的组合数 */
    selectableCount() {
      return (this.filteredCombos || []).filter(c => c.status === '0').length
    },
    showComboPicker() {
      // 组合派发模式已经是「按组合」，不再让人再选一遍组合
      if (this.isComboMode) {
        return false
      }
      return (this.groupCodes || []).indexOf('industrial') >= 0
        && (this.comboList || []).length > 0
    },
    /** 组合派发模式 */
    isComboMode() {
      return !!this.comboId
    }
  },
  watch: {
    /** 取消工业化组时清掉已选组合，避免下次勾回来继续沿用 */
    showComboPicker(val) {
      if (!val) {
        this.clearComboSelection()
      }
    }
  },
  created() {
    this.fileId = this.$route.query.fileId || null
    this.fileName = this.$route.query.fileName || ''
    this.comboId = this.$route.query.comboId || null
    if (this.comboId) {
      this.loadComboDetail()
      return
    }
    if (this.fileId) {
      this.loadCombos()
    }
  },
  methods: {
    /** 组合派发模式：拉全量成员，供页面展示与关系确认 */
    loadComboDetail() {
      getComboDetail(this.comboId).then(res => {
        const d = (res && res.data) || {}
        this.comboMembers = d.items || []
        if (!this.fileName) {
          this.fileName = d.comboLabel || ''
        }
      }).catch(() => {
        this.$message.error('组合信息加载失败，请稍后重试')
      })
    },
    loadCombos() {
      getComboByFile(this.fileId).then(res => {
        this.comboList = Array.isArray(res && res.data) ? res.data : []
      }).catch(() => {
        // 加载失败不能当作「无组合」：否则会静默变成单表派发
        this.comboList = []
        this.$message.error('组合信息加载失败，请稍后重试')
      })
    },
    /** 状态排序码：0=未派发，1=已派发，其余显示为已完成；空值排末尾 */
    comboStatusSortCode(status) {
      if (status === null || status === undefined || status === '') {
        return null
      }
      if (status === '0' || status === '1') {
        return Number(status)
      }
      return 2
    },
    /** 状态列排序：按展示码值 */
    comboStatusSort(a, b) {
      const va = this.comboStatusSortCode(a && a.status)
      const vb = this.comboStatusSortCode(b && b.status)
      if (va === null && vb === null) {
        return 0
      }
      if (va === null) {
        return 1
      }
      if (vb === null) {
        return -1
      }
      return va - vb
    },
    addRequirement() {
      this.requirementList.push('')
    },
    removeRequirement(idx) {
      if (this.requirementList.length <= 1) {
        return
      }
      this.requirementList.splice(idx, 1)
    },
    /** 只允许勾未派发的组合；已派发 / 已完成的不可选 */
    isComboSelectable(row) {
      return !!row && row.status === '0'
    },
    onComboSelectionChange(rows) {
      this.selectedCombos = rows || []
    },
    /** 只勾当前筛选结果里可派的，不可派的不进选择 */
    selectAllFiltered() {
      const table = this.$refs.comboTable
      if (!table) {
        return
      }
      table.clearSelection()
      this.filteredCombos.filter(c => c.status === '0')
        .forEach(c => table.toggleRowSelection(c, true))
    },
    clearComboSelection() {
      const table = this.$refs.comboTable
      if (table) {
        table.clearSelection()
      }
      this.selectedCombos = []
    },
    submit() {
      if (this.isComboMode) {
        return this.submitCombo()
      }
      if (!this.fileId) {
        this.$message.warning('缺少需求信息，请从审核中心进入')
        return
      }
      if (!this.groupCodes || !this.groupCodes.length) {
        this.$message.warning('请至少选择一个派发去向')
        return
      }
      let requirements = []
      if (this.assignToSystem) {
        const reqs = (this.requirementList || []).filter(s => s && s.trim())
        if (!reqs.length) {
          this.$message.warning('请至少填写一条开发需求')
          return
        }
        requirements = reqs.map(s => s.trim())
      }
      // 勾了工业化组且本表在组合中：工业化线只能走组合。
      // 只在「工业化组是唯一去向」时拦住提交：同时选了系统组 / 数据组时，
      // 后端剔除工业化组后仍有可派组，不该连其他组的派发一起挡掉。
      const comboIds = this.showComboPicker ? this.selectedCombos.map(r => r.comboId) : []
      const onlyIndustrial = (this.groupCodes || []).every(g => g === 'industrial')
      if (this.showComboPicker && onlyIndustrial) {
        // 无组合可选：否则会被后端剔除后静默成功，表推到 50 却零派发记录
        if (!this.selectableCount) {
          this.$message.warning('该需求的组合均已派发，工业化组暂无可派组合')
          return
        }
        if (!comboIds.length) {
          this.$message.warning('请选择要派发的组合')
          return
        }
      } else if (this.showComboPicker && !comboIds.length) {
        // 还有其他组要派：不拦提交，但要告诉用户工业化组本次不进
        this.$message.warning('未选择组合，本次不派工业化组')
      }

      this.submitting = true
      const tasks = []
      if (comboIds.length) {
        tasks.push(assignComboBatch(comboIds, this.remark))
      }
      // 组合未选就提交时，工业化组会被后端剔除，其他组照常派
      tasks.push(assignReqGroup(this.fileId, this.groupCodes, this.remark, requirements))

      Promise.all(tasks).then(() => {
        this.$modal.msgSuccess('派发成功')
        this.goBackToAssign()
      }).catch(() => {}).finally(() => {
        this.submitting = false
      })
    },
    /**
     * 组合派发：一次提交多个组。
     * 工业化组派组合本身；系统组 / 数据组按成员表逐张派，已派过的由后端静默跳过。
     */
    submitCombo() {
      if (!this.groupCodes || !this.groupCodes.length) {
        this.$message.warning('请至少选择一个派发去向')
        return
      }
      this.submitting = true
      assignComboWithGroups(this.comboId, this.groupCodes, this.remark).then(res => {
        const msg = (res && res.msg) || '派发成功'
        this.$modal.msgSuccess(msg)
        this.goBackToAssign()
      }).catch(() => {}).finally(() => {
        this.submitting = false
      })
    },
    /**
     * 派发成功后回到审核中心的待派发页签。
     * <p>
     * 不用 $router.back()：浏览器历史里的上一页未必是待派发——
     * 审核可能从其他页签过来、或刷新过本页，回退会落到待审核等处。
     */
    goBackToAssign() {
      this.$router.push({ path: '/auditcenter', query: { tab: 'toAssign' } })
    },
    /** 页脚「返回」：尊重浏览历史，与提交后的固定回跳区分 */
    goBack() {
      this.$router.back()
    }
  }
}
</script>

<style scoped>
.assign-publish .req-name {
  font-weight: 600;
}

.assign-publish .tip-text {
  color: #909399;
  font-size: 12px;
  line-height: 1.6;
}

.assign-publish .combo-picker {
  width: 100%;
}

.assign-publish .combo-search {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
  flex-wrap: wrap;
}

.assign-publish .selected-tip {
  color: #606266;
  font-size: 12px;
}

.assign-publish .soft-req-list {
  width: 100%;
}

.assign-publish .soft-req-row {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  margin-bottom: 6px;
}

.assign-publish .soft-req-no {
  width: 20px;
  color: #909399;
  font-size: 12px;
  line-height: 32px;
}

.assign-publish .publish-footer {
  margin-top: 16px;
  padding-left: 110px;
  display: flex;
  gap: 12px;
}

/* 组合派发：成员清单，确认本次覆盖哪几张表 */
.assign-publish .combo-member-box {
  max-height: 160px;
  overflow-y: auto;
  padding: 6px 10px;
  background: var(--table-expanded-bg, #eef2f8);
  border-radius: 4px;
}

.assign-publish .combo-member-line {
  font-size: 13px;
  line-height: 22px;
  color: #172B4D;
  word-break: break-all;
}
</style>
