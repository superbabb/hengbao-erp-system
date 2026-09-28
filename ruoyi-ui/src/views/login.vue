<template>
  <!--
    左右分栏（2026-09-28 改）。

    原来是「整页背景图 + 居中卡片」，现按 doc/临时文件夹/ui_clean.txt 的布局
    改成左图右表：左栏铺满背景图并放 logo，右栏放登录表单。
    背景图**沿用原来那张** login-background.jpg，只是从「整页平铺」改成「左栏铺满」。
  -->
  <div class="login">
    <div class="login-left">
      <img class="login-left-logo" :src="logoImg" alt="logo" />
    </div>

    <div class="login-right">
      <!-- 账号密码登录 -->
      <el-form ref="loginForm" :model="loginForm" :rules="loginRules" class="login-form">
        <h3 class="title">{{ title }}</h3>
        <el-form-item prop="username">
          <el-input
            v-model="loginForm.username"
            type="text"
            auto-complete="off"
            placeholder="账号"
          >
            <svg-icon slot="prefix" icon-class="user" class="el-input__icon input-icon" />
          </el-input>
        </el-form-item>
        <el-form-item prop="password">
          <el-input
            v-model="loginForm.password"
            type="password"
            auto-complete="off"
            placeholder="密码"
            @keyup.enter.native="handleLogin"
          >
            <svg-icon slot="prefix" icon-class="password" class="el-input__icon input-icon" />
          </el-input>
        </el-form-item>
        <el-form-item prop="code" v-if="false">
          <div class="captcha-row">
            <el-input
              v-model="loginForm.code"
              auto-complete="off"
              placeholder="验证码"
              @keyup.enter.native="handleLogin"
            >
              <svg-icon slot="prefix" icon-class="validCode" class="el-input__icon input-icon" />
            </el-input>
          </div>
        </el-form-item>
        <el-checkbox v-if="!currentRole" v-model="loginForm.rememberMe" style="margin:0px 0px 25px 0px;">记住密码</el-checkbox>

        <el-form-item style="width:100%;">
          <el-button
            :loading="loading"
            size="medium"
            type="primary"
            style="width:100%;"
            @click.native.prevent="handleLogin"
          >
            <span v-if="!loading">登 录</span>
            <span v-else>登 录 中...</span>
          </el-button>
          <div style="float: right;" v-if="register && !currentRole">
            <router-link class="link-type" :to="'/register'">立即注册</router-link>
          </div>
        </el-form-item>
        <div class="switch-login">
          <a @click="handleRoleClick()">游客登录</a>
        </div>
      </el-form>

      <!--  底部  -->
      <div class="el-login-footer">
        <span>{{ footerContent }}</span>
      </div>
    </div>
  </div>
</template>

<script>
import { loginByRole, guestLogin } from "@/api/login"
import { setToken } from "@/utils/auth"
import Cookies from "js-cookie"
import { encrypt, decrypt } from '@/utils/jsencrypt'
import defaultSettings from '@/settings'
// 左栏 logo（2026-09-28 左右分栏后移到这里展示）
import logoImg from '@/assets/logo/logo.png'

export default {
  name: "Login",
  data() {
    return {
      title: process.env.VUE_APP_TITLE,
      footerContent: defaultSettings.footerContent,
      // 左栏 logo（模板里 :src="logoImg"）
      logoImg,
      codeUrl: "",
      // 当前选中的身份（空 = 管理员账号登录；非空 = 该身份的专属登录页）
      currentRole: null,
      // 普通用户(ghost)角色标识，用于一键自动登录
      guestRoleKey: 'ghost',
      loginForm: {
        username: "",
        password: "",
        rememberMe: false,
        code: "",
        uuid: ""
      },
      loginRules: {
        username: [
          { required: true, trigger: "blur", message: "请输入您的账号" }
        ],
        password: [
          { required: true, trigger: "blur", message: "请输入您的密码" }
        ],
        code: [{ required: false, trigger: "change", message: "请输入验证码" }]
      },
      loading: false,
      // 是否显示身份选择页
      showRoleSelect: true,
      // 身份选项列表（身份固定不变）
      // 验证码开关
      captchaEnabled: false,
      // 注册开关
      register: false,
      redirect: undefined
    }
  },
  watch: {
    $route: {
      handler: function(route) {
        this.redirect = route.query && route.query.redirect
      },
      immediate: true
    }
  },
  created() {
    this.getCookie()
  },
  methods: {
    handleRoleClick() {
        // 普通用户(ghost)：点击即自动登录
        this.guestLogin()
    },
    guestLogin() {
      this.loading = true
      guestLogin().then(res => {
        setToken(res.token)
        this.$router.push({ path: this.redirect || "/" }).catch(() => {})
      }).catch(() => {
        this.loading = false
        this.$message.error('普通用户登录失败，请确认 ghost 账号可用')
      })
    },
    enterRoleLogin(role) {
      this.currentRole = role
      this.showRoleSelect = false
      this.loginForm.username = ''
      this.loginForm.password = ''
      //this.loginForm.code = ''
      // 身份登录与管理员登录一致，需要验证码
      // this.getCode()
    },
    // getCode() {
    //   getCodeImg().then(res => {
    //     this.captchaEnabled = res.captchaEnabled === undefined ? true : res.captchaEnabled
    //     if (this.captchaEnabled) {
    //       this.codeUrl = "data:image/gif;base64," + res.img
    //       this.loginForm.uuid = res.uuid
    //     }
    //   })
    // },
    getCookie() {
      const username = Cookies.get("username")
      const password = Cookies.get("password")
      const rememberMe = Cookies.get('rememberMe')
      // 仅回填已有字段，不要整体替换 loginForm（避免丢失 code/uuid 及响应式）
      if (username !== undefined) {
        this.loginForm.username = username
      }
      if (password !== undefined) {
        this.loginForm.password = decrypt(password)
      }
      this.loginForm.rememberMe = rememberMe === undefined ? false : Boolean(rememberMe)
    },
    handleLogin() {
      if (this.currentRole) {
        // 身份登录（商务/技术/开发）：与管理员登录一致，需账号+密码+验证码
        if (!this.loginForm.username || !this.loginForm.password) {
          this.$message.error("请输入账号和密码")
          return
        }
        if (this.captchaEnabled && !this.loginForm.code) {
          this.$message.error("请输入验证码")
          return
        }
        this.loading = true
        loginByRole({
          username: this.loginForm.username,
          password: this.loginForm.password,
          // code: this.loginForm.code,
          // uuid: this.loginForm.uuid,
          roleKey: this.currentRole.roleKey
        }).then(res => {
          setToken(res.token)
          this.$router.push({ path: this.redirect || "/" }).catch(() => {})
        }).catch(() => {
          this.loading = false
        })
        return
      }
      // 管理员账号密码登录（原逻辑，后续会移除）
      this.$refs.loginForm.validate(valid => {
        if (valid) {
          this.loading = true
          if (this.loginForm.rememberMe) {
            Cookies.set("username", this.loginForm.username, { expires: 30 })
            Cookies.set("password", encrypt(this.loginForm.password), { expires: 30 })
            Cookies.set('rememberMe', this.loginForm.rememberMe, { expires: 30 })
          } else {
            Cookies.remove("username")
            Cookies.remove("password")
            Cookies.remove('rememberMe')
          }
          this.$store.dispatch("Login", this.loginForm).then(() => {
            this.$router.push({ path: this.redirect || "/" }).catch(()=>{})
          }).catch(() => {
            this.loading = false
            if (this.captchaEnabled) {
              this.getCode()
            }
          })
        }
      })
    }
  }
}
</script>

<style rel="stylesheet/scss" lang="scss" scoped>
.login {
  display: flex;
  height: 100%;
}

/*
  左栏：背景图铺满 + logo 左上角（2026-09-28）。
  背景图沿用原来那张 login-background.jpg。

  background-size: contain —— 等比缩放并**完整显示**整张图，不裁切；
    （用 cover 会为了铺满而割掉两边，看不到全图）
  background-position: center —— 在**左栏自身**的范围内居中，
    与整个页面无关（左栏是 flex:1 的独立区域）。
  留白处用深底色撑住，避免 contain 留出刺眼的白边。
*/
.login-left {
  flex: 1;
  min-width: 0;
  position: relative;
  background-color: #0b1b33;
  background-image: url("../assets/images/login-background.jpg");
  background-size: contain;
  background-position: center;
  background-repeat: no-repeat;
}

/*
  logo：固定左上角，长边 4cm（用户指定）。
  用 absolute 而不是 flex 居中 —— 脱离流布局，不受父容器的对齐影响。
  用 cm 单位是刻意的：要求就是按物理尺寸，浏览器会按 DPI 换算。
*/
.login-left-logo {
  position: absolute;
  top: 24px;
  left: 32px;
  /* 原 4cm（≈151px）在左上角显得太大，缩到 2cm（≈76px）——
     登录页 logo 的常见量级，不抢背景图的视觉重心 */
  width: 2cm;
  height: auto;
  /* 压在照片上，加阴影避免 logo 糊在背景里 */
  filter: drop-shadow(0 2px 10px rgba(0, 0, 0, .35));
}

/* 右栏：登录表单 */
.login-right {
  width: 460px;
  flex-shrink: 0;
  display: flex;
  flex-direction: column;
  justify-content: center;
  align-items: center;
  background: #ffffff;
}

/* 窄屏：左栏收起，只留表单 */
@media screen and (max-width: 900px) {
  .login-left {
    display: none;
  }
  .login-right {
    width: 100%;
  }
}
.title {
  margin: 0px auto 30px auto;
  text-align: center;
  color: #707070;
}

.login-form {
  /* 左右分栏后表单已在白色右栏内，不再需要卡片背景与圆角 */
  width: 400px;
  padding: 0 25px;
  .el-input {
    height: 38px;
    input {
      height: 38px;
    }
  }
  .input-icon {
    height: 39px;
    width: 14px;
    margin-left: 2px;
  }
}
.role-select {
  display: flex;
  flex-direction: column;
  gap: 16px;
  .role-btn {
    width: 100%;
    height: 48px;
    font-size: 16px;
    border-radius: 8px;
    /* 清除 element 相邻按钮默认 margin-left，保证四个按钮垂直对齐 */
    margin-left: 0 !important;
  }
}
.role-login-tip {
  margin: -12px 0 16px 0;
  text-align: center;
  font-size: 13px;
  color: #909399;
}
.switch-login {
  margin-top: 8px;
  text-align: center;
  font-size: 13px;
  a {
    color: #409eff;
    cursor: pointer;
    &:hover {
      text-decoration: underline;
    }
  }
}
.login-tip {
  font-size: 13px;
  text-align: center;
  color: #bfbfbf;
}
.captcha-row {
  display: flex;
  align-items: center;
  .el-input {
    flex: 1;
  }
  .login-code {
    flex-shrink: 0;
    margin-left: 8px;
    height: 40px;
    img {
      display: block;
      width: 110px;
      height: 40px;
      border-radius: 4px;
      cursor: pointer;
    }
  }
}
.el-login-footer {
  height: 40px;
  line-height: 40px;
  position: fixed;
  bottom: 0;
  width: 100%;
  text-align: center;
  color: #fff;
  font-family: Arial;
  font-size: 12px;
  letter-spacing: 1px;
}
.login-code-img {
  height: 38px;
}
</style>
