const api = require('../../services/api');
const authService = require('../../services/auth');
const dictService = require('../../services/dict');
const { buildDateStrip, formatDateAndRange } = require('../../utils/time');

Page({
  data: {
    loading: true,
    error: '',
    dateList: [],
    selectedDate: '',
    sessionTypes: [],
    selectedType: '',
    sessions: []
  },

  onShow() {
    this.initAndLoad();
  },

  onPullDownRefresh() {
    this.loadSchedule().finally(() => {
      wx.stopPullDownRefresh();
    });
  },

  initAndLoad() {
    authService
      .ensurePageAuth('COACH')
      .then(() => dictService.loadDicts().catch(() => ({})))
      .then(() => {
        const dateList = [{ date: '', label: '全部', shortDate: '课表' }].concat(buildDateStrip(8));
        const sessionTypes = dictService
          .getDictItems('reservation_type')
          .filter((item) => item.itemCode === 'GROUP_CLASS' || item.itemCode === 'PRIVATE_TRAINING');
        this.setData({ dateList, sessionTypes });
        return this.loadSchedule();
      })
      .catch((err) => {
        if (err && (err.code === 'UNAUTHORIZED' || err.code === 'FORBIDDEN' || err.code === 'NEED_BINDING')) {
          return;
        }
        this.setData({
          loading: false,
          error: (err && err.message) || '加载教练课表失败'
        });
      });
  },

  loadSchedule() {
    const { selectedDate, selectedType } = this.data;
    this.setData({ loading: true, error: '' });

    return api.coach
      .getSchedule({
        date: selectedDate || undefined,
        sessionType: selectedType || undefined
      })
      .then((res) => {
        const raw = (res && res.data) || [];
        const sessions = raw.map((item) =>
          Object.assign({}, item, {
            timeRangeText: formatDateAndRange(item.startTime, item.endTime)
          })
        );
        this.setData({ sessions, loading: false });
      })
      .catch((err) => {
        this.setData({
          loading: false,
          error: (err && err.message) || '查询课表失败'
        });
      });
  },

  onSelectDate(e) {
    const { date } = e.currentTarget.dataset;
    if (date === this.data.selectedDate) return;
    this.setData({ selectedDate: date });
    this.loadSchedule();
  },

  onSelectType(e) {
    const { code } = e.currentTarget.dataset;
    if (code === this.data.selectedType) return;
    this.setData({ selectedType: code });
    this.loadSchedule();
  },

  goDetail(e) {
    const { id } = e.currentTarget.dataset;
    if (!id) return;
    wx.navigateTo({ url: `/pages/coach/session-detail?id=${id}` });
  },

  goAttendance(e) {
    const { id } = e.currentTarget.dataset;
    if (!id) return;
    wx.navigateTo({ url: `/pages/coach/attendance-complete?id=${id}` });
  }
});
