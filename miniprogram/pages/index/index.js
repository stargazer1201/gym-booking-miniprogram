const { apiBaseUrl } = require('../../config/env');
const { fetchHealth } = require('../../services/health');
const { formatServerTime } = require('../../utils/time');

Page({
  data: {
    apiBaseUrl,
    loading: false,
    serviceStatusText: '未检查',
    databaseStatusText: '未检查',
    timezoneText: '--',
    serverTimeText: '--',
    errorMessage: ''
  },

  onLoad() {
    this.handleCheckHealth();
  },

  handleCheckHealth() {
    if (this.data.loading) {
      return;
    }

    this.setData({
      loading: true,
      errorMessage: ''
    });

    fetchHealth()
      .then((res) => {
        const info = res.data || {};
        const db = info.database || {};
        this.setData({
          serviceStatusText: info.status === 'UP' ? '运行正常（UP）' : (info.status || '未知'),
          databaseStatusText: db.status === 'UP'
            ? '连接正常（UP）'
            : `${db.status || '未知'}：${db.detail || '请检查本地配置'}`,
          timezoneText: info.timezone || '--',
          serverTimeText: formatServerTime(info.serverTime)
        });
      })
      .catch((err) => {
        this.setData({
          serviceStatusText: '连接失败',
          databaseStatusText: '--',
          timezoneText: '--',
          serverTimeText: '--',
          errorMessage: (err && err.message) || '健康检查失败，请确认后端已启动'
        });
      })
      .finally(() => {
        this.setData({ loading: false });
      });
  }
});
