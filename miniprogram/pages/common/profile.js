const api = require('../../services/api');
const authService = require('../../services/auth');
const dictService = require('../../services/dict');

Page({
  data: {
    loading: true,
    error: '',
    user: null,
    activeRole: 'MEMBER',
    roles: [],
    avatarChar: '会',
    hasMemberRole: false,
    hasCoachRole: false,
    hasAdminRole: false,
    multiRole: false,
    showEditPopup: false,
    editNickname: '',
    editPhone: '',
    saveLoading: false,
    showBindPopup: false,
    bindCode: '',
    bindLoading: false
  },

  onShow() {
    this.loadProfile();
  },

  onPullDownRefresh() {
    this.loadProfile().finally(() => {
      wx.stopPullDownRefresh();
    });
  },

  loadProfile() {
    this.setData({ loading: true, error: '' });
    return Promise.all([dictService.loadDicts().catch(() => ({})), authService.ensurePageAuth()])
      .then(([, user]) => {
        const roles = authService.getUserRoles(user);
        const activeRole = authService.getActiveRole() || roles[0] || 'MEMBER';
        const displayName =
          (user.memberProfile && user.memberProfile.name) ||
          (user.coachProfile && user.coachProfile.name) ||
          user.nickname ||
          '用户';
        this.setData({
          loading: false,
          user,
          roles,
          activeRole,
          avatarChar: displayName.slice(0, 1),
          hasMemberRole: roles.includes('MEMBER'),
          hasCoachRole: roles.includes('COACH'),
          hasAdminRole: roles.includes('ADMIN'),
          multiRole: roles.length > 1
        });
      })
      .catch((err) => {
        if (err && (err.code === 'UNAUTHORIZED' || err.code === 'NEED_BINDING')) {
          return;
        }
        this.setData({
          loading: false,
          error: (err && err.message) || '加载个人资料失败'
        });
      });
  },

  openEditPopup() {
    const user = this.data.user || {};
    this.setData({
      showEditPopup: true,
      editNickname: user.nickname || '',
      editPhone: user.phone || ''
    });
  },

  closeEditPopup() {
    this.setData({ showEditPopup: false });
  },

  onEditNicknameInput(e) {
    this.setData({ editNickname: e.detail.value });
  },

  onEditPhoneInput(e) {
    this.setData({ editPhone: e.detail.value });
  },

  handleSaveProfile() {
    if (this.data.saveLoading) {
      return;
    }
    const nickname = (this.data.editNickname || '').trim();
    const phone = (this.data.editPhone || '').trim();
    if (!nickname) {
      wx.showToast({ title: '昵称不能为空', icon: 'none' });
      return;
    }

    this.setData({ saveLoading: true });
    api.auth
      .updateMyProfile({ nickname, phone })
      .then((res) => {
        const updated = res && res.data;
        if (updated) {
          authService.setCachedUser(updated);
        }
        this.setData({ showEditPopup: false });
        wx.showToast({ title: '个人资料已更新', icon: 'success' });
        this.loadProfile();
      })
      .catch((err) => {
        wx.showToast({ title: (err && err.message) || '保存失败', icon: 'none' });
      })
      .finally(() => {
        this.setData({ saveLoading: false });
      });
  },

  openBindPopup() {
    this.setData({ showBindPopup: true, bindCode: '' });
  },

  closeBindPopup() {
    this.setData({ showBindPopup: false });
  },

  onBindCodeInput(e) {
    this.setData({ bindCode: (e.detail.value || '').trim().toUpperCase() });
  },

  handleBindMoreProfile() {
    if (this.data.bindLoading) {
      return;
    }
    const code = (this.data.bindCode || '').trim().toUpperCase();
    if (!code) {
      wx.showToast({ title: '请输入一次性绑定码', icon: 'none' });
      return;
    }
    this.setData({ bindLoading: true });
    api.auth
      .bindProfile(code)
      .then((res) => {
        if (res && res.data) {
          authService.setCachedUser(res.data);
        }
        this.setData({ showBindPopup: false, bindCode: '' });
        wx.showToast({ title: '身份绑定成功', icon: 'success' });
        this.loadProfile();
      })
      .catch((err) => {
        wx.showToast({ title: (err && err.message) || '绑定失败', icon: 'none' });
      })
      .finally(() => {
        this.setData({ bindLoading: false });
      });
  },

  goTrainingRecords() {
    wx.navigateTo({ url: '/pages/member/training-records' });
  },

  goCoachHistory() {
    wx.reLaunch({ url: '/pages/coach/history' });
  },

  goRoleSelect() {
    wx.navigateTo({ url: '/pages/auth/role-select?force=1' });
  },

  goHealthCheck() {
    wx.navigateTo({ url: '/pages/index/index' });
  },

  handleLogout() {
    wx.showModal({
      title: '退出登录',
      content: '确认清除当前会话并退出登录吗？',
      success(res) {
        if (res.confirm) {
          authService.logout();
        }
      }
    });
  }
});
