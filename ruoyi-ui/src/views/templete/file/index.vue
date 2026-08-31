<template>
  <div class="app-container">
    <el-form :model="queryParams" ref="queryForm" size="small" :inline="true" v-show="showSearch" label-width="68px">
      <el-form-item label=" " prop="fName">
        <el-input v-model="queryParams.fName" placeholder="请输入 " clearable @keyup.enter.native="handleQuery" />
      </el-form-item>
      <el-form-item label="文件类型" prop="tagId">
        <el-select v-model="queryParams.tagId" placeholder="请选择文件类型" clearable style="width: 100%">
          <el-option v-for="item in tagOptions" :key="item.tagId" :label="item.tagName" :value="item.tagId" />
        </el-select>
      </el-form-item>
      <el-form-item>
        <el-button type="primary" icon="el-icon-search" size="mini" @click="handleQuery">搜索</el-button>
        <el-button icon="el-icon-refresh" size="mini" @click="resetQuery">重置</el-button>
      </el-form-item>
    </el-form>

    <el-row :gutter="10" class="mb8">
      <el-col :span="1.5">
        <el-button type="primary" plain icon="el-icon-plus" size="mini" @click="handleAdd"
          v-hasPermi="['system:file:add']">新增</el-button>
      </el-col>
      <el-col :span="1.5">
        <el-button type="success" plain icon="el-icon-edit" size="mini" :disabled="single" @click="handleUpdate"
          v-hasPermi="['system:file:edit']">修改</el-button>
      </el-col>
      <el-col :span="1.5">
        <el-button type="danger" plain icon="el-icon-delete" size="mini" :disabled="multiple" @click="handleDelete"
          v-hasPermi="['system:file:remove']">删除</el-button>
      </el-col>
      <el-col :span="1.5">
        <el-button type="warning" plain icon="el-icon-download" size="mini" @click="handleExport"
          v-hasPermi="['system:file:export']">导出</el-button>
      </el-col>
      <right-toolbar :showSearch.sync="showSearch" @queryTable="getList"></right-toolbar>
    </el-row>

    <el-table v-loading="loading" :data="fileList" @selection-change="handleSelectionChange">
      <el-table-column type="selection" width="55" align="center" />
      <el-table-column label="id" align="center" prop="fId" />
      <el-table-column label="文件名" align="center" prop="fName" />
      <el-table-column label="文件上传时间" align="center" prop="uploadTime" />
      <!-- 已删除：<el-table-column label="文件" align="center" prop="fileContent" /> -->
<el-table-column label="文件类型" align="center" prop="tagId">
        <template slot-scope="scope">
          <!-- 根据 tagId 从 tagOptions 中查找对应的名称 -->
          <span v-if="getTagName(scope.row.tagId)">{{ getTagName(scope.row.tagId) }}</span>
          <span v-else>-</span>
        </template>
      </el-table-column>
      <el-table-column label="操作" align="center" class-name="small-padding fixed-width">
        <template slot-scope="scope">
          <el-button size="mini" type="text" icon="el-icon-download" @click="handleDownload(scope.row)"
            v-hasPermi="['system:file:query']">下载</el-button>
          <el-button size="mini" type="text" icon="el-icon-edit" @click="handleUpdate(scope.row)"
            v-hasPermi="['system:file:edit']">修改</el-button>
          <el-button size="mini" type="text" icon="el-icon-delete" @click="handleDelete(scope.row)"
            v-hasPermi="['system:file:remove']">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <pagination v-show="total > 0" :total="total" :page.sync="queryParams.pageNum" :limit.sync="queryParams.pageSize"
      @pagination="getList" />

    <!-- 添加或修改模板文件对话框 -->
    <el-dialog :title="title" :visible.sync="open" width="500px" append-to-body>
      <el-form ref="form" :model="form" :rules="rules" label-width="80px">
        <el-form-item label="文件名" prop="fName">
          <el-input v-model="form.fName" placeholder="请输入 " />
        </el-form-item>

        <!-- 文件上传组件 -->
        <el-form-item label="文件">
          <el-upload class="upload-demo" drag action="#" :auto-upload="false" :before-upload="handleBeforeUpload"
            :on-change="handleFileChange" :on-remove="handleFileRemove" :file-list="uploadFiles" :limit="1"
            accept=".doc,.docx,.xls,.xlsx,.ppt,.pptx,.pdf">
            <div class="el-upload__text">
              <span class="plus-icon">+</span>
              <div>点击或拖拽文件到此处上传</div>
              <em style="font-style: normal; color: #999; font-size: 12px;">支持 Office 文档，大小不超过 10MB</em>
            </div>
          </el-upload>
        </el-form-item>

        <!-- 文件类型分类 -->
        <el-form-item label="文件类型" prop="tagId">
          <el-select v-model="form.tagId" placeholder="请选择文件类型" clearable style="width: 100%">
            <el-option v-for="item in tagOptions" :key="item.tagId" :label="item.tagName" :value="item.tagId" />
          </el-select>
        </el-form-item>

      </el-form>
              <div slot="footer" class="dialog-footer">
          <el-button type="primary" @click="submitForm">确 定</el-button>
          <el-button @click="cancel">取 消</el-button>
        </div>
    </el-dialog>
  </div>
</template>

<script>
import { listFile, getFile, delFile, addFile, updateFile, listAllTags } from "@/api/file/file"

export default {
  name: "File",
  data() {
    return {
      loading: true,
      ids: [],
      single: true,
      multiple: true,
      showSearch: true,
      total: 0,
      fileList: [],
      tagOptions: [],
      title: "",
      open: false,
      queryParams: {
        pageNum: 1,
        pageSize: 10,
        fName: null,
        uploadTime: null,
        fileContent: null,
        tagId: null
      },
      form: {},
      rules: {
        fId: [{ required: true, message: " 不能为空", trigger: "blur" }],
        fName: [{ required: true, message: " 不能为空", trigger: "blur" }],
        uploadTime: [{ required: true, message: " 不能为空", trigger: "blur" }],
        fileContent: [{ required: true, message: " 不能为空", trigger: "blur" }],
        tagId: [{ required: true, message: " 不能为空", trigger: "blur" }]
      },
      uploadFiles: []
    }
  },
  created() {
    this.getTagOptions(); // 页面初始化时获取标签
    this.getList()
  },
  methods: {
        // 根据ID获取类型名称
    getTagName(tagId) {
      const tag = this.tagOptions.find(item => item.tagId === tagId);
      return tag ? tag.tagName : '';
    },
    getTagOptions() {
      listAllTags().then(response => {
        this.tagOptions = response.data;
      });
    },
    getList() {
      this.loading = true
      listFile(this.queryParams).then(response => {
        this.fileList = response.rows
        this.total = response.total
        this.loading = false
      })
    },
    cancel() {
      this.open = false
      this.reset()
    },
    reset() {
      this.form = {
        fId: null,
        fName: null,
        uploadTime: null,
        fileContent: null,
        tagId: null
      }
      this.resetForm("form")
      this.uploadFiles = []
    },
    handleQuery() {
      this.queryParams.pageNum = 1
      this.getList()
    },
    resetQuery() {
      this.resetForm("queryForm")
      this.handleQuery()
    },
    handleSelectionChange(selection) {
      this.ids = selection.map(item => item.fId)
      this.single = selection.length !== 1
      this.multiple = !selection.length
    },
    handleAdd() {
      this.reset()
      this.open = true
      this.title = "添加模板文件"
    },
    handleUpdate(row) {
      this.reset()
      const fId = row.fId || this.ids
      getFile(fId).then(response => {
        this.form = response.data
        if (this.form.fileContent) {
          this.uploadFiles = [{ name: this.form.fName, url: 'data:application/octet-stream;base64,' + this.form.fileContent }];
        }
        this.open = true
        this.title = "修改模板文件"
      })
    },

    handleBeforeUpload(file) {
      const allowedExtensions = ['doc', 'docx', 'xls', 'xlsx', 'ppt', 'pptx', 'pdf'];
      const fileExtension = file.name.split('.').pop().toLowerCase();
      if (!allowedExtensions.includes(fileExtension)) {
        this.$modal.msgError("只能上传 Office 文档格式 (Word/Excel/PPT/PDF)!");
        return false;
      }
      const isLt10M = file.size / 1024 / 1024 < 10;
      if (!isLt10M) {
        this.$modal.msgError("上传文件大小不能超过 10MB!");
        return false;
      }
      return true;
    },

    // 文件选择改变时读取二进制转 Base64
    handleFileChange(file, fileList) {
      this.uploadFiles = fileList.slice(-1);

      // 1. 自动补全文件名后缀
      const fileName = file.name; // 比如 "员工手册.pdf"
      if (this.form.fName && !this.form.fName.includes('.')) {
        // 获取文件的后缀（如 .pdf, .docx）
        const dotIndex = fileName.lastIndexOf('.');
        if (dotIndex !== -1) {
          const ext = fileName.substring(dotIndex); // 拿到 ".pdf"
          // 如果用户填写的文件名没有后缀，自动把后缀加上
          this.form.fName = this.form.fName + ext;
        }
      } else if (!this.form.fName) {
        // 如果用户还没填 fName，直接默认用上传文件的原始文件名
        this.form.fName = fileName;
      }

      // 智能匹配：如果用户还没有选类型，根据文件名关键词自动匹配一个
      if (!this.form.tagId) {
        const matchedType = this.tagOptions.find(option =>
          fileName.toLowerCase().includes(option.tagName.toLowerCase())
        );
        if (matchedType) {
          this.form.tagId = matchedType.tagId; // 自动填入 tagId
        }
      }


      // 2. 读取文件转为 Base64 并保存
      const reader = new FileReader();
      reader.readAsDataURL(file.raw);
      reader.onload = () => {
        this.form.fileContent = reader.result.split(',')[1];
      };
      reader.onerror = () => {
        this.$modal.msgError("文件读取失败，请重试！");
      };
    },
    handleFileRemove(file, fileList) {
      this.uploadFiles = fileList;
      this.form.fileContent = null;
    },
    handleHttpRequest(options) {
      // 什么都不做，因为实际上我们通过 submitForm 手动提交 JSON
      // 这样文件在加入时就不会出现报错，也不会有任何网络请求发生
    },

    // =========== 新增：下载并还原文件逻辑 ===========
    handleDownload(row) {
      if (!row.fileContent) {
        this.$modal.msgWarning("该文件内容为空，无法下载！");
        return;
      }

      let base64Data = row.fileContent.replace(/\s/g, '');
      if (base64Data.includes(',')) {
        base64Data = base64Data.split(',')[1];
      }

      try {
        const byteCharacters = atob(base64Data);
        const byteNumbers = new Array(byteCharacters.length);
        for (let i = 0; i < byteCharacters.length; i++) {
          byteNumbers[i] = byteCharacters.charCodeAt(i);
        }
        const byteArray = new Uint8Array(byteNumbers);
        const blob = new Blob([byteArray], { type: 'application/octet-stream' });

        // 【修改点】直接用数据库里的 fName，因为它现在已经包含后缀了
        const fileName = row.fName || "下载文件";

        const url = window.URL.createObjectURL(blob);
        const link = document.createElement('a');
        link.href = url;
        link.setAttribute('download', fileName);
        document.body.appendChild(link);
        link.click();
        document.body.removeChild(link);
        window.URL.revokeObjectURL(url);
      } catch (error) {
        this.$modal.msgError("文件数据格式错误，无法下载！");
      }
    },

    submitForm() {
      this.$refs["form"].validate(valid => {
        if (valid) {
          if (this.uploadFiles.length === 0) {
            this.$modal.msgError("请先上传文件！");
            return;
          }
          if (this.form.fId != null) {
            updateFile(this.form).then(response => {
              this.$modal.msgSuccess("修改成功")
              this.open = false
              this.getList()
            })
          } else {
            addFile(this.form).then(response => {
              this.$modal.msgSuccess("新增成功")
              this.open = false
              this.getList()
            })
          }
        }
      })
    },
    handleDelete(row) {
      const fIds = row.fId || this.ids
      this.$modal.confirm('是否确认删除模板文件编号为"' + fIds + '"的数据项？').then(function () {
        return delFile(fIds)
      }).then(() => {
        this.getList()
        this.$modal.msgSuccess("删除成功")
      }).catch(() => { })
    },
    handleExport() {
      this.download('system/file/export', {
        ...this.queryParams
      }, `file_${new Date().getTime()}.xlsx`)
    }
  }
}
</script>

<style scoped>
.plus-icon {
  font-size: 40px;
  color: #409EFF;
  font-weight: 300;
  display: block;
  margin-bottom: 10px;
}

::v-deep .el-upload-dragger {
  height: 192px;
  display: flex;
  flex-direction: column;
  justify-content: center;
  align-items: center;
}

::v-deep .el-upload-dragger .el-icon-upload {
  display: none;
}
</style>