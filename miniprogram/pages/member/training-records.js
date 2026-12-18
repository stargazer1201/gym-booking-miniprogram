const api = require('../../services/api');
const authService = require('../../services/auth');
const dictService = require('../../services/dict');
const { formatDateAndRange, formatDateTime } = require('../../utils/time');

Page({
  data: {
    loading: true,
    loadingMore: false,
    error: '',
    teachingTypes: [],
    selectedType: '',
    items: [],
    page: 1,
    size: 15,
    total: 0,
    hasMore: false
  },

  onLoad() {
    this.initAndLoad();
  },

  onPullDownRefresh() {
    this.loadList(true).finally(() => {
      wx.stopPullDownRefresh();
    });
  },

  onReachBottom() {
    if (this.data.hasMore && !this.data.loadingMore && !this.data.loading) {
      this.loadList(false);
    }
  },

  initAndLoad() {
    authService
      .ensurePageAuth('MEMBER')
      .then(() => dictService.loadDicts().catch(() => ({})))
      .then(() => {
        // 仅展示授课类预约（场地自主训练不生成教练授课记录）
        const teachingTypes = dictService
          .getDictItems('reservation_type')
          .filter((item) => item.itemCode === 'PRIVATE_TRAINING' || item.itemCode === 'GROUP_CLASS');
        this.setData({ teachingTypes });
        return this.loadList(true);
      })
      .catch((err) => {
        if (err && (err.code === 'UNAUTHORIZED' || err.code === 'FORBIDDEN' || err.code === 'NEED_BINDING')) {
          return;
        }
        this.setData({
          loading: false,
          error: (err && err.message) || '加载授课记录失败'
        });
      });
  },

  loadList(reset = true) {
    const nextPage = reset ? 1 : this.data.page + 1;
    this.setData(reset ? { loading: true, error: '' } : { loadingMore: true });

    return api.reservation
      .listMyTrainingRecords({
        reservationType: this.data.selectedType || undefined,
        page: nextPage,
        size: this.data.size
      })
      .then((res) => {
        const data = (res && res.data) || {};
        const fetched = (data.items || []).map((item) =>
          Object.assign({}, item, {
            timeRangeText: formatDateAndRange(item.startTime, item.endTime),
            teachingRecordedText: item.teachingRecordedAt ? formatDateTime(item.teachingRecordedAt) : ''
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
          error: reset ? ((err && err.message) || '查询授课记录失败') : ''
        });
      });
  },

  onSelectType(e) {
    const { code } = e.currentTarget.dataset;
    if (code === this.data.selectedType) return;
    this.setData({ selectedType: code });
    this.loadList(true);
  }
});
