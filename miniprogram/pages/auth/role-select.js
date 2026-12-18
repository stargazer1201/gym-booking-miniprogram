const authService = require('../../services/auth');
const dictService = require('../../services/dict');

const ROLE_DESC = {
  MEMBER: '预约场地、教练一对一、团体课程；查看本人预约与授课记录。',
  COACH: '查看本人课表与脱敏学员名单，登记到课情况与授课完成备注。',
  ADMIN: '维护会员、教练、场地、排班与团课、数据字典、规则配置及全店预约。'
};

Page({
  data: {
    loading: true,
    error: '',
    user: null,
    roleCards: [],
    activeRole: ''
  },

  onLoad(options) {
    this.forceStay = options && options.force === '1';
    this.loadData();
  },

  loadData() {
    this.setData({ loading: true, error: '' });
    Promise.all([dictService.loadDicts().catch(() => ({})), authService.refreshMe()])
      .then(([, user]) => {
        const roles = authService.getUserRoles(user);
        if (!roles.length) {
          wx.reLaunch({ url: '/pages/auth/login' });
          return;
        }
        if (roles.length === 1 && !this.forceStay) {
          authService.navigateToRoleHome(roles[0]);
          return;
        }
        const roleCards = roles.map((code) => ({
          code,
          title: `${dictService.getDictLabel('role_type', code, code)}端入口`,
          desc: ROLE_DESC[code] || '进入对应业务工作台'
        }));
        this.setData({
          user,
          roleCards,
          activeRole: authService.getActiveRole(),
          loading: false
        });
      })
      .catch((err) => {
        this.setData({
          loading: false,
          error: (err && err.message) || '获取授权角色失败'
        });
      });
  },

  handleSelectRole(e) {
    const { role } = e.currentTarget.dataset;
    if (!role) {
      return;
    }
    authService.navigateToRoleHome(role);
  },

  handleLogout() {
    wx.showModal({
      title: '退出登录',
      content: '确认退出当前账号吗？',
      success(res) {
        if (res.confirm) {
          authService.logout();
        }
      }
    });
  }
});
