const { enableDevLogin } = require('../../config/env');
const api = require('../../services/api');
const authService = require('../../services/auth');
const dictService = require('../../services/dict');

const DEV_ACCOUNTS = [
  { openid: 'dev_member_001', nickname: '林晓明', label: '林晓明（有效会员）', tag: 'MEMBER' },
  { openid: 'dev_member_002', nickname: '张晨', label: '张晨（有效会员2）', tag: 'MEMBER' },
  { openid: 'dev_coach_001', nickname: '陈志远教练', label: '陈志远（教练）', tag: 'COACH' },
  { openid: 'dev_admin_001', nickname: '门店管理员', label: '门店管理员（ADMIN）', tag: 'ADMIN' },
  { openid: 'dev_member_004', nickname: '赵明宇', label: '赵明宇（冻结会员）', tag: 'MEMBER' },
  { openid: 'dev_member_005', nickname: '孙浩', label: '孙浩（已过期会员）', tag: 'MEMBER' },
  { openid: 'dev_unbound_demo', nickname: '新访客（待绑定）', label: '未绑定账号（体验绑定码）', tag: '' }
];

Page({
  data: {
    enableDevLogin,
    devAccounts: DEV_ACCOUNTS,
    checkingSession: true,
    loggedInUser: null,
    needBinding: false,
    bindingCode: '',
    loginLoading: false,
    bindLoading: false,
    errorMessage: ''
  },

  onLoad() {
    this.bootstrap();
  },

  bootstrap() {
    dictService.loadDicts().catch(() => {});
    const token = authService.getToken();
    if (!token) {
      this.setData({ checkingSession: false, loggedInUser: null, needBinding: false });
      return;
    }

    this.setData({ checkingSession: true, errorMessage: '' });
    authService
      .refreshMe({ skipAuthRedirect: true })
      .then((user) => {
        const routed = authService.routeAfterAuth(user);
        if (!routed) {
          this.setData({
            checkingSession: false,
            loggedInUser: user,
            needBinding: true
          });
        }
      })
      .catch(() => {
        authService.clearAuthStorage();
        this.setData({
          checkingSession: false,
          loggedInUser: null,
          needBinding: false
        });
      });
  },

  handleWechatLogin() {
    if (this.data.loginLoading) {
      return;
    }
    this.setData({ loginLoading: true, errorMessage: '' });

    wx.login({
      success: (loginRes) => {
        if (!loginRes || !loginRes.code) {
          this.setData({
            loginLoading: false,
            errorMessage: '未获取到微信登录凭证，请稍后重试'
          });
          return;
        }
        api.auth
          .wechatLogin({ code: loginRes.code })
          .then((res) => this.handleLoginSuccess(res.data))
          .catch((err) => {
            this.setData({
              errorMessage: (err && err.message) || '微信登录失败，请确认服务端微信配置或使用开发快捷登录'
            });
          })
          .finally(() => {
            this.setData({ loginLoading: false });
          });
      },
      fail: () => {
        this.setData({
          loginLoading: false,
          errorMessage: '调用微信登录失败，请检查开发者工具或网络环境'
        });
      }
    });
  },

  handleDevLogin(e) {
    if (this.data.loginLoading) {
      return;
    }
    const { openid, nickname } = e.currentTarget.dataset;
    if (!openid) {
      return;
    }
    this.setData({ loginLoading: true, errorMessage: '' });

    api.auth
      .devLogin(openid, nickname)
      .then((res) => this.handleLoginSuccess(res.data))
      .catch((err) => {
        this.setData({
          errorMessage: (err && err.message) || '开发模拟登录失败，请确认后端以 dev profile 启动'
        });
      })
      .finally(() => {
        this.setData({ loginLoading: false });
      });
  },

  handleLoginSuccess(data) {
    const user = authService.saveLoginResult(data);
    dictService.loadDicts(true).catch(() => {});
    const routed = authService.routeAfterAuth(user);
    if (!routed) {
      this.setData({
        loggedInUser: user,
        needBinding: true,
        errorMessage: ''
      });
      wx.showToast({
        title: '登录成功，请输入绑定码关联档案',
        icon: 'none',
        duration: 2400
      });
    }
  },

  onBindingCodeInput(e) {
    const val = typeof e.detail === 'string' ? e.detail : (e.detail && e.detail.value) || '';
    this.setData({ bindingCode: val.trim().toUpperCase() });
  },

  handleBindProfile() {
    if (this.data.bindLoading) {
      return;
    }
    const code = (this.data.bindingCode || '').trim().toUpperCase();
    if (!code) {
      wx.showToast({ title: '请输入一次性绑定码', icon: 'none' });
      return;
    }
    if (!authService.getToken()) {
      wx.showToast({ title: '请先点击“微信一键登录”或模拟登录后再绑定', icon: 'none', duration: 2400 });
      return;
    }

    this.setData({ bindLoading: true, errorMessage: '' });
    api.auth
      .bindProfile(code)
      .then((res) => {
        const user = res && res.data;
        authService.setCachedUser(user);
        this.setData({ bindingCode: '', loggedInUser: user, needBinding: false });
        wx.showToast({ title: '档案绑定成功', icon: 'success' });
        setTimeout(() => {
          authService.routeAfterAuth(user);
        }, 600);
      })
      .catch((err) => {
        this.setData({
          errorMessage: (err && err.message) || '绑定码核验失败，请核对后重试'
        });
      })
      .finally(() => {
        this.setData({ bindLoading: false });
      });
  },

  handleSwitchAccount() {
    authService.logout();
  },

  goHealthCheck() {
    wx.navigateTo({ url: '/pages/index/index' });
  }
});
