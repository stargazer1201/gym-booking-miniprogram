const dictService = require('./services/dict');
const authService = require('./services/auth');

App({
  globalData: {
    userInfo: null,
    activeRole: null,
    bookingRules: null
  },

  onLaunch() {
    this.globalData.userInfo = authService.getCachedUser();
    this.globalData.activeRole = authService.getActiveRole() || null;
    // 启动预拉取全局数据字典（静默容错，页面内仍会按需等待加载）
    dictService.loadDicts().catch(() => {});
  }
});
