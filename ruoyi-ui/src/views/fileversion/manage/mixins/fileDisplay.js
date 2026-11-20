import { formatFileSize } from '@/utils/fileversion/format'

/**
 * 文件列表展示方法：图标 / 颜色 / 类型标签色 / 标签折叠 / 上传人 / 上传时间。
 * 使用方需声明 dicts: ['sys_business_type']（标签名映射）。
 */
export default {
  methods: {
    formatFileSize,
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
    getTagLabels(tags) {
      if (!tags || !tags.length) return []
      const map = {}
      ;(this.dict.type.sys_business_type || []).forEach(d => { map[d.value] = d.label })
      return tags.map(t => map[t] || t)
    },
    /** 标签折叠显示：最多展示前 2 个，其余用 +N 折叠 */
    getVisibleTags(tags) {
      return this.getTagLabels(tags).slice(0, 2)
    },
    getMoreTagCount(tags) {
      const all = this.getTagLabels(tags)
      return all.length > 2 ? all.length - 2 : 0
    },
    getAllTagText(tags) {
      return this.getTagLabels(tags).join('、')
    },
    /** 最新版本上传人；无版本记录时回退文件创建人 */
    uploaderText(item) {
      const name = item.currentVersionCreateBy
      if (name) {
        const nick = item.currentVersionCreateByNickName || name
        return nick + '(' + name + ')'
      }
      if (item.createBy) {
        return (item.createByNickName || item.createBy) + '(' + item.createBy + ')'
      }
      return '--'
    },
    /** 最新版本上传时间（精确到分）；无版本记录时回退文件创建时间 */
    uploadTimeText(item) {
      const t = item.currentVersionCreateTime || item.createTime
      return t ? this.parseTime(t, '{y}-{m}-{d} {h}:{i}') : '--'
    },
    /** 是否已完成新旧匹配（后端 matched_flag）：未匹配的文件不显示新旧标签 */
    isMatchedFile(item) {
      return !!item && item.matchedFlag === '1'
    },
    /** 新旧角色：doc/docx 为旧，xls/xlsx 为新；其他类型返回空串 */
    matchRoleLabel(item) {
      const t = ((item && item.fileType) || '').toLowerCase()
      if (t === 'doc' || t === 'docx') return '旧'
      if (t === 'xls' || t === 'xlsx') return '新'
      return ''
    }
  }
}
