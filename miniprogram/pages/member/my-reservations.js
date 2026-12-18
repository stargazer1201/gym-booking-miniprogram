const api = require('../../services/api');
const authService = require('../../services/auth');
const dictService = require('../../services/dict');
const { formatDateAndRange } = require('../../utils/time');

const TABS = [
  { key: 'UPCOMING', label: '待进行' },
  { key: 'ENDED', label: '已结束' },
  { key: 'CANCELLED', label: '已取消' },
  { key: 'ALL', label: '全部' }
];

Page({
  data: {
    tabs: TABS,
    activeTab: 'UPCOMING',
    reservationTypes: [],
    selectedType: '',
    loading: true,
    loadingMore: false,
    error: '',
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
        this.setData({
          reservationTypes: dictService.getDictItems('reservation_type')
        });
        return this.loadList(true);
      })
      .catch((err) => {
        if (err && (err.code === 'UNAUTHORIZED' || err.code === 'FORBIDDEN' || err.code === 'NEED_BINDING')) {
          return;
        }
        this.setData({
          loading: false,
          error: (err && err.message) || '加载我的预约失败'
        });
      });
  },

  loadList(reset = true) {
    const nextPage = reset ? 1 : this.data.page + 1;
    const { activeTab, selectedType, size } = this.data;

    this.setData(reset ? { loading: true, error: '' } : { loadingMore: true });

    return api.reservation
      .listMine({
        tab: activeTab,
        reservationType: selectedType || undefined,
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
          error: reset ? ((err && err.message) || '加载预约列表失败') : ''
        });
      });
  },

  onSelectTab(e) {
    const { key } = e.currentTarget.dataset;
    if (!key || key === this.data.activeTab) return;
    this.setData({ activeTab: key });
    this.loadList(true);
  },

  onSelectType(e) {
    const { code } = e.currentTarget.dataset;
    if (code === this.data.selectedType) return;
    this.setData({ selectedType: code });
    this.loadList(true);
  },

  goDetail(e) {
    const { id } = e.currentTarget.dataset;
    if (!id) return;
    wx.navigateTo({ url: `/pages/member/reservation-detail?id=${id}` });
  }
});
