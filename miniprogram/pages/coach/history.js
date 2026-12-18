const api = require('../../services/api');
const authService = require('../../services/auth');
const dictService = require('../../services/dict');
const { formatDateAndRange } = require('../../utils/time');

Page({
  data: {
    loading: true,
    loadingMore: false,
    error: '',
    sessionTypes: [],
    selectedType: '',
    startDate: '',
    endDate: '',
    items: [],
    page: 1,
    size: 15,
    total: 0,
    hasMore: false
  },

  onShow() {
    this.initAndLoad();
  },

  onPullDownRefresh() {
    this.loadHistory(true).finally(() => {
      wx.stopPullDownRefresh();
    });
  },

  onReachBottom() {
    if (this.data.hasMore && !this.data.loadingMore && !this.data.loading) {
      this.loadHistory(false);
    }
  },

  initAndLoad() {
    authService
      .ensurePageAuth('COACH')
      .then(() => dictService.loadDicts().catch(() => ({})))
      .then(() => {
        const sessionTypes = dictService
          .getDictItems('reservation_type')
          .filter((item) => item.itemCode === 'GROUP_CLASS' || item.itemCode === 'PRIVATE_TRAINING');
        this.setData({ sessionTypes });
        return this.loadHistory(true);
      })
      .catch((err) => {
        if (err && (err.code === 'UNAUTHORIZED' || err.code === 'FORBIDDEN' || err.code === 'NEED_BINDING')) {
          return;
        }
        this.setData({
          loading: false,
          error: (err && err.message) || '加载历史授课失败'
        });
      });
  },

  loadHistory(reset = true) {
    const nextPage = reset ? 1 : this.data.page + 1;
    const { selectedType, startDate, endDate, size } = this.data;
    this.setData(reset ? { loading: true, error: '' } : { loadingMore: true });

    return api.coach
      .getHistory({
        sessionType: selectedType || undefined,
        startDate: startDate || undefined,
        endDate: endDate || undefined,
        page: nextPage,
        size
      })
      .then((res) => {
        const data = (res && res.data) || {};
        const fetched = (data.items || []).map((item) =>
          Object.assign({}, item, {
            timeRangeText: formatDateAndRange(item.startTime, item.endTime)
          })
        );
        const merged = reset ? fetched : this.data.items.concat(fetched);
        const total = Number(data.total) || 0;
        this.setData({
          items: merged,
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
          error: reset ? ((err && err.message) || '查询历史授课失败') : ''
        });
      });
  },

  onSelectType(e) {
    const { code } = e.currentTarget.dataset;
    if (code === this.data.selectedType) return;
    this.setData({ selectedType: code });
    this.loadHistory(true);
  },

  onStartDateChange(e) {
    this.setData({ startDate: e.detail.value });
    this.loadHistory(true);
  },

  onEndDateChange(e) {
    this.setData({ endDate: e.detail.value });
    this.loadHistory(true);
  },

  clearDateFilter() {
    this.setData({ startDate: '', endDate: '' });
    this.loadHistory(true);
  },

  goDetail(e) {
    const { id } = e.currentTarget.dataset;
    if (!id) return;
    wx.navigateTo({ url: `/pages/coach/session-detail?id=${id}` });
  }
});
