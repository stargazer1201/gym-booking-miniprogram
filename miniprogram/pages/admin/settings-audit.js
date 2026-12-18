const api = require('../../services/api');
const authService = require('../../services/auth');
const dictService = require('../../services/dict');
const { formatDateTime } = require('../../utils/time');

Page({
  data: {
    activeTab: 'config', // 'config' | 'audit'
    loading: true,
    loadingMore: false,
    error: '',
    configs: [],
    savingConfigs: false,
    // 审计日志
    auditActions: [],
    selectedAction: '',
    logs: [],
    page: 1,
    size: 20,
    total: 0,
    hasMore: false
  },

  onLoad(options) {
    const tab = options && options.tab === 'audit' ? 'audit' : 'config';
    this.setData({ activeTab: tab });
    this.initPage();
  },

  onPullDownRefresh() {
    this.loadCurrentTab(true).finally(() => {
      wx.stopPullDownRefresh();
    });
  },

  onReachBottom() {
    if (this.data.activeTab === 'audit' && this.data.hasMore && !this.data.loadingMore && !this.data.loading) {
      this.loadLogs(false);
    }
  },

  initPage() {
    authService
      .ensurePageAuth('ADMIN')
      .then(() => dictService.loadDicts())
      .then(() => {
        this.setData({ auditActions: dictService.getDictItems('audit_action') });
        return this.loadCurrentTab(true);
      })
      .catch((err) => {
        if (err && (err.code === 'UNAUTHORIZED' || err.code === 'FORBIDDEN' || err.code === 'NEED_BINDING')) {
          return;
        }
        this.setData({ loading: false, error: (err && err.message) || '加载规则配置与日志失败' });
      });
  },

  loadCurrentTab(reset = true) {
    if (this.data.activeTab === 'audit') {
      return this.loadLogs(reset);
    }
    return this.loadConfigs();
  },

  loadConfigs() {
    this.setData({ loading: true, error: '' });
    return api.admin
      .listConfigs()
      .then((res) => {
        const list = ((res && res.data) || []).map((c) =>
          Object.assign({}, c, {
            updatedAtText: c.updatedAt ? formatDateTime(c.updatedAt) : ''
          })
        );
        this.setData({ configs: list, loading: false });
      })
      .catch((err) => {
        this.setData({ loading: false, error: (err && err.message) || '加载门店配置失败' });
      });
  },

  loadLogs(reset = true) {
    const nextPage = reset ? 1 : this.data.page + 1;
    this.setData(reset ? { loading: true, error: '' } : { loadingMore: true });
    return api.admin
      .listAuditLogs({
        action: this.data.selectedAction || undefined,
        page: nextPage,
        size: this.data.size
      })
      .then((res) => {
        const data = (res && res.data) || {};
        const fetched = (data.items || []).map((item) =>
          Object.assign({}, item, {
            createdAtText: formatDateTime(item.createdAt)
          })
        );
        const merged = reset ? fetched : this.data.logs.concat(fetched);
        const total = Number(data.total) || 0;
        this.setData({
          logs: merged,
          page: nextPage,
          total,
          hasMore: merged.length < total,
          loading: false,
          loadingMore: false
        });
      })
      .catch((err) => {
        this.setData({
          loading: false,
          loadingMore: false,
          error: reset ? ((err && err.message) || '加载审计日志失败') : ''
        });
      });
  },

  onSwitchTab(e) {
    const { tab } = e.currentTarget.dataset;
    if (!tab || tab === this.data.activeTab) return;
    this.setData({ activeTab: tab });
    this.loadCurrentTab(true);
  },

  onConfigValueInput(e) {
    const idx = Number(e.currentTarget.dataset.index);
    const val = e.detail.value;
    this.setData({ [`configs[${idx}].configValue`]: val });
  },

  onConfigTimeChange(e) {
    const idx = Number(e.currentTarget.dataset.index);
    this.setData({ [`configs[${idx}].configValue`]: e.detail.value });
  },

  handleSaveConfigs() {
    if (this.data.savingConfigs) return;
    const map = {};
    this.data.configs.forEach((c) => {
      map[c.configKey] = String(c.configValue || '').trim();
    });

    this.setData({ savingConfigs: true });
    api.admin
      .updateConfigs(map)
      .then((res) => {
        const app = getApp();
        if (app && app.globalData && res && res.data) {
          app.globalData.bookingRules = res.data;
        }
        wx.showToast({ title: '规则配置已保存并留痕', icon: 'success' });
        this.loadConfigs();
      })
      .catch((err) => {
        wx.showToast({ title: (err && err.message) || '保存配置失败', icon: 'none', duration: 2600 });
      })
      .finally(() => {
        this.setData({ savingConfigs: false });
      });
  },

  onSelectAuditAction(e) {
    const { code } = e.currentTarget.dataset;
    if (code === this.data.selectedAction) return;
    this.setData({ selectedAction: code });
    this.loadLogs(true);
  }
});
