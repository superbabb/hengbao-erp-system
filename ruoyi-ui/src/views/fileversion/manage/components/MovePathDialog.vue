<template>
  <el-dialog title="修改路径" :visible="visible" append-to-body :close-on-click-modal="false"
    custom-class="modern-dialog app-dialog" @update:visible="handleVisibleUpdate">
    <el-form label-width="90px">
      <el-form-item :label="form.isFolder ? '文件夹名称' : '文件名称'">
        <span style="color:#606266">{{ form.fileName }}</span>
      </el-form-item>
      <el-form-item label="当前路径">
        <span style="color:#909399">{{ form.currentPath }}</span>
      </el-form-item>
      <el-form-item label="目标路径" required>
        <!--
          带模糊匹配的输入框：输关键词出候选，选中即填入完整路径；
          也可以不选候选直接敲新路径 —— 与改造前的自由输入行为一致。
        -->
        <el-autocomplete v-model="form.targetPath" :fetch-suggestions="fetchSuggestions"
          placeholder="输入关键词检索目录，或直接写 /项目A/业务1/" style="width:100%" clearable
          :trigger-on-focus="false" popper-class="path-autocomplete-popper" @select="$emit('target-pick', $event)">
          <template slot-scope="{ item }">
            <span class="path-opt">{{ item.value }}</span>
          </template>
        </el-autocomplete>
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
 * 修改路径对话框。
 * form 为父页面的 moveForm（对象引用）；候选目录由父页面的 fetchSuggestions 检索。
 */
export default {
  name: 'MovePathDialog',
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
    fetchSuggestions: {
      type: Function,
      required: true
    }
  },
  methods: {
    handleVisibleUpdate(val) {
      this.$emit('update:visible', val)
    }
  }
}
</script>

<style scoped>
/* 目标路径候选：单行显示，过长时省略，鼠标悬停看全文 */
.path-opt {
  display: block;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}
</style>
