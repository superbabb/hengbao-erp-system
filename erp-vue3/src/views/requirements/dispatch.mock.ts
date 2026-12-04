import type {
  DevUserOption,
  DispatchOperLogItem,
  DispatchOtherFileItem,
  DispatchProcessStep,
  DispatchProjectCandidate,
  DispatchReqItemsResult,
  DispatchScenarioPreset,
  GroupCode,
  LineTypeCode,
  ParsedDispatchQuery,
  ProcessDispatchHandlers,
  SubmitDispatchPayload,
  SubmitDispatchResult,
  TerminateDispatchLinePayload,
} from './dispatch.types'
import { GROUP_LINES, LINE_LABELS, hasRealFileId } from './dispatch.types'

function sleep(ms = 120): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, ms))
}

function nowDateTimeString(): string {
  const d = new Date()
  const p = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`
}

function triggerMockDownload(fileName: string, content: string): void {
  const blob = new Blob([content], { type: 'text/plain;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const anchor = document.createElement('a')
  anchor.href = url
  anchor.download = fileName
  document.body.appendChild(anchor)
  anchor.click()
  document.body.removeChild(anchor)
  setTimeout(() => URL.revokeObjectURL(url), 800)
}

export const DISPATCH_SCENARIO_PRESETS: DispatchScenarioPreset[] = [
  {
    key: 'single_system',
    label: '系统组 · 单需求',
    badge: '待归并项目',
    description: '单张已归档需求表进入系统线派发：支持检索已有项目或按名称新建，可顺带合并同组其他待派表',
    query: {
      groupCode: 'system',
      fileId: 'file-disp-single',
      assignId: 'assign-disp-single',
      fileName: '城市交通互联互通二维码刷卡脱机参数规范_V1.2.docx',
      reqCode: 'REQ-20261203-0052',
    },
  },
  {
    key: 'multi_system',
    label: '系统组 · 多需求合并',
    badge: '项目已锁定属性',
    description: '从合并项目行进入：自动预填项目并带出 A/B/C/D 类、分类与施工单号，同时预选多张关联需求表',
    query: {
      groupCode: 'system',
      fileId: 'file-112',
      assignId: 'assign-pd-sys-1',
      fileName: '银联非接快速通道ATR参数表.xlsx',
      reqCode: 'REQ-20261202-0046',
      projectId: 'PRJ-2026-BK08',
      projectName: 'PRJ-2026-BK08 · 国有大行金融IC卡',
      fileIds: 'file-112,file-113',
    },
  },
  {
    key: 'temp_system',
    label: '系统组 · 临时派单',
    badge: '需求列表补录',
    description: '临时派单入口：展示开发需求列表编辑器（带项目级兜底提示）与同项目已归档表「一起派」多选',
    query: {
      groupCode: 'system',
      fileId: 'file-201',
      fileName: '省级三代社保卡COS配置要求.pdf',
      reqCode: 'REQ-20261202-0039',
      projectId: 'PRJ-2026-SS14',
      projectName: 'PRJ-2026-SS14 · 省级三代社保卡',
      temp: 1,
      fileIds: 'file-201,file-203',
    },
  },
  {
    key: 'industrial',
    label: '工业化 · 逐工序',
    badge: '双支线二选一',
    description: '工业化组双支线串行工作台：已开工一条支线时锁定另一条，支持按序派人及「结束本线」收口',
    query: {
      groupCode: 'industrial',
      fileId: 'file-402',
      assignId: 'assign-pd-ind-1',
      fileName: '海外EMV金属复合卡激光刻码防伪纹工艺单.pdf',
      reqCode: 'REQ-20261202-0042',
    },
  },
  {
    key: 'no_req',
    label: '无需求表建任务',
    badge: '临时建单',
    description: '无需关联需求表：直接填写项目类型、分类、可选项目名与开发需求清单，提交即生成任务编号',
    query: {
      groupCode: 'system',
      noReq: '1',
      fileName: '（无需求表）',
    },
  },
]

const MOCK_DEV_USERS: Record<string, DevUserOption[]> = {
  system: [
    { userId: '201', userName: 'D4164', nickName: '汤炳俊' },
    { userId: '202', userName: 'D4746', nickName: '林志远' },
    { userId: '203', userName: 'D5012', nickName: '周琳琳' },
    { userId: '204', userName: 'pigzhu', nickName: 'pigzhu' },
  ],
  industrial: [
    { userId: '301', userName: 'G2108', nickName: '陈启明' },
    { userId: '302', userName: 'G2245', nickName: '沈嘉慧' },
    { userId: '303', userName: 'G2390', nickName: '赵宇航' },
  ],
  data: [
    { userId: '401', userName: 'S1024', nickName: '吴敏' },
    { userId: '402', userName: 'S1088', nickName: '郑宇' },
  ],
}

interface ProcessTemplateItem {
  processCode: string
  processName: string
  needAttach: '0' | '1'
}

const LINE_PROCESS_TEMPLATES: Record<string, ProcessTemplateItem[]> = {
  system: [{ processCode: 'sys_dev', processName: '系统线个人化开发', needAttach: '0' }],
  data: [{ processCode: 'data_deploy', processName: '更新生产配置', needAttach: '0' }],
  industrial_dev: [
    { processCode: 'ind_dev', processName: '工业化开发', needAttach: '0' },
    { processCode: 'ind_checklist', processName: '检测表开发', needAttach: '1' },
    { processCode: 'ind_package', processName: '组工业化包', needAttach: '0' },
    { processCode: 'ind_inspect', processName: '送检出送检报告', needAttach: '1' },
  ],
  industrial_test: [{ processCode: 'ind_ppt_test', processName: 'PPT测试', needAttach: '1' }],
}

function buildCleanSteps(lineType: LineTypeCode, forceDispatchable = false): DispatchProcessStep[] {
  const lineLabel =
    GROUP_LINES.system?.find((l) => l.lineType === lineType)?.label ||
    GROUP_LINES.industrial?.find((l) => l.lineType === lineType)?.label ||
    GROUP_LINES.data?.find((l) => l.lineType === lineType)?.label ||
    LINE_LABELS[lineType] ||
    lineType
  const templates = LINE_PROCESS_TEMPLATES[lineType] || []
  return templates.map((tpl, idx) => ({
    processId: null,
    processCode: tpl.processCode,
    processName: tpl.processName,
    lineType,
    lineLabel,
    seqNo: null,
    needAttach: tpl.needAttach,
    dispatched: false,
    finished: false,
    dispatchable: forceDispatchable || idx === 0,
    notApplicable: false,
    previousRoundClosed: false,
    status: null,
    devUserName: '',
    devUserNickName: '',
    devFinishTime: '',
    devRemark: '',
  }))
}

function recomputeSerialDispatchable(steps: DispatchProcessStep[]): DispatchProcessStep[] {
  let prevFinished = true
  return steps.map((s) => {
    const isFinished = s.finished || s.status === '2' || s.status === '9'
    const canDispatch = !s.dispatched && !isFinished && prevFinished
    prevFinished = isFinished
    return {
      ...s,
      finished: isFinished,
      dispatchable: canDispatch,
    }
  })
}

export function createMockProcessDispatchHandlers(options?: {
  onGoBack?: (query: ParsedDispatchQuery) => void
}): ProcessDispatchHandlers {
  const projects: DispatchProjectCandidate[] = [
    {
      projectId: 'PRJ-2026-BK08',
      projectName: 'PRJ-2026-BK08 · 国有大行金融IC卡',
      fileCount: 4,
      taskCount: 2,
      lastAssignTime: '2026-12-02 16:40:00',
      lastDate: '2026-12-02',
      projectType: 'A',
      category: 'FINANCE',
      orderNo: 'WO-2026-1182',
    },
    {
      projectId: 'PRJ-2026-SS14',
      projectName: 'PRJ-2026-SS14 · 省级三代社保卡',
      fileCount: 3,
      taskCount: 1,
      lastAssignTime: '2026-12-01 11:20:00',
      lastDate: '2026-12-01',
      projectType: 'B',
      category: 'SOCIAL',
      orderNo: 'WO-2026-1190',
    },
    {
      projectId: 'PRJ-2026-TR03',
      projectName: 'PRJ-2026-TR03 · 地铁互联互通一卡通',
      fileCount: 2,
      taskCount: 1,
      lastAssignTime: '2026-11-29 15:10:00',
      lastDate: '2026-11-29',
      projectType: 'B',
      category: 'COMM',
      orderNo: 'WO-2026-1165',
    },
    {
      projectId: 'PRJ-2026-BX09',
      projectName: '华东农商行二期制卡项目',
      fileCount: 3,
      taskCount: 2,
      lastAssignTime: '2026-11-28 09:30:00',
      lastDate: '2026-11-28',
      projectType: 'C',
      category: 'BOXLABEL',
      orderNo: 'WO-2026-1140',
    },
    {
      projectId: 'PRJ-2026-BX12',
      projectName: '华东农商行二期制卡项目',
      fileCount: 1,
      taskCount: 0,
      lastAssignTime: '2026-12-02 18:05:00',
      lastDate: '2026-12-02',
      projectType: '',
      category: '',
      orderNo: '',
    },
  ]

  let pendingByGroup: Record<string, DispatchOtherFileItem[]> = {
    system: [
      {
        assignId: 'assign-disp-single',
        fileId: 'file-disp-single',
        fileName: '城市交通互联互通二维码刷卡脱机参数规范_V1.2.docx',
        reqCode: 'REQ-20261203-0052',
        projectId: null,
        projectName: null,
        currentPath: '/交通互联互通规范/',
        dispatchedLines: '',
      },
      {
        assignId: 'assign-disp-extra-1',
        fileId: 'file-disp-extra-1',
        fileName: '城市交通密钥分散及SAM卡槽位映射表.xlsx',
        reqCode: 'REQ-20261203-0053',
        projectId: null,
        projectName: null,
        currentPath: '/交通互联互通规范/',
        dispatchedLines: '',
      },
      {
        assignId: 'assign-pd-sys-1',
        fileId: 'file-112',
        fileName: '银联非接快速通道ATR参数表.xlsx',
        reqCode: 'REQ-20261202-0046',
        projectId: 'PRJ-2026-BK08',
        projectName: 'PRJ-2026-BK08 · 国有大行金融IC卡',
        currentPath: '/金融双界面卡规范/个人化与密钥脚本/',
        dispatchedLines: '',
      },
      {
        assignId: 'assign-pd-sys-2',
        fileId: 'file-113',
        fileName: '国密SM4主控密钥注入校验说明_V2.0.docx',
        reqCode: 'REQ-20261202-0047',
        projectId: 'PRJ-2026-BK08',
        projectName: 'PRJ-2026-BK08 · 国有大行金融IC卡',
        currentPath: '/金融双界面卡规范/个人化与密钥脚本/',
        dispatchedLines: '',
      },
      {
        assignId: 'assign-pd-sys-3',
        fileId: 'file-202',
        fileName: '社保卡生物特征模板存储分区补充说明.docx',
        reqCode: 'REQ-20261203-0049',
        projectId: 'PRJ-2026-SS14',
        projectName: 'PRJ-2026-SS14 · 省级三代社保卡',
        currentPath: '/三代社保卡规范/',
        dispatchedLines: '',
      },
    ],
    industrial: [],
    data: [],
  }

  const archivedByProject: Record<string, DispatchOtherFileItem[]> = {
    'PRJ-2026-BK08': [
      {
        fileId: 'file-101',
        fileName: '某国有大行双界面金融IC卡个人化生产规范_V2.3.docx',
        reqCode: 'REQ-20261202-0041',
        projectId: 'PRJ-2026-BK08',
        projectName: 'PRJ-2026-BK08 · 国有大行金融IC卡',
        inProgress: '1',
      },
      {
        fileId: 'file-111',
        fileName: '国密SM2_SM4加密机64位句柄与报文接口规范_V1.5.pdf',
        reqCode: 'REQ-20261201-0038',
        projectId: 'PRJ-2026-BK08',
        projectName: 'PRJ-2026-BK08 · 国有大行金融IC卡',
        inProgress: '0',
      },
    ],
    'PRJ-2026-SS14': [
      {
        fileId: 'file-201',
        fileName: '省级三代社保卡COS配置要求.pdf',
        reqCode: 'REQ-20261202-0039',
        projectId: 'PRJ-2026-SS14',
        projectName: 'PRJ-2026-SS14 · 省级三代社保卡',
        inProgress: '0',
      },
      {
        fileId: 'file-203',
        fileName: '社保卡卡面激光蚀刻个人化坐标模板_V1.1.xlsx',
        reqCode: 'REQ-20261130-0031',
        projectId: 'PRJ-2026-SS14',
        projectName: 'PRJ-2026-SS14 · 省级三代社保卡',
        inProgress: '0',
      },
      {
        fileId: 'file-204',
        fileName: '三代社保卡医疗应用PSAM认证脚本规范.docx',
        reqCode: 'REQ-20261128-0024',
        projectId: 'PRJ-2026-SS14',
        projectName: 'PRJ-2026-SS14 · 省级三代社保卡',
        inProgress: '1',
      },
    ],
  }

  const reqPrefillMap: Record<string, DispatchReqItemsResult> = {
    'file-201::system': {
      source: 'project',
      items: [
        '补充省级三代社保卡 MF/DF01 文件目录权限与外部认证密钥索引',
        '同步输出个人化脚本与校验对比报告，验证读写器 64 位句柄兼容性',
      ],
    },
    'file-101::system': {
      source: 'file',
      items: [
        '完成双界面金融 IC 卡个人化脚本联调与国密 SM4 分散校验',
        '提供全量日志截图及加密机连接异常重试机制说明',
      ],
    },
  }

  // 初始化工业化示例：第 1 道「工业化开发」已完结，第 2 道「检测表开发（需附件）」当前可派
  const processStore = new Map<string, DispatchProcessStep[]>()
  const industrialDevInitial = buildCleanSteps('industrial_dev')
  industrialDevInitial[0] = {
    ...industrialDevInitial[0]!,
    processId: 'proc-mock-ind-1',
    seqNo: 1,
    dispatched: true,
    finished: true,
    dispatchable: false,
    status: '2',
    devUserName: 'G2108',
    devUserNickName: '陈启明',
    devFinishTime: '2026-12-02 17:45:00',
    devRemark: '已完成激光刻码定位参数与金属复合卡压合曲线验证，工序验收通过。',
  }
  processStore.set('file-402::industrial_dev', recomputeSerialDispatchable(industrialDevInitial))
  processStore.set('file-402::industrial_test', buildCleanSteps('industrial_test'))

  const operLogStore = new Map<string, DispatchOperLogItem[]>([
    [
      'file-disp-single',
      [
        {
          operId: 'log-101',
          operType: 'assign_group',
          operUserName: 'audit01',
          operUserNickName: '张文博',
          createTime: '2026-12-03 09:42:10',
        },
        {
          operId: 'log-102',
          operType: 'archive',
          operUserName: 'audit01',
          operUserNickName: '张文博',
          createTime: '2026-12-03 09:40:05',
        },
        {
          operId: 'log-103',
          operType: 'check_pass',
          operUserName: 'audit01',
          operUserNickName: '张文博',
          createTime: '2026-12-03 09:38:22',
        },
        {
          operId: 'log-104',
          operType: 'upload',
          operUserName: 'biz02',
          operUserNickName: '王晓琳',
          createTime: '2026-12-02 18:15:00',
        },
      ],
    ],
    [
      'file-112',
      [
        {
          operId: 'log-201',
          operType: 'assign_group',
          operUserName: 'audit01',
          operUserNickName: '张文博',
          createTime: '2026-12-02 16:40:12',
        },
        {
          operId: 'log-202',
          operType: 'archive',
          operUserName: 'audit01',
          operUserNickName: '张文博',
          createTime: '2026-12-02 16:35:00',
        },
      ],
    ],
    [
      'file-201',
      [
        {
          operId: 'log-301',
          operType: 'finish',
          operUserName: 'sys01',
          operUserNickName: '汤炳俊',
          createTime: '2026-12-01 18:20:00',
        },
        {
          operId: 'log-302',
          operType: 'assign_staff',
          operUserName: 'lead_sys',
          operUserNickName: '系统组派发员',
          createTime: '2026-11-30 10:15:00',
        },
        {
          operId: 'log-303',
          operType: 'archive',
          operUserName: 'audit02',
          operUserNickName: '李思琪',
          createTime: '2026-11-29 14:10:00',
        },
      ],
    ],
    [
      'file-402',
      [
        {
          operId: 'log-401',
          operType: 'dev_verify',
          operUserName: 'lead_ind',
          operUserNickName: '工业化派发员',
          createTime: '2026-12-02 18:10:00',
        },
        {
          operId: 'log-402',
          operType: 'dev_finish',
          operUserName: 'G2108',
          operUserNickName: '陈启明',
          createTime: '2026-12-02 17:45:00',
        },
        {
          operId: 'log-403',
          operType: 'assign_staff',
          operUserName: 'lead_ind',
          operUserNickName: '工业化派发员',
          createTime: '2026-12-01 09:20:00',
        },
        {
          operId: 'log-404',
          operType: 'assign_group',
          operUserName: 'audit01',
          operUserNickName: '张文博',
          createTime: '2026-11-30 16:00:00',
        },
      ],
    ],
  ])

  let taskSequence = 5

  function findUser(userId: string): DevUserOption | undefined {
    for (const list of Object.values(MOCK_DEV_USERS)) {
      const hit = list.find((u) => u.userId === userId)
      if (hit) return hit
    }
    return undefined
  }

  function storeKey(fileId: string | null, taskId: string | null, lineType: LineTypeCode): string {
    if (taskId) return `task:${taskId}::${lineType}`
    if (fileId) return `${fileId}::${lineType}`
    return `noreq::${lineType}`
  }

  return {
    async fetchProcessDefs(lineType, fileId, taskId) {
      await sleep(90)
      // 无需求表且未指定已有任务：每道都可派
      if (!fileId && !taskId) {
        return buildCleanSteps(lineType, true)
      }
      const key = storeKey(fileId, taskId, lineType)
      if (!processStore.has(key)) {
        processStore.set(key, buildCleanSteps(lineType, false))
      }
      return (processStore.get(key) || []).map((s) => ({ ...s }))
    },

    async fetchDevUsers(groupCode: GroupCode) {
      await sleep(80)
      return [...(MOCK_DEV_USERS[groupCode] || MOCK_DEV_USERS.system || [])]
    },

    async fetchNextTaskNo(category, lineType) {
      await sleep(60)
      const prefix = lineType.startsWith('industrial')
        ? 'IN'
        : category === 'BOXLABEL'
          ? 'QS'
          : 'DS'
      return `${prefix}261203-${String(taskSequence).padStart(2, '0')}`
    },

    async searchProjects(keyword) {
      await sleep(90)
      const kw = keyword.trim().toLowerCase()
      const filtered = kw
        ? projects.filter((p) => p.projectName.toLowerCase().includes(kw))
        : projects
      return filtered.map((p) => ({ ...p }))
    },

    async fetchPendingFiles(groupCode) {
      await sleep(80)
      return [...(pendingByGroup[groupCode] || [])]
    },

    async fetchArchivedProjectFiles(projectId, excludeFileId) {
      await sleep(80)
      const list = archivedByProject[projectId] || []
      return list
        .filter((f) => f.fileId !== excludeFileId)
        .map((f) => ({ ...f }))
    },

    async fetchRequirementItems(fileId, lineType) {
      await sleep(80)
      const hit = reqPrefillMap[`${fileId}::${lineType}`]
      if (hit) {
        return { source: hit.source, items: [...hit.items] }
      }
      return { source: 'none', items: [] }
    },

    async fetchOperLogs(fileId) {
      await sleep(80)
      return [...(operLogStore.get(fileId) || [])]
    },

    async submitDispatch(payload: SubmitDispatchPayload): Promise<SubmitDispatchResult> {
      await sleep(160)
      const item = payload.items[0]
      if (!item) {
        throw new Error('请至少为一道工序选择开发人员')
      }
      const user = findUser(item.devUserId)
      const prefix = payload.lineType.startsWith('industrial')
        ? 'IN'
        : payload.category === 'BOXLABEL'
          ? 'QS'
          : 'DS'
      const taskNo = `${prefix}261203-${String(taskSequence).padStart(2, '0')}`
      taskSequence += 1

      // 若是系统线输入了项目名，同步/更新项目旁证
      if (payload.lineType === 'system' && payload.projectName) {
        const existingProj = projects.find((p) => p.projectName === payload.projectName)
        if (existingProj) {
          existingProj.taskCount += 1
          if (payload.projectType && !existingProj.projectType) {
            existingProj.projectType = payload.projectType
          }
          if (payload.category && !existingProj.category) {
            existingProj.category = payload.category
          }
          if (payload.orderNo && !existingProj.orderNo) {
            existingProj.orderNo = payload.orderNo
          }
        } else {
          projects.unshift({
            projectId: `PRJ-NEW-${taskSequence}`,
            projectName: payload.projectName,
            fileCount: payload.fileIds?.length || (payload.fileId ? 1 : 0),
            taskCount: 1,
            lastDate: '2026-12-03',
            projectType: payload.projectType || '',
            category: payload.category || '',
            orderNo: payload.orderNo || '',
          })
        }
      }

      // 更新本支线工序状态
      if (payload.fileId || payload.taskId) {
        const key = storeKey(payload.fileId, payload.taskId, payload.lineType)
        const list = processStore.get(key) || buildCleanSteps(payload.lineType, false)
        const updated = list.map((step, idx) => {
          if (step.processCode !== item.processCode) return step
          return {
            ...step,
            processId: step.processId || `proc-mock-${Date.now()}`,
            seqNo: step.seqNo ?? idx + 1,
            dispatched: true,
            dispatchable: false,
            status: '0' as const,
            devUserName: user?.userName || 'dev',
            devUserNickName: user?.nickName || '',
            devRemark: payload.remark || step.devRemark || '',
          }
        })
        processStore.set(key, recomputeSerialDispatchable(updated))
      }

      // 从待派发清单移除本次已派出的表
      if (payload.fileId) {
        const dispatchedIds = new Set(payload.fileIds?.length ? payload.fileIds : [payload.fileId])
        pendingByGroup.system = (pendingByGroup.system || []).filter(
          (f) => !dispatchedIds.has(f.fileId),
        )
        const logs = operLogStore.get(payload.fileId) || []
        logs.unshift({
          operId: `log-${Date.now()}`,
          operType: 'assign_staff',
          operUserName: 'dispatcher',
          operUserNickName: '当前派发员',
          createTime: nowDateTimeString(),
        })
        operLogStore.set(payload.fileId, logs)
      }

      return {
        taskNo,
        msg: `已派发（任务编号 ${taskNo}）`,
      }
    },

    async terminateLine(payload: TerminateDispatchLinePayload) {
      await sleep(140)
      const reason = payload.remark?.trim()
      const remarkText = reason ? `【不适用】${reason}` : '【不适用】派发人员结束本线'
      for (const [key, steps] of processStore.entries()) {
        if (!key.endsWith(`::${payload.lineType}`)) continue
        const hasAny = steps.some((s) => s.dispatched || s.status != null)
        if (!hasAny) continue
        const nextSteps = steps.map((s, idx) => {
          if (s.dispatched || s.status != null) return s
          return {
            ...s,
            seqNo: s.seqNo ?? idx + 1,
            finished: true,
            dispatchable: false,
            notApplicable: true,
            status: '9' as const,
            devRemark: remarkText,
          }
        })
        processStore.set(key, nextSteps)
        const fileIdKey = key.split('::')[0]
        if (fileIdKey && !fileIdKey.startsWith('task:') && fileIdKey !== 'noreq') {
          const logs = operLogStore.get(fileIdKey) || []
          logs.unshift({
            operId: `log-${Date.now()}`,
            operType: 'end_line',
            operUserName: 'dispatcher',
            operUserNickName: '当前派发员',
            createTime: nowDateTimeString(),
            remark: reason || undefined,
          })
          operLogStore.set(fileIdKey, logs)
        }
      }
      return '已结束本线，后续未派工序已标记为「不适用」'
    },

    async downloadRequirementFile(fileId, fileName) {
      await sleep(100)
      if (!hasRealFileId(fileId)) {
        throw new Error('无需求表模式不关联需求文档')
      }
      const safeName = `${(fileName || fileId).replace(/\.[^.]+$/, '')}_模拟需求规范.txt`
      triggerMockDownload(
        safeName,
        `需求表 ID: ${fileId}\n文件名称: ${fileName || '--'}\n导出时间: ${nowDateTimeString()}\n\n[Mock 预览下载] Codex 接入真实接口后将直接下载后端归档原件。`,
      )
    },

    goBack(query) {
      options?.onGoBack?.(query)
    },
  }
}
