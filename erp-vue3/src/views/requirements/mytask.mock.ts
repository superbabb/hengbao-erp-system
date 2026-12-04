import {
  flattenMyDevTasks,
  parseTimeMillis,
  type AdminAllTasksResult,
  type DevProcessItem,
  type DevTaskItem,
  type DevUserOption,
  type DispatcherTasksData,
  type MyTaskDataHandlers,
  type PendingDispatchItem,
  type ReassignableItem,
  type ReqReportData,
  type ReworkPointOption,
  type ReworkableTaskItem,
  type TaskDetailData,
  type TempSearchFileItem,
} from './mytask.types'

function sleep(ms = 140): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, ms))
}

function nowFormatted(): string {
  const d = new Date()
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}`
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

const DEV_USERS_BY_GROUP: Record<string, DevUserOption[]> = {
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

function createInitialTasks(): DevTaskItem[] {
  return [
    {
      taskId: 'task-sys-01',
      taskNo: 'DS261201',
      projectId: 'PRJ-2026-BK08',
      projectName: '国有大行双界面金融IC卡个人化项目',
      orderNo: 'WO-2026-1182',
      orderTime: '2026-11-28',
      lineType: 'system',
      groupCode: 'system',
      projectType: 'A',
      category: 'FINANCE',
      taskStatus: '20',
      fileCount: 2,
      fileNames: 'HB-REQ-BK08-主规范.docx、国密SM2_SM4加密机接口规范.pdf',
      sourceFileId: 'file-101',
      fileId: 'file-101',
      reqCode: 'REQ-20261202-0041',
      developUserId: '201',
      developUserName: 'D4164',
      developUserNickName: '汤炳俊',
      latestDevUserName: 'D4164',
      latestDevNickName: '汤炳俊',
      expectFinishTime: '2026-12-01 18:00',
      realFinishTime: null,
      workerRemark: '需同步兼容 64 位 uint64_t 读写器句柄及国密加密机重连机制',
      processes: [
        {
          processId: 'proc-sys-01-a',
          taskId: 'task-sys-01',
          taskNo: 'DS261201',
          assignId: 'assign-sys-01',
          fileId: 'file-101',
          fileName: '国有大行双界面金融IC卡个人化项目',
          reqCode: 'REQ-20261202-0041',
          lineType: 'system',
          groupCode: 'system',
          seqNo: 1,
          processCode: 'SYS_DEV',
          processName: '系统线个人化开发与联调',
          needAttach: '1',
          status: '0',
          devUserId: '201',
          devUserName: 'D4164',
          devUserNickName: '汤炳俊',
          expectFinishTime: '2026-12-01 18:00',
          devRemark: null,
          verifyRemark: '上次自测日志缺少 SM4 分散校验截图，请补充完整脚本包后重提',
          hasAttach: false,
        },
      ],
    },
    {
      taskId: 'task-sys-02',
      taskNo: 'DS261202',
      projectId: 'PRJ-2026-SS14',
      projectName: '省级三代社保卡COS固件与密钥分散',
      orderNo: 'WO-2026-1190',
      orderTime: '2026-11-30',
      lineType: 'system',
      groupCode: 'system',
      projectType: 'B',
      category: 'SOCIAL',
      taskStatus: '30',
      fileCount: 3,
      fileNames: '省级三代社保卡COS配置要求.pdf 等3份规范',
      sourceFileId: 'file-201',
      fileId: 'file-201',
      reqCode: 'REQ-20261202-0039',
      developUserId: '202',
      developUserName: 'D4746',
      developUserNickName: '林志远',
      latestDevUserName: 'D4746',
      latestDevNickName: '林志远',
      expectFinishTime: '2026-12-06 18:00',
      realFinishTime: '2026-12-03 11:20',
      workerRemark: '已完成省级主控密钥分散因子拼接顺序调整',
      processes: [
        {
          processId: 'proc-sys-02-a',
          taskId: 'task-sys-02',
          taskNo: 'DS261202',
          assignId: 'assign-sys-02',
          fileId: 'file-201',
          fileName: '省级三代社保卡COS固件与密钥分散',
          reqCode: 'REQ-20261202-0039',
          lineType: 'system',
          groupCode: 'system',
          seqNo: 1,
          processCode: 'SYS_DEV',
          processName: '系统线个人化开发与联调',
          needAttach: '1',
          status: '1',
          devUserId: '202',
          devUserName: 'D4746',
          devUserNickName: '林志远',
          expectFinishTime: '2026-12-06 18:00',
          devFinishTime: '2026-12-03 11:20',
          devRemark: '已完成三代社保卡 COS 主控密钥分散与回写端口联调，自测 50 张样卡全部通过。',
          hasAttach: true,
          attachName: '三代社保卡联调验证报告_v1.8.zip',
        },
      ],
    },
    {
      taskId: 'task-sys-03',
      taskNo: 'DS261124',
      projectId: 'PRJ-2026-TR03',
      projectName: '全国交通一卡通互联互通CPU卡制卡单',
      orderNo: 'WO-2026-1145',
      orderTime: '2026-11-22',
      lineType: 'system',
      groupCode: 'system',
      projectType: 'A',
      category: 'COMM',
      taskStatus: '40',
      fileCount: 1,
      fileNames: '全国交通一卡通互联互通CPU卡制卡单.pdf',
      sourceFileId: 'file-301',
      fileId: 'file-301',
      reqCode: 'REQ-20261201-0036',
      developUserId: '203',
      developUserName: 'D5012',
      developUserNickName: '周琳琳',
      latestDevUserName: 'D5012',
      latestDevNickName: '周琳琳',
      expectFinishTime: '2026-12-01 12:00',
      realFinishTime: '2026-11-30 17:45',
      workerRemark: '多城市白名单索引结构已打包发布',
      processes: [
        {
          processId: 'proc-sys-03-a',
          taskId: 'task-sys-03',
          taskNo: 'DS261124',
          assignId: 'assign-sys-03',
          fileId: 'file-301',
          fileName: '全国交通一卡通互联互通CPU卡制卡单',
          reqCode: 'REQ-20261201-0036',
          lineType: 'system',
          groupCode: 'system',
          seqNo: 1,
          processCode: 'SYS_DEV',
          processName: '系统线个人化开发与联调',
          needAttach: '1',
          status: '2',
          devUserId: '203',
          devUserName: 'D5012',
          devUserNickName: '周琳琳',
          expectFinishTime: '2026-12-01 12:00',
          devFinishTime: '2026-11-30 17:45',
          devRemark: '已完成交通部部标钱包圈存及白名单索引结构脚本交付。',
          verifyRemark: '验收通过：现场样卡圈存测试稳定。',
          hasAttach: true,
          attachName: '交通一卡通脚本交付包_V3.0.zip',
        },
      ],
    },
    {
      taskId: 'task-ind-01',
      taskNo: 'IN261201',
      projectId: 'PRJ-2026-OV11',
      projectName: '海外EMV接触式借记卡封装工艺单',
      orderNo: 'WO-2026-1196',
      orderTime: '2026-12-01',
      lineType: 'industrial_dev',
      groupCode: 'industrial',
      projectType: 'B',
      category: 'FINANCE',
      taskStatus: '20',
      fileCount: 1,
      fileNames: '海外EMV接触式借记卡封装工艺单.zip',
      sourceFileId: 'file-401',
      fileId: 'file-401',
      reqCode: 'REQ-20261127-0025',
      developUserId: '301',
      developUserName: 'G2108',
      developUserNickName: '陈启明',
      latestDevUserName: 'G2108',
      latestDevNickName: '陈启明',
      expectFinishTime: '2026-12-05 18:00',
      realFinishTime: null,
      workerRemark: '重点核对背面磁条抗磁参数与激光刻码字高公差',
      processes: [
        {
          processId: 'proc-ind-01-1',
          taskId: 'task-ind-01',
          taskNo: 'IN261201',
          assignId: 'assign-ind-01',
          fileId: 'file-401',
          fileName: '海外EMV接触式借记卡封装工艺单',
          reqCode: 'REQ-20261127-0025',
          lineType: 'industrial_dev',
          groupCode: 'industrial',
          seqNo: 1,
          processCode: 'IND_REVIEW',
          processName: '卡基工艺参数评审',
          needAttach: '0',
          status: '2',
          devUserId: '301',
          devUserName: 'G2108',
          devUserNickName: '陈启明',
          expectFinishTime: '2026-12-03 12:00',
          devFinishTime: '2026-12-02 10:15',
          devRemark: '确认抗磁磁条 4000 Oe 规格与封装铣槽深度 0.62mm。',
          verifyRemark: '工艺参数评审通过',
          hasAttach: false,
        },
        {
          processId: 'proc-ind-01-2',
          taskId: 'task-ind-01',
          taskNo: 'IN261201',
          assignId: 'assign-ind-01',
          fileId: 'file-401',
          fileName: '海外EMV接触式借记卡封装工艺单',
          reqCode: 'REQ-20261127-0025',
          lineType: 'industrial_dev',
          groupCode: 'industrial',
          seqNo: 2,
          processCode: 'IND_LAYOUT',
          processName: '丝印版面与天线匹配设计',
          needAttach: '1',
          status: '1',
          devUserId: '301',
          devUserName: 'G2108',
          devUserNickName: '陈启明',
          expectFinishTime: '2026-12-05 18:00',
          devFinishTime: '2026-12-03 14:40',
          devRemark: '已上传最新版 AI 矢量版面及色差标样报告，激光刻码字高公差控制 ±0.03mm。',
          hasAttach: true,
          attachName: 'EMV丝印矢量版面与色差标样.pdf',
        },
        {
          processId: 'proc-ind-01-3',
          taskId: 'task-ind-01',
          taskNo: 'IN261201',
          assignId: 'assign-ind-01',
          fileId: 'file-401',
          fileName: '海外EMV接触式借记卡封装工艺单',
          reqCode: 'REQ-20261127-0025',
          lineType: 'industrial_dev',
          groupCode: 'industrial',
          seqNo: 3,
          processCode: 'IND_SAMPLE',
          processName: '首件样卡试制与封装验证',
          needAttach: '1',
          status: '0',
          devUserId: '302',
          devUserName: 'G2245',
          devUserNickName: '沈嘉慧',
          expectFinishTime: '2026-12-07 18:00',
          hasAttach: false,
        },
        {
          processId: 'proc-ind-01-4',
          taskId: 'task-ind-01',
          taskNo: 'IN261201',
          assignId: 'assign-ind-01',
          fileId: 'file-401',
          fileName: '海外EMV接触式借记卡封装工艺单',
          reqCode: 'REQ-20261127-0025',
          lineType: 'industrial_test',
          groupCode: 'industrial',
          seqNo: 4,
          processCode: 'IND_PPT',
          processName: 'PPT测试及量产放行检查',
          needAttach: '1',
          status: '0',
          devUserId: '303',
          devUserName: 'G2390',
          devUserNickName: '赵宇航',
          expectFinishTime: '2026-12-09 18:00',
          hasAttach: false,
        },
      ],
    },
    {
      taskId: 'task-ind-02',
      taskNo: 'QS261203',
      projectId: 'PRJ-2026-BX02',
      projectName: '城商行定制箱盒贴及条码印刷规范',
      orderNo: 'WO-2026-1203',
      orderTime: '2026-12-02',
      lineType: 'industrial_test',
      groupCode: 'industrial',
      projectType: 'C',
      category: 'BOXLABEL',
      taskStatus: '20',
      fileCount: 1,
      fileNames: '城商行定制箱盒贴及条码印刷规范.pdf',
      sourceFileId: 'file-501',
      fileId: 'file-501',
      reqCode: 'REQ-20261202-0045',
      developUserId: '303',
      developUserName: 'G2390',
      developUserNickName: '赵宇航',
      latestDevUserName: 'G2390',
      latestDevNickName: '赵宇航',
      expectFinishTime: '2026-12-04 17:30',
      realFinishTime: null,
      workerRemark: '箱盒贴 EAN-128 条码等级需达到 A 级',
      processes: [
        {
          processId: 'proc-ind-02-1',
          taskId: 'task-ind-02',
          taskNo: 'QS261203',
          assignId: 'assign-ind-02',
          fileId: 'file-501',
          fileName: '城商行定制箱盒贴及条码印刷规范',
          reqCode: 'REQ-20261202-0045',
          lineType: 'industrial_test',
          groupCode: 'industrial',
          seqNo: 1,
          processCode: 'PPT_CHECK',
          processName: '箱盒贴打样扫描与 PPT 校验',
          needAttach: '0',
          status: '0',
          devUserId: '303',
          devUserName: 'G2390',
          devUserNickName: '赵宇航',
          expectFinishTime: '2026-12-04 17:30',
          hasAttach: false,
        },
        {
          processId: 'proc-ind-02-2',
          taskId: 'task-ind-02',
          taskNo: 'QS261203',
          assignId: 'assign-ind-02',
          fileId: 'file-501',
          fileName: '城商行定制箱盒贴及条码印刷规范',
          reqCode: 'REQ-20261202-0045',
          lineType: 'industrial_test',
          groupCode: 'industrial',
          seqNo: 2,
          processCode: 'PPT_ARCHIVE',
          processName: '测试报告归档与产线同步',
          needAttach: '1',
          status: '1',
          devUserId: '303',
          devUserName: 'G2390',
          devUserNickName: '赵宇航',
          expectFinishTime: '2026-12-04 18:00',
          devFinishTime: '2026-12-03 15:10',
          devRemark: '已完成 20 张热敏箱贴扫码 Grade-A 检验。',
          hasAttach: true,
          attachName: '箱盒贴扫码检测报告.xlsx',
        },
      ],
    },
    {
      taskId: 'task-sys-04',
      taskNo: 'DS261204',
      projectId: 'PRJ-2026-BK08',
      projectName: '城商行异形非接支付卡基及指令集',
      orderNo: 'WO-2026-1208',
      orderTime: '2026-12-02',
      lineType: 'system',
      groupCode: 'system',
      projectType: 'B',
      category: 'FINANCE',
      taskStatus: '30',
      fileCount: 2,
      fileNames: '城商行异形非接支付卡指令集.pdf、银联非接快速通道ATR参数表.xlsx',
      sourceFileId: 'file-102',
      fileId: 'file-102',
      reqCode: 'REQ-20261129-0028',
      developUserId: '204',
      developUserName: 'pigzhu',
      developUserNickName: 'pigzhu',
      latestDevUserName: 'pigzhu',
      latestDevNickName: 'pigzhu',
      expectFinishTime: '2026-12-05 18:00',
      realFinishTime: '2026-12-03 16:05',
      workerRemark: '包含异形卡小尺寸线圈非接 ATR 参数调优',
      processes: [
        {
          processId: 'proc-sys-04-a',
          taskId: 'task-sys-04',
          taskNo: 'DS261204',
          assignId: 'assign-sys-04',
          fileId: 'file-102',
          fileName: '城商行异形非接支付卡基及指令集',
          reqCode: 'REQ-20261129-0028',
          lineType: 'system',
          groupCode: 'system',
          seqNo: 1,
          processCode: 'SYS_DEV',
          processName: '系统线个人化开发与联调',
          needAttach: '1',
          status: '1',
          devUserId: '204',
          devUserName: 'pigzhu',
          devUserNickName: 'pigzhu',
          expectFinishTime: '2026-12-05 18:00',
          devFinishTime: '2026-12-03 16:05',
          devRemark: '已完成银联非接快速通道 ATR 参数写入及异形卡耦合场强测试。',
          hasAttach: true,
          attachName: '异形非接支付卡指令联调包.zip',
        },
      ],
    },
    {
      taskId: 'task-ind-03',
      taskNo: 'IN261118',
      projectId: 'PRJ-2026-CM05',
      projectName: '物联网 eSIM 工业级贴片卡封装规范',
      orderNo: 'WO-2026-1121',
      orderTime: '2026-11-18',
      lineType: 'industrial_dev',
      groupCode: 'industrial',
      projectType: 'A',
      category: 'COMM',
      taskStatus: '40',
      fileCount: 1,
      fileNames: '物联网 eSIM 工业级贴片卡封装规范.pdf',
      sourceFileId: 'file-601',
      fileId: 'file-601',
      reqCode: 'REQ-20261118-0016',
      developUserId: '302',
      developUserName: 'G2245',
      developUserNickName: '沈嘉慧',
      latestDevUserName: 'G2245',
      latestDevNickName: '沈嘉慧',
      expectFinishTime: '2026-11-29 18:00',
      realFinishTime: '2026-11-28 16:30',
      workerRemark: 'MFF2 工业级宽温封装测试全部合格',
      processes: [
        {
          processId: 'proc-ind-03-1',
          taskId: 'task-ind-03',
          taskNo: 'IN261118',
          assignId: 'assign-ind-03',
          fileId: 'file-601',
          fileName: '物联网 eSIM 工业级贴片卡封装规范',
          reqCode: 'REQ-20261118-0016',
          lineType: 'industrial_dev',
          groupCode: 'industrial',
          seqNo: 1,
          processCode: 'IND_REVIEW',
          processName: '卡基工艺参数评审',
          needAttach: '0',
          status: '2',
          devUserId: '302',
          devUserName: 'G2245',
          devUserNickName: '沈嘉慧',
          devFinishTime: '2026-11-20 11:00',
          devRemark: '评审通过 MFF2 晶圆焊盘工艺参数。',
          verifyRemark: '同意进入试制',
        },
        {
          processId: 'proc-ind-03-2',
          taskId: 'task-ind-03',
          taskNo: 'IN261118',
          assignId: 'assign-ind-03',
          fileId: 'file-601',
          fileName: '物联网 eSIM 工业级贴片卡封装规范',
          reqCode: 'REQ-20261118-0016',
          lineType: 'industrial_dev',
          groupCode: 'industrial',
          seqNo: 2,
          processCode: 'IND_SAMPLE',
          processName: '高低温冲击与封装验证',
          needAttach: '1',
          status: '2',
          devUserId: '302',
          devUserName: 'G2245',
          devUserNickName: '沈嘉慧',
          devFinishTime: '2026-11-28 16:30',
          devRemark: '完成 -40℃~105℃ 冷热冲击测试，无虚焊脱落。',
          verifyRemark: '验证合格准予结单',
          hasAttach: true,
          attachName: 'MFF2高低温封装可靠性报告.pdf',
        },
        {
          processId: 'proc-ind-03-3',
          taskId: 'task-ind-03',
          taskNo: 'IN261118',
          assignId: 'assign-ind-03',
          fileId: 'file-601',
          fileName: '物联网 eSIM 工业级贴片卡封装规范',
          reqCode: 'REQ-20261118-0016',
          lineType: 'industrial_test',
          groupCode: 'industrial',
          seqNo: 3,
          processCode: 'IND_PPT',
          processName: 'PPT测试及量产放行检查',
          needAttach: '0',
          status: '9',
          devUserId: '303',
          devUserName: 'G2390',
          devUserNickName: '赵宇航',
          devRemark: '【不适用】客户采用晶圆直贴方案，免除成品卡 PPT 测试',
        },
      ],
    },
    // 更多任务支撑「本组任务」筛选、排序、滚动加载演示
    ...Array.from({ length: 10 }, (_, idx): DevTaskItem => {
      const seq = idx + 5
      const isSys = idx % 2 === 0
      const categories = ['FINANCE', 'SOCIAL', 'COMM', 'BOXLABEL', 'OTHER']
      const statuses: Array<'10' | '20' | '30' | '40'> = ['20', '30', '40', '20', '40']
      const status = statuses[idx % statuses.length]!
      return {
        taskId: `task-extra-${seq}`,
        taskNo: isSys ? `DS2611${20 + seq}` : `IN2611${20 + seq}`,
        projectId: `PRJ-2026-EX${seq}`,
        projectName: isSys
          ? `商业银行区域发卡系统个人化适配_${seq}`
          : `特种卡基丝印与磁条抗干扰工艺规范_${seq}`,
        orderNo: `WO-2026-10${40 + seq}`,
        orderTime: '2026-11-15',
        lineType: isSys ? 'system' : idx % 4 === 1 ? 'industrial_dev' : 'industrial_test',
        groupCode: isSys ? 'system' : 'industrial',
        projectType: ['A', 'B', 'C', 'D'][idx % 4]!,
        category: categories[idx % categories.length]!,
        taskStatus: status,
        fileCount: isSys ? ((idx % 3) + 1) : 1,
        sourceFileId: `file-ex-${seq}`,
        fileId: `file-ex-${seq}`,
        reqCode: `REQ-20261115-00${10 + seq}`,
        developUserId: isSys ? '201' : '301',
        developUserName: isSys ? 'D4164' : 'G2108',
        developUserNickName: isSys ? '汤炳俊' : '陈启明',
        latestDevUserName: isSys ? 'D4164' : 'G2108',
        latestDevNickName: isSys ? '汤炳俊' : '陈启明',
        expectFinishTime: `2026-12-${String((idx % 9) + 2).padStart(2, '0')} 18:00`,
        realFinishTime: status === '40' ? `2026-11-${String(20 + (idx % 9)).padStart(2, '0')} 16:20` : null,
        workerRemark: '按标准版本脚本交付并完成互操作校验',
        processes: [],
      }
    }),
  ]
}

function createInitialDataProcesses(): DevProcessItem[] {
  const base: DevProcessItem[] = [
    {
      processId: 'proc-data-01',
      fileId: 'file-101',
      fileName: '某国有大行双界面金融IC卡个人化生产规范_V2.3.docx',
      reqCode: 'REQ-20261202-0041',
      lineType: 'data',
      groupCode: 'data',
      seqNo: 1,
      processCode: 'DATA_PREP',
      processName: '数据组个人化数据模板核验',
      needAttach: '0',
      status: '0',
      devUserId: '401',
      devUserName: 'S1024',
      devUserNickName: '吴敏',
      devRemark: null,
    },
    {
      processId: 'proc-data-02',
      fileId: 'file-201',
      fileName: '省级三代社保卡芯片COS配置及密钥分散要求_V1.8.pdf',
      reqCode: 'REQ-20261202-0039',
      lineType: 'data',
      groupCode: 'data',
      seqNo: 1,
      processCode: 'DATA_PREP',
      processName: '数据组个人化数据模板核验',
      needAttach: '0',
      status: '0',
      devUserId: '402',
      devUserName: 'S1088',
      devUserNickName: '郑宇',
      devRemark: null,
    },
    {
      processId: 'proc-data-03',
      fileId: 'file-301',
      fileName: '全国交通一卡通互联互通CPU卡制卡与个人化单_V3.0.pdf',
      reqCode: 'REQ-20261201-0036',
      lineType: 'data',
      groupCode: 'data',
      seqNo: 1,
      processCode: 'DATA_PREP',
      processName: '数据组个人化数据模板核验',
      needAttach: '0',
      status: '2',
      devUserId: '401',
      devUserName: 'S1024',
      devUserNickName: '吴敏',
      devFinishTime: '2026-12-01 16:40',
      devRemark: '已核验部标数据域映射，完成制卡数据模板导入',
    },
  ]

  for (let i = 4; i <= 20; i++) {
    base.push({
      processId: `proc-data-${String(i).padStart(2, '0')}`,
      fileId: `file-data-${i}`,
      fileName: `区域银行标准发卡数据规范_${i}.xlsx`,
      reqCode: `REQ-202611${String(i).padStart(2, '0')}-00${i}`,
      lineType: 'data',
      groupCode: 'data',
      seqNo: 1,
      processCode: 'DATA_PREP',
      processName: '数据组字段校验与模板入库',
      needAttach: '0',
      status: i % 3 === 0 ? '0' : '2',
      devUserId: i % 2 === 0 ? '401' : '402',
      devUserName: i % 2 === 0 ? 'S1024' : 'S1088',
      devUserNickName: i % 2 === 0 ? '吴敏' : '郑宇',
      devFinishTime: i % 3 === 0 ? null : `2026-11-${String(10 + (i % 18)).padStart(2, '0')} 15:00`,
      devRemark: i % 3 === 0 ? null : '数据组核对完毕，字段长度匹配生产要求',
    })
  }
  return base
}

function createInitialPendingDispatch(): PendingDispatchItem[] {
  return [
    {
      assignId: 'assign-pd-sys-1',
      fileId: 'file-112',
      fileName: '银联非接快速通道ATR参数表.xlsx',
      reqCode: 'REQ-20261202-0046',
      currentPath: '/金融双界面卡规范/个人化与密钥脚本/',
      projectId: 'PRJ-2026-BK08',
      projectName: 'PRJ-2026-BK08 · 国有大行金融IC卡',
      groupCode: 'system',
      lineType: 'system',
      assignByName: '张文博',
    },
    {
      assignId: 'assign-pd-sys-2',
      fileId: 'file-202',
      fileName: '社保卡生物特征模板存储分区补充说明.docx',
      reqCode: 'REQ-20261203-0049',
      currentPath: '/三代社保卡规范/',
      projectId: 'PRJ-2026-SS14',
      projectName: 'PRJ-2026-SS14 · 省级三代社保卡',
      groupCode: 'system',
      lineType: 'system',
      assignByName: '李思琪',
    },
    {
      assignId: 'assign-pd-ind-1',
      fileId: 'file-402',
      fileName: '海外EMV金属复合卡激光刻码防伪纹工艺单.pdf',
      reqCode: 'REQ-20261202-0042',
      currentPath: '/海外EMV卡基工艺/',
      projectId: 'PRJ-2026-OV11',
      projectName: 'PRJ-2026-OV11 · 东南亚EMV借记卡',
      groupCode: 'industrial',
      lineType: 'industrial_dev',
      assignByName: '张文博',
    },
    {
      assignId: 'assign-pd-ind-2',
      fileId: 'file-502',
      fileName: '大批量出货外箱RFID电子标签粘贴位置图.pdf',
      reqCode: 'REQ-20261203-0048',
      currentPath: '/海外EMV卡基工艺/',
      projectId: 'PRJ-2026-OV11',
      projectName: 'PRJ-2026-OV11 · 东南亚EMV借记卡',
      groupCode: 'industrial',
      lineType: 'industrial_test',
      assignByName: '陈志远',
    },
    {
      assignId: 'assign-pd-data-1',
      fileId: 'file-101',
      fileName: '某国有大行双界面金融IC卡个人化生产规范_V2.3.docx',
      reqCode: 'REQ-20261202-0041',
      currentPath: '/金融双界面卡规范/',
      projectId: 'PRJ-2026-BK08',
      projectName: 'PRJ-2026-BK08 · 国有大行金融IC卡',
      groupCode: 'data',
      lineType: 'data',
      assignByName: '张文博',
    },
  ]
}

function createInitialReassignable(): ReassignableItem[] {
  return [
    {
      assignId: 'assign-sys-01',
      taskId: 'task-sys-01',
      processId: 'proc-sys-01-a',
      fileName: '国有大行双界面金融IC卡个人化项目',
      projectName: '国有大行双界面金融IC卡个人化项目',
      taskNo: 'DS261201',
      taskFileCount: 2,
      lineType: 'system',
      groupCode: 'system',
      processName: '系统线个人化开发与联调',
      devUserId: '201',
      devUserName: 'D4164',
      devUserNickName: '汤炳俊',
      devUserCount: 1,
    },
    {
      assignId: 'assign-sys-mix',
      taskId: 'task-sys-04',
      processId: 'proc-sys-04-a',
      fileName: '城商行异形非接支付卡基及指令集',
      projectName: '城商行异形非接支付卡基及指令集',
      taskNo: 'DS261204',
      taskFileCount: 2,
      lineType: 'system',
      groupCode: 'system',
      processName: '系统线个人化开发与联调',
      devUserId: '204',
      devUserName: 'pigzhu',
      devUserNickName: 'pigzhu、林志远（混合）',
      devUserCount: 2,
    },
    {
      assignId: 'assign-ind-01',
      taskId: 'task-ind-01',
      processId: 'proc-ind-01-3',
      fileName: '海外EMV接触式借记卡封装工艺单.zip',
      reqCode: 'REQ-20261127-0025',
      taskNo: 'IN261201',
      lineType: 'industrial_dev',
      groupCode: 'industrial',
      processName: '3. 首件样卡试制与封装验证',
      devUserId: '302',
      devUserName: 'G2245',
      devUserNickName: '沈嘉慧',
      devUserCount: 1,
    },
    {
      assignId: 'assign-ind-02',
      taskId: 'task-ind-02',
      processId: 'proc-ind-02-1',
      fileName: '城商行定制箱盒贴及条码印刷规范.pdf',
      reqCode: 'REQ-20261202-0045',
      taskNo: 'QS261203',
      lineType: 'industrial_test',
      groupCode: 'industrial',
      processName: '1. 箱盒贴打样扫描与 PPT 校验',
      devUserId: '303',
      devUserName: 'G2390',
      devUserNickName: '赵宇航',
      devUserCount: 1,
    },
  ]
}

const MOCK_TEMP_FILES: TempSearchFileItem[] = [
  {
    fileId: 'file-101',
    fileName: '某国有大行双界面金融IC卡个人化生产规范_V2.3.docx',
    reqCode: 'REQ-20261202-0041',
    projectId: 'PRJ-2026-BK08',
    projectName: 'PRJ-2026-BK08 · 国有大行金融IC卡',
    inProgress: '0',
  },
  {
    fileId: 'file-111',
    fileName: '国密SM2_SM4加密机64位句柄与报文接口规范_V1.5.pdf',
    reqCode: 'REQ-20261201-0038',
    projectId: 'PRJ-2026-BK08',
    projectName: 'PRJ-2026-BK08 · 国有大行金融IC卡',
    inProgress: '0',
  },
  {
    fileId: 'file-102',
    fileName: '城商行异形非接支付卡指令集.pdf',
    reqCode: 'REQ-20261129-0028',
    projectId: 'PRJ-2026-BK08',
    projectName: 'PRJ-2026-BK08 · 国有大行金融IC卡',
    inProgress: '1',
  },
  {
    fileId: 'file-201',
    fileName: '省级三代社保卡COS配置要求.pdf',
    reqCode: 'REQ-20261202-0039',
    projectId: 'PRJ-2026-SS14',
    projectName: 'PRJ-2026-SS14 · 省级三代社保卡',
    inProgress: '0',
  },
  {
    fileId: 'file-401',
    fileName: '海外EMV接触式借记卡封装工艺单.zip',
    reqCode: 'REQ-20261127-0025',
    projectId: 'PRJ-2026-OV11',
    projectName: 'PRJ-2026-OV11 · 东南亚EMV借记卡',
    inProgress: '0',
  },
]

export interface MockMyTaskAdapter {
  handlers: MyTaskDataHandlers
  resetMockState: () => void
}

export function createMockMyTaskAdapter(options?: {
  onOpenTaskDetail?: (row: { taskId?: string | null }, edit?: boolean) => void
  onOpenDispatchPage?: (query: Parameters<MyTaskDataHandlers['openDispatchPage']>[0]) => void
}): MockMyTaskAdapter {
  let tasks = createInitialTasks()
  let dataProcesses = createInitialDataProcesses()
  let pendingAssign = createInitialPendingDispatch()
  let reassignable = createInitialReassignable()

  const findDevUser = (userId: string): DevUserOption | undefined => {
    for (const list of Object.values(DEV_USERS_BY_GROUP)) {
      const found = list.find((u) => u.userId === userId)
      if (found) return found
    }
    return undefined
  }

  const syncTaskStatusFromProcesses = (task: DevTaskItem) => {
    const ps = task.processes || []
    if (!ps.length) return
    const hasTodoOrVerify = ps.some((p) => p.status === '0' || p.status === '1')
    const allDone = ps.every((p) => p.status === '2' || p.status === '9')
    if (allDone) {
      task.taskStatus = '40'
      task.realFinishTime = task.realFinishTime || nowFormatted()
    } else if (ps.some((p) => p.status === '1') && !ps.some((p) => p.status === '0')) {
      task.taskStatus = '30'
      task.realFinishTime = nowFormatted()
    } else if (hasTodoOrVerify) {
      task.taskStatus = '20'
    }
  }

  const handlers: MyTaskDataHandlers = {
    async fetchMyDevTasks(tab) {
      await sleep(150)
      return flattenMyDevTasks(tasks, tab)
    },

    async fetchDataGroupTasks(tab) {
      await sleep(130)
      const targetStatus = tab === 'dataDone' ? '2' : '0'
      return dataProcesses
        .filter((p) => p.status === targetStatus)
        .map((p) => ({ ...p }))
    },

    async completeProcess(payload) {
      await sleep(180)
      if (payload.lineType === 'data') {
        const dp = dataProcesses.find((p) => p.processId === payload.processId)
        if (dp) {
          dp.status = '2'
          dp.devFinishTime = nowFormatted()
          dp.devRemark = '数据组自助确认完成（已核对需求表）'
        }
        return '已完成，数据组工序已自动结单'
      }

      for (const t of tasks) {
        const proc = (t.processes || []).find((p) => p.processId === payload.processId)
        if (proc) {
          proc.status = '1'
          proc.devFinishTime = nowFormatted()
          if (payload.remark?.trim()) {
            proc.devRemark = payload.remark.trim()
          }
          if (payload.file) {
            proc.hasAttach = true
            proc.attachName = payload.file.name
          }
          syncTaskStatusFromProcesses(t)
          break
        }
      }
      return '已提交，等待组派发人员验收'
    },

    async fetchDispatcherTasks(): Promise<DispatcherTasksData> {
      await sleep(160)
      const reworkableSystem: ReworkableTaskItem[] = tasks
        .filter((t) => t.groupCode === 'system' && t.taskStatus === '40')
        .map((t) => ({
          taskId: t.taskId,
          fileId: t.sourceFileId || t.fileId || null,
          fileName: t.projectName,
          projectName: t.projectName,
          taskNo: t.taskNo,
          taskFileCount: t.fileCount ?? 1,
          lineType: t.lineType,
          groupCode: 'system',
          devUserId: t.developUserId,
          devUserName: t.developUserName,
          devUserNickName: t.developUserNickName,
        }))

      const reworkableIndustrial: ReworkableTaskItem[] = tasks
        .filter(
          (t) =>
            t.groupCode === 'industrial' &&
            (t.processes || []).some((p) => p.status === '2'),
        )
        .map((t) => ({
          taskId: t.taskId,
          fileId: t.sourceFileId || t.fileId || null,
          fileName: t.fileNames || t.projectName,
          fileNames: t.fileNames || t.projectName,
          projectName: t.projectName,
          taskNo: t.taskNo,
          taskFileCount: t.fileCount ?? 1,
          lineType: t.lineType,
          groupCode: 'industrial',
          devUserId: t.developUserId,
          devUserName: t.developUserName,
          devUserNickName: t.developUserNickName,
        }))

      return {
        pendingAssign: [],
        pendingSubAssign: [],
        reassignable: reassignable.map((r) => ({ ...r })),
        reworkableSystem,
        reworkableIndustrial,
        myGroups: [
          { groupCode: 'system', groupLabel: '系统组' },
          { groupCode: 'industrial', groupLabel: '工业化组' },
        ],
      }
    },

    async fetchPendingDispatch(groups) {
      await sleep(140)
      const set = new Set(groups)
      return pendingAssign
        .filter((item) => set.has(item.groupCode))
        .map((item) => ({ ...item }))
    },

    async fetchUpperVerifyTasks() {
      await sleep(150)
      return tasks
        .filter((t) => (t.processes || []).some((p) => p.status === '1'))
        .map((t) => ({
          ...t,
          processes: (t.processes || []).map((p) => ({ ...p })),
        }))
    },

    async verifyProcess(payload) {
      await sleep(180)
      for (const t of tasks) {
        const proc = (t.processes || []).find((p) => p.processId === payload.processId)
        if (proc) {
          proc.status = payload.pass ? '2' : '0'
          proc.verifyRemark =
            payload.remark?.trim() ||
            (payload.pass ? '验收通过，准予进入下一环节' : '验收退回，请按意见修改后重提')
          syncTaskStatusFromProcesses(t)
          break
        }
      }
      return payload.pass ? '验收已通过' : '已退回给开发人员重提'
    },

    async fetchDevUsers(groupCode) {
      await sleep(100)
      return (DEV_USERS_BY_GROUP[groupCode] || []).map((u) => ({ ...u }))
    },

    async reassignProcess(payload) {
      await sleep(170)
      const targetUser = findDevUser(payload.devUserId)
      const row = reassignable.find((r) => r.processId === payload.processId)
      if (row && targetUser) {
        row.devUserId = targetUser.userId
        row.devUserName = targetUser.userName
        row.devUserNickName = targetUser.nickName
        row.devUserCount = 1
      }
      for (const t of tasks) {
        const proc = (t.processes || []).find((p) => p.processId === payload.processId)
        if (proc && targetUser) {
          proc.devUserId = targetUser.userId
          proc.devUserName = targetUser.userName
          proc.devUserNickName = targetUser.nickName
          t.latestDevUserName = targetUser.userName
          t.latestDevNickName = targetUser.nickName
        }
      }
      return targetUser ? `已改派给 ${targetUser.nickName || targetUser.userName}` : '人员已更换'
    },

    async terminateLine(payload) {
      await sleep(160)
      pendingAssign = pendingAssign.filter((item) => item.assignId !== payload.assignId)
      return '已终止该条需求派发线'
    },

    async fetchReqReport(fileId, taskId): Promise<ReqReportData> {
      await sleep(150)
      const task =
        tasks.find((t) => (taskId && t.taskId === taskId) || t.sourceFileId === fileId || t.fileId === fileId) ||
        tasks[0]!
      const ps = (task.processes || []).length
        ? task.processes!
        : [
            {
              processId: `${task.taskId}-mock-p1`,
              seqNo: 1,
              processCode: 'SYS_DEV',
              processName: '脚本交付与自测报告',
              status: '2' as const,
              hasAttach: true,
              attachName: `${task.taskNo}_交付报告.zip`,
              devRemark: task.workerRemark || '已完成任务交付',
              needAttach: '1' as const,
            },
          ]
      const attachCount = ps.filter((p) => p.hasAttach).length
      return {
        fileId,
        taskId: task.taskId,
        fileName: task.projectName || task.fileNames || '需求报告汇总',
        reqCode: task.reqCode || 'REQ-20261201-0001',
        processCount: ps.length,
        attachCount,
        lines: [
          {
            assignId: task.processes?.[0]?.assignId || 'assign-report-1',
            lineType: task.lineType || 'industrial_dev',
            devUserName: task.developUserName,
            devUserNickName: task.developUserNickName,
            assignLevel: 'normal',
            done: task.taskStatus === '40',
            processes: ps.map((p) => ({ ...p })),
          },
        ],
      }
    },

    async downloadProcessAttach(process) {
      await sleep(120)
      triggerMockDownload(
        process.attachName || `${process.processCode}_attachment.txt`,
        `Mock 工序附件：${process.processName}\n提交人：${process.devUserNickName || process.devUserName || '--'}\n说明：${process.devRemark || '--'}\n`,
      )
    },

    async downloadReportZip(report) {
      await sleep(160)
      triggerMockDownload(
        `${report.reqCode || '需求'}-${report.fileName || report.fileId}.zip`,
        `Mock 附件汇总包：${report.fileName}\n共 ${report.processCount} 个过程 / ${report.attachCount} 个附件\n`,
      )
    },

    async downloadRequirementFile(fileId, fileName) {
      await sleep(120)
      triggerMockDownload(
        fileName || `${fileId}.docx`,
        `Mock 需求表正文（fileId=${fileId}）\n生产规范星图 · 示例文件\n`,
      )
    },

    async fetchReworkProcesses(fileId, opts): Promise<ReworkPointOption[]> {
      await sleep(120)
      const task = tasks.find(
        (t) => (opts.taskId && t.taskId === opts.taskId) || t.sourceFileId === fileId || t.fileId === fileId,
      )
      if (!task) return []
      const seen = new Set<string>()
      return (task.processes || [])
        .filter((p) => {
          if (!opts.processLevel) return true
          return (
            p.status === '2' ||
            (p.status === '9' && Boolean(p.devRemark && /^【不适用】/.test(p.devRemark)))
          )
        })
        .sort((a, b) => a.seqNo - b.seqNo)
        .reduce<ReworkPointOption[]>((acc, p) => {
          const id = opts.taskId ? p.processCode : p.processId
          if (seen.has(id)) return acc
          seen.add(id)
          acc.push({
            processId: id,
            processName: p.processName || p.processCode,
            seqNo: p.seqNo,
          })
          return acc
        }, [])
    },

    async submitRework(payload) {
      await sleep(180)
      const newDev = findDevUser(payload.newDevUserId)
      const targetTask = tasks.find((t) => t.taskId === payload.taskId)
      if (targetTask) {
        let reset = false
        const sorted = [...(targetTask.processes || [])].sort((a, b) => a.seqNo - b.seqNo)
        for (const p of sorted) {
          if (p.processCode === payload.fromProcessId || p.processId === payload.fromProcessId) {
            reset = true
          }
          if (reset) {
            p.status = '0'
            p.devFinishTime = null
            p.verifyRemark = payload.remark
              ? `【返工指令】${payload.remark}`
              : '【返工指令】请重新验证并提交'
            if (newDev) {
              p.devUserId = newDev.userId
              p.devUserName = newDev.userName
              p.devUserNickName = newDev.nickName
            }
          }
        }
        targetTask.taskStatus = '20'
        targetTask.realFinishTime = null
        if (newDev) {
          targetTask.latestDevUserName = newDev.userName
          targetTask.latestDevNickName = newDev.nickName
        }
      }
      return '已发起返工重做，相关工序已回到「待完成」队列'
    },

    async searchTempFiles(keyword) {
      await sleep(130)
      const kw = keyword.trim().toLowerCase()
      const list = kw
        ? MOCK_TEMP_FILES.filter(
            (f) =>
              f.fileName.toLowerCase().includes(kw) ||
              (f.projectName || '').toLowerCase().includes(kw) ||
              (f.reqCode || '').toLowerCase().includes(kw),
          )
        : MOCK_TEMP_FILES
      return [...list].sort((a, b) =>
        String(a.projectId || a.fileId).localeCompare(String(b.projectId || b.fileId)),
      )
    },

    async fetchAdminAllTasks({ pageNum, pageSize, group, filter }): Promise<AdminAllTasksResult> {
      await sleep(140)
      const kw = filter.keyword.trim().toLowerCase()
      let pool = tasks.filter((t) => (t.groupCode || '') === group)

      if (kw) {
        pool = pool.filter(
          (t) =>
            (t.taskNo || '').toLowerCase().includes(kw) ||
            (t.projectName || '').toLowerCase().includes(kw) ||
            (t.orderNo || '').toLowerCase().includes(kw) ||
            (t.fileNames || '').toLowerCase().includes(kw),
        )
      }
      if (filter.categories.length > 0) {
        const catSet = new Set(filter.categories)
        pool = pool.filter((t) => t.category && catSet.has(t.category))
      }
      if (filter.developUserId) {
        pool = pool.filter(
          (t) =>
            t.developUserId === filter.developUserId ||
            (t.processes || []).some((p) => p.devUserId === filter.developUserId),
        )
      }
      if (filter.finishRange && filter.finishRange.length === 2) {
        const [begin, end] = filter.finishRange
        pool = pool.filter((t) => {
          if (!t.realFinishTime) return false
          const d = t.realFinishTime.slice(0, 10)
          return d >= begin && d <= end
        })
      }

      const sorted = [...pool].sort((a, b) => {
        if (filter.sortBy === 'expectAsc' || filter.sortBy === 'expectDesc') {
          const ta = parseTimeMillis(a.expectFinishTime)
          const tb = parseTimeMillis(b.expectFinishTime)
          if (ta === tb) return 0
          if (ta === null) return 1
          if (tb === null) return -1
          return filter.sortBy === 'expectAsc' ? ta - tb : tb - ta
        }
        // 默认：未结单在前
        const aDone = a.taskStatus === '40' ? 1 : 0
        const bDone = b.taskStatus === '40' ? 1 : 0
        if (aDone !== bDone) return aDone - bDone
        return a.taskNo.localeCompare(b.taskNo)
      })

      const start = (pageNum - 1) * pageSize
      const pageRows = sorted.slice(start, start + pageSize)
      return {
        tasks: pageRows.map((t) => ({ ...t })),
        dataProcesses: pageNum === 1 ? dataProcesses.map((p) => ({ ...p })) : [],
        hasMore: start + pageSize < sorted.length,
      }
    },

    async fetchClosingTasks() {
      await sleep(130)
      return tasks
        .filter((t) => t.taskStatus === '20' || t.taskStatus === '30')
        .map((t) => ({ ...t }))
    },

    async fetchTaskDetail(taskId): Promise<TaskDetailData | null> {
      await sleep(120)
      const task = tasks.find((t) => t.taskId === taskId)
      if (!task) return null
      const files = (task.fileNames || task.projectName || '')
        .split('、')
        .filter(Boolean)
        .map((name, idx) => ({
          fileId: idx === 0 && task.sourceFileId ? task.sourceFileId : `${task.taskId}-file-${idx}`,
          fileName: name.replace(/ 等\d+份规范$/, ''),
          reqCode: idx === 0 ? task.reqCode : undefined,
          auditStatus: task.taskStatus === '40' ? '60' : '50',
          currentPath: task.groupCode === 'system' ? '/金融双界面卡规范/' : '/海外EMV卡基工艺/',
        }))
      return {
        task: { ...task },
        files,
        processes: (task.processes || []).map((p) => ({ ...p })),
        changeLogs: [
          {
            id: `${task.taskId}-log-1`,
            operTime: task.orderTime ? `${task.orderTime} 09:30` : '2026-12-01 09:30',
            operBy: '张文博',
            summary: `创建任务 ${task.taskNo} 并完成首次派发`,
          },
          ...(task.realFinishTime
            ? [
                {
                  id: `${task.taskId}-log-2`,
                  operTime: task.realFinishTime,
                  operBy: task.latestDevNickName || task.developUserNickName || '研发人员',
                  summary: '提交阶段成果并触发验收流转',
                },
              ]
            : []),
        ],
      }
    },

    openTaskDetail(row, edit) {
      options?.onOpenTaskDetail?.(row, edit)
    },

    openDispatchPage(query) {
      options?.onOpenDispatchPage?.(query)
    },
  }

  return {
    handlers,
    resetMockState() {
      tasks = createInitialTasks()
      dataProcesses = createInitialDataProcesses()
      pendingAssign = createInitialPendingDispatch()
      reassignable = createInitialReassignable()
    },
  }
}
