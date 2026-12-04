<template>
  <el-dialog title="新建文件夹" :visible="visible" append-to-body
    :close-on-click-modal="false" custom-class="modern-dialog app-dialog"
    @update:visible="handleVisibleUpdate" @open="handleOpen">
    <el-form ref="createFolderForm" :model="form" label-width="100px">
      <el-form-item label="当前目录">
        <span style="color: #606266">{{ currentPath }}</span>
      </el-form-item>
      <!-- 根目录新建时才填业务类型与项目名称；子目录继承当前目录信息 -->
      <el-form-item v-if="!currentDirId" label="业务类型" required>
        <el-select v-model="form.tags" multiple collapse-tags placeholder="请选择" clearable style="width:100%">
          <el-option v-for="d in dictType" :key="d.value" :label="d.label" :value="d.value" />
        </el-select>
      </el-form-item>
      <el-form-item v-if="!currentDirId" label="项目名称" required>
        <el-input v-model="form.projectName" placeholder="请输入" />
      </el-form-item>
      <el-form-item label="文件夹名称" prop="folderName" required>
        <el-input id="folderName" v-model="form.folderName" placeholder="请输入文件夹名称" maxlength="100" show-word-limit />
      </el-form-item>
      <el-form-item label="备注">
        <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="1000" show-word-limit />
      </el-form-item>
    </el-form>
    <div slot="footer">
      <el-button type="primary" icon="el-icon-folder-add" :disabled="creating" @click="$emit('submit')">确定
      </el-button>
      <el-button @click="$emit('update:visible', false)" icon="el-icon-close">取消</el-button>
    </div>
  </el-dialog>
</template>

<script>
/**
 * 新建文件夹对话框。
 * form 为父页面的 folderForm（对象引用），输入直接写回父页面数据。
 */
export default {
  name: 'FolderCreateDialog',
  props: {
    visible: {
      type: Boolean,
      default: false
    },
    form: {
      type: Object,
      required: true
    },
    currentPath: {
      type: String,
      default: ''
    },
    currentDirId: {
      type: String,
      default: null
    },
    creating: {
      type: Boolean,
      default: false
    },
    dictType: {
      type: Array,
      default: () => []
    }
  },
  methods: {
    // el-dialog 的关闭（右上角 X / ESC）经 update:visible 透传给父页面
    handleVisibleUpdate(val) {
      this.$emit('update:visible', val)
    },
    clearValidate() {
      if (this.$refs.createFolderForm) {
        this.$refs.createFolderForm.clearValidate()
      }
    },
    handleOpen() {
      this.$nextTick(() => {
        this.clearValidate()
      })
    }
  }
}
</script>
