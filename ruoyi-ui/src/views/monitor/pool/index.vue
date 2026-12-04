<template>
  <div class="app-container">
    <el-row :gutter="10">
      <el-col :span="6" v-for="item in pools" :key="item.beanName" class="card-box">
        <el-card>
          <div slot="header"><span><i class="el-icon-coin"></i> {{ item.poolName }}</span></div>
          <div class="el-table el-table--enable-row-hover el-table--medium">
            <table cellspacing="0" style="width: 100%;">
              <thead>
                <tr>
                  <th class="el-table__cell is-leaf"><div class="cell">属性</div></th>
                  <th class="el-table__cell is-leaf"><div class="cell">值</div></th>
                </tr>
              </thead>
              <tbody>
                <tr>
                  <td class="el-table__cell is-leaf"><div class="cell">活跃连接</div></td>
                  <td class="el-table__cell is-leaf"><div class="cell">{{ item.active }}</div></td>
                </tr>
                <tr>
                  <td class="el-table__cell is-leaf"><div class="cell">空闲连接</div></td>
                  <td class="el-table__cell is-leaf"><div class="cell">{{ item.idle }}</div></td>
                </tr>
                <tr>
                  <td class="el-table__cell is-leaf"><div class="cell">连接总数</div></td>
                  <td class="el-table__cell is-leaf"><div class="cell">{{ item.total }}</div></td>
                </tr>
                <tr>
                  <td class="el-table__cell is-leaf"><div class="cell">等待线程</div></td>
                  <td class="el-table__cell is-leaf"><div class="cell">{{ item.waiting }}</div></td>
                </tr>
                <tr>
                  <td class="el-table__cell is-leaf"><div class="cell">最小空闲</div></td>
                  <td class="el-table__cell is-leaf"><div class="cell">{{ item.minIdle }}</div></td>
                </tr>
                <tr>
                  <td class="el-table__cell is-leaf"><div class="cell">最大连接</div></td>
                  <td class="el-table__cell is-leaf"><div class="cell">{{ item.maxPoolSize }}</div></td>
                </tr>
                <tr>
                  <td class="el-table__cell is-leaf"><div class="cell">泄漏检测</div></td>
                  <td class="el-table__cell is-leaf"><div class="cell">{{ item.leakDetectionThreshold }} ms</div></td>
                </tr>
              </tbody>
            </table>
          </div>
        </el-card>
      </el-col>
    </el-row>

    <el-row>
      <el-col :span="24">
        <el-card>
          <div slot="header">
            <span><i class="el-icon-link"></i> 数据源地址</span>
            <el-button style="float: right; padding: 3px 0" type="text" icon="el-icon-refresh" @click="getList">刷新</el-button>
          </div>
          <div class="el-table el-table--enable-row-hover el-table--medium">
            <table cellspacing="0" style="width: 100%;">
              <thead>
                <tr>
                  <th class="el-table__cell is-leaf"><div class="cell">Bean</div></th>
                  <th class="el-table__cell is-leaf"><div class="cell">连接池</div></th>
                  <th class="el-table__cell is-leaf"><div class="cell">JDBC URL</div></th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="item in pools" :key="item.beanName">
                  <td class="el-table__cell is-leaf"><div class="cell">{{ item.beanName }}</div></td>
                  <td class="el-table__cell is-leaf"><div class="cell">{{ item.poolName }}</div></td>
                  <td class="el-table__cell is-leaf"><div class="cell">{{ item.jdbcUrl }}</div></td>
                </tr>
              </tbody>
            </table>
          </div>
        </el-card>
      </el-col>
    </el-row>
  </div>
</template>

<script>
import { getPool } from "@/api/monitor/pool"

export default {
  name: "Pool",
  data() {
    return {
      pools: [],
      timer: null
    }
  },
  created() {
    this.getList()
    // 5 秒刷新一次
    this.timer = setInterval(this.getList, 5000)
  },
  beforeDestroy() {
    if (this.timer) {
      clearInterval(this.timer)
      this.timer = null
    }
  },
  methods: {
    /** 查询连接池信息 */
    getList() {
      getPool().then(response => {
        this.pools = response.data || []
      })
    }
  }
}
</script>
