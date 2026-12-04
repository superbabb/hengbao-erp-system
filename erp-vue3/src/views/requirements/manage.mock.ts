import {
  normalizeDirPath,
  type AuditUserOption,
  type BusinessTagOption,
  type DirTreeNode,
  type ManageDataHandlers,
  type ManagePermissions,
  type RequirementFileRow,
  type RequirementTimelineData,
  type RequirementVersionItem,
  type UploadBatchItemResult,
} from './manage.types'

export const DEFAULT_MANAGE_PERMISSIONS: ManagePermissions = {
  canUpload: true,
  canNewFolder: true,
  canDownload: true,
  canBatchDownload: true,
  canRemove: true,
  canMove: true,
  canTag: true,
  canInvalid: true,
  canVersionList: true,
  canUploadVersion: true,
  canReplace: true,
  canToggleInvalid: true,
  isAdmin: true,
}

export const MOCK_BUSINESS_TAGS: BusinessTagOption[] = [
  { label: '金融双界面卡', value: 'finance_dual' },
  { label: '社保卡规范', value: 'social_security' },
  { label: '交通互联互通', value: 'traffic_interconnect' },
  { label: '通信 eSIM / USIM', value: 'telecom_sim' },
  { label: 'COS 固件开发', value: 'cos_firmware' },
  { label: '个人化脚本', value: 'perso_script' },
  { label: '海外 EMV 认证', value: 'emv_overseas' },
  { label: '加密机与密钥', value: 'hsm_kms' },
]

export const MOCK_AUDIT_USERS: AuditUserOption[] = [
  { userId: '101', userName: 'zhangwenbo', nickName: '张文博' },
  { userId: '102', userName: 'lisiqi', nickName: '李思琪' },
  { userId: '103', userName: 'chenzhiyuan', nickName: '陈志远' },
  { userId: '104', userName: 'pigzhu', nickName: 'pigzhu' },
]

function createInitialRows(): RequirementFileRow[] {
  return [
    // Root folders
    {
      fileId: 'dir-bk08',
      parentId: 'root',
      isFolder: '1',
      fileName: '金融双界面卡规范',
      currentPath: '/金融双界面卡规范/',
      fileType: '',
      fileSize: 0,
      reqCode: '',
      projectId: 'PRJ-2026-BK08',
      projectName: 'PRJ-2026-BK08 · 国有大行金融IC卡',
      tags: ['finance_dual', 'perso_script'],
      remark: '包含双界面金融 IC 卡写卡脚本与国密个人化生产规范',
      createBy: 'zhangwenbo',
      createByNickName: '张文博',
      createTime: '2026-11-12 09:30',
      auditStatus: '',
      deleteFlag: '0',
      currentVersionOriginalName: '',
      currentVersionNumber: '',
      currentVersionDeleteFlag: '0',
      currentVersionCreateBy: '',
      currentVersionCreateByNickName: '',
      currentVersionCreateTime: '',
      latestVersionAuditStatus: '',
      hasPendingAudit: '0',
      hasPendingVersion: '0',
    },
    {
      fileId: 'dir-ss14',
      parentId: 'root',
      isFolder: '1',
      fileName: '三代社保卡规范',
      currentPath: '/三代社保卡规范/',
      fileType: '',
      fileSize: 0,
      reqCode: '',
      projectId: 'PRJ-2026-SS14',
      projectName: 'PRJ-2026-SS14 · 省级三代社保卡',
      tags: ['social_security', 'cos_firmware'],
      remark: '省级三代社保卡 COS 配置及密钥分散要求',
      createBy: 'lisiqi',
      createByNickName: '李思琪',
      createTime: '2026-11-18 14:10',
      auditStatus: '',
      deleteFlag: '0',
      currentVersionOriginalName: '',
      currentVersionNumber: '',
      currentVersionDeleteFlag: '0',
      currentVersionCreateBy: '',
      currentVersionCreateByNickName: '',
      currentVersionCreateTime: '',
      latestVersionAuditStatus: '',
      hasPendingAudit: '0',
      hasPendingVersion: '0',
    },
    {
      fileId: 'dir-tr03',
      parentId: 'root',
      isFolder: '1',
      fileName: '全国交通一卡通',
      currentPath: '/全国交通一卡通/',
      fileType: '',
      fileSize: 0,
      reqCode: '',
      projectId: 'PRJ-2026-TR03',
      projectName: 'PRJ-2026-TR03 · 交通互联互通CPU卡',
      tags: ['traffic_interconnect', 'cos_firmware'],
      remark: '部标钱包圈存及多城市白名单数据结构',
      createBy: 'chenzhiyuan',
      createByNickName: '陈志远',
      createTime: '2026-11-20 11:25',
      auditStatus: '',
      deleteFlag: '0',
      currentVersionOriginalName: '',
      currentVersionNumber: '',
      currentVersionDeleteFlag: '0',
      currentVersionCreateBy: '',
      currentVersionCreateByNickName: '',
      currentVersionCreateTime: '',
      latestVersionAuditStatus: '',
      hasPendingAudit: '0',
      hasPendingVersion: '0',
    },
    {
      fileId: 'dir-ov11',
      parentId: 'root',
      isFolder: '1',
      fileName: '海外EMV卡基工艺',
      currentPath: '/海外EMV卡基工艺/',
      fileType: '',
      fileSize: 0,
      reqCode: '',
      projectId: 'PRJ-2026-OV11',
      projectName: 'PRJ-2026-OV11 · 东南亚EMV借记卡',
      tags: ['emv_overseas'],
      remark: '海外接触式卡基丝印、磁条抗磁与封装参数',
      createBy: 'pigzhu',
      createByNickName: 'pigzhu',
      createTime: '2026-11-22 16:00',
      auditStatus: '',
      deleteFlag: '0',
      currentVersionOriginalName: '',
      currentVersionNumber: '',
      currentVersionDeleteFlag: '0',
      currentVersionCreateBy: '',
      currentVersionCreateByNickName: '',
      currentVersionCreateTime: '',
      latestVersionAuditStatus: '',
      hasPendingAudit: '0',
      hasPendingVersion: '0',
    },

    // Level 1 inside /金融双界面卡规范/
    {
      fileId: 'dir-bk08-hsm',
      parentId: 'dir-bk08',
      isFolder: '1',
      fileName: '个人化与密钥脚本',
      currentPath: '/金融双界面卡规范/个人化与密钥脚本/',
      fileType: '',
      fileSize: 0,
      reqCode: '',
      projectId: 'PRJ-2026-BK08',
      projectName: 'PRJ-2026-BK08 · 国有大行金融IC卡',
      tags: ['finance_dual', 'perso_script', 'hsm_kms'],
      remark: '国密 HSM 加密机与 64 位通道句柄调用约束',
      createBy: 'zhangwenbo',
      createByNickName: '张文博',
      createTime: '2026-11-15 10:00',
      auditStatus: '',
      deleteFlag: '0',
      currentVersionOriginalName: '',
      currentVersionNumber: '',
      currentVersionDeleteFlag: '0',
      currentVersionCreateBy: '',
      currentVersionCreateByNickName: '',
      currentVersionCreateTime: '',
      latestVersionAuditStatus: '',
      hasPendingAudit: '0',
      hasPendingVersion: '0',
    },
    {
      fileId: 'file-101',
      parentId: 'dir-bk08',
      isFolder: '0',
      fileName: 'HB-REQ-BK08-主规范.docx',
      currentPath: '/金融双界面卡规范/',
      fileType: 'docx',
      fileSize: 2845120,
      reqCode: 'REQ-20261202-0041',
      projectId: 'PRJ-2026-BK08',
      projectName: 'PRJ-2026-BK08 · 国有大行金融IC卡',
      tags: ['finance_dual', 'perso_script', 'hsm_kms'],
      remark: '补充国密双应用写卡脚本字段校验与 1024 字节返回缓冲边界定义',
      createBy: 'zhangwenbo',
      createByNickName: '张文博',
      createTime: '2026-11-12 16:40',
      auditStatus: '40',
      deleteFlag: '0',
      currentVersionOriginalName: '某国有大行双界面金融IC卡个人化生产规范_V2.3.docx',
      currentVersionNumber: '2.3',
      currentVersionDeleteFlag: '0',
      currentVersionCreateBy: 'pigzhu',
      currentVersionCreateByNickName: 'pigzhu',
      currentVersionCreateTime: '2026-12-02 14:20',
      latestVersionAuditStatus: '10',
      hasPendingAudit: '0',
      hasPendingVersion: '1',
    },
    {
      fileId: 'file-102',
      parentId: 'dir-bk08',
      isFolder: '0',
      fileName: '城商行异形非接支付卡指令集.pdf',
      currentPath: '/金融双界面卡规范/',
      fileType: 'pdf',
      fileSize: 4120500,
      reqCode: 'REQ-20261129-0028',
      projectId: 'PRJ-2026-BK08',
      projectName: 'PRJ-2026-BK08 · 国有大行金融IC卡',
      tags: ['finance_dual', 'perso_script'],
      remark: '包含异形卡冲切定位基准孔坐标与小尺寸线圈耦合验证要求',
      createBy: 'zhoulinlin',
      createByNickName: '周琳琳',
      createTime: '2026-11-29 16:08',
      auditStatus: '50',
      deleteFlag: '0',
      currentVersionOriginalName: '城商行定制异形非接支付卡基及个人化指令集_V2.1.pdf',
      currentVersionNumber: '2.1',
      currentVersionDeleteFlag: '0',
      currentVersionCreateBy: 'zhoulinlin',
      currentVersionCreateByNickName: '周琳琳',
      currentVersionCreateTime: '2026-11-29 16:08',
      latestVersionAuditStatus: '40',
      hasPendingAudit: '0',
      hasPendingVersion: '0',
    },
    {
      fileId: 'file-103',
      parentId: 'dir-bk08',
      isFolder: '0',
      fileName: '旧版磁条复合卡写卡脚本.xlsx',
      currentPath: '/金融双界面卡规范/',
      fileType: 'xlsx',
      fileSize: 642800,
      reqCode: 'REQ-20261015-0009',
      projectId: 'PRJ-2026-BK08',
      projectName: 'PRJ-2026-BK08 · 国有大行金融IC卡',
      tags: ['finance_dual'],
      remark: '历史版本脚本已废止，由 V2.3 主规范替代',
      createBy: 'wanghaitao',
      createByNickName: '王海涛',
      createTime: '2026-10-15 09:12',
      auditStatus: '40',
      deleteFlag: '1',
      currentVersionOriginalName: '旧版磁条复合卡写卡异常映射表_V1.0.xlsx',
      currentVersionNumber: '1.0',
      currentVersionDeleteFlag: '0',
      currentVersionCreateBy: 'wanghaitao',
      currentVersionCreateByNickName: '王海涛',
      currentVersionCreateTime: '2026-10-15 09:12',
      latestVersionAuditStatus: '40',
      hasPendingAudit: '0',
      hasPendingVersion: '0',
    },

    // Level 2 inside /金融双界面卡规范/个人化与密钥脚本/
    {
      fileId: 'file-111',
      parentId: 'dir-bk08-hsm',
      isFolder: '0',
      fileName: '国密SM2_SM4加密机接口规范.pdf',
      currentPath: '/金融双界面卡规范/个人化与密钥脚本/',
      fileType: 'pdf',
      fileSize: 1984320,
      reqCode: 'REQ-20261201-0038',
      projectId: 'PRJ-2026-BK08',
      projectName: 'PRJ-2026-BK08 · 国有大行金融IC卡',
      tags: ['hsm_kms', 'perso_script'],
      remark: '统一 64 位 uint64_t 读写器句柄透传约定与失败重试机制',
      createBy: 'pigzhu',
      createByNickName: 'pigzhu',
      createTime: '2026-12-01 09:40',
      auditStatus: '60',
      deleteFlag: '0',
      currentVersionOriginalName: '国密SM2_SM4加密机64位句柄与报文接口规范_V1.5.pdf',
      currentVersionNumber: '1.5',
      currentVersionDeleteFlag: '0',
      currentVersionCreateBy: 'pigzhu',
      currentVersionCreateByNickName: 'pigzhu',
      currentVersionCreateTime: '2026-12-01 15:22',
      latestVersionAuditStatus: '60',
      hasPendingAudit: '1',
      hasPendingVersion: '0',
    },
    {
      fileId: 'file-112',
      parentId: 'dir-bk08-hsm',
      isFolder: '0',
      fileName: '银联非接快速通道ATR参数表.xlsx',
      currentPath: '/金融双界面卡规范/个人化与密钥脚本/',
      fileType: 'xlsx',
      fileSize: 486200,
      reqCode: '',
      projectId: 'PRJ-2026-BK08',
      projectName: 'PRJ-2026-BK08 · 国有大行金融IC卡',
      tags: ['finance_dual', 'perso_script'],
      remark: '等待审批中心归档签发',
      createBy: 'zhangwenbo',
      createByNickName: '张文博',
      createTime: '2026-12-02 17:15',
      auditStatus: '30',
      deleteFlag: '0',
      currentVersionOriginalName: '',
      currentVersionNumber: '1.0',
      currentVersionDeleteFlag: '0',
      currentVersionCreateBy: '',
      currentVersionCreateByNickName: '',
      currentVersionCreateTime: '',
      latestVersionAuditStatus: '30',
      hasPendingAudit: '0',
      hasPendingVersion: '0',
    },

    // Level 1 inside /三代社保卡规范/
    {
      fileId: 'file-201',
      parentId: 'dir-ss14',
      isFolder: '0',
      fileName: '省级三代社保卡COS配置要求.pdf',
      currentPath: '/三代社保卡规范/',
      fileType: 'pdf',
      fileSize: 3260400,
      reqCode: 'REQ-20261202-0039',
      projectId: 'PRJ-2026-SS14',
      projectName: 'PRJ-2026-SS14 · 省级三代社保卡',
      tags: ['social_security', 'cos_firmware', 'hsm_kms'],
      remark: '明确省级主控密钥分散因子拼接顺序及加密机通讯端口回写格式',
      createBy: 'lisiqi',
      createByNickName: '李思琪',
      createTime: '2026-12-02 11:05',
      auditStatus: '40',
      deleteFlag: '0',
      currentVersionOriginalName: '省级三代社保卡芯片COS配置及密钥分散要求_V1.8.pdf',
      currentVersionNumber: '1.8',
      currentVersionDeleteFlag: '0',
      currentVersionCreateBy: 'lisiqi',
      currentVersionCreateByNickName: '李思琪',
      currentVersionCreateTime: '2026-12-02 11:05',
      latestVersionAuditStatus: '40',
      hasPendingAudit: '0',
      hasPendingVersion: '0',
    },
    {
      fileId: 'file-202',
      parentId: 'dir-ss14',
      isFolder: '0',
      fileName: '社保卡生物特征模板存储分区补充说明.docx',
      currentPath: '/三代社保卡规范/',
      fileType: 'docx',
      fileSize: 1124000,
      reqCode: '',
      projectId: 'PRJ-2026-SS14',
      projectName: 'PRJ-2026-SS14 · 省级三代社保卡',
      tags: ['social_security', 'cos_firmware'],
      remark: '提交审核中，尚未完成归档',
      createBy: 'lisiqi',
      createByNickName: '李思琪',
      createTime: '2026-12-03 09:10',
      auditStatus: '10',
      deleteFlag: '0',
      currentVersionOriginalName: '社保卡生物特征模板存储分区补充说明_V1.0.docx',
      currentVersionNumber: '1.0',
      currentVersionDeleteFlag: '0',
      currentVersionCreateBy: 'lisiqi',
      currentVersionCreateByNickName: '李思琪',
      currentVersionCreateTime: '2026-12-03 09:10',
      latestVersionAuditStatus: '10',
      hasPendingAudit: '0',
      hasPendingVersion: '0',
    },
    {
      fileId: 'file-203',
      parentId: 'dir-ss14',
      isFolder: '0',
      fileName: '非标读卡器通道兼容草案.txt',
      currentPath: '/三代社保卡规范/',
      fileType: 'txt',
      fileSize: 38400,
      reqCode: '',
      projectId: 'PRJ-2026-SS14',
      projectName: 'PRJ-2026-SS14 · 省级三代社保卡',
      tags: ['cos_firmware'],
      remark: '已驳回：SCARDCONTEXT 不可直传，请改用 uint64_t 通道句柄',
      createBy: 'wanghaitao',
      createByNickName: '王海涛',
      createTime: '2026-11-28 15:40',
      auditStatus: '20',
      deleteFlag: '0',
      currentVersionOriginalName: '非标读卡器通道兼容草案_V0.9.txt',
      currentVersionNumber: '0.9',
      currentVersionDeleteFlag: '1',
      currentVersionCreateBy: 'wanghaitao',
      currentVersionCreateByNickName: '王海涛',
      currentVersionCreateTime: '2026-11-28 15:40',
      latestVersionAuditStatus: '20',
      hasPendingAudit: '0',
      hasPendingVersion: '0',
    },

    // Level 1 inside /全国交通一卡通/
    {
      fileId: 'file-301',
      parentId: 'dir-tr03',
      isFolder: '0',
      fileName: '全国交通一卡通互联互通CPU卡制卡单.pdf',
      currentPath: '/全国交通一卡通/',
      fileType: 'pdf',
      fileSize: 5412000,
      reqCode: 'REQ-20261201-0036',
      projectId: 'PRJ-2026-TR03',
      projectName: 'PRJ-2026-TR03 · 交通互联互通CPU卡',
      tags: ['traffic_interconnect', 'cos_firmware', 'perso_script'],
      remark: '同步交通部最新部标钱包圈存限额及多城市白名单索引结构',
      createBy: 'chenzhiyuan',
      createByNickName: '陈志远',
      createTime: '2026-12-01 17:42',
      auditStatus: '60',
      deleteFlag: '0',
      currentVersionOriginalName: '全国交通一卡通互联互通CPU卡制卡与个人化单_V3.0.pdf',
      currentVersionNumber: '3.0',
      currentVersionDeleteFlag: '0',
      currentVersionCreateBy: 'chenzhiyuan',
      currentVersionCreateByNickName: '陈志远',
      currentVersionCreateTime: '2026-12-01 17:42',
      latestVersionAuditStatus: '60',
      hasPendingAudit: '0',
      hasPendingVersion: '0',
    },

    // Level 1 inside /海外EMV卡基工艺/
    {
      fileId: 'file-401',
      parentId: 'dir-ov11',
      isFolder: '0',
      fileName: '海外EMV接触式借记卡封装工艺单.zip',
      currentPath: '/海外EMV卡基工艺/',
      fileType: 'zip',
      fileSize: 12480000,
      reqCode: 'REQ-20261127-0025',
      projectId: 'PRJ-2026-OV11',
      projectName: 'PRJ-2026-OV11 · 东南亚EMV借记卡',
      tags: ['emv_overseas'],
      remark: '含背面磁条抗磁参数、激光刻码字高公差及丝印 AI 矢量图',
      createBy: 'pigzhu',
      createByNickName: 'pigzhu',
      createTime: '2026-11-27 14:35',
      auditStatus: '40',
      deleteFlag: '0',
      currentVersionOriginalName: '海外EMV接触式借记卡丝印规范与封装工艺单_V1.4.zip',
      currentVersionNumber: '1.4',
      currentVersionDeleteFlag: '0',
      currentVersionCreateBy: 'pigzhu',
      currentVersionCreateByNickName: 'pigzhu',
      currentVersionCreateTime: '2026-11-27 14:35',
      latestVersionAuditStatus: '40',
      hasPendingAudit: '0',
      hasPendingVersion: '0',
    },
  ]
}

function createInitialVersions(): Record<string, RequirementVersionItem[]> {
  return {
    'file-101': [
      {
        versionId: 'ver-101-24',
        fileId: 'file-101',
        originalName: '某国有大行双界面金融IC卡个人化生产规范_V2.4_草稿.docx',
        fileName: 'HB-REQ-BK08-主规范_v2.4.docx',
        versionName: 'V2.4 待审修订版',
        versionNumber: '2.4',
        versionDesc: '补充加密机超时重连说明，等待审批中心复核',
        isCurrent: '0',
        auditStatus: '10',
        deleteFlag: '0',
        tags: ['finance_dual', 'perso_script', 'hsm_kms'],
        fileSize: 2910400,
        downloadCount: 2,
        createBy: 'pigzhu',
        createByNickName: 'pigzhu',
        createTime: '2026-12-03 10:15',
      },
      {
        versionId: 'ver-101-23',
        fileId: 'file-101',
        originalName: '某国有大行双界面金融IC卡个人化生产规范_V2.3.docx',
        fileName: 'HB-REQ-BK08-主规范_v2.3.docx',
        versionName: 'V2.3 正式生效版',
        versionNumber: '2.3',
        versionDesc: '更新个人化标签校验规则与 1024 字节返回缓冲边界定义',
        isCurrent: '1',
        auditStatus: '40',
        deleteFlag: '0',
        tags: ['finance_dual', 'perso_script', 'hsm_kms'],
        fileSize: 2845120,
        downloadCount: 38,
        createBy: 'pigzhu',
        createByNickName: 'pigzhu',
        createTime: '2026-12-02 14:20',
      },
      {
        versionId: 'ver-101-22',
        fileId: 'file-101',
        originalName: '某国有大行双界面金融IC卡个人化生产规范_V2.2.docx',
        fileName: 'HB-REQ-BK08-主规范_v2.2.docx',
        versionName: 'V2.2 管理员直传版',
        versionNumber: '2.2',
        versionDesc: '调整天线调谐及非接读卡超时参数',
        isCurrent: '0',
        auditStatus: '60',
        deleteFlag: '0',
        tags: ['finance_dual', 'perso_script'],
        fileSize: 2710000,
        downloadCount: 19,
        createBy: 'zhangwenbo',
        createByNickName: '张文博',
        createTime: '2026-11-26 10:05',
      },
      {
        versionId: 'ver-101-21',
        fileId: 'file-101',
        originalName: '某国有大行双界面金融IC卡个人化生产规范_V2.1.docx',
        fileName: 'HB-REQ-BK08-主规范_v2.1.docx',
        versionName: 'V2.1 退回版本',
        versionNumber: '2.1',
        versionDesc: '缺少国密 SM4 分散算法示例',
        isCurrent: '0',
        auditStatus: '20',
        deleteFlag: '1',
        tags: ['finance_dual'],
        fileSize: 2480000,
        downloadCount: 5,
        createBy: 'zhangwenbo',
        createByNickName: '张文博',
        createTime: '2026-11-18 11:30',
      },
    ],
    'file-111': [
      {
        versionId: 'ver-111-15',
        fileId: 'file-111',
        originalName: '国密SM2_SM4加密机64位句柄与报文接口规范_V1.5.pdf',
        fileName: '国密SM2_SM4加密机接口规范_v1.5.pdf',
        versionName: 'V1.5 完结归档版',
        versionNumber: '1.5',
        versionDesc: '明确 x86/x64 统一使用 8 字节 uint64_t 通道句柄',
        isCurrent: '1',
        auditStatus: '60',
        deleteFlag: '0',
        tags: ['hsm_kms', 'perso_script'],
        fileSize: 1984320,
        downloadCount: 44,
        createBy: 'pigzhu',
        createByNickName: 'pigzhu',
        createTime: '2026-12-01 15:22',
        hasPendingAudit: '1',
      },
    ],
  }
}

function createInitialTimelines(): Record<string, RequirementTimelineData> {
  return {
    'file-101': {
      checks: [
        {
          checkResult: '1',
          checkRemark: '同意归档并保留 V2.3 为当前生效规范，V2.4 进入审核队列',
          checkBy: 'zhangwenbo',
          checkByName: '张文博',
          checkTime: '2026-12-02 14:25',
        },
        {
          checkResult: '2',
          checkRemark: 'V2.1 缺少 SM4 密钥分散边界描述，请补充后重提',
          checkBy: 'lisiqi',
          checkByName: '李思琪',
          checkTime: '2026-11-18 14:00',
        },
      ],
      logs: [
        {
          operType: 'upload_version',
          remark: '提交新版本 V2.4_草稿（待审核）',
          operUserName: 'pigzhu',
          operUserNickName: 'pigzhu',
          operTime: '2026-12-03 10:15',
        },
        {
          operType: 'archive',
          remark: '归档生成需求编号 REQ-20261202-0041',
          operUserName: 'zhangwenbo',
          operUserNickName: '张文博',
          operTime: '2026-12-02 14:26',
        },
        {
          operType: 'set_tag',
          remark: '同步业务标签：金融双界面卡、个人化脚本、加密机与密钥',
          operUserName: 'pigzhu',
          operUserNickName: 'pigzhu',
          operTime: '2026-12-02 14:22',
        },
        {
          operType: 'upload',
          remark: '初始规范上传至 /金融双界面卡规范/',
          operUserName: 'zhangwenbo',
          operUserNickName: '张文博',
          operTime: '2026-11-12 16:40',
        },
      ],
    },
  }
}

function sleep(ms = 180): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, ms))
}

function getExtFromName(name: string): string {
  const idx = name.lastIndexOf('.')
  return idx > 0 ? name.slice(idx + 1).toLowerCase() : ''
}

function stripFirstSegment(relPath: string): string {
  const idx = relPath.indexOf('/')
  return idx === -1 ? relPath : relPath.slice(idx + 1)
}

export interface MockManageAdapter {
  handlers: ManageDataHandlers
  resetMockState: () => void
}

export function createMockManageAdapter(
  onNotify?: (kind: 'success' | 'info' | 'warning', text: string) => void,
): MockManageAdapter {
  let rows = createInitialRows()
  let versionsMap = createInitialVersions()
  let timelinesMap = createInitialTimelines()
  let idSeq = 900

  const nextId = (prefix: string) => `${prefix}-${++idSeq}`

  const findFolderByPath = (path: string): RequirementFileRow | undefined => {
    const normalized = normalizeDirPath(path)
    return rows.find((r) => r.isFolder === '1' && normalizeDirPath(r.currentPath) === normalized)
  }

  const ensureFolderChain = (
    basePath: string,
    baseParentId: string,
    segments: string[],
    projectName: string,
    tags: string[],
  ): { folderId: string; folderPath: string } => {
    let curPath = normalizeDirPath(basePath)
    let curParentId = baseParentId || 'root'

    for (const seg of segments) {
      const targetPath = curPath === '/' ? `/${seg}/` : `${curPath}${seg}/`
      const existing = rows.find(
        (r) =>
          r.isFolder === '1' &&
          r.deleteFlag !== '1' &&
          normalizeDirPath(r.currentPath) === targetPath,
      )
      if (existing) {
        curPath = normalizeDirPath(existing.currentPath)
        curParentId = existing.fileId
      } else {
        const newId = nextId('dir')
        const created: RequirementFileRow = {
          fileId: newId,
          parentId: curParentId,
          isFolder: '1',
          fileName: seg,
          currentPath: targetPath,
          fileType: '',
          fileSize: 0,
          reqCode: '',
          projectId: '',
          projectName,
          tags: [...tags],
          remark: '',
          createBy: 'pigzhu',
          createByNickName: 'pigzhu',
          createTime: '2026-12-03 17:30',
          auditStatus: '',
          deleteFlag: '0',
          currentVersionOriginalName: '',
          currentVersionNumber: '',
          currentVersionDeleteFlag: '0',
          currentVersionCreateBy: '',
          currentVersionCreateByNickName: '',
          currentVersionCreateTime: '',
          latestVersionAuditStatus: '',
          hasPendingAudit: '0',
          hasPendingVersion: '0',
        }
        rows = [created, ...rows]
        curPath = targetPath
        curParentId = newId
      }
    }

    return { folderId: curParentId, folderPath: curPath }
  }

  const getDirectParentPathOfFile = (r: RequirementFileRow): string => {
    if (r.isFolder === '0') {
      return normalizeDirPath(r.currentPath)
    }
    const norm = normalizeDirPath(r.currentPath)
    if (norm === '/') return '/'
    const parts = norm.split('/').filter(Boolean)
    parts.pop()
    return parts.length ? `/${parts.join('/')}/` : '/'
  }

  const getDescendantsRecursive = (dirPath: string): RequirementFileRow[] => {
    const norm = normalizeDirPath(dirPath)
    return rows.filter((r) => {
      if (r.isFolder === '1') {
        const rp = normalizeDirPath(r.currentPath)
        return rp !== norm && rp.startsWith(norm)
      }
      return normalizeDirPath(r.currentPath).startsWith(norm)
    })
  }

  const ensureVersionsForFile = (file: RequirementFileRow): RequirementVersionItem[] => {
    if (!versionsMap[file.fileId]) {
      versionsMap[file.fileId] = [
        {
          versionId: nextId('ver'),
          fileId: file.fileId,
          originalName: file.currentVersionOriginalName || file.fileName,
          fileName: file.fileName,
          versionName: `V${file.currentVersionNumber || '1.0'}`,
          versionNumber: file.currentVersionNumber || '1.0',
          versionDesc: file.remark || '当前版本规范文档',
          isCurrent: '1',
          auditStatus: file.auditStatus || '40',
          deleteFlag: file.currentVersionDeleteFlag || '0',
          tags: [...file.tags],
          fileSize: file.fileSize,
          downloadCount: 12,
          createBy: file.currentVersionCreateBy || file.createBy,
          createByNickName: file.currentVersionCreateByNickName || file.createByNickName,
          createTime: file.currentVersionCreateTime || file.createTime,
        },
      ]
    }
    return versionsMap[file.fileId]!
  }

  const handlers: ManageDataHandlers = {
    async fetchList(query) {
      await sleep(160)
      const normParentPath = normalizeDirPath(query.parentPath || '/')
      const hideInvalid = query.hideInvalid === '1'
      const kw = (query.keyword || '').trim().toLowerCase()

      const currentFolderRow = normParentPath === '/' ? null : findFolderByPath(normParentPath)
      const directRows = rows.filter((r) => {
        if (hideInvalid && r.deleteFlag === '1') return false
        return getDirectParentPathOfFile(r) === normParentPath
      })

      let resultRows = directRows
      if (kw) {
        // Backend behavior: return direct files matching keyword AND direct folders that contain matching descendants
        resultRows = directRows.filter((r) => {
          const selfMatch =
            r.fileName.toLowerCase().includes(kw) ||
            (r.currentVersionOriginalName || '').toLowerCase().includes(kw) ||
            (r.reqCode || '').toLowerCase().includes(kw)
          if (r.isFolder !== '1') return selfMatch
          if (selfMatch) return true
          const descendants = getDescendantsRecursive(r.currentPath)
          return descendants.some((d) => {
            if (hideInvalid && d.deleteFlag === '1') return false
            return (
              d.fileName.toLowerCase().includes(kw) ||
              (d.currentVersionOriginalName || '').toLowerCase().includes(kw) ||
              (d.reqCode || '').toLowerCase().includes(kw)
            )
          })
        })
      }

      // Folders first, then files sorted by time desc
      const sorted = [...resultRows].sort((a, b) => {
        if (a.isFolder !== b.isFolder) return a.isFolder === '1' ? -1 : 1
        return (b.currentVersionCreateTime || b.createTime).localeCompare(
          a.currentVersionCreateTime || a.createTime,
        )
      })

      return {
        rows: sorted.map((r) => ({ ...r, tags: [...r.tags] })),
        total: sorted.length,
        currentFolder: currentFolderRow
          ? {
              fileId: currentFolderRow.fileId,
              projectName: currentFolderRow.projectName,
              tags: [...currentFolderRow.tags],
            }
          : null,
      }
    },

    async fetchVersions(fileId) {
      await sleep(140)
      const file = rows.find((r) => r.fileId === fileId)
      if (!file) return []
      return ensureVersionsForFile(file).map((v) => ({ ...v, tags: [...v.tags] }))
    },

    async fetchTimeline(fileId) {
      await sleep(140)
      const file = rows.find((r) => r.fileId === fileId)
      if (timelinesMap[fileId]) {
        return {
          checks: [...timelinesMap[fileId]!.checks],
          logs: [...timelinesMap[fileId]!.logs],
        }
      }
      return {
        checks: file?.auditStatus && Number(file.auditStatus) >= 30
          ? [
              {
                checkResult: file.auditStatus === '20' ? '2' : '1',
                checkRemark: file.auditStatus === '20' ? '规范细节需补充完善' : '审核通过，符合产线规范',
                checkBy: 'zhangwenbo',
                checkByName: '张文博',
                checkTime: file.createTime,
              },
            ]
          : [],
        logs: file
          ? [
              {
                operType: 'upload',
                remark: `上传至 ${file.currentPath}`,
                operUserName: file.createBy,
                operUserNickName: file.createByNickName,
                operTime: file.createTime,
              },
            ]
          : [],
      }
    },

    async fetchDirTree() {
      await sleep(100)
      return rows
        .filter((r) => r.isFolder === '1' && r.deleteFlag !== '1')
        .map<DirTreeNode>((r) => ({
          fileId: r.fileId,
          parentId: r.parentId,
          fileName: r.fileName,
          currentPath: normalizeDirPath(r.currentPath),
          projectName: r.projectName,
          tags: [...r.tags],
        }))
    },

    async fetchAuditUsers() {
      await sleep(80)
      return [...MOCK_AUDIT_USERS]
    },

    async fetchBusinessTags() {
      await sleep(60)
      return [...MOCK_BUSINESS_TAGS]
    },

    async createFolder(payload) {
      await sleep(180)
      const basePath = normalizeDirPath(payload.parentPath)
      const targetPath =
        basePath === '/' ? `/${payload.fileName.trim()}/` : `${basePath}${payload.fileName.trim()}/`
      const dup = rows.some(
        (r) =>
          r.isFolder === '1' &&
          r.deleteFlag !== '1' &&
          normalizeDirPath(r.currentPath) === targetPath,
      )
      if (dup) {
        throw new Error(`目录 "${payload.fileName}" 已存在`)
      }
      const newFolder: RequirementFileRow = {
        fileId: nextId('dir'),
        parentId: payload.parentId || 'root',
        isFolder: '1',
        fileName: payload.fileName.trim(),
        currentPath: targetPath,
        fileType: '',
        fileSize: 0,
        reqCode: '',
        projectId: '',
        projectName: payload.projectName.trim(),
        tags: [...payload.tags],
        remark: payload.remark.trim(),
        createBy: 'pigzhu',
        createByNickName: 'pigzhu',
        createTime: '2026-12-03 17:32',
        auditStatus: '',
        deleteFlag: '0',
        currentVersionOriginalName: '',
        currentVersionNumber: '',
        currentVersionDeleteFlag: '0',
        currentVersionCreateBy: '',
        currentVersionCreateByNickName: '',
        currentVersionCreateTime: '',
        latestVersionAuditStatus: '',
        hasPendingAudit: '0',
        hasPendingVersion: '0',
      }
      rows = [newFolder, ...rows]
    },

    async uploadBatch(payload) {
      await sleep(280)
      const results: UploadBatchItemResult[] = []
      const basePath = normalizeDirPath(payload.parentPath)

      for (const draft of payload.files) {
        const finalName = `${draft.baseName.trim()}${draft.ext ? `.${draft.ext}` : ''}`
        let rel = draft.relativePath || finalName
        if (payload.mode === 'folder' && payload.stripTopLevel) {
          rel = stripFirstSegment(rel)
        }
        const segs = rel.split('/').filter(Boolean)
        segs.pop() // remove original file name

        if (basePath === '/' && segs.length === 0) {
          results.push({
            fileName: finalName,
            relativePath: rel,
            code: 500,
            message: '根目录不能直接存放裸文件，请先进入或包含项目子目录',
          })
          continue
        }

        const { folderId, folderPath } = ensureFolderChain(
          basePath,
          payload.parentId || 'root',
          segs,
          payload.projectName,
          payload.tags,
        )

        const duplicate = rows.find(
          (r) =>
            r.isFolder === '0' &&
            r.deleteFlag !== '1' &&
            normalizeDirPath(r.currentPath) === folderPath &&
            r.fileName === finalName,
        )
        if (duplicate) {
          results.push({
            fileName: finalName,
            relativePath: `${folderPath}${finalName}`,
            code: 200,
            skipped: true,
            message: '目录内已存在同名同内容文件，已自动跳过',
          })
          continue
        }

        const newFileId = nextId('file')
        const newRow: RequirementFileRow = {
          fileId: newFileId,
          parentId: folderId,
          isFolder: '0',
          fileName: finalName,
          currentPath: folderPath,
          fileType: draft.ext || getExtFromName(finalName),
          fileSize: draft.size || 1024,
          reqCode: '',
          projectId: '',
          projectName: payload.projectName,
          tags: [...payload.tags],
          remark: payload.remark,
          createBy: 'pigzhu',
          createByNickName: 'pigzhu',
          createTime: '2026-12-03 17:32',
          auditStatus: '40',
          deleteFlag: '0',
          currentVersionOriginalName: finalName,
          currentVersionNumber: '1.0',
          currentVersionDeleteFlag: '0',
          currentVersionCreateBy: 'pigzhu',
          currentVersionCreateByNickName: 'pigzhu',
          currentVersionCreateTime: '2026-12-03 17:32',
          latestVersionAuditStatus: '40',
          hasPendingAudit: '0',
          hasPendingVersion: '0',
        }
        rows = [newRow, ...rows]
        results.push({
          fileName: finalName,
          relativePath: `${folderPath}${finalName}`,
          code: 200,
          message: '上传成功',
        })
      }

      return results
    },

    async uploadNewVersion(payload) {
      await sleep(220)
      const file = rows.find((r) => r.fileId === payload.fileId)
      if (!file) throw new Error('目标文件不存在')
      if (file.hasPendingVersion === '1') {
        throw new Error('当前文件已有待审核的新版本，请等待审核完成后再提交')
      }

      const list = ensureVersionsForFile(file)
      const latestVerNum = Number.parseFloat(list[0]?.versionNumber || '1.0') || 1.0
      const nextVersionNumber = (latestVerNum + 0.1).toFixed(1)
      const isDirectEffective = false // Simulate standard pending audit flow (requireAudit=true)

      const newVer: RequirementVersionItem = {
        versionId: nextId('ver'),
        fileId: file.fileId,
        originalName: payload.file.name,
        fileName: `${file.fileName.replace(/\.[^.]+$/, '')}_v${nextVersionNumber}.${getExtFromName(payload.file.name) || file.fileType || 'pdf'}`,
        versionName: `V${nextVersionNumber}`,
        versionNumber: nextVersionNumber,
        versionDesc: payload.versionDesc.trim(),
        isCurrent: isDirectEffective ? '1' : '0',
        auditStatus: isDirectEffective ? '60' : '10',
        deleteFlag: '0',
        tags: [...payload.tags],
        fileSize: payload.file.size || 204800,
        downloadCount: 0,
        createBy: 'pigzhu',
        createByNickName: 'pigzhu',
        createTime: '2026-12-03 17:33',
      }

      versionsMap[file.fileId] = [newVer, ...list]
      file.hasPendingVersion = isDirectEffective ? '0' : '1'
      file.latestVersionAuditStatus = newVer.auditStatus

      return {
        requireAudit: !isDirectEffective,
        versionNumber: nextVersionNumber,
        message: isDirectEffective
          ? `管理员直传新版本 V${nextVersionNumber} 已直接生效`
          : `已上传新版本 V${nextVersionNumber}，当前为待审核状态，审核通过前沿用原生效版本`,
      }
    },

    async updateTags(payload) {
      await sleep(160)
      if (payload.targetType === 'version' && payload.versionId) {
        const list = versionsMap[payload.fileId] || []
        const ver = list.find((v) => v.versionId === payload.versionId)
        if (ver) {
          ver.tags = [...payload.tags]
        }
        return
      }

      const row = rows.find((r) => r.fileId === payload.fileId)
      if (!row) return
      row.tags = [...payload.tags]

      if (row.isFolder === '1') {
        const dirPrefix = normalizeDirPath(row.currentPath)
        rows.forEach((child) => {
          if (child.fileId !== row.fileId && normalizeDirPath(child.currentPath).startsWith(dirPrefix)) {
            child.tags = [...payload.tags]
          }
        })
      } else {
        const list = versionsMap[row.fileId]
        const curVer = list?.find((v) => v.isCurrent === '1')
        if (curVer) {
          curVer.tags = [...payload.tags]
        }
      }
    },

    async movePath(payload) {
      await sleep(180)
      const file = rows.find((r) => r.fileId === payload.fileId)
      const targetFolder = findFolderByPath(payload.targetPath)
      if (!file || !targetFolder) {
        throw new Error('目标路径不存在，请从目录树中选择有效目录')
      }
      file.parentId = targetFolder.fileId
      file.currentPath = normalizeDirPath(targetFolder.currentPath)
      if (targetFolder.projectName) {
        file.projectName = targetFolder.projectName
      }
    },

    async submitInvalidAudit(payload) {
      await sleep(200)
      const file = rows.find((r) => r.fileId === payload.fileId)
      if (!file) return
      if (payload.versionId) {
        const ver = (versionsMap[payload.fileId] || []).find((v) => v.versionId === payload.versionId)
        if (ver) ver.hasPendingAudit = '1'
      } else {
        file.hasPendingAudit = '1'
      }
    },

    async restoreFile(row) {
      await sleep(150)
      const target = rows.find((r) => r.fileId === row.fileId)
      if (target) {
        target.deleteFlag = '0'
        target.hasPendingAudit = '0'
      }
    },

    async restoreVersion(version) {
      await sleep(150)
      const list = versionsMap[version.fileId] || []
      const target = list.find((v) => v.versionId === version.versionId)
      if (target) {
        target.deleteFlag = '0'
        target.hasPendingAudit = '0'
      }
    },

    async deleteFile(row) {
      await sleep(160)
      rows = rows.filter((r) => r.fileId !== row.fileId)
      delete versionsMap[row.fileId]
    },

    async deleteFolder(row) {
      await sleep(180)
      const prefix = normalizeDirPath(row.currentPath)
      rows = rows.filter(
        (r) => r.fileId !== row.fileId && !normalizeDirPath(r.currentPath).startsWith(prefix),
      )
    },

    async batchDelete(targetRows) {
      await sleep(220)
      const ids = new Set(targetRows.filter((r) => r.isFolder !== '1').map((r) => r.fileId))
      rows = rows.filter((r) => !ids.has(r.fileId))
      return {
        successCount: ids.size,
        failCount: 0,
        message: `已完成 ${ids.size} 个文件的批量删除（Mock 演示）`,
      }
    },

    async deleteVersion(version) {
      await sleep(160)
      const list = (versionsMap[version.fileId] || []).filter((v) => v.versionId !== version.versionId)
      versionsMap[version.fileId] = list
      if (list.length === 0) {
        rows = rows.filter((r) => r.fileId !== version.fileId)
        delete versionsMap[version.fileId]
        return { fileDeleted: true }
      }
      return { fileDeleted: false }
    },

    async downloadFile(row) {
      await sleep(120)
      const name = row.isFolder === '1' ? `${row.fileName}.zip` : row.currentVersionOriginalName || row.fileName
      onNotify?.('success', `已触发模拟下载：${name}`)
    },

    async batchDownload(targetRows) {
      await sleep(160)
      onNotify?.('success', `已触发 ${targetRows.length} 个文件的模拟打包下载（文件打包下载.zip）`)
    },

    async downloadVersion(version) {
      await sleep(120)
      onNotify?.('success', `已触发版本模拟下载：${version.originalName || version.fileName} (v${version.versionNumber})`)
    },

    openReplacePage() {
      onNotify?.('info', '替换归档件入口已预留（旧版独立路由 /aux/replacereq，待 Codex 接入新路由）')
    },
  }

  return {
    handlers,
    resetMockState() {
      rows = createInitialRows()
      versionsMap = createInitialVersions()
      timelinesMap = createInitialTimelines()
    },
  }
}
