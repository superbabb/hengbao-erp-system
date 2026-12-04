<template>
  <el-dialog title="设置标签" :visible="visible" append-to-body :close-on-click-modal="false"
    custom-class="modern-dialog app-dialog" @update:visible="handleVisibleUpdate">
    <el-form label-width="90px">
      <el-form-item label="标签" required>
        <el-select v-model="form.tags" multiple placeholder="请选择标签" style="width:100%">
          <el-option v-for="d in dictType" :key="d.value" :label="d.label" :value="d.value" />
        </el-select>
      </el-form-item>
    </el-form>
    <div slot="footer">
      <el-button type="primary" icon="el-icon-check" :loading="loading" @click="$emit('submit')">确定</el-button>
      <el-button @click="$emit('update:visible', false)" icon="el-icon-close">取消</el-button>
    </div>
  </el-dialog>
</template>

<script>
/**
 * 设置标签对话框。
 * form 为父页面的 tagForm（对象引用）；文件标签与版本标签共用本弹窗。
 */
export default {
  name: 'TagDialog',
  props: {
    visible: {
      type: Boolean,
      default: false
    },
    form: {
      type: Object,
      required: true
    },
    loading: {
      type: Boolean,
      default: false
    },
    dictType: {
      type: Array,
      default: () => []
    }
  },
  methods: {
    handleVisibleUpdate(val) {
      this.$emit('update:visible', val)
    }
  }
}
</script>
