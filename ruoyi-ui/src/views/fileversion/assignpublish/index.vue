<template>
  <div class="app-container assign-publish">
    <el-form size="small" label-width="110px">
      <el-form-item label="需求名称">
        <span class="req-name">{{ fileName || '--' }}</span>
      </el-form-item>

      <el-form-item label="派发去向">
        <el-checkbox-group v-model="groupCodes">
          <el-checkbox label="data">数据组</el-checkbox>
          <el-checkbox label="system">系统组</el-checkbox>
          <el-checkbox label="industrial">工业化组</el-checkbox>
        </el-checkbox-group>
        <div class="tip-text">可多选；同一个组、同一个版本不可重复派发。</div>
      </el-form-item>

      <!-- 勾选系统组时展开：开发需求列表（派发任务时汇总生成任务书） -->
      <template v-if="assignToSystem">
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
          <el-checkbox-group v-model="selectedComboIds">
            <div v-for="c in dispatchableCombos" :key="c.comboId" class="combo-row">
              <el-checkbox :label="c.comboId">
                {{ c.comboLabel || c.comboKey }}
                <span class="combo-meta">（{{ c.elemCount }} 张）</span>
              </el-checkbox>
            </div>
          </el-checkbox-group>
          <div v-if="!dispatchableCombos.length" class="tip-text">
            该需求所属组合均已派发或成员不可用，工业化组暂无可派组合
          </div>
          <div v-else class="tip-text">
            该需求属于 {{ dispatchableCombos.length }} 个组合，勾选后随本次派发一并下发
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
import { getComboByFile, assignComboBatch } from '@/api/fileversion/combo'

export default {
  name: 'AssignPublish',
  data() {
    return {
      fileId: null,
      fileName: '',
      submitting: false,
      // 默认派给三个组，与常规流程一致；审核可按实际情况取消勾选
      groupCodes: ['data', 'system', 'industrial'],
      remark: '',
      requirementList: [''],
      comboList: [],
      selectedComboIds: []
    }
  },
  computed: {
    assignToSystem() {
      return (this.groupCodes || []).indexOf('system') >= 0
    },
    /** 本表所属、可派的组合（未派发且成员可用） */
    dispatchableCombos() {
      return (this.comboList || []).filter(c => c && c.status === '0')
    },
    showComboPicker() {
      return (this.groupCodes || []).indexOf('industrial') >= 0
        && (this.comboList || []).length > 0
    }
  },
  watch: {
    /** 取消工业化组时清掉已选组合，避免下次勾回来继续沿用 */
    showComboPicker(val) {
      if (!val) {
        this.selectedComboIds = []
      }
    }
  },
  created() {
    this.fileId = this.$route.query.fileId || null
    this.fileName = this.$route.query.fileName || ''
    if (this.fileId) {
      this.loadCombos()
    }
  },
  methods: {
    loadCombos() {
      getComboByFile(this.fileId).then(res => {
        this.comboList = Array.isArray(res && res.data) ? res.data : []
      }).catch(() => {
        // 加载失败不能当作「无组合」：否则会静默变成单表派发
        this.comboList = []
        this.$message.error('组合信息加载失败，请稍后重试')
      })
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
    submit() {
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
      // 勾了工业化组且有可派组合时，必须选组合：工业线由组合承载
      const comboIds = this.showComboPicker ? (this.selectedComboIds || []) : []
      if (this.showComboPicker && this.dispatchableCombos.length && !comboIds.length) {
        this.$message.warning('请选择要派发的组合')
        return
      }

      this.submitting = true
      const tasks = []
      if (comboIds.length) {
        tasks.push(assignComboBatch(comboIds, this.remark))
      }
      tasks.push(assignReqGroup(this.fileId, this.groupCodes, this.remark, requirements))

      Promise.all(tasks).then(() => {
        this.$modal.msgSuccess('派发成功')
        this.goBack()
      }).catch(() => {}).finally(() => {
        this.submitting = false
      })
    },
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

.assign-publish .combo-row {
  line-height: 2;
}

.assign-publish .combo-meta {
  color: #909399;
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
</style>
