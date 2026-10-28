/**
 * ECharts 按需引入的唯一入口。
 *
 * 【为什么不用 import * as echarts from 'echarts'】
 * 完整入口会把全部图表类型与组件（geo/地图、candlestick、sankey、treemap、
 * graph、parallel、sunburst …）一起打进包，单个 chunk 超过 1 MB。
 * 本项目只用到柱状 / 折线 / 饼 / 雷达 / 仪表盘五种，按需注册即可。
 *
 * 【为什么不用 require('echarts/theme/macarons')】
 * 官方主题文件是 UMD，内部 require('echarts/lib/echarts') 走完整入口，
 * 会把上面那堆又拉回来。这里只登记主题的配色（macarons 的视觉差异主要在配色，
 * 各图表都没有依赖该主题的 title/text 定制）。
 */
import * as echarts from 'echarts/core'
import {
  BarChart,
  LineChart,
  PieChart,
  RadarChart,
  GaugeChart
} from 'echarts/charts'
import {
  GridComponent,
  TooltipComponent,
  LegendComponent,
  TitleComponent
} from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'

echarts.use([
  BarChart,
  LineChart,
  PieChart,
  RadarChart,
  GaugeChart,
  GridComponent,
  TooltipComponent,
  LegendComponent,
  TitleComponent,
  CanvasRenderer
])

// macarons 配色（取自 echarts/theme/macarons）
const MACARONS_COLORS = [
  '#2ec7c9', '#b6a2de', '#5ab1ef', '#ffb980', '#d87a80',
  '#8d98b3', '#e5cf0d', '#97b552', '#95706d', '#dc69aa',
  '#07a2a4', '#9a7fd1', '#588dd5', '#f5994e', '#c05050',
  '#59678c', '#c9ab00', '#7eb00a', '#6f5553', '#c14089'
]

echarts.registerTheme('macarons', { color: MACARONS_COLORS })

export default echarts
