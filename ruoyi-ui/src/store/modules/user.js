import router from '@/router'
import { Notification } from 'element-ui'
import { login, logout, getInfo } from '@/api/login'
import { getToken, setToken, removeToken } from '@/utils/auth'
import { isHttp, isEmpty } from "@/utils/validate"
import defAva from '@/assets/images/svgviewer-output.svg'
import defaultSettings from '@/settings'

const user = {
  state: {
    token: getToken(),
    id: '',
    name: '',
    nickName: '',
    avatar: '',
    roles: [],
    permissions: []
  },

  mutations: {
    SET_TOKEN: (state, token) => {
      state.token = token
    },
    SET_ID: (state, id) => {
      state.id = id
    },
    SET_NAME: (state, name) => {
      state.name = name
    },
    SET_NICK_NAME: (state, nickName) => {
      state.nickName = nickName
    },
    SET_AVATAR: (state, avatar) => {
      state.avatar = avatar
    },
    SET_ROLES: (state, roles) => {
      state.roles = roles
    },
    SET_PERMISSIONS: (state, permissions) => {
      state.permissions = permissions
    }
  },

  actions: {
    // 登录
    Login({ commit }, userInfo) {
      const username = userInfo.username.trim()
      const password = userInfo.password
      const code = userInfo.code
      const uuid = userInfo.uuid
      return new Promise((resolve, reject) => {
        login(username, password, code, uuid).then(res => {
          setToken(res.token)
          commit('SET_TOKEN', res.token)
          resolve()
        }).catch(error => {
          reject(error)
        })
      })
    },

    // 获取用户信息
    GetInfo({ commit, state }) {
      return new Promise((resolve, reject) => {
        getInfo().then(res => {
          const user = res.user
          let avatar = user.avatar || ""
          if (!isHttp(avatar)) {
            avatar = (isEmpty(avatar)) ? defAva : process.env.VUE_APP_BASE_API + avatar
          }
          if (res.roles && res.roles.length > 0) { // 验证返回的roles是否是一个非空数组
            commit('SET_ROLES', res.roles)
            commit('SET_PERMISSIONS', res.permissions)
          } else {
            commit('SET_ROLES', ['ROLE_DEFAULT'])
          }
          commit('SET_ID', user.userId)
          commit('SET_NAME', user.userName)
          commit('SET_NICK_NAME', user.nickName)
          commit('SET_AVATAR', avatar)
          /*
           * 初始密码提示（2026-09-28 改）。
           *
           * 原来是 MessageBox.confirm —— 那是个**模态框**，不点确定/取消就永远挡在界面上，
           * 每登录一次挡一次，很烦。改成 Notification：非模态、几秒自动消失、不挡任何操作；
           * 同时保留「点它去改密」的入口（点一下跳个人中心的修改密码页）。
           */
          if(res.isDefaultModifyPwd) {
            const notice = Notification({
              title: '安全提示',
              message: '您的密码还是初始密码，点击此处去修改',
              type: 'warning',
              duration: 6000,
              onClick: () => {
                notice.close()
                router.push({ name: 'Profile', params: { activeTab: 'resetPwd' } })
              }
            })
          }
          /* 过期密码提示：同理 —— 提醒但不挡路 */
          if(!res.isDefaultModifyPwd && res.isPasswordExpired) {
            const notice = Notification({
              title: '安全提示',
              message: '您的密码已过期，点击此处去修改',
              type: 'warning',
              duration: 6000,
              onClick: () => {
                notice.close()
                router.push({ name: 'Profile', params: { activeTab: 'resetPwd' } })
              }
            })
          }
          resolve(res)
        }).catch(error => {
          reject(error)
        })
      })
    },

    // 退出系统
    LogOut({ commit, state }) {
      return new Promise((resolve, reject) => {
        logout(state.token).then(() => {
          commit('SET_TOKEN', '')
          commit('SET_ROLES', [])
          commit('SET_PERMISSIONS', [])
          removeToken()
          resolve()
          if (defaultSettings.casEnable){
            window.location.href = defaultSettings.casLogoutUrl
          }
        }).catch(error => {
          reject(error)
        })
      })
    },

    // 前端 登出
    FedLogOut({ commit }) {
      return new Promise(resolve => {
        commit('SET_TOKEN', '')
        removeToken()
        resolve()
      })
    }
  }
}

export default user
