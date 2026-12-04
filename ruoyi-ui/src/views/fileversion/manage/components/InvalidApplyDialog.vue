<template>
  <el-dialog :title="title" :visible.sync="innerVisible" append-to-body :close-on-click-modal="false"
    custom-class="modern-dialog app-dialog">
    <el-form :model="form" label-width="100px">
      <el-form-item label="文件名称">
        <el-input :value="form.fileName" disabled />
      </el-form-item>
      <el-form-item label="项目名称">
        <el-input :value="form.projectName" disabled />
      </el-form-item>
      <el-form-item label="版本号">
        <el-input :value="form.versionNumber" disabled />
      </el-form-item>
      <el-form-item label="审核人员" required>
        <el-select v-model="form.auditUserId" placeholder="请选择审核人员" filterable
          @change="$emit('user-change', $event)">
          <el-option v-for="user in users" :key="user.userId"
            :label="user.nickName + ' (' + user.userName + ')'" :value="user.userId" />
        </el-select>
      </el-form-item>
      <el-form-item label="申请理由">
        <el-input v-model="form.applyReason" type="textarea" :rows="3" placeholder="请输入作废理由（可选）"
          maxlength="1000" show-word-limit />
      </el-form-item>
    </el-form>
    <div slot="footer">
      <el-button type="primary" @click="$emit('submit')" icon="el-icon-check">提交申请</el-button>
      <el-button @click="$emit('cancel')" icon="el-icon-close">取消</el-button>
    </div>
  </el-dialog>
</template>

<script>
/**
 * 作废审核申请弹窗：文件作废 / 版本作废共用，标题随 auditType 变化。
 */
export default {
  name: 'InvalidApplyDialog',
  props: {
    visible: {
      type: Boolean,
      default: false
    },
    form: {
      type: Object,
      required: true
    },
    users: {
      type: Array,
      default: () => []
    },
    /** file | version */
    auditType: {
      type: String,
      default: 'file'
    }
  },
  computed: {
    innerVisible: {
      get() {
        return this.visible
      },
      set(v) {
        this.$emit('update:visible', v)
      }
    },
    title() {
      return this.auditType === 'version' ? '版本作废审核申请' : '文件作废审核申请'
    }
  }
}
</script>
