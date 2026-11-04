<template>
  <div class="app-container file-management">

    <!-- 上传进度提示（固定在页面右上方，上传期间显示，按文件数量推进） -->
    <transition name="el-fade-in">
      <div v-if="uploadProgress.visible" class="upload-progress-card">
        <div class="upload-progress-header">
          <span class="upload-progress-title">{{ uploadProgress.title }}</span>
          <i class="el-icon-close upload-progress-close" @click="closeUploadProgress"></i>
        </div>
        <!-- ✅ 正确：status="success" 是固定字符串 -->
        <el-progress :percentage="uploadProgress.percent" status="success" :stroke-width="8" />
        <div class="upload-progress-detail">
          <span v-if="uploadProgress.batchCount > 1">批次 {{ uploadProgress.batchIndex }}/{{ uploadProgress.batchCount
          }}</span>
          <span>文件 {{ uploadProgress.done }}/{{ uploadProgress.total }}</span>
          <span v-if="uploadProgress.fail > 0" class="upload-progress-fail">失败 {{ uploadProgress.fail }} 个</span>
        </div>
      </div>
    </transition>

    <!-- 搜索区域 -->
    <div class="search-section">
      <el-form :model="queryParams" ref="queryForm" size="small" :inline="true" v-show="showSearch" label-width="80px">
        <el-form-item label="文件名称" prop="fileName">
          <el-input v-model="queryParams.fileName" placeholder="搜索文件..." clearable @keyup.enter.native="handleQuery"
            prefix-icon="el-icon-search" class="modern-input" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" icon="el-icon-search" size="small" @click="handleQuery" class="btn-search">搜索
          </el-button>
          <el-button icon="el-icon-refresh" size="small" @click="resetQuery" class="btn-reset">重置</el-button>
          <!--
            已作废需求表：管理员看得到，其他角色看不到。不需要开关，按角色自动决定。
          -->
        </el-form-item>
      </el-form>
    </div>

    <!-- 面包屑 + 操作栏 -->
    <div class="toolbar-section">
      <div class="toolbar-left">
        <el-button type="primary" icon="el-icon-back" size="small" @click="goBack" :disabled="currentPath === '/'"
          class="btn-back">返回上级
        </el-button>
        <div class="breadcrumb-modern">
          <span class="breadcrumb-item root" @click="goToRoot"><i class="el-icon-folder-opened"></i> 我的文件</span>
          <template v-for="(c, i) in breadcrumb">
            <span class="breadcrumb-sep"><i class="el-icon-arrow-right"></i></span>
            <span class="breadcrumb-item" @click="goToDirectory(c.path)"><i class="el-icon-folder"></i> {{
              c.name
            }}</span>
          </template>
        </div>
      </div>
      <div class="toolbar-right">
        <el-dropdown v-hasPermi="['system:file:upload']" trigger="click" @command="handleUploadCommand">
          <el-button type="primary" icon="el-icon-upload2" size="small" class="btn-upload">
            上传<i class="el-icon-arrow-down el-icon--right"></i>
          </el-button>
          <el-dropdown-menu slot="dropdown">
            <el-dropdown-item v-hasPermi="['system:file:upload']" command="single" icon="el-icon-upload2">上传文件</el-dropdown-item>
            <el-dropdown-item v-hasPermi="['system:file:upload']" command="folder" icon="el-icon-folder-opened">上传文件夹</el-dropdown-item>
            <el-dropdown-item v-hasPermi="['system:file:upload']" command="batch" icon="el-icon-files">批量上传</el-dropdown-item>
          </el-dropdown-menu>
        </el-dropdown>
        <el-button type="success" icon="el-icon-folder-add" size="small" @click="openCreateFolder"
          v-hasPermi="['system:file:new_folder']" class="btn-new-folder">新建文件夹
        </el-button>
        <el-button type="warning" icon="el-icon-refresh" size="small"
          @click="openReplacePage" v-hasPermi="['system:file:check:audit']" class="btn-upload">替换
        </el-button>
        <el-button v-if="canBatchDownload && canBatchRemove" type="warning" icon="el-icon-s-check" size="small"
          @click="enterBatchMode(null)" class="btn-upload">批量操作
        </el-button>
        <el-button v-else-if="canBatchDownload" type="warning" icon="el-icon-download" size="small"
          @click="enterBatchMode('download')" class="btn-upload">批量下载
        </el-button>
        <el-button v-else-if="canBatchRemove" type="danger" icon="el-icon-delete" size="small"
          @click="enterBatchMode('remove')" class="btn-upload">批量删除
        </el-button>
        <div class="view-toggle">
          <el-tooltip content="网格视图" placement="top">
            <button :class="['toggle-btn', viewMode === 'grid' ? 'active' : '']" @click="switchView('grid')"><i
                class="el-icon-s-grid"></i></button>
          </el-tooltip>
          <el-tooltip content="列表视图" placement="top">
            <button :class="['toggle-btn', viewMode === 'list' ? 'active' : '']" @click="switchView('list')"><i
                class="el-icon-s-unfold"></i></button>
          </el-tooltip>
        </div>
        <right-toolbar :showSearch.sync="showSearch" :search="!isGhost" @queryTable="getList" />
      </div>
    </div>

    <!-- 批量选择操作栏（进入批量模式后显示） -->
    <div v-if="batchMode" class="batch-toolbar">
      <el-checkbox class="batch-check-all" :value="isAllSelected" :indeterminate="isIndeterminate"
        @change="toggleSelectAll">全选</el-checkbox>
      <span class="batch-toolbar-text">已选择 {{ selectedIds.length }} 个文件</span>
      <template v-if="batchAction === null">
        <el-button type="primary" size="mini" icon="el-icon-download" @click="batchDownload">下载</el-button>
        <el-button type="danger" size="mini" icon="el-icon-delete" @click="batchRemove">删除</el-button>
      </template>
      <template v-else>
        <el-button type="primary" size="mini" icon="el-icon-check" @click="confirmBatch">{{ batchAction === 'download' ?
          '确认下载' : '确认删除' }}</el-button>
      </template>
      <el-button size="mini" icon="el-icon-close" @click="exitBatchMode">取消</el-button>
    </div>

    <!-- 文件列表 - 网格视图 -->
    <div v-if="viewMode === 'grid'" class="virtual-scroll" ref="scrollContainer" @scroll="onScroll" v-loading="loading">
      <div v-if="fileList.length === 0 && !loading" class="empty-state">
        <i class="el-icon-folder-opened"></i>
        <p>暂无文件</p>
      </div>
      <div v-else class="virtual-scroll-inner" :style="{ height: gridTotalHeight + 'px' }">
        <div class="file-grid virtual-scroll-content"
          :style="{ gridTemplateColumns: 'repeat(' + gridColumns + ', 1fr)', transform: 'translateY(' + gridOffsetY + 'px)' }">
          <div v-for="item in gridVisibleItems" :key="item.fileId"
            :class="['file-card', { 'is-folder': item.isFolder === '1', 'is-invalid': item.deleteFlag === '1' }]"
            @click="item.isFolder === '1' && enterDirectory(item)">
            <el-checkbox v-if="batchMode" class="file-checkbox" :value="selectedIds.includes(item.fileId)"
              @change="toggleSelect(item)" @click.native.stop></el-checkbox>
            <div class="card-icon">
              <i :class="item.isFolder === '1' ? 'el-icon-folder' : getFileIcon(item.fileType)"
                :style="item.isFolder === '1' ? 'color:#FFC107' : getFileIconColor(item.fileType)"></i>
            </div>
            <div class="card-body">
              <div v-if="item.projectName" class="card-project">
                <i class="el-icon-s-grid"></i> {{ item.projectName }}
              </div>
              <!-- 需求编号：归档后生成，未归档不显示 -->
              <el-tooltip v-if="item.reqCode" :content="item.reqCode" placement="top" :open-delay="100">
                <div class="card-reqcode">{{ item.reqCode }}</div>
              </el-tooltip>
              <el-tooltip :content="item.currentVersionOriginalName || item.fileName" placement="top" :open-delay="100">
                <div class="card-name">{{ item.currentVersionOriginalName || item.fileName }}</div>
              </el-tooltip>
              <div class="card-meta">
                <el-tag v-if="item.isFolder === '1'" type="warning" size="mini" effect="light">文件夹</el-tag>
                <el-tag v-else :type="getFileTypeTagType(item.fileType)" size="mini" effect="light">{{
                  item.fileType || '未知'
                }}
                </el-tag>
                <!-- 标签整体加 tooltip：停留 100ms 显示全部标签全文，避免被截断看不到 -->
                <el-tooltip v-if="item.tags && item.tags.length" :content="getAllTagText(item.tags)" placement="top"
                  :open-delay="100">
                  <span class="card-tag-cell">
                    <el-tag v-for="(t, ti) in getVisibleTags(item.tags)" :key="'t' + ti" size="mini" effect="plain"
                      style="margin-left:4px">{{ t }}</el-tag>
                    <el-tag v-if="getMoreTagCount(item.tags) > 0" size="mini" effect="plain"
                      style="margin-left:4px;cursor:pointer">+{{ getMoreTagCount(item.tags) }}</el-tag>
                  </span>
                </el-tooltip>
                <span v-if="item.isFolder !== '1'" class="meta-size">{{ formatFileSize(item.fileSize) }}</span>
              </div>
              <div class="card-info">
                <span class="info-item"><i class="el-icon-user"></i>
                  <el-tooltip :content="uploaderText(item)" placement="top"
                    :open-delay="300">
                    <span>{{ uploaderText(item) }}</span>
                  </el-tooltip>
                </span>
                <span class="info-item"><i class="el-icon-time"></i> {{ uploadTimeText(item) }}</span>
              </div>
            </div>
            <div class="card-footer">
              <div class="card-stats">
                <!--            <span v-if="item.isFolder !== '1'" class="stat-item"><i class="el-icon-download"></i> {{ item.downloadCount || 0 }}</span>-->
                <el-tag v-if="item.deleteFlag === '1'" type="danger" size="mini" effect="dark">已作废</el-tag>
                <el-tag v-else-if="item.hasPendingAudit === '1'" type="info" size="mini" effect="dark">作废申请中</el-tag>
                <el-tag v-else-if="item.currentVersionDeleteFlag === '1'" type="warning" size="mini" effect="dark">
                  最新版本已作废
                </el-tag>
                <el-tag v-else type="success" size="mini" effect="dark">最新版本可下载</el-tag>
              </div>
              <div class="card-actions" v-if="item.isFolder !== '1'">
                <el-tooltip content="下载" placement="top">
                  <button class="action-btn" @click.stop="handleDownload(item)"
                    :disabled="item.deleteFlag === '1' || item.currentVersionDeleteFlag === '1'"
                    v-hasPermi="['system:file:download']"><i class="el-icon-download"></i></button>
                </el-tooltip>
                <el-tooltip content="版本" placement="top">
                  <button class="action-btn" @click.stop="handleVersion(item)" :disabled="item.deleteFlag === '1'"
                    v-hasPermi="['system:file:version:list']"><i class="el-icon-copy-document"></i></button>
                </el-tooltip>
                <el-dropdown trigger="click" @command="handleFileMore($event, item)"
                  v-hasPermi="['system:file:list']">
                  <button class="action-btn" title="更多操作" @click.stop><i class="el-icon-more"></i></button>
                  <el-dropdown-menu slot="dropdown">
                    <el-dropdown-item command="timeline">时间线</el-dropdown-item>
                    <el-dropdown-item command="move" :disabled="item.deleteFlag === '1'"
                      v-hasPermi="['system:file:move']">修改路径</el-dropdown-item>
                    <el-dropdown-item command="tag" :disabled="item.deleteFlag === '1'"
                      v-hasPermi="['system:file:tag']">设置标签</el-dropdown-item>
                  </el-dropdown-menu>
                </el-dropdown>
                <el-tooltip v-if="item.deleteFlag !== '1'" content="作废" placement="top">
                  <button class="action-btn danger" @click.stop="handleInvalid(item)"
                    :disabled="item.hasPendingAudit === '1'"
                    v-hasPermi="['system:file:invalid']"><i class="el-icon-lock"></i></button>
                </el-tooltip>
                <el-tooltip v-else content="取消作废" placement="top">
                  <button class="action-btn success" @click.stop="handleRestore(item)"
                    v-hasPermi="['system:file:invalid']"><i class="el-icon-unlock"></i></button>
                </el-tooltip>
                <el-tooltip content="删除" placement="top">
                  <button class="action-btn danger" @click.stop="handleDelete(item)"
                    :disabled="!canRemoveFile(item)"
                    v-hasPermi="['system:file:remove']"><i class="el-icon-delete"></i></button>
                </el-tooltip>
              </div>
              <div class="card-actions" v-else>
                <el-tooltip content="下载" placement="top">
                  <button class="action-btn" @click.stop="handleDownload(item)" v-hasPermi="['system:file:download']"><i
                      class="el-icon-download"></i></button>
                </el-tooltip>
                <el-tooltip content="设置标签" placement="top">
                  <button class="action-btn" @click.stop="handleSetTags(item)" :disabled="item.deleteFlag === '1'"
                    v-hasPermi="['system:file:tag']"><i class="el-icon-price-tag"></i></button>
                </el-tooltip>
                <el-tooltip content="删除文件夹" placement="top">
                  <button class="action-btn danger" @click.stop="handleDeleteFolder(item)"
                    v-hasPermi="['system:file:remove']"><i class="el-icon-delete"></i></button>
                </el-tooltip>
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>

    <!-- 文件列表 - 列表视图 -->
    <div v-if="viewMode === 'list'" class="virtual-scroll" ref="scrollContainer" @scroll="onScroll" v-loading="loading">
      <div v-if="fileList.length === 0 && !loading" class="empty-state">
        <i class="el-icon-folder-opened"></i>
        <p>暂无文件</p>
      </div>
      <div v-else class="virtual-scroll-inner" :style="{ height: listTotalHeight + 'px' }">
        <div class="file-list-view virtual-scroll-content" :style="{ transform: 'translateY(' + listOffsetY + 'px)' }">
          <div v-for="item in listVisibleItems" :key="item.fileId"
            :class="['list-row', { 'is-folder': item.isFolder === '1', 'is-invalid': item.deleteFlag === '1' }]"
            @click="item.isFolder === '1' && enterDirectory(item)">
            <div v-if="batchMode" class="list-checkbox">
              <el-checkbox :value="selectedIds.includes(item.fileId)" @change="toggleSelect(item)"
                @click.native.stop></el-checkbox>
            </div>
            <!-- 需求编号：归档后生成（REQ-yyyyMMdd-0001），未归档显示 -- -->
            <el-tooltip :content="item.reqCode || '未归档（暂无需求编号）'" placement="top" :open-delay="100">
              <div class="list-reqcode">{{ item.reqCode || '--' }}</div>
            </el-tooltip>
            <div class="list-project">{{ item.projectName || '--' }}</div>
            <div class="list-icon">
              <i :class="item.isFolder === '1' ? 'el-icon-folder' : getFileIcon(item.fileType)"
                :style="item.isFolder === '1' ? 'color:#FFC107' : getFileIconColor(item.fileType)"></i>
            </div>
            <div class="list-name">
              <el-tooltip :content="item.currentVersionOriginalName || item.fileName" placement="top" :open-delay="100">
                <span class="file-name-text">{{ item.currentVersionOriginalName || item.fileName }}</span>
              </el-tooltip>
              <el-tag v-if="item.isFolder === '1'" type="warning" size="mini" effect="light" style="margin-left:8px">
                文件夹
              </el-tag>
              <el-tag v-else :type="getFileTypeTagType(item.fileType)" size="mini" effect="light"
                style="margin-left:8px">
                {{ item.fileType || '未知' }}
              </el-tag>
              <!-- 标签整体加 tooltip：停留 100ms 显示全部标签全文，避免被截断看不到 -->
              <el-tooltip v-if="item.tags && item.tags.length" :content="getAllTagText(item.tags)" placement="top"
                :open-delay="100">
                <span class="list-tag-cell">
                  <el-tag v-for="(t, ti) in getVisibleTags(item.tags)" :key="'t' + ti" size="mini" effect="plain"
                    style="margin-left:4px">{{ t }}</el-tag>
                  <el-tag v-if="getMoreTagCount(item.tags) > 0" size="mini" effect="plain"
                    style="margin-left:4px;cursor:pointer">+{{ getMoreTagCount(item.tags) }}</el-tag>
                </span>
              </el-tooltip>
            </div>
            <div class="list-size">{{ item.isFolder === '1' ? '--' : formatFileSize(item.fileSize) }}</div>
            <div class="list-user">
              <el-tooltip :content="uploaderText(item)" placement="top"
                :open-delay="300">
                <span>{{ uploaderText(item) }}</span>
              </el-tooltip>
            </div>
            <div class="list-time">{{ uploadTimeText(item) }}</div>
            <!--        <div class="list-downloads"><i class="el-icon-download"></i> {{ item.downloadCount || 0 }}</div>-->
            <div class="list-actions" v-if="item.isFolder !== '1'">
              <el-button size="mini" type="text" icon="el-icon-download" @click.stop="handleDownload(item)"
                v-hasPermi="['system:file:download']"
                :disabled="item.deleteFlag === '1' || item.currentVersionDeleteFlag === '1'">下载
              </el-button>
              <el-dropdown trigger="click" @command="handleFileMore($event, item)"
                v-hasPermi="['system:file:list']">
                <el-button size="mini" type="text" icon="el-icon-more" @click.stop>更多</el-button>
                <el-dropdown-menu slot="dropdown">
                  <el-dropdown-item command="timeline">时间线</el-dropdown-item>
                  <el-dropdown-item command="version" :disabled="item.deleteFlag === '1'"
                    v-hasPermi="['system:file:version:list']">版本</el-dropdown-item>
                  <el-dropdown-item command="move" :disabled="item.deleteFlag === '1'"
                    v-hasPermi="['system:file:move']">修改路径</el-dropdown-item>
                  <el-dropdown-item command="tag" :disabled="item.deleteFlag === '1'"
                    v-hasPermi="['system:file:tag']">设置标签</el-dropdown-item>
                  <el-dropdown-item v-if="item.deleteFlag !== '1'" command="invalid"
                    :disabled="item.hasPendingAudit === '1'" v-hasPermi="['system:file:invalid']">作废</el-dropdown-item>
                  <el-dropdown-item v-else command="restore"
                    v-hasPermi="['system:file:invalid']">取消作废</el-dropdown-item>
                  <el-dropdown-item command="remove" :disabled="!canRemoveFile(item)" v-hasPermi="['system:file:remove']">删除</el-dropdown-item>
                </el-dropdown-menu>
              </el-dropdown>
            </div>
            <div class="list-actions" v-else>
              <el-button size="mini" type="text" icon="el-icon-download" @click.stop="handleDownload(item)"
                v-hasPermi="['system:file:download']">下载
              </el-button>
              <el-dropdown trigger="click" @command="handleFileMore($event, item)"
                v-hasPermi="['system:file:tag', 'system:file:remove']">
                <el-button size="mini" type="text" icon="el-icon-more" @click.stop>更多</el-button>
                <el-dropdown-menu slot="dropdown">
                  <el-dropdown-item command="tag" :disabled="item.deleteFlag === '1'"
                    v-hasPermi="['system:file:tag']">设置标签</el-dropdown-item>
                  <el-dropdown-item command="removeFolder" v-hasPermi="['system:file:remove']">删除</el-dropdown-item>
                </el-dropdown-menu>
              </el-dropdown>
            </div>
          </div>
        </div>
      </div>
    </div>

    <!-- 替换归档件已改为独立页面 /aux/replacereq，本页不再弹窗 -->

    <!-- 新建文件夹对话框 -->
    <el-dialog title="新建文件夹" :visible.sync="createFolderVisible" append-to-body
      :close-on-click-modal="false" custom-class="modern-dialog app-dialog">
      <el-form ref="createFolderForm" :model="folderForm" label-width="100px">
        <el-form-item label="当前目录">
          <span style="color: #606266">{{ currentPath }}</span>
        </el-form-item>
        <el-form-item v-if="!currentDirId" label="业务类型" required>
          <el-select v-model="folderForm.tags" multiple collapse-tags placeholder="请选择" clearable style="width:100%">
            <el-option v-for="d in dict.type.sys_business_type" :key="d.value" :label="d.label" :value="d.value" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="!currentDirId" label="项目名称" required>
          <el-input v-model="folderForm.projectName" placeholder="请输入" />
        </el-form-item>
        <el-form-item label="文件夹名称" prop="folderName" required>
          <el-input v-model="folderForm.folderName" placeholder="请输入文件夹名称" maxlength="100" show-word-limit />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="folderForm.remark" type="textarea" :rows="2" maxlength="1000" show-word-limit />
        </el-form-item>
      </el-form>
      <div slot="footer">
        <el-button type="primary" icon="el-icon-folder-add" :disabled="creatingFolder" @click="submitCreateFolder">确定
        </el-button>
        <el-button @click="createFolderVisible = false" icon="el-icon-close">取消</el-button>
      </div>
    </el-dialog>

    <!-- 上传文件对话框 -->
    <el-dialog title="上传文件" :visible.sync="singleUploadVisible" append-to-body
      :close-on-click-modal="false" @close="beforeCloseSingleUploadDialog" custom-class="modern-dialog app-dialog">
      <el-form ref="singleUploadForm" :model="singleFileForm" label-width="100px">
        <el-form-item v-if="!currentDirId" label="业务类型" >
          <el-select v-model="singleFileForm.tags" multiple collapse-tags placeholder="请选择">
            <el-option v-for="d in dict.type.sys_business_type" :key="d.value" :label="d.label" :value="d.value" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="!currentDirId" label="项目名称">
          <el-input v-model="singleFileForm.projectName" placeholder="请输入" />
        </el-form-item>
        <el-form-item v-else label="当前目录">
          <span style="color: #606266">{{ currentPath }}</span>
        </el-form-item>
        <el-form-item label="选择文件" required>
          <el-button type="primary" plain icon="el-icon-document" @click="openSingleFileChooser">选择文件</el-button>
          <input ref="singleFileInput" type="file" style="display:none" @change="onSingleFileSelected" />
          <div v-if="selectedFile"
            style="margin-top:8px;display:flex;align-items:center;gap:8px;font-size:13px;color:#606266;">
            <i class="el-icon-document" style="color:#409EFF;"></i>
            <span style="overflow:hidden;text-overflow:ellipsis;white-space:nowrap;max-width:180px;">{{
              selectedFile.name
            }}</span>
            <span style="color:#909399;">{{ formatFileSize(selectedFile.size) }}</span>
            <i class="el-icon-circle-close" style="color:#F56C6C;cursor:pointer;" @click="clearSelectedFile"></i>
          </div>
        </el-form-item>
        <el-form-item label="新文件名" v-if="selectedFile" required>
          <el-input v-model="singleNewBaseName" placeholder="请输入新文件名（不含扩展名）">
            <template slot="append">{{ getSingleFileExt() }}</template>
          </el-input>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="singleFileForm.remark" type="textarea" :rows="2" maxlength="1000" show-word-limit />
        </el-form-item>
      </el-form>
      <div slot="footer">
        <el-button type="primary" icon="el-icon-upload" :disabled="!selectedFile || uploading"
          @click="confirmSingleUpload">确认上传
        </el-button>
        <el-button @click="singleUploadVisible = false" icon="el-icon-close">取消</el-button>
      </div>
    </el-dialog>

    <!-- 上传主对话框 -->
    <el-dialog :title="stripTopLevel ? '批量上传' : '上传文件夹'" :visible.sync="uploadVisible" append-to-body
      :close-on-click-modal="false" @close="beforeCloseUploadDialog" custom-class="modern-dialog app-dialog">
      <el-form ref="uploadForm" :model="folderFormData" label-width="100px">
        <el-form-item label="当前目录">
          <span style="color: #606266">{{ currentPath }}</span>
        </el-form-item>
        <el-form-item label="业务类型">
          <el-select v-model="folderFormData.tags" multiple collapse-tags placeholder="请选择">
            <el-option v-for="d in dict.type.sys_business_type" :key="d.value" :label="d.label" :value="d.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="项目名称">
          <el-input v-model="folderFormData.projectName" placeholder="请输入" />
        </el-form-item>
        <el-form-item label="选择方式">
          <el-button type="primary" plain icon="el-icon-folder-opened" @click="openFolderChooser">选择文件夹</el-button>
          <input ref="folderInput" type="file" style="display:none" webkitdirectory directory multiple
            @change="onFolderSelected" />
        </el-form-item>
        <el-form-item label="目录结构" v-if="folderTree.length">
          <el-tree :data="folderTree" node-key="path" default-expand-all class="dir-tree">
            <template slot-scope="{ data }">
              <span class="dir-tree-node">
                <i class="el-icon-folder" style="color:#FFC107;margin-right:4px;"></i>
                <el-input v-model="data.newName" size="mini" class="dir-tree-input" placeholder="目录名" />
              </span>
            </template>
          </el-tree>
        </el-form-item>
        <el-table v-if="selectedFolderFiles.length" :data="selectedFolderFiles" size="mini" max-height="180">
          <el-table-column label="路径" show-overflow-tooltip>
            <template slot-scope="s">{{ getFileNewDir(s.row) ? '/' + getFileNewDir(s.row) : '(根目录)' }}</template>
          </el-table-column>
          <el-table-column label="文件名">
            <template slot-scope="s">
              <el-input v-model="s.row.newBaseName" size="mini" placeholder="文件名" />
              <span v-if="s.row.ext" style="margin-left:4px;color:#909399;">.{{ s.row.ext }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="size" label="大小" width="90">
            <template slot-scope="s">{{ formatFileSize(s.row.size) }}</template>
          </el-table-column>
        </el-table>
        <el-form-item label="备注">
          <el-input v-model="folderFormData.remark" type="textarea" :rows="2" maxlength="1000" show-word-limit />
        </el-form-item>
      </el-form>
      <div slot="footer">
        <el-button type="success" icon="el-icon-upload" :disabled="!selectedFolderFiles.length || uploading"
          @click="confirmFolderUpload">确认上传
        </el-button>
        <el-button @click="uploadVisible = false" icon="el-icon-close">取消</el-button>
      </div>
    </el-dialog>

    <!-- 修改路径对话框 -->
    <el-dialog title="修改路径" :visible.sync="moveDialogVisible" append-to-body :close-on-click-modal="false"
      custom-class="modern-dialog app-dialog">
      <el-form label-width="90px">
        <el-form-item label="文件名称">
          <span style="color:#606266">{{ moveForm.fileName }}</span>
        </el-form-item>
        <el-form-item label="当前路径">
          <span style="color:#909399">{{ moveForm.currentPath }}</span>
        </el-form-item>
        <el-form-item label="目标路径" required>
          <!--
            带模糊匹配的输入框：输关键词出候选，选中即填入完整路径；
            也可以不选候选直接敲新路径 —— 与改造前的自由输入行为一致。
          -->
          <el-autocomplete
            v-model="moveForm.targetPath"
            :fetch-suggestions="queryTargetPath"
            placeholder="输入关键词检索目录，或直接写 /项目A/业务1/"
            style="width:100%"
            clearable
            :trigger-on-focus="false"
            popper-class="path-autocomplete-popper"
            @select="onTargetPathPick">
            <template slot-scope="{ item }">
              <span class="path-opt">{{ item.value }}</span>
            </template>
          </el-autocomplete>
        </el-form-item>
      </el-form>
      <div slot="footer">
        <el-button type="primary" icon="el-icon-check" :loading="moveLoading" @click="submitMove">确定</el-button>
        <el-button @click="moveDialogVisible = false" icon="el-icon-close">取消</el-button>
      </div>
    </el-dialog>

    <!-- 设置标签对话框 -->
    <el-dialog title="设置标签" :visible.sync="tagDialogVisible" append-to-body :close-on-click-modal="false"
      custom-class="modern-dialog app-dialog">
      <el-form label-width="90px">
        <el-form-item label="标签" required>
          <el-select v-model="tagForm.tags" multiple placeholder="请选择标签" style="width:100%">
            <el-option v-for="d in dict.type.sys_business_type" :key="d.value" :label="d.label" :value="d.value" />
          </el-select>
        </el-form-item>
      </el-form>
      <div slot="footer">
        <el-button type="primary" icon="el-icon-check" :loading="tagLoading" @click="submitSetTags">确定</el-button>
        <el-button @click="tagDialogVisible = false" icon="el-icon-close">取消</el-button>
      </div>
    </el-dialog>

    <!-- 版本管理 -->
    <el-dialog :title="versionTitle" :visible.sync="versionVisible" append-to-body
      :close-on-click-modal="false" custom-class="modern-dialog version-dialog app-dialog"
      @close="handleVersionDialogClose">
      <div class="version-header">
        <div class="version-file-info">
          <i class="el-icon-document" style="font-size:28px;color:#409EFF;margin-right:12px"></i>
          <div>
            <div class="version-file-name">{{ versionDisplayFileName }}</div>
            <div class="version-file-meta">共 {{ versionList.length }} 个版本</div>
          </div>
        </div>
        <el-button type="primary" size="small" icon="el-icon-plus" @click="handleAddVersion"
          :disabled="isArchivedLocked(currentFile) && !canSubmitNewVersion(currentFile)"
          v-hasPermi="['system:file:version']">上传新版本
        </el-button>
      </div>
      <div class="version-timeline">
        <div v-for="(v, idx) in versionList" :key="v.versionId"
          :class="['version-card', { 'is-current': v.isCurrent === '1', 'is-invalid': v.deleteFlag === '1' }]">
          <div class="version-dot-wrap">
            <div
              :class="['version-dot', v.isCurrent === '1' ? 'current' : (v.deleteFlag === '1' ? 'invalid' : 'normal')]">
            </div>
            <div v-if="idx < versionList.length - 1" class="version-line"></div>
          </div>
          <div class="version-content">
            <div class="version-content-header">
              <div class="version-tags">
                <el-tag v-if="v.isCurrent === '1'" type="success" size="mini" effect="dark">当前版本</el-tag>
                <el-tag v-if="v.deleteFlag === '1'" type="danger" size="mini" effect="dark">已作废</el-tag>
                <!-- 版本审核状态。仅展示非「已归档」的 -->
                <el-tag v-if="v.auditStatus && v.auditStatus !== '40'" size="mini" effect="dark"
                  :type="versionStatusType(v.auditStatus)">{{ versionStatusLabel(v.auditStatus) }}</el-tag>
                <el-tag size="mini" effect="plain" type="info">v{{ v.versionNumber }}</el-tag>
                <el-tag v-for="(t, ti) in getVisibleTags(v.tags)" :key="'vt' + ti" size="mini" effect="plain"
                  type="warning" style="margin-left:4px">{{ t }}</el-tag>
                <el-tooltip v-if="getMoreTagCount(v.tags) > 0" :content="getAllTagText(v.tags)" placement="top">
                  <el-tag size="mini" effect="plain" type="warning" style="margin-left:4px;cursor:pointer">+{{
                    getMoreTagCount(v.tags) }}</el-tag>
                </el-tooltip>
              </div>
              <div class="version-actions">
                <el-button size="mini" type="text" icon="el-icon-download" @click="handleDownloadVersion(v)"
                  v-hasPermi="['system:file:version:download']" :disabled="v.deleteFlag === '1'">下载
                </el-button>
                <el-button size="mini" type="text" icon="el-icon-price-tag" @click="handleSetVersionTags(v)"
                  v-hasPermi="['system:file:tag']" :disabled="v.deleteFlag === '1'">设置标签
                </el-button>
                <el-button size="mini" type="text" icon="el-icon-check" @click="handleSetCurrentVersion(v)"
                  v-hasPermi="['system:file:version:set']"
                  :disabled="v.isCurrent === '1' || v.deleteFlag === '1' || isArchivedLocked(currentFile)">
                  设为当前
                </el-button>
                <el-button size="mini" type="text" icon="el-icon-lock" @click="handleInvalidVersion(v)"
                  v-hasPermi="['system:file:version:invalid']"
                  :disabled="v.deleteFlag === '1' || isArchivedLocked(currentFile)" style="color:#F56C6C">作废
                </el-button>
                <el-button size="mini" type="text" icon="el-icon-unlock" @click="handleRestoreVersion(v)"
                  v-hasPermi="['system:file:version:restore']"
                  :disabled="v.deleteFlag !== '1' || isArchivedLocked(currentFile)"
                  style="color:#67C23A">取消作废
                </el-button>
                <el-button size="mini" type="text" icon="el-icon-delete" @click="handleDeleteVersion(v)"
                  v-hasPermi="['system:file:version:remove']" :disabled="isArchivedLocked(currentFile)" style="color:#E74C3C">删除
                </el-button>
              </div>
            </div>
            <div class="version-divider"></div>
            <div v-if="v.fileName" class="version-file-name-row">
              <i class="el-icon-document"></i>
              <span>{{ v.fileName }}</span>
            </div>
            <div class="version-meta-row">
              <span class="meta-item"><i class="el-icon-user"></i> {{ v.createBy || '--' }}</span>
              <span class="version-meta-sep">|</span>
              <span class="meta-item"><i class="el-icon-folder-opened"></i> {{ formatFileSize(v.fileSize) }}</span>
              <span class="version-meta-sep">|</span>
              <span class="meta-item"><i class="el-icon-download"></i> {{ v.downloadCount || 0 }} 次下载</span>
              <span class="version-meta-sep">|</span>
              <span class="meta-item"><i class="el-icon-time"></i> {{ v.createTime }}</span>
            </div>
          </div>
        </div>
      </div>
    </el-dialog>

    <!-- 上传新版本 -->
    <el-dialog title="上传新版本" :visible.sync="addVersionVisible" append-to-body
      :close-on-click-modal="false" custom-class="modern-dialog app-dialog">
      <el-form ref="versionForm" :model="versionForm" label-width="100px">
        <el-form-item label="文件">
          <el-upload ref="versionUpload" :action="versionUploadUrl" :headers="{ Authorization: getToken() }"
            :data="versionForm" :limit="1" :file-list="versionFileList" :on-success="handleVersionUploadSuccess"
            :before-upload="beforeVersionUpload" :on-change="handleVersionFileChange" :auto-upload="false" drag>
            <i class="el-icon-upload" />
            <div class="el-upload__text">将文件拖到此处，或<em>点击上传</em></div>
          </el-upload>
        </el-form-item>
        <el-form-item label="标签">
          <el-select v-model="versionForm.tags" multiple collapse-tags placeholder="请选择标签" style="width:100%"
            clearable>
            <el-option v-for="d in dict.type.sys_business_type" :key="d.value" :label="d.label" :value="d.value" />
          </el-select>
        </el-form-item>
      </el-form>
      <div slot="footer">
        <el-button type="primary" @click="submitVersionUpload" :disabled="uploading" icon="el-icon-upload2">上传
        </el-button>
        <el-button @click="addVersionVisible = false" icon="el-icon-close">取消</el-button>
      </div>
    </el-dialog>

    <!-- 作废审核申请 -->
    <el-dialog :title="auditType === 'version' ? '版本作废审核申请' : '文件作废审核申请'" :visible.sync="auditDialogVisible" append-to-body :close-on-click-modal="false" custom-class="modern-dialog app-dialog">
      <el-form :model="auditForm" label-width="100px">
        <el-form-item label="文件名称">
          <el-input :value="auditForm.fileName" disabled />
        </el-form-item>
        <el-form-item label="项目名称">
          <el-input :value="auditForm.projectName" disabled />
        </el-form-item>
        <el-form-item label="版本号">
          <el-input :value="auditForm.versionNumber" disabled />
        </el-form-item>
        <el-form-item label="审核人员" required>
          <el-select v-model="auditForm.auditUserId" placeholder="请选择审核人员" filterable @change="handleAuditUserChange">
            <el-option v-for="user in auditUsers" :key="user.userId" :label="user.nickName + ' (' + user.userName + ')'"
              :value="user.userId" />
          </el-select>
        </el-form-item>
        <el-form-item label="申请理由">
          <el-input v-model="auditForm.applyReason" type="textarea" :rows="3" placeholder="请输入作废理由（可选）" maxlength="1000"
            show-word-limit />
        </el-form-item>
      </el-form>
      <div slot="footer">
        <el-button type="primary" @click="submitAudit" icon="el-icon-check">提交申请</el-button>
        <el-button @click="cancelAudit" icon="el-icon-close">取消</el-button>
      </div>
    </el-dialog>

    <!--
      需求时间线（项目下载页）。
      与审核中心的区别：这里传 scope=public，后端只下发上传/归档日志 + 审核记录，
      派发/返工/完成等内部动作不下发 —— 这是服务端保证，不是前端隐藏。
    -->
    <el-dialog custom-class="app-dialog" title="需求时间线" :visible.sync="timelineVisible" append-to-body>
      <div v-loading="timelineLoading" class="timeline-wrap">
        <div v-if="!timelineItems.length && !timelineLoading" class="timeline-empty">暂无记录</div>
        <el-timeline v-else>
          <el-timeline-item v-for="(item, idx) in timelineItems" :key="idx"
            :timestamp="item.time" :type="item.type" placement="top">
            <div class="timeline-title">{{ item.title }}</div>
            <div v-if="item.detail" class="timeline-detail">{{ item.detail }}</div>
            <div v-if="item.operator" class="timeline-operator">操作人：{{ item.operator }}</div>
          </el-timeline-item>
        </el-timeline>
      </div>
    </el-dialog>
  </div>
</template>


<script>
import {
  listFile,
  uploadBatchFiles,
  uploadBatchFilesInDirectory,
  getFileVersionList,
  setCurrentVersion,
  delFile,
  delFolder,
  createFolder,
  delFileVersion,
  downloadFile,
  downloadVersionFile,
  addAudit,
  getAuditUsers,
  restoreFile,
  restoreFileVersion,
  moveFile,
  getFileTags,
  listDirTree,
  setFileTags,
  setVersionTags,
  downloadBatchFiles,
  batchRemoveFile
} from '@/api/fileversion/file'
import { operTypeLabel } from '@/utils/fileversion/operType'
import { getReqTimeline } from '@/api/fileversion/reqcenter'
import { getToken } from '@/utils/auth'
import { checkPermi } from '@/utils/permission'
import { mapGetters } from 'vuex'

// 大批量上传时按批次拆分请求：每批最多 100 个文件，
// 且每批总大小不超过 2GB（先到先切），避免超出 Tomcat/网关的单次请求默认限制
const UPLOAD_BATCH_MAX_COUNT = 50
const UPLOAD_BATCH_MAX_SIZE = 2 * 1024 * 1024 * 1024

/*
 * 「修改路径」目标路径候选的展示上限。
 * 不超过 35 条：多了反而要往下翻，不如把关键词敲具体一些。
 */
const PATH_SUGGEST_MAX = 35
const PATH_SUGGEST_EMPTY = 20   // 未输入关键词时列这么多，方便直接浏览

// 虚拟滚动相关常量（去掉分页后，只渲染可视区域内的项）
const LIST_ROW_HEIGHT = 52      // 列表视图每行高度（px，需与 .list-row 实际高度一致）
const GRID_CARD_HEIGHT = 260    // 网格视图卡片固定高度（px，需与 .file-card 固定高度一致）
const GRID_GAP = 16             // 网格卡片间距（px）
const VIRTUAL_OVERSCAN = 8      // 虚拟滚动上下缓冲行数

export default {
  name: 'File',
  dicts: ['sys_business_type'],
  data() {
    return {
      loading: true,
      total: 0,
      fileList: [],
      versionList: [],
      showSearch: true,
      currentPath: '/',
      currentDirId: null,
      currentFolderInfo: {},
      dirStack: [], // 目录栈：记录每层目录的 { fileId, tags, projectName }，用于返回上级/面包屑跳转时恢复自动填充信息
      breadcrumb: [],
      viewMode: 'list', // grid | list
      // 虚拟滚动（去掉分页后，只渲染可视区域内的项）
      scrollTop: 0,
      viewportHeight: 600,
      gridColumns: 4,
      queryParams: {
        pageNum: 1,
        pageSize: 10,
        fileName: null,
        // hideInvalid 由 getList 按角色写入：管理员不传，其他角色传 '1'
        params: { parentPath: '/' }
      },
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
      createFolderVisible: false,
      versionVisible: false,
      versionDialogDirty: false, // 版本弹窗内是否发生过会改变主列表展示的变更
      addVersionVisible: false,
      folderForm: { folderName: null, remark: null, tags: [], projectName: null },
      currentFile: {},
      versionForm: { fileId: null, versionName: null, versionDesc: null, tags: [] },
      versionFileList: [],
      versionUploadUrl: process.env.VUE_APP_BASE_API + '/system/file/upload/version',
      selectedFolderFiles: [],
      folderTree: [],
      dirNodes: {},
      folderFormData: { tags: [], projectName: null, remark: null },
      stripTopLevel: false, // 批量上传：是否剥去所选文件夹的第一层目录
      singleFileForm: { tags: [], projectName: null, remark: null },
      selectedFile: null,
      singleNewBaseName: '',
      uploading: false,
      moveDialogVisible: false,
      moveForm: { fileId: null, fileName: null, currentPath: null, targetPath: null },
      moveLoading: false,
      /* 目标路径的候选目录（懒加载一次）；每项形如 { value: '/A/B/' } */
      dirOptions: [],
      dirOptionsLoading: false,
      tagDialogVisible: false,
      tagForm: { fileId: null, versionId: null, tags: [] },
      tagLoading: false,
      creatingFolder: false,
      loadingUsers: false,
      currentUserName: '',
      auditUsers: [],
      auditDialogVisible: false,
      auditForm: {
        fileId: '',
        versionId: '',
        fileName: '',
        auditUserId: '',
        auditUserName: '',
        auditUserNickName: '',
        applyReason: ''
      },
      auditType: 'file',
      // 批量选择模式（仅在选择批量下载/删除时显示复选框）
      batchMode: false,
      batchAction: null, // 'download' | 'remove'
      selectedIds: [],
      removing: false, // 删除进行中：防止用户等待时重复点击删除导致并发死锁
      // 需求时间线（项目下载页）：
      // 只展示上传/审核/归档，由后端 scope=public 保证（不是前端过滤）
      timelineVisible: false,
      timelineLoading: false,
      timelineItems: []
    }
  },
  computed: {
    ...mapGetters(['roles', 'name']),
    // 版本管理弹窗展示的文件名：取当前版本（is_current = 1）的原始文件名，无则回退文件表文件名，
    // 与列表页展示（fv.original_name）保持一致
    versionDisplayFileName() {
      const list = this.versionList || [];
      const current = list.find(v => v.isCurrent === '1');
      if (current && current.originalName) {
        return current.originalName;
      }
      return this.currentFile.fileName || '';
    },
    versionTitle() {
      const name = this.versionDisplayFileName;
      return name ? name + ' - 版本管理' : '版本管理';
    },
    // 是否为普通用户(ghost)：游客身份只读，隐藏筛选栏与搜索开关
    isGhost() {
      return Array.isArray(this.roles) && this.roles.includes('ghost');
    },
    /** 是否管理员：管理员看得到已作废需求表，其他角色看不到 */
    isAdmin() {
      return Array.isArray(this.roles) && this.roles.includes('admin');
    },
    // 批量操作相关权限（用于“合并/不合并”判断）
    canBatchDownload() {
      return checkPermi(['system:file:batchDownload']);
    },
    canBatchRemove() {
      return checkPermi(['system:file:remove']);
    },
    // 批量选择模式：是否已全选当前目录下的所有文件/文件夹
    isAllSelected() {
      return this.fileList.length > 0 && this.selectedIds.length === this.fileList.length;
    },
    // 批量选择模式：部分选中（用于全选框半选态）
    isIndeterminate() {
      return this.selectedIds.length > 0 && this.selectedIds.length < this.fileList.length;
    },
    // ===== 虚拟滚动计算（列表视图：固定行高）=====
    listVisibleStart() {
      return Math.max(0, Math.floor(this.scrollTop / LIST_ROW_HEIGHT) - VIRTUAL_OVERSCAN);
    },
    listVisibleEnd() {
      return Math.min(this.fileList.length, Math.ceil((this.scrollTop + this.viewportHeight) / LIST_ROW_HEIGHT) + VIRTUAL_OVERSCAN);
    },
    listVisibleItems() {
      return this.fileList.slice(this.listVisibleStart, this.listVisibleEnd);
    },
    listTotalHeight() {
      return this.fileList.length * LIST_ROW_HEIGHT;
    },
    listOffsetY() {
      return this.listVisibleStart * LIST_ROW_HEIGHT;
    },
    // ===== 虚拟滚动计算（网格视图：固定卡片高度 + 固定列数）=====
    gridRowHeight() {
      return GRID_CARD_HEIGHT + GRID_GAP;
    },
    gridTotalRows() {
      return Math.ceil(this.fileList.length / this.gridColumns);
    },
    gridVisibleStartRow() {
      return Math.max(0, Math.floor(this.scrollTop / this.gridRowHeight) - VIRTUAL_OVERSCAN);
    },
    gridVisibleEndRow() {
      return Math.min(this.gridTotalRows, Math.ceil((this.scrollTop + this.viewportHeight) / this.gridRowHeight) + VIRTUAL_OVERSCAN);
    },
    gridVisibleItems() {
      return this.fileList.slice(this.gridVisibleStartRow * this.gridColumns, this.gridVisibleEndRow * this.gridColumns);
    },
    gridTotalHeight() {
      return this.gridTotalRows * this.gridRowHeight;
    },
    gridOffsetY() {
      return this.gridVisibleStartRow * this.gridRowHeight;
    }
  },
  created() {
    this.currentUserName = this.$store.state.user.name
    this.getList()
  },
  mounted() {
    this.updateViewport();
    this.updateGridColumns();
    window.addEventListener('resize', this.handleResize);
  },
  updated() {
    // 渲染态快照：只在关键值变化时打印，避免刷屏
    const sig = [this.viewMode, this.loading, this.fileList.length,
      this.listVisibleItems.length, this.gridVisibleItems.length,
      this.viewportHeight].join('|')
    if (sig === this.listRenderSig) return
    this.listRenderSig = sig
    console.log('[需求表] 渲染态', {
      viewMode: this.viewMode,
      loading: this.loading,
      fileList: this.fileList.length,
      listVisible: this.listVisibleItems.length,
      gridVisible: this.gridVisibleItems.length,
      viewportHeight: this.viewportHeight,
      scrollTop: this.scrollTop,
      listOffsetY: this.listOffsetY,
      gridOffsetY: this.gridOffsetY
    })
    if (this.fileList.length && !this.listRenderSigDumped) {
      this.listRenderSigDumped = true
      // 第一行样本：字段名与类型对不上时，页面会渲染成空白
      console.log('[需求表] 首行样本', JSON.stringify(this.fileList[0]))
    }
  },
  beforeDestroy() {
    window.removeEventListener('resize', this.handleResize);
  },
  methods: {
    getToken,
    // ===== 虚拟滚动 =====
    onScroll(e) {
      this.scrollTop = e.target.scrollTop;
    },
    updateViewport() {
      const el = this.$refs.scrollContainer;
      this.viewportHeight = el ? el.clientHeight : 600;
    },
    updateGridColumns() {
      const el = this.$refs.scrollContainer;
      if (!el) {
        this.gridColumns = 4;
        return;
      }
      const width = el.clientWidth - 32; // 减去容器左右 padding
      this.gridColumns = Math.max(1, Math.floor((width + GRID_GAP) / (260 + GRID_GAP)));
    },
    handleResize() {
      this.updateViewport();
      this.updateGridColumns();
    },
    switchView(mode) {
      this.viewMode = mode;
      this.scrollTop = 0;
      this.$nextTick(() => {
        this.updateViewport();
        this.updateGridColumns();
      });
    },
    getList(keepScroll) {
      // keepScroll：刷新后保持当前滚动位置（用于弹窗关闭等就地刷新场景），默认回到顶部
      const scrollContainer = keepScroll ? this.$refs.scrollContainer : null;
      const prevScrollTop = scrollContainer ? scrollContainer.scrollTop : 0;
      this.loading = true
      this.queryParams.params.parentPath = this.currentPath;
      // 已作废需求表：管理员不传 hideInvalid（照常展示），其他角色传 '1' 过滤
      this.queryParams.params.hideInvalid = this.isAdmin ? null : '1';
      const t0 = Date.now()
      console.log('[需求表] 发起查询', JSON.stringify(this.queryParams))
      listFile(this.queryParams).then(res => {
        const rows = (res && res.rows) || []
        console.log('[需求表] 返回', Date.now() - t0, 'ms, rows =', rows.length, 'total =', res && res.total)
        this.fileList = rows;
        this.total = (res && res.total) || rows.length;
        this.loading = false
        // 虚拟滚动：数据更新后回到顶部，并重算可视区高度/网格列数
        this.scrollTop = 0;
        this.$nextTick(() => {
          if (scrollContainer) {
            scrollContainer.scrollTop = prevScrollTop;
            this.scrollTop = prevScrollTop;
          }
          this.updateViewport();
          this.updateGridColumns();
        });
      }).catch(err => {
        console.error('[需求表] 查询失败', Date.now() - t0, 'ms', err)
        this.fileList = [];
        this.total = 0;
        this.loading = false
        this.$modal.msgError('需求表加载失败，请查看控制台日志')
      })
    },
    handleQuery() {
      this.queryParams.pageNum = 1;
      this.getList();
    },
    /**
     * 重置 = 清空筛选 + 回到根目录。getList 由 goToRoot 内部触发。
     */
    resetQuery() {
      this.resetForm('queryForm');
      this.clearSearchConditions();
      this.goToRoot();
    },
    clearSearchConditions() {
      this.queryParams.fileName = null;
    },
    getFileTypeTagType(type) {
      const m = {
        pdf: 'danger',
        doc: 'primary',
        docx: 'primary',
        xls: 'success',
        xlsx: 'success',
        ppt: 'warning',
        pptx: 'warning',
        jpg: 'info',
        jpeg: 'info',
        png: 'info',
        gif: 'info',
        zip: 'warning',
        rar: 'warning',
        txt: 'info'
      }
      return m[(type || '').toLowerCase()] || ''
    },
    formatFileSize(s) {
      if (!s) return '0 B';
      const k = 1024, m = ['B', 'KB', 'MB', 'GB'], i = Math.floor(Math.log(s) / Math.log(k));
      return (s / Math.pow(k, i)).toPrecision(3) + ' ' + m[i]
    },
    getFileIcon(t) {
      const m = {
        pdf: 'el-icon-document',
        doc: 'el-icon-document',
        docx: 'el-icon-document',
        xls: 'el-icon-document',
        xlsx: 'el-icon-document',
        ppt: 'el-icon-document',
        pptx: 'el-icon-document',
        txt: 'el-icon-document',
        jpg: 'el-icon-picture',
        jpeg: 'el-icon-picture',
        png: 'el-icon-picture',
        gif: 'el-icon-picture',
        zip: 'el-icon-box',
        rar: 'el-icon-box'
      }
      return m[(t || '').toLowerCase()] || 'el-icon-document'
    },
    getFileIconColor(t) {
      const m = {
        pdf: '#F56C6C',
        doc: '#409EFF',
        docx: '#409EFF',
        xls: '#67C23A',
        xlsx: '#67C23A',
        ppt: '#E6A23C',
        pptx: '#E6A23C',
        jpg: '#909399',
        jpeg: '#909399',
        png: '#909399',
        gif: '#909399',
        zip: '#E6A23C',
        rar: '#E6A23C',
        txt: '#909399'
      }
      return m[(t || '').toLowerCase()] || '#909399'
    },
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
    openCreateFolder() {
      this.createFolderVisible = true;
      this.creatingFolder = false;
      if (this.currentDirId) {
        this.folderForm = {
          folderName: null,
          remark: null,
          tags: this.currentFolderInfo.tags || [],
          projectName: this.currentFolderInfo.projectName
        };
      } else {
        this.folderForm = { folderName: null, remark: null, tags: [], projectName: null };
      }
      this.$nextTick(() => {
        if (this.$refs.createFolderForm) {
          this.$refs.createFolderForm.clearValidate();
        }
      });
    },
    submitCreateFolder() {
      const folderName = this.folderForm.folderName;
      if (!folderName || !folderName.trim()) {
        this.$message.error('请输入文件夹名称');
        return;
      }
      // 根目录新建文件夹时，业务类型与项目名称必填（子目录已自动继承当前目录）
      if (!this.currentDirId) {
        if (!this.folderForm.tags || !this.folderForm.tags.length) {
          this.$message.error('请选择业务类型');
          return;
        }
        if (!this.folderForm.projectName || !this.folderForm.projectName.trim()) {
          this.$message.error('请输入项目名称');
          return;
        }
      }
      this.creatingFolder = true;
      const data = {
        fileName: folderName.trim(),
        remark: this.folderForm.remark,
        parentId: this.currentDirId || 'root',
        tags: this.folderForm.tags || [],
        projectName: this.folderForm.projectName,
        params: { parentPath: this.currentPath }
      };
      createFolder(data).then(res => {
        if (res.code === 200) {
          this.$message.success('新建文件夹成功');
          this.createFolderVisible = false;
          this.getList();
        } else {
          this.$message.error(res.msg);
        }
      }).catch(() => {
        this.$message.error('新建文件夹失败');
      }).finally(() => {
        this.creatingFolder = false;
      });
    },
    openFolderChooser() {
      this.$refs.folderInput.click()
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
      this.$refs.singleFileInput.click();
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
    handleOpenTimeline(row) {
      this.timelineVisible = true
      this.timelineLoading = true
      this.timelineItems = []
      getReqTimeline(row.fileId, 'public').then(res => {
        this.timelineItems = this.buildTimeline(res.data || {})
      }).catch(() => {
        this.timelineItems = []
      }).finally(() => {
        this.timelineLoading = false
      })
    },
    /**
     * 合并两个来源为时间线。
     * checks 是结构化审核记录（含意见），logs 是通用操作流水。
     * scope=public 下后端只会给 checks + logs(upload/archive)，
     * 所以这里不处理派发节点。按时间倒序，与审核中心一致。
     */
    buildTimeline(data) {
      const items = []
      const checks = data.checks || []
      const logs = data.logs || []
      checks.forEach(c => {
        items.push({
          time: c.checkTime ? this.parseTime(c.checkTime, '{y}-{m}-{d} {h}:{i}') : '',
          sortKey: c.checkTime ? new Date(c.checkTime).getTime() : 0,
          type: c.checkResult === '2' ? 'danger' : 'success',
          title: c.checkResult === '2' ? '审核驳回' : '审核通过',
          detail: c.checkRemark || '',
          operator: c.checkByName || c.checkBy || ''
        })
      })
      logs.forEach(l => {
        items.push({
          time: l.operTime ? this.parseTime(l.operTime, '{y}-{m}-{d} {h}:{i}') : '',
          sortKey: l.operTime ? new Date(l.operTime).getTime() : 0,
          type: '',
          // oper_type 是英文标识（如 upload/archive），必须翻成中文再展示
          title: operTypeLabel(l.operType),
          detail: l.remark || '',
          operator: l.operUserNickName || l.operUserName || ''
        })
      })
      items.sort((a, b) => b.sortKey - a.sortKey)
      return items
    },
    handleDownload(row) {
      const downloadName = row.isFolder === '1' ? (row.fileName + '.zip') : row.fileName;
      downloadFile(row.fileId).then(res => {
        console.log('下载响应:', res);
        console.log('响应类型:', typeof res);
        console.log('res.data:', res.data);
        console.log('res.data类型:', res.data ? res.data.type : 'undefined');
        console.log('res.headers:', res.headers);

        // 如果res本身就是Blob（某些封装会直接返回data）
        if (res instanceof Blob) {
          // 后端错误时返回的是 JSON（content-type: application/json），识别后提示错误而非下载空文件
          if (res.type === 'application/json') {
            const reader = new FileReader();
            reader.onload = (e) => {
              try {
                const json = JSON.parse(e.target.result);
                this.$message.error(json.msg || '下载失败');
              } catch (err) {
                this.$message.error('下载失败');
              }
            };
            reader.readAsText(res);
            return;
          }
          this.downloadBlob(res, downloadName);
          return;
        }

        // 如果res.data是Blob
        if (res.data && res.data instanceof Blob) {
          // 检查是否是JSON错误响应
          if (res.data.type === 'application/json') {
            const reader = new FileReader();
            reader.onload = (e) => {
              try {
                const json = JSON.parse(e.target.result);
                this.$message.error(json.msg || '下载失败');
              } catch (e) {
                this.$message.error('下载失败');
              }
            };
            reader.readAsText(res.data);
            return;
          }
          this.downloadBlob(res.data, downloadName);
          return;
        }

        // 如果res.data是ArrayBuffer或Uint8Array
        if (res.data) {
          const blob = new Blob([res.data]);
          this.downloadBlob(blob, downloadName);
          return;
        }

        this.$message.error('未知的响应格式');
      }).catch(err => {
        // 错误提示已由响应拦截器统一弹出（它能解析出后端的具体原因），此处只记日志避免重复提示
        console.error('下载错误:', err);
      });
    },
    handleDownloadVersion(row) {
      downloadVersionFile(row.versionId).then(res => {
        // res 就是 Blob 对象
        if (res instanceof Blob) {
          // 检查是否是 JSON 错误响应
          if (res.type === 'application/json') {
            const reader = new FileReader();
            reader.onload = (e) => {
              try {
                const json = JSON.parse(e.target.result);
                this.$message.error(json.msg || '下载失败');
              } catch (e) {
                this.$message.error('下载失败');
              }
            };
            reader.readAsText(res);
            return;
          }

          // 获取文件名：优先使用版本自己的文件名，否则使用父级文件名
          const fileName = row.fileName || this.currentFile.fileName || '下载文件';
          this.downloadBlob(res, fileName);
        } else {
          this.$message.error('未知响应格式');
        }
      }).catch(err => {
        // 错误提示已由响应拦截器统一弹出，此处只记日志避免重复提示
        console.error('下载错误:', err);
      });
    },
    handleDownloadResponse(blob, name) {
      if (!blob) return;
      const reader = new FileReader();
      reader.onload = (e) => {
        try {
          const json = JSON.parse(e.target.result);
          if (json.code !== 200) {
            this.$message.error(json.msg || '下载失败');
            return;
          }
        } catch (e) {
        }
        this.downloadBlob(blob, name);
      };
      reader.onerror = () => {
        this.downloadBlob(blob, name);
      };
      reader.readAsText(blob);
    },
    downloadBlob(blob, name) {
      if (!blob) return;
      const u = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = u;
      a.download = name;
      document.body.appendChild(a);
      a.click();
      document.body.removeChild(a);
      URL.revokeObjectURL(u)
    },
    handleDownloadError(err) {
      if (err.response && err.response.data) {
        const reader = new FileReader();
        reader.onload = (e) => {
          try {
            const json = JSON.parse(e.target.result);
            this.$message.error(json.msg || '下载失败');
          } catch (e) {
            this.$message.error('下载失败');
          }
        };
        reader.readAsText(err.response.data);
      } else {
        this.$message.error('下载失败');
      }
    },
    /**
     * 需求是否已归档锁定（audit_status >= '40'）：内容与附件只读。
     * 文件夹无流转状态，不锁定。
     * 需求级「作废 / 取消作废」不受此限（方案 3.2：40 已归档允许作废）。
     */
    /**
     * 需求是否已归档锁定（audit_status >= '40'）：内容与附件只读。
     * 文件夹无流转状态，不锁定。
     * 需求级「作废 / 取消作废」不受此限（方案 3.2：40 已归档允许作废）。
     *
     * 管理员不受锁限制，
     * 项目下载页与版本管理弹窗的所有按钮均对其放开。
     * 与后端 FileReqLockServiceImpl 口径一致。
     * 详见 doc/过渡期-管理员后门清单.md
     */
    isArchivedLocked(row) {
      if (Array.isArray(this.roles) && this.roles.includes('admin')) return false;
      if (!row || row.isFolder === '1') return false;
      const s = row.auditStatus;
      if (!s) return true; // 历史数据兜底：无流转状态视为已归档
      return String(s) >= '40';
    },
    /**
     * 能否删除该文件。
     * <p>
     * 归档需求（>= 40）默认锁住，只允许「作废」这类软删除；
     * 管理员例外由 {@link #isArchivedLocked} 统一处理，此处不重复判断。
     */
    canRemoveFile(row) {
      return !this.isArchivedLocked(row);
    },
    /**
     * 版本审核状态的中文名（T28）。
     * 版本级只承载审核流转（10/20/30/40），不含开发阶段的 50/60。
     */
    versionStatusLabel(status) {
      return { '10': '待审核', '20': '已驳回', '30': '待归档', '40': '已归档' }[status] || status
    },
    /** 版本审核状态的标签配色（T28） */
    versionStatusType(status) {
      return { '10': 'warning', '20': 'danger', '30': 'primary', '40': 'success' }[status] || 'info'
    },
    /**
     * 已归档需求是否允许提交新版本（T28）。
     * 规则：限上传本人；管理员不受限。未归档需求不限制。
     */
    canSubmitNewVersion(row) {
      if (!row) return false
      if (!this.isArchivedLocked(row)) return true
      const me = this.name
      return !!me && row.createBy === me
    },
    handleVersion(row) {
      this.currentFile = row;
      this.versionDialogDirty = false; // 每次打开重置变更标记
      this.versionVisible = true;
      this.getVersionList(row.fileId)
    },
    // 版本管理弹窗关闭回调：
    // 弹窗内“上传新版本 / 设为当前 / 提交作废申请 / 取消作废”都会改变主列表展示的文件名（跟随当前版本）
    // 与状态，这里统一补一次刷新；未发生变更则跳过，避免无谓请求。刷新时保持滚动位置，避免列表跳回顶部。
    handleVersionDialogClose() {
      if (!this.versionDialogDirty) return;
      this.versionDialogDirty = false;
      this.getList(true);
    },
    getVersionList(id) {
      getFileVersionList(id).then(res => {
        this.versionList = res.data
      })
    },
    handleAddVersion() {
      this.addVersionVisible = true;
      // 标签默认继承“当前版本”（is_current = 1）的标签；无当前版本或该版本无标签时为空，上传前可修改
      const prevVersion = (this.versionList || []).find(v => v.isCurrent === '1') || null;
      const inheritedTags = (prevVersion && Array.isArray(prevVersion.tags)) ? prevVersion.tags.slice() : [];
      this.versionForm = {
        fileId: this.currentFile.fileId,
        versionName: '',
        versionDesc: '',
        tags: inheritedTags
      };
      this.versionFileList = []
    },
    handleVersionFileChange(file, fileList) {
      this.versionFileList = fileList;
    },
    beforeVersionUpload(file) {
      this.uploading = true;
      return true;
    },
    submitVersionUpload() {
      // 只校验有没有选文件（版本名称/描述非必填）
      if (!this.versionFileList.length) return;
      this.$refs.versionUpload.submit()
    },
    handleVersionUploadSuccess(res) {
      this.uploading = false;
      if (res.code === 200) {
        this.$message.success('上传成功');
        this.addVersionVisible = false;
        this.versionDialogDirty = true; // 新版本会成为当前版本，主列表文件名随之变化
        this.getVersionList(this.currentFile.fileId);
      } else {
        this.$message.error(res.msg);
      }
    },
    handleSetCurrentVersion(row) {
      this.$modal.confirm('确定设置为当前版本？').then(() => setCurrentVersion(row.versionId, row.fileId)).then(() => {
        this.$message.success('设置成功');
        this.versionDialogDirty = true; // 当前版本变化，主列表文件名随之变化
        this.getVersionList(this.currentFile.fileId)
      })
    },
    handleDelete(row) {
      if (this.removing) {
        this.$message.warning('正在删除中，请稍候，勿重复操作');
        return;
      }
      const fileId = row.fileId;
      this.$modal.confirm('确定删除该文件（含其所有版本）？').then(() => {
        this.removing = true;
        return delFile(fileId);
      }).then(() => {
        this.getList();
        this.$message.success('删除成功');
      }).finally(() => {
        this.removing = false;
      });
    },
    handleDeleteFolder(row) {
      if (this.removing) {
        this.$message.warning('正在删除中，请稍候，勿重复操作');
        return;
      }
      this.$modal.confirm('确定删除该文件夹及其所有内容？此操作不可恢复！').then(() => {
        this.removing = true;
        return delFolder(row.fileId);
      }).then(() => {
        this.getList();
        this.$message.success('删除成功');
      }).finally(() => {
        this.removing = false;
      });
    },
    handleInvalid(row) {
      if (row.hasPendingAudit === '1') {
        this.$message.warning('该文件已有待审核的作废申请，请等待审核完成');
        return;
      }
      this.auditType = 'file';
      this.auditForm = {
        fileId: row.fileId,
        versionId: '',
        fileName: row.fileName,
        projectName: row.projectName || '-',
        versionNumber: '所有版本',
        auditUserId: '',
        auditUserName: '',
        auditUserNickName: '',
        applyReason: ''
      };
      this.loadAuditUsers();
      this.auditDialogVisible = true;
    },
    handleRestore(row) {
      this.$modal.confirm('确定取消作废？').then(() => {
        restoreFile(row.fileId).then(() => {
          this.$message.success('取消作废成功');
          this.getList();
        });
      });
    },
    handleMovePath(item) {
      this.moveForm = {
        fileId: item.fileId,
        fileName: item.fileName,
        currentPath: item.currentPath,
        targetPath: item.currentPath
      };
      this.moveDialogVisible = true;
      this.loadDirOptions();
    },
    /**
     * 拉一次全部目录作为「目标路径」的候选源。
     * <p>
     * 目录量不大（量级在千以内），一次拿全后在本地做模糊匹配，
     * 比每敲一个字打一次接口快，也不用处理请求先发后至的竞态。
     * 只成功加载一次；失败不缓存，下次开弹窗重试。
     */
    loadDirOptions() {
      if (this.dirOptions.length || this.dirOptionsLoading) {
        return
      }
      this.dirOptionsLoading = true
      listDirTree().then(res => {
        const rows = res.data || []
        this.dirOptions = rows
          // current_path 已经是该文件夹自身的完整路径（含自身名，如 /CUAD/Part_I/），
          // 不能再拼 fileName，否则会变成 /CUAD/Part_I/Part_I/。
          .filter(r => r && r.currentPath)
          .map(r => {
            const p = String(r.currentPath).trim()
            if (!p) {
              return null
            }
            // 统一补 / 结尾，与后端规范化口径一致
            return { value: p.endsWith('/') ? p : p + '/' }
          })
          .filter(v => v && v.value !== '/')
          // 去重：同一路径可能有多条文件夹记录（历史数据）
          .filter((v, i, arr) => arr.findIndex(x => x.value === v.value) === i)
          .sort((a, b) => a.value.localeCompare(b.value, 'zh-Hans-CN'))
      }).catch(() => {
        this.dirOptions = []
      }).finally(() => {
        this.dirOptionsLoading = false
      })
    },
    /**
     * 目标路径的模糊匹配。
     * <p>
     * 输入按 / 分段，每段都要命中路径（不区分大小写），所以
     * 「联通/5G」能匹配到 /中国联通/5G产品/。
     * 不含 / 时就是整串子串匹配。
     * <p>
     * 排序分三层：
     *   ① 整段完全相等（3 分）> 段前缀命中（2 分）> 仅子串命中（1 分）——
     *      否则输 Part_I 会把 Part_II 混到前面；
     *   ② 总分高的在前；
     *   ③ 同分按路径长度升序 —— 越短越接近用户意图。
     */
    queryTargetPath(qs, cb) {
      const all = this.dirOptions
      if (!all.length) {
        cb([])
        return
      }
      const kw = (qs || '').trim()
      const segs = kw.split('/').map(s => s.trim().toLowerCase()).filter(Boolean)
      if (!segs.length) {
        cb(all.slice(0, PATH_SUGGEST_EMPTY))
        return
      }
      const scored = []
      for (const d of all) {
        const p = d.value.toLowerCase()
        if (!segs.every(seg => p.indexOf(seg) >= 0)) {
          continue
        }
        const parts = p.split('/')
        let score = 0
        for (const seg of segs) {
          if (parts.some(s => s === seg)) {
            score += 3
          } else if (parts.some(s => s.startsWith(seg))) {
            score += 2
          } else {
            score += 1
          }
        }
        scored.push({ d, score })
      }
      scored.sort((a, b) => b.score - a.score
        || a.d.value.length - b.d.value.length
        || a.d.value.localeCompare(b.d.value, 'zh-Hans-CN'))
      cb(scored.slice(0, PATH_SUGGEST_MAX).map(x => x.d))
    },
    /** 选中候选：统一补齐尾部斜杠 */
    onTargetPathPick(item) {
      if (item && item.value) {
        this.$set(this.moveForm, 'targetPath', item.value)
      }
    },
    submitMove() {
      const targetPath = (this.moveForm.targetPath || '').trim();
      if (!targetPath) {
        this.$message.error('请输入目标路径');
        return;
      }
      this.moveLoading = true;
      moveFile(this.moveForm.fileId, targetPath).then(res => {
        if (res.code === 200) {
          this.$message.success(res.msg || '修改路径成功');
          this.moveDialogVisible = false;
          this.getList();
        } else {
          this.$message.error(res.msg || '修改路径失败');
        }
      }).catch(() => {
        this.$message.error('修改路径失败');
      }).finally(() => {
        this.moveLoading = false;
      });
    },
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

    // 替换归档件已改为独立页面（/aux/replacereq），本页只负责跳转
    openReplacePage() {
      this.$router.push('/aux/replacereq');
    },
    // ===== 批量选择模式（批量下载/批量删除）=====
    enterBatchMode(action) {
      this.batchMode = true;
      this.batchAction = action;
      this.selectedIds = [];
    },
    exitBatchMode() {
      this.batchMode = false;
      this.batchAction = null;
      this.selectedIds = [];
    },
    toggleSelect(item) {
      const idx = this.selectedIds.indexOf(item.fileId);
      if (idx >= 0) {
        this.selectedIds.splice(idx, 1);
      } else {
        this.selectedIds.push(item.fileId);
      }
    },
    // 全选/取消全选当前目录下的所有文件与文件夹
    toggleSelectAll(val) {
      if (val) {
        this.selectedIds = this.fileList.map(item => item.fileId);
      } else {
        this.selectedIds = [];
      }
    },
    // 文件卡片/列表“更多”下拉
    handleFileMore(cmd, item) {
      if (cmd === 'timeline') {
        this.handleOpenTimeline(item);
      } else if (cmd === 'version') {
        this.handleVersion(item);
      } else if (cmd === 'move') {
        this.handleMovePath(item);
      } else if (cmd === 'tag') {
        this.handleSetTags(item);
      } else if (cmd === 'invalid') {
        this.handleInvalid(item);
      } else if (cmd === 'restore') {
        this.handleRestore(item);
      } else if (cmd === 'remove') {
        this.handleDelete(item);
      } else if (cmd === 'removeFolder') {
        this.handleDeleteFolder(item);
      }
    },
    confirmBatch() {
      if (!this.selectedIds.length) {
        this.$message.warning('请先选择要操作的文件');
        return;
      }
      if (this.batchAction === 'download') {
        this.batchDownload();
      } else if (this.batchAction === 'remove') {
        this.batchRemove();
      }
    },
    batchDownload() {
      if (!this.selectedIds.length) {
        this.$message.warning('请先选择要下载的文件');
        return;
      }
      const ids = this.selectedIds.slice();
      downloadBatchFiles(ids).then(res => {
        if (res instanceof Blob) {
          if (res.type === 'application/json') {
            const reader = new FileReader();
            reader.onload = (e) => {
              try {
                const json = JSON.parse(e.target.result);
                this.$message.error(json.msg || '批量下载失败');
              } catch (err) {
                this.$message.error('批量下载失败');
              }
            };
            reader.readAsText(res);
            return;
          }
          this.downloadBlob(res, '文件打包下载.zip');
        } else {
          this.$message.error('批量下载失败');
        }
      }).catch(() => {
        this.$message.error('批量下载失败');
      }).finally(() => {
        this.exitBatchMode();
      });
    },
    batchRemove() {
      if (this.removing) {
        this.$message.warning('正在删除中，请稍候，勿重复操作');
        return;
      }
      if (!this.selectedIds.length) {
        this.$message.warning('请先选择要删除的文件');
        return;
      }
      const ids = this.selectedIds.slice();
      this.$confirm(
        '确定删除选中的 ' + this.selectedIds.length + ' 个文件/文件夹（含所有版本与子内容）？此操作不可恢复！',
        '危险操作',
        { confirmButtonText: '确定删除', cancelButtonText: '取消', type: 'warning' }
      ).then(() => {
        this.removing = true;
        return batchRemoveFile(ids).then(() => {
          this.$message.success('批量删除成功');
        }).catch(() => {
          // 请求失败（如网络中断）：仍刷新列表，避免“后端已删、前端还显示”的幽灵数据
          this.$message.error('批量删除请求异常，已刷新列表，请核对结果');
        }).finally(() => {
          this.removing = false;
          this.getList();
          this.exitBatchMode();
        });
      }).catch(() => { });
    },
    getTagLabels(tags) {
      if (!tags || !tags.length) return [];
      const map = {};
      (this.dict.type.sys_business_type || []).forEach(d => { map[d.value] = d.label; });
      return tags.map(t => map[t] || t);
    },
    // 标签折叠显示：最多展示前 2 个，其余用 +N 折叠，tooltip 显示全部
    getVisibleTags(tags) {
      return this.getTagLabels(tags).slice(0, 2);
    },
    getMoreTagCount(tags) {
      const all = this.getTagLabels(tags);
      return all.length > 2 ? all.length - 2 : 0;
    },
    getAllTagText(tags) {
      return this.getTagLabels(tags).join('、');
    },
    /** 最新版本上传人；无版本记录时回退文件创建人 */
    uploaderText(item) {
      const name = item.currentVersionCreateBy;
      if (name) {
        const nick = item.currentVersionCreateByNickName || name;
        return nick + '(' + name + ')';
      }
      if (item.createBy) {
        return (item.createByNickName || item.createBy) + '(' + item.createBy + ')';
      }
      return '--';
    },
    /** 最新版本上传时间（精确到分）；无版本记录时回退文件创建时间 */
    uploadTimeText(item) {
      const t = item.currentVersionCreateTime || item.createTime;
      return t ? this.parseTime(t, '{y}-{m}-{d} {h}:{i}') : '--';
    },
    handleSetTags(item) {
      this.tagForm = { fileId: item.fileId, versionId: null, tags: (item.tags || []).slice() };
      this.tagDialogVisible = true;
    },
    // 版本卡片：设置该版本自己的标签
    handleSetVersionTags(v) {
      this.tagForm = { fileId: v.fileId, versionId: v.versionId, tags: (v.tags || []).slice() };
      this.tagDialogVisible = true;
    },
    submitSetTags() {
      this.tagLoading = true;
      const req = this.tagForm.versionId
        ? setVersionTags(this.tagForm.versionId, this.tagForm.tags || [])
        : setFileTags(this.tagForm.fileId, this.tagForm.tags || []);
      req.then(res => {
        if (res.code === 200) {
          this.$message.success('设置标签成功');
          this.tagDialogVisible = false;
          if (this.tagForm.versionId) {
            this.getVersionList(this.currentFile.fileId);
          }
          this.getList();
        } else {
          this.$message.error(res.msg || '设置标签失败');
        }
      }).catch(() => {
        this.$message.error('设置标签失败');
      }).finally(() => {
        this.tagLoading = false;
      });
    },
    handleDeleteVersion(row) {
      this.$modal.confirm('确定删除版本？').then(() => delFileVersion(row.versionId)).then(() => {
        this.$message.success('删除成功');
        const fileId = this.currentFile.fileId;
        this.getList();
        getFileVersionList(fileId).then(res => {
          this.versionList = res.data || [];
          if (this.versionList.length === 0) {
            // 所有版本已删除：后端会一并删除文件条目，关闭版本弹窗并提示
            this.versionVisible = false;
            this.$message.info('该文件已无任何版本，文件条目已一并删除');
          }
        });
      })
    },
    handleInvalidVersion(row) {
      this.auditType = 'version';
      // console.log(this.currentFile)
      this.auditForm = {
        fileId: row.fileId,
        versionId: row.versionId,
        fileName: this.currentFile.fileName,
        projectName: this.currentFile.projectName || '-',
        versionNumber: row.versionNumber || '-',
        auditUserId: '',
        auditUserName: '',
        auditUserNickName: '',
        applyReason: ''
      };
      this.loadAuditUsers();
      this.auditDialogVisible = true;
    },
    handleRestoreVersion(row) {
      this.$modal.confirm('确定取消作废该版本？').then(() => {
        restoreFileVersion(row.versionId).then(() => {
          this.$message.success('取消作废成功');
          this.versionDialogDirty = true; // 当前版本可下载状态可能变化
          this.getVersionList(this.currentFile.fileId);
        });
      });
    },
    enterDirectory(row) {
      if (row.isFolder === '1') {
        // 进入子目录前，把当前目录的完整信息压入栈，便于返回上级时恢复自动填充
        if (this.currentDirId) {
          this.dirStack.push({
            fileId: this.currentDirId,
            tags: (this.currentFolderInfo.tags || []).slice(),
            projectName: this.currentFolderInfo.projectName
          });
        }
        this.currentDirId = row.fileId;
        this.currentFolderInfo = {
          tags: row.tags || [],
          projectName: row.projectName
        };
        this.currentPath = this.currentPath === '/' ? `/${row.fileName}` : `${this.currentPath}/${row.fileName}`;
        this.updateBreadcrumb();
        this.getList()
      }
    },
    goToDirectory(p) {
      this.currentPath = p;
      if (p === '/') {
        this.currentDirId = null;
        this.currentFolderInfo = {};
        this.dirStack = [];
      } else {
        const pathParts = p.split('/').filter(Boolean);
        const level = pathParts.length;
        // 优先从目录栈恢复目标目录的信息（上级目录不在当前列表中，需依赖栈）
        const stackItem = this.dirStack[level - 1];
        if (stackItem) {
          this.currentDirId = stackItem.fileId;
          this.currentFolderInfo = {
            tags: stackItem.tags || [],
            projectName: stackItem.projectName
          };
          this.dirStack = this.dirStack.slice(0, level - 1);
        } else {
          // 兜底：从当前列表查找（同层目录点击等场景）
          const lastFolderName = pathParts[pathParts.length - 1];
          const folderItem = this.fileList.find(item => item.isFolder === '1' && item.fileName === lastFolderName);
          if (folderItem) {
            this.currentDirId = folderItem.fileId;
            this.currentFolderInfo = {
              tags: folderItem.tags || [],
              projectName: folderItem.projectName
            };
          }
        }
      }
      this.updateBreadcrumb();
      this.getList()
    },
    goToRoot() {
      this.currentPath = '/';
      this.currentDirId = null;
      this.currentFolderInfo = {};
      this.dirStack = [];
      this.breadcrumb = [];
      this.getList()
    },
    goBack() {
      if (this.currentPath === '/') return;
      const pathParts = this.currentPath.split('/').filter(Boolean);
      pathParts.pop();
      this.currentPath = pathParts.length === 0 ? '/' : '/' + pathParts.join('/');
      // 弹出目录栈，恢复上级目录的自动填充信息
      if (this.dirStack.length > 0) {
        const prev = this.dirStack.pop();
        this.currentDirId = prev.fileId;
        this.currentFolderInfo = { tags: prev.tags || [], projectName: prev.projectName };
      } else {
        this.currentDirId = null;
        this.currentFolderInfo = {};
      }
      this.updateBreadcrumb();
      this.getList();
    },
    updateBreadcrumb() {
      if (this.currentPath === '/') {
        this.breadcrumb = [];
        return
      }
      const arr = this.currentPath.split('/').filter(Boolean);
      let p = '';
      this.breadcrumb = arr.map(v => {
        p += `/${v}`;
        return { name: v, path: p }
      })
    },
    loadAuditUsers() {
      getAuditUsers().then(res => {
        this.auditUsers = res.data.map(u => ({ userId: u.userId, userName: u.userName, nickName: u.nickName }));
      });
    },
    handleAuditUserChange(userId) {
      const user = this.auditUsers.find(u => u.userId === userId);
      console.log(user)
      if (user) {
        this.auditForm.auditUserId = user.userId;
        this.auditForm.auditUserName = user.userName;
        this.auditForm.auditUserNickName = user.nickName;
      }
    },
    submitAudit() {
      if (!this.auditForm.auditUserId) {
        this.$message.error('请选择审核人员');
        return;
      }
      addAudit(this.auditForm).then(res => {
        if (res.code === 200) {
          this.$message.success('审核申请已提交，请等待审核');
          this.auditDialogVisible = false;
          if (this.auditType === 'version') {
            this.versionDialogDirty = true; // 作废申请状态会展示在主列表上
            this.getVersionList(this.currentFile.fileId);
          } else {
            this.getList();
          }
        } else {
          this.$message.error(res.msg);
        }
      });
    },
    cancelAudit() {
      this.auditDialogVisible = false;
    }
  }
}
</script>

<style scoped>
.file-management {
  padding: 20px;
  background: var(--bg);
  min-height: calc(100vh - 40px);
}

/* =========================================
   2. 搜索区域
   （.search-section / .btn-search / .btn-reset / .toolbar-section /
     .view-toggle / .toggle-btn 已由全局 ruoyi.scss 提供）
   ========================================= */

.modern-input>>>.el-input__inner,
.modern-select>>>.el-input__inner,
.modern-date>>>.el-input__inner {
  border-radius: var(--radius-sm);
  border-color: var(--border);
  transition: all 0.25s;
}

.modern-input>>>.el-input__inner:focus,
.modern-select>>>.el-input__inner:focus,
.modern-date>>>.el-input__inner:focus {
  border-color: var(--primary);
  box-shadow: 0 0 0 3px var(--primary-bg);
}

/* 工具栏左侧的返回按钮与面包屑之间需要更大间距 */
.toolbar-left {
  gap: 16px;
}

.btn-back {
  border-radius: var(--radius-sm) !important;
  font-weight: 500;
}

.btn-upload {
  background: var(--primary) !important;
  border-color: var(--primary) !important;
  border-radius: var(--radius-sm) !important;
}

/* 面包屑 */
.breadcrumb-modern {
  display: flex;
  align-items: center;
  font-size: 14px;
  color: var(--text-secondary);
}

.breadcrumb-item {
  cursor: pointer;
  padding: 4px 8px;
  border-radius: 4px;
  transition: all 0.2s;
  display: flex;
  align-items: center;
  gap: 4px;
}

.breadcrumb-item:hover {
  background: var(--primary-bg);
  color: var(--primary);
}

.breadcrumb-item.root {
  font-weight: 600;
  color: var(--primary);
}

.breadcrumb-sep {
  color: var(--text-light);
  font-size: 12px;
}

/* 视图切换 */
/* 视图切换（.view-toggle / .toggle-btn 在全局） */

/* =========================================
   3.5 虚拟滚动容器（去掉分页后，列表在固定高度内滚动）
   ========================================= */
.virtual-scroll {
  height: calc(100vh - 300px);
  min-height: 200px;
  overflow-y: auto;
  background: var(--card-bg);
  border-radius: var(--radius);
  box-shadow: var(--shadow-sm);
}

.virtual-scroll-inner {
  position: relative;
  width: 100%;
}

.virtual-scroll-content {
  position: absolute;
  top: 0;
  left: 0;
  right: 0;
  will-change: transform;
}

/* =========================================
   4. 网格视图
   ========================================= */
.file-grid {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  /* 默认 4 列，实际列数由 JS 动态计算覆盖 */
  gap: 16px;
  padding: 16px;
}

.file-card {
  background: var(--card-bg);
  border-radius: var(--radius);
  box-shadow: var(--shadow-sm);
  padding: 20px;
  position: relative;
  transition: all 0.3s cubic-bezier(0.4, 0, 0.2, 1);
  cursor: default;
  border: 2px solid transparent;
  height: 260px;
  /* 固定高度，配合虚拟滚动 */
  overflow: hidden;
  /* 超出内容截断 */
}

.file-card:hover {
  box-shadow: var(--shadow-lg);
  transform: translateY(-2px);
  border-color: var(--primary-light);
}

.file-card.is-folder {
  cursor: pointer;
}

.file-card.is-folder:hover {
  border-color: var(--warning);
}

.file-card.is-invalid {
  opacity: 0.55;
}

.card-icon {
  text-align: center;
  margin: 8px 0 16px;
}

.card-icon i {
  font-size: 48px;
  transition: transform 0.3s;
}

.file-card.is-folder:hover .card-icon i {
  transform: scale(1.15);
}

.card-body {
  text-align: center;
}

.card-name {
  font-size: 14px;
  font-weight: 600;
  color: var(--text-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  margin-bottom: 6px;
}

/* 需求编号：归档后生成 */
.card-reqcode {
  font-size: 11px;
  color: var(--text-light);
  font-family: Consolas, Monaco, monospace;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* 标签容器：整体挂 tooltip */
.card-tag-cell {
  display: inline-flex;
  flex-wrap: wrap;
  align-items: center;
}

.card-project {
  display: flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  color: var(--primary);
  background: rgba(64, 158, 255, 0.1);
  padding: 2px 8px;
  border-radius: 4px;
  margin-bottom: 8px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.card-project i {
  font-size: 12px;
}

.card-meta {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  margin-bottom: 8px;
}

.meta-size {
  font-size: 12px;
  color: var(--text-light);
}

.card-info {
  display: flex;
  justify-content: center;
  gap: 12px;
  font-size: 12px;
  color: var(--text-light);
}

.info-item {
  display: flex;
  align-items: center;
  gap: 3px;
}

.card-footer {
  margin-top: 16px;
  padding-top: 12px;
  border-top: 1px solid var(--border);
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.card-stats {
  display: flex;
  align-items: center;
  gap: 8px;
}

.stat-item {
  font-size: 12px;
  color: var(--text-light);
  display: flex;
  align-items: center;
  gap: 3px;
}

.card-actions {
  display: flex;
  gap: 4px;
}

.action-btn {
  width: 30px;
  height: 30px;
  border: none;
  background: var(--bg);
  border-radius: 6px;
  cursor: pointer;
  color: var(--text-secondary);
  font-size: 14px;
  display: flex;
  align-items: center;
  justify-content: center;
  transition: all 0.2s;
}

.action-btn:hover {
  background: var(--primary-bg);
  color: var(--primary);
}

.action-btn.danger:hover {
  background: rgba(255, 86, 48, 0.08);
  color: var(--danger);
}

.action-btn.success:hover {
  background: rgba(103, 194, 58, 0.08);
  color: var(--success);
}

.action-btn:disabled {
  opacity: 0.4;
  cursor: not-allowed;
}

/* =========================================
   5. 列表视图
   ========================================= */
.file-list-view {
  background: transparent;
  /* 背景由 virtual-scroll 容器提供 */
  border-radius: 0;
  box-shadow: none;
  overflow: hidden;
}

.list-row {
  display: flex;
  align-items: center;
  height: 52px;
  /* 固定行高，配合虚拟滚动（需与 JS 常量 LIST_ROW_HEIGHT 一致） */
  padding: 0 14px;
  box-sizing: border-box;
  border-bottom: 1px solid var(--border);
  transition: all 0.2s;
  cursor: default;
}

.list-row:last-child {
  border-bottom: none;
}

.list-row:hover {
  background: var(--primary-bg);
}

.list-row.is-folder {
  cursor: pointer;
}

.list-row.is-invalid {
  opacity: 0.55;
}


.list-icon {
  width: 30px;
  flex-shrink: 0;
}

.list-icon i {
  font-size: 24px;
}

.list-name {
  /* V1.4：让出约 5% 的富余宽给右侧四列（大小 / 上传人 / 时间 / 操作）。
     原为 flex: 2，本列独吞全部富余宽；
     现与那四列按 76 : 1×4 分 —— 本列拿 95%，它们共拿 5%。
     注：只改富余宽的分配比例，各列基础宽度不受影响。 */
  flex: 76 1 0;
  min-width: 0;
  display: flex;
  align-items: center;
  gap: 4px;
}

.list-name .file-name-text {
  flex: 1 1 auto;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-weight: 500;
  color: var(--text-primary);
}

/* 需求编号：归档后生成，用等宽字体便于对齐比对 */
.list-reqcode {
  width: 130px;
  flex-shrink: 0;
  font-size: 12px;
  color: var(--text-secondary);
  font-family: Consolas, Monaco, monospace;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* 标签容器：多个标签可换行，整体挂 tooltip */
.list-tag-cell {
  display: inline-flex;
  flex-wrap: wrap;
  align-items: center;
}

.list-project {
  width: 78px;
  flex-shrink: 0;
  font-size: 13px;
  color: var(--text-secondary);overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.list-size {
  width: 60px;
  /* 参与富余宽分配：grow 1、shrink 0，基础宽度仍为 60px */
  flex: 1 0 60px;
  text-align: center;
  font-size: 13px;
  color: var(--text-secondary);
}

.list-user {
  /* 展示最新版本上传人，放宽以容纳「昵称(账号)」 */
  width: 112px;
  flex: 1 0 112px;
  text-align: center;
  font-size: 13px;
  color: var(--text-secondary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.list-time {
  /* 上传时间精确到分，放宽以容纳「yyyy-MM-dd HH:mm」 */
  width: 132px;
  flex: 1 0 132px;
  text-align: center;
  font-size: 13px;
  color: var(--text-light);
}

.list-downloads {
  width: 80px;
  text-align: center;
  font-size: 13px;
  color: var(--text-light);
}

.list-actions {
  width: 110px;
  /* flex-shrink: 0 改为参与富余宽分配 */
  flex: 1 0 110px;
  text-align: right;
}

/* =========================================
   6. 空状态
   ========================================= */
.empty-state {
  grid-column: 1 / -1;
  text-align: center;
  padding: 60px 20px;
  color: var(--text-light);
}

.empty-state i {
  font-size: 64px;
  color: var(--border);
  margin-bottom: 16px;
  display: block;
}

.empty-state p {
  font-size: 16px;
  margin: 0;
}

/* =========================================
   7. 对话框美化
   ========================================= */
.modern-dialog>>>.el-dialog {
  border-radius: var(--radius) !important;
  overflow: hidden;
}

/* 目标路径候选：单行显示，过长时省略，鼠标悬停看全文 */
.path-opt {
  display: block;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}

.modern-dialog>>>.el-dialog__header {
  background: linear-gradient(135deg, var(--primary), var(--primary-light));
  padding: 16px 24px;
}

.modern-dialog>>>.el-dialog__title {
  color: #fff;
  font-weight: 600;
}

.modern-dialog>>>.el-dialog__headerbtn .el-dialog__close {
  color: rgba(255, 255, 255, 0.8);
}

.modern-dialog>>>.el-dialog__headerbtn .el-dialog__close:hover {
  color: #fff;
}

.modern-dialog>>>.el-dialog__body {
  padding: 24px;
}

.modern-dialog>>>.el-dialog__footer {
  padding: 16px 24px;
  border-top: 1px solid var(--border);
}

/* =========================================
   8. 版本管理
   ========================================= */
.version-dialog>>>.el-dialog {
  max-height: 85vh;
}

.version-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 24px;
  padding-bottom: 16px;
  border-bottom: 1px solid var(--border);
}

.version-file-info {
  display: flex;
  align-items: center;
}

.version-file-name {
  font-size: 16px;
  font-weight: 600;
  color: var(--text-primary);
}

.version-file-meta {
  font-size: 13px;
  color: var(--text-light);
  margin-top: 2px;
}

.version-timeline {
  max-height: 60vh;
  overflow-y: auto;
  padding-right: 8px;
}

.version-card {
  display: flex;
  gap: 16px;
  position: relative;
}

.version-dot-wrap {
  display: flex;
  flex-direction: column;
  align-items: center;
  width: 16px;
  flex-shrink: 0;
}

.version-dot {
  width: 12px;
  height: 12px;
  border-radius: 50%;
  flex-shrink: 0;
  z-index: 1;
}

.version-dot.current {
  background: var(--success);
  box-shadow: 0 0 0 4px rgba(54, 179, 126, 0.2);
}

.version-dot.normal {
  background: var(--primary);
}

.version-dot.invalid {
  background: var(--danger);
}

.version-line {
  width: 2px;
  flex: 1;
  background: var(--border);
  margin: 4px 0;
}

.version-content {
  flex: 1;
  background: var(--card-bg);
  border: 1px solid var(--border);
  border-radius: var(--radius-md);
  padding: 20px;
  margin-bottom: 16px;
  transition: all 0.25s ease;
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.04);
}

.version-content:hover {
  box-shadow: 0 4px 12px rgba(0, 0, 0, 0.08);
  border-color: #c0d5f0;
}

.version-card.is-current .version-content {
  border-color: var(--success);
  background: linear-gradient(135deg, rgba(54, 179, 126, 0.06) 0%, rgba(54, 179, 126, 0.01) 100%);
  box-shadow: 0 2px 8px rgba(54, 179, 126, 0.12);
}

.version-card.is-invalid .version-content {
  background: rgba(0, 0, 0, 0.02);
}

/* 已作废时只淡化版本正文信息；操作按钮区（删除/取消作废仍可用）保持正常亮度，
   否则会被误认为按钮被禁用 */
.version-card.is-invalid .version-file-name-row,
.version-card.is-invalid .version-info-grid,
.version-card.is-invalid .version-meta-row {
  opacity: 0.6;
}

.version-content-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 0;
}

.version-tags {
  display: flex;
  align-items: center;
  gap: 8px;
}

.version-divider {
  height: 1px;
  background: linear-gradient(90deg, var(--border) 0%, transparent 100%);
  margin: 14px 0;
}

.version-file-name-row {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  color: var(--text-secondary);
  padding: 5px 10px;
  background: rgba(64, 158, 255, 0.06);
  border-radius: 6px;
  margin-bottom: 14px;
}

.version-file-name-row i {
  color: var(--primary);
  font-size: 14px;
}

.version-info-grid {
  display: flex;
  flex-direction: column;
  gap: 10px;
  margin-bottom: 14px;
}

.version-info-item {
  display: flex;
  align-items: flex-start;
  gap: 12px;
}

.version-info-label {
  font-size: 12px;
  color: var(--text-light);
  font-weight: 500;
  white-space: nowrap;
  padding-top: 1px;
}

.version-info-label i {
  font-size: 12px;
  margin-right: 2px;
}

.version-info-value {
  font-size: 14px;
  font-weight: 600;
  color: var(--text-primary);
  word-break: break-all;
}

.version-desc-text {
  font-weight: 400 !important;
  font-size: 13px !important;
  color: var(--text-secondary) !important;
  line-height: 1.6;
}

.version-actions {
  display: flex;
  gap: 4px;
  flex-shrink: 0;
}

.version-meta-row {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--text-light);
  padding-top: 12px;
  border-top: 1px dashed var(--border);
}

.meta-item {
  display: flex;
  align-items: center;
  gap: 4px;
}

.meta-item i {
  font-size: 12px;
}

.version-meta-sep {
  color: var(--border);
  font-size: 10px;
}

/* =========================================
   9. 标签美化
   ========================================= */
.el-tag {
  border-radius: 4px !important;
  border: none !important;
  font-weight: 500;
}

.el-tag--success {
  background: rgba(54, 179, 126, 0.1) !important;
  color: var(--success) !important;
}

.el-tag--danger {
  background: rgba(255, 86, 48, 0.1) !important;
  color: var(--danger) !important;
}

.el-tag--warning {
  background: rgba(255, 171, 0, 0.1) !important;
  color: var(--warning) !important;
}

.el-tag--primary {
  background: var(--primary-bg) !important;
  color: var(--primary) !important;
}

.el-tag--info {
  background: rgba(255, 171, 0, 0.1) !important;
  color: var(--warning) !important;
}

/* =========================================
   10. 分页美化
   ========================================= */
.pagination-container {
  margin-top: 16px;
  padding: 16px;
  background: var(--card-bg);
  border-radius: var(--radius);
  box-shadow: var(--shadow-sm);
}

/* =========================================
   11. 上传进度提示卡片（页面右上方）
   ========================================= */
.upload-progress-card {
  position: fixed;
  top: 16px;
  right: 16px;
  width: 340px;
  background: var(--card-bg);
  border: 1px solid var(--border);
  border-radius: var(--radius);
  box-shadow: var(--shadow-lg);
  padding: 14px 16px;
  z-index: 3000;
}

.upload-progress-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 10px;
}

.upload-progress-title {
  font-size: 14px;
  font-weight: 600;
  color: var(--text-primary);
}

.upload-progress-close {
  cursor: pointer;
  font-size: 14px;
  color: var(--text-light);
}

.upload-progress-close:hover {
  color: var(--text-primary);
}

.upload-progress-detail {
  margin-top: 6px;
  font-size: 12px;
  color: var(--text-secondary);
  display: flex;
}

.upload-progress-detail span+span {
  margin-left: 14px;
}

.upload-progress-fail {
  color: var(--danger);
}

/* 上传目录树重命名 */
.dir-tree {
  max-height: 180px;
  overflow: auto;
  width: 100%;
  border: 1px solid var(--border);
  border-radius: var(--radius-sm);
  padding: 6px;
}

.dir-tree-node {
  display: flex;
  align-items: center;
}

.dir-tree-input {
  width: 170px;
}

/* =========================================
   批量选择模式（批量下载/批量删除）
   ========================================= */
.batch-toolbar {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 10px 16px;
  margin-bottom: 12px;
  background: var(--primary-bg, #ecf5ff);
  border: 1px solid var(--primary-light, #b3d8ff);
  border-radius: var(--radius);
}

.batch-toolbar-text {
  flex: 1;
  font-size: 14px;
  font-weight: 600;
  color: var(--primary);
}

.file-checkbox {
  position: absolute;
  top: 10px;
  left: 10px;
  z-index: 2;
}

.list-checkbox {
  width: 32px;
  flex-shrink: 0;
  display: flex;
  align-items: center;
}
/*
    需求时间线弹窗（项目下载页）。
    与审核中心同名类视觉一致；本页独立 scoped 作用域。
  */
  .timeline-wrap {
    max-height: 420px;
    overflow-y: auto;
  }

  .timeline-empty {
    padding: 24px 0;
    color: #8993A4;
    font-size: 13px;
    text-align: center;
  }

  .timeline-title {
    color: #172B4D;
    font-weight: 500;
  }

  /* 备注可能很长，允许断行 */
  .timeline-detail {
    margin-top: 4px;
    color: #606266;
    word-break: break-all;
  }

  .timeline-operator {
    margin-top: 4px;
    color: #8993A4;
    font-size: 12px;
  }
</style>

<!--
  目标路径候选下拉：el-autocomplete 的下拉挂在 body 下，
  scoped 样式够不着，所以单独用非 scoped 块。
  长路径单行省略，完整值在输入框里即可看到。
-->
<style>
.path-autocomplete-popper .el-autocomplete-suggestion__list li {
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}
</style>
