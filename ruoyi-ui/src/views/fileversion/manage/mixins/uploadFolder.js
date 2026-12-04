import { listFile, uploadBatchFiles, uploadBatchFilesInDirectory } from '@/api/fileversion/file'

// 大批量上传时按批次拆分请求：每批最多 50 个文件，
// 且每批总大小不超过 2GB（先到先切），避免超出 Tomcat/网关的单次请求默认限制
const UPLOAD_BATCH_MAX_COUNT = 50
const UPLOAD_BATCH_MAX_SIZE = 2 * 1024 * 1024 * 1024

/**
 * 上传链路：单文件 / 文件夹 / 批量上传的选择、目录树、分批、进度与结果汇总。
 * 依赖使用方提供 currentDirId / currentPath / currentFolderInfo 与 getList()。
 */
export default {
  data() {
    return {
      uploadVisible: false,
      singleUploadVisible: false,
      // 上传进度提示（页面右上方进度条卡片，按文件数量推进）
      uploadProgress: {
        visible: false,
        title: '正在上传文件',
        status: 'success',
        percent: 0,
        done: 0,
        total: 0,
        batchIndex: 0,
        batchCount: 0,
        success: 0,
        fail: 0
      },
      progressTimer: null,
      selectedFolderFiles: [],
      folderTree: [],
      dirNodes: {},
      folderFormData: { tags: [], projectName: null, remark: null },
      stripTopLevel: false, // 批量上传：是否剥去所选文件夹的第一层目录
      singleFileForm: { tags: [], projectName: null, remark: null },
      selectedFile: null,
      singleNewBaseName: '',
      uploading: false,
    }
  },
  methods: {
    handleAdd() {
      this.uploadVisible = true;
      // 重置所有相关数据
      this.selectedFolderFiles = [];
      this.folderTree = [];
      this.dirNodes = {};
      this.stripTopLevel = false;
      // 如果在子目录中，自动填充业务类型和项目名称
      if (this.currentDirId) {
        this.folderFormData = {
          tags: this.currentFolderInfo.tags || [],
          projectName: this.currentFolderInfo.projectName,
          remark: null
        };
      } else {
        this.folderFormData = { tags: [], projectName: null, remark: null };
      }
      if (this.$refs.folderInput) {
        this.$refs.folderInput.value = '';
      }
    },

    openFolderChooser() {
      // 文件夹选择框已移入 UploadFolderDialog，ref 取不到时由子组件自己处理
      if (this.$refs.folderInput) {
        this.$refs.folderInput.click()
      }
    },

    openBatchUpload() {
      // 批量上传：剥去所选文件夹的第一层目录（如“大区”），让其下子目录成为最高级目录
      // 注意：handleAdd 内部会把 stripTopLevel 重置为 false，因此先调 handleAdd 完成重置，再设为 true
      this.handleAdd();
      this.stripTopLevel = true;
    },

    onFolderSelected(e) {
      const files = Array.from(e.target.files || []);
      this.selectedFolderFiles = files.map(f => ({ name: f.name, size: f.size, raw: f }));
      this.buildDirNodes();
    },

    beforeCloseUploadDialog() {
      this.selectedFolderFiles = [];
      // 清空目录树
      this.folderTree = [];
      // 清空目录节点
      this.dirNodes = {};
      this.stripTopLevel = false;
      if (this.$refs.folderInput) {
        this.$refs.folderInput.value = '';
      }
    },

    async confirmFolderUpload() {
      if (!this.selectedFolderFiles.length) return;

      // 提交前校验：文件名/目录名不能为空、不能含斜杠
      if (!this.validateUploadNames()) {
        return;
      }

      // 点击确认后上传窗口会关闭并清空 dirNodes，先把每个文件的最终目录固化到 item 上，
      // 否则后续 buildUploadFormData 时目录结构已丢失，文件会被平铺到当前目录
      this.selectedFolderFiles.forEach(item => {
        item.finalDir = this.getFileNewDir(item);
      });

      // 同名文件夹预检查（整个上传任务只做一次）：
      // 分批上传时第一批会创建顶层目录，后续批次需要复用它们；若把“已存在”一律判为冲突，
      // 后续批次会全部失败（报“文件夹已存在”）。因此先在目标目录侧统一确认一次，通过后各批次才跳过后端逐级检查。
      this.uploading = true;
      let conflicts = [];
      try {
        conflicts = await this.findTopFolderConflicts();
      } catch (e) {
        this.uploading = false;
        this.$message.error('无法确认目标目录下是否存在同名文件夹，请稍后重试');
        return;
      }
      if (conflicts.length) {
        this.uploading = false;
        this.$message.error(`文件夹 "${conflicts.join('、')}" 已存在，请勿重复上传同名文件夹`);
        return;
      }

      // 按数量/总大小把文件拆成多批，避免一次性请求过大超出 Tomcat/网关的默认限制
      const batches = this.splitUploadBatches(this.selectedFolderFiles);
      // 根据是否在根目录选择不同的接口
      const uploadApi = this.currentDirId ? uploadBatchFilesInDirectory : uploadBatchFiles;

      // 点击确认后立即关闭上传窗口，防止用户误以为失败而再次提交同一批文件
      this.uploadVisible = false;
      this.beforeCloseUploadDialog();

      this.uploadFolderInBatches(uploadApi, batches).finally(() => {
        this.uploading = false;
      });
    },

    // 剥去相对路径的第一层目录：如 “大区/项目分类A/xxx.pdf” -> “项目分类A/xxx.pdf”
    stripFirstLevel(path) {
      if (!path) return path;
      const idx = path.indexOf('/');
      return idx === -1 ? path : path.substring(idx + 1);
    },

    // 根据所选文件构建目录树，并为每个文件解析出可编辑的新主名/扩展名/各级目录路径
    buildDirNodes() {
      this.dirNodes = {};
      const getOrCreate = (path, name, parentPath) => {
        if (!this.dirNodes[path]) {
          this.dirNodes[path] = { path, name, newName: name, parentPath, children: [] };
        }
        return this.dirNodes[path];
      };
      this.selectedFolderFiles.forEach(item => {
        const fullPath = item.raw.webkitRelativePath || item.raw.name || item.name;
        const rel = this.stripTopLevel ? this.stripFirstLevel(fullPath) : fullPath;
        const parts = rel.split('/').filter(s => s !== '');
        const fileName = parts.pop() || '';
        const dotIdx = fileName.lastIndexOf('.');
        const ext = dotIdx > 0 ? fileName.substring(dotIdx + 1) : '';
        const baseName = ext ? fileName.substring(0, dotIdx) : fileName;
        item.newBaseName = baseName;
        item.ext = ext;
        item.dirSegmentPaths = [];
        let acc = '';
        parts.forEach((seg, idx) => {
          acc = acc ? acc + '/' + seg : seg;
          const path = '/' + acc + '/';
          const parentPath = idx === 0 ? null : '/' + acc.substring(0, acc.lastIndexOf('/')) + '/';
          getOrCreate(path, seg, parentPath);
          item.dirSegmentPaths.push(path);
        });
      });
      const nodes = Object.values(this.dirNodes);
      nodes.forEach(n => {
        if (n.parentPath && this.dirNodes[n.parentPath]) {
          this.dirNodes[n.parentPath].children.push(n);
        }
      });
      this.folderTree = nodes.filter(n => !n.parentPath);
    },

    // 返回文件重命名后的目录路径（不带前导斜杠，与原始 webkitRelativePath 一致；无目录则为空串）
    getFileNewDir(item) {
      const segs = item.dirSegmentPaths || [];
      const names = segs.map(p => (this.dirNodes[p] && this.dirNodes[p].newName) || '');
      return names.join('/') + (names.length ? '/' : '');
    },

    // 上传前校验：文件名/目录名不能为空、不能含斜杠
    validateUploadNames() {
      for (const item of this.selectedFolderFiles) {
        const bn = (item.newBaseName || '').trim();
        if (!bn) { this.$message.error('存在空文件名，请检查后重试'); return false; }
        if (bn.indexOf('/') !== -1 || bn.indexOf('\\') !== -1) { this.$message.error('文件名不能包含斜杠'); return false; }
        item.newBaseName = bn;
      }
      const paths = Object.keys(this.dirNodes);
      for (const path of paths) {
        const n = this.dirNodes[path];
        const name = (n.newName || '').trim();
        if (!name) { this.$message.error('目录名不能为空'); return false; }
        if (name.indexOf('/') !== -1 || name.indexOf('\\') !== -1) { this.$message.error('目录名不能包含斜杠'); return false; }
        n.newName = name;
      }
      return true;
    },

    // 把待上传文件按每批最大数量（100）和总大小（2GB）切成多批，先到先切
    splitUploadBatches(files) {
      const batches = [];
      let batch = [];
      let batchSize = 0;
      files.forEach(item => {
        const size = (item.raw && item.raw.size) || item.size || 0;
        if (batch.length > 0 &&
          (batch.length >= UPLOAD_BATCH_MAX_COUNT || batchSize + size > UPLOAD_BATCH_MAX_SIZE)) {
          batches.push(batch);
          batch = [];
          batchSize = 0;
        }
        batch.push(item);
        batchSize += size;
      });
      if (batch.length > 0) {
        batches.push(batch);
      }
      return batches;
    },

    // 上传文件夹前的同名冲突预检查：返回本次上传涉及的顶层目录名中，目标目录下已存在的部分。
    // 整个上传任务只做一次（分批上传时后续批次直接复用第一批创建的目录，由后端 skipDuplicateCheck 控制）
    async findTopFolderConflicts() {
      const names = new Set();
      this.selectedFolderFiles.forEach(item => {
        const rel = item.finalDir || '';
        const first = rel.split('/').filter(Boolean)[0];
        if (first) names.add(first);
      });
      if (!names.size) return [];
      const res = await listFile({ params: { parentPath: this.currentPath } });
      const existing = ((res && res.rows) || [])
        .filter(r => r.isFolder === '1')
        .map(r => r.fileName);
      return Array.from(names).filter(n => existing.includes(n));
    },

    // 构建一批文件的上传表单（携带业务类型、项目名称及目录信息，文件名/目录名按用户修改后的取值）
    // isRetryUpload：请求级失败后的自动重试批次，通知后端把“已存在且内容相同”按“上次已成功”处理
    buildUploadFormData(batchFiles, isRetryUpload) {
      const fd = new FormData();
      Object.keys(this.folderFormData).forEach(k => {
        const v = this.folderFormData[k];
        if (v == null) return;
        if (k === 'tags' && Array.isArray(v)) {
          v.forEach(t => fd.append('tags', t));
        } else {
          fd.append(k, v);
        }
      });
      batchFiles.forEach(item => {
        const file = item.raw;
        const newDir = item.finalDir || '';
        const newFileName = item.newBaseName + (item.ext ? '.' + item.ext : '');
        fd.append('files', file, newDir + newFileName);
      });
      fd.append('isFolder', 'true');
      // 同名冲突已在上传任务开始前统一预检查；后续批次跳过后端逐级检查，直接复用本次任务创建的目录
      fd.append('skipDuplicateCheck', 'true');
      if (isRetryUpload) {
        fd.append('retryUpload', 'true');
      }
      if (this.currentDirId) {
        fd.append('parentId', this.currentDirId);
      }
      fd.append('parentPath', this.currentPath);
      return fd;
    },

    // 逐批上传：单批失败不影响其他批次，请求级失败自动重试一次，进度条按文件数量推进
    async uploadFolderInBatches(uploadApi, batches) {
      const totalBatches = batches.length;
      const totalFiles = batches.reduce((sum, b) => sum + b.length, 0);
      let successCount = 0;
      let failCount = 0;
      let skipCount = 0; // 已存在且内容相同：服务端已有该文件，不计失败
      const failures = []; // 收集失败文件明细（文件名 + 原因），用于排查

      this.openUploadProgress(totalBatches, totalFiles);

      for (let i = 0; i < totalBatches; i++) {
        const batch = batches[i];
        let batchSuccess = 0;
        let batchFail = 0;
        let attempt = 0;
        // 网络抖动/超时等请求级失败重试一次；业务级部分失败不重试
        while (attempt < 2) {
          attempt++;
          try {
            // attempt === 2 表示这是请求级失败后的自动重试，后端据此把“已存在且内容相同”按跳过处理
            const res = await uploadApi(this.buildUploadFormData(batch, attempt > 1));
            const result = this.collectBatchFailures(res, batch);
            batchSuccess = batch.length - result.failCount;
            batchFail = result.failCount;
            skipCount += result.skippedCount || 0;
            if (result.failures.length > 0 && failures.length < 500) {
              failures.push(...result.failures.slice(0, 500 - failures.length));
            }
            break;
          } catch (e) {
            batchFail = batch.length;
            if (attempt < 2) {
              // 稍等后重试一次，避免瞬时抖动导致整批被记为失败
              await new Promise(resolve => setTimeout(resolve, 300));
            } else if (failures.length < 500) {
              failures.push({ name: `第${i + 1}批（${batch.length}个文件）`, msg: (e && e.message) || '请求失败' });
            }
          }
        }
        successCount += batchSuccess;
        failCount += batchFail;
        this.updateUploadProgress(i + 1, successCount, failCount);
      }

      // 输出失败明细到控制台，方便排查
      if (failures.length > 0) {
        console.warn(`文件上传失败明细（共 ${failCount} 个，仅列出前 ${failures.length} 条）：`, failures);
      }
      const skippedTip = skipCount > 0 ? `（其中 ${skipCount} 个文件服务端已存在，已跳过）` : '';

      if (failCount === 0) {
        this.finishUploadProgress('success', `上传完成：共 ${totalFiles} 个文件${skippedTip}`);
        this.$message.success(`文件夹上传成功，共 ${totalFiles} 个文件${skippedTip}`);
        this.uploadVisible = false;
        this.selectedFolderFiles = [];
        if (this.$refs.folderInput) {
          this.$refs.folderInput.value = '';
        }
        this.getList();
      } else if (successCount > 0) {
        // 上传窗口已在点击确认后关闭；如需重试请重新选择文件夹，已存在的文件会被拒绝并提示
        this.finishUploadProgress('warning', `部分文件上传失败：成功 ${successCount} 个，失败 ${failCount} 个${skippedTip}`);
        this.$message.warning(`部分文件上传失败：成功 ${successCount} 个，失败 ${failCount} 个${skippedTip}${this.summarizeFailureReasons(failures)}。详细清单见浏览器控制台`);
        this.getList();
      } else {
        this.finishUploadProgress('exception', `上传失败：共 ${totalFiles} 个文件`);
        this.$message.error(`上传失败，共 ${totalFiles} 个文件未能上传${this.summarizeFailureReasons(failures)}`);
      }
    },

    // 统计后端返回结果中失败的文件，并收集失败明细（后端按文件逐个返回 code，200 为成功）
    // skipped=true 表示后端认定该文件上次请求已成功（仅重试批次会返回），单独统计，不计失败
    collectBatchFailures(res, batch) {
      if (!res || !Array.isArray(res.data)) {
        return { failCount: batch.length, failures: [], skippedCount: 0 };
      }
      const failures = [];
      let skippedCount = 0;
      res.data.forEach((item, idx) => {
        if (item.code === 200) {
          if (item.skipped === true) skippedCount++;
          return;
        }
        const name = (item.data && item.data.fileName)
          || (batch[idx] && batch[idx].name)
          || `第${idx + 1}个文件`;
        failures.push({ name, msg: item.message || item.msg || '未知错误' });
      });
      return { failCount: failures.length, failures, skippedCount };
    },

    // 汇总失败原因（去重，最多展示 5 条，用于提示消息）
    summarizeFailureReasons(failures) {
      const seen = [];
      const samples = [];
      for (const f of failures) {
        if (samples.length >= 5) break;
        if (!seen.includes(f.msg)) {
          seen.push(f.msg);
          samples.push(`${f.name}：${f.msg}`);
        }
      }
      return samples.length > 0 ? '。失败原因示例：' + samples.join('；') : '';
    },

    // 打开进度条提示（无论文件多少都显示，即使只有 1 个文件）
    openUploadProgress(batchCount, totalFiles) {
      if (this.progressTimer) {
        clearTimeout(this.progressTimer);
        this.progressTimer = null;
      }
      this.uploadProgress = {
        visible: true,
        title: '正在上传文件',
        status: '',
        percent: 0,
        done: 0,
        total: totalFiles,
        batchIndex: 0,
        batchCount,
        success: 0,
        fail: 0
      };
    },

    // 每批结束后按已处理文件数量更新进度
    updateUploadProgress(batchIndex, success, fail) {
      const done = success + fail;
      this.uploadProgress.batchIndex = batchIndex;
      this.uploadProgress.success = success;
      this.uploadProgress.fail = fail;
      this.uploadProgress.done = done;
      this.uploadProgress.percent = this.uploadProgress.total > 0
        ? Math.floor((done / this.uploadProgress.total) * 100)
        : 0;
    },

    // 上传结束：切换进度条状态并在短暂停留后自动关闭
    finishUploadProgress(status, title) {
      this.uploadProgress.status = status;
      this.uploadProgress.title = title;
      this.uploadProgress.percent = 100;
      this.progressTimer = setTimeout(() => {
        this.uploadProgress.visible = false;
        this.progressTimer = null;
      }, status === 'success' ? 3000 : 6000);
    },

    // 手动关闭进度条
    closeUploadProgress() {
      if (this.progressTimer) {
        clearTimeout(this.progressTimer);
        this.progressTimer = null;
      }
      this.uploadProgress.visible = false;
    },

    openSingleUpload() {
      this.singleUploadVisible = true;
      this.selectedFile = null;
      if (this.currentDirId) {
        this.singleFileForm = {
          tags: this.currentFolderInfo.tags || [],
          projectName: this.currentFolderInfo.projectName,
          remark: null
        };
      } else {
        this.singleFileForm = { tags: [], projectName: null, remark: null };
      }
      if (this.$refs.singleFileInput) {
        this.$refs.singleFileInput.value = '';
      }
      this.$nextTick(() => {
        if (this.$refs.singleUploadForm) {
          this.$refs.singleUploadForm.clearValidate();
        }
      });
    },

    openSingleFileChooser() {
      // 文件选择框已移入 UploadFileDialog，ref 取不到时由子组件自己处理
      if (this.$refs.singleFileInput) {
        this.$refs.singleFileInput.click()
      }
    },

    onSingleFileSelected(e) {
      const files = e.target.files || [];
      this.selectedFile = files.length ? files[0] : null;
      if (this.selectedFile) {
        const dotIdx = this.selectedFile.name.lastIndexOf('.');
        this.singleNewBaseName = dotIdx > 0 ? this.selectedFile.name.substring(0, dotIdx) : this.selectedFile.name;
      }
    },

    clearSelectedFile() {
      this.selectedFile = null;
      this.singleNewBaseName = '';
      if (this.$refs.singleFileInput) {
        this.$refs.singleFileInput.value = '';
      }
    },

    getSingleFileExt() {
      if (!this.selectedFile) return '';
      const dotIdx = this.selectedFile.name.lastIndexOf('.');
      return dotIdx > 0 ? '.' + this.selectedFile.name.substring(dotIdx + 1) : '';
    },

    beforeCloseSingleUploadDialog() {
      this.clearSelectedFile();
    },

    confirmSingleUpload() {
      if (!this.selectedFile) {
        this.$message.error('请选择要上传的文件');
        return;
      }
      const baseName = (this.singleNewBaseName || '').trim();
      if (!baseName) {
        this.$message.error('请输入新文件名');
        return;
      }
      if (baseName.indexOf('/') !== -1 || baseName.indexOf('\\') !== -1) {
        this.$message.error('文件名不能包含斜杠');
        return;
      }
      const fd = new FormData();
      Object.keys(this.singleFileForm).forEach(k => {
        const v = this.singleFileForm[k];
        if (v == null) return;
        if (k === 'tags' && Array.isArray(v)) {
          v.forEach(t => fd.append('tags', t));
        } else {
          fd.append(k, v);
        }
      });
      fd.append('files', this.selectedFile, baseName + this.getSingleFileExt());
      if (this.currentDirId) {
        fd.append('parentId', this.currentDirId);
      }
      fd.append('parentPath', this.currentPath);

      this.uploading = true;
      const uploadApi = this.currentDirId ? uploadBatchFilesInDirectory : uploadBatchFiles;

      uploadApi(fd).then(res => {
        // 后端按文件逐个返回结果，即使请求成功也可能存在文件级失败（如裸文件上传到根目录），不能直接提示成功
        const fileResult = res && Array.isArray(res.data) ? res.data[0] : null;
        if (res.code !== 200 || (fileResult && fileResult.code !== 200)) {
          this.$message.error((fileResult && (fileResult.message || fileResult.msg)) || res.msg || '上传失败');
          this.getList();
          return;
        }
        this.$message.success('文件上传成功');
        this.singleUploadVisible = false;
        this.clearSelectedFile();
        this.getList();
      }).catch(() => {
        this.$message.error('上传失败');
      }).finally(() => {
        this.uploading = false;
      });
    },
    /**
     * 打开需求时间线。
     * 项目下载页面向所有登录用户，所以传 scope=public —— 后端只下发
     * 上传/归档日志 + 审核记录，派发/返工/完成等内部动作不下发。
     */

    // 上传下拉选择（上传文件 / 上传文件夹 / 批量上传）
    handleUploadCommand(command) {
      if (command === 'single') {
        // 根目录不能直接上传单个文件（裸文件无所属文件夹），给出提示并阻止打开弹窗
        if (!this.currentDirId) {
          this.$message.warning('不能在根目录直接上传单个文件，请先进入目标文件夹');
          return;
        }
        this.openSingleUpload();
      } else if (command === 'folder') {
        this.handleAdd();
      } else if (command === 'batch') {
        this.openBatchUpload();
      }
    },
  }
}
